package com.example.util

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.Order
import com.example.data.OrderPaymentStatus
import com.example.data.OrderStatus
import com.example.data.PrinterConnectionType
import com.example.data.PrinterReceiptSettings
import com.example.data.ReceiptFontSize
import com.example.data.Shoe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

data class PairedBluetoothPrinter(
    val name: String,
    val address: String
)

data class PrintExecutionResult(
    val success: Boolean,
    val message: String
)

/**
 * Unified PrintService abstraction for ReShoes POS thermal receipts.
 * Supports:
 * 1) Android Print Framework (Wi-Fi / LAN / USB / OS print services / PDF) with 58mm or 80mm thermal layout.
 * 2) Bluetooth ESC/POS thermal printer over RFCOMM SPP (paired devices, runtime BLUETOOTH_CONNECT on API 31+).
 * Never fabricates "connected" status when hardware cannot be probed.
 */
object ReceiptPrintService {

    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    fun hasBluetoothConnectPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @SuppressLint("MissingPermission")
    fun listPairedBluetoothPrinters(context: Context): Result<List<PairedBluetoothPrinter>> = runCatching {
        if (!hasBluetoothConnectPermission(context)) {
            throw SecurityException("Izin Bluetooth (BLUETOOTH_CONNECT) diperlukan untuk membaca daftar printer yang dipasangkan.")
        }
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            ?: throw IllegalStateException("Perangkat ini tidak mendukung layanan Bluetooth.")
        val adapter: BluetoothAdapter = manager.adapter
            ?: throw IllegalStateException("Adapter Bluetooth tidak ditemukan pada perangkat ini.")
        if (!adapter.isEnabled) {
            throw IllegalStateException("Bluetooth sedang mati. Aktifkan Bluetooth terlebih dahulu di pengaturan perangkat.")
        }
        val bonded = adapter.bondedDevices ?: emptySet()
        bonded.map { dev ->
            PairedBluetoothPrinter(
                name = dev.name?.takeIf { it.isNotBlank() } ?: "Perangkat Bluetooth",
                address = dev.address ?: ""
            )
        }.filter { it.address.isNotBlank() }.sortedBy { it.name.lowercase() }
    }

    /**
     * Pure JVM-testable thermal plain-text receipt formatter (58mm = 32 chars, 80mm = 48 chars).
     * Pulls all values directly from persisted Order & Shoe entities without recalculating POS formulas.
     */
    fun buildPlainTextReceipt(
        order: Order,
        shoes: List<Shoe>,
        settings: PrinterReceiptSettings,
        cashierName: String,
        isReprint: Boolean = false
    ): String {
        val cols = if (settings.paperWidthMm >= 80) 48 else 32
        val divider = "-".repeat(cols)
        val doubleDivider = "=".repeat(cols)
        val sb = StringBuilder()

        fun center(text: String): String {
            val clean = text.trim()
            if (clean.length >= cols) return clean
            val pad = (cols - clean.length) / 2
            return " ".repeat(pad) + clean
        }

        fun leftRight(left: String, right: String): String {
            val maxLeft = (cols - right.length - 1).coerceAtLeast(4)
            val l = if (left.length > maxLeft) left.take(maxLeft) else left
            val spaces = (cols - l.length - right.length).coerceAtLeast(1)
            return l + " ".repeat(spaces) + right
        }

        fun wrapText(text: String): List<String> {
            val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) return emptyList()
            val lines = mutableListOf<String>()
            var current = StringBuilder()
            for (word in words) {
                if (current.isEmpty()) {
                    current.append(word)
                } else if (current.length + 1 + word.length <= cols) {
                    current.append(' ').append(word)
                } else {
                    lines.add(current.toString())
                    current = StringBuilder(word)
                }
            }
            if (current.isNotEmpty()) lines.add(current.toString())
            return lines
        }

        sb.appendLine(center(settings.businessName.ifBlank { "RESHOES" }))
        if (settings.tagline.isNotBlank()) sb.appendLine(center(settings.tagline))
        if (settings.addressContact.isNotBlank()) {
            wrapText(settings.addressContact).forEach { sb.appendLine(center(it)) }
        }
        sb.appendLine(doubleDivider)
        sb.appendLine(center(settings.receiptTitle.ifBlank { "KWITANSI / BUKTI ORDER" }))
        if (isReprint) {
            sb.appendLine(center("*** SALINAN / CETAK ULANG ***"))
        }
        sb.appendLine(divider)

