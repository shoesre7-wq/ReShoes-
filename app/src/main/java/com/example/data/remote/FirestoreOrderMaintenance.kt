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
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.Locale

data class MonthlyOrderResetPreview(
    val periodMonth: String,
    val periodLabel: String,
    val totalOrdersInMonth: Int,
    val completedOrArchivedOrders: Int,
    val inProgressOrders: Int,
    val targetOrdersCount: Int,
    val targetShoesCount: Int,
    val targetAssignmentsCount: Int,
    val targetOrderPhotosCount: Int,
    val targetWorkPhotosCount: Int,
    val targetQcInspectionsCount: Int,
    val targetStageHistoryCount: Int,
    val targetWhatsAppLogsCount: Int,
    val totalBillRpInTarget: Long
) {
    val totalDocumentsToDelete: Int
        get() = targetOrdersCount +
            targetShoesCount +
            targetAssignmentsCount +
            targetOrderPhotosCount +
            targetWorkPhotosCount +
            targetQcInspectionsCount +
            targetStageHistoryCount +
            targetWhatsAppLogsCount
}

data class OrderDeletionResult(
    val deletedOrders: Int,
    val deletedShoes: Int,
    val deletedAssignments: Int,
    val deletedOrderPhotos: Int,
    val deletedWorkPhotos: Int,
    val deletedQcInspections: Int,
    val deletedStageHistory: Int,
    val deletedWhatsAppLogs: Int,
    val sequenceReset: Boolean = false
) {
    val totalDocumentsDeleted: Int
        get() = deletedOrders +
            deletedShoes +
            deletedAssignments +
            deletedOrderPhotos +
            deletedWorkPhotos +
            deletedQcInspections +
            deletedStageHistory +
            deletedWhatsAppLogs
}

/**
 * Pure planning helpers for monthly order grouping and database purge previews.
 */
object OrderMaintenancePlanner {
    private val PERIOD_REGEX = Regex("^\\d{4}-(0[1-9]|1[0-2])$")

    fun isValidPeriodMonth(periodMonth: String): Boolean = PERIOD_REGEX.matches(periodMonth)

    fun orderPeriodMonth(order: Order): String {
        val anchorMillis = when {
            order.createdAt > 0L -> order.createdAt
            order.deadlineMillis > 0L -> order.deadlineMillis
            else -> System.currentTimeMillis()
        }
        return Formatters.toPeriodMonth(anchorMillis)
    }

    fun isOrderCompletedOrArchived(order: Order): Boolean =
        order.archived ||
            order.status == OrderStatus.COMPLETED.name ||
            order.status == OrderStatus.ARCHIVED.name

