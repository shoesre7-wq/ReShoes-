package com.example.data.localfirst

import com.example.data.local.AuditLogEntity
import com.example.data.local.FinancialPeriodSnapshotEntity
import com.example.data.local.InventoryItemEntity
import com.example.data.local.InventoryMovementEntity
import com.example.data.local.JsonCodec
import com.example.data.local.MasterServiceItemEntity
import com.example.data.local.OfflineSyncStatus
import com.example.data.local.OperatingExpenseEntity
import com.example.data.local.OrderEntity
import com.example.data.local.OrderPhotoEntity
import com.example.data.local.OtherFinancialEntryEntity
import com.example.data.local.OwnerFinancialTargetEntity
import com.example.data.local.PendingSyncOperationEntity
import com.example.data.local.PrinterReceiptSettingsEntity
import com.example.data.local.QcInspectionEntity
import com.example.data.local.ServiceTemplateEntity
import com.example.data.local.ShoeEntity
import com.example.data.local.StageProgressHistoryEntity
import com.example.data.local.SystemSettingsEntity
import com.example.data.local.TechnicianEarningEntity
import com.example.data.local.TechnicianEntity
import com.example.data.local.WhatsAppMessageLogEntity
import com.example.data.local.WhatsAppTemplateEntity
import com.example.data.local.WorkAssignmentEntity
import com.example.data.local.WorkPhotoEntity
import com.example.data.remote.WorkshopCloudConstants
import com.example.data.supabase.SupabaseJson
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Deterministic mappers from Room v7 entities into Supabase PostgreSQL column payloads
 * aligned with `001_reshoes_initial_schema.sql` and `003_reshoes_schema_alignment.sql`.
 */
object OutboxPayloadMappers {

    private val isoFormatter: DateTimeFormatter = DateTimeFormatter.ISO_INSTANT.withZone(ZoneOffset.UTC)

    fun toIso(millis: Long?): String? = millis?.let { isoFormatter.format(Instant.ofEpochMilli(it)) }

    fun newOutboxOperation(
        idempotencyKey: String,
        moduleName: String,
        tableName: String,
        operationType: String,
        recordLegacyId: String,
        payload: Map<String, Any?>,
        actorUid: String,
        actorRole: String,
        expectedVersion: Long? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): PendingSyncOperationEntity = PendingSyncOperationEntity(
        id = "outbox_${UUID.randomUUID().toString().replace("-", "").take(16)}",
        idempotencyKey = idempotencyKey,
        moduleName = moduleName,
        tableName = tableName,
        operationType = operationType.uppercase(),
        recordLegacyId = recordLegacyId,
        payloadJson = SupabaseJson.encode(payload),
        expectedVersion = expectedVersion,
        actorUid = actorUid,
        actorRole = actorRole,
        syncStatus = OfflineSyncStatus.PENDING.name,
        retryCount = 0,
        lastHttpStatus = null,
        lastError = null,
        createdAt = nowMillis,
        updatedAt = nowMillis
    )

