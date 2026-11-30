package com.example

import com.example.data.Order
import com.example.data.OrderPhoto
import com.example.data.OrderStatus
import com.example.data.PhotoType
import com.example.data.QcInspection
import com.example.data.Shoe
import com.example.data.StageProgressHistory
import com.example.data.WhatsAppMessageLog
import com.example.data.WorkAssignment
import com.example.data.WorkPhoto
import com.example.data.remote.OrderMaintenancePlanner
import com.example.util.Formatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class OrderMaintenanceLogicTest {

    private fun millisFor(year: Int, monthOneBased: Int, day: Int): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.YEAR, year)
        cal.set(Calendar.MONTH, monthOneBased - 1)
        cal.set(Calendar.DAY_OF_MONTH, day)
        cal.set(Calendar.HOUR_OF_DAY, 10)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    @Test
    fun periodMonthValidationAndFormatting_workCorrectly() {
        assertTrue(OrderMaintenancePlanner.isValidPeriodMonth("2026-01"))
        assertTrue(OrderMaintenancePlanner.isValidPeriodMonth("2026-12"))
        assertFalse(OrderMaintenancePlanner.isValidPeriodMonth("2026-00"))
        assertFalse(OrderMaintenancePlanner.isValidPeriodMonth("2026-13"))
        assertFalse(OrderMaintenancePlanner.isValidPeriodMonth("26-11"))
        assertFalse(OrderMaintenancePlanner.isValidPeriodMonth("invalid"))

        assertEquals("November 2026", Formatters.formatPeriodMonthLabel("2026-11"))
        assertEquals("Januari 2026", Formatters.formatPeriodMonthLabel("2026-01"))
    }

    @Test
    fun monthlyResetPreview_protectsActiveOrdersAndPayrollReceiptsByDefault() {
        val novMillis = millisFor(2026, 11, 10)
        val octMillis = millisFor(2026, 10, 15)

        val ordNovDone = Order(
            id = "ord-nov-1",
            orderNumber = "ORD-0001",
            customerName = "Budi",
            deadlineMillis = novMillis + 86_400_000L,
            status = OrderStatus.COMPLETED.name,
            totalShoes = 1,
            totalBillRp = 120_000L,
            archived = false,
            createdAt = novMillis
        )
        val ordNovActive = Order(
            id = "ord-nov-2",
            orderNumber = "ORD-0002",
            customerName = "Sari",
            deadlineMillis = novMillis + 86_400_000L,
            status = OrderStatus.IN_PROGRESS.name,
            totalShoes = 1,
            totalBillRp = 85_000L,
            archived = false,
            createdAt = novMillis
        )
        val ordOctArchived = Order(
            id = "ord-oct-1",
            orderNumber = "ORD-0000",
            customerName = "Andi",
            deadlineMillis = octMillis + 86_400_000L,
            status = OrderStatus.ARCHIVED.name,
            totalShoes = 1,
            totalBillRp = 90_000L,
            archived = true,
            createdAt = octMillis
        )

        val shoes = listOf(
            Shoe(id = "shoe-1", orderId = "ord-nov-1", orderNumber = "ORD-0001", customerName = "Budi", shoeCode = "RS-0001-01", brand = "Nike", templateId = "tpl-1", serviceCode = "CLEAN", serviceName = "Deep Clean", deadlineMillis = novMillis),
            Shoe(id = "shoe-2", orderId = "ord-nov-2", orderNumber = "ORD-0002", customerName = "Sari", shoeCode = "RS-0002-01", brand = "Adidas", templateId = "tpl-1", serviceCode = "CLEAN", serviceName = "Deep Clean", deadlineMillis = novMillis),
            Shoe(id = "shoe-3", orderId = "ord-oct-1", orderNumber = "ORD-0000", customerName = "Andi", shoeCode = "RS-0000-01", brand = "Vans", templateId = "tpl-1", serviceCode = "CLEAN", serviceName = "Deep Clean", deadlineMillis = octMillis)
        )
        val assignments = listOf(
            WorkAssignment(id = "asg-1", orderId = "ord-nov-1", shoeId = "shoe-1", shoeCode = "RS-0001-01", orderNumber = "ORD-0001", serviceName = "Deep Clean", stageCode = "WASH", stageName = "Wash", stageOrder = 1L, wageSnapshotRp = 15_000L, estimatedMinutes = 20L, deadlineMillis = novMillis),
            WorkAssignment(id = "asg-2", orderId = "ord-nov-2", shoeId = "shoe-2", shoeCode = "RS-0002-01", orderNumber = "ORD-0002", serviceName = "Deep Clean", stageCode = "WASH", stageName = "Wash", stageOrder = 1L, wageSnapshotRp = 15_000L, estimatedMinutes = 20L, deadlineMillis = novMillis)
        )
        val orderPhotos = listOf(
            OrderPhoto(id = "op-1", orderId = "ord-nov-1", shoeId = "shoe-1", filePath = "/tmp/a.jpg", fileSizeBytes = 1024L, uploadedById = "u1", uploadedByName = "Owner")
        )
        val workPhotos = listOf(
            WorkPhoto(id = "wp-1", assignmentId = "asg-1", shoeId = "shoe-1", transactionId = "ord-nov-1", photoType = PhotoType.AFTER.name, imageBase64 = "abc", uploadedById = "u2", uploadedByName = "Tech"),
            WorkPhoto(id = "wp-payroll", assignmentId = "asg-1", shoeId = "shoe-1", transactionId = "ord-nov-1", photoType = PhotoType.PAYROLL_RECEIPT.name, imageBase64 = "def", uploadedById = "u1", uploadedByName = "Owner")
        )
        val qcInspections = listOf(
            QcInspection(id = "qc-1", assignmentId = "asg-1", shoeId = "shoe-1", shoeCode = "RS-0001-01", stageName = "Wash", technicianId = "t1", technicianName = "Tech 1", inspectorId = "u1", inspectorName = "Owner", result = "APPROVED")
        )
        val stageHistory = listOf(
            StageProgressHistory(id = "sh-1", orderId = "ord-nov-1", orderNumber = "ORD-0001", shoeId = "shoe-1", shoeCode = "RS-0001-01", assignmentId = "asg-1", stageCode = "WASH", stageName = "Wash", previousStatus = "PENDING_QC", newStatus = "COMPLETED", actorId = "u1", actorName = "Tech 1")
        )
        val waLogs = listOf(
            WhatsAppMessageLog(id = "wa-1", eventKey = "ORDER_CREATED", orderId = "ord-nov-1", orderNumber = "ORD-0001", templateKey = "ORDER_CREATED", recipientPhone = "628123", messageBody = "Hi", status = "OPENED_IN_WHATSAPP", sentById = "u1", sentByName = "Admin")
        )

        val safePreview = OrderMaintenancePlanner.buildMonthlyResetPreview(
            periodMonth = "2026-11",
            includeActiveOrders = false,
            orders = listOf(ordNovDone, ordNovActive, ordOctArchived),
            shoes = shoes,
            assignments = assignments,
            orderPhotos = orderPhotos,
            workPhotos = workPhotos,
            qcInspections = qcInspections,
            stageHistory = stageHistory,
            whatsAppLogs = waLogs
        )

        assertEquals(2, safePreview.totalOrdersInMonth)
        assertEquals(1, safePreview.completedOrArchivedOrders)
        assertEquals(1, safePreview.inProgressOrders)
        assertEquals(1, safePreview.targetOrdersCount)
        assertEquals(1, safePreview.targetShoesCount)
        assertEquals(1, safePreview.targetAssignmentsCount)
        assertEquals(1, safePreview.targetOrderPhotosCount)
        // PAYROLL_RECEIPT must be excluded from deletion
        assertEquals(1, safePreview.targetWorkPhotosCount)
        assertEquals(1, safePreview.targetQcInspectionsCount)
        assertEquals(1, safePreview.targetStageHistoryCount)
        assertEquals(1, safePreview.targetWhatsAppLogsCount)
        assertEquals(8, safePreview.totalDocumentsToDelete)
        assertEquals(120_000L, safePreview.totalBillRpInTarget)

        val includeActivePreview = OrderMaintenancePlanner.buildMonthlyResetPreview(
            periodMonth = "2026-11",
            includeActiveOrders = true,
            orders = listOf(ordNovDone, ordNovActive, ordOctArchived),
            shoes = shoes,
            assignments = assignments,
            orderPhotos = orderPhotos,
            workPhotos = workPhotos,
            qcInspections = qcInspections,
            stageHistory = stageHistory,
            whatsAppLogs = waLogs
        )

        assertEquals(2, includeActivePreview.targetOrdersCount)
        assertEquals(2, includeActivePreview.targetShoesCount)
        assertEquals(2, includeActivePreview.targetAssignmentsCount)
        assertEquals(1, includeActivePreview.targetWorkPhotosCount) // PAYROLL_RECEIPT still protected
        assertEquals(205_000L, includeActivePreview.totalBillRpInTarget)
    }

    @Test
    fun availableOrderMonths_includesCurrentPreviousAndOrderMonthsSortedDescending() {
        val nowMillis = millisFor(2026, 11, 28)
        val augMillis = millisFor(2026, 8, 5)
        val augOrder = Order(
            id = "ord-aug",
            orderNumber = "ORD-0001",
            customerName = "Rina",
            deadlineMillis = augMillis + 86_400_000L,
            createdAt = augMillis
        )
        val months = OrderMaintenancePlanner.availableOrderMonths(listOf(augOrder), nowMillis = nowMillis)
        assertEquals(listOf("2026-11", "2026-10", "2026-08"), months)
    }
}
