package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.Order
import com.example.data.OrderPaymentStatus
import com.example.data.Shoe
import com.example.data.WhatsAppDeliveryStatus
import java.io.File
import java.net.URLEncoder

data class WhatsAppLaunchResult(
    val status: WhatsAppDeliveryStatus,
    val normalizedPhone: String,
    val userMessage: String,
    val errorDetail: String? = null
)

/**
 * Unified WhatsApp integration abstraction for ReShoes.
 * Uses official Android WhatsApp handoff intents (wa.me deep link for text, FileProvider ACTION_SEND for PDF).
 * Honestly distinguishes "Dibuka di WhatsApp" from automated provider-confirmed delivery.
 * Never fabricates external tokens, endpoints, or fake delivery confirmation.
 */
object WhatsAppService {

    /**
     * Normalizes Indonesian & international phone numbers to digits-only international E.164 format (without '+').
     * Returns null when invalid (< 10 or > 15 digits).
     */
    fun normalizePhoneNumber(rawPhone: String?): String? {
        if (rawPhone.isNullOrBlank()) return null
        val digitsOnly = rawPhone.filter { it.isDigit() }
        if (digitsOnly.isEmpty()) return null
        val normalized = when {
            digitsOnly.startsWith("0") -> "62" + digitsOnly.drop(1)
            digitsOnly.startsWith("8") -> "62$digitsOnly"
            digitsOnly.startsWith("620") -> "62" + digitsOnly.drop(3)
            else -> digitsOnly
        }
        return if (normalized.length in 10..15) normalized else null
    }