        sb.appendLine(leftRight("No. Order", order.orderNumber))
        sb.appendLine(leftRight("Tanggal", Formatters.formatDateTime(order.createdAt)))
        sb.appendLine(leftRight("Pelanggan", order.customerName.ifBlank { "-" }))
        if (settings.showCustomerPhone && !order.customerPhone.isNullOrBlank()) {
            sb.appendLine(leftRight("WhatsApp", order.customerPhone))
        }
        if (settings.showCashierName && cashierName.isNotBlank()) {
            sb.appendLine(leftRight("Admin/Kasir", cashierName))
        }
        sb.appendLine(leftRight("Status Kerja", OrderStatus.safeFrom(order.status).labelId))
        sb.appendLine(divider)

        if (shoes.isEmpty()) {
            sb.appendLine("Item sepatu (${order.totalShoes} pasang)")
        } else {
            shoes.forEachIndexed { idx, shoe ->
                val shoeLabel = "${idx + 1}. ${shoe.brand} ${shoe.model.orEmpty()}".trim()
                sb.appendLine(shoeLabel.take(cols))
                val priceStr = Formatters.formatRupiah(shoe.posPriceRp)
                sb.appendLine(leftRight("   ${shoe.serviceName} (1x)", priceStr))
            }
        }

        sb.appendLine(divider)
        sb.appendLine(leftRight("Subtotal", Formatters.formatRupiah(order.posSubtotalRp)))
        if (order.expressFeeRp > 0L) {
            sb.appendLine(leftRight("Biaya Express", Formatters.formatRupiah(order.expressFeeRp)))
        }
        if (order.deliveryFeeRp > 0L) {
            sb.appendLine(leftRight("Antar-Jemput", Formatters.formatRupiah(order.deliveryFeeRp)))
        }
        if (order.discountRp > 0L) {
            sb.appendLine(leftRight("Diskon", "-${Formatters.formatRupiah(order.discountRp)}"))
        }
        sb.appendLine(doubleDivider)
        sb.appendLine(leftRight("TOTAL TAGIHAN", Formatters.formatRupiah(order.totalBillRp)))
        if (order.downPaymentRp > 0L && order.downPaymentRp < order.totalBillRp) {
            sb.appendLine(leftRight("Uang Muka (DP)", Formatters.formatRupiah(order.downPaymentRp)))
        }
        sb.appendLine(leftRight("Dibayar", Formatters.formatRupiah(order.amountPaidRp)))
        sb.appendLine(leftRight("Sisa Tagihan", Formatters.formatRupiah(order.outstandingBillRp)))
        sb.appendLine(leftRight("Metode", order.paymentMethod?.ifBlank { "-" } ?: "-"))
        sb.appendLine(leftRight("Status Bayar", OrderPaymentStatus.safeFrom(order.paymentStatus).labelId))
        sb.appendLine(divider)

