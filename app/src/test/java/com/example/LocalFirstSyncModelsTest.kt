package com.example

import com.example.data.local.OfflineSyncStatus
import com.example.data.local.PendingSyncOperationEntity
import com.example.data.localfirst.LocalSyncUiStatus
import com.example.data.localfirst.evaluateLocalSyncSummary
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalFirstSyncModelsTest {

    @Test
    fun recordStatus_usesSyncStateForTheRequestedRecordOnly() {
        val summary = evaluateLocalSyncSummary(
            operations = listOf(
                operation("pending-order", "orders", "ord_1", OfflineSyncStatus.PENDING),
                operation("syncing-order", "orders", "ord_2", OfflineSyncStatus.SYNCING)
            ),
            isOnline = true,
            isCloudConfigured = true,
            hasConfirmedCloudSync = false
        )

        assertEquals(
            LocalSyncUiStatus.MENUNGGU_SINKRONISASI,
            summary.recordStatusFor("orders", "ord_1")
        )
        assertEquals(
            LocalSyncUiStatus.SEDANG_DISINKRONKAN,
            summary.recordStatusFor("orders", "ord_2")
        )
    }

    @Test
    fun evaluateSummary_doesNotClaimSyncWhenOfflineOrCloudUnconfigured() {
        val operation = operation("pending-order", "orders", "ord_1", OfflineSyncStatus.PENDING)

        val offline = evaluateLocalSyncSummary(
            operations = listOf(operation),
            isOnline = false,
            isCloudConfigured = true,
            hasConfirmedCloudSync = true
        )
        val unconfigured = evaluateLocalSyncSummary(
            operations = listOf(operation),
            isOnline = true,
            isCloudConfigured = false,
            hasConfirmedCloudSync = true
        )

        assertEquals(LocalSyncUiStatus.MENUNGGU_SINKRONISASI, offline.status)
        assertEquals(LocalSyncUiStatus.TERSIMPAN_DI_PERANGKAT, unconfigured.status)
    }

    private fun operation(
        id: String,
        table: String,
        recordId: String,
        status: OfflineSyncStatus
    ) = PendingSyncOperationEntity(
        id = id,
        idempotencyKey = id,
        moduleName = "TEST",
        tableName = table,
        operationType = "UPSERT",
        recordLegacyId = recordId,
        payloadJson = "{}",
        actorUid = "actor",
        actorRole = "OWNER",
        syncStatus = status.name
    )
}
