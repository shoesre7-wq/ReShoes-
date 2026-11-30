package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import com.example.data.ArchiveBatch
import com.example.data.Order
import com.example.data.Payroll
import com.example.data.QcInspection
import com.example.data.ReportType
import com.example.data.Shoe
import com.example.data.Technician
import com.example.data.TechnicianEarning
import com.example.data.WorkAssignment
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class PdfReportData(
    val reportType: ReportType,
    val periodLabel: String,
    val filterSummary: String,
    val generatedBy: String,
    val orders: List<Order>,
    val shoes: List<Shoe>,
    val assignments: List<WorkAssignment>,
    val technicians: List<Technician>,
    val qcInspections: List<QcInspection>,
    val earnings: List<TechnicianEarning>,
    val payrolls: List<Payroll>,
    val archiveBatches: List<ArchiveBatch>
)

object PdfReportGenerator {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 36f
    private const val NAVY = 0xFF142B49.toInt()
    private const val YELLOW = 0xFFF5CE45.toInt()
    private const val LIGHT_BG = 0xFFF4F6F8.toInt()
    private const val BORDER = 0xFFCBD5E1.toInt()
    private const val TEXT_DARK = 0xFF0F172A.toInt()
    private const val TEXT_MUTED = 0xFF475569.toInt()

