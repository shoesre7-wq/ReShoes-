package com.example.data.remote

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * Operational SLA categories and latency thresholds for ReShoes cloud connectivity.
 * Targets:
 * - Standard writes (order, status, price, QC, payment): <= 3,000 ms
 * - Initial sync / connection check: <= 5,000 ms
 * - Photo upload (compressed <= 2 MB): <= 10,000 ms
 * - Critical breach threshold (all operations): > 10,000 ms
 */
enum class ConnectivityOperation(
    val labelId: String,
    val targetMs: Long,
    val criticalMs: Long = 10_000L
) {
    ORDER_CREATE("Pembuatan Order", targetMs = 3_000L),
    ORDER_PAYMENT("Pembayaran POS", targetMs = 3_000L),
    SHOE_FINANCIAL_UPDATE("Update Harga Sepatu", targetMs = 3_000L),
    PRICE_TEMPLATE_UPDATE("Update Master Harga/Layanan", targetMs = 3_000L),
    TASK_CLAIM("Klaim Tugas Teknisi", targetMs = 3_000L),
    TASK_START("Mulai Pengerjaan", targetMs = 3_000L),
    TASK_SUBMIT_QC("Kirim Tugas ke QC", targetMs = 3_000L),
    QC_INSPECTION("Inspeksi QC", targetMs = 3_000L),
    PAYROLL_PAYMENT("Pembayaran Payroll", targetMs = 3_000L),
    SYNC_SNAPSHOT("Sinkronisasi Real-Time", targetMs = 5_000L),
    DRIVE_PING("Uji Koneksi Drive Owner", targetMs = 5_000L),
    PHOTO_UPLOAD("Upload Foto ke Drive Owner", targetMs = 10_000L)
}

data class LatencySample(
    val operation: ConnectivityOperation,
    val elapsedMs: Long,
    val success: Boolean,
    val targetBreached: Boolean,
    val criticalBreached: Boolean,
    val timestampMillis: Long,
    val detail: String = ""
)

data class OperationLatencySummary(
    val operation: ConnectivityOperation,
    val sampleCount: Int,
    val failureCount: Int,
    val avgMs: Long,
    val maxMs: Long,
    val lastMs: Long,
    val criticalBreachCount: Int
)

/**
 * Thread-safe, pure-JVM-testable telemetry tracker for measuring real backend response times.
 * Never throws or blocks operational flows; flags operations exceeding target or 10s critical SLA.
 */
object ConnectivityLatencyTracker {
    private const val MAX_SAMPLES = 200
    private val samples = CopyOnWriteArrayList<LatencySample>()
    @Volatile
    var logger: ((levelWarn: Boolean, message: String) -> Unit)? = { warn, msg ->
        runCatching {
            if (warn) android.util.Log.w("ReShoesLatency", msg)
            else android.util.Log.i("ReShoesLatency", msg)
        }
    }

    fun record(
        operation: ConnectivityOperation,
        elapsedMs: Long,
        success: Boolean,
        detail: String = "",
        nowMillis: Long = System.currentTimeMillis()
    ): LatencySample {
        val safeMs = elapsedMs.coerceAtLeast(0L)
        val targetBreached = safeMs > operation.targetMs
        val criticalBreached = safeMs > operation.criticalMs
        val sample = LatencySample(
            operation = operation,
            elapsedMs = safeMs,
            success = success,
            targetBreached = targetBreached,
            criticalBreached = criticalBreached,
            timestampMillis = nowMillis,
            detail = detail.take(120)
        )
        samples.add(sample)
        while (samples.size > MAX_SAMPLES) {
            runCatching { samples.removeAt(0) }
        }
        val statusLabel = if (success) "OK" else "FAIL"
        val slaTag = when {
            criticalBreached -> "CRITICAL_SLA_BREACH(>10s)"
            targetBreached -> "SLOW_WARNING(>${operation.targetMs}ms)"
            else -> "WITHIN_SLA"
        }
        logger?.invoke(
            criticalBreached || targetBreached || !success,
            "[${operation.name}] $statusLabel ${safeMs}ms [$slaTag] ${detail.take(80)}"
        )
        return sample
    }

    inline fun <T> measureResult(
        operation: ConnectivityOperation,
        detail: String = "",
        block: () -> Result<T>
    ): Result<T> {
        val start = System.nanoTime()
        val result = block()
        val elapsedMs = (System.nanoTime() - start) / 1_000_000L
        record(operation, elapsedMs, result.isSuccess, detail)
        return result
    }

    fun recentSamples(limit: Int = 50): List<LatencySample> =
        samples.toList().takeLast(limit.coerceAtLeast(1))

