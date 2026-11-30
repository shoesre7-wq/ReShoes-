package com.example.data.remote

import android.content.Context
import com.example.data.AppRole
import com.example.data.AssignmentStatus
import com.example.data.CatalogInventoryResolver
import com.example.data.DefaultInventoryCatalog
import com.example.data.DefaultMasterData
import com.example.data.DrivePhotoCategory
import com.example.data.DriveRootSection
import com.example.data.InventoryMovementType
import com.example.data.MasterServiceItem
import com.example.data.NewShoeInput
import com.example.data.Order
import com.example.data.OrderPaymentStatus
import com.example.data.OrderPhotoDocType
import com.example.data.OrderStatus
import com.example.data.PaidStatus
import com.example.data.PendingOrderPhoto
import com.example.data.PhotoType
import com.example.data.PhotoUploadStatus
import com.example.data.PinAccount
import com.example.data.PosOrderBillingInput
import com.example.data.PrinterReceiptSettings
import com.example.data.ReShoesMasterCatalog
import com.example.data.ServiceCode
import com.example.data.ServiceTemplate
import com.example.data.Shoe
import com.example.data.ShoeStatus
import com.example.data.Technician
import com.example.data.WhatsAppDeliveryStatus
import com.example.data.WhatsAppTemplate
import com.example.data.WorkAssignment
import com.example.data.WorkPhoto
import com.example.util.Formatters
import com.example.util.OrderPhotoStorage
import com.example.util.PreparedWorkPhoto
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class CreatedOrderResult(
    val orderNumber: String,
    val orderId: String,
    val uploadTasks: List<OrderPhotoUploadTask>,
    val inventoryDeductionSummary: String? = null
)

/**
 * Cloud-first Firestore write operations for POS Orders, Shoe Photos,
 * Atomic Task Claiming, Work Progress, QC Inspection, Printer Settings & WhatsApp.
 */
