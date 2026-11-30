package com.example.data.remote

import com.example.data.AppRole
import com.example.data.Order
import com.example.data.OrderPhoto
import com.example.data.OrderStatus
import com.example.data.PhotoType
import com.example.data.PinAccount
import com.example.data.QcInspection
import com.example.data.Shoe
import com.example.data.StageProgressHistory
import com.example.data.WhatsAppMessageLog
import com.example.data.WorkAssignment
import com.example.data.WorkPhoto
import com.example.util.Formatters
import com.google.firebase.Timestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Locale

data class MonthlyOrderGroupSummary(
    val periodMonth: String,
    val periodLabel: String,
    val totalOrders: Int,
    val completedOrArchivedOrders: Int,
    val inProgressOrders: Int,
    val targetOrders: Int,
    val targetShoes: Int,
    val targetAssignments: Int,
    val targetOrderPhotos: Int,
    val targetWorkPhotos: Int,
    val targetQcInspections: Int,
    val targetStageHistory: Int,
    val targetWhatsAppLogs: Int,
    val totalBillRp: Long
) {
    val totalPhotosAndLogs: Int
        get() = targetOrderPhotos + targetWorkPhotos + targetQcInspections + targetStageHistory + targetWhatsAppLogs

    val totalDocumentsToDelete: Int
        get() = targetOrders + targetShoes + targetAssignments + totalPhotosAndLogs
}

data class MonthlyBatchResetPlan(
    val selectedMonths: List<String>,
    val monthSummaries: List<MonthlyOrderGroupSummary>,
    val includeActiveOrders: Boolean,
    val confirmationChallenge: String
) {
    val totalOrdersInSelectedMonths: Int get() = monthSummaries.sumOf { it.totalOrders }
    val totalTargetOrders: Int get() = monthSummaries.sumOf { it.targetOrders }
    val totalTargetShoes: Int get() = monthSummaries.sumOf { it.targetShoes }
    val totalTargetAssignments: Int get() = monthSummaries.sumOf { it.targetAssignments }
    val totalTargetOrderPhotos: Int get() = monthSummaries.sumOf { it.targetOrderPhotos }
    val totalTargetWorkPhotos: Int get() = monthSummaries.sumOf { it.targetWorkPhotos }
    val totalTargetQcInspections: Int get() = monthSummaries.sumOf { it.targetQcInspections }
    val totalTargetStageHistory: Int get() = monthSummaries.sumOf { it.targetStageHistory }
    val totalTargetWhatsAppLogs: Int get() = monthSummaries.sumOf { it.targetWhatsAppLogs }
    val protectedActiveOrdersCount: Int
        get() = if (includeActiveOrders) 0 else monthSummaries.sumOf { it.inProgressOrders }
    val totalBillRpInTarget: Long get() = monthSummaries.sumOf { it.totalBillRp }
    val totalDocumentsToDelete: Int get() = monthSummaries.sumOf { it.totalDocumentsToDelete }
    val estimatedFirestoreBatches: Int
        get() = if (totalDocumentsToDelete == 0) 0 else ((totalDocumentsToDelete + 399) / 400) + 1
}

/**
 * Explicit user confirmation proof required by [MonthlyOrderBatchResetUtility.batchResetOrdersByMonth]
 * so destructive monthly batch resets cannot run accidentally without user confirmation.
 */
data class BatchResetConfirmation(
    val selectedMonths: List<String>,
    val expectedChallenge: String,
    val typedInput: String,
    val acknowledgedPermanentDeletion: Boolean
) {
    fun isVerifiedFor(targetMonths: Collection<String>): Boolean {
        val normalizedTarget = targetMonths.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
        val normalizedConfirmed = selectedMonths.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
        if (normalizedTarget.isEmpty() || normalizedTarget != normalizedConfirmed) return false
        if (!acknowledgedPermanentDeletion) return false
        val canonicalChallenge = MonthlyOrderBatchResetPlanner.createConfirmationChallenge(normalizedTarget)
        if (!expectedChallenge.equals(canonicalChallenge, ignoreCase = true)) return false
        return typedInput.trim().equals(canonicalChallenge, ignoreCase = true)
    }
}

