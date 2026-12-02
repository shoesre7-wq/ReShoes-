package com.example.data.supabase

import com.example.data.InventoryItem
import com.example.data.InventoryMovement
import com.example.data.MasterServiceItem
import com.example.data.Order
import com.example.data.OrderPhoto
import com.example.data.Payroll
import com.example.data.ServiceTemplate
import com.example.data.Shoe
import com.example.data.Technician
import com.example.data.TechnicianEarning
import com.example.data.WorkAssignment
import com.example.data.WorkPhoto
import com.example.data.local.ReShoesDatabase
import com.example.data.remote.WorkshopCloudConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Phase 5A Backup Snapshot exported from local Room database before/during cloud migration.
 */
data class LocalDatabaseBackupSnapshot(
    val exportedAtMillis: Long,
    val workshopId: String,
    val tableRecordCounts: Map<String, Int>,
    val totalRecords: Int,
    val sha256Checksum: String,
    val backupJson: String
)

/**
 * Phase 5B Migration execution result per table.
 */
data class TableMigrationResult(
    val tableName: String,
    val localCount: Int,
    val uploadedCount: Int,
    val succeeded: Boolean,
    val errorMessage: String? = null
)

data class SupabaseMigrationBatchReport(
    val startedAtMillis: Long,
    val finishedAtMillis: Long,
    val backupChecksum: String,
    val tableResults: List<TableMigrationResult>
) {
    val allSucceeded: Boolean get() = tableResults.all { it.succeeded }
    val totalUploaded: Int get() = tableResults.sumOf { it.uploadedCount }
}

/**
 * Phase 5C Parity Check comparing local counts vs remote Supabase counts.
 */
data class TableParityEntry(
    val moduleLabel: String,
    val supabaseTable: String,
    val localCount: Int,
    val remoteCount: Long,
    val matched: Boolean,
    val statusNote: String
)

data class SupabaseDataValidationReport(
    val validatedAtMillis: Long,
    val entries: List<TableParityEntry>
) {
    val allMatched: Boolean get() = entries.isNotEmpty() && entries.all { it.matched }
    val discrepancyCount: Int get() = entries.count { !it.matched }
}

/**
 * Pure Kotlin row mappers & Phase 5A/5B/5C Backup, Migration, and Parity Validation engine.
 * Preserves all `legacy_id` keys and all Google Drive / Firebase Storage image URLs & Drive File IDs
 * without touching image binaries (Phase 9 Image Storage Protection).
 */
object SupabaseEntitySerializer {
    private val isoFormatter = ThreadLocal.withInitial {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
    }

    fun toIsoTimestamp(millis: Long?): String? {
        if (millis == null || millis <= 0L) return null
        return isoFormatter.get()?.format(Date(millis))
    }

    fun technicianToRow(
        tech: Technician,
        workshopId: String = WorkshopCloudConstants.WORKSHOP_ID
    ): Map<String, Any?> = linkedMapOf(
        "workshop_id" to workshopId,
        "legacy_id" to tech.id,
        "linked_account_id" to tech.linkedAccountId,
        "name" to tech.name,
        "phone" to tech.phone,
        "role_title" to tech.roleTitle,
        "skills" to tech.skills,
        "active" to tech.active,
        "max_active_tasks" to tech.maxActiveTasks,
        "created_at" to toIsoTimestamp(tech.createdAt),
        "updated_at" to toIsoTimestamp(tech.updatedAt)
    )

    fun inventoryItemToRow(
        item: InventoryItem,
        workshopId: String = WorkshopCloudConstants.WORKSHOP_ID
    ): Map<String, Any?> = linkedMapOf(
        "workshop_id" to workshopId,
        "legacy_id" to item.id,
        "sku_code" to item.skuCode,
        "name" to item.name,
        "category" to item.category,
        "unit" to item.unit,
        "current_stock" to item.currentStock,
        "reorder_level" to item.reorderLevel,
        "reorder_target_qty" to item.reorderTargetQty,
        "unit_cost_rp" to item.unitCostRp,
        "supplier_name" to item.supplierName,
        "notes" to item.notes,
        "active" to item.active,
        "updated_at" to toIsoTimestamp(item.updatedAt)
    )

