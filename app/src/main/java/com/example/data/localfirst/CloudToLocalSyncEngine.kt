package com.example.data.localfirst

import androidx.room.withTransaction
import com.example.data.local.InventoryItemEntity
import com.example.data.local.InventoryMovementEntity
import com.example.data.local.JsonCodec
import com.example.data.local.OfflineSyncStatus
import com.example.data.local.OrderEntity
import com.example.data.local.OwnerOperatingExpenseEntity
import com.example.data.local.QcInspectionEntity
import com.example.data.local.ReShoesDatabase
import com.example.data.local.ServiceCatalogItemEntity
import com.example.data.local.ServiceTemplateEntity
import com.example.data.local.ShoeEntity
import com.example.data.local.StageProgressHistoryEntity
import com.example.data.local.SystemSettingsEntity
import com.example.data.local.TechnicianEntity
import com.example.data.local.TechnicianEarningEntity
import com.example.data.local.WorkAssignmentEntity
import com.example.data.supabase.SupabaseApiResult
import com.example.data.supabase.SupabaseRealtimeEvent
import com.example.data.supabase.SupabaseRepositoryGateway
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant

enum class CloudApplyOutcome {
    APPLIED,
    SKIPPED_STALE,
    CONFLICT_LOCAL_PENDING,
    IGNORED_UNSUPPORTED
}

/**
 * Bidirectional Cloud-to-Local Sync & Domain-Aware Conflict Engine.
 *
 * Safeguards (NOT blind Last-Write-Wins):
 * 1. Before updating Room from any incoming cloud/realtime event, checks `pending_sync_operations`
 *    for an active local mutation (`PENDING`, `SYNCING`, `CONFLICT`) on the same `(table, recordLegacyId)`.
 *    If one exists, does NOT overwrite local data; instead flags the pending record as `CONFLICT`
 *    with a domain-specific explanation (Orders/Payments/Price List/Inventory/Work Assignments)
 *    so the operator can explicitly Keep Local or Accept Server.
 * 2. Compares incoming `updated_at` against local `updatedAt` so older cloud events never clobber
 *    newer committed local records.
 * 3. Updates Room directly so all active screens across Owner, Admin, and 4 Technicians refresh
 *    immediately via Room Flows.
 */