    fun customerPayload(
        legacyId: String,
        fullName: String,
        phone: String?,
        nowMillis: Long
    ): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to legacyId,
        "full_name" to fullName.trim(),
        "phone" to phone?.trim()?.ifBlank { null },
        "created_at" to toIso(nowMillis),
        "updated_at" to toIso(nowMillis)
    )

    fun orderPayload(order: OrderEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to order.id,
        "order_number" to order.orderNumber,
        "customer_name" to order.customerName,
        "customer_phone" to order.customerPhone,
        "notes" to order.notes,
        "status" to order.status,
        "total_shoes" to order.totalShoes,
        "completed_shoes" to order.completedShoes,
        "subtotal_rp" to order.subtotalRp,
        "discount_rp" to order.discountRp,
        "total_amount_rp" to order.totalAmountRp,
        "amount_paid_rp" to order.amountPaidRp,
        "payment_status" to order.paymentStatus,
        "payment_method" to order.paymentMethod,
        "estimated_completion_at" to toIso(order.estimatedCompletionMillis),
        "archived" to order.archived,
        "created_by_uid" to order.createdById,
        "created_by_name" to order.createdByName,
        "created_at" to toIso(order.createdAt),
        "updated_at" to toIso(order.updatedAt)
    )

    fun orderPaymentPayload(
        legacyId: String,
        orderLegacyId: String,
        orderNumber: String,
        amountRp: Long,
        paymentMethod: String,
        note: String?,
        recordedByUid: String,
        recordedByName: String,
        idempotencyKey: String,
        nowMillis: Long
    ): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to legacyId,
        "order_legacy_id" to orderLegacyId,
        "order_number" to orderNumber,
        "amount_rp" to amountRp,
        "payment_method" to paymentMethod,
        "note" to note?.trim()?.ifBlank { null },
        "recorded_by_uid" to recordedByUid,
        "recorded_by_name" to recordedByName,
        "idempotency_key" to idempotencyKey,
        "created_at" to toIso(nowMillis)
    )

    fun shoePayload(shoe: ShoeEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to shoe.id,
        "order_legacy_id" to shoe.orderId,
        "order_number" to shoe.orderNumber,
        "shoe_code" to shoe.shoeCode,
        "brand" to shoe.brand,
        "model" to shoe.model,
        "color" to shoe.color,
        "size" to shoe.size,
        "condition_notes" to shoe.conditionNotes,
        "service_template_id" to shoe.serviceTemplateId,
        "service_name" to shoe.serviceName,
        "service_version" to shoe.serviceVersion,
        "price_rp" to shoe.priceRp,
        "material_cost_rp" to shoe.materialCostRp,
        "status" to shoe.status,
        "current_stage_index" to shoe.currentStageIndex,
        "total_stages" to shoe.totalStages,
        "archived" to shoe.archived,
        "created_at" to toIso(shoe.createdAt),
        "updated_at" to toIso(shoe.updatedAt)
    )

    fun assignmentPayload(a: WorkAssignmentEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to a.id,
        "order_legacy_id" to a.orderId,
        "order_number" to a.orderNumber,
        "shoe_legacy_id" to a.shoeId,
        "shoe_code" to a.shoeCode,
        "service_name" to a.serviceName,
        "stage_code" to a.stageCode,
        "stage_name" to a.stageName,
        "stage_order" to a.stageOrder,
        "tariff_rp" to a.tariffRp,
        "required_skill" to a.requiredSkill,
        "require_photo_before" to a.requirePhotoBefore,
        "require_photo_process" to a.requirePhotoProcess,
        "require_photo_after" to a.requirePhotoAfter,
        "require_qc" to a.requireQc,
        "technician_legacy_id" to a.technicianId,
        "technician_name" to a.technicianName,
        "status" to a.status,
        "rework_count" to a.reworkCount,
        "rework_reason" to a.reworkReason,
        "claimed_at" to toIso(a.claimedAt),
        "started_at" to toIso(a.startedAt),
        "submitted_at" to toIso(a.submittedAt),
        "completed_at" to toIso(a.completedAt),
        "archived" to a.archived,
        "created_at" to toIso(a.createdAt),
        "updated_at" to toIso(a.updatedAt)
    )

    fun orderPhotoPayload(p: OrderPhotoEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to p.id,
        "order_legacy_id" to p.orderId,
        "order_number" to p.orderNumber,
        "shoe_legacy_id" to p.shoeId,
        "photo_type" to p.photoType,
        "caption" to p.caption,
        "storage_provider" to p.storageProvider,
        "storage_path" to p.storagePath,
        "download_url" to p.downloadUrl,
        "thumbnail_url" to p.thumbnailUrl,
        "drive_file_id" to p.driveFileId,
        "drive_thumb_file_id" to p.driveThumbFileId,
        "mime_type" to p.mimeType,
        "file_size_bytes" to p.fileSizeBytes,
        "upload_status" to p.uploadStatus,
        "upload_error" to p.uploadError,
        "retry_count" to p.retryCount,
        "uploaded_by_uid" to p.uploadedById,
        "uploaded_by_name" to p.uploadedByName,
        "created_at" to toIso(p.createdAt)
    )

    fun workPhotoPayload(p: WorkPhotoEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to p.id,
        "assignment_legacy_id" to p.assignmentId,
        "shoe_legacy_id" to p.shoeId,
        "shoe_code" to p.shoeCode,
        "photo_type" to p.photoType,
        "caption" to p.caption,
        "storage_provider" to p.storageProvider,
        "storage_path" to p.storagePath,
        "download_url" to p.downloadUrl,
        "thumbnail_url" to p.thumbnailUrl,
        "drive_file_id" to p.driveFileId,
        "drive_thumb_file_id" to p.driveThumbFileId,
        "mime_type" to p.mimeType,
        "file_size_bytes" to p.fileSizeBytes,
        "upload_status" to p.uploadStatus,
        "upload_error" to p.uploadError,
        "retry_count" to p.retryCount,
        "uploaded_by_uid" to p.uploadedById,
        "uploaded_by_name" to p.uploadedByName,
        "created_at" to toIso(p.createdAt)
    )

    fun qcInspectionPayload(qc: QcInspectionEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to qc.id,
        "assignment_legacy_id" to qc.assignmentId,
        "shoe_legacy_id" to qc.shoeId,
        "shoe_code" to qc.shoeCode,
        "service_name" to qc.serviceName,
        "stage_name" to qc.stageName,
        "technician_legacy_id" to qc.technicianId,
        "technician_name" to qc.technicianName,
        "inspector_uid" to qc.inspectorId,
        "inspector_name" to qc.inspectorName,
        "result" to qc.result,
        "notes" to qc.notes,
        "rejection_reason" to qc.rejectionReason,
        "evidence_photo_id" to qc.evidencePhotoId,
        "created_at" to toIso(qc.createdAt)
    )

    fun technicianEarningPayload(e: TechnicianEarningEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to e.id,
        "technician_legacy_id" to e.technicianId,
        "technician_name" to e.technicianName,
        "assignment_legacy_id" to e.assignmentId,
        "shoe_legacy_id" to e.shoeId,
        "shoe_code" to e.shoeCode,
        "service_name" to e.serviceName,
        "stage_name" to e.stageName,
        "amount_rp" to e.amountRp,
        "period_month" to e.periodMonth,
        "payroll_legacy_id" to e.payrollId,
        "paid_status" to e.paidStatus,
        "earned_at" to toIso(e.earnedAtMillis),
        "created_at" to toIso(e.createdAt)
    )

    fun catalogItemPayload(item: MasterServiceItemEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "catalog_code" to item.code,
        "category" to item.category,
        "name" to item.name,
        "price_rp" to item.priceRp,
        "material_cost_rp" to item.materialCostRp,
        "linked_inventory_legacy_id" to item.linkedInventoryItemId,
        "linked_inventory_name" to item.linkedInventoryItemName,
        "linked_inventory_usage_qty" to item.linkedInventoryUsageQty,
        "mapped_template_code" to item.mappedTemplateCode,
        "description" to item.description,
        "active" to item.active,
        "updated_at" to toIso(item.updatedAt)
    )

    fun inventoryItemPayload(item: InventoryItemEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to item.id,
        "sku" to item.sku,
        "name" to item.name,
        "category" to item.category,
        "unit" to item.unit,
        "current_stock" to item.currentStock,
        "min_stock" to item.minStock,
        "unit_cost_rp" to item.unitCostRp,
        "supplier_name" to item.supplierName,
        "notes" to item.notes,
        "active" to item.active,
        "created_at" to toIso(item.createdAt),
        "updated_at" to toIso(item.updatedAt)
    )

    fun inventoryMovementPayload(m: InventoryMovementEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to m.id,
        "item_legacy_id" to m.itemId,
        "item_name" to m.itemName,
        "movement_type" to m.movementType,
        "quantity_delta" to m.quantityDelta,
        "balance_after" to m.balanceAfter,
        "unit_cost_rp" to m.unitCostRp,
        "reference_order_number" to m.referenceOrderNumber,
        "note" to m.note,
        "actor_uid" to m.actorId,
        "actor_name" to m.actorName,
        "created_at" to toIso(m.createdAt)
    )

    fun operatingExpensePayload(e: OperatingExpenseEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to e.id,
        "category_code" to e.categoryCode,
        "category_name" to e.categoryName,
        "title" to e.title,
        "amount_rp" to e.amountRp,
        "expense_date" to toIso(e.expenseDateMillis),
        "period_month" to e.periodMonth,
        "payment_method" to e.paymentMethod,
        "vendor_name" to e.vendorName,
        "status" to e.status,
        "recurring_monthly" to e.recurringMonthly,
        "note" to e.note,
        "proof_photo_base64" to e.proofPhotoBase64,
        "created_by_uid" to e.createdById,
        "created_by_name" to e.createdByName,
        "created_at" to toIso(e.createdAt),
        "updated_at" to toIso(e.updatedAt)
    )

    fun financialTargetPayload(t: OwnerFinancialTargetEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to t.id,
        "monthly_revenue_target_rp" to t.monthlyRevenueTargetRp,
        "monthly_net_profit_target_rp" to t.monthlyNetProfitTargetRp,
        "target_gross_margin_percent" to t.targetGrossMarginPercent,
        "target_net_margin_percent" to t.targetNetMarginPercent,
        "max_opex_ratio_percent" to t.maxOpexRatioPercent,
        "max_labor_ratio_percent" to t.maxLaborRatioPercent,
        "updated_at" to toIso(t.updatedAt)
    )

    fun otherFinancialEntryPayload(e: OtherFinancialEntryEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to e.id,
        "entry_type" to e.entryType,
        "title" to e.title,
        "amount_rp" to e.amountRp,
        "entry_date" to toIso(e.entryDateMillis),
        "period_month" to e.periodMonth,
        "note" to e.note,
        "created_by_uid" to e.createdById,
        "created_by_name" to e.createdByName,
        "created_at" to toIso(e.createdAt)
    )

    fun financialSnapshotPayload(s: FinancialPeriodSnapshotEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to s.id,
        "period_month" to s.periodMonth,
        "period_label" to s.periodLabel,
        "gross_revenue_rp" to s.grossRevenueRp,
        "direct_labor_cost_rp" to s.directLaborCostRp,
        "material_cost_rp" to s.materialCostRp,
        "gross_profit_rp" to s.grossProfitRp,
        "operating_expense_rp" to s.operatingExpenseRp,
        "other_income_rp" to s.otherIncomeRp,
        "other_expense_rp" to s.otherExpenseRp,
        "net_profit_rp" to s.netProfitRp,
        "order_count" to s.orderCount,
        "shoe_count" to s.shoeCount,
        "completed_shoe_count" to s.completedShoeCount,
        "locked" to s.locked,
        "locked_by_name" to s.lockedByName,
        "created_at" to toIso(s.createdAt)
    )

    fun serviceTemplatePayload(t: ServiceTemplateEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to t.id,
        "code" to t.code,
        "name" to t.name,
        "description" to t.description,
        "base_price_rp" to t.basePriceRp,
        "material_cost_rp" to t.materialCostRp,
        "version" to t.version,
        "active" to t.active,
        "stages_json" to JsonCodec.decodeStages(t.stagesJson).map { st ->
            linkedMapOf(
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
        },
        "created_at" to toIso(t.createdAt),
        "updated_at" to toIso(t.updatedAt)
    )

    fun technicianPayload(t: TechnicianEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to t.id,
        "name" to t.name,
        "phone" to t.phone,
        "skills" to JsonCodec.decodeStringList(t.skillsJson),
        "active" to t.active,
        "created_at" to toIso(t.createdAt),
        "updated_at" to toIso(t.updatedAt)
    )

    fun systemSettingsPayload(s: SystemSettingsEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to s.id,
        "shop_name" to s.shopName,
        "max_active_tasks_per_tech" to s.maxActiveTasksPerTech,
        "order_sequence" to s.orderSequence,
        "bi_monthly_cycle_months" to s.biMonthlyCycleMonths,
        "last_archive_period" to s.lastArchivePeriod,
        "next_archive_schedule" to s.nextArchiveSchedule,
        "image_storage_provider" to s.imageStorageProvider,
        "drive_web_app_url" to s.driveWebAppUrl,
        "drive_root_folder_id" to s.driveRootFolderId,
        "created_at" to toIso(s.createdAt),
        "updated_at" to toIso(s.updatedAt)
    )

    fun printerSettingsPayload(s: PrinterReceiptSettingsEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to s.id,
        "shop_name" to s.shopName,
        "shop_address" to s.shopAddress,
        "shop_phone" to s.shopPhone,
        "shop_instagram" to s.shopInstagram,
        "footer_note" to s.footerNote,
        "paper_width_mm" to s.paperWidthMm,
        "auto_print_on_order_created" to s.autoPrintOnOrderCreated,
        "show_logo_header" to s.showLogoHeader,
        "show_qr_code" to s.showQrCode,
        "saved_printer_name" to s.savedPrinterName,
        "saved_printer_address" to s.savedPrinterAddress,
        "updated_at" to toIso(s.updatedAt)
    )

    fun whatsAppTemplatePayload(t: WhatsAppTemplateEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "template_key" to t.key,
        "title" to t.title,
        "stage_code" to t.stageCode,
        "body" to t.body,
        "active" to t.active,
        "updated_at" to toIso(t.updatedAt)
    )

    fun whatsAppLogPayload(l: WhatsAppMessageLogEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to l.id,
        "event_key" to l.eventKey,
        "order_legacy_id" to l.orderId,
        "order_number" to l.orderNumber,
        "shoe_legacy_id" to l.shoeId,
        "stage_code" to l.stageCode,
        "template_key" to l.templateKey,
        "recipient_phone" to l.recipientPhone,
        "message_body" to l.messageBody,
        "attachment_path" to l.attachmentPath,
        "delivery_status" to l.deliveryStatus,
        "sent_by_uid" to l.sentById,
        "sent_by_name" to l.sentByName,
        "error_message" to l.errorMessage,
        "created_at" to toIso(l.createdAt)
    )

    fun stageHistoryPayload(h: StageProgressHistoryEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to h.id,
        "order_legacy_id" to h.orderId,
        "order_number" to h.orderNumber,
        "shoe_legacy_id" to h.shoeId,
        "shoe_code" to h.shoeCode,
        "assignment_legacy_id" to h.assignmentId,
        "stage_code" to h.stageCode,
        "stage_name" to h.stageName,
        "from_status" to h.fromStatus,
        "to_status" to h.toStatus,
        "actor_uid" to h.actorId,
        "actor_name" to h.actorName,
        "actor_role" to h.actorRole,
        "note" to h.note,
        "created_at" to toIso(h.createdAt)
    )

    fun auditLogPayload(log: AuditLogEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to log.id,
        "actor_uid" to log.actorId,
        "actor_name" to log.actorName,
        "actor_role" to log.actorRole,
        "action" to log.action,
        "entity_type" to log.entityType,
        "entity_id" to log.entityId,
        "details" to log.details,
        "created_at" to toIso(log.createdAt)
    )
}
