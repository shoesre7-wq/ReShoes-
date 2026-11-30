package com.example

import com.example.data.AppRole
import com.example.data.FinancialCategory
import com.example.data.FinancialPeriodFilter
import com.example.data.OperatingExpense
import com.example.data.OpexCategoryCode
import com.example.data.OpexStatus
import com.example.data.Order
import com.example.data.OrderPaymentStatus
import com.example.data.OrderStatus
import com.example.data.OwnerFinancialRepository
import com.example.data.OwnerFinancialTarget
import com.example.data.PinAccount
import com.example.data.ServiceCode
import com.example.data.Shoe
import com.example.data.ShoeStatus
import com.example.data.TechnicianEarning
import com.example.domain.FinancialCalculationEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class FinancialCalculationEngineTest {

    @Test
    fun section16CalculationFixture_matchesExactProfitAndMarginFormulas() {
        val now = 1_730_000_000_000L
        val windowStart = now - 86_400_000L
        val windowEnd = now + 86_400_000L

        val order = Order(
            id = "ord_fixture_1",
            orderNumber = "RS-2026-0001",
            customerName = "Budi Santoso",
            status = OrderStatus.COMPLETED.name,
            totalShoes = 2L,
            createdAt = now,
            updatedAt = now,
            posSubtotalRp = 500_000L,
            expressFeeRp = 0L,
            deliveryFeeRp = 0L,
            discountRp = 0L,
            totalBillRp = 500_000L,
            downPaymentRp = 200_000L,
            amountPaidRp = 500_000L,
            paymentStatus = OrderPaymentStatus.PAID.name,
            recognizedAtMillis = now
        )

        val shoes = listOf(
            Shoe(
                id = "shoe_1",
                orderId = order.id,
                orderNumber = order.orderNumber,
                shoeCode = "RS-2026-0001-01",
                brand = "Nike",
                serviceCode = ServiceCode.REPAINT.name,
                serviceName = "Repaint Upper Full",
                status = ShoeStatus.COMPLETED.name,
                createdAt = now,
                serviceCatalogCode = "REPAINT_UPPER_FULL",
                financialCategory = FinancialCategory.RESTORATION_RECOLORING.name,
                posPriceRp = 300_000L,
                directMaterialCostRp = 60_000L,
                recognizedRevenueAtMillis = now
            ),
            Shoe(
                id = "shoe_2",
                orderId = order.id,
                orderNumber = order.orderNumber,
                shoeCode = "RS-2026-0001-02",
                brand = "Adidas",
                serviceCode = ServiceCode.REGLUE.name,
                serviceName = "Reglue Full",
                status = ShoeStatus.COMPLETED.name,
                createdAt = now,
                serviceCatalogCode = "REGLUE_FULL",
                financialCategory = FinancialCategory.REPAIR_STRUCTURAL.name,
                posPriceRp = 200_000L,
                directMaterialCostRp = 40_000L,
                recognizedRevenueAtMillis = now
            )
        )

        val earnings = listOf(
            TechnicianEarning(
                id = "earn_1",
                technicianId = "tech_1",
                technicianName = "Teknisi 1",
                shoeId = "shoe_1",
                shoeCode = "RS-2026-0001-01",
                serviceName = "Repaint Upper Full",
                amountRp = 90_000L,
                earnedAtMillis = now
            ),
            TechnicianEarning(
                id = "earn_2",
                technicianId = "tech_2",
                technicianName = "Teknisi 2",
                shoeId = "shoe_2",
                shoeCode = "RS-2026-0001-02",
                serviceName = "Reglue Full",
                amountRp = 60_000L,
                earnedAtMillis = now
            )
        )

        val opex = listOf(
            OperatingExpense(
                id = "opex_1",
                expenseDateMillis = now,
                categoryCode = OpexCategoryCode.RENT_UTILITIES.code,
                categoryName = OpexCategoryCode.RENT_UTILITIES.labelId,
                title = "Listrik & Air Workshop",
                amountRp = 75_000L,
                status = OpexStatus.APPROVED.name
            )
        )

        val analytics = FinancialCalculationEngine.computeFullAnalytics(
            orders = listOf(order),
            shoes = shoes,
            earnings = earnings,
            operatingExpenses = opex,
            otherEntries = emptyList(),
            qcInspections = emptyList(),
            target = OwnerFinancialTarget(),
            filter = FinancialPeriodFilter.CUSTOM,
            customStartMillis = windowStart,
            customEndMillis = windowEnd
        )

        val pnl = analytics.current
        assertEquals(500_000L, pnl.recognizedRevenueRp)
        assertEquals(100_000L, pnl.directMaterialCostRp)
        assertEquals(150_000L, pnl.approvedTechnicianWagesRp)
        assertEquals(250_000L, pnl.totalDirectCostsRp)
        assertEquals(250_000L, pnl.contributionProfitRp)
        assertEquals(50.0, pnl.contributionMarginPct!!, 0.001)
        assertEquals(75_000L, pnl.totalOpexRp)
        assertEquals(175_000L, pnl.operatingProfitRp)
        assertEquals(35.0, pnl.operatingProfitMarginPct!!, 0.001)
        assertEquals(15.0, pnl.opexRatioPct!!, 0.001)
        assertEquals(175_000L, pnl.netProfitRp)
        assertEquals(35.0, pnl.netProfitMarginPct!!, 0.001)
    }

    @Test
    fun accrualBasisAndZeroDoubleCounting_excludesUnearnedDpAndUnapprovedOpex() {
        val now = 1_730_000_000_000L
        val windowStart = now - 86_400_000L
        val windowEnd = now + 86_400_000L

        // Uncompleted order with DP paid -> must NOT appear in recognized revenue!
        val uncompletedOrder = Order(
            id = "ord_dp_only",
            orderNumber = "RS-2026-0002",
            customerName = "Rina",
            status = OrderStatus.OPEN.name,
            totalShoes = 1L,
            createdAt = now,
            posSubtotalRp = 400_000L,
            totalBillRp = 400_000L,
            downPaymentRp = 200_000L,
            amountPaidRp = 200_000L,
            paymentStatus = OrderPaymentStatus.DP.name,
            recognizedAtMillis = null
        )
        val uncompletedShoe = Shoe(
            id = "shoe_dp_1",
            orderId = uncompletedOrder.id,
            orderNumber = uncompletedOrder.orderNumber,
            shoeCode = "RS-2026-0002-01",
            brand = "Jordan",
            serviceCode = ServiceCode.DEEP_CLEAN.name,
            serviceName = "Deep Clean",
            status = ShoeStatus.IN_PROGRESS.name,
            createdAt = now,
            posPriceRp = 400_000L,
            directMaterialCostRp = 35_000L,
            recognizedRevenueAtMillis = null
        )

        val opexList = listOf(
            OperatingExpense(
                id = "opex_draft",
                expenseDateMillis = now,
                categoryCode = OpexCategoryCode.MARKETING_PROMO.code,
                title = "Draft Ads",
                amountRp = 300_000L,
                status = OpexStatus.DRAFT.name
            ),
            OperatingExpense(
                id = "opex_rejected",
                expenseDateMillis = now,
                categoryCode = OpexCategoryCode.ADMIN_OFFICE.code,
                title = "Rejected Claim",
                amountRp = 120_000L,
                status = OpexStatus.REJECTED.name
            ),
            OperatingExpense(
                id = "opex_ok",
                expenseDateMillis = now,
                categoryCode = OpexCategoryCode.PACKAGING_CONSUMABLES.code,
                title = "Silica Gel & Box",
                amountRp = 50_000L,
                status = OpexStatus.APPROVED.name
            )
        )

        val analytics = FinancialCalculationEngine.computeFullAnalytics(
            orders = listOf(uncompletedOrder),
            shoes = listOf(uncompletedShoe),
            earnings = emptyList(),
            operatingExpenses = opexList,
            otherEntries = emptyList(),
            qcInspections = emptyList(),
            target = OwnerFinancialTarget(),
            filter = FinancialPeriodFilter.CUSTOM,
            customStartMillis = windowStart,
            customEndMillis = windowEnd
        )

        val pnl = analytics.current
        assertEquals(0L, pnl.recognizedRevenueRp)
        assertEquals(0L, pnl.directMaterialCostRp)
        assertEquals(200_000L, pnl.unearnedDpRp)
        assertEquals(200_000L, pnl.posReceivablesRp)
        assertEquals(50_000L, pnl.totalOpexRp)
    }

    @Test
    fun zeroDenominatorSafety_returnsNullPercentagesAndFormatsNa() {
        val now = 1_730_000_000_000L
        val analytics = FinancialCalculationEngine.computeFullAnalytics(
            orders = emptyList(),
            shoes = emptyList(),
            earnings = emptyList(),
            operatingExpenses = emptyList(),
            otherEntries = emptyList(),
            qcInspections = emptyList(),
            target = OwnerFinancialTarget(),
            filter = FinancialPeriodFilter.CUSTOM,
            customStartMillis = now - 86_400_000L,
            customEndMillis = now + 86_400_000L
        )

        val pnl = analytics.current
        assertNull(pnl.contributionMarginPct)
        assertNull(pnl.operatingProfitMarginPct)
        assertNull(pnl.netProfitMarginPct)
        assertNull(pnl.opexRatioPct)
        assertEquals("N/A", FinancialCalculationEngine.formatPercentOrNa(pnl.contributionMarginPct))
        assertEquals("N/A", FinancialCalculationEngine.formatSignedGrowthOrNa(analytics.revenueGrowthPct))
    }

    @Test
    fun ownerOnlyRbac_rejectsNonOwnersAndAllowsOwner() {
        val owner = PinAccount(id = "owner_1", displayName = "Owner", role = AppRole.OWNER.name)
        val admin = PinAccount(id = "admin_1", displayName = "Admin", role = AppRole.ADMIN.name)
        val tech = PinAccount(id = "tech_1", displayName = "Teknisi 1", role = AppRole.TECHNICIAN.name)
        val qc = PinAccount(id = "qc_1", displayName = "QC", role = AppRole.QC_INSPECTOR.name)

        // Owner passes cleanly
        OwnerFinancialRepository.enforceOwnerAccess(owner)

        // All non-owners and null actor must fail with SecurityException
        assertThrows(SecurityException::class.java) { OwnerFinancialRepository.enforceOwnerAccess(admin) }
        assertThrows(SecurityException::class.java) { OwnerFinancialRepository.enforceOwnerAccess(tech) }
        assertThrows(SecurityException::class.java) { OwnerFinancialRepository.enforceOwnerAccess(qc) }
        assertThrows(SecurityException::class.java) { OwnerFinancialRepository.enforceOwnerAccess(null) }
    }
}
