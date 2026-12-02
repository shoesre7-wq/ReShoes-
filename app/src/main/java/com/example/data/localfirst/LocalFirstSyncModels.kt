package com.example.data.localfirst

import com.example.data.local.OfflineSyncStatus
import com.example.data.local.PendingSyncOperationEntity

/**
 * 6-state Local-First Sync Status indicator labels mandated across the ReShoes UI.
 */
enum class LocalSyncUiStatus(
    val labelId: String,
    val shortLabelId: String,
    val descriptionId: String
) {
    TERSIMPAN_DI_PERANGKAT(
        labelId = "TERSIMPAN DI PERANGKAT",
        shortLabelId = "Lokal",
        descriptionId = "Data aman tersimpan di database lokal perangkat."
    ),
    MENUNGGU_SINKRONISASI(
        labelId = "MENUNGGU SINKRONISASI",
        shortLabelId = "Antrean",
        descriptionId = "Perubahan tersimpan lokal dan menunggu dikirim ke server."
    ),
    SEDANG_DISINKRONKAN(
        labelId = "SEDANG DISINKRONKAN",
        shortLabelId = "Sync...",
        descriptionId = "Mengirim perubahan lokal ke cloud di latar belakang."
    ),
    TERSINKRONISASI(
        labelId = "TERSINKRONISASI",
        shortLabelId = "Tersinkron",
        descriptionId = "Seluruh data lokal telah terkonfirmasi tersinkron dengan cloud."
    ),
    SINKRONISASI_GAGAL(
        labelId = "SINKRONISASI GAGAL",
        shortLabelId = "Gagal Sync",
        descriptionId = "Sebagian antrean gagal dikirim. Data lokal tetap aman dan dapat dicoba ulang."
    ),
    KONFLIK_DATA(
        labelId = "KONFLIK DATA",
        shortLabelId = "Konflik",
        descriptionId = "Ditemukan perbedaan versi lokal dan server yang perlu dikonfirmasi."
    )
}

/**
 * Aggregated Local-First Transactional Outbox summary observed reactively by UI and ViewModel.
 */
data class LocalFirstSyncSummary(
    val status: LocalSyncUiStatus = LocalSyncUiStatus.TERSIMPAN_DI_PERANGKAT,
    val pendingCount: Int = 0,
    val syncingCount: Int = 0,
    val failedCount: Int = 0,
    val conflictCount: Int = 0,
    val syncedCount: Int = 0,
    val lastLocalSaveDurationMs: Long? = null,
    val lastLocalSaveAtMillis: Long? = null,
    val lastCloudSyncAtMillis: Long? = null,
    val lastError: String? = null,
    val conflictItems: List<PendingSyncOperationEntity> = emptyList(),
    val failedItems: List<PendingSyncOperationEntity> = emptyList(),
    val pendingRecordKeys: Set<String> = emptySet(),
    val syncingRecordKeys: Set<String> = emptySet()
) {
    val totalUnsyncedCount: Int get() = pendingCount + syncingCount + failedCount + conflictCount

    fun recordStatusFor(tableName: String, recordLegacyId: String): LocalSyncUiStatus {
        val key = "$tableName:$recordLegacyId"
        return when {
            conflictItems.any { it.tableName == tableName && it.recordLegacyId == recordLegacyId } ->
                LocalSyncUiStatus.KONFLIK_DATA
            failedItems.any { it.tableName == tableName && it.recordLegacyId == recordLegacyId } ->
                LocalSyncUiStatus.SINKRONISASI_GAGAL
            key in syncingRecordKeys -> LocalSyncUiStatus.SEDANG_DISINKRONKAN
            key in pendingRecordKeys -> LocalSyncUiStatus.MENUNGGU_SINKRONISASI
            else -> status
        }
    }
}

/**
 * Result returned synchronously (after Room commit) by all Local-First write operations.
 */
data class LocalSaveResult<T>(
    val data: T,
    val localSaveDurationMs: Long,
    val queuedOperationIds: List<String>,
    val syncStatus: LocalSyncUiStatus = LocalSyncUiStatus.MENUNGGU_SINKRONISASI
)

/**
 * Pure deterministic evaluator for the 6-state Local-First Sync indicator.
 *
 * Anti-fabrication guarantee:
 * - Never returns [LocalSyncUiStatus.TERSINKRONISASI] when offline, unconfigured, or while any
 *   outbox operation remains PENDING, SYNCING, FAILED, or CONFLICT.
 */
