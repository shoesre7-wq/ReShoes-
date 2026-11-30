package com.example.data.supabase

import com.example.data.local.OfflineSyncStatus
import com.example.data.local.PendingSyncDao
import com.example.data.local.PendingSyncOperationEntity
import com.example.data.local.ReShoesDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.util.UUID

data class SupabaseGatewayStatus(
    val backendMode: CloudBackendMode = CloudBackendMode.FIRESTORE_ACTIVE,
    val isConfigured: Boolean = false,
    val configMessage: String = "",
    val realtimeState: SupabaseRealtimeConnectionState = SupabaseRealtimeConnectionState.DISCONNECTED,
    val pendingQueueCount: Int = 0,
    val failedQueueCount: Int = 0,
    val conflictQueueCount: Int = 0,
    val lastSyncedAtMillis: Long? = null,
    val lastError: String? = null
)

data class OfflineQueueFlushResult(
    val processedCount: Int,
    val syncedCount: Int,
    val failedCount: Int,
    val conflictCount: Int,
    val skippedUnconfigured: Boolean = false
)

data class SupabaseReconnectResult(
    val connected: Boolean,
    val httpStatus: Int,
    val flushedCount: Int,
    val message: String
)

/**
 * Unified Repository Gateway bridging UI/ViewModel -> Room Cache + Offline Pending Queue ->
 * Supabase PostgreSQL REST + Realtime (Phases 4, 5D, 6, 7).
 *
 * Guarantees:
 * - Never crashes or disrupts existing Firestore/Room flows when `SUPABASE_URL`/`SUPABASE_ANON_KEY`
 *   are not yet configured by Owner (safe rollback standby mode).
 * - Deduplicates every offline/online write via unique `idempotencyKey` in Room `pending_sync_operations`.
 * - Tracks `SYNCED`, `PENDING`, `SYNCING`, `FAILED`, `CONFLICT` accurately and never marks an
 *   offline operation `SYNCED` until Supabase returns a confirmed HTTP 2xx server response.
 */
