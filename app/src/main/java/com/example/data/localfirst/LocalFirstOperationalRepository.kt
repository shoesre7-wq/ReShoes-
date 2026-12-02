package com.example.data.localfirst

import android.content.Context
import androidx.room.withTransaction
import com.example.data.AppRole
import com.example.data.AssignmentStatus
import com.example.data.CatalogInventoryResolver
import com.example.data.DefaultInventoryCatalog
import com.example.data.DrivePhotoCategory
import com.example.data.DriveRootSection
import com.example.data.InventoryMovementType
import com.example.data.MasterServiceItem
import com.example.data.NewShoeInput
import com.example.data.OrderPaymentStatus
import com.example.data.OrderPhotoDocType
import com.example.data.OrderStatus
import com.example.data.PaidStatus
import com.example.data.PendingOrderPhoto
import com.example.data.PhotoType
import com.example.data.PhotoUploadStatus
import com.example.data.PinAccount
import com.example.data.PosOrderBillingInput
import com.example.data.ReShoesMasterCatalog
import com.example.data.ServiceTemplate
import com.example.data.ShoeStatus
import com.example.data.Technician
import com.example.data.local.AuditLogEntity
import com.example.data.local.InventoryItemEntity
import com.example.data.local.InventoryMovementEntity
import com.example.data.local.OrderEntity
import com.example.data.local.OrderPhotoEntity
import com.example.data.local.PendingSyncOperationEntity
import com.example.data.local.QcInspectionEntity
import com.example.data.local.ReShoesDatabase
import com.example.data.local.ShoeEntity
import com.example.data.local.StageProgressHistoryEntity
import com.example.data.local.SystemSettingsEntity
import com.example.data.local.TechnicianEarningEntity
import com.example.data.local.WorkAssignmentEntity
import com.example.data.local.WorkPhotoEntity
import com.example.data.remote.CreatedOrderResult
import com.example.data.remote.OrderDeletionResult
import com.example.data.remote.OrderPhotoUploadTask
import com.example.data.remote.OrderStatusSyncEngine
import com.example.data.remote.OrderStatusUpdateOutcome
import com.example.data.remote.WorkPhotoUploadTask
import com.example.util.Formatters
import com.example.util.OrderPhotoStorage
import com.example.util.PreparedWorkPhoto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

/**
 * Local-First Operational Write Repository (Room v7 + Transactional Outbox).
 *
 * Every operational mutation:
 * 1. Persists into Room v7 first inside a single atomic `withTransaction { ... }` block.
 * 2. Simultaneously inserts idempotent `PendingSyncOperationEntity` records into
 *    `pending_sync_operations` with UUIDs and unique `idempotencyKey`.
 * 3. Returns immediately (target <= 300ms) so the UI refreshes immediately from Room Flows
 *    without waiting for network or cloud latency.
 */
