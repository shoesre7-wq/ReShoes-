package com.example.data.localfirst

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.ReShoesDatabase
import com.example.data.supabase.SupabaseRepositoryGateway
import java.util.concurrent.TimeUnit

private const val WORKER_TAG = "ReShoesOutboxWorker"

/**
 * Android WorkManager background synchronization worker for the ReShoes Local-First Outbox.
 *
 * Guarantees:
 * - Runs automatically when internet is available (`NetworkType.CONNECTED`).
 * - Survives app backgrounding, process death, and device reboot.
 * - Uses unique work names so duplicate parallel sync chains are prevented.
 * - Uses exponential backoff for transient server timeouts/5xx failures without deleting local data.
 */
class OutboxSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val startedAt = System.currentTimeMillis()
        return try {
            val gateway = customGatewayFactory?.invoke(applicationContext)
                ?: SupabaseRepositoryGateway(ReShoesDatabase.getInstance(applicationContext))

            if (!gateway.config.isConfigured) {
                return Result.success()
            }

            val flushResult = gateway.flushPendingQueue(isOnline = true)
            val elapsedMs = System.currentTimeMillis() - startedAt
            if (elapsedMs > 10_000L) {
                Log.w(
                    WORKER_TAG,
                    "Slow outbox background sync (${elapsedMs}ms): processed=${flushResult.processedCount}, synced=${flushResult.syncedCount}, failed=${flushResult.failedCount}"
                )
            }

            if (flushResult.hasRetryablePending && runAttemptCount < MAX_WORKER_RETRY_ATTEMPTS) {
                Result.retry()
            } else {
                Result.success()
            }
        } catch (e: Exception) {
            Log.e(WORKER_TAG, "OutboxSyncWorker exception (local data preserved): ${e.message}")
            if (runAttemptCount < MAX_WORKER_RETRY_ATTEMPTS) Result.retry() else Result.success()
        }
    }

    companion object {
        const val UNIQUE_IMMEDIATE_WORK_NAME = "reshoes_outbox_sync_immediate"
        const val UNIQUE_PERIODIC_WORK_NAME = "reshoes_outbox_sync_periodic"
        private const val MAX_WORKER_RETRY_ATTEMPTS = 5

        /** Optional override hook used exclusively by Robolectric/JVM automated tests. */
        @Volatile
        internal var customGatewayFactory: ((Context) -> SupabaseRepositoryGateway)? = null
    }
}

/**
 * WorkManager scheduling facade ensuring idempotent, non-duplicate background sync triggers.
 */
object OutboxSyncScheduler {

    private fun networkConstraints(): Constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    /**
     * Enqueues an immediate unique background sync job with `NetworkType.CONNECTED` and
     * exponential backoff. Calling this repeatedly after rapid local writes coalesces safely
     * without spawning duplicate parallel workers.
     */
    fun enqueueImmediateSync(context: Context) {
        runCatching {
            val request = OneTimeWorkRequestBuilder<OutboxSyncWorker>()
                .setConstraints(networkConstraints())
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    10L,
                    TimeUnit.SECONDS
                )
                .addTag("reshoes_outbox_sync")
                .build()

            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(
                    OutboxSyncWorker.UNIQUE_IMMEDIATE_WORK_NAME,
                    ExistingWorkPolicy.APPEND_OR_REPLACE,
                    request
                )
        }.onFailure { err ->
            Log.w(WORKER_TAG, "WorkManager immediate enqueue skipped: ${err.message}")
        }
    }

    /**
     * Schedules a periodic 15-minute WorkManager safeguard so unsynced data left after an
     * OS kill or reboot is automatically flushed once connectivity returns.
     */
    fun ensurePeriodicSync(context: Context) {
        runCatching {
            val request = PeriodicWorkRequestBuilder<OutboxSyncWorker>(
                15L,
                TimeUnit.MINUTES
            )
                .setConstraints(networkConstraints())
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    30L,
                    TimeUnit.SECONDS
                )
                .addTag("reshoes_outbox_periodic")
                .build()

            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(
                    OutboxSyncWorker.UNIQUE_PERIODIC_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
        }.onFailure { err ->
            Log.w(WORKER_TAG, "WorkManager periodic scheduling skipped: ${err.message}")
        }
    }
}
