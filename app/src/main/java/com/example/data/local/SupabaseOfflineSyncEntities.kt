package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Sync lifecycle state for offline-first Supabase operations.
 */
enum class OfflineSyncStatus {
    SYNCED,
    PENDING,
    SYNCING,
    FAILED,
    CONFLICT
}

/**
 * Room table backing the persistent Offline Pending Operations Queue (Phase 7).
 * Uses a unique [idempotencyKey] index so rapid double-taps or reconnect retries
 * can never create duplicate POS transactions, orders, payments, or stock movements.
 */
@Entity(
    tableName = "pending_sync_operations",
    indices = [
        Index(value = ["idempotencyKey"], unique = true),
        Index(value = ["syncStatus", "createdAt"]),
        Index(value = ["moduleName"])
    ]
)
data class PendingSyncOperationEntity(
    @PrimaryKey val id: String,
    val idempotencyKey: String,
    val moduleName: String,
    val tableName: String,
    val operationType: String, // UPSERT, UPDATE, DELETE
    val recordLegacyId: String,
    val payloadJson: String,
    val expectedVersion: Long? = null,
    val actorUid: String,
    val actorRole: String,
    val syncStatus: String = OfflineSyncStatus.PENDING.name,
    val retryCount: Int = 0,
    val lastHttpStatus: Int? = null,
    val lastError: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface PendingSyncDao {
    @Query("SELECT * FROM pending_sync_operations ORDER BY createdAt ASC")
    fun observeAllOperations(): Flow<List<PendingSyncOperationEntity>>

    @Query("SELECT * FROM pending_sync_operations WHERE syncStatus IN ('PENDING', 'FAILED') ORDER BY createdAt ASC")
    suspend fun getRetryableOperationsOnce(): List<PendingSyncOperationEntity>

    /**
     * Priority-ordered outbox drain:
     * 1 = orders & customers
     * 2 = order_payments & shoes
     * 3 = work_assignments, qc_inspections & technician_earnings
     * 4 = service_catalog_items, inventory_items & inventory_movements
     * 5 = all other operational/financial/media metadata rows
     * Within each priority band, strict FIFO by createdAt ASC preserves causality.
     */
    @Query(
        """
        SELECT * FROM pending_sync_operations
        WHERE syncStatus IN ('PENDING', 'FAILED') AND retryCount < :maxRetries
        ORDER BY
            CASE tableName
                WHEN 'customers' THEN 1
                WHEN 'orders' THEN 1
                WHEN 'shoes' THEN 2
                WHEN 'order_payments' THEN 2
                WHEN 'work_assignments' THEN 3
                WHEN 'qc_inspections' THEN 3
                WHEN 'technician_earnings' THEN 3
                WHEN 'service_catalog_items' THEN 4
                WHEN 'inventory_items' THEN 4
                WHEN 'inventory_movements' THEN 4
                ELSE 5
            END ASC,
            createdAt ASC
        """
    )
    suspend fun getRetryableOperationsPrioritizedOnce(maxRetries: Int = 5): List<PendingSyncOperationEntity>

    @Query("SELECT * FROM pending_sync_operations WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): PendingSyncOperationEntity?

    @Query("SELECT * FROM pending_sync_operations WHERE idempotencyKey = :key LIMIT 1")
    suspend fun findByIdempotencyKey(key: String): PendingSyncOperationEntity?

    @Query(
        """
        SELECT COUNT(*) > 0 FROM pending_sync_operations
        WHERE tableName = :tableName
          AND recordLegacyId = :recordLegacyId
          AND syncStatus IN ('PENDING', 'SYNCING', 'CONFLICT')
        """
    )
    suspend fun hasActiveLocalMutation(tableName: String, recordLegacyId: String): Boolean

    @Query(
        """
        SELECT * FROM pending_sync_operations
        WHERE tableName = :tableName
          AND recordLegacyId = :recordLegacyId
          AND syncStatus IN ('PENDING', 'SYNCING', 'CONFLICT')
        ORDER BY updatedAt DESC
        LIMIT 1
        """
    )
    suspend fun findActiveLocalMutation(tableName: String, recordLegacyId: String): PendingSyncOperationEntity?

    @Query("SELECT * FROM pending_sync_operations WHERE syncStatus = :status ORDER BY updatedAt DESC")
    suspend fun getOperationsByStatus(status: String): List<PendingSyncOperationEntity>

    @Query("SELECT COUNT(*) FROM pending_sync_operations WHERE syncStatus = :status")
    suspend fun countByStatus(status: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(operation: PendingSyncOperationEntity): Long

    @Query(
        """
        UPDATE pending_sync_operations
        SET syncStatus = :status,
            retryCount = :retryCount,
            lastHttpStatus = :httpStatus,
            lastError = :error,
            updatedAt = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updateOperationState(
        id: String,
        status: String,
        retryCount: Int,
        httpStatus: Int?,
        error: String?,
        updatedAt: Long
    )

    @Query(
        """
        UPDATE pending_sync_operations
        SET syncStatus = 'PENDING',
            retryCount = 0,
            lastError = NULL,
            updatedAt = :updatedAt
        WHERE syncStatus = 'FAILED'
        """
    )
    suspend fun resetFailedForRetry(updatedAt: Long): Int

    @Query(
        """
        UPDATE pending_sync_operations
        SET syncStatus = :newStatus,
            expectedVersion = NULL,
            retryCount = 0,
            lastError = :note,
            updatedAt = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun resolveConflictState(
        id: String,
        newStatus: String,
        note: String?,
        updatedAt: Long
    ): Int

    @Query(
        """
        UPDATE pending_sync_operations
        SET syncStatus = 'PENDING',
            updatedAt = :updatedAt
        WHERE syncStatus = 'SYNCING' AND updatedAt < :staleBeforeMillis
        """
    )
    suspend fun recoverStuckSyncingOperations(staleBeforeMillis: Long, updatedAt: Long): Int

    @Query("DELETE FROM pending_sync_operations WHERE syncStatus = 'SYNCED' AND updatedAt < :olderThanMillis")
    suspend fun pruneSyncedBefore(olderThanMillis: Long): Int
}