class CloudToLocalSyncEngine(
    private val db: ReShoesDatabase
) {
    private val dao get() = db.dao()
    private val invDao get() = db.inventoryAndCatalogDao()
    private val ownerDao get() = db.ownerFinancialDao()
    private val posDao get() = db.posOperationsDao()
    private val pendingDao get() = db.pendingSyncDao()

    suspend fun applyRealtimeEvent(event: SupabaseRealtimeEvent): CloudApplyOutcome = withContext(Dispatchers.IO) {
        val record = event.newRecord ?: event.oldRecord ?: return@withContext CloudApplyOutcome.IGNORED_UNSUPPORTED
        val recordId = resolveRecordLegacyId(event.table, record)
            ?: return@withContext CloudApplyOutcome.IGNORED_UNSUPPORTED

        // Guard 1: Domain-aware pending local mutation protection (NEVER blind LWW!)
        val activeLocal = pendingDao.findActiveLocalMutation(event.table, recordId)
        if (activeLocal != null) {
            val conflictReason = buildDomainConflictMessage(event.table, recordId, event.eventType)
            pendingDao.updateOperationState(
                id = activeLocal.id,
                status = OfflineSyncStatus.CONFLICT.name,
                retryCount = activeLocal.retryCount,
                httpStatus = 409,
                error = conflictReason,
                updatedAt = System.currentTimeMillis()
            )
            return@withContext CloudApplyOutcome.CONFLICT_LOCAL_PENDING
        }

        if (event.eventType.equals("DELETE", ignoreCase = true)) {
            return@withContext applyDelete(event.table, recordId)
        }

        val incomingUpdatedAt = parseIsoMillis(record["updated_at"])
            ?: parseIsoMillis(event.commitTimestamp)
            ?: System.currentTimeMillis()

        applyUpsertRow(event.table, record, incomingUpdatedAt)
    }

    suspend fun applyAuthoritativeQueueRecord(record: Map<String, Any?>): CloudApplyOutcome =
        withContext(Dispatchers.IO) {
            val recordId = record["legacy_id"]?.toString()
                ?: return@withContext CloudApplyOutcome.IGNORED_UNSUPPORTED
            db.withTransaction {
                val activeLocal = pendingDao.findActiveLocalMutation(
                    OutboxTables.WORK_ASSIGNMENTS,
                    recordId
                )
                if (activeLocal != null) {
                    pendingDao.updateOperationState(
                        id = activeLocal.id,
                        status = OfflineSyncStatus.CONFLICT.name,
                        retryCount = activeLocal.retryCount,
                        httpStatus = 409,
                        error = "Server queue state changed while an older local task mutation was pending.",
                        updatedAt = System.currentTimeMillis()
                    )
                }
                applyUpsertRow(
                    table = OutboxTables.WORK_ASSIGNMENTS,
                    row = record,
                    incomingUpdatedAt = parseIsoMillis(record["updated_at"])
                        ?: System.currentTimeMillis(),
                    forceOverwrite = true
                )
            }
        }

    /**
     * Pulls latest authoritative row from Supabase when user resolves a conflict by choosing
     * "Terima Versi Server" (Accept Server), writes it to Room, and marks the outbox conflict resolved.
     */
    suspend fun acceptServerVersionForConflict(
        operationId: String,
        gateway: SupabaseRepositoryGateway,
        userRole: String
    ): Boolean = withContext(Dispatchers.IO) {
        val op = pendingDao.findById(operationId) ?: return@withContext false
        val keyColumn = when (op.tableName) {
            OutboxTables.SERVICE_CATALOG_ITEMS -> "catalog_code"
            OutboxTables.WHATSAPP_TEMPLATES -> "template_key"
            else -> "legacy_id"
        }
        val res = gateway.restClient.selectRows(
            table = op.tableName,
            filters = mapOf(keyColumn to "eq.${op.recordLegacyId}"),
            limit = 1,
            moduleName = op.moduleName,
            userRole = userRole
        )
        if (res is SupabaseApiResult.Success && res.data.isNotEmpty()) {
            val row = res.data.first()
            val serverUpdatedAt = parseIsoMillis(row["updated_at"]) ?: System.currentTimeMillis()
            applyUpsertRow(op.tableName, row, serverUpdatedAt, forceOverwrite = true)
            gateway.markConflictAcceptedFromServer(operationId)
            return@withContext true
        }
        false
    }

    private suspend fun applyDelete(table: String, recordId: String): CloudApplyOutcome {
        when (table) {
            OutboxTables.ORDERS -> dao.deleteOrdersByIds(listOf(recordId))
            OutboxTables.SHOES -> dao.deleteShoesByIds(listOf(recordId))
            OutboxTables.WORK_ASSIGNMENTS -> dao.deleteAssignmentsByIds(listOf(recordId))
            OutboxTables.QC_INSPECTIONS -> dao.deleteQcInspectionsByIds(listOf(recordId))
            OutboxTables.STAGE_PROGRESS_HISTORY -> posDao.deleteStageProgressHistoryByIds(listOf(recordId))
            OutboxTables.SERVICE_CATALOG_ITEMS -> invDao.deleteCatalogItemsByIds(listOf(recordId))
            OutboxTables.INVENTORY_ITEMS -> invDao.deleteInventoryItemsByIds(listOf(recordId))
            OutboxTables.OWNER_OPERATING_EXPENSES -> ownerDao.deleteOperatingExpenseById(recordId)
            else -> return CloudApplyOutcome.IGNORED_UNSUPPORTED
        }
        return CloudApplyOutcome.APPLIED
    }

    private suspend fun applyUpsertRow(
        table: String,
        row: Map<String, Any?>,
        incomingUpdatedAt: Long,
        forceOverwrite: Boolean = false
    ): CloudApplyOutcome = when (table) {
        OutboxTables.ORDERS -> {
            val id = row["legacy_id"]?.toString() ?: return CloudApplyOutcome.IGNORED_UNSUPPORTED
            val local = dao.getOrderById(id)
            if (!forceOverwrite && local != null && local.updatedAt > incomingUpdatedAt) {
                return CloudApplyOutcome.SKIPPED_STALE
            }
            val entity = OrderEntity(
                id = id,
                orderNumber = row.str("order_number", local?.orderNumber ?: id),
                customerName = row.str("customer_name", local?.customerName ?: "Pelanggan"),
                customerPhone = row.nullableStr("customer_phone") ?: local?.customerPhone,
                notes = row.nullableStr("notes") ?: local?.notes,
                status = row.str("status", local?.status ?: "IN_PROGRESS"),
                totalShoes = row.longVal("total_shoes", local?.totalShoes ?: 1L),
                archived = row.boolVal("archived", local?.archived ?: false),
                archiveBatchId = row.nullableStr("archive_batch_id") ?: local?.archiveBatchId,
                deadlineMillis = parseIsoMillis(row["deadline_at"]) ?: local?.deadlineMillis ?: incomingUpdatedAt,
                createdAt = parseIsoMillis(row["created_at"]) ?: local?.createdAt ?: incomingUpdatedAt,
                updatedAt = incomingUpdatedAt,
                posSubtotalRp = row.longVal("pos_subtotal_rp", local?.posSubtotalRp ?: 0L),
                expressFeeRp = row.longVal("express_fee_rp", local?.expressFeeRp ?: 0L),
                deliveryFeeRp = row.longVal("delivery_fee_rp", local?.deliveryFeeRp ?: 0L),
                discountRp = row.longVal("discount_rp", local?.discountRp ?: 0L),
                totalBillRp = row.longVal("total_bill_rp", local?.totalBillRp ?: 0L),
                downPaymentRp = row.longVal("down_payment_rp", local?.downPaymentRp ?: 0L),
                amountPaidRp = row.longVal("amount_paid_rp", local?.amountPaidRp ?: 0L),
                paymentStatus = row.str("payment_status", local?.paymentStatus ?: "UNPAID"),
                paymentMethod = row.nullableStr("payment_method") ?: local?.paymentMethod,
                orderSource = row.str("order_source", local?.orderSource ?: "POS_COUNTER"),
                recognizedAtMillis = parseIsoMillis(row["recognized_at"]) ?: local?.recognizedAtMillis,
                globalQueueNumber = row.longNullable("global_queue_number", local?.globalQueueNumber),
                queueReceivedAtMillis = parseIsoMillis(row["queue_received_at"]) ?: local?.queueReceivedAtMillis
            )
            dao.upsertOrder(entity)
            CloudApplyOutcome.APPLIED
        }

        OutboxTables.SHOES -> {
            val id = row["legacy_id"]?.toString() ?: return CloudApplyOutcome.IGNORED_UNSUPPORTED
            val local = dao.getShoeById(id)
            if (!forceOverwrite && local != null && local.updatedAt > incomingUpdatedAt) {
                return CloudApplyOutcome.SKIPPED_STALE
            }
            val entity = ShoeEntity(
                id = id,
                orderId = row.str("order_legacy_id", local?.orderId ?: ""),
                orderNumber = row.str("order_number", local?.orderNumber ?: ""),
                shoeCode = row.str("shoe_code", local?.shoeCode ?: id),
                customerName = row.str("customer_name", local?.customerName ?: ""),
                brand = row.str("brand", local?.brand ?: "Sepatu"),
                model = row.nullableStr("model") ?: local?.model,
                color = row.nullableStr("color") ?: local?.color,
                material = row.nullableStr("material") ?: local?.material,
                serviceCode = row.str("service_code", local?.serviceCode ?: "DEEP_CLEAN"),
                serviceName = row.str("service_name", local?.serviceName ?: "Deep Clean"),
                templateId = row.str("template_id", local?.templateId ?: "tpl_default"),
                templateVersion = row.longVal("template_version", local?.templateVersion ?: 1L),
                initialConditionNotes = row.nullableStr("initial_condition_notes") ?: local?.initialConditionNotes,
                qrPayload = row.str("qr_payload", local?.qrPayload ?: ""),
                status = row.str("status", local?.status ?: "WAITING"),
                currentStageIndex = row.longVal("current_stage_index", local?.currentStageIndex ?: 0L),
                totalStages = row.longVal("total_stages", local?.totalStages ?: 1L),
                archived = row.boolVal("archived", local?.archived ?: false),
                archiveBatchId = row.nullableStr("archive_batch_id") ?: local?.archiveBatchId,
                deadlineMillis = parseIsoMillis(row["deadline_at"]) ?: local?.deadlineMillis ?: incomingUpdatedAt,
                createdAt = parseIsoMillis(row["created_at"]) ?: local?.createdAt ?: incomingUpdatedAt,
                updatedAt = incomingUpdatedAt,
                serviceCatalogCode = row.str("service_catalog_code", local?.serviceCatalogCode ?: ""),
                financialCategory = row.str("financial_category", local?.financialCategory ?: "DEEP_CLEANING"),
                posPriceRp = row.longVal("pos_price_rp", local?.posPriceRp ?: 0L),
                directMaterialCostRp = row.longVal("direct_material_cost_rp", local?.directMaterialCostRp ?: 0L),
                recognizedRevenueAtMillis = parseIsoMillis(row["recognized_revenue_at"]) ?: local?.recognizedRevenueAtMillis
            )
            dao.upsertShoe(entity)
            CloudApplyOutcome.APPLIED
        }

        OutboxTables.WORK_ASSIGNMENTS -> {
            val id = row["legacy_id"]?.toString() ?: return CloudApplyOutcome.IGNORED_UNSUPPORTED
            val local = dao.getAssignmentById(id)
            if (!forceOverwrite && local != null && local.updatedAt > incomingUpdatedAt) {
                return CloudApplyOutcome.SKIPPED_STALE
            }
            val entity = WorkAssignmentEntity(
                id = id,
                orderId = row.str("order_legacy_id", local?.orderId ?: ""),
                orderNumber = row.str("order_number", local?.orderNumber ?: ""),
                shoeId = row.str("shoe_legacy_id", local?.shoeId ?: ""),
                shoeCode = row.str("shoe_code", local?.shoeCode ?: ""),
                shoeSummary = row.nullableStr("shoe_summary") ?: local?.shoeSummary,
                serviceCode = row.str("service_code", local?.serviceCode ?: ""),
                serviceName = row.str("service_name", local?.serviceName ?: ""),
                stageCode = row.str("stage_code", local?.stageCode ?: ""),
                stageName = row.str("stage_name", local?.stageName ?: ""),
                stageOrder = row.longVal("stage_order", local?.stageOrder ?: 0L),
                requiredSkill = row.str("required_skill", local?.requiredSkill ?: "CLEANING"),
                estimatedMinutes = row.longVal("estimated_minutes", local?.estimatedMinutes ?: 30L),
                wageSnapshotRp = row.longVal("wage_snapshot_rp", local?.wageSnapshotRp ?: 0L),
                requireQc = row.boolVal("require_qc", local?.requireQc ?: true),
                requirePhotoBefore = row.boolVal("require_photo_before", local?.requirePhotoBefore ?: true),
                requirePhotoProcess = row.boolVal("require_photo_process", local?.requirePhotoProcess ?: false),
                requirePhotoAfter = row.boolVal("require_photo_after", local?.requirePhotoAfter ?: true),
                status = row.str("status", local?.status ?: "WAITING"),
                technicianId = row.nullableStrOrLocal("technician_legacy_id", local?.technicianId),
                technicianName = row.nullableStrOrLocal("technician_name", local?.technicianName),
                assignedToAccountId = row.nullableStrOrLocal("assigned_to_uid", local?.assignedToAccountId),
                workNotes = row.nullableStr("work_notes") ?: local?.workNotes,
                qcRejectionReason = row.nullableStrOrLocal("qc_rejection_reason", local?.qcRejectionReason),
                reworkCount = row.longVal("rework_count", local?.reworkCount ?: 0L),
                photoCount = row.longVal("photo_count", local?.photoCount ?: 0L),
                archived = row.boolVal("archived", local?.archived ?: false),
                archiveBatchId = row.nullableStr("archive_batch_id") ?: local?.archiveBatchId,
                deadlineMillis = parseIsoMillis(row["deadline_at"]) ?: local?.deadlineMillis ?: incomingUpdatedAt,
                startedAtMillis = row.longNullable("started_at", local?.startedAtMillis),
                completedAtMillis = row.longNullable("completed_at", local?.completedAtMillis),
                createdAt = parseIsoMillis(row["created_at"]) ?: local?.createdAt ?: incomingUpdatedAt,
                updatedAt = incomingUpdatedAt,
                stageQueueNumber = row.longNullable("stage_queue_number", local?.stageQueueNumber),
                queueEligibleAtMillis = row.longNullable("queue_eligible_at", local?.queueEligibleAtMillis),
                queueBlocksFollowing = row.boolVal("queue_blocks_following", local?.queueBlocksFollowing ?: false),
                claimedAtMillis = row.longNullable("claimed_at", local?.claimedAtMillis),
                workResult = row.nullableStrOrLocal("work_result", local?.workResult)
            )
            dao.upsertAssignment(entity)
            CloudApplyOutcome.APPLIED
        }

        OutboxTables.QC_INSPECTIONS -> {
            val id = row["legacy_id"]?.toString() ?: return CloudApplyOutcome.IGNORED_UNSUPPORTED
            val entity = QcInspectionEntity(
                id = id,
                assignmentId = row.str("assignment_legacy_id", ""),
                shoeId = row.str("shoe_legacy_id", ""),
                shoeCode = row.str("shoe_code", ""),
                serviceName = row.str("service_name", ""),
                stageName = row.str("stage_name", ""),
                technicianId = row.str("technician_legacy_id", ""),
                technicianName = row.str("technician_name", ""),
                inspectorId = row.str("inspector_id", ""),
                inspectorName = row.str("inspector_name", ""),
                result = row.str("result", ""),
                notes = row.nullableStr("notes"),
                rejectionReason = row.nullableStr("rejection_reason"),
                evidencePhotoId = row.nullableStr("evidence_photo_id"),
                createdAt = parseIsoMillis(row["created_at"]) ?: incomingUpdatedAt
            )
            dao.upsertQcInspections(listOf(entity))
            CloudApplyOutcome.APPLIED
        }

        OutboxTables.STAGE_PROGRESS_HISTORY -> {
            val id = row["legacy_id"]?.toString() ?: return CloudApplyOutcome.IGNORED_UNSUPPORTED
            val entity = StageProgressHistoryEntity(
                id = id,
                orderId = row.str("order_legacy_id", ""),
                orderNumber = row.str("order_number", ""),
                shoeId = row.str("shoe_legacy_id", ""),
                shoeCode = row.str("shoe_code", ""),
                assignmentId = row.str("assignment_legacy_id", ""),
                stageCode = row.str("stage_code", ""),
                stageName = row.str("stage_name", ""),
                previousStatus = row.str("previous_status", ""),
                newStatus = row.str("new_status", ""),
                actorId = row.str("actor_uid", ""),
                actorName = row.str("actor_name", ""),
                notes = row.nullableStr("notes"),
                whatsappEventKey = row.nullableStr("whatsapp_event_key"),
                createdAt = parseIsoMillis(row["created_at"]) ?: incomingUpdatedAt
            )
            posDao.upsertStageProgressHistoryList(listOf(entity))
            CloudApplyOutcome.APPLIED
        }

        OutboxTables.TECHNICIAN_EARNINGS -> {
            val id = row["legacy_id"]?.toString() ?: return CloudApplyOutcome.IGNORED_UNSUPPORTED
            val entity = TechnicianEarningEntity(
                id = id,
                technicianId = row.str("technician_legacy_id", ""),
                technicianName = row.str("technician_name", ""),
                assignmentId = row.str("assignment_legacy_id", ""),
                shoeId = row.str("shoe_legacy_id", ""),
                shoeCode = row.str("shoe_code", ""),
                serviceName = row.str("service_name", ""),
                stageName = row.str("stage_name", ""),
                amountRp = row.longVal("amount_rp", 0L),
                periodMonth = row.str("period_month", ""),
                payrollId = row.nullableStr("payroll_legacy_id"),
                paidStatus = row.str("paid_status", "UNPAID"),
                earnedAtMillis = parseIsoMillis(row["earned_at"]) ?: incomingUpdatedAt,
                createdAt = parseIsoMillis(row["created_at"]) ?: incomingUpdatedAt
            )
            dao.upsertEarnings(listOf(entity))
            CloudApplyOutcome.APPLIED
        }

        OutboxTables.SERVICE_CATALOG_ITEMS -> {
            val code = row["catalog_code"]?.toString() ?: return CloudApplyOutcome.IGNORED_UNSUPPORTED
            val entity = ServiceCatalogItemEntity(
                catalogCode = code,
                displayName = row.str("display_name", code),
                groupName = row.str("group_name", "Layanan Umum"),
                financialCategory = row.str("financial_category", "DEEP_CLEANING"),
                workshopServiceCode = row.str("workshop_service_code", "DEEP_CLEAN"),
                defaultPosPriceRp = row.longVal("default_pos_price_rp", 0L),
                defaultDirectMaterialCostRp = row.longVal("default_direct_material_cost_rp", 0L),
                linkedInventoryItemId = row.nullableStr("linked_inventory_legacy_id"),
                inventoryUsageQty = row.longVal("inventory_usage_qty", 0L).toInt(),
                isAddon = row.boolVal("is_addon", false),
                active = row.boolVal("active", true),
                sortOrder = row.longVal("sort_order", 0L).toInt(),
                updatedAt = incomingUpdatedAt
            )
            invDao.upsertCatalogItems(listOf(entity))
            CloudApplyOutcome.APPLIED
        }

        OutboxTables.INVENTORY_ITEMS -> {
            val id = row["legacy_id"]?.toString() ?: return CloudApplyOutcome.IGNORED_UNSUPPORTED
            val entity = InventoryItemEntity(
                id = id,
                skuCode = row.str("sku_code", id),
                name = row.str("name", id),
                category = row.str("category", "Umum"),
                unit = row.str("unit", "pcs"),
                currentStock = row.longVal("current_stock", 0L),
                reorderLevel = row.longVal("reorder_level", 2L),
                reorderTargetQty = row.longVal("reorder_target_qty", 10L),
                unitCostRp = row.longVal("unit_cost_rp", 0L),
                supplierName = row.nullableStr("supplier_name"),
                notes = row.nullableStr("notes"),
                active = row.boolVal("active", true),
                updatedAt = incomingUpdatedAt
            )
            invDao.upsertInventoryItems(listOf(entity))
            CloudApplyOutcome.APPLIED
        }

        OutboxTables.INVENTORY_MOVEMENTS -> {
            val id = row["legacy_id"]?.toString() ?: return CloudApplyOutcome.IGNORED_UNSUPPORTED
            val entity = InventoryMovementEntity(
                id = id,
                itemId = row.str("item_legacy_id", ""),
                itemName = row.str("item_name", ""),
                movementType = row.str("movement_type", "ADJUSTMENT"),
                quantityDelta = row.longVal("quantity_delta", 0L),
                stockBefore = row.longVal("stock_before", 0L),
                stockAfter = row.longVal("stock_after", 0L),
                unitCostRp = row.longVal("unit_cost_rp", 0L),
                referenceOrderId = row.nullableStr("reference_order_legacy_id"),
                referenceOrderNumber = row.nullableStr("reference_order_number"),
                referenceShoeCode = row.nullableStr("reference_shoe_code"),
                notes = row.nullableStr("notes"),
                actorUid = row.str("actor_uid", "cloud"),
                actorName = row.str("actor_name", "Cloud Sync"),
                createdAt = parseIsoMillis(row["created_at"]) ?: incomingUpdatedAt
            )
            invDao.upsertInventoryMovements(listOf(entity))
            CloudApplyOutcome.APPLIED
        }

        OutboxTables.TECHNICIANS -> {
            val id = row["legacy_id"]?.toString() ?: return CloudApplyOutcome.IGNORED_UNSUPPORTED
            val local = dao.getTechnicianById(id)
            if (!forceOverwrite && local != null && local.updatedAt > incomingUpdatedAt) {
                return CloudApplyOutcome.SKIPPED_STALE
            }
            @Suppress("UNCHECKED_CAST")
            val skills = (row["skills"] as? List<*>)?.mapNotNull { it?.toString() }
                ?: local?.let { JsonCodec.decodeStringList(it.skillsJson) }
                ?: emptyList()
            val entity = TechnicianEntity(
                id = id,
                linkedAccountId = row.nullableStr("linked_account_id") ?: local?.linkedAccountId,
                name = row.str("name", local?.name ?: "Teknisi"),
                phone = row.nullableStr("phone") ?: local?.phone,
                roleTitle = row.str("role_title", local?.roleTitle ?: "Teknisi"),
                skillsJson = JsonCodec.encodeStringList(skills),
                active = row.boolVal("active", local?.active ?: true),
                maxActiveTasks = row.longVal("max_active_tasks", local?.maxActiveTasks ?: 3L),
                createdAt = parseIsoMillis(row["created_at"]) ?: local?.createdAt ?: incomingUpdatedAt,
                updatedAt = incomingUpdatedAt
            )
            dao.upsertTechnician(entity)
            CloudApplyOutcome.APPLIED
        }

        OutboxTables.OWNER_OPERATING_EXPENSES -> {
            val id = row["legacy_id"]?.toString() ?: return CloudApplyOutcome.IGNORED_UNSUPPORTED
            val local = ownerDao.getOperatingExpenseById(id)
            if (!forceOverwrite && local != null && local.updatedAt > incomingUpdatedAt) {
                return CloudApplyOutcome.SKIPPED_STALE
            }
            val entity = OwnerOperatingExpenseEntity(
                id = id,
                expenseDateMillis = parseIsoMillis(row["expense_date"]) ?: local?.expenseDateMillis ?: incomingUpdatedAt,
                categoryCode = row.str("category_code", local?.categoryCode ?: "OTHER"),
                categoryName = row.str("category_name", local?.categoryName ?: "Lainnya"),
                title = row.str("title", local?.title ?: ""),
                description = row.nullableStr("description") ?: local?.description,
                amountRp = row.longVal("amount_rp", local?.amountRp ?: 0L),
                paymentMethod = row.str("payment_method", local?.paymentMethod ?: "CASH"),
                vendorName = row.nullableStr("vendor_name") ?: local?.vendorName,
                paymentAccount = row.nullableStr("payment_account") ?: local?.paymentAccount,
                receiptImageBase64 = local?.receiptImageBase64,
                status = row.str("status", local?.status ?: "RECORDED"),
                createdById = row.str("created_by", local?.createdById ?: "cloud"),
                createdByName = row.str("created_by_name", local?.createdByName ?: "Cloud"),
                approvedById = row.nullableStr("approved_by") ?: local?.approvedById,
                createdAt = parseIsoMillis(row["created_at"]) ?: local?.createdAt ?: incomingUpdatedAt,
                updatedAt = incomingUpdatedAt
            )
            ownerDao.upsertOperatingExpense(entity)
            CloudApplyOutcome.APPLIED
        }

        OutboxTables.APPLICATION_SETTINGS -> {
            val local = dao.getSettingsOnce()
            if (!forceOverwrite && local != null && local.updatedAt > incomingUpdatedAt) {
                return CloudApplyOutcome.SKIPPED_STALE
            }
            val entity = SystemSettingsEntity(
                id = "settings_default",
                shopName = row.str("shop_name", local?.shopName ?: "ReShoes Shoecare"),
                maxActiveTasksPerTech = row.longVal("max_active_tasks_per_tech", local?.maxActiveTasksPerTech ?: 3L),
                orderSequence = maxOf(
                    row.longVal("order_sequence", local?.orderSequence ?: 0L),
                    local?.orderSequence ?: 0L
                ),
                biMonthlyCycleMonths = row.longVal("bi_monthly_cycle_months", local?.biMonthlyCycleMonths ?: 2L),
                lastArchivePeriod = row.nullableStr("last_archive_period") ?: local?.lastArchivePeriod,
                nextArchiveSchedule = row.nullableStr("next_archive_schedule") ?: local?.nextArchiveSchedule,
                imageStorageProvider = row.str("image_storage_provider", local?.imageStorageProvider ?: "GOOGLE_DRIVE"),
                driveWebAppUrl = row.nullableStr("drive_web_app_url") ?: local?.driveWebAppUrl,
                driveRootFolderId = row.nullableStr("drive_root_folder_id") ?: local?.driveRootFolderId,
                createdAt = parseIsoMillis(row["created_at"]) ?: local?.createdAt ?: incomingUpdatedAt,
                updatedAt = incomingUpdatedAt
            )
            dao.upsertSettings(entity)
            CloudApplyOutcome.APPLIED
        }

        else -> CloudApplyOutcome.IGNORED_UNSUPPORTED
    }

    private fun resolveRecordLegacyId(table: String, record: Map<String, Any?>): String? = when (table) {
        OutboxTables.SERVICE_CATALOG_ITEMS -> record["catalog_code"]?.toString()
        OutboxTables.WHATSAPP_TEMPLATES -> record["template_key"]?.toString()
        else -> record["legacy_id"]?.toString()
    }

    private fun buildDomainConflictMessage(table: String, recordId: String, eventType: String): String = when (table) {
        OutboxTables.ORDERS ->
            "Konflik Order ($recordId): perubahan server ($eventType) bentrok dengan perubahan lokal yang belum tersinkron."
        OutboxTables.ORDER_PAYMENTS ->
            "Konflik Pembayaran ($recordId): perlu verifikasi agar tidak terjadi pembayaran ganda."
        OutboxTables.SERVICE_CATALOG_ITEMS ->
            "Konflik Daftar Harga ($recordId): harga diubah bersamaan di perangkat lain. Pilih versi yang berlaku."
        OutboxTables.INVENTORY_ITEMS ->
            "Konflik Stok Inventaris ($recordId): perubahan stok bentrok dengan mutasi perangkat lain."
        OutboxTables.WORK_ASSIGNMENTS ->
            "Konflik Tugas Teknisi ($recordId): status tugas berubah di perangkat lain saat perubahan lokal masih tertunda."
        else ->
            "Konflik Data pada $table ($recordId): perubahan server bentrok dengan antrean lokal."
    }

    private fun parseIsoMillis(raw: Any?): Long? {
        if (raw == null) return null
        return when (raw) {
            is Number -> raw.toLong()
            is String -> runCatching { Instant.parse(raw).toEpochMilli() }.getOrNull()
            else -> null
        }
    }

    private fun Map<String, Any?>.str(key: String, default: String): String =
        this[key]?.toString()?.takeIf { it.isNotBlank() && it != "null" } ?: default

    private fun Map<String, Any?>.nullableStr(key: String): String? =
        this[key]?.toString()?.takeIf { it.isNotBlank() && it != "null" }

    private fun Map<String, Any?>.nullableStrOrLocal(key: String, local: String?): String? =
        if (containsKey(key)) nullableStr(key) else local

    private fun Map<String, Any?>.longNullable(key: String, local: Long?): Long? {
        if (!containsKey(key)) return local
        return when (val value = this[key]) {
            null -> null
            is Number -> value.toLong()
            is String -> value.toLongOrNull() ?: parseIsoMillis(value)
            else -> null
        }
    }

    private fun Map<String, Any?>.longVal(key: String, default: Long): Long = when (val v = this[key]) {
        is Number -> v.toLong()
        is String -> v.toDoubleOrNull()?.toLong() ?: default
        else -> default
    }

    private fun Map<String, Any?>.boolVal(key: String, default: Boolean): Boolean = when (val v = this[key]) {
        is Boolean -> v
        is String -> v.equals("true", ignoreCase = true)
        else -> default
    }
}
