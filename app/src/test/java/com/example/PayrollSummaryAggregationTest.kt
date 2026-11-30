package com.example

import com.example.data.AssignmentStatus
import com.example.data.FinancialAdjustment
import com.example.data.PaidStatus
import com.example.data.Payroll
import com.example.data.PayrollStatus
import com.example.data.Technician
import com.example.data.TechnicianEarning
import com.example.data.WorkAssignment
import com.example.data.remote.PayrollSummaryAggregator
import com.example.data.remote.PayrollSummarySortField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class PayrollSummaryAggregationTest {

    private fun millisFor(year: Int, month1Based: Int, day: Int): Long {
        val cal = Calendar.getInstance()
        cal.set(year, month1Based - 1, day, 10, 0, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    private val technicians = listOf(
        Technician(id = "tech_1", name = "Budi Santoso", roleTitle = "TECHNICIAN", active = true),
        Technician(id = "tech_2", name = "Andi Pratama", roleTitle = "TECHNICIAN", active = true),
        Technician(id = "tech_3", name = "Citra Lestari", roleTitle = "TECHNICIAN", active = true)
    )

    @Test
    fun buildMonthlySummary_aggregatesWorkStagesEarningsAdjustmentsAndTotalsAccurately() {
        val novTs = millisFor(2026, 11, 12)
        val octTs = millisFor(2026, 10, 18)

        val assignments = listOf(
            WorkAssignment(
                id = "asg_1",
                technicianId = "tech_1",
                technicianName = "Budi Santoso",
                status = AssignmentStatus.APPROVED.name,
                reworkCount = 0L,
                completedAtMillis = novTs
            ),
            WorkAssignment(
                id = "asg_2",
                technicianId = "tech_1",
                technicianName = "Budi Santoso",
                status = AssignmentStatus.IN_PROGRESS.name,
                reworkCount = 1L,
                startedAtMillis = novTs
            ),
            WorkAssignment(
                id = "asg_3",
                technicianId = "tech_2",
                technicianName = "Andi Pratama",
                status = AssignmentStatus.APPROVED.name,
                reworkCount = 2L,
                completedAtMillis = novTs
            ),
            // October assignment must NOT pollute November summary
            WorkAssignment(
                id = "asg_oct",
                technicianId = "tech_3",
                technicianName = "Citra Lestari",
                status = AssignmentStatus.APPROVED.name,
                reworkCount = 0L,
                completedAtMillis = octTs
            )
        )

        val earnings = listOf(
            TechnicianEarning(
                id = "earn_1",
                technicianId = "tech_1",
                technicianName = "Budi Santoso",
                shoeId = "shoe_1",
                shoeCode = "RS-001",
                serviceName = "Deep Clean",
                stageName = "Wash",
                amountRp = 50_000L,
                periodMonth = "2026-11",
                paidStatus = PaidStatus.PAID.name,
                earnedAtMillis = novTs
            ),
            TechnicianEarning(
                id = "earn_2",
                technicianId = "tech_1",
                technicianName = "Budi Santoso",
                shoeId = "shoe_2",
                shoeCode = "RS-002",
                serviceName = "Reglue Total",
                stageName = "Reglue",
                amountRp = 70_000L,
                periodMonth = "2026-11",
                paidStatus = PaidStatus.UNPAID.name,
                earnedAtMillis = novTs
            ),
            TechnicianEarning(
                id = "earn_3",
                technicianId = "tech_2",
                technicianName = "Andi Pratama",
                shoeId = "shoe_3",
                shoeCode = "RS-003",
                serviceName = "Repaint",
                stageName = "Coloring",
                amountRp = 90_000L,
                periodMonth = "2026-11",
                paidStatus = PaidStatus.UNPAID.name,
                earnedAtMillis = novTs
            ),
            TechnicianEarning(
                id = "earn_oct",
                technicianId = "tech_3",
                technicianName = "Citra Lestari",
                shoeId = "shoe_old",
                shoeCode = "RS-000",
                serviceName = "Unyellowing",
                stageName = "UV",
                amountRp = 40_000L,
                periodMonth = "2026-10",
                paidStatus = PaidStatus.PAID.name,
                earnedAtMillis = octTs
            )
        )

        val payrolls = listOf(
            Payroll(
                id = "pay_1",
                technicianId = "tech_1",
                technicianName = "Budi Santoso",
                periodMonth = "2026-11",
                stageCount = 2L,
                grossEarningsRp = 120_000L,
                adjustmentTotalRp = 15_000L,
                totalPaidRp = 50_000L,
                outstandingRp = 85_000L,
                status = PayrollStatus.PARTIALLY_PAID.name
            )
        )

        val adjustments = listOf(
            FinancialAdjustment(
                id = "adj_1",
                payrollId = "pay_1",
                technicianId = "tech_1",
                technicianName = "Budi Santoso",
                periodMonth = "2026-11",
                amountRp = 15_000L,
                reason = "Bonus lembur"
            )
        )

        val result = PayrollSummaryAggregator.buildMonthlySummary(
            periodMonth = "2026-11",
            technicians = technicians,
            assignments = assignments,
            earnings = earnings,
            payrolls = payrolls,
            adjustments = adjustments,
            sortField = PayrollSummarySortField.NET_EARNINGS_DESC,
            includeZeroActivityTechnicians = true
        )

        assertEquals("2026-11", result.periodMonth)
        assertEquals(3, result.rows.size)

        // Row 0: Budi (net 135,000)
        val budi = result.rows[0]
        assertEquals("tech_1", budi.technicianId)
        assertEquals(2, budi.completedStagesCount)
        assertEquals(1, budi.activeStagesCount)
        assertEquals(1, budi.reworkCount)
        assertEquals(2, budi.approvedShoesCount)
        assertEquals(120_000L, budi.grossEarningsRp)
        assertEquals(15_000L, budi.adjustmentsRp)
        assertEquals(135_000L, budi.netPayableRp)
        assertEquals(50_000L, budi.paidRp)
        assertEquals(85_000L, budi.outstandingRp)
        assertEquals(PayrollStatus.PARTIALLY_PAID.name, budi.payrollStatus)

        // Row 1: Andi (net 90,000, ungenerated payroll)
        val andi = result.rows[1]
        assertEquals("tech_2", andi.technicianId)
        assertEquals(1, andi.completedStagesCount)
        assertEquals(2, andi.reworkCount)
        assertEquals(90_000L, andi.netPayableRp)
        assertEquals(0L, andi.paidRp)
        assertEquals(90_000L, andi.outstandingRp)
        assertEquals("BELUM_GENERATE", andi.payrollStatus)

        // Row 2: Citra (0 activity in November)
        val citra = result.rows[2]
        assertEquals("tech_3", citra.technicianId)
        assertEquals(0L, citra.netPayableRp)
        assertEquals("TANPA_AKTIVITAS", citra.payrollStatus)

        // Totals footer verification
        assertEquals(3, result.totals.technicianCount)
        assertEquals(3, result.totals.completedStagesCount)
        assertEquals(1, result.totals.activeStagesCount)
        assertEquals(3, result.totals.reworkCount)
        assertEquals(210_000L, result.totals.grossEarningsRp)
        assertEquals(15_000L, result.totals.adjustmentsRp)
        assertEquals(225_000L, result.totals.netPayableRp)
        assertEquals(50_000L, result.totals.paidRp)
        assertEquals(175_000L, result.totals.outstandingRp)
    }

    @Test
    fun buildMonthlySummary_scopesStrictlyToSingleTechnicianAndSupportsSorting() {
        val novTs = millisFor(2026, 11, 5)
        val earnings = listOf(
            TechnicianEarning(
                id = "e1",
                technicianId = "tech_1",
                technicianName = "Budi Santoso",
                amountRp = 40_000L,
                periodMonth = "2026-11",
                earnedAtMillis = novTs
            ),
            TechnicianEarning(
                id = "e2",
                technicianId = "tech_2",
                technicianName = "Andi Pratama",
                amountRp = 95_000L,
                periodMonth = "2026-11",
                earnedAtMillis = novTs
            )
        )

        // Scoped Technician view
        val scoped = PayrollSummaryAggregator.buildMonthlySummary(
            periodMonth = "2026-11",
            technicians = technicians,
            assignments = emptyList(),
            earnings = earnings,
            payrolls = emptyList(),
            adjustments = emptyList(),
            scopedTechnicianId = "tech_1"
        )
        assertEquals(1, scoped.rows.size)
        assertEquals("tech_1", scoped.rows.first().technicianId)
        assertEquals(40_000L, scoped.totals.netPayableRp)

        // Name ascending + exclude zero-activity technicians
        val sortedByName = PayrollSummaryAggregator.buildMonthlySummary(
            periodMonth = "2026-11",
            technicians = technicians,
            assignments = emptyList(),
            earnings = earnings,
            payrolls = emptyList(),
            adjustments = emptyList(),
            sortField = PayrollSummarySortField.NAME_ASC,
            includeZeroActivityTechnicians = false
        )
        assertEquals(2, sortedByName.rows.size)
        assertEquals("Andi Pratama", sortedByName.rows[0].technicianName)
        assertEquals("Budi Santoso", sortedByName.rows[1].technicianName)

        // Available period months includes historical earnings months sorted descending
        val months = PayrollSummaryAggregator.availablePeriodMonths(
            earnings = earnings + TechnicianEarning(
                id = "e_old",
                technicianId = "tech_1",
                periodMonth = "2025-01",
                amountRp = 10_000L
            ),
            payrolls = emptyList(),
            assignments = emptyList(),
            minRecentCount = 3
        )
        assertTrue(months.contains("2026-11"))
        assertTrue(months.contains("2025-01"))
        assertEquals(months.sortedDescending(), months)
    }
}
