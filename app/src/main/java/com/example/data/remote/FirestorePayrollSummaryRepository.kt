package com.example.data.remote

import com.example.data.AppRole
import com.example.data.AssignmentStatus
import com.example.data.FinancialAdjustment
import com.example.data.PaidStatus
import com.example.data.Payroll
import com.example.data.PayrollStatus
import com.example.data.Technician
import com.example.data.TechnicianEarning
import com.example.data.WorkAssignment
import com.example.util.Formatters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * UI fetch lifecycle state for the Payroll Summary screen's live Firestore refresh.
 */
sealed class PayrollSummaryFetchState {
    data object Idle : PayrollSummaryFetchState()
    data object Loading : PayrollSummaryFetchState()
    data class Success(
        val fetchedAtMillis: Long,
        val recordCount: Int,
        val fromCache: Boolean
    ) : PayrollSummaryFetchState()

    data class Error(val message: String) : PayrollSummaryFetchState()
}

/**
 * Snapshot of technician work and payroll documents fetched directly from Firestore.
 */
data class FirestorePayrollRawSnapshot(
    val technicians: List<Technician>,
    val assignments: List<WorkAssignment>,
    val earnings: List<TechnicianEarning>,
    val payrolls: List<Payroll>,
    val adjustments: List<FinancialAdjustment>,
    val fetchedAtMillis: Long = System.currentTimeMillis(),
    val fromCache: Boolean = false
)

enum class PayrollSummarySortField(val labelId: String) {
    NET_EARNINGS_DESC("Upah Tertinggi"),
    OUTSTANDING_DESC("Sisa Bayar"),
    STAGES_DESC("Tahapan Terbanyak"),
    NAME_ASC("Nama A-Z")
}

data class TechnicianMonthlyPayrollRow(
    val technicianId: String,
    val technicianName: String,
    val roleTitle: String,
    val active: Boolean,
    val periodMonth: String,
    val completedStagesCount: Int,
    val activeStagesCount: Int,
    val reworkCount: Int,
    val approvedShoesCount: Int,
    val grossEarningsRp: Long,
    val adjustmentsRp: Long,
    val netPayableRp: Long,
    val paidRp: Long,
    val outstandingRp: Long,
    val payrollStatus: String,
    val payrollId: String?,
    val earningsBreakdown: List<TechnicianEarning>,
    val adjustmentsBreakdown: List<FinancialAdjustment>
)

data class MonthlyPayrollTotals(
    val technicianCount: Int = 0,
    val completedStagesCount: Int = 0,
    val activeStagesCount: Int = 0,
    val reworkCount: Int = 0,
    val grossEarningsRp: Long = 0L,
    val adjustmentsRp: Long = 0L,
    val netPayableRp: Long = 0L,
    val paidRp: Long = 0L,
    val outstandingRp: Long = 0L
)

data class MonthlyPayrollSummaryResult(
    val periodMonth: String,
    val rows: List<TechnicianMonthlyPayrollRow>,
    val totals: MonthlyPayrollTotals
)

/**
 * Pure, deterministic monthly aggregation engine combining Firestore work assignments,
 * stage-based technician earnings, payrolls, and financial adjustments into table rows.
 */
object PayrollSummaryAggregator {

    fun availablePeriodMonths(
        earnings: List<TechnicianEarning>,
        payrolls: List<Payroll>,
        assignments: List<WorkAssignment>,
        minRecentCount: Int = 6
    ): List<String> {
        val months = linkedSetOf<String>()
        months.addAll(Formatters.recentPeriodMonths(minRecentCount))
        earnings.forEach { if (it.periodMonth.length == 7) months.add(it.periodMonth) }
        payrolls.forEach { if (it.periodMonth.length == 7) months.add(it.periodMonth) }
        assignments.forEach { asg ->
            val refTs = asg.completedAtMillis ?: asg.startedAtMillis ?: asg.updatedAt
            if (refTs > 0L) {
                months.add(Formatters.toPeriodMonth(refTs))
            }
        }
        return months.sortedDescending()
    }

