package com.example

import com.example.data.DefaultPosTemplates
import com.example.data.Order
import com.example.data.OrderPaymentStatus
import com.example.data.OrderStatus
import com.example.data.PrinterReceiptSettings
import com.example.data.Shoe
import com.example.data.WhatsAppTemplateKey
import com.example.util.OrderPhotoStorage
import com.example.util.ReceiptPrintService
import com.example.util.WhatsAppService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PosOperationsTest {

    @Test
    fun photoValidation_detectsValidJpegPngWebpAndRejectsInvalidOrOversized() {
        val jpegBytes = ByteArray(20).apply {
            this[0] = 0xFF.toByte()
            this[1] = 0xD8.toByte()
            this[2] = 0xFF.toByte()
        }
        val pngBytes = ByteArray(20).apply {
            this[0] = 0x89.toByte()
            this[1] = 0x50.toByte()
            this[2] = 0x4E.toByte()
            this[3] = 0x47.toByte()
        }
        val webpBytes = ByteArray(20).apply {
            this[0] = 'R'.code.toByte()
            this[1] = 'I'.code.toByte()
            this[2] = 'F'.code.toByte()
            this[3] = 'F'.code.toByte()
            this[8] = 'W'.code.toByte()
            this[9] = 'E'.code.toByte()
            this[10] = 'B'.code.toByte()
            this[11] = 'P'.code.toByte()
        }
        val invalidPdfBytes = "%PDF-1.4 fake document bytes".toByteArray()

        assertEquals("image/jpeg", OrderPhotoStorage.detectImageMimeFromBytes(jpegBytes))
        assertEquals("image/png", OrderPhotoStorage.detectImageMimeFromBytes(pngBytes))
        assertEquals("image/webp", OrderPhotoStorage.detectImageMimeFromBytes(webpBytes))
        assertNull(OrderPhotoStorage.detectImageMimeFromBytes(invalidPdfBytes))

        // Valid files return null error
        assertNull(OrderPhotoStorage.validateRawPhotoBytes(jpegBytes, "image/jpeg"))
        assertNull(OrderPhotoStorage.validateRawPhotoBytes(pngBytes, "image/png"))
        assertNull(OrderPhotoStorage.validateRawPhotoBytes(webpBytes, "image/webp"))

        // Reject empty, unsupported binary signature, wrong declared mime, and oversized > 5MB
        assertNotNull(OrderPhotoStorage.validateRawPhotoBytes(ByteArray(0), "image/jpeg"))
        assertNotNull(OrderPhotoStorage.validateRawPhotoBytes(invalidPdfBytes, "application/pdf"))
        assertNotNull(OrderPhotoStorage.validateRawPhotoBytes(jpegBytes, "application/octet-stream"))

        val oversized = ByteArray(OrderPhotoStorage.DEFAULT_MAX_PHOTO_BYTES.toInt() + 1).apply {
            this[0] = 0xFF.toByte()
            this[1] = 0xD8.toByte()
            this[2] = 0xFF.toByte()
        }
        assertNotNull(OrderPhotoStorage.validateRawPhotoBytes(oversized, "image/jpeg"))
    }

    @Test
    fun whatsappPhoneNormalization_handlesIndonesianAndInvalidNumbers() {
        assertEquals("6281234567890", WhatsAppService.normalizePhoneNumber("0812-3456-7890"))
        assertEquals("6281234567890", WhatsAppService.normalizePhoneNumber("+62 812 3456 7890"))
        assertEquals("6281234567890", WhatsAppService.normalizePhoneNumber("81234567890"))
        assertEquals("6281234567890", WhatsAppService.normalizePhoneNumber("62081234567890"))
        assertNull(WhatsAppService.normalizePhoneNumber(""))
        assertNull(WhatsAppService.normalizePhoneNumber("   "))
        assertNull(WhatsAppService.normalizePhoneNumber("12345"))
        assertNull(WhatsAppService.normalizePhoneNumber("abc"))
    }

    @Test
    fun whatsappTemplateRendering_neverLeaksNullUndefinedOrRawPlaceholders() {
        val tpl = DefaultPosTemplates.defaultWhatsAppTemplates()
            .first { it.templateKey == WhatsAppTemplateKey.RECEIPT_POS.name }

        val sampleOrder = Order(
            id = "ord_test_1",
            orderNumber = "RS-2026-0099",
            customerName = "Andi Pratama",
            customerPhone = "081234567890",
            totalShoes = 1,
            posSubtotalRp = 120_000L,
            totalBillRp = 120_000L,
            downPaymentRp = 60_000L,
            amountPaidRp = 60_000L,
            paymentStatus = OrderPaymentStatus.DP.name,
            status = OrderStatus.IN_PROGRESS.name
        )
        val sampleShoes = listOf(
            Shoe(
                id = "shoe_1",
                shoeCode = "SH-099",
                brand = "Adidas",
                model = "Samba",
                serviceName = "Reglue + Press",
                posPriceRp = 120_000L
            )
        )

        val renderedReceipt = WhatsAppService.buildReceiptMessage(tpl.body, sampleOrder, sampleShoes)
        assertTrue(renderedReceipt.contains("Andi Pratama"))
        assertTrue(renderedReceipt.contains("RS-2026-0099"))
        assertTrue(renderedReceipt.contains("Adidas Samba"))
        assertFalse(renderedReceipt.contains("{{"))
        assertFalse(renderedReceipt.contains("}}"))
        assertFalse(renderedReceipt.contains("null", ignoreCase = true))
        assertFalse(renderedReceipt.contains("undefined", ignoreCase = true))

        val unknownPlaceholderTest = WhatsAppService.renderTemplate(
            "Halo {{nama_pelanggan}}, info: {{field_tidak_ada}} / {{catatan}}",
            mapOf("nama_pelanggan" to "Siti", "catatan" to null)
        )
        assertEquals("Halo Siti, info: - / -", unknownPlaceholderTest)
    }

    @Test
    fun whatsappIdempotencyEventKeys_areDeterministicAndDistinct() {
        val k1 = WhatsAppService.buildStageEventKey("ord1", "shoe1", "BOND", "BOND")
        val k2 = WhatsAppService.buildStageEventKey("ord1", "shoe1", "BOND", "BOND")
        val k3 = WhatsAppService.buildStageEventKey("ord1", "shoe1", "PRESS", "PRESS")
        assertEquals(k1, k2)
        assertNotEquals(k1, k3)
    }

    @Test
    fun thermalReceiptFormatter_respects58mmAnd80mmWidthsAndReprintWatermark() {
        val order = Order(
            id = "ord_r1",
            orderNumber = "RS-2026-0105",
            customerName = "Rina Wijaya",
            customerPhone = "081299887766",
            status = OrderStatus.IN_PROGRESS.name,
            totalShoes = 1,
            posSubtotalRp = 150_000L,
            expressFeeRp = 25_000L,
            discountRp = 10_000L,
            totalBillRp = 165_000L,
            downPaymentRp = 100_000L,
            amountPaidRp = 100_000L,
            paymentMethod = "QRIS",
            paymentStatus = OrderPaymentStatus.DP.name
        )
        val shoes = listOf(
            Shoe(
                id = "s1",
                brand = "New Balance",
                model = "550",
                serviceName = "Deep Clean",
                posPriceRp = 150_000L
            )
        )

        val settings58 = PrinterReceiptSettings(paperWidthMm = 58)
        val original58 = ReceiptPrintService.buildPlainTextReceipt(order, shoes, settings58, "Admin 1", isReprint = false)
        assertTrue(original58.contains("RS-2026-0105"))
        assertTrue(original58.contains("Rina Wijaya"))
        assertTrue(original58.contains("Status Kerja"))
        assertTrue(original58.contains("Status Bayar"))
        assertFalse(original58.contains("SALINAN / CETAK ULANG"))
        assertTrue(original58.contains("=".repeat(32)))

        val reprint80 = ReceiptPrintService.buildPlainTextReceipt(
            order, shoes, settings58.copy(paperWidthMm = 80), "Admin 1", isReprint = true
        )
        assertTrue(reprint80.contains("SALINAN / CETAK ULANG"))
        assertTrue(reprint80.contains("=".repeat(48)))
    }

    @Test
    fun stageTemplateMapping_mapsWorkshopStagesReliably() {
        assertEquals(WhatsAppTemplateKey.IDENTIFY, WhatsAppTemplateKey.mapFromStage("IDENTIFY", "Inspeksi Awal"))
        assertEquals(WhatsAppTemplateKey.PREPARE, WhatsAppTemplateKey.mapFromStage("PREP", "Cuci & Persiapan"))
        assertEquals(WhatsAppTemplateKey.BOND, WhatsAppTemplateKey.mapFromStage("REGLUE_BOND", "Perekatan Lem"))
        assertEquals(WhatsAppTemplateKey.PRESS, WhatsAppTemplateKey.mapFromStage("PRESSING", "Pressing Sol"))
        assertEquals(WhatsAppTemplateKey.CURE, WhatsAppTemplateKey.mapFromStage("CURING", "Pengeringan UV"))
        assertEquals(WhatsAppTemplateKey.INSPECT, WhatsAppTemplateKey.mapFromStage("QC_FINAL", "Finishing & QC"))
        assertEquals(
            WhatsAppTemplateKey.READY_FOR_PICKUP,
            WhatsAppTemplateKey.mapFromStage("QC_FINAL", "Finishing & QC", isFinalApproved = true)
        )
    }
}