    fun inventoryMovementToRow(
        mv: InventoryMovement,
        idempotencyKey: String = "inv_mv_${mv.id}",
        workshopId: String = WorkshopCloudConstants.WORKSHOP_ID
    ): Map<String, Any?> = linkedMapOf(
        "workshop_id" to workshopId,
        "legacy_id" to mv.id,
        "idempotency_key" to idempotencyKey,
        "item_legacy_id" to mv.itemId,
        "item_name" to mv.itemName,
        "movement_type" to mv.movementType,
        "quantity_delta" to mv.quantityDelta,
        "stock_before" to mv.stockBefore,
        "stock_after" to mv.stockAfter,
        "unit_cost_rp" to mv.unitCostRp,
        "reference_order_legacy_id" to mv.referenceOrderId,
        "reference_order_number" to mv.referenceOrderNumber,
        "reference_shoe_code" to mv.referenceShoeCode,
        "notes" to mv.notes,
        "actor_uid" to mv.actorUid,
        "actor_name" to mv.actorName,
        "created_at" to toIsoTimestamp(mv.createdAt)
    )

    fun catalogItemToRow(
        item: MasterServiceItem,
        workshopId: String = WorkshopCloudConstants.WORKSHOP_ID
    ): Map<String, Any?> = linkedMapOf(
        "workshop_id" to workshopId,
        "catalog_code" to item.catalogCode,
        "display_name" to item.displayName,
        "group_name" to item.groupName,
        "financial_category" to item.financialCategory.name,
        "workshop_service_code" to item.workshopServiceCode.name,
        "default_pos_price_rp" to item.defaultPosPriceRp,
        "default_direct_material_cost_rp" to item.defaultDirectMaterialCostRp,
        "linked_inventory_legacy_id" to item.linkedInventoryItemId,
        "inventory_usage_qty" to item.inventoryUsageQty,
        "is_addon" to item.isAddon,
        "active" to item.active,
        "sort_order" to item.sortOrder
    )

    fun serviceTemplateToRow(
        tpl: ServiceTemplate,
        workshopId: String = WorkshopCloudConstants.WORKSHOP_ID
    ): Map<String, Any?> {
        val stages = tpl.stageConfigs.map { st ->
            linkedMapOf<String, Any?>(
                "stageCode" to st.stageCode,
                "name" to st.name,
                "description" to st.description,
                "orderIndex" to st.orderIndex,
                "tariffRp" to st.tariffRp,
                "estimatedMinutes" to st.estimatedMinutes,
                "requiredSkill" to st.requiredSkill,
                "requirePhotoBefore" to st.requirePhotoBefore,
                "requirePhotoProcess" to st.requirePhotoProcess,
                "requirePhotoAfter" to st.requirePhotoAfter,
                "requireQc" to st.requireQc,
                "active" to st.active
            )
        }
        return linkedMapOf(
            "workshop_id" to workshopId,
            "legacy_id" to tpl.id,
            "code" to tpl.code,
            "name" to tpl.name,
            "description" to tpl.description,
            "stages_json" to stages,
            "active" to tpl.active,
            "version" to tpl.version,
            "created_at" to toIsoTimestamp(tpl.createdAt),
            "updated_at" to toIsoTimestamp(tpl.updatedAt)
        )
    }

