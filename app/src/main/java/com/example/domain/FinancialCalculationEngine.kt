package com.example.domain

import com.example.data.FinancialCategory
import com.example.data.FinancialPeriodFilter
import com.example.data.OperatingExpense
import com.example.data.OpexCategoryCode
import com.example.data.OpexStatus
import com.example.data.Order
import com.example.data.OtherFinancialEntry
import com.example.data.OtherFinancialType
import com.example.data.OwnerFinancialTarget
import com.example.data.QcInspection
import com.example.data.Shoe
import com.example.data.TechnicianEarning
import com.example.util.Formatters
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

data class PeriodWindow(
    val filter: FinancialPeriodFilter,
    val label: String,
    val startMillis: Long,
    val endMillis: Long,
    val prevStartMillis: Long,
    val prevEndMillis: Long,
    val prevLabel: String
)

data class CategoryBreakdownRow(
    val code: String,
    val label: String,
    val amountRp: Long,
    val shareOfTotalPct: Double?,
    val shareOfRevenuePct: Double?,
    val count: Int = 0
)

data class ProfitLossMetrics(
    val recognizedRevenueRp: Long = 0L,
    val revenueByCategory: List<CategoryBreakdownRow> = emptyList(),
    val grossServiceRevenueRp: Long = 0L,
    val expressFeeRevenueRp: Long = 0L,
    val deliveryFeeRevenueRp: Long = 0L,
    val discountDeductionRp: Long = 0L,
    val directMaterialCostRp: Long = 0L,
    val approvedTechnicianWagesRp: Long = 0L,
    val totalDirectCostsRp: Long = 0L,
    val contributionProfitRp: Long = 0L,
    val contributionMarginPct: Double? = null,
    val totalOpexRp: Long = 0L,
    val draftOpexRp: Long = 0L,
    val rejectedOpexRp: Long = 0L,
    val opexByCategory: List<CategoryBreakdownRow> = emptyList(),
    val opexRatioPct: Double? = null,
    val operatingProfitRp: Long = 0L,
    val operatingProfitMarginPct: Double? = null,
    val otherIncomeRp: Long = 0L,
    val otherExpenseRp: Long = 0L,
    val profitBeforeTaxRp: Long = 0L,
    val taxExpenseRp: Long = 0L,
    val netProfitRp: Long = 0L,
    val netProfitMarginPct: Double? = null,
    // Operational & Cash Bridge Metrics (Zero Double-Counting)
    val newOrdersCount: Int = 0,
    val newPairsCount: Int = 0,
    val completedPairsCount: Int = 0,
    val completedOrdersCount: Int = 0,
    val unearnedDpRp: Long = 0L,
    val posReceivablesRp: Long = 0L,
    val posCashCollectedRp: Long = 0L,
    // Unit Economics (null when denominator == 0)
    val avgRevenuePerOrderRp: Long? = null,
    val avgRevenuePerPairRp: Long? = null,
    val materialCostPerPairRp: Long? = null,
    val laborCostPerPairRp: Long? = null,
    val contributionPerPairRp: Long? = null,
    val opexPerPairRp: Long? = null,
    val qcPassRatePct: Double? = null,
    val reworkCount: Int = 0
)

data class DailyOperationRow(
    val dateMillis: Long,
    val dateLabel: String,
    val dayNameId: String,
    val newOrdersCount: Int,
    val newPairsCount: Int,
    val completedPairsCount: Int,
    val recognizedRevenueRp: Long,
    val directMaterialCostRp: Long,
    val approvedWagesRp: Long,
    val dailyContributionRp: Long
)

data class DailyOperationSummary(
    val rows: List<DailyOperationRow> = emptyList(),
    val totalNewOrders: Int = 0,
    val totalNewPairs: Int = 0,
    val totalCompletedPairs: Int = 0,
    val totalRecognizedRevenueRp: Long = 0L,
    val totalDirectMaterialRp: Long = 0L,
    val totalApprovedWagesRp: Long = 0L,
    val totalDailyContributionRp: Long = 0L,
    val avgOrdersPerDay: Double = 0.0,
    val avgPairsPerDay: Double = 0.0,
    val avgRevenuePerDayRp: Long = 0L,
    val peakDay: DailyOperationRow? = null,
    val lowestActiveDay: DailyOperationRow? = null,
    val dailyNarrative: String = ""
)

enum class ServiceQuadrant(val labelId: String, val strategyId: String) {
    SCALE_UP("High Rev • High Margin", "Scale Up & Prioritaskan"),
    OPTIMIZE_PRICE("High Rev • Low Margin", "Evaluasi Harga / Efisiensi Biaya"),
    PROMOTE_UPSELL("Low Rev • High Margin", "Promosikan & Upsell"),
    REVIEW_RESTRUCTURE("Low Rev • Low Margin", "Review / Restrukturisasi")
}

data class ServiceProfitabilityRow(
    val serviceName: String,
    val financialCategory: FinancialCategory,
    val completedPairs: Int,
    val revenueRp: Long,
    val revenueSharePct: Double?,
    val materialCostRp: Long,
    val laborCostRp: Long,
    val contributionProfitRp: Long,
    val contributionMarginPct: Double?,
    val avgPricePerPairRp: Long?,
    val quadrant: ServiceQuadrant,
    val recommendation: String
)

enum class PriorityLevel(val labelId: String) {
    HIGH("Tinggi"),
    MEDIUM("Sedang"),
    LOW("Rendah")
}

data class FinancialActionItem(
    val priority: PriorityLevel,
    val area: String,
    val issueOrOpportunity: String,
    val action: String,
    val expectedImpact: String
)

data class NarrativeFinancialReport(
    val executiveSummary: String,
    val financialPerformance: String,
    val operationalPerformance: String,
    val financialImpact: String,
    val businessRisk: String,
    val strategicInsight: String,
    val recommendedActions: List<String>,
    val priorityLevel: PriorityLevel,
    val dataCompletenessNotes: List<String>,
    val actionPlan: List<FinancialActionItem>
)

data class OwnerFinancialAnalytics(
    val window: PeriodWindow,
    val current: ProfitLossMetrics,
    val previous: ProfitLossMetrics,
    val target: OwnerFinancialTarget,
    val revenueGrowthPct: Double?,
    val contributionGrowthPct: Double?,
    val operatingProfitGrowthPct: Double?,
    val netProfitGrowthPct: Double?,
    val opexGrowthPct: Double?,
    val ordersGrowthPct: Double?,
    val dailyReport: DailyOperationSummary,
    val serviceProfitability: List<ServiceProfitabilityRow>,
    val narrative: NarrativeFinancialReport
)

/**
 * Single Source of Truth Financial Engine for ReShoes Owner Financial Center.
 * Strictly follows accrual recognition, zero double-counting, and safe zero-denominator rules.
 */
object FinancialCalculationEngine {

    private val idLocale = Locale("id", "ID")