class LocalFirstOperationalRepository(
    private val db: ReShoesDatabase
) {
    private val dao get() = db.dao()
    private val posDao get() = db.posOperationsDao()
    private val invDao get() = db.inventoryAndCatalogDao()
    private val pendingDao get() = db.pendingSyncDao()

    private fun actorRoleName(actor: PinAccount): String = actor.appRole.name

    private suspend fun enqueueOutbox(
        ops: MutableList<String>,
        idempotencyKey: String,
        moduleName: String,
        tableName: String,
        operationType: String,
        recordLegacyId: String,
        payload: Map<String, Any?>,
        actor: PinAccount,
        expectedVersion: Long? = null,
        nowMillis: Long
    ) {
        val entity = OutboxPayloadMappers.newOutboxOperation(
            idempotencyKey = idempotencyKey,
            moduleName = moduleName,
            tableName = tableName,
            operationType = operationType,
            recordLegacyId = recordLegacyId,
            payload = payload,
            actorUid = actor.id,
            actorRole = actorRoleName(actor),
            expectedVersion = expectedVersion,
            nowMillis = nowMillis
        )
        val rowId = pendingDao.insertIfAbsent(entity)
        if (rowId != -1L) {
            ops += entity.id
        }
    }

    /**
     * 1. Local-First Atomic Order + Shoes + WorkAssignments + Initial Photos + Auto Inventory Deduction.
     * Uses deterministic UUID (`ord_<uuid>`) generated locally and preserved verbatim when synced to cloud.
     */
    suspend fun createOrderWithShoes(
        context: Context,
        customerName: String,
        customerPhone: String?,
        notes: String?,
        deadlineMillis: Long,
        shoeInputs: List<NewShoeInput>,
        billing: PosOrderBillingInput,
        pendingPhotos: List<PendingOrderPhoto>,
        templates: List<ServiceTemplate>,
        catalogItems: List<MasterServiceItem>,
        actor: PinAccount,
        requestKey: String = UUID.randomUUID().toString()
    ): LocalSaveResult<CreatedOrderResult> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        require(customerName.isNotBlank()) { "Nama pelanggan wajib diisi." }
        require(shoeInputs.isNotEmpty()) { "Tambahkan minimal 1 pasang sepatu." }

        val orderUuid = UUID.randomUUID().toString()
        val orderId = "ord_$orderUuid"
        val now = System.currentTimeMillis()
        val yearStr = Formatters.currentPeriodMonth().substringBefore('-')

        // Persist photos to app-private storage BEFORE Room transaction (zero cloud wait!)
        val uploadTasks = mutableListOf<OrderPhotoUploadTask>()
        val preparedPhotoEntities = mutableListOf<OrderPhotoEntity>()

        pendingPhotos.forEachIndexed { idx, pending ->
            val photoId = "oph_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val persistedPath = OrderPhotoStorage.persistToPrivateStorage(
                context = context,
                orderId = orderId,
                photoId = photoId,
                jpegBytes = pending.jpegBytes,
                mimeType = pending.mimeType
            )
            val driveCat = DrivePhotoCategory.fromOrderDocType(pending.docType, pending.caption)
            val storagePath = "orders/$orderId/photos/$photoId.jpg"
            val thumbPath = "orders/$orderId/thumbs/$photoId.jpg"
            val entity = OrderPhotoEntity(
                id = photoId,
                orderId = orderId,
                shoeId = null,
                filePath = persistedPath,
                thumbnailBase64 = pending.thumbnailBase64,
                mimeType = pending.mimeType,
                fileSizeBytes = pending.fileSizeBytes.coerceAtLeast(pending.jpegBytes.size.toLong()),
                docType = pending.docType.name,
                isPrimary = idx == 0 || pending.isPrimary,
                caption = pending.caption.trim().ifBlank { null },
                uploadedById = actor.id,
                uploadedByName = actor.displayName,
                createdAt = now + idx,
                storageProvider = "GOOGLE_DRIVE",
                driveCategory = driveCat.name,
                storagePath = storagePath,
                thumbnailPath = thumbPath,
                uploadStatus = PhotoUploadStatus.PENDING.name,
                uploadError = null,
                retryCount = 0
            )
            preparedPhotoEntities += entity
            uploadTasks += OrderPhotoUploadTask(
                photoId = photoId,
                orderId = orderId,
                localFilePath = persistedPath,
                localThumbPath = null,
                storagePath = storagePath,
                thumbnailPath = thumbPath,
                mimeType = pending.mimeType,
                fileSizeBytes = entity.fileSizeBytes,
                driveCategory = driveCat,
                rootSection = DriveRootSection.TRANSAKSI,
                caption = entity.caption
            )
        }

        val queuedOpIds = mutableListOf<String>()
        var generatedOrderNumber = ""
        var inventorySummary: String? = null

        db.withTransaction {
            val currentSettings = dao.getSettingsOnce()
            val nextSeq = (currentSettings?.orderSequence ?: 0L) + 1L
            generatedOrderNumber = "RS-$yearStr-${nextSeq.toString().padStart(4, '0')}"

            val updatedSettings = (currentSettings ?: SystemSettingsEntity(
                id = "settings_default",
                shopName = "ReShoes Shoecare",
                maxActiveTasksPerTech = 3L,
                orderSequence = nextSeq,
                biMonthlyCycleMonths = 2L,
                lastArchivePeriod = null,
                nextArchiveSchedule = null,
                createdAt = now,
                updatedAt = now
            )).copy(
                orderSequence = nextSeq,
                updatedAt = now
            )
            dao.upsertSettings(updatedSettings)
            enqueueOutbox(
                ops = queuedOpIds,
                idempotencyKey = "settings_seq_${updatedSettings.orderSequence}_$requestKey",
                moduleName = "SETTINGS",
                tableName = OutboxTables.APPLICATION_SETTINGS,
                operationType = "UPSERT",
                recordLegacyId = updatedSettings.id,
                payload = OutboxPayloadMappers.systemSettingsPayload(updatedSettings),
                actor = actor,
                nowMillis = now
            )

            // Compute billing & per-shoe snapshot
            val computedSubtotal = shoeInputs.sumOf { input ->
                val cat = catalogItems.firstOrNull { it.catalogCode == input.serviceCatalogCode }
                    ?: ReShoesMasterCatalog.findByCode(input.serviceCatalogCode)
                if (input.posPriceRp > 0L) input.posPriceRp else (cat?.defaultPosPriceRp ?: 0L)
            }
            val totalBill = (computedSubtotal + billing.expressFeeRp + billing.deliveryFeeRp - billing.discountRp)
                .coerceAtLeast(0L)
            val paidNow = billing.amountPaidRp.coerceIn(0L, totalBill)
            val paymentStatus = when {
                totalBill <= 0L || paidNow >= totalBill -> OrderPaymentStatus.PAID.name
                paidNow > 0L -> OrderPaymentStatus.DP.name
                else -> OrderPaymentStatus.UNPAID.name
            }

            val orderEntity = OrderEntity(
                id = orderId,
                orderNumber = generatedOrderNumber,
                customerName = customerName.trim(),
                customerPhone = customerPhone?.trim()?.ifBlank { null },
                notes = notes?.trim()?.ifBlank { null },
                status = OrderStatus.IN_PROGRESS.name,
                totalShoes = shoeInputs.size.toLong(),
                archived = false,
                archiveBatchId = null,
                deadlineMillis = deadlineMillis,
                createdAt = now,
                updatedAt = now,
                posSubtotalRp = computedSubtotal,
                expressFeeRp = billing.expressFeeRp,
                deliveryFeeRp = billing.deliveryFeeRp,
                discountRp = billing.discountRp,
                totalBillRp = totalBill,
                downPaymentRp = paidNow,
                amountPaidRp = paidNow,
                paymentStatus = paymentStatus,
                paymentMethod = billing.paymentMethod?.trim()?.ifBlank { null },
                orderSource = billing.orderSource.name,
                recognizedAtMillis = null
            )
            dao.upsertOrder(orderEntity)

            // Customer upsert outbox
            val customerRow = OutboxPayloadMappers.customerFromOrderPayload(orderEntity)
            val customerLegacyId = customerRow["legacy_id"]?.toString() ?: "cust_${orderId.take(12)}"
            enqueueOutbox(
                ops = queuedOpIds,
                idempotencyKey = "cust_upsert_${customerLegacyId}_$requestKey",
                moduleName = "CUSTOMERS",
                tableName = OutboxTables.CUSTOMERS,
                operationType = "UPSERT",
                recordLegacyId = customerLegacyId,
                payload = customerRow,
                actor = actor,
                nowMillis = now
            )

            // Order outbox
            enqueueOutbox(
                ops = queuedOpIds,
                idempotencyKey = "ord_create_${orderEntity.id}_$requestKey",
                moduleName = "ORDERS",
                tableName = OutboxTables.ORDERS,
                operationType = "UPSERT",
                recordLegacyId = orderEntity.id,
                payload = OutboxPayloadMappers.orderPayload(orderEntity, idempotencyKey = "ord_${orderEntity.id}"),
                actor = actor,
                nowMillis = now
            )

            // Initial payment outbox if paidNow > 0
            if (paidNow > 0L) {
                val paymentId = "pay_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                val payIdempotency = "pay_initial_${orderEntity.id}_$requestKey"
                enqueueOutbox(
                    ops = queuedOpIds,
                    idempotencyKey = payIdempotency,
                    moduleName = "PAYMENTS",
                    tableName = OutboxTables.ORDER_PAYMENTS,
                    operationType = "UPSERT",
                    recordLegacyId = paymentId,
                    payload = OutboxPayloadMappers.orderPaymentPayload(
                        legacyId = paymentId,
                        orderLegacyId = orderEntity.id,
                        orderNumber = orderEntity.orderNumber,
                        amountRp = paidNow,
                        paymentMethod = billing.paymentMethod?.ifBlank { "CASH" } ?: "CASH",
                        referenceNote = "Pembayaran awal order $generatedOrderNumber",
                        recordedByUid = actor.id,
                        recordedByName = actor.displayName,
                        idempotencyKey = payIdempotency,
                        nowMillis = now
                    ),
                    actor = actor,
                    nowMillis = now
                )
            }

            // Load current inventory items once for automatic material deduction
            val existingInvMap = invDao.observeInventoryItems().first()
                .associateBy { it.id }
                .toMutableMap()
            val deductedParts = mutableListOf<String>()

            val shoeEntities = mutableListOf<ShoeEntity>()
            val assignmentEntities = mutableListOf<WorkAssignmentEntity>()

            shoeInputs.forEachIndexed { idx, input ->
                val shoeId = "shoe_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                val shoeCode = "$generatedOrderNumber-${(idx + 1).toString().padStart(2, '0')}"
                val catalogItem = catalogItems.firstOrNull { it.catalogCode == input.serviceCatalogCode }
                    ?: ReShoesMasterCatalog.findByCode(input.serviceCatalogCode)
                val template = templates.firstOrNull { it.code == input.serviceCode.name && it.active }
                    ?: templates.firstOrNull { it.code == catalogItem?.workshopServiceCode?.name && it.active }
                    ?: templates.firstOrNull { it.active }
                val activeStages = template?.stageConfigs
                    ?.filter { it.active }
                    ?.sortedBy { it.orderIndex }
                    .orEmpty()

                val resolvedPrice = if (input.posPriceRp > 0L) input.posPriceRp else (catalogItem?.defaultPosPriceRp ?: 0L)
                val resolvedMaterial = if (input.directMaterialCostRp > 0L) {
                    input.directMaterialCostRp
                } else {
                    catalogItem?.defaultDirectMaterialCostRp ?: 0L
                }

                val shoeEntity = ShoeEntity(
                    id = shoeId,
                    orderId = orderId,
                    orderNumber = generatedOrderNumber,
                    shoeCode = shoeCode,
                    customerName = customerName.trim(),
                    brand = input.brand.trim().ifBlank { "Sepatu" },
                    model = input.model?.trim()?.ifBlank { null },
                    color = input.color?.trim()?.ifBlank { null },
                    material = input.material?.trim()?.ifBlank { null },
                    serviceCode = template?.code ?: input.serviceCode.name,
                    serviceName = catalogItem?.displayName ?: template?.name ?: input.serviceCode.displayName,
                    templateId = template?.id ?: "tpl_default",
                    templateVersion = template?.version ?: 1L,
                    initialConditionNotes = input.initialConditionNotes?.trim()?.ifBlank { null },
                    qrPayload = "RESHOES|$generatedOrderNumber|$shoeCode|${input.brand.trim()}",
                    status = ShoeStatus.WAITING.name,
                    currentStageIndex = 0L,
                    totalStages = activeStages.size.coerceAtLeast(1).toLong(),
                    archived = false,
                    archiveBatchId = null,
                    deadlineMillis = deadlineMillis,
                    createdAt = now + idx,
                    updatedAt = now + idx,
                    serviceCatalogCode = input.serviceCatalogCode,
                    financialCategory = catalogItem?.financialCategory?.name ?: input.financialCategory.name,
                    posPriceRp = resolvedPrice,
                    directMaterialCostRp = resolvedMaterial,
                    recognizedRevenueAtMillis = null
                )
                shoeEntities += shoeEntity
                enqueueOutbox(
                    ops = queuedOpIds,
                    idempotencyKey = "shoe_create_${shoeEntity.id}_$requestKey",
                    moduleName = "SHOES",
                    tableName = OutboxTables.SHOES,
                    operationType = "UPSERT",
                    recordLegacyId = shoeEntity.id,
                    payload = OutboxPayloadMappers.shoePayload(shoeEntity),
                    actor = actor,
                    nowMillis = now + idx
                )

                val shoeSummary = listOfNotNull(
                    shoeEntity.brand,
                    shoeEntity.model,
                    shoeEntity.color
                ).joinToString(" ")

                activeStages.forEachIndexed { sIdx, stage ->
                    val asgId = "asg_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                    val asgEntity = WorkAssignmentEntity(
                        id = asgId,
                        orderId = orderId,
                        orderNumber = generatedOrderNumber,
                        shoeId = shoeId,
                        shoeCode = shoeCode,
                        shoeSummary = shoeSummary,
                        serviceCode = shoeEntity.serviceCode,
                        serviceName = shoeEntity.serviceName,
                        stageCode = stage.stageCode,
                        stageName = stage.name,
                        stageOrder = stage.orderIndex,
                        requiredSkill = stage.requiredSkill,
                        estimatedMinutes = stage.estimatedMinutes,
                        wageSnapshotRp = stage.tariffRp,
                        requireQc = stage.requireQc,
                        requirePhotoBefore = stage.requirePhotoBefore,
                        requirePhotoProcess = stage.requirePhotoProcess,
                        requirePhotoAfter = stage.requirePhotoAfter,
                        status = if (sIdx == 0) AssignmentStatus.WAITING.name else AssignmentStatus.LOCKED.name,
                        technicianId = null,
                        technicianName = null,
                        assignedToAccountId = null,
                        workNotes = null,
                        qcRejectionReason = null,
                        reworkCount = 0L,
                        photoCount = 0L,
                        archived = false,
                        archiveBatchId = null,
                        deadlineMillis = deadlineMillis,
                        startedAtMillis = null,
                        completedAtMillis = null,
                        createdAt = now + idx + sIdx,
                        updatedAt = now + idx + sIdx
                    )
                    assignmentEntities += asgEntity
                    enqueueOutbox(
                        ops = queuedOpIds,
                        idempotencyKey = "asg_create_${asgEntity.id}_$requestKey",
                        moduleName = "WORK_ASSIGNMENTS",
                        tableName = OutboxTables.WORK_ASSIGNMENTS,
                        operationType = "UPSERT",
                        recordLegacyId = asgEntity.id,
                        payload = OutboxPayloadMappers.assignmentPayload(asgEntity),
                        actor = actor,
                        nowMillis = now + idx + sIdx
                    )
                }

                // Auto stock-out linked inventory material locally + outbox
                val linkedInvId = catalogItem?.linkedInventoryItemId
                val usageQty = (catalogItem?.inventoryUsageQty ?: 0).toLong()
                if (!linkedInvId.isNullOrBlank() && usageQty > 0L) {
                    val invItem = existingInvMap[linkedInvId]
                        ?: DefaultInventoryCatalog.items.firstOrNull { it.id == linkedInvId }?.let { def ->
                            InventoryItemEntity(
                                id = def.id,
                                skuCode = def.skuCode,
                                name = def.name,
                                category = def.category,
                                unit = def.unit,
                                currentStock = def.currentStock,
                                reorderLevel = def.reorderLevel,
                                reorderTargetQty = def.reorderTargetQty,
                                unitCostRp = def.unitCostRp,
                                supplierName = def.supplierName,
                                notes = def.notes,
                                active = def.active,
                                updatedAt = now
                            )
                        }
                    if (invItem != null) {
                        val before = invItem.currentStock
                        val after = (before - usageQty).coerceAtLeast(0L)
                        val updatedInv = invItem.copy(currentStock = after, updatedAt = now)
                        existingInvMap[linkedInvId] = updatedInv
                        invDao.upsertInventoryItems(listOf(updatedInv))

                        val mvId = "invmv_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                        val mv = InventoryMovementEntity(
                            id = mvId,
                            itemId = updatedInv.id,
                            itemName = updatedInv.name,
                            movementType = InventoryMovementType.STOCK_OUT_ORDER.name,
                            quantityDelta = -usageQty,
                            stockBefore = before,
                            stockAfter = after,
                            unitCostRp = updatedInv.unitCostRp,
                            referenceOrderId = orderId,
                            referenceOrderNumber = generatedOrderNumber,
                            referenceShoeCode = shoeCode,
                            notes = "Auto potong stok layanan ${shoeEntity.serviceName}",
                            actorUid = actor.id,
                            actorName = actor.displayName,
                            createdAt = now + idx
                        )
                        invDao.upsertInventoryMovements(listOf(mv))

                        enqueueOutbox(
                            ops = queuedOpIds,
                            idempotencyKey = "inv_update_${updatedInv.id}_${orderId}_$idx",
                            moduleName = "INVENTORY",
                            tableName = OutboxTables.INVENTORY_ITEMS,
                            operationType = "UPSERT",
                            recordLegacyId = updatedInv.id,
                            payload = OutboxPayloadMappers.inventoryItemPayload(updatedInv),
                            actor = actor,
                            nowMillis = now + idx
                        )
                        enqueueOutbox(
                            ops = queuedOpIds,
                            idempotencyKey = "inv_mv_${mv.id}_$requestKey",
                            moduleName = "INVENTORY",
                            tableName = OutboxTables.INVENTORY_MOVEMENTS,
                            operationType = "UPSERT",
                            recordLegacyId = mv.id,
                            payload = OutboxPayloadMappers.inventoryMovementPayload(mv, "inv_mv_${mv.id}"),
                            actor = actor,
                            nowMillis = now + idx
                        )
                        deductedParts += "${updatedInv.name} (-$usageQty ${updatedInv.unit})"
                    }
                }
            }

            if (shoeEntities.isNotEmpty()) dao.upsertShoes(shoeEntities)
            if (assignmentEntities.isNotEmpty()) dao.upsertAssignments(assignmentEntities)

            if (preparedPhotoEntities.isNotEmpty()) {
                posDao.insertOrderPhotos(preparedPhotoEntities)
                preparedPhotoEntities.forEach { photo ->
                    enqueueOutbox(
                        ops = queuedOpIds,
                        idempotencyKey = "oph_meta_${photo.id}_$requestKey",
                        moduleName = "PHOTOS",
                        tableName = OutboxTables.ORDER_PHOTOS,
                        operationType = "UPSERT",
                        recordLegacyId = photo.id,
                        payload = OutboxPayloadMappers.orderPhotoPayload(photo),
                        actor = actor,
                        nowMillis = photo.createdAt
                    )
                }
            }

            val audit = AuditLogEntity(
                id = "aud_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                actorId = actor.id,
                actorName = actor.displayName,
                actorRole = actorRoleName(actor),
                action = "ORDER_CREATED_LOCAL_FIRST",
                entityType = "ORDER",
                entityId = orderId,
                details = "Order $generatedOrderNumber (${shoeEntities.size} pasang, Rp $totalBill) disimpan lokal & masuk antrean sinkronisasi.",
                createdAt = now
            )
            dao.insertAuditLog(audit)
            enqueueOutbox(
                ops = queuedOpIds,
                idempotencyKey = "aud_${audit.id}",
                moduleName = "AUDIT",
                tableName = OutboxTables.ACTIVITY_LOGS,
                operationType = "UPSERT",
                recordLegacyId = audit.id,
                payload = OutboxPayloadMappers.auditLogPayload(audit),
                actor = actor,
                nowMillis = now
            )

            if (deductedParts.isNotEmpty()) {
                inventorySummary = "Stok terpotong: ${deductedParts.joinToString(", ")}"
            }
        }

        val elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
        LocalSaveResult(
            data = CreatedOrderResult(
                orderNumber = generatedOrderNumber,
                orderId = orderId,
                uploadTasks = uploadTasks,
                inventoryDeductionSummary = inventorySummary
            ),
            localSaveDurationMs = elapsed,
            queuedOperationIds = queuedOpIds
        )
    }

    /**
     * 2. Local-First Order Status Update with strict 6-role RBAC validation.
     */
    suspend fun updateOrderStatus(
        orderId: String,
        targetStatus: OrderStatus,
        actor: PinAccount,
        note: String? = null,
        requestKey: String = UUID.randomUUID().toString()
    ): LocalSaveResult<OrderStatusUpdateOutcome> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val now = System.currentTimeMillis()
        val queuedOpIds = mutableListOf<String>()
        lateinit var outcome: OrderStatusUpdateOutcome

        db.withTransaction {
            val existing = dao.getOrderById(orderId)
                ?: throw IllegalStateException("Order tidak ditemukan di database lokal.")
            val currentStatus = OrderStatus.safeFrom(existing.status)
            val check = OrderStatusSyncEngine.validateTransition(
                role = actor.appRole,
                currentStatus = currentStatus,
                targetStatus = targetStatus,
                isArchived = existing.archived
            )
            if (!check.allowed) {
                throw SecurityException(check.reason ?: "Peran ${actor.appRole.name} tidak diizinkan mengubah status order ini.")
            }

            val updated = existing.copy(
                status = targetStatus.name,
                recognizedAtMillis = if (targetStatus == OrderStatus.COMPLETED) {
                    existing.recognizedAtMillis ?: now
                } else {
                    existing.recognizedAtMillis
                },
                updatedAt = now
            )
            dao.upsertOrder(updated)
            enqueueOutbox(
                ops = queuedOpIds,
                idempotencyKey = "ord_status_${orderId}_${targetStatus.name}_$requestKey",
                moduleName = "ORDERS",
                tableName = OutboxTables.ORDERS,
                operationType = "UPSERT",
                recordLegacyId = updated.id,
                payload = OutboxPayloadMappers.orderPayload(updated),
                actor = actor,
                nowMillis = now
            )

            val audit = AuditLogEntity(
                id = "aud_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                actorId = actor.id,
                actorName = actor.displayName,
                actorRole = actorRoleName(actor),
                action = "ORDER_STATUS_UPDATED",
                entityType = "ORDER",
                entityId = orderId,
                details = "Status ${updated.orderNumber}: ${currentStatus.name} -> ${targetStatus.name}" +
                    (note?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""),
                createdAt = now
            )
            dao.insertAuditLog(audit)
            enqueueOutbox(
                ops = queuedOpIds,
                idempotencyKey = "aud_${audit.id}",
                moduleName = "AUDIT",
                tableName = OutboxTables.ACTIVITY_LOGS,
                operationType = "UPSERT",
                recordLegacyId = audit.id,
                payload = OutboxPayloadMappers.auditLogPayload(audit),
                actor = actor,
                nowMillis = now
            )

            val elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
            outcome = OrderStatusUpdateOutcome(
                orderId = orderId,
                orderNumber = updated.orderNumber,
                previousStatus = currentStatus,
                newStatus = targetStatus,
                elapsedMs = elapsed
            )
        }

        LocalSaveResult(
            data = outcome,
            localSaveDurationMs = outcome.elapsedMs,
            queuedOperationIds = queuedOpIds
        )
    }

    /**
     * 3. Local-First Order POS Payment with idempotency protection (no double payment).
     */
    suspend fun recordOrderPosPayment(
        orderId: String,
        additionalPaymentRp: Long,
        paymentMethod: String,
        actor: PinAccount,
        idempotencyKey: String = "pay_${orderId}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}"
    ): LocalSaveResult<OrderEntity> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        require(additionalPaymentRp > 0L) { "Nominal pembayaran harus lebih dari Rp 0." }
        if (actor.appRole == AppRole.TECHNICIAN) {
            throw SecurityException("Hanya Owner dan Admin yang dapat mencatat pembayaran order.")
        }

        val now = System.currentTimeMillis()
        val queuedOpIds = mutableListOf<String>()
        lateinit var savedOrder: OrderEntity

        db.withTransaction {
            // Strict idempotency guard: if this payment request was already queued, return current order without double-charging
            val duplicate = pendingDao.findByIdempotencyKey(idempotencyKey)
            val existing = dao.getOrderById(orderId)
                ?: throw IllegalStateException("Order tidak ditemukan.")
            if (duplicate != null) {
                savedOrder = existing
                return@withTransaction
            }

            val newAmountPaid = existing.amountPaidRp + additionalPaymentRp
            val newPaymentStatus = when {
                existing.totalBillRp <= 0L || newAmountPaid >= existing.totalBillRp -> OrderPaymentStatus.PAID.name
                newAmountPaid > 0L -> OrderPaymentStatus.DP.name
                else -> OrderPaymentStatus.UNPAID.name
            }
            val updated = existing.copy(
                amountPaidRp = newAmountPaid,
                paymentStatus = newPaymentStatus,
                paymentMethod = paymentMethod.trim().ifBlank { existing.paymentMethod ?: "CASH" },
                updatedAt = now
            )
            dao.upsertOrder(updated)
            savedOrder = updated

            val paymentId = "pay_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            enqueueOutbox(
                ops = queuedOpIds,
                idempotencyKey = idempotencyKey,
                moduleName = "PAYMENTS",
                tableName = OutboxTables.ORDER_PAYMENTS,
                operationType = "UPSERT",
                recordLegacyId = paymentId,
                payload = OutboxPayloadMappers.orderPaymentPayload(
                    legacyId = paymentId,
                    orderLegacyId = updated.id,
                    orderNumber = updated.orderNumber,
                    amountRp = additionalPaymentRp,
                    paymentMethod = updated.paymentMethod ?: "CASH",
                    referenceNote = "Pembayaran POS lokal",
                    recordedByUid = actor.id,
                    recordedByName = actor.displayName,
                    idempotencyKey = idempotencyKey,
                    nowMillis = now
                ),
                actor = actor,
                nowMillis = now
            )
            enqueueOutbox(
                ops = queuedOpIds,
                idempotencyKey = "ord_pay_update_${updated.id}_$idempotencyKey",
                moduleName = "ORDERS",
                tableName = OutboxTables.ORDERS,
                operationType = "UPSERT",
                recordLegacyId = updated.id,
                payload = OutboxPayloadMappers.orderPayload(updated),
                actor = actor,
                nowMillis = now
            )
        }

        val elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
        LocalSaveResult(savedOrder, elapsed, queuedOpIds)
    }

    /**
     * 4. Local-First Shoe Financials Update (recalculates order subtotal & bill locally).
     */
    suspend fun updateShoeFinancials(
        shoeId: String,
        posPriceRp: Long,
        directMaterialCostRp: Long,
        actor: PinAccount
    ): LocalSaveResult<ShoeEntity> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        require(posPriceRp >= 0L && directMaterialCostRp >= 0L) { "Harga dan biaya material tidak boleh negatif." }
        if (actor.appRole == AppRole.TECHNICIAN) {
            throw SecurityException("Hanya Owner dan Admin yang dapat mengubah biaya sepatu.")
        }

        val now = System.currentTimeMillis()
        val queuedOpIds = mutableListOf<String>()
        lateinit var updatedShoe: ShoeEntity

        db.withTransaction {
            val shoe = dao.getShoeById(shoeId) ?: throw IllegalStateException("Data sepatu tidak ditemukan.")
            updatedShoe = shoe.copy(
                posPriceRp = posPriceRp,
                directMaterialCostRp = directMaterialCostRp,
                updatedAt = now
            )
            dao.upsertShoe(updatedShoe)
            enqueueOutbox(
                ops = queuedOpIds,
                idempotencyKey = "shoe_fin_${shoe.id}_$now",
                moduleName = "SHOES",
                tableName = OutboxTables.SHOES,
                operationType = "UPSERT",
                recordLegacyId = updatedShoe.id,
                payload = OutboxPayloadMappers.shoePayload(updatedShoe),
                actor = actor,
                nowMillis = now
            )

            val order = dao.getOrderById(shoe.orderId)
            if (order != null) {
                val allOrderShoes = dao.observeShoes().first().filter { it.orderId == order.id }
                val newSubtotal = allOrderShoes.sumOf { if (it.id == shoeId) posPriceRp else it.posPriceRp }
                val newTotal = (newSubtotal + order.expressFeeRp + order.deliveryFeeRp - order.discountRp)
                    .coerceAtLeast(0L)
                val newPaymentStatus = when {
                    newTotal <= 0L || order.amountPaidRp >= newTotal -> OrderPaymentStatus.PAID.name
                    order.amountPaidRp > 0L -> OrderPaymentStatus.DP.name
                    else -> OrderPaymentStatus.UNPAID.name
                }
                val updatedOrder = order.copy(
                    posSubtotalRp = newSubtotal,
                    totalBillRp = newTotal,
                    paymentStatus = newPaymentStatus,
                    updatedAt = now
                )
                dao.upsertOrder(updatedOrder)
                enqueueOutbox(
                    ops = queuedOpIds,
                    idempotencyKey = "ord_recalc_${order.id}_$now",
                    moduleName = "ORDERS",
                    tableName = OutboxTables.ORDERS,
                    operationType = "UPSERT",
                    recordLegacyId = updatedOrder.id,
                    payload = OutboxPayloadMappers.orderPayload(updatedOrder),
                    actor = actor,
                    nowMillis = now
                )
            }
        }

        val elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
        LocalSaveResult(updatedShoe, elapsed, queuedOpIds)
    }

    /**
     * 5. Local-First Additional Order Photos (persists private local file + Room metadata PENDING).
     * Never deletes local file before cloud upload succeeds.
     */
    suspend fun addPhotosToOrder(
        context: Context,
        orderId: String,
        orderNumber: String,
        pendingPhotos: List<PendingOrderPhoto>,
        actor: PinAccount
    ): LocalSaveResult<List<OrderPhotoUploadTask>> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        require(pendingPhotos.isNotEmpty()) { "Pilih minimal 1 foto." }
        val now = System.currentTimeMillis()
        val queuedOpIds = mutableListOf<String>()
        val uploadTasks = mutableListOf<OrderPhotoUploadTask>()
        val photoEntities = mutableListOf<OrderPhotoEntity>()

        pendingPhotos.forEachIndexed { idx, pending ->
            val photoId = "oph_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val persistedPath = OrderPhotoStorage.persistToPrivateStorage(
                context = context,
                orderId = orderId,
                photoId = photoId,
                jpegBytes = pending.jpegBytes,
                mimeType = pending.mimeType
            )
            val driveCat = DrivePhotoCategory.fromOrderDocType(pending.docType, pending.caption)
            val storagePath = "orders/$orderId/photos/$photoId.jpg"
            val thumbPath = "orders/$orderId/thumbs/$photoId.jpg"
            val entity = OrderPhotoEntity(
                id = photoId,
                orderId = orderId,
                shoeId = null,
                filePath = persistedPath,
                thumbnailBase64 = pending.thumbnailBase64,
                mimeType = pending.mimeType,
                fileSizeBytes = pending.fileSizeBytes.coerceAtLeast(pending.jpegBytes.size.toLong()),
                docType = pending.docType.name,
                isPrimary = pending.isPrimary,
                caption = pending.caption.trim().ifBlank { null },
                uploadedById = actor.id,
                uploadedByName = actor.displayName,
                createdAt = now + idx,
                storageProvider = "GOOGLE_DRIVE",
                driveCategory = driveCat.name,
                storagePath = storagePath,
                thumbnailPath = thumbPath,
                uploadStatus = PhotoUploadStatus.PENDING.name,
                uploadError = null,
                retryCount = 0
            )
            photoEntities += entity
            uploadTasks += OrderPhotoUploadTask(
                photoId = photoId,
                orderId = orderId,
                localFilePath = persistedPath,
                localThumbPath = null,
                storagePath = storagePath,
                thumbnailPath = thumbPath,
                mimeType = pending.mimeType,
                fileSizeBytes = entity.fileSizeBytes,
                driveCategory = driveCat,
                rootSection = DriveRootSection.TRANSAKSI,
                caption = entity.caption
            )
        }

        db.withTransaction {
            posDao.insertOrderPhotos(photoEntities)
            photoEntities.forEach { photo ->
                enqueueOutbox(
                    ops = queuedOpIds,
                    idempotencyKey = "oph_add_${photo.id}",
                    moduleName = "PHOTOS",
                    tableName = OutboxTables.ORDER_PHOTOS,
                    operationType = "UPSERT",
                    recordLegacyId = photo.id,
                    payload = OutboxPayloadMappers.orderPhotoPayload(photo),
                    actor = actor,
                    nowMillis = photo.createdAt
                )
            }
        }

        val elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
        LocalSaveResult(uploadTasks, elapsed, queuedOpIds)
    }

    /**
     * 6. Local-First Work Photo Metadata + Private File Persistence (non-blocking).
     */
    suspend fun saveLocalWorkPhoto(
        context: Context,
        assignmentId: String,
        photoType: PhotoType,
        prepared: PreparedWorkPhoto,
        caption: String?,
        actor: PinAccount
    ): LocalSaveResult<WorkPhotoUploadTask> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val now = System.currentTimeMillis()
        val photoId = "wph_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val queuedOpIds = mutableListOf<String>()
        lateinit var uploadTask: WorkPhotoUploadTask

        val assignment = dao.getAssignmentById(assignmentId)
            ?: throw IllegalStateException("Tugas tidak ditemukan.")
        val persistedPath = OrderPhotoStorage.persistWorkPhotoToPrivateStorage(
            context = context,
            assignmentId = assignmentId,
            photoId = photoId,
            imageBytes = prepared.imageBytes,
            mimeType = prepared.mimeType
        )
        val driveCategory = when (photoType) {
            PhotoType.BEFORE -> DrivePhotoCategory.FOTO_AWAL
            PhotoType.PROCESS -> DrivePhotoCategory.FOTO_PROSES
            PhotoType.AFTER -> DrivePhotoCategory.FOTO_HASIL
            PhotoType.QC_EVIDENCE -> DrivePhotoCategory.FOTO_HASIL
            else -> DrivePhotoCategory.FOTO_PROSES
        }
        val storagePath = "work_photos/$assignmentId/$photoId.jpg"
        val thumbPath = "work_photos/$assignmentId/thumbs/$photoId.jpg"
        val thumbB64 = android.util.Base64.encodeToString(prepared.thumbnailBytes, android.util.Base64.NO_WRAP)

        db.withTransaction {
            val workPhoto = WorkPhotoEntity(
                id = photoId,
                assignmentId = assignmentId,
                transactionId = assignment.orderId,
                shoeId = assignment.shoeId,
                shoeCode = assignment.shoeCode,
                photoType = photoType.name,
                imageBase64 = thumbB64,
                caption = caption?.trim()?.ifBlank { null },
                uploadedById = actor.id,
                uploadedByName = actor.displayName,
                createdAt = now,
                storageProvider = "GOOGLE_DRIVE",
                driveCategory = driveCategory.name,
                storagePath = storagePath,
                thumbnailPath = thumbPath,
                localFilePath = persistedPath,
                mimeType = prepared.mimeType,
                fileSizeBytes = prepared.fileSizeBytes.coerceAtLeast(prepared.imageBytes.size.toLong()),
                uploadStatus = PhotoUploadStatus.PENDING.name,
                uploadError = null,
                retryCount = 0
            )
            dao.insertWorkPhoto(workPhoto)

            val updatedAsg = assignment.copy(
                photoCount = assignment.photoCount + 1L,
                updatedAt = now
            )
            dao.upsertAssignment(updatedAsg)

            enqueueOutbox(
                ops = queuedOpIds,
                idempotencyKey = "wph_meta_$photoId",
                moduleName = "PHOTOS",
                tableName = OutboxTables.WORK_PHOTOS,
                operationType = "UPSERT",
                recordLegacyId = workPhoto.id,
                payload = OutboxPayloadMappers.workPhotoPayload(workPhoto),
                actor = actor,
                nowMillis = now
            )
            enqueueOutbox(
                ops = queuedOpIds,
                idempotencyKey = "asg_photo_cnt_${updatedAsg.id}_$now",
                moduleName = "WORK_ASSIGNMENTS",
                tableName = OutboxTables.WORK_ASSIGNMENTS,
                operationType = "UPSERT",
                recordLegacyId = updatedAsg.id,
                payload = OutboxPayloadMappers.assignmentPayload(updatedAsg),
                actor = actor,
                nowMillis = now
            )

            uploadTask = WorkPhotoUploadTask(
                photoId = photoId,
                assignmentId = assignmentId,
                transactionId = assignment.orderId,
                localFilePath = persistedPath,
                localThumbPath = null,
                storagePath = storagePath,
                thumbnailPath = thumbPath,
                mimeType = prepared.mimeType,
                fileSizeBytes = workPhoto.fileSizeBytes,
                driveCategory = driveCategory,
                rootSection = DriveRootSection.TRANSAKSI,
                caption = workPhoto.caption
            )
        }

        val elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
        LocalSaveResult(uploadTask, elapsed, queuedOpIds)
    }

    /**
     * 7. Local-First Claim Assignment (atomic local lock + max active tasks check).
     */
    suspend fun claimAssignment(
        assignmentId: String,
        technician: Technician,
        actor: PinAccount,
        maxActiveTasks: Long
    ): LocalSaveResult<WorkAssignmentEntity> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val now = System.currentTimeMillis()
        val queuedOpIds = mutableListOf<String>()
        lateinit var updatedAsg: WorkAssignmentEntity

        db.withTransaction {
            val asg = dao.getAssignmentById(assignmentId)
                ?: throw IllegalStateException("Tugas tidak ditemukan.")
            if (asg.status != AssignmentStatus.WAITING.name) {
                throw IllegalStateException("Tugas sudah diambil oleh teknisi lain atau tidak dalam status MENUNGGU.")
            }
            val activeCount = dao.observeAssignments().first().count {
                !it.archived &&
                    it.technicianId == technician.id &&
                    it.status in listOf(AssignmentStatus.CLAIMED.name, AssignmentStatus.IN_PROGRESS.name)
            }
            if (activeCount >= maxActiveTasks) {
                throw IllegalStateException("Batas maksimal tugas aktif ($maxActiveTasks) untuk ${technician.name} sudah tercapai.")
            }

            updatedAsg = asg.copy(
                status = AssignmentStatus.CLAIMED.name,
                technicianId = technician.id,
                technicianName = technician.name,
                assignedToAccountId = actor.id,
                updatedAt = now
            )
            dao.upsertAssignment(updatedAsg)
            enqueueOutbox(
                ops = queuedOpIds,
                idempotencyKey = "asg_claim_${asg.id}_${technician.id}_$now",
                moduleName = "WORK_ASSIGNMENTS",
                tableName = OutboxTables.WORK_ASSIGNMENTS,
                operationType = "UPSERT",
                recordLegacyId = updatedAsg.id,
                payload = OutboxPayloadMappers.assignmentPayload(updatedAsg),
                actor = actor,
                nowMillis = now
            )

            val history = StageProgressHistoryEntity(
                id = "hist_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                orderId = asg.orderId,
                orderNumber = asg.orderNumber,
                shoeId = asg.shoeId,
                shoeCode = asg.shoeCode,
                assignmentId = asg.id,
                stageCode = asg.stageCode,
                stageName = asg.stageName,
                previousStatus = asg.status,
                newStatus = AssignmentStatus.CLAIMED.name,
                actorId = actor.id,
                actorName = actor.displayName,
                notes = "Diambil oleh ${technician.name}",
                whatsappEventKey = null,
                createdAt = now
            )
            posDao.insertStageProgressHistory(history)
            enqueueOutbox(
                ops = queuedOpIds,
                idempotencyKey = "hist_${history.id}",
                moduleName = "WORK_ASSIGNMENTS",
                tableName = OutboxTables.STAGE_PROGRESS_HISTORY,
                operationType = "UPSERT",
                recordLegacyId = history.id,
                payload = OutboxPayloadMappers.stageHistoryPayload(history),
                actor = actor,
                nowMillis = now
            )
        }

        val elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
        LocalSaveResult(updatedAsg, elapsed, queuedOpIds)
    }

    /**
     * 8. Local-First Start Work Assignment.
     */
    suspend fun startAssignment(
        assignmentId: String,
        actor: PinAccount
    ): LocalSaveResult<WorkAssignmentEntity> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val now = System.currentTimeMillis()
        val queuedOpIds = mutableListOf<String>()
        lateinit var updatedAsg: WorkAssignmentEntity

        db.withTransaction {
            val asg = dao.getAssignmentById(assignmentId)
                ?: throw IllegalStateException("Tugas tidak ditemukan.")
            updatedAsg = asg.copy(
                status = AssignmentStatus.IN_PROGRESS.name,
                startedAtMillis = asg.startedAtMillis ?: now,
                updatedAt = now
            )
            dao.upsertAssignment(updatedAsg)
            enqueueOutbox(
                ops = queuedOpIds,
                idempotencyKey = "asg_start_${asg.id}_$now",
                moduleName = "WORK_ASSIGNMENTS",
                tableName = OutboxTables.WORK_ASSIGNMENTS,
                operationType = "UPSERT",
                recordLegacyId = updatedAsg.id,
                payload = OutboxPayloadMappers.assignmentPayload(updatedAsg),
                actor = actor,
                nowMillis = now
            )

            val shoe = dao.getShoeById(asg.shoeId)
            if (shoe != null && shoe.status == ShoeStatus.WAITING.name) {
                val updatedShoe = shoe.copy(status = ShoeStatus.IN_PROGRESS.name, updatedAt = now)
                dao.upsertShoe(updatedShoe)
                enqueueOutbox(
                    ops = queuedOpIds,
                    idempotencyKey = "shoe_prog_${shoe.id}_$now",
                    moduleName = "SHOES",
                    tableName = OutboxTables.SHOES,
                    operationType = "UPSERT",
                    recordLegacyId = updatedShoe.id,
                    payload = OutboxPayloadMappers.shoePayload(updatedShoe),
                    actor = actor,
                    nowMillis = now
                )
            }
        }

        val elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
        LocalSaveResult(updatedAsg, elapsed, queuedOpIds)
    }

    /**
     * 9. Local-First Submit Assignment to QC (or Complete directly if requireQc == false).
     */
    suspend fun submitAssignmentToQc(
        assignmentId: String,
        workNotes: String?,
        actor: PinAccount
    ): LocalSaveResult<WorkAssignmentEntity> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val now = System.currentTimeMillis()
        val queuedOpIds = mutableListOf<String>()
        lateinit var updatedAsg: WorkAssignmentEntity

        db.withTransaction {
            val asg = dao.getAssignmentById(assignmentId)
                ?: throw IllegalStateException("Tugas tidak ditemukan.")
            val nextStatus = if (asg.requireQc) AssignmentStatus.PENDING_QC.name else AssignmentStatus.APPROVED.name
            updatedAsg = asg.copy(
                status = nextStatus,
                workNotes = workNotes?.trim()?.ifBlank { asg.workNotes } ?: asg.workNotes,
                completedAtMillis = if (!asg.requireQc) now else asg.completedAtMillis,
                updatedAt = now
            )
            dao.upsertAssignment(updatedAsg)
            enqueueOutbox(
                ops = queuedOpIds,
                idempotencyKey = "asg_submit_${asg.id}_${nextStatus}_$now",
                moduleName = "WORK_ASSIGNMENTS",
                tableName = OutboxTables.WORK_ASSIGNMENTS,
                operationType = "UPSERT",
                recordLegacyId = updatedAsg.id,
                payload = OutboxPayloadMappers.assignmentPayload(updatedAsg),
                actor = actor,
                nowMillis = now
            )

            if (!asg.requireQc) {
                unlockNextStageAndCompleteShoeIfDone(updatedAsg, actor, queuedOpIds, now)
                recordTechnicianEarningIfNeeded(updatedAsg, actor, queuedOpIds, now)
            }
        }

        val elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
        LocalSaveResult(updatedAsg, elapsed, queuedOpIds)
    }

    /**
     * 10. Local-First Reassign Assignment (Owner/Admin).
     */
    suspend fun reassignAssignment(
        assignmentId: String,
        newTechnician: Technician?,
        actor: PinAccount
    ): LocalSaveResult<WorkAssignmentEntity> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        if (actor.appRole == AppRole.TECHNICIAN) {
            throw SecurityException("Hanya Owner dan Admin yang dapat mengalihkan tugas teknisi.")
        }
        val now = System.currentTimeMillis()
        val queuedOpIds = mutableListOf<String>()
        lateinit var updatedAsg: WorkAssignmentEntity

        db.withTransaction {
            val asg = dao.getAssignmentById(assignmentId)
                ?: throw IllegalStateException("Tugas tidak ditemukan.")
            updatedAsg = if (newTechnician == null) {
                asg.copy(
                    status = AssignmentStatus.WAITING.name,
                    technicianId = null,
                    technicianName = null,
                    assignedToAccountId = null,
                    updatedAt = now
                )
            } else {
                asg.copy(
                    status = AssignmentStatus.CLAIMED.name,
                    technicianId = newTechnician.id,
                    technicianName = newTechnician.name,
                    assignedToAccountId = newTechnician.linkedAccountId,
                    updatedAt = now
                )
            }
            dao.upsertAssignment(updatedAsg)
            enqueueOutbox(
                ops = queuedOpIds,
                idempotencyKey = "asg_reassign_${asg.id}_${newTechnician?.id ?: "open"}_$now",
                moduleName = "WORK_ASSIGNMENTS",
                tableName = OutboxTables.WORK_ASSIGNMENTS,
                operationType = "UPSERT",
                recordLegacyId = updatedAsg.id,
                payload = OutboxPayloadMappers.assignmentPayload(updatedAsg),
                actor = actor,
                nowMillis = now
            )
        }

        val elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
        LocalSaveResult(updatedAsg, elapsed, queuedOpIds)
    }

    /**
     * 11. Local-First QC Inspection (Approve -> Unlock next stage + Technician Earning; Reject -> Rework).
     */
    suspend fun processQcInspection(
        assignmentId: String,
        approved: Boolean,
        notes: String?,
        rejectionReason: String?,
        actor: PinAccount
    ): LocalSaveResult<WorkAssignmentEntity> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        if (actor.appRole == AppRole.TECHNICIAN) {
            throw SecurityException("Hanya Owner dan Admin yang dapat melakukan inspeksi QC.")
        }
        val now = System.currentTimeMillis()
        val queuedOpIds = mutableListOf<String>()
        lateinit var updatedAsg: WorkAssignmentEntity

        db.withTransaction {
            val asg = dao.getAssignmentById(assignmentId)
                ?: throw IllegalStateException("Tugas tidak ditemukan.")
            val qcId = "qc_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val qcEntity = QcInspectionEntity(
                id = qcId,
                assignmentId = asg.id,
                shoeId = asg.shoeId,
                shoeCode = asg.shoeCode,
                serviceName = asg.serviceName,
                stageName = asg.stageName,
                technicianId = asg.technicianId ?: "unassigned",
                technicianName = asg.technicianName ?: "Teknisi",
                inspectorId = actor.id,
                inspectorName = actor.displayName,
                result = if (approved) "APPROVED" else "REJECTED",
                notes = notes?.trim()?.ifBlank { null },
                rejectionReason = if (!approved) rejectionReason?.trim()?.ifBlank { "Perlu perbaikan QC" } else null,
                evidencePhotoId = null,
                createdAt = now
            )
            dao.insertQcInspection(qcEntity)
            enqueueOutbox(
                ops = queuedOpIds,
                idempotencyKey = "qc_${qcEntity.id}",
                moduleName = "QC",
                tableName = OutboxTables.QC_INSPECTIONS,
                operationType = "UPSERT",
                recordLegacyId = qcEntity.id,
                payload = OutboxPayloadMappers.qcInspectionPayload(qcEntity),
                actor = actor,
                nowMillis = now
            )

            updatedAsg = if (approved) {
                asg.copy(
                    status = AssignmentStatus.APPROVED.name,
                    completedAtMillis = now,
                    qcRejectionReason = null,
                    updatedAt = now
                )
            } else {
                asg.copy(
                    status = AssignmentStatus.REWORK.name,
                    reworkCount = asg.reworkCount + 1L,
                    qcRejectionReason = qcEntity.rejectionReason,
                    updatedAt = now
                )
            }
            dao.upsertAssignment(updatedAsg)
            enqueueOutbox(
                ops = queuedOpIds,
                idempotencyKey = "asg_qc_${asg.id}_${updatedAsg.status}_$now",
                moduleName = "WORK_ASSIGNMENTS",
                tableName = OutboxTables.WORK_ASSIGNMENTS,
                operationType = "UPSERT",
                recordLegacyId = updatedAsg.id,
                payload = OutboxPayloadMappers.assignmentPayload(updatedAsg),
                actor = actor,
                nowMillis = now
            )

            if (approved) {
                unlockNextStageAndCompleteShoeIfDone(updatedAsg, actor, queuedOpIds, now)
                recordTechnicianEarningIfNeeded(updatedAsg, actor, queuedOpIds, now)
            }
        }

        val elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
        LocalSaveResult(updatedAsg, elapsed, queuedOpIds)
    }

    /**
     * 12. Local-First Order Deletion (Owner only) with DELETE outbox propagation.
     */
    suspend fun deleteOrderLocally(
        orderId: String,
        actor: PinAccount
    ): LocalSaveResult<OrderDeletionResult> = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        if (actor.appRole != AppRole.OWNER) {
            throw SecurityException("Hanya Owner yang diizinkan menghapus order.")
        }
        val now = System.currentTimeMillis()
        val queuedOpIds = mutableListOf<String>()
        var orderNumber = ""
        var deletedShoes = 0
        var deletedAsg = 0

        db.withTransaction {
            val order = dao.getOrderById(orderId)
                ?: throw IllegalStateException("Order tidak ditemukan.")
            orderNumber = order.orderNumber
            val shoes = dao.observeShoes().first().filter { it.orderId == orderId }
            val assignments = dao.observeAssignments().first().filter { it.orderId == orderId }
            deletedShoes = shoes.size
            deletedAsg = assignments.size

            dao.deleteAssignmentsByIds(assignments.map { it.id })
            dao.deleteShoesByIds(shoes.map { it.id })
            dao.deleteOrdersByIds(listOf(orderId))

            enqueueOutbox(
                ops = queuedOpIds,
                idempotencyKey = "ord_delete_${orderId}_$now",
                moduleName = "ORDERS",
                tableName = OutboxTables.ORDERS,
                operationType = "DELETE",
                recordLegacyId = orderId,
                payload = mapOf("legacy_id" to orderId),
                actor = actor,
                nowMillis = now
            )
        }

        val elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
        LocalSaveResult(
            data = OrderDeletionResult(
                deletedOrders = 1,
                deletedShoes = deletedShoes,
                deletedAssignments = deletedAsg,
                deletedOrderPhotos = 0,
                deletedWorkPhotos = 0,
                deletedQcInspections = 0,
                deletedStageHistory = 0,
                deletedWhatsAppLogs = 0
            ),
            localSaveDurationMs = elapsed,
            queuedOperationIds = queuedOpIds
        )
    }

    private suspend fun unlockNextStageAndCompleteShoeIfDone(
        completedAsg: WorkAssignmentEntity,
        actor: PinAccount,
        queuedOpIds: MutableList<String>,
        now: Long
    ) {
        val shoeAssignments = dao.getAssignmentsForShoe(completedAsg.shoeId).sortedBy { it.stageOrder }
        val nextLocked = shoeAssignments.firstOrNull {
            it.stageOrder > completedAsg.stageOrder && it.status == AssignmentStatus.LOCKED.name
        }
        val shoe = dao.getShoeById(completedAsg.shoeId) ?: return

        if (nextLocked != null) {
            val unlocked = nextLocked.copy(status = AssignmentStatus.WAITING.name, updatedAt = now)
            dao.upsertAssignment(unlocked)
            enqueueOutbox(
                ops = queuedOpIds,
                idempotencyKey = "asg_unlock_${unlocked.id}_$now",
                moduleName = "WORK_ASSIGNMENTS",
                tableName = OutboxTables.WORK_ASSIGNMENTS,
                operationType = "UPSERT",
                recordLegacyId = unlocked.id,
                payload = OutboxPayloadMappers.assignmentPayload(unlocked),
                actor = actor,
                nowMillis = now
            )
            val progressedShoe = shoe.copy(
                currentStageIndex = unlocked.stageOrder,
                status = ShoeStatus.IN_PROGRESS.name,
                updatedAt = now
            )
            dao.upsertShoe(progressedShoe)
            enqueueOutbox(
                ops = queuedOpIds,
                idempotencyKey = "shoe_stage_${progressedShoe.id}_$now",
                moduleName = "SHOES",
                tableName = OutboxTables.SHOES,
                operationType = "UPSERT",
                recordLegacyId = progressedShoe.id,
                payload = OutboxPayloadMappers.shoePayload(progressedShoe),
                actor = actor,
                nowMillis = now
            )
        } else {
            val allDone = shoeAssignments.all {
                it.id == completedAsg.id || it.status == AssignmentStatus.APPROVED.name
            }
            if (allDone) {
                val doneShoe = shoe.copy(
                    status = ShoeStatus.COMPLETED.name,
                    currentStageIndex = shoe.totalStages,
                    recognizedRevenueAtMillis = shoe.recognizedRevenueAtMillis ?: now,
                    updatedAt = now
                )
                dao.upsertShoe(doneShoe)
                enqueueOutbox(
                    ops = queuedOpIds,
                    idempotencyKey = "shoe_done_${doneShoe.id}_$now",
                    moduleName = "SHOES",
                    tableName = OutboxTables.SHOES,
                    operationType = "UPSERT",
                    recordLegacyId = doneShoe.id,
                    payload = OutboxPayloadMappers.shoePayload(doneShoe),
                    actor = actor,
                    nowMillis = now
                )

                // Check if all shoes in this order are completed -> mark the order complete.
                val order = dao.getOrderById(shoe.orderId)
                if (order != null) {
                    val orderShoes = dao.observeShoes().first().filter { it.orderId == order.id }
                    if (orderShoes.all { it.id == doneShoe.id || it.status == ShoeStatus.COMPLETED.name }) {
                        val readyOrder = order.copy(
                            status = OrderStatus.COMPLETED.name,
                            updatedAt = now
                        )
                        dao.upsertOrder(readyOrder)
                        enqueueOutbox(
                            ops = queuedOpIds,
                            idempotencyKey = "ord_ready_${readyOrder.id}_$now",
                            moduleName = "ORDERS",
                            tableName = OutboxTables.ORDERS,
                            operationType = "UPSERT",
                            recordLegacyId = readyOrder.id,
                            payload = OutboxPayloadMappers.orderPayload(readyOrder),
                            actor = actor,
                            nowMillis = now
                        )
                    }
                }
            }
        }
    }

    private suspend fun recordTechnicianEarningIfNeeded(
        asg: WorkAssignmentEntity,
        actor: PinAccount,
        queuedOpIds: MutableList<String>,
        now: Long
    ) {
        val techId = asg.technicianId ?: return
        if (asg.wageSnapshotRp <= 0L) return
        val earningId = "earn_${asg.id}" // deterministic ID prevents duplicate wage for same stage
        val earning = TechnicianEarningEntity(
            id = earningId,
            technicianId = techId,
            technicianName = asg.technicianName ?: "Teknisi",
            assignmentId = asg.id,
            shoeId = asg.shoeId,
            shoeCode = asg.shoeCode,
            serviceName = asg.serviceName,
            stageName = asg.stageName,
            amountRp = asg.wageSnapshotRp,
            periodMonth = Formatters.toPeriodMonth(now),
            payrollId = null,
            paidStatus = PaidStatus.UNPAID.name,
            earnedAtMillis = now,
            createdAt = now
        )
        dao.upsertEarning(earning)
        enqueueOutbox(
            ops = queuedOpIds,
            idempotencyKey = "earn_create_$earningId",
            moduleName = "PAYROLL",
            tableName = OutboxTables.TECHNICIAN_EARNINGS,
            operationType = "UPSERT",
            recordLegacyId = earning.id,
            payload = OutboxPayloadMappers.technicianEarningPayload(earning),
            actor = actor,
            nowMillis = now
        )
    }
}