data class MonthlyBatchResetResult(
    val resetMonths: List<String>,
    val deletionResult: OrderDeletionResult,
    val batchesCommitted: Int,
    val serverReconciledOrdersCount: Int
)

/**
 * Pure data management planner for grouping Firestore order collections by month (YYYY-MM),
 * computing deletion impact across related operational collections, and generating/validating
 * human-verifiable confirmation challenges.
 */
object MonthlyOrderBatchResetPlanner {

    fun createConfirmationChallenge(selectedMonths: Collection<String>): String {
        val clean = selectedMonths.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
        return when (clean.size) {
            0 -> "RESET"
            1 -> "RESET ${clean.first()}"
            else -> "RESET ${clean.size} BULAN"
        }
    }

    fun validateConfirmation(
        confirmation: BatchResetConfirmation,
        selectedMonths: Collection<String>
    ): Boolean = confirmation.isVerifiedFor(selectedMonths)

    fun groupOrdersByMonth(
        includeActiveOrders: Boolean,
        orders: List<Order>,
        shoes: List<Shoe>,
        assignments: List<WorkAssignment>,
        orderPhotos: List<OrderPhoto>,
        workPhotos: List<WorkPhoto>,
        qcInspections: List<QcInspection>,
        stageHistory: List<StageProgressHistory>,
        whatsAppLogs: List<WhatsAppMessageLog>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<MonthlyOrderGroupSummary> {
        val months = OrderMaintenancePlanner.availableOrderMonths(orders, nowMillis)
        return months.map { periodMonth ->
            val preview = OrderMaintenancePlanner.buildMonthlyResetPreview(
                periodMonth = periodMonth,
                includeActiveOrders = includeActiveOrders,
                orders = orders,
                shoes = shoes,
                assignments = assignments,
                orderPhotos = orderPhotos,
                workPhotos = workPhotos,
                qcInspections = qcInspections,
                stageHistory = stageHistory,
                whatsAppLogs = whatsAppLogs
            )
            MonthlyOrderGroupSummary(
                periodMonth = preview.periodMonth,
                periodLabel = preview.periodLabel,
                totalOrders = preview.totalOrdersInMonth,
                completedOrArchivedOrders = preview.completedOrArchivedOrders,
                inProgressOrders = preview.inProgressOrders,
                targetOrders = preview.targetOrdersCount,
                targetShoes = preview.targetShoesCount,
                targetAssignments = preview.targetAssignmentsCount,
                targetOrderPhotos = preview.targetOrderPhotosCount,
                targetWorkPhotos = preview.targetWorkPhotosCount,
                targetQcInspections = preview.targetQcInspectionsCount,
                targetStageHistory = preview.targetStageHistoryCount,
                targetWhatsAppLogs = preview.targetWhatsAppLogsCount,
                totalBillRp = preview.totalBillRpInTarget
            )
        }
    }

    fun buildBatchResetPlan(
        selectedMonths: Collection<String>,
        includeActiveOrders: Boolean,
        orders: List<Order>,
        shoes: List<Shoe>,
        assignments: List<WorkAssignment>,
        orderPhotos: List<OrderPhoto>,
        workPhotos: List<WorkPhoto>,
        qcInspections: List<QcInspection>,
        stageHistory: List<StageProgressHistory>,
        whatsAppLogs: List<WhatsAppMessageLog>,
        nowMillis: Long = System.currentTimeMillis()
    ): MonthlyBatchResetPlan {
        val normalizedSelected = selectedMonths
            .map { it.trim() }
            .filter { OrderMaintenancePlanner.isValidPeriodMonth(it) }
            .distinct()
            .sortedDescending()
        val allGroups = groupOrdersByMonth(
            includeActiveOrders = includeActiveOrders,
            orders = orders,
            shoes = shoes,
            assignments = assignments,
            orderPhotos = orderPhotos,
            workPhotos = workPhotos,
            qcInspections = qcInspections,
            stageHistory = stageHistory,
            whatsAppLogs = whatsAppLogs,
            nowMillis = nowMillis
        ).associateBy { it.periodMonth }

        val selectedSummaries = normalizedSelected.map { month ->
            allGroups[month] ?: MonthlyOrderGroupSummary(
                periodMonth = month,
                periodLabel = Formatters.formatPeriodMonthLabel(month),
                totalOrders = 0,
                completedOrArchivedOrders = 0,
                inProgressOrders = 0,
                targetOrders = 0,
                targetShoes = 0,
                targetAssignments = 0,
                targetOrderPhotos = 0,
                targetWorkPhotos = 0,
                targetQcInspections = 0,
                targetStageHistory = 0,
                targetWhatsAppLogs = 0,
                totalBillRp = 0L
            )
        }

        return MonthlyBatchResetPlan(
            selectedMonths = normalizedSelected,
            monthSummaries = selectedSummaries,
            includeActiveOrders = includeActiveOrders,
            confirmationChallenge = createConfirmationChallenge(normalizedSelected)
        )
    }

    /**
     * Convenience helper that selects all strictly past months (< currentPeriodMonth)
     * that have at least one eligible target order ready for cleanup.
     */
    fun selectCompletedPastMonths(
        groups: List<MonthlyOrderGroupSummary>,
        currentPeriodMonth: String = Formatters.currentPeriodMonth()
    ): List<String> = groups
        .filter { it.periodMonth < currentPeriodMonth && it.completedOrArchivedOrders > 0 }
        .map { it.periodMonth }
        .sortedDescending()
}

/**
 * Repository-compliant Firestore data management utility for performing safe, batched
 * resets of order collections grouped by month.
 *
 * Strictly enforces:
 * - Owner-only authorization & authenticated Firebase UID via [FirestoreCentralRepository]
 * - Explicit verified [BatchResetConfirmation] to prevent accidental data loss
 * - Live server reconciliation using single-field `workshopId` queries (zero composite index errors)
 * - Child-first Firestore batch chunking (<= 400 writes per batch)
 * - Zero impact on master data, inventory, payroll, technician earnings, OPEX, or immutable audit logs
 */
class MonthlyOrderBatchResetUtility(
    private val central: FirestoreCentralRepository,
    private val maintenance: FirestoreOrderMaintenance = FirestoreOrderMaintenance(central)
) {
    private val db = central.firestore
    private val auth = central.auth

    suspend fun batchResetOrdersByMonth(
        actor: PinAccount,
        selectedMonths: List<String>,
        includeActiveOrders: Boolean,
        resetOrderSequence: Boolean,
        confirmation: BatchResetConfirmation,
        cachedOrders: List<Order>,
        cachedShoes: List<Shoe>,
        cachedAssignments: List<WorkAssignment>,
        cachedOrderPhotos: List<OrderPhoto>,
        cachedWorkPhotos: List<WorkPhoto>,
        cachedQcInspections: List<QcInspection>,
        cachedStageHistory: List<StageProgressHistory>,
        cachedWhatsAppLogs: List<WhatsAppMessageLog>
    ): Result<MonthlyBatchResetResult> = withContext(Dispatchers.IO) {
        val normalizedMonths = selectedMonths
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sortedDescending()

        try {
            val uid = central.requireUid()
            require(actor.appRole == AppRole.OWNER) {
                "Batch reset data orderan per bulan hanya dapat dijalankan oleh akun Owner."
            }
            require(normalizedMonths.isNotEmpty()) {
                "Pilih minimal satu bulan orderan untuk direset."
            }
            normalizedMonths.forEach { month ->
                require(OrderMaintenancePlanner.isValidPeriodMonth(month)) {
                    "Format bulan tidak valid ($month). Gunakan format YYYY-MM."
                }
            }
            if (!MonthlyOrderBatchResetPlanner.validateConfirmation(confirmation, normalizedMonths)) {
                throw SecurityException(
                    "Konfirmasi penghapusan tidak valid. Ketik '${MonthlyOrderBatchResetPlanner.createConfirmationChallenge(normalizedMonths)}' dan centang persetujuan terlebih dahulu."
                )
            }

            val selectedMonthSet = normalizedMonths.toSet()

            // Reconcile target order IDs across both local cache and live Firestore orders grouped by month
            val targetOrderIds = linkedSetOf<String>()
            cachedOrders.forEach { order ->
                val month = OrderMaintenancePlanner.orderPeriodMonth(order)
                if (month in selectedMonthSet && (includeActiveOrders || OrderMaintenancePlanner.isOrderCompletedOrArchived(order))) {
                    targetOrderIds.add(order.id)
                }
            }

            var serverMatchedCount = 0
            runCatching {
                val serverSnap = db.collection("orders")
                    .whereEqualTo("workshopId", WorkshopCloudConstants.WORKSHOP_ID)
                    .get()
                    .await()
                serverSnap.documents.forEach { doc ->
                    val createdMs = when (val raw = doc.get("createdAt")) {
                        is Timestamp -> raw.toDate().time
                        is Number -> raw.toLong()
                        else -> (doc.get("deadlineMillis") as? Number)?.toLong() ?: 0L
                    }
                    if (createdMs <= 0L) return@forEach
                    val docMonth = Formatters.toPeriodMonth(createdMs)
                    if (docMonth !in selectedMonthSet) return@forEach

                    val archived = doc.getBoolean("archived") ?: false
                    val status = doc.getString("status").orEmpty().uppercase(Locale.US)
                    val isFinished = archived ||
                        status == OrderStatus.COMPLETED.name ||
                        status == OrderStatus.ARCHIVED.name
                    if (includeActiveOrders || isFinished) {
                        targetOrderIds.add(doc.id)
                        serverMatchedCount++
                    }
                }
            }

            require(targetOrderIds.isNotEmpty()) {
                val labels = normalizedMonths.joinToString(", ") { Formatters.formatPeriodMonthLabel(it) }
                if (includeActiveOrders) {
                    "Tidak ada orderan pada bulan $labels untuk direset."
                } else {
                    "Tidak ada order selesai/arsip pada bulan $labels. Aktifkan opsi sertakan order aktif jika ingin mereset semuanya."
                }
            }

            val monthLabels = normalizedMonths.joinToString(", ") { Formatters.formatPeriodMonthLabel(it) }
            val entityTag = if (normalizedMonths.size == 1) {
                "month_${normalizedMonths.first().replace("-", "")}"
            } else {
                "batch_${normalizedMonths.size}m_${normalizedMonths.first().replace("-", "")}"
            }

            val deletionResult = maintenance.purgeOrdersByIds(
                actor = actor,
                actorUid = uid,
                targetOrderIds = targetOrderIds,
                cachedShoes = cachedShoes,
                cachedAssignments = cachedAssignments,
                cachedOrderPhotos = cachedOrderPhotos,
                cachedWorkPhotos = cachedWorkPhotos,
                cachedQcInspections = cachedQcInspections,
                cachedStageHistory = cachedStageHistory,
                cachedWhatsAppLogs = cachedWhatsAppLogs,
                resetOrderSequence = resetOrderSequence,
                auditAction = "MONTHLY_BATCH_ORDERS_RESET",
                auditEntityId = entityTag,
                auditSummaryBuilder = { r ->
                    val modeText = if (includeActiveOrders) "semua order" else "order selesai/arsip"
                    val seqText = if (r.sequenceReset) " • nomor urut direset ke ORD-0001" else ""
                    "Batch reset (${normalizedMonths.size} bulan: $monthLabels • $modeText): ${r.deletedOrders} order, ${r.deletedShoes} sepatu, ${r.deletedAssignments} tugas, ${r.deletedOrderPhotos + r.deletedWorkPhotos} foto, ${r.deletedQcInspections + r.deletedStageHistory + r.deletedWhatsAppLogs} log dihapus (${r.totalDocumentsDeleted} dokumen)$seqText."
                }
            )

            val batchesCommitted = ((deletionResult.totalDocumentsDeleted + 399) / 400).coerceAtLeast(1) + 1
            Result.success(
                MonthlyBatchResetResult(
                    resetMonths = normalizedMonths,
                    deletionResult = deletionResult,
                    batchesCommitted = batchesCommitted,
                    serverReconciledOrdersCount = serverMatchedCount
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                FirestoreOperationType.DELETE,
                "orders/monthly_batch_reset_${normalizedMonths.joinToString("_").take(48)}",
                auth
            )
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }
}