    fun safePercent(numerator: Long, denominator: Long): Double? {
        if (denominator == 0L) return null
        return (numerator.toDouble() / denominator.toDouble()) * 100.0
    }

    fun safeGrowthPercent(currentVal: Long, previousVal: Long): Double? {
        if (previousVal == 0L) return null
        return ((currentVal - previousVal).toDouble() / abs(previousVal).toDouble()) * 100.0
    }

    fun formatPercentOrNa(value: Double?, decimals: Int = 1): String {
        if (value == null || value.isNaN() || value.isInfinite()) return "N/A"
        return String.format(Locale.US, "%.${decimals}f%%", value)
    }

    fun formatSignedGrowthOrNa(value: Double?): String {
        if (value == null || value.isNaN() || value.isInfinite()) return "N/A"
        val sign = if (value > 0.0) "+" else ""
        return "$sign${String.format(Locale.US, "%.1f%%", value)}"
    }

    fun resolvePeriodWindow(
        filter: FinancialPeriodFilter,
        customStartMillis: Long? = null,
        customEndMillis: Long? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): PeriodWindow {
        fun startOfDay(cal: Calendar): Long {
            val c = cal.clone() as Calendar
            c.set(Calendar.HOUR_OF_DAY, 0)
            c.set(Calendar.MINUTE, 0)
            c.set(Calendar.SECOND, 0)
            c.set(Calendar.MILLISECOND, 0)
            return c.timeInMillis
        }

        fun endOfDay(cal: Calendar): Long {
            val c = cal.clone() as Calendar
            c.set(Calendar.HOUR_OF_DAY, 23)
            c.set(Calendar.MINUTE, 59)
            c.set(Calendar.SECOND, 59)
            c.set(Calendar.MILLISECOND, 999)
            return c.timeInMillis
        }

        val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val dayFmt = SimpleDateFormat("dd MMM yyyy", idLocale)
        val monthFmt = SimpleDateFormat("MMMM yyyy", idLocale)

        val start: Long
        val end: Long
        val prevStart: Long
        val prevEnd: Long
        val label: String
        val prevLabel: String

        when (filter) {
            FinancialPeriodFilter.TODAY -> {
                start = startOfDay(nowCal)
                end = endOfDay(nowCal)
                val y = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
                prevStart = startOfDay(y)
                prevEnd = endOfDay(y)
                label = "Hari Ini (${dayFmt.format(Date(start))})"
                prevLabel = "Kemarin"
            }
            FinancialPeriodFilter.YESTERDAY -> {
                val y = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
                val prev = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -2) }
                start = startOfDay(y)
                end = endOfDay(y)
                prevStart = startOfDay(prev)
                prevEnd = endOfDay(prev)
                label = "Kemarin (${dayFmt.format(Date(start))})"
                prevLabel = "2 Hari Lalu"
            }
            FinancialPeriodFilter.THIS_WEEK -> {
                val s = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -6) }
                val ps = (s.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -7) }
                val pe = (s.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
                start = startOfDay(s)
                end = endOfDay(nowCal)
                prevStart = startOfDay(ps)
                prevEnd = endOfDay(pe)
                label = "7 Hari Terakhir"
                prevLabel = "7 Hari Sebelumnya"
            }
            FinancialPeriodFilter.THIS_MONTH -> {
                val s = (nowCal.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
                val e = (nowCal.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                }
                val ps = (s.clone() as Calendar).apply { add(Calendar.MONTH, -1) }
                val pe = (ps.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                }
                start = startOfDay(s)
                end = endOfDay(e)
                prevStart = startOfDay(ps)
                prevEnd = endOfDay(pe)
                label = monthFmt.format(Date(start))
                prevLabel = monthFmt.format(Date(prevStart))
            }
            FinancialPeriodFilter.LAST_MONTH -> {
                val s = (nowCal.clone() as Calendar).apply {
                    add(Calendar.MONTH, -1)
                    set(Calendar.DAY_OF_MONTH, 1)
                }
                val e = (s.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                }
                val ps = (s.clone() as Calendar).apply { add(Calendar.MONTH, -1) }
                val pe = (ps.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                }
                start = startOfDay(s)
                end = endOfDay(e)
                prevStart = startOfDay(ps)
                prevEnd = endOfDay(pe)
                label = monthFmt.format(Date(start))
                prevLabel = monthFmt.format(Date(prevStart))
            }
            FinancialPeriodFilter.THIS_QUARTER -> {
                val qStartMonth = (nowCal.get(Calendar.MONTH) / 3) * 3
                val s = (nowCal.clone() as Calendar).apply {
                    set(Calendar.MONTH, qStartMonth)
                    set(Calendar.DAY_OF_MONTH, 1)
                }
                val e = (s.clone() as Calendar).apply {
                    add(Calendar.MONTH, 2)
                    set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                }
                val ps = (s.clone() as Calendar).apply { add(Calendar.MONTH, -3) }
                val pe = (ps.clone() as Calendar).apply {
                    add(Calendar.MONTH, 2)
                    set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                }
                val qNum = (qStartMonth / 3) + 1
                start = startOfDay(s)
                end = endOfDay(e)
                prevStart = startOfDay(ps)
                prevEnd = endOfDay(pe)
                label = "Q$qNum ${nowCal.get(Calendar.YEAR)}"
                prevLabel = "Kuartal Sebelumnya"
            }
            FinancialPeriodFilter.THIS_YEAR -> {
                val s = (nowCal.clone() as Calendar).apply {
                    set(Calendar.MONTH, Calendar.JANUARY)
                    set(Calendar.DAY_OF_MONTH, 1)
                }
                val e = (nowCal.clone() as Calendar).apply {
                    set(Calendar.MONTH, Calendar.DECEMBER)
                    set(Calendar.DAY_OF_MONTH, 31)
                }
                val ps = (s.clone() as Calendar).apply { add(Calendar.YEAR, -1) }
                val pe = (e.clone() as Calendar).apply { add(Calendar.YEAR, -1) }
                start = startOfDay(s)
                end = endOfDay(e)
                prevStart = startOfDay(ps)
                prevEnd = endOfDay(pe)
                label = "Tahun ${nowCal.get(Calendar.YEAR)}"
                prevLabel = "Tahun ${nowCal.get(Calendar.YEAR) - 1}"
            }
            FinancialPeriodFilter.CUSTOM -> {
                val sCal = Calendar.getInstance().apply {
                    timeInMillis = customStartMillis ?: (nowMillis - 29L * 86_400_000L)
                }
                val eCal = Calendar.getInstance().apply {
                    timeInMillis = customEndMillis ?: nowMillis
                }
                val safeStart = startOfDay(if (sCal.timeInMillis <= eCal.timeInMillis) sCal else eCal)
                val safeEnd = endOfDay(if (eCal.timeInMillis >= sCal.timeInMillis) eCal else sCal)
                val duration = (safeEnd - safeStart).coerceAtLeast(86_400_000L)
                start = safeStart
                end = safeEnd
                prevEnd = safeStart - 1L
                prevStart = prevEnd - duration
                label = "${dayFmt.format(Date(start))} – ${dayFmt.format(Date(end))}"
                prevLabel = "Periode Sebelumnya"
            }
        }

        return PeriodWindow(
            filter = filter,
            label = label,
            startMillis = start,
            endMillis = end,
            prevStartMillis = prevStart,
            prevEndMillis = prevEnd,
            prevLabel = prevLabel
        )
    }

    /**
     * Core P&L computation for a given [startMillis..endMillis] window.
     * Note: Always reads ALL orders & shoes (including archived) so operational resets never erase history.
     */
    fun computeProfitLossForRange(
        orders: List<Order>,
        shoes: List<Shoe>,
        earnings: List<TechnicianEarning>,
        operatingExpenses: List<OperatingExpense>,
        otherEntries: List<OtherFinancialEntry>,
        qcInspections: List<QcInspection>,
        startMillis: Long,
        endMillis: Long
    ): ProfitLossMetrics {
        // Distinct orders & shoes created in range (Intake KPIs)
        val ordersCreatedInRange = orders
            .distinctBy { it.id }
            .filter { it.createdAt in startMillis..endMillis }
        val shoesCreatedInRange = shoes
            .distinctBy { it.id }
            .filter { it.createdAt in startMillis..endMillis }

        // STRICT ACCRUAL RECOGNITION: Only shoes with non-null recognizedRevenueAtMillis inside window
        val recognizedShoes = shoes
            .distinctBy { it.id }
            .filter { s ->
                val rec = s.recognizedRevenueAtMillis
                rec != null && rec in startMillis..endMillis
            }

        val recognizedOrders = orders
            .distinctBy { it.id }
            .filter { o ->
                val rec = o.recognizedAtMillis
                rec != null && rec in startMillis..endMillis
            }

        // Revenue by 10 categories (Zero double-counting: shoes contribute base service price; orders contribute express/delivery fees)
        val categoryTotals = linkedMapOf<FinancialCategory, Long>()
        val categoryCounts = linkedMapOf<FinancialCategory, Int>()
        FinancialCategory.entries.forEach {
            categoryTotals[it] = 0L
            categoryCounts[it] = 0
        }

        recognizedShoes.forEach { s ->
            val cat = FinancialCategory.safeFrom(s.financialCategory)
            categoryTotals[cat] = (categoryTotals[cat] ?: 0L) + s.posPriceRp.coerceAtLeast(0L)
            categoryCounts[cat] = (categoryCounts[cat] ?: 0) + 1
        }

        var expressTotal = 0L
        var deliveryTotal = 0L
        var discountTotal = 0L
        recognizedOrders.forEach { o ->
            if (o.expressFeeRp > 0L) {
                expressTotal += o.expressFeeRp
                categoryTotals[FinancialCategory.EXPRESS_PRIORITY_FEES] =
                    (categoryTotals[FinancialCategory.EXPRESS_PRIORITY_FEES] ?: 0L) + o.expressFeeRp
                categoryCounts[FinancialCategory.EXPRESS_PRIORITY_FEES] =
                    (categoryCounts[FinancialCategory.EXPRESS_PRIORITY_FEES] ?: 0) + 1
            }
            if (o.deliveryFeeRp > 0L) {
                deliveryTotal += o.deliveryFeeRp
                categoryTotals[FinancialCategory.PICKUP_DELIVERY_FEES] =
                    (categoryTotals[FinancialCategory.PICKUP_DELIVERY_FEES] ?: 0L) + o.deliveryFeeRp
                categoryCounts[FinancialCategory.PICKUP_DELIVERY_FEES] =
                    (categoryCounts[FinancialCategory.PICKUP_DELIVERY_FEES] ?: 0) + 1
            }
            discountTotal += o.discountRp.coerceAtLeast(0L)
        }

        val grossServiceRevenue = recognizedShoes.sumOf { it.posPriceRp.coerceAtLeast(0L) }
        val recognizedRevenue = (grossServiceRevenue + expressTotal + deliveryTotal - discountTotal).coerceAtLeast(0L)

        val revenueByCategory = FinancialCategory.entries.map { cat ->
            val amt = categoryTotals[cat] ?: 0L
            CategoryBreakdownRow(
                code = cat.name,
                label = cat.labelId,
                amountRp = amt,
                shareOfTotalPct = safePercent(amt, grossServiceRevenue + expressTotal + deliveryTotal),
                shareOfRevenuePct = safePercent(amt, recognizedRevenue),
                count = categoryCounts[cat] ?: 0
            )
        }

        // Direct Material Cost (Strictly matched to recognized shoes — never double-counted with OPEX)
        val directMaterialCost = recognizedShoes.sumOf { it.directMaterialCostRp.coerceAtLeast(0L) }

        // Approved Technician Labor Cost (Strictly QC-approved earnings — NEVER summed with payrolls!)
        val approvedWages = earnings
            .distinctBy { it.id }
            .filter { it.earnedAtMillis in startMillis..endMillis }
            .sumOf { it.amountRp.coerceAtLeast(0L) }

        val totalDirectCosts = directMaterialCost + approvedWages
        val contributionProfit = recognizedRevenue - totalDirectCosts
        val contributionMarginPct = safePercent(contributionProfit, recognizedRevenue)

        // OPEX (Strictly APPROVED entries in range; Draft & Rejected isolated)
        val periodOpexAll = operatingExpenses
            .distinctBy { it.id }
            .filter { it.expenseDateMillis in startMillis..endMillis }
        val approvedOpex = periodOpexAll.filter { it.opexStatus == OpexStatus.APPROVED }
        val draftOpexRp = periodOpexAll.filter { it.opexStatus == OpexStatus.DRAFT }.sumOf { it.amountRp }
        val rejectedOpexRp = periodOpexAll.filter { it.opexStatus == OpexStatus.REJECTED }.sumOf { it.amountRp }
        val totalOpex = approvedOpex.sumOf { it.amountRp.coerceAtLeast(0L) }

        val opexByCategory = OpexCategoryCode.entries.map { cat ->
            val items = approvedOpex.filter { it.categoryCode == cat.code }
            val amt = items.sumOf { it.amountRp.coerceAtLeast(0L) }
            CategoryBreakdownRow(
                code = cat.code,
                label = cat.labelId,
                amountRp = amt,
                shareOfTotalPct = safePercent(amt, totalOpex),
                shareOfRevenuePct = safePercent(amt, recognizedRevenue),
                count = items.size
            )
        }

        val opexRatioPct = safePercent(totalOpex, recognizedRevenue)
        val operatingProfit = contributionProfit - totalOpex
        val operatingProfitMarginPct = safePercent(operatingProfit, recognizedRevenue)

        // Non-operational items (Strictly separated from Operating Profit)
        val periodOther = otherEntries
            .distinctBy { it.id }
            .filter { it.entryDateMillis in startMillis..endMillis }
        val otherIncome = periodOther.filter { it.typeEnum == OtherFinancialType.OTHER_INCOME }.sumOf { it.amountRp }
        val otherExpense = periodOther.filter { it.typeEnum == OtherFinancialType.OTHER_EXPENSE }.sumOf { it.amountRp }
        val taxExpense = periodOther.filter { it.typeEnum == OtherFinancialType.TAX_EXPENSE }.sumOf { it.amountRp }

        val profitBeforeTax = operatingProfit + otherIncome - otherExpense
        val netProfit = profitBeforeTax - taxExpense
        val netProfitMarginPct = safePercent(netProfit, recognizedRevenue)

        // Cash vs Accrual Bridge (DP Belum Diakui & Piutang POS — strictly informational, NOT P&L revenue)
        val allDistinctOrders = orders.distinctBy { it.id }
        val unearnedDp = allDistinctOrders
            .filter { it.recognizedAtMillis == null && it.amountPaidRp > 0L }
            .sumOf { it.amountPaidRp }
        val posReceivables = allDistinctOrders
            .filter { !it.archived }
            .sumOf { it.outstandingBillRp }
        val posCashCollected = ordersCreatedInRange.sumOf { it.amountPaidRp }

        // QC Metrics in range
        val periodQc = qcInspections.filter { it.createdAt in startMillis..endMillis }
        val qcPassRate = if (periodQc.isNotEmpty()) {
            (periodQc.count { it.result == "APPROVED" }.toDouble() / periodQc.size.toDouble()) * 100.0
        } else null
        val reworkCount = periodQc.count { it.result == "REJECTED" }

        val completedPairs = recognizedShoes.size
        val completedOrders = recognizedOrders.size

        return ProfitLossMetrics(
            recognizedRevenueRp = recognizedRevenue,
            revenueByCategory = revenueByCategory,
            grossServiceRevenueRp = grossServiceRevenue,
            expressFeeRevenueRp = expressTotal,
            deliveryFeeRevenueRp = deliveryTotal,
            discountDeductionRp = discountTotal,
            directMaterialCostRp = directMaterialCost,
            approvedTechnicianWagesRp = approvedWages,
            totalDirectCostsRp = totalDirectCosts,
            contributionProfitRp = contributionProfit,
            contributionMarginPct = contributionMarginPct,
            totalOpexRp = totalOpex,
            draftOpexRp = draftOpexRp,
            rejectedOpexRp = rejectedOpexRp,
            opexByCategory = opexByCategory,
            opexRatioPct = opexRatioPct,
            operatingProfitRp = operatingProfit,
            operatingProfitMarginPct = operatingProfitMarginPct,
            otherIncomeRp = otherIncome,
            otherExpenseRp = otherExpense,
            profitBeforeTaxRp = profitBeforeTax,
            taxExpenseRp = taxExpense,
            netProfitRp = netProfit,
            netProfitMarginPct = netProfitMarginPct,
            newOrdersCount = ordersCreatedInRange.size,
            newPairsCount = shoesCreatedInRange.size,
            completedPairsCount = completedPairs,
            completedOrdersCount = completedOrders,
            unearnedDpRp = unearnedDp,
            posReceivablesRp = posReceivables,
            posCashCollectedRp = posCashCollected,
            avgRevenuePerOrderRp = if (completedOrders > 0) recognizedRevenue / completedOrders else null,
            avgRevenuePerPairRp = if (completedPairs > 0) recognizedRevenue / completedPairs else null,
            materialCostPerPairRp = if (completedPairs > 0) directMaterialCost / completedPairs else null,
            laborCostPerPairRp = if (completedPairs > 0) approvedWages / completedPairs else null,
            contributionPerPairRp = if (completedPairs > 0) contributionProfit / completedPairs else null,
            opexPerPairRp = if (completedPairs > 0) totalOpex / completedPairs else null,
            qcPassRatePct = qcPassRate,
            reworkCount = reworkCount
        )
    }

    fun computeFullAnalytics(
        orders: List<Order>,
        shoes: List<Shoe>,
        earnings: List<TechnicianEarning>,
        operatingExpenses: List<OperatingExpense>,
        otherEntries: List<OtherFinancialEntry>,
        qcInspections: List<QcInspection>,
        target: OwnerFinancialTarget,
        filter: FinancialPeriodFilter,
        customStartMillis: Long? = null,
        customEndMillis: Long? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): OwnerFinancialAnalytics {
        val window = resolvePeriodWindow(filter, customStartMillis, customEndMillis, nowMillis)
        val current = computeProfitLossForRange(
            orders = orders,
            shoes = shoes,
            earnings = earnings,
            operatingExpenses = operatingExpenses,
            otherEntries = otherEntries,
            qcInspections = qcInspections,
            startMillis = window.startMillis,
            endMillis = window.endMillis
        )
        val previous = computeProfitLossForRange(
            orders = orders,
            shoes = shoes,
            earnings = earnings,
            operatingExpenses = operatingExpenses,
            otherEntries = otherEntries,
            qcInspections = qcInspections,
            startMillis = window.prevStartMillis,
            endMillis = window.prevEndMillis
        )

        val dailyReport = computeDailyOperationReport(
            orders = orders,
            shoes = shoes,
            earnings = earnings,
            window = window,
            nowMillis = nowMillis
        )

        val serviceProfitability = computeServiceProfitability(
            shoes = shoes,
            earnings = earnings,
            startMillis = window.startMillis,
            endMillis = window.endMillis,
            totalRecognizedRevenueRp = current.recognizedRevenueRp
        )

        val narrative = buildDeterministicNarrative(
            window = window,
            current = current,
            previous = previous,
            target = target,
            dailyReport = dailyReport,
            services = serviceProfitability
        )

        return OwnerFinancialAnalytics(
            window = window,
            current = current,
            previous = previous,
            target = target,
            revenueGrowthPct = safeGrowthPercent(current.recognizedRevenueRp, previous.recognizedRevenueRp),
            contributionGrowthPct = safeGrowthPercent(current.contributionProfitRp, previous.contributionProfitRp),
            operatingProfitGrowthPct = safeGrowthPercent(current.operatingProfitRp, previous.operatingProfitRp),
            netProfitGrowthPct = safeGrowthPercent(current.netProfitRp, previous.netProfitRp),
            opexGrowthPct = safeGrowthPercent(current.totalOpexRp, previous.totalOpexRp),
            ordersGrowthPct = safeGrowthPercent(current.newOrdersCount.toLong(), previous.newOrdersCount.toLong()),
            dailyReport = dailyReport,
            serviceProfitability = serviceProfitability,
            narrative = narrative
        )
    }

    private fun computeDailyOperationReport(
        orders: List<Order>,
        shoes: List<Shoe>,
        earnings: List<TechnicianEarning>,
        window: PeriodWindow,
        nowMillis: Long
    ): DailyOperationSummary {
        val dayKeyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val dateLabelFmt = SimpleDateFormat("dd MMM", idLocale)
        val dayNameFmt = SimpleDateFormat("EEE", idLocale)

        // Clamp upper bound to end of today when viewing an ongoing period so future empty days don't skew averages
        val effectiveEnd = minOf(window.endMillis, nowMillis)
        val clampedStart = maxOf(window.startMillis, effectiveEnd - (30L * 86_400_000L))
        if (clampedStart > effectiveEnd) {
            return DailyOperationSummary(dailyNarrative = "Belum ada transaksi operasional pada periode ini.")
        }

        val distinctOrders = orders.distinctBy { it.id }
        val distinctShoes = shoes.distinctBy { it.id }
        val distinctEarnings = earnings.distinctBy { it.id }

        val ordersByDay = distinctOrders
            .filter { it.createdAt in clampedStart..effectiveEnd }
            .groupBy { dayKeyFmt.format(Date(it.createdAt)) }
        val shoesByDay = distinctShoes
            .filter { it.createdAt in clampedStart..effectiveEnd }
            .groupBy { dayKeyFmt.format(Date(it.createdAt)) }
        val recognizedShoesByDay = distinctShoes
            .filter { it.recognizedRevenueAtMillis != null && it.recognizedRevenueAtMillis in clampedStart..effectiveEnd }
            .groupBy { dayKeyFmt.format(Date(it.recognizedRevenueAtMillis!!)) }
        val recognizedOrdersByDay = distinctOrders
            .filter { it.recognizedAtMillis != null && it.recognizedAtMillis in clampedStart..effectiveEnd }
            .groupBy { dayKeyFmt.format(Date(it.recognizedAtMillis!!)) }
        val earningsByDay = distinctEarnings
            .filter { it.earnedAtMillis in clampedStart..effectiveEnd }
            .groupBy { dayKeyFmt.format(Date(it.earnedAtMillis)) }

        val rows = mutableListOf<DailyOperationRow>()
        val cursor = Calendar.getInstance().apply {
            timeInMillis = clampedStart
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val endCal = Calendar.getInstance().apply {
            timeInMillis = effectiveEnd
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }

        while (!cursor.after(endCal)) {
            val dayMillis = cursor.timeInMillis
            val key = dayKeyFmt.format(Date(dayMillis))
            val newOrders = ordersByDay[key].orEmpty().size
            val newPairs = shoesByDay[key].orEmpty().size
            val recShoes = recognizedShoesByDay[key].orEmpty()
            val recOrders = recognizedOrdersByDay[key].orEmpty()
            val dayEarn = earningsByDay[key].orEmpty()

            val recRev = (
                recShoes.sumOf { it.posPriceRp.coerceAtLeast(0L) } +
                    recOrders.sumOf { it.expressFeeRp.coerceAtLeast(0L) + it.deliveryFeeRp.coerceAtLeast(0L) } -
                    recOrders.sumOf { it.discountRp.coerceAtLeast(0L) }
                ).coerceAtLeast(0L)
            val matCost = recShoes.sumOf { it.directMaterialCostRp.coerceAtLeast(0L) }
            val wages = dayEarn.sumOf { it.amountRp.coerceAtLeast(0L) }
            val contrib = recRev - matCost - wages

            rows.add(
                DailyOperationRow(
                    dateMillis = dayMillis,
                    dateLabel = dateLabelFmt.format(Date(dayMillis)),
                    dayNameId = dayNameFmt.format(Date(dayMillis)),
                    newOrdersCount = newOrders,
                    newPairsCount = newPairs,
                    completedPairsCount = recShoes.size,
                    recognizedRevenueRp = recRev,
                    directMaterialCostRp = matCost,
                    approvedWagesRp = wages,
                    dailyContributionRp = contrib
                )
            )
            cursor.add(Calendar.DAY_OF_YEAR, 1)
        }

        val dayCount = rows.size.coerceAtLeast(1)
        val totalOrders = rows.sumOf { it.newOrdersCount }
        val totalPairs = rows.sumOf { it.newPairsCount }
        val totalCompleted = rows.sumOf { it.completedPairsCount }
        val totalRev = rows.sumOf { it.recognizedRevenueRp }
        val totalMat = rows.sumOf { it.directMaterialCostRp }
        val totalWages = rows.sumOf { it.approvedWagesRp }
        val totalContrib = rows.sumOf { it.dailyContributionRp }

        val activeDays = rows.filter { it.newOrdersCount > 0 || it.recognizedRevenueRp > 0L || it.approvedWagesRp > 0L }
        val peakDay = activeDays.maxByOrNull { it.recognizedRevenueRp } ?: rows.maxByOrNull { it.newOrdersCount }
        val lowestDay = activeDays.minByOrNull { it.recognizedRevenueRp }

        val narrative = if (activeDays.isEmpty()) {
            "Belum ada order baru maupun pendapatan diakui pada rentang ${window.label}. Catat order POS baru dan selesaikan tahap QC agar performa harian terbentuk otomatis."
        } else {
            val peakInfo = peakDay?.let {
                "Hari puncak terjadi pada ${it.dayNameId}, ${it.dateLabel} dengan pendapatan diakui ${Formatters.formatRupiah(it.recognizedRevenueRp)} (${it.newOrdersCount} order baru, ${it.newPairsCount} pasang)."
            }.orEmpty()
            val lowInfo = lowestDay?.takeIf { it.dateLabel != peakDay?.dateLabel }?.let {
                " Hari aktif terendah pada ${it.dayNameId}, ${it.dateLabel} (${Formatters.formatRupiah(it.recognizedRevenueRp)})."
            }.orEmpty()
            val avgOrders = String.format(Locale.US, "%.1f", totalOrders.toDouble() / dayCount)
            val avgPairs = String.format(Locale.US, "%.1f", totalPairs.toDouble() / dayCount)
            "Dalam $dayCount hari pemantauan (${window.label}), masuk $totalOrders order ($totalPairs pasang sepatu; rata-rata $avgOrders order & $avgPairs pasang/hari) dengan total pendapatan diakui ${Formatters.formatRupiah(totalRev)} dan kontribusi operasional ${Formatters.formatRupiah(totalContrib)}. $peakInfo$lowInfo"
        }

        return DailyOperationSummary(
            rows = rows.reversed(), // newest day first in table
            totalNewOrders = totalOrders,
            totalNewPairs = totalPairs,
            totalCompletedPairs = totalCompleted,
            totalRecognizedRevenueRp = totalRev,
            totalDirectMaterialRp = totalMat,
            totalApprovedWagesRp = totalWages,
            totalDailyContributionRp = totalContrib,
            avgOrdersPerDay = totalOrders.toDouble() / dayCount,
            avgPairsPerDay = totalPairs.toDouble() / dayCount,
            avgRevenuePerDayRp = (totalRev.toDouble() / dayCount).roundToLong(),
            peakDay = peakDay,
            lowestActiveDay = lowestDay,
            dailyNarrative = narrative
        )
    }

    private fun computeServiceProfitability(
        shoes: List<Shoe>,
        earnings: List<TechnicianEarning>,
        startMillis: Long,
        endMillis: Long,
        totalRecognizedRevenueRp: Long
    ): List<ServiceProfitabilityRow> {
        val recognizedShoes = shoes
            .distinctBy { it.id }
            .filter { it.recognizedRevenueAtMillis != null && it.recognizedRevenueAtMillis in startMillis..endMillis }
        if (recognizedShoes.isEmpty()) return emptyList()

        // Join approved technician wages per shoeId (all approved stages for the recognized shoes)
        val earningsByShoeId = earnings
            .distinctBy { it.id }
            .groupBy { it.shoeId }

        val grouped = recognizedShoes.groupBy { it.serviceName.ifBlank { it.serviceCode } }
        val prelim = grouped.map { (svcName, svcShoes) ->
            val rev = svcShoes.sumOf { it.posPriceRp.coerceAtLeast(0L) }
            val mat = svcShoes.sumOf { it.directMaterialCostRp.coerceAtLeast(0L) }
            val lab = svcShoes.sumOf { sh ->
                earningsByShoeId[sh.id].orEmpty().sumOf { it.amountRp.coerceAtLeast(0L) }
            }
            val contrib = rev - mat - lab
            val margin = safePercent(contrib, rev)
            val cat = FinancialCategory.safeFrom(svcShoes.first().financialCategory)
            Triple(svcName, cat, arrayOf<Any?>(svcShoes.size, rev, mat, lab, contrib, margin))
        }

        val avgRev = prelim.map { it.third[1] as Long }.average()
        val avgMargin = prelim.mapNotNull { it.third[5] as Double? }.ifEmpty { listOf(50.0) }.average()

        return prelim.map { (svcName, cat, stats) ->
            val count = stats[0] as Int
            val rev = stats[1] as Long
            val mat = stats[2] as Long
            val lab = stats[3] as Long
            val contrib = stats[4] as Long
            val margin = stats[5] as Double?

            val highRev = rev >= avgRev
            val highMargin = (margin ?: 0.0) >= avgMargin
            val quadrant = when {
                highRev && highMargin -> ServiceQuadrant.SCALE_UP
                highRev && !highMargin -> ServiceQuadrant.OPTIMIZE_PRICE
                !highRev && highMargin -> ServiceQuadrant.PROMOTE_UPSELL
                else -> ServiceQuadrant.REVIEW_RESTRUCTURE
            }
            val rec = when (quadrant) {
                ServiceQuadrant.SCALE_UP -> "Layanan unggulan. Pertahankan standar QC dan dorong volume lewat paket bundling."
                ServiceQuadrant.OPTIMIZE_PRICE -> "Volume kuat namun margin (${formatPercentOrNa(margin)}) di bawah rata-rata. Evaluasi kenaikan harga 5–10% atau efisiensi pemakaian bahan."
                ServiceQuadrant.PROMOTE_UPSELL -> "Margin tinggi (${formatPercentOrNa(margin)}) dengan volume belum maksimal. Jadikan menu upsell utama di POS & WhatsApp."
                ServiceQuadrant.REVIEW_RESTRUCTURE -> "Kontribusi & margin rendah. Audit struktur tarif teknisi, konsumsi bahan, atau evaluasi ulang harga jual."
            }

            ServiceProfitabilityRow(
                serviceName = svcName,
                financialCategory = cat,
                completedPairs = count,
                revenueRp = rev,
                revenueSharePct = safePercent(rev, totalRecognizedRevenueRp),
                materialCostRp = mat,
                laborCostRp = lab,
                contributionProfitRp = contrib,
                contributionMarginPct = margin,
                avgPricePerPairRp = if (count > 0) rev / count else null,
                quadrant = quadrant,
                recommendation = rec
            )
        }.sortedByDescending { it.contributionProfitRp }
    }

    private fun buildDeterministicNarrative(
        window: PeriodWindow,
        current: ProfitLossMetrics,
        previous: ProfitLossMetrics,
        target: OwnerFinancialTarget,
        dailyReport: DailyOperationSummary,
        services: List<ServiceProfitabilityRow>
    ): NarrativeFinancialReport {
        val completeness = mutableListOf<String>()
        if (current.recognizedRevenueRp == 0L) {
            completeness.add("Pendapatan diakui masih Rp0 pada periode ${window.label} (order baru belum selesai QC akhir atau belum ada order POS).")
        }
        if (current.recognizedRevenueRp > 0L && current.directMaterialCostRp == 0L) {
            completeness.add("Biaya bahan langsung tercatat Rp0 — pastikan biaya bahan per pasang diisi di POS/Order agar Contribution Margin akurat.")
        }
        if (current.totalOpexRp == 0L) {
            completeness.add("Pengeluaran operasional (OPEX) berstatus Approved masih Rp0 — catat biaya sewa, listrik, marketing & operasional di tab OPEX agar Laba Operasional mencerminkan kondisi riil.")
        }

        val revGrowth = safeGrowthPercent(current.recognizedRevenueRp, previous.recognizedRevenueRp)
        val cmPct = current.contributionMarginPct
        val opmPct = current.operatingProfitMarginPct
        val opexRatio = current.opexRatioPct

        val isHealthy = current.operatingProfitRp > 0L &&
            (opmPct == null || opmPct >= target.targetOperatingProfitMarginPct) &&
            (opexRatio == null || opexRatio <= target.maxOpexRatioPct)

        val priority = when {
            current.recognizedRevenueRp > 0L && current.operatingProfitRp < 0L -> PriorityLevel.HIGH
            opexRatio != null && opexRatio > target.maxOpexRatioPct -> PriorityLevel.HIGH
            cmPct != null && cmPct < target.targetContributionMarginPct -> PriorityLevel.MEDIUM
            current.recognizedRevenueRp == 0L -> PriorityLevel.MEDIUM
            else -> PriorityLevel.LOW
        }

        val execSummary = if (current.recognizedRevenueRp == 0L) {
            "Pada periode ${window.label}, belum terdapat pendapatan diakui (order selesai QC akhir: ${current.completedPairsCount} pasang, order masuk: ${current.newOrdersCount} order, DP belum diakui: ${Formatters.formatRupiah(current.unearnedDpRp)}). Total OPEX disetujui tercatat ${Formatters.formatRupiah(current.totalOpexRp)} sehingga laba operasional sementara ${Formatters.formatRupiah(current.operatingProfitRp)}."
        } else {
            val healthTag = if (isHealthy) "sehat & sesuai target Owner" else "memerlukan perhatian margin/OPEX"
            "Kinerja keuangan ReShoes pada ${window.label} dinilai $healthTag. Pendapatan diakui mencapai ${Formatters.formatRupiah(current.recognizedRevenueRp)} (${formatSignedGrowthOrNa(revGrowth)} vs ${window.prevLabel}), menghasilkan Contribution Profit ${Formatters.formatRupiah(current.contributionProfitRp)} (${formatPercentOrNa(cmPct)}), Operating Profit ${Formatters.formatRupiah(current.operatingProfitRp)} (${formatPercentOrNa(opmPct)}), dan Laba Bersih ${Formatters.formatRupiah(current.netProfitRp)}."
        }

        val finPerf = buildString {
            append("• Pendapatan Diakui: ${Formatters.formatRupiah(current.recognizedRevenueRp)} (Target bulanan: ${Formatters.formatRupiah(target.targetMonthlyRevenueRp)}).\n")
            append("• Biaya Langsung: Bahan ${Formatters.formatRupiah(current.directMaterialCostRp)} + Upah Teknisi QC Approved ${Formatters.formatRupiah(current.approvedTechnicianWagesRp)} = ${Formatters.formatRupiah(current.totalDirectCostsRp)}.\n")
            append("• Contribution Margin: ${formatPercentOrNa(cmPct)} (Target Owner: ${formatPercentOrNa(target.targetContributionMarginPct)}).\n")
            append("• OPEX Approved: ${Formatters.formatRupiah(current.totalOpexRp)} | Rasio OPEX: ${formatPercentOrNa(opexRatio)} (Batas maks: ${formatPercentOrNa(target.maxOpexRatioPct)}).")
        }

        val opsPerf = buildString {
            append("Order baru masuk ${current.newOrdersCount} order (${current.newPairsCount} pasang) dengan ${current.completedPairsCount} pasang selesai QC akhir. ")
            if (current.avgRevenuePerPairRp != null) {
                append("Rata-rata pendapatan/pasang ${Formatters.formatRupiah(current.avgRevenuePerPairRp)}, biaya bahan/pasang ${Formatters.formatRupiah(current.materialCostPerPairRp ?: 0L)}, upah teknisi/pasang ${Formatters.formatRupiah(current.laborCostPerPairRp ?: 0L)}. ")
            }
            if (current.qcPassRatePct != null) {
                append("QC Pass Rate ${formatPercentOrNa(current.qcPassRatePct)} dengan ${current.reworkCount} kasus rework.")
            }
        }

        val topOpex = current.opexByCategory.filter { it.amountRp > 0L }.maxByOrNull { it.amountRp }
        val topSvc = services.maxByOrNull { it.contributionProfitRp }
        val finImpact = buildString {
            if (topSvc != null) {
                append("Layanan penyumbang kontribusi terbesar adalah ${topSvc.serviceName} (${Formatters.formatRupiah(topSvc.contributionProfitRp)}, margin ${formatPercentOrNa(topSvc.contributionMarginPct)}). ")
            }
            if (topOpex != null) {
                append("Pos OPEX terbesar adalah ${topOpex.label} sebesar ${Formatters.formatRupiah(topOpex.amountRp)} (${formatPercentOrNa(topOpex.shareOfTotalPct)} dari total OPEX). ")
            }
            if (current.unearnedDpRp > 0L || current.posReceivablesRp > 0L) {
                append("Terdapat DP belum diakui ${Formatters.formatRupiah(current.unearnedDpRp)} (liabilitas pengerjaan) dan piutang POS belum lunas ${Formatters.formatRupiah(current.posReceivablesRp)}.")
            }
            if (isEmpty()) {
                append("Dampak margin penuh akan terlihat setelah order POS diselesaikan melalui QC dan OPEX periode dicatat.")
            }
        }

        val risks = mutableListOf<String>()
        if (current.operatingProfitRp < 0L) {
            risks.add("Defisit Operasional: Laba operasional negatif (${Formatters.formatRupiah(current.operatingProfitRp)}) karena OPEX melampaui Contribution Profit.")
        }
        if (opexRatio != null && opexRatio > target.maxOpexRatioPct) {
            risks.add("Rasio OPEX Tinggi (${formatPercentOrNa(opexRatio)} > batas ${formatPercentOrNa(target.maxOpexRatioPct)}): berisiko menggerus kas operasional.")
        }
        if (cmPct != null && cmPct < target.targetContributionMarginPct) {
            risks.add("Tekanan Contribution Margin (${formatPercentOrNa(cmPct)} < target ${formatPercentOrNa(target.targetContributionMarginPct)}): indikasi tarif layanan terlalu rendah atau biaya bahan/upah terlalu tinggi.")
        }
        if (current.reworkCount > 0) {
            risks.add("Risiko Kualitas & Kapasitas: ${current.reworkCount} rework QC menunda pengakuan pendapatan dan memakan kapasitas teknisi.")
        }
        if (current.posReceivablesRp > 0L) {
            risks.add("Risiko Arus Kas: Piutang POS belum tertagih sebesar ${Formatters.formatRupiah(current.posReceivablesRp)}.")
        }
        if (risks.isEmpty()) {
            risks.add("Tidak terdeteksi risiko kritis pada data yang tercatat. Lanjutkan disiplin pencatatan POS, biaya bahan aktual, dan OPEX.")
        }

        val insight = buildString {
            val promoteSvc = services.firstOrNull { it.quadrant == ServiceQuadrant.PROMOTE_UPSELL }
            val repriceSvc = services.firstOrNull { it.quadrant == ServiceQuadrant.OPTIMIZE_PRICE }
            if (promoteSvc != null) {
                append("Peluang Upsell: ${promoteSvc.serviceName} memiliki margin kuat (${formatPercentOrNa(promoteSvc.contributionMarginPct)}) — promosikan di counter POS. ")
            }
            if (repriceSvc != null) {
                append("Peluang Repricing: ${repriceSvc.serviceName} laris namun margin ${formatPercentOrNa(repriceSvc.contributionMarginPct)} — penyesuaian harga selektif akan langsung menaikkan Operating Profit. ")
            }
            if (dailyReport.peakDay != null) {
                append("Pola harian menunjukkan puncak di ${dailyReport.peakDay.dayNameId} (${dailyReport.peakDay.dateLabel}); optimalkan jadwal teknisi pada hari puncak.")
            }
            if (isEmpty()) {
                append("Fokus awal: pastikan setiap order POS mencatat harga layanan, biaya bahan langsung, dan status bayar agar analisis profitabilitas layanan berjalan presisi.")
            }
        }

        val actions = mutableListOf<FinancialActionItem>()
        if (current.unearnedDpRp > 0L) {
            actions.add(
                FinancialActionItem(
                    priority = PriorityLevel.HIGH,
                    area = "Produksi & QC",
                    issueOrOpportunity = "DP belum diakui ${Formatters.formatRupiah(current.unearnedDpRp)} tertahan di order berjalan",
                    action = "Prioritaskan penyelesaian tahap akhir & inspeksi QC untuk order mendekati deadline",
                    expectedImpact = "Mempercepat pengakuan pendapatan akrual di Laporan Laba Rugi"
                )
            )
        }
        if (opexRatio != null && opexRatio > target.maxOpexRatioPct && topOpex != null) {
            actions.add(
                FinancialActionItem(
                    priority = PriorityLevel.HIGH,
                    area = "Kontrol OPEX",
                    issueOrOpportunity = "OPEX Ratio ${formatPercentOrNa(opexRatio)} melewati batas ${formatPercentOrNa(target.maxOpexRatioPct)}",
                    action = "Audit pos terbesar (${topOpex.label}: ${Formatters.formatRupiah(topOpex.amountRp)}) & pangkas pengeluaran non-esensial",
                    expectedImpact = "Mengembalikan Operating Profit Margin menuju target ${formatPercentOrNa(target.targetOperatingProfitMarginPct)}"
                )
            )
        }
        if (current.posReceivablesRp > 0L) {
            actions.add(
                FinancialActionItem(
                    priority = PriorityLevel.MEDIUM,
                    area = "Arus Kas POS",
                    issueOrOpportunity = "Piutang POS belum lunas ${Formatters.formatRupiah(current.posReceivablesRp)}",
                    action = "Tagih pelunasan saat serah terima sepatu & catat pembayaran pada layar Order",
                    expectedImpact = "Meningkatkan likuiditas kas untuk menutup payroll & OPEX bulanan"
                )
            )
        }
        services.firstOrNull { it.quadrant == ServiceQuadrant.OPTIMIZE_PRICE }?.let { svc ->
            actions.add(
                FinancialActionItem(
                    priority = PriorityLevel.MEDIUM,
                    area = "Pricing & Margin",
                    issueOrOpportunity = "${svc.serviceName} margin ${formatPercentOrNa(svc.contributionMarginPct)} di bawah rata-rata",
                    action = "Simulasikan kenaikan harga 5–10% atau evaluasi takaran chemical/bahan",
                    expectedImpact = "Meningkatkan Contribution Profit per pasang tanpa menurunkan permintaan inti"
                )
            )
        }
        if (current.totalOpexRp == 0L) {
            actions.add(
                FinancialActionItem(
                    priority = PriorityLevel.MEDIUM,
                    area = "Kelengkapan Data",
                    issueOrOpportunity = "Belum ada OPEX disetujui pada periode ${window.label}",
                    action = "Input biaya rutin (sewa, listrik, gaji admin, marketing) pada modul OPEX",
                    expectedImpact = "Menjamin akurasi Operating Profit dan Laba Bersih"
                )
            )
        }
        if (actions.isEmpty()) {
            actions.add(
                FinancialActionItem(
                    priority = PriorityLevel.LOW,
                    area = "Ekspansi Layanan",
                    issueOrOpportunity = "Struktur margin stabil pada periode ${window.label}",
                    action = "Dorong upsell layanan add-on (Water Repellent, Sole Protector) & Express Fee di POS",
                    expectedImpact = "Menaikkan Average Revenue per Order tanpa menambah OPEX tetap"
                )
            )
        }

        return NarrativeFinancialReport(
            executiveSummary = execSummary,
            financialPerformance = finPerf,
            operationalPerformance = opsPerf,
            financialImpact = finImpact,
            businessRisk = risks.joinToString("\n• ", prefix = "• "),
            strategicInsight = insight,
            recommendedActions = actions.map { "[${it.priority.labelId}] ${it.area}: ${it.action} (${it.expectedImpact})" },
            priorityLevel = priority,
            dataCompletenessNotes = completeness,
            actionPlan = actions
        )
    }

    /**
     * Builds a strictly grounded factual JSON summary payload for Gemini AI Narrative Analysis.
     */
    fun buildAiPromptSummary(analytics: OwnerFinancialAnalytics): String {
        val c = analytics.current
        val t = analytics.target
        val topServices = analytics.serviceProfitability.take(5).joinToString("; ") { s ->
            "${s.serviceName}: ${s.completedPairs} pasang, Rev ${Formatters.formatRupiah(s.revenueRp)}, Bahan ${Formatters.formatRupiah(s.materialCostRp)}, Upah ${Formatters.formatRupiah(s.laborCostRp)}, Contrib ${Formatters.formatRupiah(s.contributionProfitRp)} (${formatPercentOrNa(s.contributionMarginPct)}) [${s.quadrant.labelId}]"
        }.ifBlank { "Belum ada layanan selesai QC" }

        val topOpex = c.opexByCategory.filter { it.amountRp > 0L }.sortedByDescending { it.amountRp }.take(5)
            .joinToString("; ") { "${it.label}: ${Formatters.formatRupiah(it.amountRp)} (${formatPercentOrNa(it.shareOfTotalPct)})" }
            .ifBlank { "Belum ada OPEX disetujui" }

        return """
        PERIODE AKTIF: ${analytics.window.label} (Perbandingan: ${analytics.window.prevLabel})
        PENDAPATAN DIAKUI (AKRUAL): ${Formatters.formatRupiah(c.recognizedRevenueRp)} (Pertumbuhan: ${formatSignedGrowthOrNa(analytics.revenueGrowthPct)})
        BIAYA BAHAN LANGSUNG: ${Formatters.formatRupiah(c.directMaterialCostRp)}
        UPAH TEKNISI APPROVED QC: ${Formatters.formatRupiah(c.approvedTechnicianWagesRp)}
        CONTRIBUTION PROFIT: ${Formatters.formatRupiah(c.contributionProfitRp)} (Margin: ${formatPercentOrNa(c.contributionMarginPct)} | Target: ${formatPercentOrNa(t.targetContributionMarginPct)})
        TOTAL OPEX APPROVED: ${Formatters.formatRupiah(c.totalOpexRp)} (Rasio OPEX: ${formatPercentOrNa(c.opexRatioPct)} | Batas Maks: ${formatPercentOrNa(t.maxOpexRatioPct)})
        OPERATING PROFIT: ${Formatters.formatRupiah(c.operatingProfitRp)} (Margin: ${formatPercentOrNa(c.operatingProfitMarginPct)} | Target: ${formatPercentOrNa(t.targetOperatingProfitMarginPct)})
        PENDAPATAN LAINNYA: ${Formatters.formatRupiah(c.otherIncomeRp)} | BEBAN LAINNYA: ${Formatters.formatRupiah(c.otherExpenseRp)} | PAJAK: ${Formatters.formatRupiah(c.taxExpenseRp)}
        LABA BERSIH (NET PROFIT): ${Formatters.formatRupiah(c.netProfitRp)} (Margin: ${formatPercentOrNa(c.netProfitMarginPct)})
        OPERASIONAL: Order baru ${c.newOrdersCount}, Pasang baru ${c.newPairsCount}, Pasang selesai QC ${c.completedPairsCount}, QC Pass Rate ${formatPercentOrNa(c.qcPassRatePct)}, Rework ${c.reworkCount}
        KAS & AKRUAL: DP Belum Diakui ${Formatters.formatRupiah(c.unearnedDpRp)}, Piutang POS ${Formatters.formatRupiah(c.posReceivablesRp)}
        TOP LAYANAN: $topServices
        TOP OPEX: $topOpex
        CATATAN KELENGKAPAN DATA: ${analytics.narrative.dataCompletenessNotes.joinToString(" | ").ifBlank { "Data inti tersedia" }}
        """.trimIndent()
    }
}
