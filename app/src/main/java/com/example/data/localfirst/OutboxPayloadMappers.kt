package com.example.data.localfirst

import com.example.data.local.AuditLogEntity
import com.example.data.local.FinancialPeriodSnapshotEntity
import com.example.data.local.InventoryItemEntity
import com.example.data.local.InventoryMovementEntity
import com.example.data.local.OfflineSyncStatus
import com.example.data.local.OrderEntity
import com.example.data.local.OrderPhotoEntity
import com.example.data.local.OwnerFinancialTargetEntity
import com.example.data.local.OwnerOperatingExpenseEntity
import com.example.data.local.OwnerOtherFinancialEntryEntity
import com.example.data.local.PendingSyncOperationEntity
import com.example.data.local.PrinterReceiptSettingsEntity
import com.example.data.local.QcInspectionEntity
import com.example.data.local.ServiceCatalogItemEntity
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
import com.example.data.supabase.SupabaseEntitySerializer
import java.util.UUID

/**
 * Deterministic Room-to-Supabase payload mappers aligned 1:1 with
 * `001_reshoes_initial_schema.sql` and `003_reshoes_schema_alignment.sql`.
 */
object OutboxPayloadMappers {

    fun toIso(millis: Long?): String? = SupabaseEntitySerializer.toIsoTimestamp(millis)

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

    fun customerFromOrderPayload(order: OrderEntity): Map<String, Any?> =
        SupabaseEntitySerializer.customerFromOrderToRow(order.toDomain())

    fun orderPayload(
        order: OrderEntity,
        idempotencyKey: String = "ord_${order.id}"
    ): Map<String, Any?> = SupabaseEntitySerializer.orderToRow(order.toDomain(), idempotencyKey = idempotencyKey)