    fun customerFromOrderToRow(
        order: Order,
        workshopId: String = WorkshopCloudConstants.WORKSHOP_ID
    ): Map<String, Any?> {
        val normalizedPhone = order.customerPhone?.filter { it.isDigit() }.orEmpty()
        val legacyCustomerId = if (normalizedPhone.isNotBlank()) {
            "cust_$normalizedPhone"
        } else {
            "cust_${order.customerName.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_")}"
        }
        return linkedMapOf(
            "workshop_id" to workshopId,
            "legacy_id" to legacyCustomerId,
            "name" to order.customerName.trim().ifBlank { "Pelanggan" },
            "phone" to order.customerPhone,
            "created_at" to toIsoTimestamp(order.createdAt),
            "updated_at" to toIsoTimestamp(order.updatedAt)
        )
    }

    fun orderToRow(
        order: Order,
        idempotencyKey: String = "ord_${order.id}",
        workshopId: String = WorkshopCloudConstants.WORKSHOP_ID
    ): Map<String, Any?> = linkedMapOf(
        "workshop_id" to workshopId,
        "legacy_id" to order.id,
        "idempotency_key" to idempotencyKey,
        "order_number" to order.orderNumber,
        "customer_name" to order.customerName,
        "customer_phone" to order.customerPhone,
        "notes" to order.notes,
        "status" to order.status,
        "total_shoes" to order.totalShoes,
        "archived" to order.archived,
        "archive_batch_id" to order.archiveBatchId,
        "deadline_at" to toIsoTimestamp(order.deadlineMillis),
        "pos_subtotal_rp" to order.posSubtotalRp,
        "express_fee_rp" to order.expressFeeRp,
        "delivery_fee_rp" to order.deliveryFeeRp,
        "discount_rp" to order.discountRp,
        "total_bill_rp" to order.totalBillRp,
        "down_payment_rp" to order.downPaymentRp,
        "amount_paid_rp" to order.amountPaidRp,
        "payment_status" to order.paymentStatus,
        "payment_method" to order.paymentMethod,
        "order_source" to order.orderSource,
        "recognized_at" to toIsoTimestamp(order.recognizedAtMillis),
        "created_at" to toIsoTimestamp(order.createdAt),
        "updated_at" to toIsoTimestamp(order.updatedAt)
    )

    fun shoeToRow(
        shoe: Shoe,
        workshopId: String = WorkshopCloudConstants.WORKSHOP_ID
    ): Map<String, Any?> = linkedMapOf(
        "workshop_id" to workshopId,
        "legacy_id" to shoe.id,
        "order_legacy_id" to shoe.orderId,
        "order_number" to shoe.orderNumber,
        "shoe_code" to shoe.shoeCode,
        "customer_name" to shoe.customerName,
        "brand" to shoe.brand,
        "model" to shoe.model,
        "color" to shoe.color,
        "material" to shoe.material,
        "service_code" to shoe.serviceCode,
        "service_name" to shoe.serviceName,
        "service_catalog_code" to shoe.serviceCatalogCode,
        "financial_category" to shoe.financialCategory,
        "template_id" to shoe.templateId,
        "template_version" to shoe.templateVersion,
        "initial_condition_notes" to shoe.initialConditionNotes,
        "qr_payload" to shoe.qrPayload,
        "status" to shoe.status,
        "current_stage_index" to shoe.currentStageIndex,
        "total_stages" to shoe.totalStages,
        "pos_price_rp" to shoe.posPriceRp,
        "direct_material_cost_rp" to shoe.directMaterialCostRp,
        "recognized_revenue_at" to toIsoTimestamp(shoe.recognizedRevenueAtMillis),
        "archived" to shoe.archived,
        "archive_batch_id" to shoe.archiveBatchId,
        "deadline_at" to toIsoTimestamp(shoe.deadlineMillis),
        "created_at" to toIsoTimestamp(shoe.createdAt),
        "updated_at" to toIsoTimestamp(shoe.updatedAt)
    )

    fun assignmentToRow(
        asg: WorkAssignment,
        workshopId: String = WorkshopCloudConstants.WORKSHOP_ID
    ): Map<String, Any?> = linkedMapOf(
        "workshop_id" to workshopId,
        "legacy_id" to asg.id,
        "order_legacy_id" to asg.orderId,
        "order_number" to asg.orderNumber,
        "shoe_legacy_id" to asg.shoeId,
        "shoe_code" to asg.shoeCode,
        "shoe_summary" to asg.shoeSummary,
        "service_code" to asg.serviceCode,
        "service_name" to asg.serviceName,
        "stage_code" to asg.stageCode,
        "stage_name" to asg.stageName,
        "stage_order" to asg.stageOrder,
        "required_skill" to asg.requiredSkill,
        "estimated_minutes" to asg.estimatedMinutes,
        "wage_snapshot_rp" to asg.wageSnapshotRp,
        "require_qc" to asg.requireQc,
        "require_photo_before" to asg.requirePhotoBefore,
        "require_photo_process" to asg.requirePhotoProcess,
        "require_photo_after" to asg.requirePhotoAfter,
        "status" to asg.status,
        "technician_legacy_id" to asg.technicianId,
        "technician_name" to asg.technicianName,
        "assigned_to_uid" to asg.assignedToAccountId,
        "work_notes" to asg.workNotes,
        "qc_rejection_reason" to asg.qcRejectionReason,
        "rework_count" to asg.reworkCount,
        "photo_count" to asg.photoCount,
        "archived" to asg.archived,
        "archive_batch_id" to asg.archiveBatchId,
        "deadline_at" to toIsoTimestamp(asg.deadlineMillis),
        "started_at" to toIsoTimestamp(asg.startedAtMillis),
        "completed_at" to toIsoTimestamp(asg.completedAtMillis),
        "created_at" to toIsoTimestamp(asg.createdAt),
        "updated_at" to toIsoTimestamp(asg.updatedAt)
    ).apply {
        asg.stageQueueNumber?.let { put("stage_queue_number", it) }
        asg.queueEligibleAtMillis?.let { put("queue_eligible_at", toIsoTimestamp(it)) }
        if (asg.queueBlocksFollowing) put("queue_blocks_following", true)
        asg.claimedAtMillis?.let { put("claimed_at", toIsoTimestamp(it)) }
        asg.workResult?.let { put("work_result", it) }
    }

    /**
     * Phase 9 Image Storage Protection: Preserves Google Drive Owner File IDs & Firebase Storage URLs verbatim.
     */
    fun orderPhotoMetadataToRow(
        photo: OrderPhoto,
        workshopId: String = WorkshopCloudConstants.WORKSHOP_ID
    ): Map<String, Any?> = linkedMapOf(
        "workshop_id" to workshopId,
        "legacy_id" to photo.id,
        "order_legacy_id" to photo.orderId,
        "shoe_legacy_id" to photo.shoeId,
        "doc_type" to photo.docType,
        "is_primary" to photo.isPrimary,
        "caption" to photo.caption,
        "mime_type" to photo.mimeType,
        "file_size_bytes" to photo.fileSizeBytes,
        "storage_provider" to (photo.storageProvider ?: "GOOGLE_DRIVE"),
        "drive_file_id" to photo.driveFileId,
        "drive_thumb_file_id" to photo.driveThumbFileId,
        "drive_folder_id" to photo.driveFolderId,
        "drive_file_name" to photo.driveFileName,
        "drive_category" to photo.driveCategory,
        "storage_path" to photo.storagePath,
        "download_url" to photo.downloadUrl,
        "thumbnail_path" to photo.thumbnailPath,
        "thumbnail_url" to photo.thumbnailUrl,
        "upload_status" to photo.uploadStatus,
        "upload_error" to photo.uploadError,
        "retry_count" to photo.retryCount,
        "uploaded_by_uid" to photo.uploadedById,
        "uploaded_by_name" to photo.uploadedByName,
        "created_at" to toIsoTimestamp(photo.createdAt)
    )

    fun workPhotoMetadataToRow(
        photo: WorkPhoto,
        workshopId: String = WorkshopCloudConstants.WORKSHOP_ID
    ): Map<String, Any?> = linkedMapOf(
        "workshop_id" to workshopId,
        "legacy_id" to photo.id,
        "assignment_legacy_id" to photo.assignmentId,
        "transaction_id" to photo.transactionId,
        "shoe_legacy_id" to photo.shoeId,
        "shoe_code" to photo.shoeCode,
        "photo_type" to photo.photoType,
        "caption" to photo.caption,
        "mime_type" to photo.mimeType,
        "file_size_bytes" to photo.fileSizeBytes,
        "storage_provider" to (photo.storageProvider ?: "GOOGLE_DRIVE"),
        "drive_file_id" to photo.driveFileId,
        "drive_thumb_file_id" to photo.driveThumbFileId,
        "drive_folder_id" to photo.driveFolderId,
        "drive_file_name" to photo.driveFileName,
        "drive_category" to photo.driveCategory,
        "storage_path" to photo.storagePath,
        "download_url" to photo.downloadUrl,
        "thumbnail_path" to photo.thumbnailPath,
        "thumbnail_url" to photo.thumbnailUrl,
        "upload_status" to photo.uploadStatus,
        "upload_error" to photo.uploadError,
        "retry_count" to photo.retryCount,
        "uploaded_by_uid" to photo.uploadedById,
        "uploaded_by_name" to photo.uploadedByName,
        "created_at" to toIsoTimestamp(photo.createdAt)
    )

    fun earningToRow(
        earning: TechnicianEarning,
        workshopId: String = WorkshopCloudConstants.WORKSHOP_ID
    ): Map<String, Any?> = linkedMapOf(
        "workshop_id" to workshopId,
        "legacy_id" to earning.id,
        "technician_legacy_id" to earning.technicianId,
        "technician_name" to earning.technicianName,
        "assignment_legacy_id" to earning.assignmentId,
        "shoe_legacy_id" to earning.shoeId,
        "shoe_code" to earning.shoeCode,
        "service_name" to earning.serviceName,
        "stage_name" to earning.stageName,
        "amount_rp" to earning.amountRp,
        "period_month" to earning.periodMonth,
        "payroll_legacy_id" to earning.payrollId,
        "paid_status" to earning.paidStatus,
        "earned_at" to toIsoTimestamp(earning.earnedAtMillis),
        "created_at" to toIsoTimestamp(earning.createdAt)
    )

    fun payrollToRow(
        payroll: Payroll,
        workshopId: String = WorkshopCloudConstants.WORKSHOP_ID
    ): Map<String, Any?> = linkedMapOf(
        "workshop_id" to workshopId,
        "legacy_id" to payroll.id,
        "technician_legacy_id" to payroll.technicianId,
        "technician_name" to payroll.technicianName,
        "period_month" to payroll.periodMonth,
        "stage_count" to payroll.stageCount,
        "gross_earnings_rp" to payroll.grossEarningsRp,
        "adjustment_total_rp" to payroll.adjustmentTotalRp,
        "total_paid_rp" to payroll.totalPaidRp,
        "outstanding_rp" to payroll.outstandingRp,
        "status" to payroll.status,
        "approved_by_uid" to payroll.approvedById,
        "created_at" to toIsoTimestamp(payroll.createdAt),
        "updated_at" to toIsoTimestamp(payroll.updatedAt)
    )

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}