    fun generateReportPdf(context: Context, data: PdfReportData): File {
        val doc = PdfDocument()
        val rows = buildTableRows(data)
        val headers = buildHeaders(data.reportType)
        val colWidths = buildColWidths(data.reportType)
        val summaryLines = buildSummaryLines(data)

        val rowsPerFirstPage = 16
        val rowsPerNextPage = 22
        val chunks = mutableListOf<List<List<String>>>()
        if (rows.isEmpty()) {
            chunks.add(emptyList())
        } else {
            val first = rows.take(rowsPerFirstPage)
            chunks.add(first)
            var idx = rowsPerFirstPage
            while (idx < rows.size) {
                chunks.add(rows.subList(idx, minOf(idx + rowsPerNextPage, rows.size)))
                idx += rowsPerNextPage
            }
        }

        val totalPages = chunks.size
        chunks.forEachIndexed { pageIndex, pageRows ->
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageIndex + 1).create()
            val page = doc.startPage(pageInfo)
            val canvas = page.canvas
            drawPage(
                canvas = canvas,
                data = data,
                pageNumber = pageIndex + 1,
                totalPages = totalPages,
                summaryLines = if (pageIndex == 0) summaryLines else emptyList(),
                headers = headers,
                colWidths = colWidths,
                rows = pageRows
            )
            doc.finishPage(page)
        }

        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val safeName = "ReShoes_${data.reportType.name}_${System.currentTimeMillis()}.pdf"
        val outFile = File(dir, safeName)
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()
        return outFile
    }

    fun generatePayrollSlipPdf(
        context: Context,
        payroll: Payroll,
        earnings: List<TechnicianEarning>,
        generatedBy: String
    ): File {
        val data = PdfReportData(
            reportType = ReportType.MONTHLY_PAYROLL,
            periodLabel = "Slip Payroll ${payroll.periodMonth} — ${payroll.technicianName}",
            filterSummary = "Teknisi: ${payroll.technicianName} | Status: ${payroll.status}",
            generatedBy = generatedBy,
            orders = emptyList(),
            shoes = emptyList(),
            assignments = emptyList(),
            technicians = emptyList(),
            qcInspections = emptyList(),
            earnings = earnings,
            payrolls = listOf(payroll),
            archiveBatches = emptyList()
        )
        return generateReportPdf(context, data)
    }

    fun renderPdfPagesToBitmaps(file: File, maxPages: Int = 4): List<Bitmap> {
        val bitmaps = mutableListOf<Bitmap>()
        try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val count = minOf(renderer.pageCount, maxPages)
                    for (i in 0 until count) {
                        renderer.openPage(i).use { page ->
                            val bmp = Bitmap.createBitmap(
                                page.width * 2,
                                page.height * 2,
                                Bitmap.Config.ARGB_8888
                            )
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bitmaps.add(bmp)
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
        return bitmaps
    }

    fun sharePdf(context: Context, file: File, title: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Bagikan / Simpan PDF"))
    }

    fun printPdf(context: Context, file: File, jobName: String) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(file.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                try {
                    FileInputStream(file).use { input ->
                        FileOutputStream(destination?.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.message)
                }
            }
        }
        printManager.print(jobName, adapter, PrintAttributes.Builder().build())
    }

    private fun drawPage(
        canvas: Canvas,
        data: PdfReportData,
        pageNumber: Int,
        totalPages: Int,
        summaryLines: List<Pair<String, String>>,
        headers: List<String>,
        colWidths: List<Float>,
        rows: List<List<String>>
    ) {
        val bgPaint = Paint().apply { color = Color.WHITE }
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), PAGE_HEIGHT.toFloat(), bgPaint)

        // Navy header band
        val headerPaint = Paint().apply { color = NAVY }
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 92f, headerPaint)

        // Yellow accent strip
        val yellowPaint = Paint().apply { color = YELLOW }
        canvas.drawRect(0f, 92f, PAGE_WIDTH.toFloat(), 97f, yellowPaint)

        // ReShoes badge box
        val badgePaint = Paint().apply { color = YELLOW; isAntiAlias = true }
        canvas.drawRoundRect(RectF(MARGIN, 22f, MARGIN + 44f, 66f), 8f, 8f, badgePaint)
        val badgeText = Paint().apply {
            color = NAVY
            textSize = 16f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("RS", MARGIN + 22f, 50f, badgeText)

        val titlePaint = Paint().apply {
            color = Color.WHITE
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val subtitlePaint = Paint().apply {
            color = YELLOW
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            isAntiAlias = true
        }
        val metaPaint = Paint().apply {
            color = Color.WHITE
            textSize = 8.5f
            isAntiAlias = true
            textAlign = Paint.Align.RIGHT
        }

        canvas.drawText("RE:SHOES SHOECARE", MARGIN + 56f, 36f, titlePaint)
        canvas.drawText(data.reportType.titleId.uppercase(), MARGIN + 56f, 53f, subtitlePaint)
        canvas.drawText("Periode: ${data.periodLabel}", MARGIN + 56f, 69f, Paint(titlePaint).apply {
            textSize = 9f; typeface = Typeface.DEFAULT
        })

        canvas.drawText(
            "Dibuat: ${Formatters.formatDateTimeMillis(System.currentTimeMillis())}",
            PAGE_WIDTH - MARGIN,
            38f,
            metaPaint
        )
        canvas.drawText("Oleh: ${data.generatedBy}", PAGE_WIDTH - MARGIN, 52f, metaPaint)
        canvas.drawText("Hal $pageNumber / $totalPages", PAGE_WIDTH - MARGIN, 66f, metaPaint)

        var y = 114f
        val filterPaint = Paint().apply {
            color = TEXT_MUTED
            textSize = 8.5f
            isAntiAlias = true
        }
        canvas.drawText("Filter: ${data.filterSummary}", MARGIN, y, filterPaint)
        y += 14f

        if (summaryLines.isNotEmpty()) {
            val boxHeight = ((summaryLines.size + 1) / 2) * 24f + 16f
            val boxPaint = Paint().apply { color = LIGHT_BG }
            val borderPaint = Paint().apply {
                color = BORDER
                style = Paint.Style.STROKE
                strokeWidth = 1f
            }
            val rect = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + boxHeight)
            canvas.drawRoundRect(rect, 6f, 6f, boxPaint)
            canvas.drawRoundRect(rect, 6f, 6f, borderPaint)

            val kPaint = Paint().apply { color = TEXT_MUTED; textSize = 8.5f; isAntiAlias = true }
            val vPaint = Paint().apply {
                color = NAVY
                textSize = 10f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                isAntiAlias = true
            }

            summaryLines.forEachIndexed { idx, (label, value) ->
                val col = idx % 2
                val row = idx / 2
                val xPos = MARGIN + 12f + col * ((PAGE_WIDTH - 2 * MARGIN) / 2f)
                val yPos = y + 18f + row * 24f
                canvas.drawText(label, xPos, yPos, kPaint)
                canvas.drawText(value, xPos + 118f, yPos, vPaint)
            }
            y += boxHeight + 16f
        }

        // Table Header
        val tableWidth = PAGE_WIDTH - 2 * MARGIN
        val rowHeight = 24f
        val thBg = Paint().apply { color = NAVY }
        canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + rowHeight, thBg)

        val thText = Paint().apply {
            color = Color.WHITE
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        var x = MARGIN + 6f
        headers.forEachIndexed { i, h ->
            canvas.drawText(h, x, y + 15f, thText)
            x += colWidths[i] * tableWidth
        }
        y += rowHeight

        // Table Rows
        val cellPaint = Paint().apply { color = TEXT_DARK; textSize = 8.2f; isAntiAlias = true }
        val altBg = Paint().apply { color = LIGHT_BG }
        val linePaint = Paint().apply { color = BORDER; strokeWidth = 0.6f }

        if (rows.isEmpty()) {
            canvas.drawText("Tidak ada data untuk filter dan periode yang dipilih.", MARGIN + 8f, y + 18f, cellPaint)
        } else {
            rows.forEachIndexed { idx, row ->
                if (idx % 2 == 1) {
                    canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + rowHeight, altBg)
                }
                var cx = MARGIN + 6f
                row.forEachIndexed { ci, cell ->
                    val maxChars = (colWidths[ci] * 78).toInt().coerceAtLeast(8)
                    val trimmed = if (cell.length > maxChars) cell.take(maxChars - 1) + "…" else cell
                    canvas.drawText(trimmed, cx, y + 15f, cellPaint)
                    cx += colWidths[ci] * tableWidth
                }
                canvas.drawLine(MARGIN, y + rowHeight, PAGE_WIDTH - MARGIN, y + rowHeight, linePaint)
                y += rowHeight
            }
        }

        // Footer
        val footerY = PAGE_HEIGHT - 24f
        canvas.drawLine(MARGIN, footerY - 12f, PAGE_WIDTH - MARGIN, footerY - 12f, linePaint)
        val footerPaint = Paint().apply { color = TEXT_MUTED; textSize = 8f; isAntiAlias = true }
        canvas.drawText(
            "ReShoes Technician App — Manage Work. Track Progress. Earn Transparently.",
            MARGIN,
            footerY,
            footerPaint
        )
        canvas.drawText(
            "Halaman $pageNumber dari $totalPages",
            PAGE_WIDTH - MARGIN,
            footerY,
            Paint(footerPaint).apply { textAlign = Paint.Align.RIGHT }
        )
    }

    private fun buildSummaryLines(data: PdfReportData): List<Pair<String, String>> = when (data.reportType) {
        ReportType.PRODUCTION -> listOf(
            "Total Sepatu:" to "${data.shoes.size} pasang",
            "Sepatu Selesai:" to "${data.shoes.count { it.status == "COMPLETED" }} pasang",
            "Waiting List:" to "${data.assignments.count { it.status == "WAITING" }} tahap",
            "Sedang Aktif:" to "${data.assignments.count { it.status in listOf("CLAIMED", "IN_PROGRESS", "REWORK") }} tahap"
        )
        ReportType.TECHNICIAN_PRODUCTIVITY -> listOf(
            "Total Teknisi:" to "${data.technicians.size} orang",
            "Tahap Disetujui:" to "${data.assignments.count { it.status == "APPROVED" }}",
            "Total QC Reject:" to "${data.qcInspections.count { it.result == "REJECTED" }}",
            "Total Upah:" to Formatters.formatRupiah(data.earnings.sumOf { it.amountRp })
        )
        ReportType.TECHNICIAN_EARNINGS -> listOf(
            "Total Transaksi:" to "${data.earnings.size} tahap",
            "Total Pendapatan:" to Formatters.formatRupiah(data.earnings.sumOf { it.amountRp }),
            "Sudah Dibayar:" to Formatters.formatRupiah(data.earnings.filter { it.paidStatus == "PAID" }.sumOf { it.amountRp }),
            "Belum Dibayar:" to Formatters.formatRupiah(data.earnings.filter { it.paidStatus != "PAID" }.sumOf { it.amountRp })
        )
        ReportType.MONTHLY_PAYROLL -> listOf(
            "Jumlah Slip:" to "${data.payrolls.size} teknisi",
            "Total Gross:" to Formatters.formatRupiah(data.payrolls.sumOf { it.grossEarningsRp }),
            "Total Dibayar:" to Formatters.formatRupiah(data.payrolls.sumOf { it.totalPaidRp }),
            "Outstanding:" to Formatters.formatRupiah(data.payrolls.sumOf { it.outstandingRp })
        )
        ReportType.QC_REPORT -> {
            val total = data.qcInspections.size
            val approved = data.qcInspections.count { it.result == "APPROVED" }
            val rejected = total - approved
            val rate = if (total > 0) "${(approved * 100) / total}%" else "0%"
            listOf(
                "Total Inspeksi:" to "$total",
                "Approved:" to "$approved ($rate)",
                "Rejected/Rework:" to "$rejected",
                "Pending QC:" to "${data.assignments.count { it.status == "PENDING_QC" }}"
            )
        }
        ReportType.ORDER_HISTORY -> listOf(
            "Total Order:" to "${data.orders.size}",
            "Total Sepatu:" to "${data.shoes.size}",
            "Order Selesai:" to "${data.orders.count { it.status == "COMPLETED" }}",
            "Diarsipkan:" to "${data.orders.count { it.archived }}"
        )
        ReportType.ARCHIVE_REPORT -> listOf(
            "Total Batch:" to "${data.archiveBatches.size}",
            "Order Diarsip:" to "${data.archiveBatches.sumOf { it.orderCount }}",
            "Total Earnings:" to Formatters.formatRupiah(data.archiveBatches.sumOf { it.totalEarningsRp }),
            "Total Dibayar:" to Formatters.formatRupiah(data.archiveBatches.sumOf { it.totalPaidRp })
        )
    }

    private fun buildHeaders(type: ReportType): List<String> = when (type) {
        ReportType.PRODUCTION -> listOf("Kode Sepatu", "Layanan", "Tahap", "Teknisi", "Status")
        ReportType.TECHNICIAN_PRODUCTIVITY -> listOf("Teknisi", "Approved", "Rework", "QC Pass", "Total Upah")
        ReportType.TECHNICIAN_EARNINGS -> listOf("Kode Sepatu", "Teknisi", "Layanan / Tahap", "Status", "Nominal")
        ReportType.MONTHLY_PAYROLL -> listOf("Teknisi", "Gross", "Adjust", "Dibayar", "Outstanding")
        ReportType.QC_REPORT -> listOf("Kode Sepatu", "Tahap", "Teknisi", "Hasil", "Catatan QC")
        ReportType.ORDER_HISTORY -> listOf("Order", "Kode Sepatu", "Pelanggan", "Layanan", "Status")
        ReportType.ARCHIVE_REPORT -> listOf("Periode", "Order/Sepatu", "Earnings", "Status", "Hash")
    }

    private fun buildColWidths(type: ReportType): List<Float> = when (type) {
        ReportType.PRODUCTION -> listOf(0.20f, 0.20f, 0.20f, 0.22f, 0.18f)
        ReportType.TECHNICIAN_PRODUCTIVITY -> listOf(0.28f, 0.16f, 0.14f, 0.16f, 0.26f)
        ReportType.TECHNICIAN_EARNINGS -> listOf(0.19f, 0.21f, 0.28f, 0.14f, 0.18f)
        ReportType.MONTHLY_PAYROLL -> listOf(0.24f, 0.19f, 0.18f, 0.19f, 0.20f)
        ReportType.QC_REPORT -> listOf(0.18f, 0.18f, 0.18f, 0.14f, 0.32f)
        ReportType.ORDER_HISTORY -> listOf(0.16f, 0.20f, 0.24f, 0.22f, 0.18f)
        ReportType.ARCHIVE_REPORT -> listOf(0.22f, 0.18f, 0.22f, 0.20f, 0.18f)
    }

    private fun buildTableRows(data: PdfReportData): List<List<String>> = when (data.reportType) {
        ReportType.PRODUCTION -> data.assignments.map {
            listOf(
                it.shoeCode,
                it.serviceName,
                it.stageName,
                it.technicianName ?: "-",
                it.status
            )
        }
        ReportType.TECHNICIAN_PRODUCTIVITY -> data.technicians.map { tech ->
            val techAsg = data.assignments.filter { it.technicianId == tech.id }
            val approved = techAsg.count { it.status == "APPROVED" }
            val rework = techAsg.sumOf { it.reworkCount }
            val qcAll = data.qcInspections.filter { it.technicianId == tech.id }
            val qcPass = if (qcAll.isNotEmpty()) "${(qcAll.count { it.result == "APPROVED" } * 100) / qcAll.size}%" else "-"
            val totalUpah = data.earnings.filter { it.technicianId == tech.id }.sumOf { it.amountRp }
            listOf(tech.name, "$approved", "$rework", qcPass, Formatters.formatRupiah(totalUpah))
        }
        ReportType.TECHNICIAN_EARNINGS -> data.earnings.map {
            listOf(
                it.shoeCode,
                it.technicianName,
                "${it.serviceName} - ${it.stageName}",
                it.paidStatus,
                Formatters.formatRupiah(it.amountRp)
            )
        }
        ReportType.MONTHLY_PAYROLL -> data.payrolls.map {
            listOf(
                it.technicianName,
                Formatters.formatRupiah(it.grossEarningsRp),
                Formatters.formatRupiah(it.adjustmentTotalRp),
                Formatters.formatRupiah(it.totalPaidRp),
                Formatters.formatRupiah(it.outstandingRp)
            )
        }
        ReportType.QC_REPORT -> data.qcInspections.map {
            listOf(
                it.shoeCode,
                it.stageName,
                it.technicianName,
                it.result,
                it.rejectionReason ?: it.notes ?: "-"
            )
        }
        ReportType.ORDER_HISTORY -> data.shoes.map {
            listOf(
                it.orderNumber,
                it.shoeCode,
                it.customerName,
                it.serviceName,
                it.status
            )
        }
        ReportType.ARCHIVE_REPORT -> data.archiveBatches.map {
            listOf(
                it.periodLabel,
                "${it.orderCount} / ${it.shoeCount}",
                Formatters.formatRupiah(it.totalEarningsRp),
                it.status,
                it.integrityHash.take(10)
            )
        }
    }
}