class FirestoreOperationalWrites(
    private val central: FirestoreCentralRepository
) {
    private val db = central.firestore
    private val auth = central.auth

    private fun compactMap(vararg pairs: Pair<String, Any?>): Map<String, Any> =
        buildMap {
            for ((k, v) in pairs) {
                if (v != null) put(k, v)
            }
        }

    // --- 1. Atomic POS Order + Shoes + Assignments + Mandatory Photos Creation ---
    suspend fun createOrderWithShoes(
        actor: PinAccount,
        customerName: String,
        customerPhone: String,
        notes: String,
        deadlineMillis: Long,
        shoeInputs: List<NewShoeInput>,
        activeTemplates: List<ServiceTemplate>,
        billing: PosOrderBillingInput,
        appContext: Context?,
        initialPhotos: List<PendingOrderPhoto>,
        effectiveCatalogItems: List<MasterServiceItem> = ReShoesMasterCatalog.items
    ): Result<CreatedOrderResult> = withContext(Dispatchers.IO) {
        val writtenFiles = mutableListOf<File>()
        try {
            val uid = central.requireUid()
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang dapat membuat order baru."
            }
            require(customerName.isNotBlank()) { "Nama pelanggan wajib diisi." }
            require(shoeInputs.isNotEmpty()) { "Minimal 1 pasang sepatu wajib ditambahkan." }
            if (initialPhotos.isNotEmpty()) {
                val quotaError = OrderPhotoStorage.validateTransactionPhotoLimits(
                    existingCount = 0,
                    existingTotalBytes = 0L,
                    newPhotoSizes = initialPhotos.map { it.fileSizeBytes }
                )
                if (quotaError != null) throw IllegalArgumentException(quotaError)
                require(appContext != null) { "Penyimpanan foto perangkat tidak tersedia." }
            }

            val posSubtotalRp = shoeInputs.sumOf { it.posPriceRp.coerceAtLeast(0L) }
            val expressFeeRp = billing.expressFeeRp.coerceAtLeast(0L)
            val deliveryFeeRp = billing.deliveryFeeRp.coerceAtLeast(0L)
            val discountRp = billing.discountRp.coerceAtLeast(0L)
            val totalBillRp = (posSubtotalRp + expressFeeRp + deliveryFeeRp - discountRp).coerceAtLeast(0L)
            val paidNowRp = billing.amountPaidRp.coerceIn(0L, totalBillRp)
            val payStatus = when {
                totalBillRp > 0L && paidNowRp >= totalBillRp -> OrderPaymentStatus.PAID.name
                paidNowRp > 0L -> OrderPaymentStatus.DP.name
                else -> OrderPaymentStatus.UNPAID.name
            }

            val orderId = central.newCloudId("ord")
            val shoeIds = shoeInputs.map { central.newCloudId("sh") }
            val explicitPrimaryByShoeIdx = initialPhotos
                .groupBy { it.targetShoeIndex ?: 0 }
                .mapValues { (_, list) -> list.any { it.isPrimary } }
            val firstPhotoIdxByShoeIdx = mutableMapOf<Int, Boolean>()

            val uploadTasks = mutableListOf<OrderPhotoUploadTask>()
            // Stage compressed files locally first (NO Base64 written to Firestore); upload asynchronously AFTER tx commits
            val preparedPhotos = if (initialPhotos.isEmpty() || appContext == null) {
                emptyList()
            } else {
                initialPhotos.map { pending ->
                    val photoId = central.newCloudId("oph")
                    val savedPath = OrderPhotoStorage.persistToPrivateStorage(
                        context = appContext,
                        orderId = orderId,
                        photoId = photoId,
                        jpegBytes = pending.jpegBytes,
                        mimeType = pending.mimeType
                    )
                writtenFiles.add(File(savedPath))
                val localThumbPath = OrderPhotoStorage.persistThumbnailToPrivateStorage(
                    context = appContext,
                    photoId = photoId,
                    thumbBytes = pending.thumbnailBytes
                )
                if (localThumbPath != null) writtenFiles.add(File(localThumbPath))

                val resolvedShoeIdx = (pending.targetShoeIndex ?: 0).coerceIn(0, shoeIds.lastIndex)
                val targetShoeId = shoeIds[resolvedShoeIdx]
                val hasExplicitPrimaryForShoe = explicitPrimaryByShoeIdx[resolvedShoeIdx] == true
                val isFirstForShoe = firstPhotoIdxByShoeIdx.put(resolvedShoeIdx, true) == null
                val isPrimaryForShoe = if (hasExplicitPrimaryForShoe) pending.isPrimary else isFirstForShoe
                val cleanCaption = pending.caption.trim().take(200).ifBlank { "Sepatu #${resolvedShoeIdx + 1} - Kondisi Awal" }
                val driveCategory = DrivePhotoCategory.fromOrderDocType(pending.docType, cleanCaption)
                val driveFileName = GoogleDrivePathPolicy.deterministicFileName(photoId, pending.mimeType)

                val storagePath = OrderPhotoStorage.orderPhotoStoragePath(
                    WorkshopCloudConstants.WORKSHOP_ID,
                    orderId,
                    photoId,
                    pending.mimeType
                )
                val thumbnailPath = OrderPhotoStorage.orderPhotoThumbnailPath(
                    WorkshopCloudConstants.WORKSHOP_ID,
                    orderId,
                    photoId
                )
                uploadTasks.add(
                    OrderPhotoUploadTask(
                        photoId = photoId,
                        orderId = orderId,
                        localFilePath = savedPath,
                        localThumbPath = localThumbPath,
                        storagePath = storagePath,
                        thumbnailPath = thumbnailPath,
                        mimeType = pending.mimeType,
                        fileSizeBytes = pending.fileSizeBytes.coerceAtLeast(0L),
                        driveCategory = driveCategory,
                        rootSection = DriveRootSection.TRANSAKSI,
                        caption = cleanCaption
                    )
                )

                Pair(
                    photoId,
                    compactMap(
                        "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                        "orderId" to orderId,
                        "shoeId" to targetShoeId,
                        "filePath" to savedPath.take(300),
                        "thumbnailBase64" to "",
                        "driveFileName" to driveFileName,
                        "driveCategory" to driveCategory.folderName,
                        "storagePath" to storagePath,
                        "thumbnailPath" to thumbnailPath,
                        "uploadStatus" to PhotoUploadStatus.PENDING.name,
                        "retryCount" to 0L,
                        "mimeType" to pending.mimeType.take(50),
                        "fileSizeBytes" to pending.fileSizeBytes.coerceAtLeast(0L),
                        "docType" to pending.docType.name,
                        "isPrimary" to isPrimaryForShoe,
                        "caption" to cleanCaption,
                        "uploadedByUid" to uid,
                        "uploadedByName" to actor.displayName.take(80),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                }
            }

            val inventoryDeductions = CatalogInventoryResolver.aggregateOrderInventoryDeductions(
                shoes = shoeInputs,
                catalogItems = effectiveCatalogItems
            )
            val shoeIndicesByInvId = linkedMapOf<String, MutableList<Int>>()
            shoeInputs.forEachIndexed { idx, shoeInput ->
                val invId = CatalogInventoryResolver.resolveInventoryItemIdForShoe(shoeInput, effectiveCatalogItems)
                if (!invId.isNullOrBlank()) {
                    shoeIndicesByInvId.getOrPut(invId) { mutableListOf() }.add(idx)
                }
            }

            val settingsRef = db.collection("system_settings").document("settings_default")
            val (createdOrderNumber, invSummaryNote) = db.runTransaction { tx ->
                // Firestore requires ALL tx.get() calls BEFORE any tx.set()/tx.update()
                val settingsSnap = tx.get(settingsRef)
                val invSnaps = inventoryDeductions.keys.associateWith { invId ->
                    tx.get(db.collection("inventory_items").document(invId))
                }
                val currentSeq = (settingsSnap.get("orderSequence") as? Number)?.toLong() ?: 0L
                val nextSeq = currentSeq + 1L
                val orderNumber = String.format(Locale.US, "ORD-%04d", nextSeq)

                if (settingsSnap.exists()) {
                    tx.update(
                        settingsRef,
                        mapOf(
                            "orderSequence" to nextSeq,
                            "updatedByUid" to uid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    tx.set(
                        settingsRef,
                        mapOf(
                            "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                            "shopName" to "ReShoes Shoecare",
                            "maxActiveTasksPerTech" to 3L,
                            "orderSequence" to nextSeq,
                            "biMonthlyCycleMonths" to 2L,
                            "nextArchiveSchedule" to Formatters.nextArchiveScheduleLabel(),
                            "updatedByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                tx.set(
                    db.collection("orders").document(orderId),
                    compactMap(
                        "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                        "orderNumber" to orderNumber,
                        "customerName" to customerName.trim().take(100),
                        "customerPhone" to customerPhone.trim().take(40).ifBlank { null },
                        "notes" to notes.trim().take(500).ifBlank { null },
                        "status" to OrderStatus.OPEN.name,
                        "totalShoes" to shoeInputs.size.toLong(),
                        "archived" to false,
                        "deadlineMillis" to deadlineMillis.coerceAtLeast(0L),
                        "posSubtotalRp" to posSubtotalRp,
                        "expressFeeRp" to expressFeeRp,
                        "deliveryFeeRp" to deliveryFeeRp,
                        "discountRp" to discountRp,
                        "totalBillRp" to totalBillRp,
                        "downPaymentRp" to paidNowRp,
                        "amountPaidRp" to paidNowRp,
                        "paymentStatus" to payStatus,
                        "paymentMethod" to billing.paymentMethod.trim().take(40).ifBlank { null },
                        "orderSource" to billing.orderSource.name,
                        "createdByUid" to uid,
                        "updatedByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                shoeInputs.forEachIndexed { idx, input ->
                    val shoeId = shoeIds[idx]
                    val shoeCode = String.format(Locale.US, "RS-%04d-%02d", nextSeq, idx + 1)
                    val template = activeTemplates.firstOrNull { it.id == input.serviceCatalogCode }
                        ?: activeTemplates.firstOrNull { it.code == input.serviceCode.name }
                    val stages = template?.parsedStages()?.filter { it.active }
                        ?: DefaultMasterData.defaultServiceTemplates()
                            .first { it.first == input.serviceCode }.second.second
                    val qrPayload = "RESHOES|$orderNumber|$shoeCode|${input.serviceCode.name}"
                    val displayServiceName = input.catalogDisplayName.ifBlank {
                        template?.name ?: input.serviceCode.displayName
                    }.take(100)

                    tx.set(
                        db.collection("shoes").document(shoeId),
                        compactMap(
                            "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                            "orderId" to orderId,
                            "orderNumber" to orderNumber,
                            "shoeCode" to shoeCode,
                            "customerName" to customerName.trim().take(100),
                            "brand" to input.brand.trim().take(80),
                            "model" to input.model.trim().take(80).ifBlank { null },
                            "color" to input.color.trim().take(50).ifBlank { null },
                            "material" to input.material.trim().take(60).ifBlank { null },
                            "serviceCode" to input.serviceCode.name,
                            "serviceName" to displayServiceName,
                            "templateId" to (template?.id ?: "tpl_${input.serviceCode.name.lowercase(Locale.US)}"),
                            "templateVersion" to (template?.version ?: 1L),
                            "initialConditionNotes" to input.initialConditionNotes.trim().take(500).ifBlank { null },
                            "qrPayload" to qrPayload.take(200),
                            "status" to ShoeStatus.WAITING.name,
                            "currentStageIndex" to 0L,
                            "totalStages" to stages.size.toLong().coerceAtLeast(1L),
                            "archived" to false,
                            "deadlineMillis" to deadlineMillis.coerceAtLeast(0L),
                            "serviceCatalogCode" to input.serviceCatalogCode.take(60),
                            "financialCategory" to input.financialCategory.name,
                            "posPriceRp" to input.posPriceRp.coerceAtLeast(0L),
                            "directMaterialCostRp" to input.directMaterialCostRp.coerceAtLeast(0L),
                            "updatedByUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )

                    val summaryText = listOfNotNull(
                        input.brand.trim().takeIf { it.isNotBlank() },
                        input.model.trim().takeIf { it.isNotBlank() },
                        input.color.trim().takeIf { it.isNotBlank() }
                    ).joinToString(" • ").take(140)

                    stages.forEachIndexed { stageIdx, st ->
                        val asgId = central.newCloudId("asg")
                        tx.set(
                            db.collection("work_assignments").document(asgId),
                            compactMap(
                                "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                                "orderId" to orderId,
                                "orderNumber" to orderNumber,
                                "shoeId" to shoeId,
                                "shoeCode" to shoeCode,
                                "shoeSummary" to summaryText.ifBlank { null },
                                "serviceCode" to input.serviceCode.name,
                                "serviceName" to displayServiceName,
                                "stageCode" to st.stageCode.take(50),
                                "stageName" to st.name.take(80),
                                "stageOrder" to stageIdx.toLong(),
                                "requiredSkill" to st.requiredSkill.take(50),
                                "estimatedMinutes" to st.estimatedMinutes.coerceAtLeast(1L),
                                "wageSnapshotRp" to st.tariffRp.coerceAtLeast(0L),
                                "requireQc" to st.requireQc,
                                "requirePhotoBefore" to st.requirePhotoBefore,
                                "requirePhotoProcess" to st.requirePhotoProcess,
                                "requirePhotoAfter" to st.requirePhotoAfter,
                                "status" to if (stageIdx == 0) AssignmentStatus.WAITING.name else AssignmentStatus.LOCKED.name,
                                "reworkCount" to 0L,
                                "photoCount" to 0L,
                                "archived" to false,
                                "deadlineMillis" to deadlineMillis.coerceAtLeast(0L),
                                "updatedByUid" to uid,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }

                preparedPhotos.forEach { (photoId, photoMap) ->
                    tx.set(db.collection("order_photos").document(photoId), photoMap)
                }

                // Atomic automatic inventory stock-out for services linked to inventory items (e.g., Custom Sole - Vibram)
                val stockNoteParts = mutableListOf<String>()
                inventoryDeductions.forEach { (invId, qtyUsedInt) ->
                    val qtyUsed = qtyUsedInt.toLong().coerceAtLeast(1L)
                    val invRef = db.collection("inventory_items").document(invId)
                    val invSnap = invSnaps[invId]
                    val fallbackItem = DefaultInventoryCatalog.findById(invId)
                    val itemName = invSnap?.getString("name")?.takeIf { it.isNotBlank() }
                        ?: fallbackItem?.name
                        ?: invId
                    val itemUnit = invSnap?.getString("unit")?.takeIf { it.isNotBlank() }
                        ?: fallbackItem?.unit
                        ?: "pasang"
                    val unitCostRp = (invSnap?.get("unitCostRp") as? Number)?.toLong()?.coerceAtLeast(0L)
                        ?: fallbackItem?.unitCostRp
                        ?: 0L
                    val reorderLevel = (invSnap?.get("reorderLevel") as? Number)?.toLong()?.coerceAtLeast(0L)
                        ?: fallbackItem?.reorderLevel
                        ?: 2L
                    val stockBefore = if (invSnap != null && invSnap.exists()) {
                        (invSnap.get("currentStock") as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L
                    } else {
                        0L
                    }
                    val stockAfter = (stockBefore - qtyUsed).coerceAtLeast(0L)

                    if (invSnap != null && invSnap.exists()) {
                        tx.update(
                            invRef,
                            mapOf(
                                "currentStock" to stockAfter,
                                "updatedByUid" to uid,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    } else {
                        tx.set(
                            invRef,
                            compactMap(
                                "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                                "skuCode" to (fallbackItem?.skuCode ?: invId).take(64),
                                "name" to itemName.take(100),
                                "category" to (fallbackItem?.category ?: "Custom Sole").take(60),
                                "unit" to itemUnit.take(30),
                                "currentStock" to stockAfter,
                                "reorderLevel" to reorderLevel.coerceIn(0L, 100_000L),
                                "reorderTargetQty" to (fallbackItem?.reorderTargetQty ?: 5L).coerceIn(0L, 100_000L),
                                "unitCostRp" to unitCostRp.coerceIn(0L, 100_000_000L),
                                "active" to true,
                                "updatedByUid" to uid,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }

                    val matchedCodes = shoeIndicesByInvId[invId]
                        .orEmpty()
                        .joinToString(", ") { idx -> String.format(Locale.US, "RS-%04d-%02d", nextSeq, idx + 1) }
                        .take(60)
                        .ifBlank { null }

                    val movId = central.newCloudId("invmov")
                    tx.set(
                        db.collection("inventory_movements").document(movId),
                        compactMap(
                            "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                            "itemId" to invId,
                            "itemName" to itemName.take(100),
                            "movementType" to InventoryMovementType.STOCK_OUT_ORDER.name,
                            "quantityDelta" to -qtyUsed,
                            "stockBefore" to stockBefore,
                            "stockAfter" to stockAfter,
                            "unitCostRp" to unitCostRp.coerceIn(0L, 100_000_000L),
                            "referenceOrderId" to orderId,
                            "referenceOrderNumber" to orderNumber,
                            "referenceShoeCode" to matchedCodes,
                            "notes" to "Stok keluar otomatis Order $orderNumber (${customerName.trim()})".take(300),
                            "actorUid" to uid,
                            "actorName" to actor.displayName.take(80),
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )

                    val alertText = when {
                        stockAfter <= 0L -> "$itemName -$qtyUsed (HABIS, segera reorder!)"
                        stockAfter <= reorderLevel -> "$itemName -$qtyUsed (sisa $stockAfter, perlu reorder)"
                        else -> "$itemName -$qtyUsed (sisa $stockAfter)"
                    }
                    stockNoteParts.add(alertText)
                }

                val stockSummary = stockNoteParts.takeIf { it.isNotEmpty() }?.joinToString("; ")
                val auditInvSuffix = if (!stockSummary.isNullOrBlank()) " • Stok: $stockSummary" else ""

                tx.set(
                    db.collection("audit_logs").document(central.newCloudId("log")),
                    central.buildAuditMap(
                        actorUid = uid,
                        actorName = actor.displayName,
                        actorRole = actor.role,
                        action = "ORDER_CREATED",
                        entityType = "orders",
                        entityId = orderId,
                        details = "Order POS $orderNumber untuk ${customerName.trim()} (${shoeInputs.size} sepatu, ${preparedPhotos.size} foto, Tagihan ${Formatters.formatRupiah(totalBillRp)}, Bayar ${Formatters.formatRupiah(paidNowRp)} [$payStatus])$auditInvSuffix"
                    )
                )

                Pair(orderNumber, stockSummary)
            }.await()

            Result.success(
                CreatedOrderResult(
                    orderNumber = createdOrderNumber,
                    orderId = orderId,
                    uploadTasks = uploadTasks,
                    inventoryDeductionSummary = invSummaryNote
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            writtenFiles.forEach { runCatching { it.delete() } }
            handleFirestoreError(e, FirestoreOperationType.CREATE, "orders", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    // --- 2. POS Payment Settlement ---
    suspend fun recordOrderPosPayment(
        actor: PinAccount,
        order: Order,
        additionalAmountRp: Long,
        paymentMethod: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang dapat mencatat pembayaran order POS."
            }
            require(additionalAmountRp > 0L) { "Nominal pembayaran harus lebih dari Rp0." }

            val orderRef = db.collection("orders").document(order.id)
            db.runTransaction { tx ->
                val snap = tx.get(orderRef)
                if (!snap.exists()) throw IllegalStateException("Order tidak ditemukan di server.")
                val totalBill = (snap.get("totalBillRp") as? Number)?.toLong() ?: 0L
                val currentPaid = (snap.get("amountPaidRp") as? Number)?.toLong() ?: 0L
                val remaining = (totalBill - currentPaid).coerceAtLeast(0L)
                require(additionalAmountRp <= remaining) {
                    "Nominal melebihi sisa tagihan (${Formatters.formatRupiah(remaining)})."
                }
                val newPaid = currentPaid + additionalAmountRp
                val newStatus = if (newPaid >= totalBill && totalBill > 0L) {
                    OrderPaymentStatus.PAID.name
                } else {
                    OrderPaymentStatus.DP.name
                }
                val updates = mutableMapOf<String, Any>(
                    "amountPaidRp" to newPaid,
                    "paymentStatus" to newStatus,
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                val cleanMethod = paymentMethod.trim().take(40)
                if (cleanMethod.isNotBlank()) updates["paymentMethod"] = cleanMethod

                tx.update(orderRef, updates)
                tx.set(
                    db.collection("audit_logs").document(central.newCloudId("log")),
                    central.buildAuditMap(
                        actorUid = uid,
                        actorName = actor.displayName,
                        actorRole = actor.role,
                        action = "POS_ORDER_PAID",
                        entityType = "orders",
                        entityId = order.id,
                        details = "Pembayaran POS ${order.orderNumber}: +${Formatters.formatRupiah(additionalAmountRp)} ($cleanMethod) • Total ${Formatters.formatRupiah(newPaid)}/${Formatters.formatRupiah(totalBill)} [$newStatus]"
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.UPDATE, "orders/${order.id}", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    // --- 3. Shoe Price & Direct Material Cost Update ---
    suspend fun updateShoeFinancials(
        actor: PinAccount,
        shoe: Shoe,
        posPriceRp: Long,
        directMaterialCostRp: Long
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang dapat memperbarui harga/biaya bahan sepatu."
            }
            require(posPriceRp >= 0L && directMaterialCostRp >= 0L) {
                "Harga layanan dan biaya bahan langsung tidak boleh negatif."
            }

            val shoeRef = db.collection("shoes").document(shoe.id)
            val orderRef = db.collection("orders").document(shoe.orderId)
            db.runTransaction { tx ->
                val shoeSnap = tx.get(shoeRef)
                val orderSnap = tx.get(orderRef)
                if (!shoeSnap.exists()) throw IllegalStateException("Data sepatu tidak ditemukan.")
                val oldPrice = (shoeSnap.get("posPriceRp") as? Number)?.toLong() ?: 0L
                val oldMaterial = (shoeSnap.get("directMaterialCostRp") as? Number)?.toLong() ?: 0L

                tx.update(
                    shoeRef,
                    mapOf(
                        "posPriceRp" to posPriceRp,
                        "directMaterialCostRp" to directMaterialCostRp,
                        "updatedByUid" to uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                if (oldPrice != posPriceRp && orderSnap.exists()) {
                    val delta = posPriceRp - oldPrice
                    val oldSub = (orderSnap.get("posSubtotalRp") as? Number)?.toLong() ?: 0L
                    val expFee = (orderSnap.get("expressFeeRp") as? Number)?.toLong() ?: 0L
                    val delFee = (orderSnap.get("deliveryFeeRp") as? Number)?.toLong() ?: 0L
                    val disc = (orderSnap.get("discountRp") as? Number)?.toLong() ?: 0L
                    val paid = (orderSnap.get("amountPaidRp") as? Number)?.toLong() ?: 0L
                    val newSub = (oldSub + delta).coerceAtLeast(0L)
                    val newTotal = (newSub + expFee + delFee - disc).coerceAtLeast(0L)
                    val newPayStatus = when {
                        newTotal > 0L && paid >= newTotal -> OrderPaymentStatus.PAID.name
                        paid > 0L -> OrderPaymentStatus.DP.name
                        else -> OrderPaymentStatus.UNPAID.name
                    }
                    tx.update(
                        orderRef,
                        mapOf(
                            "posSubtotalRp" to newSub,
                            "totalBillRp" to newTotal,
                            "paymentStatus" to newPayStatus,
                            "updatedByUid" to uid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                tx.set(
                    db.collection("audit_logs").document(central.newCloudId("log")),
                    central.buildAuditMap(
                        actorUid = uid,
                        actorName = actor.displayName,
                        actorRole = actor.role,
                        action = "SHOE_FINANCIALS_UPDATED",
                        entityType = "shoes",
                        entityId = shoe.id,
                        details = "${shoe.shoeCode}: Harga ${Formatters.formatRupiah(oldPrice)}→${Formatters.formatRupiah(posPriceRp)}, Bahan ${Formatters.formatRupiah(oldMaterial)}→${Formatters.formatRupiah(directMaterialCostRp)}"
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.UPDATE, "shoes/${shoe.id}", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    // --- 4. Add Photos to Existing Order (Metadata -> Async Storage Upload) ---
    suspend fun addPhotosToOrder(
        context: Context,
        actor: PinAccount,
        orderId: String,
        orderNumber: String,
        shoeId: String?,
        pendingPhotos: List<PendingOrderPhoto>,
        existingHasPrimary: Boolean,
        existingPhotoCount: Int = 0,
        existingTotalBytes: Long = 0L
    ): Result<List<OrderPhotoUploadTask>> = withContext(Dispatchers.IO) {
        val writtenFiles = mutableListOf<File>()
        try {
            val uid = central.requireUid()
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang dapat menambah foto order."
            }
            require(pendingPhotos.isNotEmpty()) { "Pilih minimal 1 foto untuk ditambahkan." }
            val quotaError = OrderPhotoStorage.validateTransactionPhotoLimits(
                existingCount = existingPhotoCount,
                existingTotalBytes = existingTotalBytes,
                newPhotoSizes = pendingPhotos.map { it.fileSizeBytes }
            )
            if (quotaError != null) throw IllegalArgumentException(quotaError)

            val uploadTasks = mutableListOf<OrderPhotoUploadTask>()
            val batch = db.batch()
            pendingPhotos.forEachIndexed { idx, pending ->
                val photoId = central.newCloudId("oph")
                val path = OrderPhotoStorage.persistToPrivateStorage(
                    context = context,
                    orderId = orderId,
                    photoId = photoId,
                    jpegBytes = pending.jpegBytes,
                    mimeType = pending.mimeType
                )
                writtenFiles.add(File(path))
                val localThumbPath = OrderPhotoStorage.persistThumbnailToPrivateStorage(
                    context = context,
                    photoId = photoId,
                    thumbBytes = pending.thumbnailBytes
                )
                if (localThumbPath != null) writtenFiles.add(File(localThumbPath))

                val cleanCaption = pending.caption.trim().take(200).ifBlank { "Dokumentasi Order $orderNumber" }
                val driveCategory = DrivePhotoCategory.fromOrderDocType(pending.docType, cleanCaption)
                val driveFileName = GoogleDrivePathPolicy.deterministicFileName(photoId, pending.mimeType)

                val storagePath = OrderPhotoStorage.orderPhotoStoragePath(
                    WorkshopCloudConstants.WORKSHOP_ID,
                    orderId,
                    photoId,
                    pending.mimeType
                )
                val thumbnailPath = OrderPhotoStorage.orderPhotoThumbnailPath(
                    WorkshopCloudConstants.WORKSHOP_ID,
                    orderId,
                    photoId
                )
                uploadTasks.add(
                    OrderPhotoUploadTask(
                        photoId = photoId,
                        orderId = orderId,
                        localFilePath = path,
                        localThumbPath = localThumbPath,
                        storagePath = storagePath,
                        thumbnailPath = thumbnailPath,
                        mimeType = pending.mimeType,
                        fileSizeBytes = pending.fileSizeBytes.coerceAtLeast(0L),
                        driveCategory = driveCategory,
                        rootSection = DriveRootSection.TRANSAKSI,
                        caption = cleanCaption
                    )
                )
                batch.set(
                    db.collection("order_photos").document(photoId),
                    compactMap(
                        "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                        "orderId" to orderId,
                        "shoeId" to shoeId,
                        "filePath" to path.take(300),
                        "thumbnailBase64" to "",
                        "driveFileName" to driveFileName,
                        "driveCategory" to driveCategory.folderName,
                        "storagePath" to storagePath,
                        "thumbnailPath" to thumbnailPath,
                        "uploadStatus" to PhotoUploadStatus.PENDING.name,
                        "retryCount" to 0L,
                        "mimeType" to pending.mimeType.take(50),
                        "fileSizeBytes" to pending.fileSizeBytes.coerceAtLeast(0L),
                        "docType" to pending.docType.name,
                        "isPrimary" to (!existingHasPrimary && (pending.isPrimary || idx == 0)),
                        "caption" to cleanCaption,
                        "uploadedByUid" to uid,
                        "uploadedByName" to actor.displayName.take(80),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.set(
                db.collection("audit_logs").document(central.newCloudId("log")),
                central.buildAuditMap(
                    actorUid = uid,
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "ORDER_PHOTO_ADDED",
                    entityType = "order_photos",
                    entityId = orderId,
                    details = "${pendingPhotos.size} foto ditambahkan ke order $orderNumber"
                )
            )
            batch.commit().await()
            Result.success(uploadTasks)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            writtenFiles.forEach { runCatching { it.delete() } }
            handleFirestoreError(e, FirestoreOperationType.CREATE, "order_photos", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    // --- 5. Atomic Task Claim (Prevents Double-Claim Across Devices) ---
    suspend fun claimAssignment(
        actor: PinAccount,
        assignment: WorkAssignment,
        technician: Technician,
        activeCountForTech: Int,
        globalMaxTasks: Long
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            if (actor.appRole == AppRole.TECHNICIAN && actor.linkedTechnicianId != technician.id) {
                throw SecurityException("Teknisi hanya dapat mengambil tugas untuk akunnya sendiri.")
            }
            require(technician.active) { "Teknisi ${technician.name} tidak aktif." }
            val limit = minOf(technician.maxActiveTasks, globalMaxTasks)
            require(activeCountForTech < limit) {
                "${technician.name} sudah mencapai batas maksimal $limit tugas aktif bersamaan."
            }
            if (technician.skills.isNotEmpty() && assignment.requiredSkill !in technician.skills) {
                throw IllegalStateException(
                    "${technician.name} belum memiliki keahlian ${ServiceCode.safeFrom(assignment.requiredSkill).displayName}."
                )
            }

            val asgRef = db.collection("work_assignments").document(assignment.id)
            val shoeRef = db.collection("shoes").document(assignment.shoeId)
            val orderRef = db.collection("orders").document(assignment.orderId)

            db.runTransaction { tx ->
                val asgSnap = tx.get(asgRef)
                val shoeSnap = tx.get(shoeRef)
                val orderSnap = tx.get(orderRef)
                if (!asgSnap.exists()) throw IllegalStateException("Tugas tidak ditemukan di server.")
                val curStatus = asgSnap.getString("status")
                if (curStatus != AssignmentStatus.WAITING.name) {
                    throw IllegalStateException("Tugas ini sudah diambil oleh teknisi lain.")
                }

                val assignedUid = if (actor.appRole == AppRole.TECHNICIAN) uid else (technician.linkedAccountId ?: uid)
                tx.update(
                    asgRef,
                    mapOf(
                        "status" to AssignmentStatus.CLAIMED.name,
                        "technicianId" to technician.id,
                        "technicianName" to technician.name.take(80),
                        "assignedToUid" to assignedUid,
                        "updatedByUid" to uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (shoeSnap.exists()) {
                    tx.update(
                        shoeRef,
                        mapOf(
                            "status" to ShoeStatus.IN_PROGRESS.name,
                            "updatedByUid" to uid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                if (orderSnap.exists() && orderSnap.getString("status") == OrderStatus.OPEN.name) {
                    tx.update(
                        orderRef,
                        mapOf(
                            "status" to OrderStatus.IN_PROGRESS.name,
                            "updatedByUid" to uid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                tx.set(
                    db.collection("audit_logs").document(central.newCloudId("log")),
                    central.buildAuditMap(
                        actorUid = uid,
                        actorName = actor.displayName,
                        actorRole = actor.role,
                        action = "TASK_CLAIMED",
                        entityType = "work_assignments",
                        entityId = assignment.id,
                        details = "${assignment.shoeCode} - ${assignment.stageName} diambil oleh ${technician.name}"
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.UPDATE, "work_assignments/${assignment.id}", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    // --- 6. Start Assignment (Transactional conflict guard) ---
    suspend fun startAssignment(actor: PinAccount, assignment: WorkAssignment): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val uid = central.requireUid()
                if (actor.appRole == AppRole.TECHNICIAN && actor.linkedTechnicianId != assignment.technicianId) {
                    throw SecurityException("Anda hanya dapat memulai tugas milik Anda sendiri.")
                }
                val now = System.currentTimeMillis()
                val asgRef = db.collection("work_assignments").document(assignment.id)
                val shoeRef = db.collection("shoes").document(assignment.shoeId)

                db.runTransaction { tx ->
                    val asgSnap = tx.get(asgRef)
                    val shoeSnap = tx.get(shoeRef)
                    if (!asgSnap.exists()) throw IllegalStateException("Tugas tidak ditemukan di server.")
                    val serverStatus = asgSnap.getString("status").orEmpty()
                    if (serverStatus !in listOf(AssignmentStatus.CLAIMED.name, AssignmentStatus.REWORK.name)) {
                        throw IllegalStateException(
                            "Konflik status: tugas saat ini berstatus $serverStatus (mungkin sudah diperbarui pengguna lain)."
                        )
                    }
                    val serverTechId = asgSnap.getString("technicianId")
                    if (actor.appRole == AppRole.TECHNICIAN && serverTechId != actor.linkedTechnicianId) {
                        throw SecurityException("Tugas ini telah dipindahkan ke teknisi lain.")
                    }

                    tx.update(
                        asgRef,
                        mapOf(
                            "status" to AssignmentStatus.IN_PROGRESS.name,
                            "startedAtMillis" to ((asgSnap.get("startedAtMillis") as? Number)?.toLong() ?: now),
                            "updatedByUid" to uid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    if (shoeSnap.exists()) {
                        tx.update(
                            shoeRef,
                            mapOf(
                                "status" to ShoeStatus.IN_PROGRESS.name,
                                "updatedByUid" to uid,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                    tx.set(
                        db.collection("stage_progress_history").document(central.newCloudId("sthist")),
                        compactMap(
                            "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                            "orderId" to assignment.orderId,
                            "orderNumber" to assignment.orderNumber,
                            "shoeId" to assignment.shoeId,
                            "shoeCode" to assignment.shoeCode,
                            "assignmentId" to assignment.id,
                            "stageCode" to assignment.stageCode,
                            "stageName" to assignment.stageName,
                            "previousStatus" to serverStatus,
                            "newStatus" to AssignmentStatus.IN_PROGRESS.name,
                            "actorUid" to uid,
                            "actorName" to actor.displayName.take(80),
                            "notes" to "Teknisi memulai pengerjaan tahap ${assignment.stageName}",
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                    tx.set(
                        db.collection("audit_logs").document(central.newCloudId("log")),
                        central.buildAuditMap(
                            actorUid = uid,
                            actorName = actor.displayName,
                            actorRole = actor.role,
                            action = "TASK_STARTED",
                            entityType = "work_assignments",
                            entityId = assignment.id,
                            details = "Pengerjaan ${assignment.shoeCode} - ${assignment.stageName} dimulai"
                        )
                    )
                }.await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, FirestoreOperationType.UPDATE, "work_assignments/${assignment.id}", auth)
                Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
            }
        }

    // --- 7. Upload Work Photo (Metadata -> Async Firebase Storage Upload, ZERO Base64) ---
    suspend fun uploadWorkPhoto(
        context: Context,
        actor: PinAccount,
        assignment: WorkAssignment,
        photoType: PhotoType,
        preparedPhoto: PreparedWorkPhoto,
        caption: String
    ): Result<WorkPhotoUploadTask> = withContext(Dispatchers.IO) {
        val writtenFiles = mutableListOf<File>()
        try {
            val uid = central.requireUid()
            require(preparedPhoto.fileSizeBytes in 1L..OrderPhotoStorage.MAX_COMPRESSED_PHOTO_BYTES) {
                "Ukuran foto melebihi batas maksimal 2 MB setelah kompresi."
            }
            val photoId = central.newCloudId("pho")
            val localFilePath = OrderPhotoStorage.persistWorkPhotoToPrivateStorage(
                context = context,
                assignmentId = assignment.id,
                photoId = photoId,
                imageBytes = preparedPhoto.imageBytes,
                mimeType = preparedPhoto.mimeType
            )
            writtenFiles.add(File(localFilePath))
            val localThumbPath = OrderPhotoStorage.persistThumbnailToPrivateStorage(
                context = context,
                photoId = photoId,
                thumbBytes = preparedPhoto.thumbnailBytes
            )
            if (localThumbPath != null) writtenFiles.add(File(localThumbPath))

            val driveCategory = DrivePhotoCategory.fromWorkPhotoType(photoType)
            val rootSection = if (photoType == PhotoType.PAYROLL_RECEIPT) {
                DriveRootSection.BUKTI_TRANSAKSI
            } else {
                DriveRootSection.TRANSAKSI
            }
            val transactionId = assignment.orderId.ifBlank { assignment.id }
            val driveFileName = GoogleDrivePathPolicy.deterministicFileName(photoId, preparedPhoto.mimeType)
            val cleanCaption = caption.trim().take(200).ifBlank { null }

            val storagePath = OrderPhotoStorage.workPhotoStoragePath(
                WorkshopCloudConstants.WORKSHOP_ID,
                assignment.id,
                photoId,
                preparedPhoto.mimeType
            )
            val thumbnailPath = OrderPhotoStorage.workPhotoThumbnailPath(
                WorkshopCloudConstants.WORKSHOP_ID,
                assignment.id,
                photoId
            )

            val batch = db.batch()
            batch.set(
                db.collection("work_photos").document(photoId),
                compactMap(
                    "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                    "assignmentId" to assignment.id,
                    "transactionId" to transactionId,
                    "shoeId" to assignment.shoeId,
                    "shoeCode" to assignment.shoeCode,
                    "photoType" to photoType.name,
                    "imageBase64" to "",
                    "driveFileName" to driveFileName,
                    "driveCategory" to driveCategory.folderName,
                    "storagePath" to storagePath,
                    "thumbnailPath" to thumbnailPath,
                    "localFilePath" to localFilePath.take(300),
                    "mimeType" to preparedPhoto.mimeType.take(50),
                    "fileSizeBytes" to preparedPhoto.fileSizeBytes,
                    "uploadStatus" to PhotoUploadStatus.PENDING.name,
                    "retryCount" to 0L,
                    "caption" to cleanCaption,
                    "uploadedByUid" to uid,
                    "uploadedByName" to actor.displayName.take(80),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("work_assignments").document(assignment.id),
                mapOf(
                    "photoCount" to FieldValue.increment(1L),
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(
                WorkPhotoUploadTask(
                    photoId = photoId,
                    assignmentId = assignment.id,
                    transactionId = transactionId,
                    localFilePath = localFilePath,
                    localThumbPath = localThumbPath,
                    storagePath = storagePath,
                    thumbnailPath = thumbnailPath,
                    mimeType = preparedPhoto.mimeType,
                    fileSizeBytes = preparedPhoto.fileSizeBytes,
                    driveCategory = driveCategory,
                    rootSection = rootSection,
                    caption = cleanCaption
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            writtenFiles.forEach { runCatching { it.delete() } }
            handleFirestoreError(e, FirestoreOperationType.CREATE, "work_photos", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    // --- 8. Submit Assignment to QC (Transactional conflict guard) ---
    suspend fun submitAssignmentToQc(
        actor: PinAccount,
        assignment: WorkAssignment,
        workNotes: String,
        photosForAssignment: List<WorkPhoto>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            if (actor.appRole == AppRole.TECHNICIAN && actor.linkedTechnicianId != assignment.technicianId) {
                throw SecurityException("Anda hanya dapat mengirim tugas milik Anda sendiri ke QC.")
            }
            // Work documentation photos are optional; technicians may submit with or without photos.

            val now = System.currentTimeMillis()
            val cleanNotes = workNotes.trim().take(600).ifBlank { assignment.workNotes }
            val asgRef = db.collection("work_assignments").document(assignment.id)
            val shoeRef = db.collection("shoes").document(assignment.shoeId)

            db.runTransaction { tx ->
                val asgSnap = tx.get(asgRef)
                val shoeSnap = tx.get(shoeRef)
                if (!asgSnap.exists()) throw IllegalStateException("Tugas tidak ditemukan di server.")
                val serverStatus = asgSnap.getString("status").orEmpty()
                if (serverStatus !in listOf(AssignmentStatus.IN_PROGRESS.name, AssignmentStatus.REWORK.name)) {
                    throw IllegalStateException(
                        "Konflik status: tugas saat ini berstatus $serverStatus dan tidak dapat dikirim ke QC."
                    )
                }
                val serverTechId = asgSnap.getString("technicianId")
                if (actor.appRole == AppRole.TECHNICIAN && serverTechId != actor.linkedTechnicianId) {
                    throw SecurityException("Tugas ini telah dipindahkan ke teknisi lain.")
                }

                val asgUpdate = mutableMapOf<String, Any>(
                    "status" to AssignmentStatus.PENDING_QC.name,
                    "completedAtMillis" to now,
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (!cleanNotes.isNullOrBlank()) asgUpdate["workNotes"] = cleanNotes

                tx.update(asgRef, asgUpdate)
                if (shoeSnap.exists()) {
                    tx.update(
                        shoeRef,
                        mapOf(
                            "status" to ShoeStatus.PENDING_QC.name,
                            "updatedByUid" to uid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                tx.set(
                    db.collection("stage_progress_history").document(central.newCloudId("sthist")),
                    compactMap(
                        "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                        "orderId" to assignment.orderId,
                        "orderNumber" to assignment.orderNumber,
                        "shoeId" to assignment.shoeId,
                        "shoeCode" to assignment.shoeCode,
                        "assignmentId" to assignment.id,
                        "stageCode" to assignment.stageCode,
                        "stageName" to assignment.stageName,
                        "previousStatus" to serverStatus,
                        "newStatus" to AssignmentStatus.PENDING_QC.name,
                        "actorUid" to uid,
                        "actorName" to actor.displayName.take(80),
                        "notes" to (cleanNotes?.take(500) ?: "Tahap ${assignment.stageName} selesai & dikirim ke QC"),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    db.collection("audit_logs").document(central.newCloudId("log")),
                    central.buildAuditMap(
                        actorUid = uid,
                        actorName = actor.displayName,
                        actorRole = actor.role,
                        action = "TASK_SUBMITTED_QC",
                        entityType = "work_assignments",
                        entityId = assignment.id,
                        details = "${assignment.shoeCode} - ${assignment.stageName} dikirim ke antrean Quality Control"
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.UPDATE, "work_assignments/${assignment.id}", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    // --- 9. Reassign Assignment (Owner / Admin) ---
    suspend fun reassignAssignment(
        actor: PinAccount,
        assignment: WorkAssignment,
        newTech: Technician,
        reason: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang dapat memindahkan tugas teknisi."
            }
            val updates = mutableMapOf<String, Any>(
                "technicianId" to newTech.id,
                "technicianName" to newTech.name.take(80),
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!newTech.linkedAccountId.isNullOrBlank()) {
                updates["assignedToUid"] = newTech.linkedAccountId
            }

            val batch = db.batch()
            batch.update(db.collection("work_assignments").document(assignment.id), updates)
            batch.set(
                db.collection("audit_logs").document(central.newCloudId("log")),
                central.buildAuditMap(
                    actorUid = uid,
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "TASK_REASSIGNED",
                    entityType = "work_assignments",
                    entityId = assignment.id,
                    details = "${assignment.shoeCode} - ${assignment.stageName} dipindah ke ${newTech.name}. Alasan: ${reason.ifBlank { "-" }}"
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.UPDATE, "work_assignments/${assignment.id}", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    // --- 10. Quality Control Inspection (Owner / Admin + Anti-Self-Approval + Transactional Double-Approval Guard) ---
    suspend fun processQcInspection(
        actor: PinAccount,
        assignment: WorkAssignment,
        inspectorId: String,
        inspectorName: String,
        approved: Boolean,
        notes: String,
        rejectionReason: String,
        evidencePhotoId: String?,
        siblingAssignmentsForShoe: List<WorkAssignment>,
        currentShoe: Shoe?,
        siblingShoesInOrder: List<Shoe>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        ConnectivityLatencyTracker.measureResult(
            operation = ConnectivityOperation.QC_INSPECTION,
            detail = "${assignment.shoeCode}:${if (approved) "APPROVED" else "REWORK"}"
        ) {
            try {
                val uid = central.requireUid()
                require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                    "Hanya Owner atau Admin yang berwenang melakukan inspeksi QC."
                }
                val techId = assignment.technicianId
                    ?: throw IllegalStateException("Tugas ini tidak memiliki teknisi yang ditugaskan.")
                if (inspectorId == techId || actor.linkedTechnicianId == techId) {
                    throw SecurityException("Anti Self-Approval: Pemeriksa QC tidak boleh menyetujui pekerjaan sendiri.")
                }
                if (!approved && rejectionReason.isBlank()) {
                    throw IllegalArgumentException("Alasan penolakan QC wajib diisi untuk status Rework.")
                }

                val now = System.currentTimeMillis()
                val qcId = central.newCloudId("qc")
                val asgRef = db.collection("work_assignments").document(assignment.id)
                val shoeRef = db.collection("shoes").document(assignment.shoeId)
                val nextStage = if (approved) {
                    siblingAssignmentsForShoe
                        .sortedBy { it.stageOrder }
                        .firstOrNull { it.stageOrder > assignment.stageOrder && it.status == AssignmentStatus.LOCKED.name }
                } else null
                val nextStageRef = nextStage?.let { db.collection("work_assignments").document(it.id) }
                val orderRef = db.collection("orders").document(assignment.orderId)

                db.runTransaction { tx ->
                    // All transaction reads MUST happen before any writes
                    val asgSnap = tx.get(asgRef)
                    val shoeSnap = tx.get(shoeRef)
                    val nextStageSnap = nextStageRef?.let { tx.get(it) }
                    if (!asgSnap.exists()) {
                        throw IllegalStateException("Tugas tidak ditemukan di database pusat.")
                    }
                    val serverStatus = asgSnap.getString("status").orEmpty()
                    if (serverStatus != AssignmentStatus.PENDING_QC.name) {
                        throw IllegalStateException(
                            "Konflik QC: tugas ini sudah diproses pengguna lain (status server: $serverStatus)."
                        )
                    }
                    val serverWageSnapshot = asgSnap.getLong("wageSnapshotRp") ?: assignment.wageSnapshotRp
                    val serverReworkCount = asgSnap.getLong("reworkCount") ?: assignment.reworkCount

                    tx.set(
                        db.collection("qc_inspections").document(qcId),
                        compactMap(
                            "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                            "assignmentId" to assignment.id,
                            "shoeId" to assignment.shoeId,
                            "shoeCode" to assignment.shoeCode,
                            "serviceName" to assignment.serviceName,
                            "stageName" to assignment.stageName,
                            "technicianId" to techId,
                            "technicianName" to (assignment.technicianName ?: "Teknisi").take(80),
                            "inspectorId" to inspectorId.take(128),
                            "inspectorUid" to uid,
                            "inspectorName" to inspectorName.take(80),
                            "result" to if (approved) "APPROVED" else "REJECTED",
                            "notes" to notes.trim().take(500).ifBlank { null },
                            "rejectionReason" to if (approved) null else rejectionReason.trim().take(400),
                            "evidencePhotoId" to evidencePhotoId,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )

                    tx.set(
                        db.collection("stage_progress_history").document(central.newCloudId("sthist")),
                        compactMap(
                            "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                            "orderId" to assignment.orderId,
                            "orderNumber" to assignment.orderNumber,
                            "shoeId" to assignment.shoeId,
                            "shoeCode" to assignment.shoeCode,
                            "assignmentId" to assignment.id,
                            "stageCode" to assignment.stageCode,
                            "stageName" to assignment.stageName,
                            "previousStatus" to serverStatus,
                            "newStatus" to if (approved) AssignmentStatus.APPROVED.name else AssignmentStatus.REWORK.name,
                            "actorUid" to uid,
                            "actorName" to inspectorName.take(80),
                            "notes" to if (approved) notes.trim().take(500).ifBlank { "QC Disetujui" } else "Rework: ${rejectionReason.trim().take(400)}",
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )

                    if (approved) {
                        tx.update(
                            asgRef,
                            mapOf(
                                "status" to AssignmentStatus.APPROVED.name,
                                "qcRejectionReason" to null,
                                "updatedByUid" to uid,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )

                        val earningId = central.newCloudId("earn")
                        tx.set(
                            db.collection("technician_earnings").document(earningId),
                            compactMap(
                                "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                                "technicianId" to techId,
                                "technicianName" to (assignment.technicianName ?: "Teknisi").take(80),
                                "assignmentId" to assignment.id,
                                "shoeId" to assignment.shoeId,
                                "shoeCode" to assignment.shoeCode,
                                "serviceName" to assignment.serviceName,
                                "stageName" to assignment.stageName,
                                "amountRp" to serverWageSnapshot.coerceAtLeast(0L),
                                "periodMonth" to Formatters.currentPeriodMonth(),
                                "paidStatus" to PaidStatus.UNPAID.name,
                                "earnedAtMillis" to now,
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        )

                        if (nextStageRef != null && nextStageSnap != null && nextStageSnap.exists() &&
                            nextStageSnap.getString("status") == AssignmentStatus.LOCKED.name
                        ) {
                            tx.update(
                                nextStageRef,
                                mapOf(
                                    "status" to AssignmentStatus.WAITING.name,
                                    "updatedByUid" to uid,
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            )
                            if (shoeSnap.exists()) {
                                tx.update(
                                    shoeRef,
                                    mapOf(
                                        "status" to ShoeStatus.WAITING.name,
                                        "currentStageIndex" to (assignment.stageOrder + 1L),
                                        "updatedByUid" to uid,
                                        "updatedAt" to FieldValue.serverTimestamp()
                                    )
                                )
                            }
                        } else {
                            val totalStages = shoeSnap.getLong("totalStages")
                                ?: currentShoe?.totalStages
                                ?: (assignment.stageOrder + 1L)
                            val existingRevMillis = shoeSnap.getLong("recognizedRevenueAtMillis")
                                ?: currentShoe?.recognizedRevenueAtMillis
                            if (shoeSnap.exists()) {
                                tx.update(
                                    shoeRef,
                                    mapOf(
                                        "status" to ShoeStatus.COMPLETED.name,
                                        "currentStageIndex" to totalStages,
                                        "recognizedRevenueAtMillis" to (existingRevMillis ?: now),
                                        "updatedByUid" to uid,
                                        "updatedAt" to FieldValue.serverTimestamp()
                                    )
                                )
                            }
                            val allShoesDone = siblingShoesInOrder.all {
                                it.id == assignment.shoeId || it.status == ShoeStatus.COMPLETED.name
                            }
                            if (allShoesDone) {
                                tx.update(
                                    orderRef,
                                    mapOf(
                                        "status" to OrderStatus.COMPLETED.name,
                                        "recognizedAtMillis" to now,
                                        "updatedByUid" to uid,
                                        "updatedAt" to FieldValue.serverTimestamp()
                                    )
                                )
                            }
                        }

                        tx.set(
                            db.collection("audit_logs").document(central.newCloudId("log")),
                            central.buildAuditMap(
                                actorUid = uid,
                                actorName = actor.displayName,
                                actorRole = actor.role,
                                action = "QC_APPROVED",
                                entityType = "qc_inspections",
                                entityId = qcId,
                                details = "QC Disetujui untuk ${assignment.shoeCode} - ${assignment.stageName} (${assignment.technicianName}). Upah ${Formatters.formatRupiah(serverWageSnapshot)} dicatat."
                            )
                        )
                    } else {
                        tx.update(
                            asgRef,
                            mapOf(
                                "status" to AssignmentStatus.REWORK.name,
                                "qcRejectionReason" to rejectionReason.trim().take(400),
                                "reworkCount" to (serverReworkCount + 1L),
                                "updatedByUid" to uid,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        if (shoeSnap.exists()) {
                            tx.update(
                                shoeRef,
                                mapOf(
                                    "status" to ShoeStatus.REWORK.name,
                                    "updatedByUid" to uid,
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            )
                        }
                        tx.set(
                            db.collection("audit_logs").document(central.newCloudId("log")),
                            central.buildAuditMap(
                                actorUid = uid,
                                actorName = actor.displayName,
                                actorRole = actor.role,
                                action = "QC_REJECTED",
                                entityType = "qc_inspections",
                                entityId = qcId,
                                details = "QC Ditolak (Rework) untuk ${assignment.shoeCode} - ${assignment.stageName}. Alasan: ${rejectionReason.trim()}"
                            )
                        )
                    }
                }.await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, FirestoreOperationType.WRITE, "qc_inspections", auth)
                Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
            }
        }
    }

    // --- 11. Printer Receipt Settings ---
    suspend fun savePrinterReceiptSettings(
        actor: PinAccount,
        settings: PrinterReceiptSettings
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang dapat mengubah pengaturan printer & kwitansi."
            }
            val batch = db.batch()
            batch.set(
                db.collection("printer_receipt_settings").document("default_printer_receipt"),
                mapOf(
                    "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                    "connectionType" to settings.connectionType,
                    "bluetoothDeviceName" to settings.bluetoothDeviceName.take(100),
                    "bluetoothDeviceAddress" to settings.bluetoothDeviceAddress.take(60),
                    "paperWidthMm" to settings.paperWidthMm,
                    "fontSize" to settings.fontSize,
                    "marginMm" to settings.marginMm,
                    "lineSpacingPx" to settings.lineSpacingPx,
                    "copies" to settings.copies.coerceIn(1, 5),
                    "businessName" to settings.businessName.trim().take(80),
                    "tagline" to settings.tagline.take(120),
                    "addressContact" to settings.addressContact.take(200),
                    "receiptTitle" to settings.receiptTitle.take(80),
                    "policyNotes" to settings.policyNotes.take(500),
                    "closingMessage" to settings.closingMessage.take(500),
                    "showLogo" to settings.showLogo,
                    "showCustomerPhone" to settings.showCustomerPhone,
                    "showCashierName" to settings.showCashierName,
                    "showDeadlineEstimate" to settings.showDeadlineEstimate,
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("audit_logs").document(central.newCloudId("log")),
                central.buildAuditMap(
                    actorUid = uid,
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "PRINTER_RECEIPT_SETTINGS_UPDATED",
                    entityType = "printer_receipt_settings",
                    entityId = "default_printer_receipt",
                    details = "Pengaturan printer (${settings.paperWidthMm}mm) & template kwitansi diperbarui"
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.WRITE, "printer_receipt_settings", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    // --- 12. WhatsApp Templates & Logs ---
    suspend fun saveWhatsAppTemplate(
        actor: PinAccount,
        template: WhatsAppTemplate
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang dapat mengubah template WhatsApp."
            }
            val batch = db.batch()
            batch.set(
                db.collection("whatsapp_templates").document(template.templateKey),
                mapOf(
                    "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                    "templateKey" to template.templateKey,
                    "title" to template.title.trim().take(100),
                    "body" to template.body.trim().take(2000),
                    "active" to template.active,
                    "requireAdminApproval" to template.requireAdminApproval,
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("audit_logs").document(central.newCloudId("log")),
                central.buildAuditMap(
                    actorUid = uid,
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = "WHATSAPP_TEMPLATE_UPDATED",
                    entityType = "whatsapp_templates",
                    entityId = template.templateKey,
                    details = "Template WhatsApp '${template.title}' diperbarui"
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.WRITE, "whatsapp_templates/${template.templateKey}", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    suspend fun recordWhatsAppLog(
        actor: PinAccount,
        eventKey: String,
        orderId: String,
        orderNumber: String,
        shoeId: String?,
        stageCode: String?,
        templateKey: String,
        recipientPhone: String,
        messageBody: String,
        attachmentPath: String?,
        status: WhatsAppDeliveryStatus,
        isResend: Boolean,
        errorMessage: String?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            val logId = central.newCloudId("walog")
            val batch = db.batch()
            batch.set(
                db.collection("whatsapp_message_logs").document(logId),
                compactMap(
                    "workshopId" to WorkshopCloudConstants.WORKSHOP_ID,
                    "eventKey" to eventKey.take(160),
                    "orderId" to orderId,
                    "orderNumber" to orderNumber.take(40),
                    "shoeId" to shoeId,
                    "stageCode" to stageCode?.take(60),
                    "templateKey" to templateKey.take(50),
                    "recipientPhone" to recipientPhone.ifBlank { "-" }.take(40),
                    "messageBody" to messageBody.ifBlank { "-" }.take(3000),
                    "attachmentPath" to attachmentPath?.take(300),
                    "status" to status.name,
                    "isResend" to isResend,
                    "errorMessage" to errorMessage?.take(300),
                    "sentByUid" to uid,
                    "sentByName" to actor.displayName.take(80),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("audit_logs").document(central.newCloudId("log")),
                central.buildAuditMap(
                    actorUid = uid,
                    actorName = actor.displayName,
                    actorRole = actor.role,
                    action = if (isResend) "WHATSAPP_RESENT" else "WHATSAPP_LOGGED",
                    entityType = "whatsapp_message_logs",
                    entityId = logId,
                    details = "Notifikasi WA [$templateKey] untuk $orderNumber ke $recipientPhone • Status: ${status.labelId}"
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.CREATE, "whatsapp_message_logs", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }
}