    fun availableOrderMonths(orders: List<Order>, nowMillis: Long = System.currentTimeMillis()): List<String> {
        val months = linkedSetOf<String>()
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        months.add(String.format(Locale.US, "%04d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1))
        cal.add(Calendar.MONTH, -1)
        months.add(String.format(Locale.US, "%04d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1))
        orders.forEach { months.add(orderPeriodMonth(it)) }
        return months.sortedDescending()
    }

    fun buildMonthlyResetPreview(
        periodMonth: String,
        includeActiveOrders: Boolean,
        orders: List<Order>,
        shoes: List<Shoe>,
        assignments: List<WorkAssignment>,
        orderPhotos: List<OrderPhoto>,
        workPhotos: List<WorkPhoto>,
        qcInspections: List<QcInspection>,
        stageHistory: List<StageProgressHistory>,
        whatsAppLogs: List<WhatsAppMessageLog>
    ): MonthlyOrderResetPreview {
        val monthOrders = orders.filter { orderPeriodMonth(it) == periodMonth }
        val completedOrders = monthOrders.filter { isOrderCompletedOrArchived(it) }
        val activeOrders = monthOrders.filterNot { isOrderCompletedOrArchived(it) }
        val targetOrders = if (includeActiveOrders) monthOrders else completedOrders

        val targetOrderIds = targetOrders.map { it.id }.toSet()
        val targetShoes = shoes.filter { it.orderId in targetOrderIds }
        val targetShoeIds = targetShoes.map { it.id }.toSet()
        val targetAssignments = assignments.filter { it.orderId in targetOrderIds || it.shoeId in targetShoeIds }
        val targetAssignmentIds = targetAssignments.map { it.id }.toSet()
        val targetOrderPhotos = orderPhotos.filter { it.orderId in targetOrderIds || (it.shoeId != null && it.shoeId in targetShoeIds) }
        val targetWorkPhotos = workPhotos.filter { photo ->
            photo.photoType != PhotoType.PAYROLL_RECEIPT.name && (
                (photo.transactionId != null && photo.transactionId in targetOrderIds) ||
                    (photo.shoeId != null && photo.shoeId in targetShoeIds) ||
                    photo.assignmentId in targetAssignmentIds
                )
        }
        val targetQc = qcInspections.filter { it.shoeId in targetShoeIds || it.assignmentId in targetAssignmentIds }
        val targetHistory = stageHistory.filter { it.orderId in targetOrderIds || it.shoeId in targetShoeIds }
        val targetWaLogs = whatsAppLogs.filter { it.orderId in targetOrderIds }

        return MonthlyOrderResetPreview(
            periodMonth = periodMonth,
            periodLabel = Formatters.formatPeriodMonthLabel(periodMonth),
            totalOrdersInMonth = monthOrders.size,
            completedOrArchivedOrders = completedOrders.size,
            inProgressOrders = activeOrders.size,
            targetOrdersCount = targetOrders.size,
            targetShoesCount = targetShoes.size,
            targetAssignmentsCount = targetAssignments.size,
            targetOrderPhotosCount = targetOrderPhotos.size,
            targetWorkPhotosCount = targetWorkPhotos.size,
            targetQcInspectionsCount = targetQc.size,
            targetStageHistoryCount = targetHistory.size,
            targetWhatsAppLogsCount = targetWaLogs.size,
            totalBillRpInTarget = targetOrders.sumOf { it.totalBillRp.coerceAtLeast(0L) }
        )
    }
}

/**
 * Cloud-first Firestore maintenance repository for single-order deletion and monthly
 * operational order purge to keep the Firestore database lean while strictly preserving
 * master data, payroll/earnings/OPEX financial records, and immutable audit logs.
 */
class FirestoreOrderMaintenance(
    private val central: FirestoreCentralRepository
) {
    private val db = central.firestore
    private val auth = central.auth

    private fun workshopCollection(name: String) =
        db.collection(name).whereEqualTo("workshopId", WorkshopCloudConstants.WORKSHOP_ID)

    suspend fun deleteSingleOrder(
        actor: PinAccount,
        order: Order,
        cachedShoes: List<Shoe>,
        cachedAssignments: List<WorkAssignment>,
        cachedOrderPhotos: List<OrderPhoto>,
        cachedWorkPhotos: List<WorkPhoto>,
        cachedQcInspections: List<QcInspection>,
        cachedStageHistory: List<StageProgressHistory>,
        cachedWhatsAppLogs: List<WhatsAppMessageLog>
    ): Result<OrderDeletionResult> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole in listOf(AppRole.OWNER, AppRole.ADMIN)) {
                "Hanya Owner atau Admin yang berwenang menghapus orderan."
            }
            if (actor.appRole == AppRole.ADMIN && order.archived) {
                throw SecurityException("Order yang sudah diarsipkan hanya dapat dihapus oleh Owner.")
            }

            val result = purgeOrdersInternal(
                actor = actor,
                actorUid = uid,
                targetOrderIds = setOf(order.id),
                cachedShoes = cachedShoes,
                cachedAssignments = cachedAssignments,
                cachedOrderPhotos = cachedOrderPhotos,
                cachedWorkPhotos = cachedWorkPhotos,
                cachedQcInspections = cachedQcInspections,
                cachedStageHistory = cachedStageHistory,
                cachedWhatsAppLogs = cachedWhatsAppLogs,
                resetOrderSequence = false,
                auditAction = "ORDER_DELETED",
                auditEntityId = order.id,
                auditSummaryBuilder = { r ->
                    "Order ${order.orderNumber} (${order.customerName}, ${order.totalShoes} sepatu, tagihan ${Formatters.formatRupiah(order.totalBillRp)}) dihapus permanen (${r.totalDocumentsDeleted} dokumen database dibersihkan)."
                }
            )
            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.DELETE, "orders/${order.id}", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    suspend fun resetMonthlyOrders(
        actor: PinAccount,
        periodMonth: String,
        includeActiveOrders: Boolean,
        resetOrderSequence: Boolean,
        cachedOrders: List<Order>,
        cachedShoes: List<Shoe>,
        cachedAssignments: List<WorkAssignment>,
        cachedOrderPhotos: List<OrderPhoto>,
        cachedWorkPhotos: List<WorkPhoto>,
        cachedQcInspections: List<QcInspection>,
        cachedStageHistory: List<StageProgressHistory>,
        cachedWhatsAppLogs: List<WhatsAppMessageLog>
    ): Result<OrderDeletionResult> = withContext(Dispatchers.IO) {
        try {
            val uid = central.requireUid()
            require(actor.appRole == AppRole.OWNER) {
                "Reset data orderan per bulan hanya dapat dijalankan oleh Owner."
            }
            require(OrderMaintenancePlanner.isValidPeriodMonth(periodMonth)) {
                "Format bulan tidak valid ($periodMonth). Gunakan format YYYY-MM."
            }

            val monthOrders = cachedOrders.filter { OrderMaintenancePlanner.orderPeriodMonth(it) == periodMonth }
            val targetOrders = if (includeActiveOrders) {
                monthOrders
            } else {
                monthOrders.filter { OrderMaintenancePlanner.isOrderCompletedOrArchived(it) }
            }
            require(targetOrders.isNotEmpty()) {
                val monthLabel = Formatters.formatPeriodMonthLabel(periodMonth)
                if (includeActiveOrders) "Tidak ada orderan pada bulan $monthLabel untuk direset."
                else "Tidak ada order selesai/arsip pada bulan $monthLabel. Aktifkan opsi sertakan order aktif jika ingin mereset semuanya."
            }

            val targetOrderIds = targetOrders.map { it.id }.toSet()
            val monthLabel = Formatters.formatPeriodMonthLabel(periodMonth)

            val result = purgeOrdersInternal(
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
                auditAction = "MONTHLY_ORDERS_RESET",
                auditEntityId = "month_${periodMonth.replace("-", "")}",
                auditSummaryBuilder = { r ->
                    val modeText = if (includeActiveOrders) "semua order" else "order selesai/arsip"
                    val seqText = if (r.sequenceReset) " • nomor urut direset ke ORD-0001" else ""
                    "Reset bulanan $monthLabel ($modeText): ${r.deletedOrders} order, ${r.deletedShoes} sepatu, ${r.deletedAssignments} tugas, ${r.deletedOrderPhotos + r.deletedWorkPhotos} foto, ${r.deletedQcInspections + r.deletedStageHistory + r.deletedWhatsAppLogs} log dihapus (${r.totalDocumentsDeleted} dokumen)$seqText."
                }
            )
            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.DELETE, "orders/monthly_reset_$periodMonth", auth)
            Result.failure(IllegalStateException(friendlyFirestoreErrorMessage(e), e))
        }
    }

    /**
     * Collects all target order documents and their child operational records from both live
     * single-field workshopId server queries (zero composite indexes required) and cached state,
     * deletes them in Firestore-safe <=400 op batches, cleans local private photo files, and writes
     * an immutable audit log entry. Never touches payroll, technician earnings, OPEX, or audit logs.
     */
    internal suspend fun purgeOrdersByIds(
        actor: PinAccount,
        actorUid: String,
        targetOrderIds: Set<String>,
        cachedShoes: List<Shoe>,
        cachedAssignments: List<WorkAssignment>,
        cachedOrderPhotos: List<OrderPhoto>,
        cachedWorkPhotos: List<WorkPhoto>,
        cachedQcInspections: List<QcInspection>,
        cachedStageHistory: List<StageProgressHistory>,
        cachedWhatsAppLogs: List<WhatsAppMessageLog>,
        resetOrderSequence: Boolean,
        auditAction: String,
        auditEntityId: String,
        auditSummaryBuilder: (OrderDeletionResult) -> String
    ): OrderDeletionResult = purgeOrdersInternal(
        actor = actor,
        actorUid = actorUid,
        targetOrderIds = targetOrderIds,
        cachedShoes = cachedShoes,
        cachedAssignments = cachedAssignments,
        cachedOrderPhotos = cachedOrderPhotos,
        cachedWorkPhotos = cachedWorkPhotos,
        cachedQcInspections = cachedQcInspections,
        cachedStageHistory = cachedStageHistory,
        cachedWhatsAppLogs = cachedWhatsAppLogs,
        resetOrderSequence = resetOrderSequence,
        auditAction = auditAction,
        auditEntityId = auditEntityId,
        auditSummaryBuilder = auditSummaryBuilder
    )

    private suspend fun purgeOrdersInternal(
        actor: PinAccount,
        actorUid: String,
        targetOrderIds: Set<String>,
        cachedShoes: List<Shoe>,
        cachedAssignments: List<WorkAssignment>,
        cachedOrderPhotos: List<OrderPhoto>,
        cachedWorkPhotos: List<WorkPhoto>,
        cachedQcInspections: List<QcInspection>,
        cachedStageHistory: List<StageProgressHistory>,
        cachedWhatsAppLogs: List<WhatsAppMessageLog>,
        resetOrderSequence: Boolean,
        auditAction: String,
        auditEntityId: String,
        auditSummaryBuilder: (OrderDeletionResult) -> String
    ): OrderDeletionResult {
        val localFilesToClean = linkedSetOf<String>()

        // 1. Resolve authoritative IDs from server (single-field workshopId queries = zero composite index errors)
        val shoeIds = linkedSetOf<String>()
        cachedShoes.filter { it.orderId in targetOrderIds }.forEach { shoeIds.add(it.id) }
        runCatching {
            workshopCollection("shoes").get().await().documents.forEach { doc ->
                if (doc.getString("orderId") in targetOrderIds) shoeIds.add(doc.id)
            }
        }

        val assignmentIds = linkedSetOf<String>()
        cachedAssignments.filter { it.orderId in targetOrderIds || it.shoeId in shoeIds }.forEach { assignmentIds.add(it.id) }
        runCatching {
            workshopCollection("work_assignments").get().await().documents.forEach { doc ->
                val oId = doc.getString("orderId")
                val sId = doc.getString("shoeId")
                if (oId in targetOrderIds || sId in shoeIds) assignmentIds.add(doc.id)
            }
        }

        val orderPhotoIds = linkedSetOf<String>()
        cachedOrderPhotos
            .filter { it.orderId in targetOrderIds || (it.shoeId != null && it.shoeId in shoeIds) }
            .forEach { p ->
                orderPhotoIds.add(p.id)
                if (p.filePath.isNotBlank()) localFilesToClean.add(p.filePath)
            }
        runCatching {
            workshopCollection("order_photos").get().await().documents.forEach { doc ->
                val oId = doc.getString("orderId")
                val sId = doc.getString("shoeId")
                if (oId in targetOrderIds || (sId != null && sId in shoeIds)) {
                    orderPhotoIds.add(doc.id)
                    doc.getString("filePath")?.takeIf { it.isNotBlank() }?.let { localFilesToClean.add(it) }
                }
            }
        }

        // Work photos: strictly protect PAYROLL_RECEIPT documents from deletion
        val workPhotoIds = linkedSetOf<String>()
        cachedWorkPhotos
            .filter { p ->
                p.photoType != PhotoType.PAYROLL_RECEIPT.name && (
                    (p.transactionId != null && p.transactionId in targetOrderIds) ||
                        (p.shoeId != null && p.shoeId in shoeIds) ||
                        p.assignmentId in assignmentIds
                    )
            }
            .forEach { p ->
                workPhotoIds.add(p.id)
                p.localFilePath?.takeIf { it.isNotBlank() }?.let { localFilesToClean.add(it) }
            }
        runCatching {
            workshopCollection("work_photos").get().await().documents.forEach { doc ->
                val pType = doc.getString("photoType")
                if (pType != PhotoType.PAYROLL_RECEIPT.name) {
                    val txId = doc.getString("transactionId")
                    val sId = doc.getString("shoeId")
                    val asgId = doc.getString("assignmentId")
                    if ((txId != null && txId in targetOrderIds) ||
                        (sId != null && sId in shoeIds) ||
                        (asgId != null && asgId in assignmentIds)
                    ) {
                        workPhotoIds.add(doc.id)
                        doc.getString("localFilePath")?.takeIf { it.isNotBlank() }?.let { localFilesToClean.add(it) }
                    }
                }
            }
        }

        val qcIds = linkedSetOf<String>()
        cachedQcInspections
            .filter { it.shoeId in shoeIds || it.assignmentId in assignmentIds }
            .forEach { qcIds.add(it.id) }
        runCatching {
            workshopCollection("qc_inspections").get().await().documents.forEach { doc ->
                val sId = doc.getString("shoeId")
                val asgId = doc.getString("assignmentId")
                if (sId in shoeIds || asgId in assignmentIds) qcIds.add(doc.id)
            }
        }

        val stageHistoryIds = linkedSetOf<String>()
        cachedStageHistory
            .filter { it.orderId in targetOrderIds || it.shoeId in shoeIds || it.assignmentId in assignmentIds }
            .forEach { stageHistoryIds.add(it.id) }
        runCatching {
            workshopCollection("stage_progress_history").get().await().documents.forEach { doc ->
                val oId = doc.getString("orderId")
                val sId = doc.getString("shoeId")
                val asgId = doc.getString("assignmentId")
                if (oId in targetOrderIds || sId in shoeIds || asgId in assignmentIds) {
                    stageHistoryIds.add(doc.id)
                }
            }
        }

        val waLogIds = linkedSetOf<String>()
        cachedWhatsAppLogs
            .filter { it.orderId in targetOrderIds }
            .forEach { waLogIds.add(it.id) }
        runCatching {
            workshopCollection("whatsapp_message_logs").get().await().documents.forEach { doc ->
                if (doc.getString("orderId") in targetOrderIds) waLogIds.add(doc.id)
            }
        }

        // 2. Delete children first, then parent orders, strictly chunked <= 400 ops per Firestore batch
        val refsToDelete = mutableListOf<DocumentReference>()
        orderPhotoIds.forEach { refsToDelete.add(db.collection("order_photos").document(it)) }
        workPhotoIds.forEach { refsToDelete.add(db.collection("work_photos").document(it)) }
        qcIds.forEach { refsToDelete.add(db.collection("qc_inspections").document(it)) }
        stageHistoryIds.forEach { refsToDelete.add(db.collection("stage_progress_history").document(it)) }
        waLogIds.forEach { refsToDelete.add(db.collection("whatsapp_message_logs").document(it)) }
        assignmentIds.forEach { refsToDelete.add(db.collection("work_assignments").document(it)) }
        shoeIds.forEach { refsToDelete.add(db.collection("shoes").document(it)) }
        targetOrderIds.forEach { refsToDelete.add(db.collection("orders").document(it)) }

        FirestoreBatchChunker.chunk(refsToDelete).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { ref -> batch.delete(ref) }
            batch.commit().await()
        }

        // 3. Optionally reset orderSequence to 0 (Owner only) & record permanent immutable audit log
        var didResetSequence = false
        val finalBatch = db.batch()
        if (resetOrderSequence && actor.appRole == AppRole.OWNER) {
            val settingsRef = db.collection("system_settings").document("settings_default")
            val settingsSnap = settingsRef.get().await()
            if (settingsSnap.exists()) {
                finalBatch.update(
                    settingsRef,
                    mapOf(
                        "orderSequence" to 0L,
                        "updatedByUid" to actorUid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                didResetSequence = true
            }
        }

        val deletionResult = OrderDeletionResult(
            deletedOrders = targetOrderIds.size,
            deletedShoes = shoeIds.size,
            deletedAssignments = assignmentIds.size,
            deletedOrderPhotos = orderPhotoIds.size,
            deletedWorkPhotos = workPhotoIds.size,
            deletedQcInspections = qcIds.size,
            deletedStageHistory = stageHistoryIds.size,
            deletedWhatsAppLogs = waLogIds.size,
            sequenceReset = didResetSequence
        )

        finalBatch.set(
            db.collection("audit_logs").document(central.newCloudId("log")),
            central.buildAuditMap(
                actorUid = actorUid,
                actorName = actor.displayName,
                actorRole = actor.role,
                action = auditAction,
                entityType = "orders",
                entityId = auditEntityId.take(128),
                details = auditSummaryBuilder(deletionResult).take(600)
            )
        )
        finalBatch.commit().await()

        // 4. Clean up local private photo cache files safely (best-effort; never fail cloud success)
        localFilesToClean.forEach { path ->
            runCatching {
                val f = File(path)
                if (f.exists() && f.isFile) f.delete()
            }
        }

        return deletionResult
    }
}