class SupabaseRepositoryGateway(
    private val localDb: ReShoesDatabase,
    val config: SupabaseConfig = SupabaseConfig.fromBuildConfig(),
    val restClient: SupabaseRestClient = SupabaseRestClient(config),
    val realtimeClient: SupabaseRealtimeClient = SupabaseRealtimeClient(config)
) {
    private val pendingDao: PendingSyncDao get() = localDb.pendingSyncDao()
    val migrationEngine = SupabaseBackupAndMigrationEngine(localDb, restClient)

    /** Singleton `supabase-kt` SDK client (Auth, Postgrest, Realtime) shared app-wide. */
    val sdkClient: io.github.jan.supabase.SupabaseClient?
        get() = SupabaseClient.getOrNull(config)

    private val _status = MutableStateFlow(
        SupabaseGatewayStatus(
            backendMode = if (config.isConfigured) CloudBackendMode.SUPABASE_DUAL_SYNC else CloudBackendMode.FIRESTORE_ACTIVE,
            isConfigured = config.isConfigured,
            configMessage = config.validation.reason
        )
    )
    val status: StateFlow<SupabaseGatewayStatus> = _status.asStateFlow()

    fun observePendingOperations(): Flow<List<PendingSyncOperationEntity>> =
        pendingDao.observeAllOperations()

    fun observePendingCount(): Flow<Int> =
        pendingDao.observeAllOperations().map { ops ->
            ops.count { it.syncStatus == OfflineSyncStatus.PENDING.name || it.syncStatus == OfflineSyncStatus.SYNCING.name }
        }

    fun startRealtimeIfConfigured(
        scope: CoroutineScope,
        userRole: String,
        onReconnected: suspend () -> Unit = {}
    ) {
        if (!config.isConfigured) return
        realtimeClient.connectAndSubscribe(
            scope = scope,
            userRole = userRole,
            onReconnected = {
                flushPendingQueue(isOnline = true)
                onReconnected()
            }
        )
    }

    fun stopRealtime() {
        realtimeClient.disconnect()
        _status.update { it.copy(realtimeState = SupabaseRealtimeConnectionState.DISCONNECTED) }
    }

    fun updateRealtimeState(state: SupabaseRealtimeConnectionState) {
        _status.update { it.copy(realtimeState = state) }
    }

    /**
     * Tears down and re-establishes the Supabase REST + Realtime connection, verifies live
     * endpoint health via PostgREST ping, and flushes queued offline operations.
     */
    suspend fun reconnect(
        scope: CoroutineScope,
        userRole: String,
        isOnline: Boolean,
        onReconnected: suspend () -> Unit = {}
    ): SupabaseReconnectResult = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            _status.update {
                it.copy(
                    backendMode = CloudBackendMode.FIRESTORE_ACTIVE,
                    isConfigured = false,
                    configMessage = config.validation.reason,
                    realtimeState = SupabaseRealtimeConnectionState.DISCONNECTED,
                    lastError = config.validation.reason
                )
            }
            return@withContext SupabaseReconnectResult(
                connected = false,
                httpStatus = 0,
                flushedCount = 0,
                message = config.validation.reason
            )
        }
        if (!isOnline) {
            val msg = "Perangkat sedang offline. Antrean sinkronisasi Supabase akan dikirim otomatis saat koneksi kembali."
            _status.update { it.copy(lastError = msg) }
            return@withContext SupabaseReconnectResult(
                connected = false,
                httpStatus = 0,
                flushedCount = 0,
                message = msg
            )
        }

        realtimeClient.disconnect()
        when (val ping = restClient.pingHealth(userRole = userRole)) {
            is SupabaseApiResult.Success -> {
                val now = System.currentTimeMillis()
                realtimeClient.connectAndSubscribe(
                    scope = scope,
                    userRole = userRole,
                    onReconnected = {
                        flushPendingQueue(isOnline = true)
                        onReconnected()
                    }
                )
                val flushed = flushPendingQueue(isOnline = true)
                _status.update {
                    it.copy(
                        backendMode = CloudBackendMode.SUPABASE_DUAL_SYNC,
                        isConfigured = true,
                        configMessage = "Terhubung ke Supabase PostgreSQL.",
                        lastSyncedAtMillis = now,
                        lastError = null,
                        realtimeState = realtimeClient.connectionState.value
                    )
                }
                SupabaseReconnectResult(
                    connected = true,
                    httpStatus = ping.httpStatus,
                    flushedCount = flushed.syncedCount,
                    message = "Koneksi ulang Supabase berhasil (${flushed.syncedCount} antrean tersinkron)."
                )
            }
            is SupabaseApiResult.PermissionDenied -> {
                val msg = "Autentikasi Supabase ditolak (HTTP ${ping.httpStatus}): ${ping.message}"
                _status.update { it.copy(lastError = msg) }
                SupabaseReconnectResult(false, ping.httpStatus, 0, msg)
            }
            is SupabaseApiResult.Conflict -> {
                val msg = "Konflik koneksi Supabase (HTTP ${ping.httpStatus}): ${ping.message}"
                _status.update { it.copy(lastError = msg) }
                SupabaseReconnectResult(false, ping.httpStatus, 0, msg)
            }
            is SupabaseApiResult.Failure -> {
                val msg = "Gagal terhubung ke Supabase: ${ping.message}"
                _status.update { it.copy(lastError = msg) }
                SupabaseReconnectResult(false, ping.httpStatus, 0, msg)
            }
        }
    }

    /**
     * Enqueues a mutation into the persistent Room offline queue with strict [idempotencyKey] deduplication,
     * and immediately attempts server sync when online + Supabase is configured.
     *
     * Returns the resulting [OfflineSyncStatus]:
     * - [OfflineSyncStatus.SYNCED] ONLY after confirmed 2xx response from Supabase server.
     * - [OfflineSyncStatus.PENDING] when offline, unconfigured, or transient network failure.
     * - [OfflineSyncStatus.CONFLICT] on HTTP 409 / optimistic lock mismatch.
     * - [OfflineSyncStatus.FAILED] on non-retryable 4xx / RLS denial.
     */
    suspend fun submitIdempotentMutation(
        idempotencyKey: String,
        moduleName: String,
        tableName: String,
        operationType: String, // UPSERT, UPDATE, DELETE
        recordLegacyId: String,
        payload: Map<String, Any?>,
        actorUid: String,
        actorRole: String,
        isOnline: Boolean,
        expectedVersion: Long? = null
    ): OfflineSyncStatus = withContext(Dispatchers.IO) {
        val existing = pendingDao.findByIdempotencyKey(idempotencyKey)
        if (existing != null) {
            return@withContext runCatching { OfflineSyncStatus.valueOf(existing.syncStatus) }
                .getOrDefault(OfflineSyncStatus.PENDING)
        }

        val now = System.currentTimeMillis()
        val opEntity = PendingSyncOperationEntity(
            id = "sync_${UUID.randomUUID().toString().replace("-", "").take(14)}",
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
            createdAt = now,
            updatedAt = now
        )
        val insertedRowId = pendingDao.insertIfAbsent(opEntity)
        if (insertedRowId == -1L) {
            return@withContext OfflineSyncStatus.PENDING
        }

        refreshQueueCounters()

        if (!config.isConfigured || !isOnline) {
            return@withContext OfflineSyncStatus.PENDING
        }

        executeSingleQueuedOperation(opEntity)
    }

    /**
     * Replays all PENDING and retryable FAILED operations in strict chronological order
     * once connectivity is restored (Phase 7).
     */
    suspend fun flushPendingQueue(isOnline: Boolean): OfflineQueueFlushResult = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            refreshQueueCounters()
            return@withContext OfflineQueueFlushResult(0, 0, 0, 0, skippedUnconfigured = true)
        }
        if (!isOnline) {
            refreshQueueCounters()
            return@withContext OfflineQueueFlushResult(0, 0, 0, 0)
        }

        val queue = pendingDao.getRetryableOperationsOnce()
        var synced = 0
        var failed = 0
        var conflict = 0

        for (op in queue) {
            if (op.retryCount >= 5) continue
            when (executeSingleQueuedOperation(op)) {
                OfflineSyncStatus.SYNCED -> synced++
                OfflineSyncStatus.CONFLICT -> conflict++
                OfflineSyncStatus.FAILED -> failed++
                else -> Unit
            }
        }

        val sevenDaysAgo = System.currentTimeMillis() - 7L * 24L * 60L * 60L * 1_000L
        pendingDao.pruneSyncedBefore(sevenDaysAgo)
        refreshQueueCounters()

        OfflineQueueFlushResult(
            processedCount = queue.size,
            syncedCount = synced,
            failedCount = failed,
            conflictCount = conflict
        )
    }

    private suspend fun executeSingleQueuedOperation(op: PendingSyncOperationEntity): OfflineSyncStatus {
        val now = System.currentTimeMillis()
        pendingDao.updateOperationState(
            id = op.id,
            status = OfflineSyncStatus.SYNCING.name,
            retryCount = op.retryCount,
            httpStatus = op.lastHttpStatus,
            error = null,
            updatedAt = now
        )

        val payload = SupabaseJson.parseObject(op.payloadJson).orEmpty()
        val onConflict = if (op.tableName == "service_catalog_items") {
            "workshop_id,catalog_code"
        } else {
            "workshop_id,legacy_id"
        }

        val apiResult: SupabaseApiResult<List<Map<String, Any?>>> = when (op.operationType) {
            "UPDATE" -> restClient.updateWithOptimisticLock(
                table = op.tableName,
                matchFilters = mapOf(
                    "legacy_id" to "eq.${op.recordLegacyId}"
                ),
                patch = payload,
                expectedVersion = op.expectedVersion,
                moduleName = op.moduleName,
                userRole = op.actorRole
            )
            "DELETE" -> restClient.deleteRows(
                table = op.tableName,
                matchFilters = mapOf(
                    "legacy_id" to "eq.${op.recordLegacyId}"
                ),
                moduleName = op.moduleName,
                userRole = op.actorRole
            )
            else -> restClient.upsertRows(
                table = op.tableName,
                rows = listOf(payload),
                onConflictColumns = onConflict,
                moduleName = op.moduleName,
                userRole = op.actorRole
            )
        }

        val doneAt = System.currentTimeMillis()
        val finalStatus = when (apiResult) {
            is SupabaseApiResult.Success -> {
                pendingDao.updateOperationState(
                    id = op.id,
                    status = OfflineSyncStatus.SYNCED.name,
                    retryCount = op.retryCount,
                    httpStatus = apiResult.httpStatus,
                    error = null,
                    updatedAt = doneAt
                )
                _status.update { it.copy(lastSyncedAtMillis = doneAt, lastError = null) }
                OfflineSyncStatus.SYNCED
            }
            is SupabaseApiResult.Conflict -> {
                pendingDao.updateOperationState(
                    id = op.id,
                    status = OfflineSyncStatus.CONFLICT.name,
                    retryCount = op.retryCount + 1,
                    httpStatus = apiResult.httpStatus,
                    error = apiResult.message,
                    updatedAt = doneAt
                )
                _status.update { it.copy(lastError = apiResult.message) }
                OfflineSyncStatus.CONFLICT
            }
            is SupabaseApiResult.PermissionDenied -> {
                pendingDao.updateOperationState(
                    id = op.id,
                    status = OfflineSyncStatus.FAILED.name,
                    retryCount = 5, // Non-retryable RLS denial
                    httpStatus = apiResult.httpStatus,
                    error = apiResult.message,
                    updatedAt = doneAt
                )
                _status.update { it.copy(lastError = apiResult.message) }
                OfflineSyncStatus.FAILED
            }
            is SupabaseApiResult.Failure -> {
                val nextStatus = if (apiResult.retryable) OfflineSyncStatus.PENDING else OfflineSyncStatus.FAILED
                pendingDao.updateOperationState(
                    id = op.id,
                    status = nextStatus.name,
                    retryCount = op.retryCount + 1,
                    httpStatus = apiResult.httpStatus,
                    error = apiResult.message,
                    updatedAt = doneAt
                )
                _status.update { it.copy(lastError = apiResult.message) }
                nextStatus
            }
        }

        refreshQueueCounters()
        return finalStatus
    }

    private suspend fun refreshQueueCounters() {
        val pending = pendingDao.countByStatus(OfflineSyncStatus.PENDING.name)
        val failed = pendingDao.countByStatus(OfflineSyncStatus.FAILED.name)
        val conflict = pendingDao.countByStatus(OfflineSyncStatus.CONFLICT.name)
        _status.update {
            it.copy(
                pendingQueueCount = pending,
                failedQueueCount = failed,
                conflictQueueCount = conflict,
                realtimeState = realtimeClient.connectionState.value
            )
        }
    }
}
