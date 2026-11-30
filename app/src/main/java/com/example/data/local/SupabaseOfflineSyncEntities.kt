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

    @Query("SELECT * FROM pending_sync_operations WHERE idempotencyKey = :key LIMIT 1")
    suspend fun findByIdempotencyKey(key: String): PendingSyncOperationEntity?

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

    @Query("DELETE FROM pending_sync_operations WHERE syncStatus = 'SYNCED' AND updatedAt < :olderThanMillis")
    suspend fun pruneSyncedBefore(olderThanMillis: Long): Int
}
