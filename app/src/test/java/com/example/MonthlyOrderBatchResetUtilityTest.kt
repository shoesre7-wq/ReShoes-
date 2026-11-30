package com.example

import com.example.data.Order
import com.example.data.OrderStatus
import com.example.data.PhotoType
import com.example.data.Shoe
import com.example.data.WorkAssignment
import com.example.data.WorkPhoto
import com.example.data.remote.BatchResetConfirmation
import com.example.data.remote.MonthlyOrderBatchResetPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class MonthlyOrderBatchResetUtilityTest {

    private fun millisFor(year: Int, month1Based: Int, day: Int): Long =
        Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month1Based - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, 10)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    @Test
    fun groupOrdersByMonth_groupsCompletedAndActiveOrdersSeparatelyAndProtectsPayrollPhotos() {
        val octMillis = millisFor(2026, 10, 12)
        val novMillis = millisFor(2026, 11, 5)

        val orders = listOf(
            Order(
                id = "ord_oct_done",
                orderNumber = "ORD-0001",
                customerName = "Budi",
                customerPhone = "0811",
                deadlineMillis = octMillis,
                status = OrderStatus.COMPLETED.name,
                totalShoes = 1,
                totalBillRp = 120_000L,
                createdAt = octMillis
            ),
            Order(
                id = "ord_oct_active",
                orderNumber = "ORD-0002",
                customerName = "Sari",
                customerPhone = "0812",
                deadlineMillis = octMillis,
                status = OrderStatus.IN_PROGRESS.name,
                totalShoes = 1,
                totalBillRp = 95_000L,
                createdAt = octMillis
            ),
            Order(
                id = "ord_nov_done",
                orderNumber = "ORD-0003",
                customerName = "Andi",
                customerPhone = "0813",
                deadlineMillis = novMillis,
                status = OrderStatus.ARCHIVED.name,
                archived = true,
                totalShoes = 1,
                totalBillRp = 200_000L,
                createdAt = novMillis
            )
        )
        val shoes = listOf(
            Shoe(id = "sh_1", orderId = "ord_oct_done", shoeCode = "RS-0001-01", brand = "Nike", serviceCode = "DEEP_CLEAN", serviceName = "Deep Clean"),
            Shoe(id = "sh_2", orderId = "ord_oct_active", shoeCode = "RS-0002-01", brand = "Adidas", serviceCode = "REGLUE", serviceName = "Reglue"),
            Shoe(id = "sh_3", orderId = "ord_nov_done", shoeCode = "RS-0003-01", brand = "Salomon", serviceCode = "SWAP_SOLE", serviceName = "Custom Sole - Vibram")
        )
        val assignments = listOf(
            WorkAssignment(id = "asg_1", orderId = "ord_oct_done", shoeId = "sh_1", shoeCode = "RS-0001-01", serviceName = "Deep Clean", stageCode = "CLEAN", stageName = "Cleaning", stageOrder = 0L),
            WorkAssignment(id = "asg_3", orderId = "ord_nov_done", shoeId = "sh_3", shoeCode = "RS-0003-01", serviceName = "Custom Sole - Vibram", stageCode = "SWAP", stageName = "Swap Sole", stageOrder = 0L)
        )
        val workPhotos = listOf(
            WorkPhoto(id = "wp_normal", assignmentId = "asg_1", transactionId = "ord_oct_done", shoeId = "sh_1", photoType = PhotoType.AFTER.name, imageBase64 = ""),
            WorkPhoto(id = "wp_payroll", assignmentId = "asg_1", transactionId = "ord_oct_done", shoeId = "sh_1", photoType = PhotoType.PAYROLL_RECEIPT.name, imageBase64 = "")
        )

        val planSafe = MonthlyOrderBatchResetPlanner.buildBatchResetPlan(
            selectedMonths = listOf("2026-10", "2026-11"),
            includeActiveOrders = false,
            orders = orders,
            shoes = shoes,
            assignments = assignments,
            orderPhotos = emptyList(),
            workPhotos = workPhotos,
            qcInspections = emptyList(),
            stageHistory = emptyList(),
            whatsAppLogs = emptyList(),
            nowMillis = novMillis
        )

        assertEquals(2, planSafe.totalTargetOrders)
        assertEquals(1, planSafe.protectedActiveOrdersCount)
        assertEquals(2, planSafe.totalTargetShoes)
        assertEquals(2, planSafe.totalTargetAssignments)
        // PAYROLL_RECEIPT work photo must NEVER be included in deletion target
        assertEquals(1, planSafe.totalTargetWorkPhotos)
        assertEquals(320_000L, planSafe.totalBillRpInTarget)
        assertEquals("RESET 2 BULAN", planSafe.confirmationChallenge)

        val pastMonths = MonthlyOrderBatchResetPlanner.selectCompletedPastMonths(
            groups = planSafe.monthSummaries,
            currentPeriodMonth = "2026-11"
        )
        assertEquals(listOf("2026-10"), pastMonths)
    }

    @Test
    fun confirmationValidation_blocksUnacknowledgedOrMismatchedPhrases() {
        val singleMonth = listOf("2026-10")
        val singleChallenge = MonthlyOrderBatchResetPlanner.createConfirmationChallenge(singleMonth)
        assertEquals("RESET 2026-10", singleChallenge)

        val missingAck = BatchResetConfirmation(
            selectedMonths = singleMonth,
            expectedChallenge = singleChallenge,
            typedInput = "RESET 2026-10",
            acknowledgedPermanentDeletion = false
        )
        assertFalse(MonthlyOrderBatchResetPlanner.validateConfirmation(missingAck, singleMonth))

        val wrongText = BatchResetConfirmation(
            selectedMonths = singleMonth,
            expectedChallenge = singleChallenge,
            typedInput = "RESET",
            acknowledgedPermanentDeletion = true
        )
        assertFalse(MonthlyOrderBatchResetPlanner.validateConfirmation(wrongText, singleMonth))

        val validSingle = BatchResetConfirmation(
            selectedMonths = singleMonth,
            expectedChallenge = singleChallenge,
            typedInput = " reset 2026-10 ",
            acknowledgedPermanentDeletion = true
        )
        assertTrue(MonthlyOrderBatchResetPlanner.validateConfirmation(validSingle, singleMonth))

        val multiMonths = listOf("2026-09", "2026-10")
        val multiChallenge = MonthlyOrderBatchResetPlanner.createConfirmationChallenge(multiMonths)
        assertEquals("RESET 2 BULAN", multiChallenge)
        val validMulti = BatchResetConfirmation(
            selectedMonths = multiMonths,
            expectedChallenge = multiChallenge,
            typedInput = "RESET 2 BULAN",
            acknowledgedPermanentDeletion = true
        )
        assertTrue(MonthlyOrderBatchResetPlanner.validateConfirmation(validMulti, multiMonths))
        assertFalse(MonthlyOrderBatchResetPlanner.validateConfirmation(validMulti, listOf("2026-10")))
    }
}