    fun buildMonthlySummary(
        periodMonth: String,
        technicians: List<Technician>,
        assignments: List<WorkAssignment>,
        earnings: List<TechnicianEarning>,
        payrolls: List<Payroll>,
        adjustments: List<FinancialAdjustment>,
        scopedTechnicianId: String? = null,
        searchQuery: String = "",
        sortField: PayrollSummarySortField = PayrollSummarySortField.NET_EARNINGS_DESC,
        includeZeroActivityTechnicians: Boolean = true
    ): MonthlyPayrollSummaryResult {
        val monthEarningsAll = earnings.filter { it.periodMonth == periodMonth }
        val monthPayrollsAll = payrolls.filter { it.periodMonth == periodMonth }
        val monthAdjustmentsAll = adjustments.filter { it.periodMonth == periodMonth }
        val monthAssignmentsAll = assignments.filter { assignmentBelongsToMonth(it, periodMonth) }

        val techById = technicians.associateBy { it.id }

        // Gather all relevant technician IDs (profile + any earnings/payrolls/assignments in month)
        val candidateIds = linkedSetOf<String>()
        if (!scopedTechnicianId.isNullOrBlank()) {
            candidateIds.add(scopedTechnicianId)
        } else {
            technicians.forEach { if (it.id.isNotBlank()) candidateIds.add(it.id) }
            monthEarningsAll.forEach { if (it.technicianId.isNotBlank()) candidateIds.add(it.technicianId) }
            monthPayrollsAll.forEach { if (it.technicianId.isNotBlank()) candidateIds.add(it.technicianId) }
            monthAssignmentsAll.forEach { asg ->
                asg.technicianId?.takeIf { it.isNotBlank() }?.let { candidateIds.add(it) }
            }
        }

        val activeStatuses = setOf(
            AssignmentStatus.CLAIMED.name,
            AssignmentStatus.IN_PROGRESS.name,
            AssignmentStatus.PENDING_QC.name,
            AssignmentStatus.REWORK.name
        )

        val rawRows = candidateIds.mapNotNull { techId ->
            val profile = techById[techId]
            val techEarnings = monthEarningsAll
                .filter { it.technicianId == techId }
                .sortedByDescending { it.earnedAtMillis }
            val techPayroll = monthPayrollsAll.firstOrNull { it.technicianId == techId }
            val techAdjustments = monthAdjustmentsAll
                .filter { it.technicianId == techId }
                .sortedByDescending { it.createdAt }
            val techAssignments = monthAssignmentsAll.filter { it.technicianId == techId }

            val resolvedName = profile?.name?.takeIf { it.isNotBlank() }
                ?: techPayroll?.technicianName?.takeIf { it.isNotBlank() }
                ?: techEarnings.firstOrNull()?.technicianName?.takeIf { it.isNotBlank() }
                ?: techAssignments.firstOrNull()?.technicianName?.takeIf { it.isNotBlank() }
                ?: "Teknisi ($techId)"

            val approvedAssignmentsCount = techAssignments.count {
                it.status == AssignmentStatus.APPROVED.name
            }
            val completedStagesCount = maxOf(
                techEarnings.size,
                approvedAssignmentsCount,
                techPayroll?.stageCount?.toInt() ?: 0
            )
            val activeStagesCount = techAssignments.count { it.status in activeStatuses }
            val reworkCount = techAssignments.sumOf { it.reworkCount.toInt() }
            val approvedShoesCount = techEarnings
                .map { it.shoeId }
                .filter { it.isNotBlank() }
                .distinct()
                .size

            val grossEarningsRp = if (techEarnings.isNotEmpty()) {
                techEarnings.sumOf { it.amountRp }
            } else {
                techPayroll?.grossEarningsRp ?: 0L
            }
            val adjustmentsRp = if (techAdjustments.isNotEmpty()) {
                techAdjustments.sumOf { it.amountRp }
            } else {
                techPayroll?.adjustmentTotalRp ?: 0L
            }
            val netPayableRp = (grossEarningsRp + adjustmentsRp).coerceAtLeast(0L)
            val paidRp = techPayroll?.totalPaidRp
                ?: techEarnings.filter { it.paidStatus == PaidStatus.PAID.name }.sumOf { it.amountRp }
            val outstandingRp = (netPayableRp - paidRp).coerceAtLeast(0L)

            val hasActivity = completedStagesCount > 0 ||
                activeStagesCount > 0 ||
                grossEarningsRp > 0L ||
                adjustmentsRp != 0L ||
                techPayroll != null

            if (!includeZeroActivityTechnicians && !hasActivity) {
                return@mapNotNull null
            }

            val payrollStatus = when {
                techPayroll != null -> techPayroll.status
                grossEarningsRp > 0L && outstandingRp == 0L -> PayrollStatus.PAID.name
                grossEarningsRp > 0L -> "BELUM_GENERATE"
                activeStagesCount > 0 -> "PROSES"
                else -> "TANPA_AKTIVITAS"
            }

            TechnicianMonthlyPayrollRow(
                technicianId = techId,
                technicianName = resolvedName,
                roleTitle = profile?.roleTitle ?: AppRole.TECHNICIAN.name,
                active = profile?.active ?: true,
                periodMonth = periodMonth,
                completedStagesCount = completedStagesCount,
                activeStagesCount = activeStagesCount,
                reworkCount = reworkCount,
                approvedShoesCount = approvedShoesCount,
                grossEarningsRp = grossEarningsRp,
                adjustmentsRp = adjustmentsRp,
                netPayableRp = netPayableRp,
                paidRp = paidRp,
                outstandingRp = outstandingRp,
                payrollStatus = payrollStatus,
                payrollId = techPayroll?.id,
                earningsBreakdown = techEarnings,
                adjustmentsBreakdown = techAdjustments
            )
        }

        val normalizedQuery = searchQuery.trim().lowercase()
        val filteredRows = if (normalizedQuery.isEmpty()) {
            rawRows
        } else {
            rawRows.filter { row ->
                row.technicianName.lowercase().contains(normalizedQuery) ||
                    row.roleTitle.lowercase().contains(normalizedQuery) ||
                    row.payrollStatus.lowercase().contains(normalizedQuery)
            }
        }

        val sortedRows = when (sortField) {
            PayrollSummarySortField.NET_EARNINGS_DESC -> filteredRows.sortedWith(
                compareByDescending<TechnicianMonthlyPayrollRow> { it.netPayableRp }
                    .thenByDescending { it.completedStagesCount }
                    .thenBy { it.technicianName.lowercase() }
            )
            PayrollSummarySortField.OUTSTANDING_DESC -> filteredRows.sortedWith(
                compareByDescending<TechnicianMonthlyPayrollRow> { it.outstandingRp }
                    .thenByDescending { it.netPayableRp }
                    .thenBy { it.technicianName.lowercase() }
            )
            PayrollSummarySortField.STAGES_DESC -> filteredRows.sortedWith(
                compareByDescending<TechnicianMonthlyPayrollRow> { it.completedStagesCount }
                    .thenByDescending { it.netPayableRp }
                    .thenBy { it.technicianName.lowercase() }
            )
            PayrollSummarySortField.NAME_ASC -> filteredRows.sortedBy { it.technicianName.lowercase() }
        }

        val totals = MonthlyPayrollTotals(
            technicianCount = sortedRows.size,
            completedStagesCount = sortedRows.sumOf { it.completedStagesCount },
            activeStagesCount = sortedRows.sumOf { it.activeStagesCount },
            reworkCount = sortedRows.sumOf { it.reworkCount },
            grossEarningsRp = sortedRows.sumOf { it.grossEarningsRp },
            adjustmentsRp = sortedRows.sumOf { it.adjustmentsRp },
            netPayableRp = sortedRows.sumOf { it.netPayableRp },
            paidRp = sortedRows.sumOf { it.paidRp },
            outstandingRp = sortedRows.sumOf { it.outstandingRp }
        )

        return MonthlyPayrollSummaryResult(
            periodMonth = periodMonth,
            rows = sortedRows,
            totals = totals
        )
    }