    /**
     * Safe placeholder interpolation. Never leaks null, "undefined", or unreplaced {{...}} placeholders.
     */
    fun renderTemplate(templateBody: String, placeholders: Map<String, String?>): String {
        var result = templateBody
        for ((key, rawVal) in placeholders) {
            val safeValue = rawVal?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) } ?: "-"
            result = result.replace("{{$key}}", safeValue)
        }
        // Strip any remaining unknown/unfilled placeholders cleanly
        result = result.replace(Regex("\\{\\{[a-zA-Z0-9_]+\\}\\}"), "-")
        return result.trim()
    }

    fun buildReceiptMessage(
        templateBody: String,
        order: Order,
        shoes: List<Shoe>
    ): String {
        val serviceLines = if (shoes.isEmpty()) {
            "- ${order.totalShoes} pasang sepatu"
        } else {
            shoes.mapIndexed { idx, s ->
                val shoeTitle = listOfNotNull(s.brand.takeIf { it.isNotBlank() }, s.model?.takeIf { it.isNotBlank() }).joinToString(" ")
                "${idx + 1}. $shoeTitle — ${s.serviceName} (${Formatters.formatRupiah(s.posPriceRp)})"
            }.joinToString("\n")
        }
        return renderTemplate(
            templateBody = templateBody,
            placeholders = mapOf(
                "nama_pelanggan" to order.customerName,
                "nomor_order" to order.orderNumber,
                "tanggal_order" to Formatters.formatDateTime(order.createdAt),
                "total_transaksi" to Formatters.formatRupiah(order.totalBillRp),
                "status_pembayaran" to OrderPaymentStatus.safeFrom(order.paymentStatus).labelId,
                "daftar_layanan" to serviceLines,
                "sisa_pembayaran" to Formatters.formatRupiah(order.outstandingBillRp),
                "estimasi_selesai" to Formatters.formatDate(order.deadlineMillis)
            )
        )
    }

    fun buildStageUpdateMessage(
        templateBody: String,
        orderNumber: String,
        customerName: String,
        shoeSummary: String,
        serviceName: String,
        stageName: String,
        technicianNotes: String? = null
    ): String {
        return renderTemplate(
            templateBody = templateBody,
            placeholders = mapOf(
                "nama_pelanggan" to customerName,
                "nomor_order" to orderNumber,
                "nama_sepatu" to shoeSummary,
                "nama_layanan" to serviceName,
                "nama_tahap" to stageName,
                "catatan_teknisi" to technicianNotes
            )
        )
    }

    fun buildReceiptEventKey(orderId: String): String = "RECEIPT_${orderId}"

    fun buildStageEventKey(orderId: String, shoeId: String, stageCode: String, eventSuffix: String = "DONE"): String =
        "STAGE_${orderId}_${shoeId}_${stageCode}_${eventSuffix}"

    /**
     * Opens WhatsApp pre-filled with the formatted text message for the customer's phone number.
     */
    fun openWhatsAppWithText(
        context: Context,
        rawPhone: String?,
        message: String
    ): WhatsAppLaunchResult {
        val phone = normalizePhoneNumber(rawPhone)
            ?: return WhatsAppLaunchResult(
                status = WhatsAppDeliveryStatus.FAILED,
                normalizedPhone = rawPhone.orEmpty(),
                userMessage = "Nomor WhatsApp pelanggan tidak valid atau kosong. Periksa nomor HP pada data order.",
                errorDetail = "Invalid phone format: ${rawPhone.orEmpty()}"
            )

        return try {
            val encodedText = URLEncoder.encode(message, "UTF-8")
            val uri = Uri.parse("https://wa.me/$phone?text=$encodedText")
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            // Prefer WhatsApp or WhatsApp Business directly when installed; otherwise fall back to system handler
            val pm = context.packageManager
            val waPkg = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { pkg ->
                try {
                    pm.getPackageInfo(pkg, 0)
                    true
                } catch (_: Exception) {
                    false
                }
            }
            if (waPkg != null) {
                intent.setPackage(waPkg)
            }
            context.startActivity(intent)
            WhatsAppLaunchResult(
                status = WhatsAppDeliveryStatus.OPENED_IN_WHATSAPP,
                normalizedPhone = phone,
                userMessage = "WhatsApp dibuka untuk +$phone. Tekan Kirim di aplikasi WhatsApp untuk menyelesaikan pengiriman."
            )
        } catch (e: Exception) {
            WhatsAppLaunchResult(
                status = WhatsAppDeliveryStatus.FAILED,
                normalizedPhone = phone,
                userMessage = "Gagal membuka WhatsApp di perangkat ini. Pastikan aplikasi WhatsApp atau browser tersedia.",
                errorDetail = e.localizedMessage
            )
        }
    }

    /**
     * Shares the generated receipt PDF + caption directly via Android share sheet / WhatsApp.
     */
    fun shareReceiptPdfToWhatsApp(
        context: Context,
        rawPhone: String?,
        message: String,
        pdfFile: File
    ): WhatsAppLaunchResult {
        val phone = normalizePhoneNumber(rawPhone)
            ?: return WhatsAppLaunchResult(
                status = WhatsAppDeliveryStatus.FAILED,
                normalizedPhone = rawPhone.orEmpty(),
                userMessage = "Nomor WhatsApp pelanggan tidak valid atau kosong.",
                errorDetail = "Invalid phone format"
            )
        return try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
            val pm = context.packageManager
            val waPkg = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { pkg ->
                try {
                    pm.getPackageInfo(pkg, 0)
                    true
                } catch (_: Exception) {
                    false
                }
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, message)
                putExtra("jid", "$phone@s.whatsapp.net")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (waPkg != null) {
                    setPackage(waPkg)
                }
            }
            if (waPkg != null) {
                context.startActivity(intent)
            } else {
                context.startActivity(Intent.createChooser(intent, "Kirim Kwitansi PDF ke WhatsApp"))
            }
            WhatsAppLaunchResult(
                status = WhatsAppDeliveryStatus.OPENED_IN_WHATSAPP,
                normalizedPhone = phone,
                userMessage = "Kwitansi PDF siap dikirim via WhatsApp (+$phone). Konfirmasi pengiriman di aplikasi WhatsApp."
            )
        } catch (e: Exception) {
            WhatsAppLaunchResult(
                status = WhatsAppDeliveryStatus.FAILED,
                normalizedPhone = phone,
                userMessage = "Gagal membuka lampiran PDF ke WhatsApp: ${e.localizedMessage ?: "Aplikasi tidak ditemukan"}",
                errorDetail = e.localizedMessage
            )
        }
    }
}