        if (!order.notes.isNullOrBlank()) {
            sb.appendLine("Catatan:")
            wrapText(order.notes).forEach { sb.appendLine(it) }
        }
        if (settings.showDeadlineEstimate && order.deadlineMillis > 0L) {
            sb.appendLine(leftRight("Target Selesai", Formatters.formatDate(order.deadlineMillis)))
        }
        if (settings.policyNotes.isNotBlank()) {
            sb.appendLine(divider)
            wrapText(settings.policyNotes).forEach { sb.appendLine(it) }
        }
        if (settings.closingMessage.isNotBlank()) {
            sb.appendLine(divider)
            wrapText(settings.closingMessage).forEach { sb.appendLine(center(it)) }
        }
        sb.appendLine()
        return sb.toString()
    }

    fun buildTestPageText(settings: PrinterReceiptSettings): String {
        val cols = if (settings.paperWidthMm >= 80) 48 else 32
        val div = "=".repeat(cols)
        return buildString {
            appendLine(div)
            appendLine("TEST PRINT RESHOES POS")
            appendLine(div)
            appendLine("Usaha  : ${settings.businessName}")
            appendLine("Kertas : ${settings.paperWidthMm} mm ($cols kolom)")
            appendLine("Font   : ${settings.fontSizeEnum.labelId}")
            appendLine("Waktu  : ${Formatters.formatDateTime(System.currentTimeMillis())}")
            appendLine("Angka  : Rp125.000 / 100%")
            appendLine(div)
            appendLine("Printer thermal siap digunakan.")
            appendLine()
        }
    }

    /**
     * Generates a crisp thermal-width PDF (58mm or 80mm) saved under cacheDir/receipts/.
     */
    fun generateReceiptPdf(
        context: Context,
        order: Order,
        shoes: List<Shoe>,
        settings: PrinterReceiptSettings,
        cashierName: String,
        isReprint: Boolean = false
    ): File {
        val text = buildPlainTextReceipt(order, shoes, settings, cashierName, isReprint)
        val safeOrder = order.orderNumber.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val suffix = if (isReprint) "_salinan" else ""
        return renderMonospaceThermalPdf(
            context = context,
            fileName = "Kwitansi_${safeOrder}${suffix}.pdf",
            receiptText = text,
            settings = settings,
            includeLogo = settings.showLogo
        )
    }

    fun generateTestPagePdf(context: Context, settings: PrinterReceiptSettings): File {
        return renderMonospaceThermalPdf(
            context = context,
            fileName = "TestPrint_ReShoes_${System.currentTimeMillis()}.pdf",
            receiptText = buildTestPageText(settings),
            settings = settings,
            includeLogo = settings.showLogo
        )
    }

    private fun renderMonospaceThermalPdf(
        context: Context,
        fileName: String,
        receiptText: String,
        settings: PrinterReceiptSettings,
        includeLogo: Boolean
    ): File {
        // 58mm ≈ 164pt, 80mm ≈ 227pt (1 inch = 25.4mm = 72pt)
        val pageWidthPt = if (settings.paperWidthMm >= 80) 227 else 164
        val marginPt = settings.marginMm.coerceIn(2, 12) * 2.83f
        val baseFontPt = when (settings.fontSizeEnum) {
            ReceiptFontSize.SMALL -> if (settings.paperWidthMm >= 80) 6.5f else 5.8f
            ReceiptFontSize.NORMAL -> if (settings.paperWidthMm >= 80) 7.5f else 6.6f
            ReceiptFontSize.LARGE -> if (settings.paperWidthMm >= 80) 8.4f else 7.3f
        }
        val lineHeightPt = baseFontPt + settings.lineSpacingPx.coerceIn(2, 8)
        val lines = receiptText.lines()
        val decodedSilhouette = if (includeLogo) {
            runCatching {
                BitmapFactory.decodeResource(context.resources, R.drawable.ic_reshoes_receipt_silhouette)
            }.getOrNull()
        } else null

        val maxLogoWidthPt = (pageWidthPt - marginPt * 2f) * 0.68f
        val logoRenderWidthPt = if (decodedSilhouette != null && decodedSilhouette.width > 0) maxLogoWidthPt else 0f
        val logoRenderHeightPt = if (decodedSilhouette != null && decodedSilhouette.width > 0) {
            maxLogoWidthPt * (decodedSilhouette.height.toFloat() / decodedSilhouette.width.toFloat())
        } else 0f
        val logoBlockHeight = if (logoRenderHeightPt > 0f) logoRenderHeightPt + 8f else 0f

        val pageHeightPt = (marginPt * 2f + logoBlockHeight + lines.size * lineHeightPt + 24f)
            .toInt()
            .coerceAtLeast(220)

        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidthPt, pageHeightPt, 1).create()
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas
        canvas.drawColor(Color.WHITE)

        var y = marginPt
        if (decodedSilhouette != null && logoRenderWidthPt > 0f && logoRenderHeightPt > 0f) {
            try {
                val left = (pageWidthPt - logoRenderWidthPt) / 2f
                val destRect = android.graphics.RectF(left, y, left + logoRenderWidthPt, y + logoRenderHeightPt)
                val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(decodedSilhouette, null, destRect, logoPaint)
                y += logoRenderHeightPt + 8f
            } catch (_: Exception) {
                // Keep text receipt clean if silhouette fails to draw
            } finally {
                decodedSilhouette.recycle()
            }
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.MONOSPACE
            textSize = baseFontPt
        }
        y += baseFontPt
        for (line in lines) {
            canvas.drawText(line, marginPt, y, paint)
            y += lineHeightPt
        }
        doc.finishPage(page)

        val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
        val outFile = File(dir, fileName)
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()
        return outFile
    }

    /**
     * Prints a receipt using the configured method (Android Print Framework or Bluetooth ESC/POS).
     */
    suspend fun printReceipt(
        context: Context,
        order: Order,
        shoes: List<Shoe>,
        settings: PrinterReceiptSettings,
        cashierName: String,
        isReprint: Boolean = false
    ): PrintExecutionResult {
        val copies = settings.copies.coerceIn(1, 5)
        return when (settings.connectionEnum) {
            PrinterConnectionType.ANDROID_PRINT -> {
                withContext(Dispatchers.Main) {
                    runCatching {
                        val pdfFile = generateReceiptPdf(context, order, shoes, settings, cashierName, isReprint)
                        launchAndroidPrintDialog(context, pdfFile, "Kwitansi ${order.orderNumber}")
                        PrintExecutionResult(
                            success = true,
                            message = "Dialog cetak Android dibuka (${settings.paperWidthMm}mm). Status fisik printer bergantung pada layanan cetak perangkat."
                        )
                    }.getOrElse { err ->
                        PrintExecutionResult(false, "Gagal membuka dialog cetak: ${err.localizedMessage ?: "Kesalahan sistem"}")
                    }
                }
            }
            PrinterConnectionType.BLUETOOTH_ESCPOS -> {
                val plainText = buildPlainTextReceipt(order, shoes, settings, cashierName, isReprint)
                sendEscPosOverBluetooth(
                    context = context,
                    deviceAddress = settings.bluetoothDeviceAddress,
                    plainText = plainText,
                    copies = copies,
                    includeLogo = settings.showLogo,
                    paperWidthMm = settings.paperWidthMm
                )
            }
        }
    }

    suspend fun printTestPage(
        context: Context,
        settings: PrinterReceiptSettings
    ): PrintExecutionResult {
        return when (settings.connectionEnum) {
            PrinterConnectionType.ANDROID_PRINT -> {
                withContext(Dispatchers.Main) {
                    runCatching {
                        val pdfFile = generateTestPagePdf(context, settings)
                        launchAndroidPrintDialog(context, pdfFile, "Test Print ReShoes")
                        PrintExecutionResult(
                            success = true,
                            message = "Halaman uji dikirim ke layanan cetak Android (${settings.paperWidthMm}mm)."
                        )
                    }.getOrElse { err ->
                        PrintExecutionResult(false, "Gagal mencetak halaman uji: ${err.localizedMessage ?: "Kesalahan sistem"}")
                    }
                }
            }
            PrinterConnectionType.BLUETOOTH_ESCPOS -> {
                sendEscPosOverBluetooth(
                    context = context,
                    deviceAddress = settings.bluetoothDeviceAddress,
                    plainText = buildTestPageText(settings),
                    copies = 1,
                    includeLogo = settings.showLogo,
                    paperWidthMm = settings.paperWidthMm
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun sendEscPosOverBluetooth(
        context: Context,
        deviceAddress: String,
        plainText: String,
        copies: Int,
        includeLogo: Boolean,
        paperWidthMm: Int
    ): PrintExecutionResult = withContext(Dispatchers.IO) {
        if (!hasBluetoothConnectPermission(context)) {
            return@withContext PrintExecutionResult(
                false,
                "Izin BLUETOOTH_CONNECT belum diberikan. Izinkan akses Bluetooth terlebih dahulu."
            )
        }
        if (deviceAddress.isBlank()) {
            return@withContext PrintExecutionResult(
                false,
                "Printer Bluetooth belum dipilih. Pilih printer thermal yang sudah dipasangkan di Pengaturan Printer."
            )
        }
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = manager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            return@withContext PrintExecutionResult(
                false,
                "Bluetooth tidak tersedia atau sedang mati. Aktifkan Bluetooth atau beralih ke mode Android Print."
            )
        }
        return@withContext try {
            val logoRasterBytes = if (includeLogo) buildEscPosSilhouetteLogo(context, paperWidthMm) else null
            val device = adapter.getRemoteDevice(deviceAddress)
            val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            socket.use { sock ->
                sock.connect()
                val escPosPayload = buildEscPosBytes(plainText, copies, logoRasterBytes)
                sock.outputStream.write(escPosPayload)
                sock.outputStream.flush()
            }
            PrintExecutionResult(
                true,
                "Perintah ESC/POS ($copies salinan) berhasil dikirim ke printer Bluetooth."
            )
        } catch (e: Exception) {
            PrintExecutionResult(
                false,
                "Printer Bluetooth tidak merespons (${e.localizedMessage ?: "koneksi gagal"}). Pastikan printer menyala, kertas tersedia, dan sudah dipasangkan, atau gunakan mode Android Print."
            )
        }
    }

    /**
     * Converts the monochrome ReShoes receipt silhouette into standard ESC/POS raster bit-image (GS v 0) bytes.
     */
    private fun buildEscPosSilhouetteLogo(context: Context, paperWidthMm: Int): ByteArray? {
        return try {
            val raw = BitmapFactory.decodeResource(context.resources, R.drawable.ic_reshoes_receipt_silhouette)
                ?: return null
            // 58mm head = 384 dots (~240 dots for crisp centered logo), 80mm head = 576 dots (~320 dots)
            val targetW = ((if (paperWidthMm >= 80) 320 else 240) / 8) * 8
            val targetH = ((raw.height.toFloat() / raw.width.toFloat()) * targetW).toInt().coerceAtLeast(16)
            val scaled = android.graphics.Bitmap.createScaledBitmap(raw, targetW, targetH, true)
            if (scaled !== raw) raw.recycle()

            val widthBytes = targetW / 8
            val out = ByteArrayOutputStream()
            // Center alignment (ESC a 1)
            out.write(byteArrayOf(0x1B, 0x61, 0x01))
            // GS v 0 m xL xH yL yH
            out.write(
                byteArrayOf(
                    0x1D, 0x76, 0x30, 0x00,
                    (widthBytes and 0xFF).toByte(),
                    ((widthBytes shr 8) and 0xFF).toByte(),
                    (targetH and 0xFF).toByte(),
                    ((targetH shr 8) and 0xFF).toByte()
                )
            )
            for (y in 0 until targetH) {
                for (bx in 0 until widthBytes) {
                    var slice = 0
                    for (bit in 0 until 8) {
                        val px = scaled.getPixel(bx * 8 + bit, y)
                        val r = Color.red(px)
                        val g = Color.green(px)
                        val b = Color.blue(px)
                        val luma = (r * 299 + g * 587 + b * 114) / 1000
                        if (luma < 160) {
                            slice = slice or (1 shl (7 - bit))
                        }
                    }
                    out.write(slice)
                }
            }
            scaled.recycle()
            // Feed 1 line & restore left alignment (ESC a 0)
            out.write(byteArrayOf(0x0A, 0x1B, 0x61, 0x00))
            out.toByteArray()
        } catch (_: Exception) {
            null
        }
    }

    private fun buildEscPosBytes(text: String, copies: Int, logoRasterBytes: ByteArray? = null): ByteArray {
        val out = ByteArrayOutputStream()
        // ESC @ (Initialize printer)
        out.write(byteArrayOf(0x1B, 0x40))
        // Convert non-ASCII safely to ASCII-friendly text for universal ESC/POS compatibility
        val sanitized = text
            .replace("—", "-")
            .replace("–", "-")
            .replace("•", "*")
            .replace("“", "\"")
            .replace("”", "\"")
            .replace("’", "'")
        repeat(copies.coerceIn(1, 5)) {
            if (logoRasterBytes != null) {
                out.write(logoRasterBytes)
            }
            out.write(sanitized.toByteArray(Charsets.US_ASCII))
            // Feed 4 lines & partial cut (GS V 66 0)
            out.write(byteArrayOf(0x0A, 0x0A, 0x0A, 0x0A, 0x1D, 0x56, 0x42, 0x00))
        }
        return out.toByteArray()
    }

    private fun launchAndroidPrintDialog(context: Context, pdfFile: File, jobName: String) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            ?: throw IllegalStateException("Layanan PrintManager Android tidak tersedia.")
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(pdfFile.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(1)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                try {
                    FileInputStream(pdfFile).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.localizedMessage)
                }
            }
        }
        printManager.print(jobName, adapter, null)
    }

    fun shareReceiptPdf(context: Context, pdfFile: File, title: String = "Kwitansi ReShoes"): Result<Unit> = runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Bagikan / Simpan Kwitansi PDF"))
    }
}