    internal fun assignmentBelongsToMonth(assignment: WorkAssignment, periodMonth: String): Boolean {
        val referenceTimestamp = assignment.completedAtMillis
            ?: assignment.startedAtMillis
            ?: assignment.updatedAt
            .takeIf { it > 0L }
            ?: assignment.createdAt
        if (referenceTimestamp <= 0L) return false
        return Formatters.toPeriodMonth(referenceTimestamp) == periodMonth
    }
}

/**
 * Firestore repository dedicated to fetching fresh technician work assignments,
 * earnings, monthly payrolls, and adjustments via the central [FirestoreCentralRepository],
 * strictly honoring role-scoped Firestore security rules and mirroring fetched data to Room.
 */
class FirestorePayrollSummaryRepository(
    private val central: FirestoreCentralRepository
) {
    private val firestore get() = central.firestore
    private val dao get() = central.localDb.dao()

    private fun workshopCollection(name: String) =
        firestore.collection(name).whereEqualTo("workshopId", WorkshopCloudConstants.WORKSHOP_ID)

    suspend fun fetchTechnicianWorkAndPayrollSnapshot(
        member: WorkshopMember
    ): Result<FirestorePayrollRawSnapshot> = withContext(Dispatchers.IO) {
        try {
            central.requireUid()
            val role = member.appRole
            val linkedTechId = member.linkedTechnicianId
            val isManager = role == AppRole.OWNER || role == AppRole.ADMIN

            if (!isManager && linkedTechId.isNullOrBlank()) {
                return@withContext Result.success(
                    FirestorePayrollRawSnapshot(
                        technicians = emptyList(),
                        assignments = emptyList(),
                        earnings = emptyList(),
                        payrolls = emptyList(),
                        adjustments = emptyList(),
                        fetchedAtMillis = System.currentTimeMillis(),
                        fromCache = false
                    )
                )
            }

            coroutineScope {
                val techDeferred = async {
                    workshopCollection("technicians").get().await()
                }
                val assignmentsDeferred = async {
                    workshopCollection("work_assignments").get().await()
                }
                val earningsDeferred = async {
                    val base = workshopCollection("technician_earnings")
                    val query = if (isManager) base else base.whereEqualTo("technicianId", linkedTechId)
                    query.get().await()
                }
                val payrollsDeferred = async {
                    val base = workshopCollection("payrolls")
                    val query = if (isManager) base else base.whereEqualTo("technicianId", linkedTechId)
                    query.get().await()
                }
                val adjustmentsDeferred = async {
                    val base = workshopCollection("financial_adjustments")
                    val query = if (isManager) base else base.whereEqualTo("technicianId", linkedTechId)
                    query.get().await()
                }

                val techSnap = techDeferred.await()
                val assignmentSnap = assignmentsDeferred.await()
                val earningSnap = earningsDeferred.await()
                val payrollSnap = payrollsDeferred.await()
                val adjustmentSnap = adjustmentsDeferred.await()

                val techEntities = techSnap.documents.map { FirestoreDocumentMappers.toTechnician(it) }
                val assignmentEntities = assignmentSnap.documents.map { FirestoreDocumentMappers.toWorkAssignment(it) }
                val earningEntities = earningSnap.documents.map { FirestoreDocumentMappers.toTechnicianEarning(it) }
                val payrollEntities = payrollSnap.documents.map { FirestoreDocumentMappers.toPayroll(it) }
                val adjustmentEntities = adjustmentSnap.documents.map { FirestoreDocumentMappers.toFinancialAdjustment(it) }

                // Mirror refreshed Firestore snapshot into Room cache so all screens stay synchronized
                if (techEntities.isNotEmpty()) dao.upsertTechnicians(techEntities)
                if (assignmentEntities.isNotEmpty()) dao.upsertAssignments(assignmentEntities)
                if (earningEntities.isNotEmpty()) dao.upsertEarnings(earningEntities)
                if (payrollEntities.isNotEmpty()) dao.upsertPayrolls(payrollEntities)
                if (adjustmentEntities.isNotEmpty()) dao.upsertFinancialAdjustments(adjustmentEntities)

                val allFromCache = techSnap.metadata.isFromCache &&
                    assignmentSnap.metadata.isFromCache &&
                    earningSnap.metadata.isFromCache &&
                    payrollSnap.metadata.isFromCache

                Result.success(
                    FirestorePayrollRawSnapshot(
                        technicians = techEntities.map { it.toDomain() },
                        assignments = assignmentEntities.map { it.toDomain() },
                        earnings = earningEntities.map { it.toDomain() },
                        payrolls = payrollEntities.map { it.toDomain() },
                        adjustments = adjustmentEntities.map { it.toDomain() },
                        fetchedAtMillis = System.currentTimeMillis(),
                        fromCache = allFromCache
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOperationType.LIST, "payroll_summary", central.auth)
            Result.failure(Exception(friendlyFirestoreErrorMessage(e), e))
        }
    }
}