    fun orderPaymentPayload(
        legacyId: String,
        orderLegacyId: String,
        orderNumber: String,
        amountRp: Long,
        paymentMethod: String,
        referenceNote: String?,
        recordedByUid: String,
        recordedByName: String,
        idempotencyKey: String,
        nowMillis: Long
    ): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to legacyId,
        "idempotency_key" to idempotencyKey,
        "order_legacy_id" to orderLegacyId,
        "order_number" to orderNumber,
        "amount_rp" to amountRp,
        "payment_method" to paymentMethod,
        "reference_note" to referenceNote?.trim()?.ifBlank { null },
        "recorded_by" to recordedByUid,
        "recorded_by_name" to recordedByName,
        "created_at" to toIso(nowMillis)
    )

    fun shoePayload(shoe: ShoeEntity): Map<String, Any?> =
        SupabaseEntitySerializer.shoeToRow(shoe.toDomain())

    fun assignmentPayload(a: WorkAssignmentEntity): Map<String, Any?> =
        SupabaseEntitySerializer.assignmentToRow(a.toDomain())

    fun orderPhotoPayload(p: OrderPhotoEntity): Map<String, Any?> =
        SupabaseEntitySerializer.orderPhotoMetadataToRow(p.toDomain())

    fun workPhotoPayload(p: WorkPhotoEntity): Map<String, Any?> =
        SupabaseEntitySerializer.workPhotoMetadataToRow(p.toDomain())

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
        "inspector_id" to qc.inspectorId,
        "inspector_name" to qc.inspectorName,
        "result" to qc.result,
        "notes" to qc.notes,
        "rejection_reason" to qc.rejectionReason,
        "evidence_photo_id" to qc.evidencePhotoId,
        "created_at" to toIso(qc.createdAt)
    )

    fun technicianEarningPayload(e: TechnicianEarningEntity): Map<String, Any?> =
        SupabaseEntitySerializer.earningToRow(e.toDomain())

    fun catalogItemPayload(item: ServiceCatalogItemEntity): Map<String, Any?> =
        SupabaseEntitySerializer.catalogItemToRow(item.toDomain())

    fun inventoryItemPayload(item: InventoryItemEntity): Map<String, Any?> =
        SupabaseEntitySerializer.inventoryItemToRow(item.toDomain())

    fun inventoryMovementPayload(
        m: InventoryMovementEntity,
        idempotencyKey: String = "inv_mv_${m.id}"
    ): Map<String, Any?> =
        SupabaseEntitySerializer.inventoryMovementToRow(m.toDomain(), idempotencyKey = idempotencyKey)

    fun operatingExpensePayload(e: OwnerOperatingExpenseEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to e.id,
        "expense_date" to toIso(e.expenseDateMillis),
        "category_code" to e.categoryCode,
        "category_name" to e.categoryName,
        "title" to e.title,
        "description" to e.description,
        "amount_rp" to e.amountRp,
        "payment_method" to e.paymentMethod,
        "vendor_name" to e.vendorName,
        "payment_account" to e.paymentAccount,
        "status" to e.status,
        "created_by" to e.createdById,
        "created_by_name" to e.createdByName,
        "approved_by" to e.approvedById,
        "created_at" to toIso(e.createdAt),
        "updated_at" to toIso(e.updatedAt)
    )

    fun financialTargetPayload(t: OwnerFinancialTargetEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to t.id,
        "period_label" to t.periodLabel,
        "target_monthly_revenue_rp" to t.targetMonthlyRevenueRp,
        "target_contribution_margin_pct" to t.targetContributionMarginPct,
        "target_operating_profit_margin_pct" to t.targetOperatingProfitMarginPct,
        "max_opex_ratio_pct" to t.maxOpexRatioPct,
        "updated_by" to t.updatedById,
        "updated_at" to toIso(t.updatedAt)
    )

    fun otherFinancialEntryPayload(e: OwnerOtherFinancialEntryEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to e.id,
        "entry_date" to toIso(e.entryDateMillis),
        "entry_type" to e.entryType,
        "title" to e.title,
        "notes" to e.notes,
        "amount_rp" to e.amountRp,
        "created_by" to e.createdById,
        "created_by_name" to e.createdByName,
        "created_at" to toIso(e.createdAt)
    )

    fun financialSnapshotPayload(s: FinancialPeriodSnapshotEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "legacy_id" to s.id,
        "period_label" to s.periodLabel,
        "period_start" to toIso(s.periodStartMillis),
        "period_end" to toIso(s.periodEndMillis),
        "recognized_revenue_rp" to s.recognizedRevenueRp,
        "direct_material_cost_rp" to s.directMaterialCostRp,
        "approved_technician_wages_rp" to s.approvedTechnicianWagesRp,
        "contribution_profit_rp" to s.contributionProfitRp,
        "total_opex_rp" to s.totalOpexRp,
        "operating_profit_rp" to s.operatingProfitRp,
        "other_income_rp" to s.otherIncomeRp,
        "other_expense_rp" to s.otherExpenseRp,
        "tax_expense_rp" to s.taxExpenseRp,
        "net_profit_rp" to s.netProfitRp,
        "total_orders_count" to s.totalOrdersCount,
        "total_pairs_count" to s.totalPairsCount,
        "locked_by_uid" to s.lockedById,
        "locked_by_name" to s.lockedByName,
        "locked_at" to toIso(s.lockedAtMillis)
    )

    fun serviceTemplatePayload(t: ServiceTemplateEntity): Map<String, Any?> =
        SupabaseEntitySerializer.serviceTemplateToRow(t.toDomain())

    fun technicianPayload(t: TechnicianEntity): Map<String, Any?> =
        SupabaseEntitySerializer.technicianToRow(t.toDomain())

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
        "connection_type" to s.connectionType,
        "bluetooth_device_name" to s.bluetoothDeviceName,
        "bluetooth_device_address" to s.bluetoothDeviceAddress,
        "paper_width_mm" to s.paperWidthMm,
        "font_size" to s.fontSize,
        "margin_mm" to s.marginMm,
        "line_spacing_px" to s.lineSpacingPx,
        "copies" to s.copies,
        "business_name" to s.businessName,
        "tagline" to s.tagline,
        "address_contact" to s.addressContact,
        "receipt_title" to s.receiptTitle,
        "policy_notes" to s.policyNotes,
        "closing_message" to s.closingMessage,
        "show_logo" to s.showLogo,
        "show_customer_phone" to s.showCustomerPhone,
        "show_cashier_name" to s.showCashierName,
        "show_deadline_estimate" to s.showDeadlineEstimate,
        "updated_by" to s.updatedById,
        "updated_at" to toIso(s.updatedAt)
    )

    fun whatsAppTemplatePayload(t: WhatsAppTemplateEntity): Map<String, Any?> = linkedMapOf(
        "workshop_id" to WorkshopCloudConstants.WORKSHOP_ID,
        "template_key" to t.templateKey,
        "title" to t.title,
        "body" to t.body,
        "active" to t.active,
        "require_admin_approval" to t.requireAdminApproval,
        "updated_by" to t.updatedById,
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
        "status" to l.status,
        "is_resend" to l.isResend,
        "error_message" to l.errorMessage,
        "sent_by_uid" to l.sentById,
        "sent_by_name" to l.sentByName,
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
        "previous_status" to h.previousStatus,
        "new_status" to h.newStatus,
        "actor_uid" to h.actorId,
        "actor_name" to h.actorName,
        "notes" to h.notes,
        "whatsapp_event_key" to h.whatsappEventKey,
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
