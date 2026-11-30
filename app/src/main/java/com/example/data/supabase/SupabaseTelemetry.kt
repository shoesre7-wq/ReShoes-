package com.example.data.supabase

import com.example.data.local.OfflineSyncStatus
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Structured Phase 10 telemetry record for every Supabase database/realtime operation.
 * Tracks Request Timestamp, Response Timestamp, Response Duration, HTTP Status, Error Message,
 * Module Name, User Role, and Sync Status, flagging SLA breaches (> target or > 10s critical).
 */
data class SupabaseOperationLog(
    val requestTimestampMillis: Long,
    val responseTimestampMillis: Long,
    val responseDurationMs: Long,
    val httpStatus: Int,
    val errorMessage: String?,
    val moduleName: String,
    val operationType: String,
    val userRole: String,
    val syncStatus: OfflineSyncStatus,
    val slaTargetMs: Long,
    val slaBreached: Boolean,
    val criticalBreached: Boolean
)

object SupabaseSlaTargets {
    const val READ_WRITE_UPDATE_MS = 3_000L
    const val REALTIME_DASHBOARD_MS = 5_000L
    const val RECONNECT_CRITICAL_MS = 10_000L
}

/**
 * Thread-safe telemetry recorder for Supabase operations (Phase 10 Performance & Connection Test).
 */
object SupabaseTelemetry {
    private const val MAX_LOGS = 250
    private val logs = CopyOnWriteArrayList<SupabaseOperationLog>()

    @Volatile
    var logger: ((isWarn: Boolean, msg: String) -> Unit)? = { warn, msg ->
        runCatching {
            if (warn) android.util.Log.w("ReShoesSupabase", msg)
            else android.util.Log.i("ReShoesSupabase", msg)
        }
    }

    fun record(
        requestTimestampMillis: Long,
        responseTimestampMillis: Long,
        httpStatus: Int,
        errorMessage: String?,
        moduleName: String,
        operationType: String,
        userRole: String,
        syncStatus: OfflineSyncStatus,
        slaTargetMs: Long = SupabaseSlaTargets.READ_WRITE_UPDATE_MS
    ): SupabaseOperationLog {
        val durationMs = (responseTimestampMillis - requestTimestampMillis).coerceAtLeast(0L)
        val slaBreached = durationMs > slaTargetMs
        val criticalBreached = durationMs > SupabaseSlaTargets.RECONNECT_CRITICAL_MS
        val entry = SupabaseOperationLog(
            requestTimestampMillis = requestTimestampMillis,
            responseTimestampMillis = responseTimestampMillis,
            responseDurationMs = durationMs,
            httpStatus = httpStatus,
            errorMessage = errorMessage?.take(200),
            moduleName = moduleName,
            operationType = operationType,
            userRole = userRole,
            syncStatus = syncStatus,
            slaTargetMs = slaTargetMs,
            slaBreached = slaBreached,
            criticalBreached = criticalBreached
        )
        logs.add(entry)
        while (logs.size > MAX_LOGS) {
            runCatching { logs.removeAt(0) }
        }
        val warn = criticalBreached || slaBreached || httpStatus >= 400 || errorMessage != null
        logger?.invoke(
            warn,
            "[Supabase:$moduleName:$operationType] role=$userRole http=$httpStatus dur=${durationMs}ms status=${syncStatus.name}" +
                (if (criticalBreached) " [CRITICAL>10s]" else if (slaBreached) " [SLOW>${slaTargetMs}ms]" else "") +
                (if (!errorMessage.isNullOrBlank()) " err=${errorMessage.take(80)}" else "")
        )
        return entry
    }

    fun recentLogs(limit: Int = 50): List<SupabaseOperationLog> =
        logs.toList().takeLast(limit.coerceAtLeast(1))

    fun criticalBreachCount(): Int = logs.count { it.criticalBreached }

    fun clearForTesting() {
        logs.clear()
    }
}