fun evaluateLocalSyncSummary(
    operations: List<PendingSyncOperationEntity>,
    isOnline: Boolean,
    isCloudConfigured: Boolean,
    hasConfirmedCloudSync: Boolean,
    lastLocalSaveDurationMs: Long? = null,
    lastLocalSaveAtMillis: Long? = null,
    lastCloudSyncAtMillis: Long? = null
): LocalFirstSyncSummary {
    val pendingOps = operations.filter { it.syncStatus == OfflineSyncStatus.PENDING.name }
    val syncingOps = operations.filter { it.syncStatus == OfflineSyncStatus.SYNCING.name }
    val failedOps = operations.filter { it.syncStatus == OfflineSyncStatus.FAILED.name }
    val conflictOps = operations.filter { it.syncStatus == OfflineSyncStatus.CONFLICT.name }
    val syncedOps = operations.filter { it.syncStatus == OfflineSyncStatus.SYNCED.name }

    val latestError = (conflictOps + failedOps + pendingOps)
        .filter { !it.lastError.isNullOrBlank() }
        .maxByOrNull { it.updatedAt }
        ?.lastError

    val latestSyncedAt = syncedOps.maxOfOrNull { it.updatedAt } ?: lastCloudSyncAtMillis
    val effectiveCloudSynced = hasConfirmedCloudSync || latestSyncedAt != null

    val computedStatus = when {
        conflictOps.isNotEmpty() -> LocalSyncUiStatus.KONFLIK_DATA
        failedOps.isNotEmpty() -> LocalSyncUiStatus.SINKRONISASI_GAGAL
        syncingOps.isNotEmpty() -> LocalSyncUiStatus.SEDANG_DISINKRONKAN
        pendingOps.isNotEmpty() && !isCloudConfigured -> LocalSyncUiStatus.TERSIMPAN_DI_PERANGKAT
        pendingOps.isNotEmpty() -> LocalSyncUiStatus.MENUNGGU_SINKRONISASI
        isOnline && isCloudConfigured && effectiveCloudSynced -> LocalSyncUiStatus.TERSINKRONISASI
        else -> LocalSyncUiStatus.TERSIMPAN_DI_PERANGKAT
    }

    val pendingKeys = pendingOps
        .mapTo(linkedSetOf()) { "${it.tableName}:${it.recordLegacyId}" }
    val syncingKeys = syncingOps
        .mapTo(linkedSetOf()) { "${it.tableName}:${it.recordLegacyId}" }

    return LocalFirstSyncSummary(
        status = computedStatus,
        pendingCount = pendingOps.size,
        syncingCount = syncingOps.size,
        failedCount = failedOps.size,
        conflictCount = conflictOps.size,
        syncedCount = syncedOps.size,
        lastLocalSaveDurationMs = lastLocalSaveDurationMs,
        lastLocalSaveAtMillis = lastLocalSaveAtMillis,
        lastCloudSyncAtMillis = latestSyncedAt,
        lastError = latestError,
        conflictItems = conflictOps,
        failedItems = failedOps,
        pendingRecordKeys = pendingKeys,
        syncingRecordKeys = syncingKeys
    )
}

object OutboxTables {
    const val CUSTOMERS = "customers"
    const val ORDERS = "orders"
    const val SHOES = "shoes"
    const val ORDER_PAYMENTS = "order_payments"
    const val WORK_ASSIGNMENTS = "work_assignments"
    const val ORDER_PHOTOS = "order_photos"
    const val WORK_PHOTOS = "work_photos"
    const val QC_INSPECTIONS = "qc_inspections"
    const val TECHNICIAN_EARNINGS = "technician_earnings"
    const val PAYROLLS = "payrolls"
    const val PAYROLL_PAYMENTS = "payroll_payments"
    const val FINANCIAL_ADJUSTMENTS = "financial_adjustments"
    const val SERVICE_CATALOG_ITEMS = "service_catalog_items"
    const val INVENTORY_ITEMS = "inventory_items"
    const val INVENTORY_MOVEMENTS = "inventory_movements"
    const val SERVICE_TEMPLATES = "service_templates"
    const val TECHNICIANS = "technicians"
    const val OWNER_OPERATING_EXPENSES = "owner_operating_expenses"
    const val OWNER_FINANCIAL_TARGETS = "owner_financial_targets"
    const val OWNER_OTHER_FINANCIAL_ENTRIES = "owner_other_financial_entries"
    const val FINANCIAL_PERIOD_SNAPSHOTS = "financial_period_snapshots"
    const val APPLICATION_SETTINGS = "application_settings"
    const val PRINTER_RECEIPT_SETTINGS = "printer_receipt_settings"
    const val WHATSAPP_TEMPLATES = "whatsapp_templates"
    const val WHATSAPP_MESSAGE_LOGS = "whatsapp_message_logs"
    const val STAGE_PROGRESS_HISTORY = "stage_progress_history"
    const val ACTIVITY_LOGS = "activity_logs"
}