    fun summarize(): List<OperationLatencySummary> {
        val snapshot = samples.toList()
        return snapshot.groupBy { it.operation }.map { (op, list) ->
            val count = list.size
            OperationLatencySummary(
                operation = op,
                sampleCount = count,
                failureCount = list.count { !it.success },
                avgMs = if (count > 0) list.sumOf { it.elapsedMs } / count else 0L,
                maxMs = list.maxOfOrNull { it.elapsedMs } ?: 0L,
                lastMs = list.lastOrNull()?.elapsedMs ?: 0L,
                criticalBreachCount = list.count { it.criticalBreached }
            )
        }
    }

    fun clearForTesting() {
        samples.clear()
    }
}

/**
 * Pure-Kotlin idempotency guard that prevents duplicate writes caused by rapid double-clicks
 * or duplicate UI triggers while a mutation is in-flight or just succeeded within [cooldownWindowMs].
 * Failed mutations are NOT placed on cooldown so users can immediately retry after fixing an error.
 */
class MutationIdempotencyGuard(
    private val cooldownWindowMs: Long = 2_000L,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val lastSuccessAt = ConcurrentHashMap<String, Long>()

    fun tryAcquire(key: String): Boolean {
        val now = clock()
        val lastOk = lastSuccessAt[key]
        if (lastOk != null && (now - lastOk) < cooldownWindowMs) {
            return false
        }
        return inFlight.add(key)
    }

    fun release(key: String, succeeded: Boolean) {
        if (succeeded) {
            lastSuccessAt[key] = clock()
        }
        inFlight.remove(key)
    }

    fun isInFlight(key: String): Boolean = key in inFlight

    fun reset() {
        inFlight.clear()
        lastSuccessAt.clear()
    }
}

/**
 * Splits any write list into Firestore-safe chunks (strictly below Firestore's 500-write batch cap).
 */
object FirestoreBatchChunker {
    const val SAFE_MAX_OPS_PER_BATCH = 400

    fun <T> chunk(items: List<T>, maxPerBatch: Int = SAFE_MAX_OPS_PER_BATCH): List<List<T>> {
        if (items.isEmpty()) return emptyList()
        val safeLimit = maxPerBatch.coerceIn(1, 450)
        return items.chunked(safeLimit)
    }
}

/**
 * Validation & optimistic concurrency helper for Master Service Template updates.
 * Extracted as pure Kotlin so it can be deterministically verified in unit tests.
 */
object ServiceTemplateIntegrityGuard {
    data class ValidationResult(
        val valid: Boolean,
        val errorMessage: String? = null
    )

    fun validateInputs(
        name: String,
        stages: List<com.example.data.ServiceStageConfig>
    ): ValidationResult {
        if (name.trim().isEmpty()) {
            return ValidationResult(false, "Nama layanan wajib diisi.")
        }
        if (stages.isEmpty()) {
            return ValidationResult(false, "Minimal 1 tahapan pengerjaan wajib tersedia.")
        }
        val badStageName = stages.firstOrNull { it.name.trim().isEmpty() }
        if (badStageName != null) {
            return ValidationResult(false, "Semua tahapan wajib memiliki nama yang valid.")
        }
        val negativeTariff = stages.firstOrNull { it.tariffRp < 0L }
        if (negativeTariff != null) {
            return ValidationResult(false, "Tarif tahap '${negativeTariff.name}' tidak boleh negatif.")
        }
        val invalidMinutes = stages.firstOrNull { it.estimatedMinutes < 1L }
        if (invalidMinutes != null) {
            return ValidationResult(false, "Estimasi durasi tahap '${invalidMinutes.name}' minimal 1 menit.")
        }
        return ValidationResult(true)
    }

    fun checkOptimisticVersion(
        expectedClientVersion: Long,
        currentServerVersion: Long?
    ): ValidationResult {
        if (currentServerVersion == null) {
            return ValidationResult(true) // Creating new template
        }
        if (expectedClientVersion > 0L && currentServerVersion != expectedClientVersion) {
            return ValidationResult(
                valid = false,
                errorMessage = "Konflik pembaruan: Master Layanan baru saja diubah pengguna lain (versi server v$currentServerVersion vs tampilan v$expectedClientVersion). Buka ulang halaman layanan lalu simpan kembali."
            )
        }
        return ValidationResult(true)
    }

    fun nextServerVersion(currentServerVersion: Long?): Long =
        (currentServerVersion ?: 0L) + 1L
}

/**
 * Utility to measure bounded concurrency behavior in tests and production upload pipelines.
 */
class ConcurrencyMeter {
    private val active = AtomicInteger(0)
    private val peak = AtomicInteger(0)

    fun enter() {
        val current = active.incrementAndGet()
        peak.accumulateAndGet(current) { prev, cur -> maxOf(prev, cur) }
    }

    fun exit() {
        active.decrementAndGet()
    }

    fun maxObservedConcurrency(): Int = peak.get()
}