/**
 * Executes Phase 5A (Local Backup), Phase 5B (Initial Batched Migration), and Phase 5C (Data Validation)
 * cleanly against Room + [SupabaseRestClient].
 */
class SupabaseBackupAndMigrationEngine(
    private val localDb: ReShoesDatabase?,
    private val restClient: SupabaseRestClient
) {
    /**
     * Phase 5A: Export complete local Room state into a deterministic JSON backup with SHA-256 checksum.
     */
    suspend fun createLocalBackupSnapshot(): LocalDatabaseBackupSnapshot = withContext(Dispatchers.IO) {
        val db = requireNotNull(localDb) { "Local Room database is required to export snapshot" }
        val dao = db.dao()
        val posDao = db.posOperationsDao()
        val invDao = db.inventoryAndCatalogDao()

        val technicians = dao.observeTechnicians().first().map { it.toDomain() }
        val templates = dao.observeServiceTemplates().first().map { it.toDomain() }
        val catalogItems = invDao.observeCatalogItems().first().map { it.toDomain() }
        val inventoryItems = invDao.observeInventoryItems().first().map { it.toDomain() }
        val inventoryMovements = invDao.getAllInventoryMovementsOnce().map { it.toDomain() }
        val orders = dao.observeOrders().first().map { it.toDomain() }
        val shoes = dao.observeShoes().first().map { it.toDomain() }
        val assignments = dao.observeAssignments().first().map { it.toDomain() }
        val earnings = dao.observeEarnings().first().map { it.toDomain() }
        val payrolls = dao.observePayrolls().first().map { it.toDomain() }
        val orderPhotos = posDao.observeOrderPhotos().first().map { it.toDomain() }
        val workPhotos = dao.observeWorkPhotos().first().map { it.toDomain() }

        val counts = linkedMapOf(
            "technicians" to technicians.size,
            "service_templates" to templates.size,
            "service_catalog_items" to catalogItems.size,
            "inventory_items" to inventoryItems.size,
            "inventory_movements" to inventoryMovements.size,
            "orders" to orders.size,
            "shoes" to shoes.size,
            "work_assignments" to assignments.size,
            "technician_earnings" to earnings.size,
            "payrolls" to payrolls.size,
            "order_photos" to orderPhotos.size,
            "work_photos" to workPhotos.size
        )

        val root = linkedMapOf<String, Any?>(
            "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
            "schema_version" to 7,
            "technicians" to technicians.map { SupabaseEntitySerializer.technicianToRow(it) },
            "service_templates" to templates.map { SupabaseEntitySerializer.serviceTemplateToRow(it) },
            "service_catalog_items" to catalogItems.map { SupabaseEntitySerializer.catalogItemToRow(it) },
            "inventory_items" to inventoryItems.map { SupabaseEntitySerializer.inventoryItemToRow(it) },
            "inventory_movements" to inventoryMovements.map { SupabaseEntitySerializer.inventoryMovementToRow(it) },
            "orders" to orders.map { SupabaseEntitySerializer.orderToRow(it) },
            "shoes" to shoes.map { SupabaseEntitySerializer.shoeToRow(it) },
            "work_assignments" to assignments.map { SupabaseEntitySerializer.assignmentToRow(it) },
            "technician_earnings" to earnings.map { SupabaseEntitySerializer.earningToRow(it) },
            "payrolls" to payrolls.map { SupabaseEntitySerializer.payrollToRow(it) },
            "order_photos" to orderPhotos.map { SupabaseEntitySerializer.orderPhotoMetadataToRow(it) },
            "work_photos" to workPhotos.map { SupabaseEntitySerializer.workPhotoMetadataToRow(it) }
        )

        val jsonText = SupabaseJson.encode(root)
        LocalDatabaseBackupSnapshot(
            exportedAtMillis = System.currentTimeMillis(),
            workshopId = WorkshopCloudConstants.WORKSHOP_ID,
            tableRecordCounts = counts,
            totalRecords = counts.values.sum(),
            sha256Checksum = SupabaseEntitySerializer.sha256Hex(jsonText),
            backupJson = jsonText
        )
    }

    /**
     * Phase 5B: Idempotently migrates local backup snapshot into Supabase PostgreSQL in strict FK order.
     */
    @Suppress("UNCHECKED_CAST")
    suspend fun migrateSnapshotToSupabase(
        snapshot: LocalDatabaseBackupSnapshot,
        userRole: String = "OWNER"
    ): SupabaseMigrationBatchReport = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val root = SupabaseJson.parseObject(snapshot.backupJson).orEmpty()
        val migrationPlan = listOf(
            "technicians" to "workshop_id,legacy_id",
            "inventory_items" to "workshop_id,legacy_id",
            "service_catalog_items" to "workshop_id,catalog_code",
            "service_templates" to "workshop_id,legacy_id",
            "orders" to "workshop_id,legacy_id",
            "shoes" to "workshop_id,legacy_id",
            "work_assignments" to "workshop_id,legacy_id",
            "inventory_movements" to "workshop_id,legacy_id",
            "order_photos" to "workshop_id,legacy_id",
            "work_photos" to "workshop_id,legacy_id",
            "technician_earnings" to "workshop_id,legacy_id",
            "payrolls" to "workshop_id,legacy_id"
        )

        val results = mutableListOf<TableMigrationResult>()
        for ((table, conflictCols) in migrationPlan) {
            val rows = (root[table] as? List<*>)
                ?.mapNotNull { it as? Map<String, Any?> }
                .orEmpty()
            val total = rows.size
            if (total == 0) {
                results.add(TableMigrationResult(table, 0, 0, true))
                continue
            }

            var uploaded = 0
            var errorMsg: String? = null
            val batchSize = 100
            var offset = 0
            while (offset < total) {
                val end = minOf(offset + batchSize, total)
                val chunk = rows.subList(offset, end)
                when (val res = restClient.upsertRows(table, chunk, conflictCols, "MIGRATION:$table", userRole)) {
                    is SupabaseApiResult.Success -> uploaded += chunk.size
                    is SupabaseApiResult.Conflict -> {
                        errorMsg = res.message
                        break
                    }
                    is SupabaseApiResult.PermissionDenied -> {
                        errorMsg = res.message
                        break
                    }
                    is SupabaseApiResult.Failure -> {
                        errorMsg = res.message
                        break
                    }
                }
                offset = end
            }
            results.add(
                TableMigrationResult(
                    tableName = table,
                    localCount = total,
                    uploadedCount = uploaded,
                    succeeded = errorMsg == null && uploaded == total,
                    errorMessage = errorMsg
                )
            )
        }

        SupabaseMigrationBatchReport(
            startedAtMillis = started,
            finishedAtMillis = System.currentTimeMillis(),
            backupChecksum = snapshot.sha256Checksum,
            tableResults = results
        )
    }

    /**
     * Phase 5C: Compares local record counts vs live Supabase PostgreSQL counts across core modules.
     */
    suspend fun validateDataParity(
        localCounts: Map<String, Int>,
        userRole: String = "OWNER"
    ): SupabaseDataValidationReport = withContext(Dispatchers.IO) {
        val checks = listOf(
            "Orders" to "orders",
            "Shoes / Order Items" to "shoes",
            "Services Catalog" to "service_catalog_items",
            "Service Templates" to "service_templates",
            "Inventory Items" to "inventory_items",
            "Inventory Movements" to "inventory_movements",
            "Work Assignments" to "work_assignments",
            "Technician Earnings" to "technician_earnings",
            "Monthly Payrolls" to "payrolls",
            "Order Photos Metadata" to "order_photos",
            "Work Photos Metadata" to "work_photos"
        )
        val filter = mapOf("workshop_id" to "eq.${WorkshopCloudConstants.WORKSHOP_ID}")
        val entries = checks.map { (label, table) ->
            val local = localCounts[table] ?: 0
            when (val res = restClient.countRows(table, filter, "PARITY_VALIDATION", userRole)) {
                is SupabaseApiResult.Success -> {
                    val remote = res.data
                    val matched = remote == local.toLong()
                    TableParityEntry(
                        moduleLabel = label,
                        supabaseTable = table,
                        localCount = local,
                        remoteCount = remote,
                        matched = matched,
                        statusNote = if (matched) "MATCHED ($local = $remote)" else "MISMATCH (local=$local vs cloud=$remote)"
                    )
                }
                is SupabaseApiResult.PermissionDenied -> TableParityEntry(
                    label, table, local, -1L, false, "RLS DENIED: ${res.message}"
                )
                is SupabaseApiResult.Conflict -> TableParityEntry(
                    label, table, local, -1L, false, "CONFLICT: ${res.message}"
                )
                is SupabaseApiResult.Failure -> TableParityEntry(
                    label, table, local, -1L, false, "ERROR: ${res.message}"
                )
            }
        }
        SupabaseDataValidationReport(
            validatedAtMillis = System.currentTimeMillis(),
            entries = entries
        )
    }
}
