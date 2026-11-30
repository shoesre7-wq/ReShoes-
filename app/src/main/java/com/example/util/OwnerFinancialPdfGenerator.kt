package com.example.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.data.AppRole
import com.example.data.OperatingExpense
import com.example.data.OwnerFinancialReportType
import com.example.data.PinAccount
import com.example.domain.FinancialCalculationEngine
import com.example.domain.OwnerFinancialAnalytics
import java.io.File
import java.io.FileOutputStream

/**
 * Strictly Owner-Only PDF Generator for the 7 Owner Financial Intelligence Reports.
 */
object OwnerFinancialPdfGenerator {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 36f
    private const val NAVY = 0xFF0F172A.toInt()
    private const val ACCENT_BLUE = 0xFF2563EB.toInt()
    private const val GREEN = 0xFF10B981.toInt()
    private const val RED = 0xFFEF4444.toInt()
    private const val LIGHT_BG = 0xFFF8FAFC.toInt()
    private const val BORDER = 0xFFCBD5E1.toInt()
    private const val TEXT_DARK = 0xFF0F172A.toInt()
    private const val TEXT_MUTED = 0xFF475569.toInt()

    fun generateOwnerReportPdf(
        context: Context,
        actor: PinAccount?,
        reportType: OwnerFinancialReportType,
        analytics: OwnerFinancialAnalytics,
        operatingExpenses: List<OperatingExpense>,
        aiNarrativeOverride: String? = null
    ): File {
        if (actor == null || actor.appRole != AppRole.OWNER) {
            throw SecurityException("Akses ditolak: Laporan Keuangan Owner hanya dapat diekspor oleh Owner.")
        }

        val doc = PdfDocument()
        val kpis = buildKpiPairs(reportType, analytics)
        val headers = buildHeaders(reportType)
        val widths = buildWidths(reportType)
        val rows = buildRows(reportType, analytics, operatingExpenses)
        val chartBars = buildVisualBars(reportType, analytics)
        val narrativeBlock = buildNarrativeBlock(reportType, analytics, aiNarrativeOverride)

        // Page 1: Executive Header + KPIs + Visual Bar Breakdown + Table Start
        val firstPageRows = rows.take(12)
        val remainingRows = rows.drop(12)
        val extraChunks = remainingRows.chunked(22)
        val needsNarrativePage = narrativeBlock.isNotBlank()
        val totalPages = 1 + extraChunks.size + if (needsNarrativePage) 1 else 0

        var pageNum = 1
        // Draw Page 1
        run {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create())
            drawExecutivePage(
                canvas = page.canvas,
                reportType = reportType,
                analytics = analytics,
                ownerName = actor.displayName,
                pageNum = pageNum,
                totalPages = totalPages,
                kpis = kpis,
                chartBars = chartBars,
                headers = headers,
                colWidths = widths,
                rows = firstPageRows
            )
            doc.finishPage(page)
        }

        // Draw Table Continuation Pages
        extraChunks.forEach { chunk ->
            pageNum++
            val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create())
            drawExecutivePage(
                canvas = page.canvas,
                reportType = reportType,
                analytics = analytics,
                ownerName = actor.displayName,
                pageNum = pageNum,
                totalPages = totalPages,
                kpis = emptyList(),
                chartBars = emptyList(),
                headers = headers,
                colWidths = widths,
                rows = chunk
            )
            doc.finishPage(page)
        }

        // Draw Narrative & Strategic Recommendations Page
        if (needsNarrativePage) {
            pageNum++
            val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create())
            drawNarrativePage(
                canvas = page.canvas,
                reportType = reportType,
                analytics = analytics,
                ownerName = actor.displayName,
                pageNum = pageNum,
                totalPages = totalPages,
                narrativeText = narrativeBlock
            )
            doc.finishPage(page)
        }

        val dir = File(context.cacheDir, "owner_reports").apply { mkdirs() }
        val file = File(dir, "ReShoes_Owner_${reportType.name}_${System.currentTimeMillis()}.pdf")
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    private fun drawHeader(
        canvas: Canvas,
        reportType: OwnerFinancialReportType,
        analytics: OwnerFinancialAnalytics,
        ownerName: String,
        pageNum: Int,
        totalPages: Int
    ): Float {
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), PAGE_HEIGHT.toFloat(), Paint().apply { color = Color.WHITE })
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 88f, Paint().apply { color = NAVY })
        canvas.drawRect(0f, 88f, PAGE_WIDTH.toFloat(), 92f, Paint().apply { color = ACCENT_BLUE })

        val badgePaint = Paint().apply { color = ACCENT_BLUE; isAntiAlias = true }
        canvas.drawRoundRect(RectF(MARGIN, 20f, MARGIN + 40f, 60f), 8f, 8f, badgePaint)
        canvas.drawText(
            "RS",
            MARGIN + 20f,
            46f,
            Paint().apply {
                color = Color.WHITE
                textSize = 15f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
                isAntiAlias = true
            }
        )

        canvas.drawText(
            "RE:SHOES • OWNER FINANCIAL CENTER",
            MARGIN + 52f,
            34f,
            Paint().apply {
                color = Color.WHITE
                textSize = 13f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                isAntiAlias = true
            }
        )
        canvas.drawText(
            reportType.titleId.uppercase(),
            MARGIN + 52f,
            51f,
            Paint().apply {
                color = 0xFF93C5FD.toInt()
                textSize = 9.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                isAntiAlias = true
            }
        )
        canvas.drawText(
            "Periode: ${analytics.window.label} | Pembanding: ${analytics.window.prevLabel}",
            MARGIN + 52f,
            67f,
            Paint().apply { color = Color.WHITE; textSize = 8.5f; isAntiAlias = true }
        )

        val metaPaint = Paint().apply {
            color = Color.WHITE
            textSize = 8f
            textAlign = Paint.Align.RIGHT
            isAntiAlias = true
        }
        canvas.drawText("RAHASIA — KHUSUS OWNER", PAGE_WIDTH - MARGIN, 32f, metaPaint)
        canvas.drawText("Dibuat: ${Formatters.formatDateTimeMillis(System.currentTimeMillis())}", PAGE_WIDTH - MARGIN, 46f, metaPaint)
        canvas.drawText("Owner: $ownerName • Hal $pageNum/$totalPages", PAGE_WIDTH - MARGIN, 60f, metaPaint)
        return 108f
    }

    private fun drawFooter(canvas: Canvas, pageNum: Int, totalPages: Int) {
        val footerY = PAGE_HEIGHT - 22f
        val linePaint = Paint().apply { color = BORDER; strokeWidth = 0.7f }
        canvas.drawLine(MARGIN, footerY - 12f, PAGE_WIDTH - MARGIN, footerY - 12f, linePaint)
        val fp = Paint().apply { color = TEXT_MUTED; textSize = 7.8f; isAntiAlias = true }
        canvas.drawText("ReShoes Owner Financial Intelligence • Single Source of Truth (Accrual Basis)", MARGIN, footerY, fp)
        canvas.drawText(
            "Halaman $pageNum dari $totalPages",
            PAGE_WIDTH - MARGIN,
            footerY,
            Paint(fp).apply { textAlign = Paint.Align.RIGHT }
        )
    }

    private fun drawExecutivePage(
        canvas: Canvas,
        reportType: OwnerFinancialReportType,
        analytics: OwnerFinancialAnalytics,
        ownerName: String,
        pageNum: Int,
        totalPages: Int,
        kpis: List<Pair<String, String>>,
        chartBars: List<Pair<String, Long>>,
        headers: List<String>,
        colWidths: List<Float>,
        rows: List<List<String>>
    ) {
        var y = drawHeader(canvas, reportType, analytics, ownerName, pageNum, totalPages)

        if (kpis.isNotEmpty()) {
            val boxH = ((kpis.size + 1) / 2) * 22f + 16f
            val rect = RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + boxH)
            canvas.drawRoundRect(rect, 6f, 6f, Paint().apply { color = LIGHT_BG })
            canvas.drawRoundRect(rect, 6f, 6f, Paint().apply { color = BORDER; style = Paint.Style.STROKE; strokeWidth = 1f })

            val kPaint = Paint().apply { color = TEXT_MUTED; textSize = 8.2f; isAntiAlias = true }
            val vPaint = Paint().apply {
                color = NAVY
                textSize = 9.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                isAntiAlias = true
            }
            kpis.forEachIndexed { idx, (label, value) ->
                val col = idx % 2
                val row = idx / 2
                val x = MARGIN + 10f + col * ((PAGE_WIDTH - 2 * MARGIN) / 2f)
                val py = y + 17f + row * 22f
                canvas.drawText(label, x, py, kPaint)
                canvas.drawText(value, x + 122f, py, vPaint)
            }
            y += boxH + 12f
        }

        if (chartBars.isNotEmpty()) {
            val maxVal = chartBars.maxOfOrNull { kotlin.math.abs(it.second) }?.coerceAtLeast(1L) ?: 1L
            val labelPaint = Paint().apply { color = TEXT_DARK; textSize = 8f; isAntiAlias = true }
            val valPaint = Paint().apply {
                color = TEXT_MUTED
                textSize = 8f
                textAlign = Paint.Align.RIGHT
                isAntiAlias = true
            }
            canvas.drawText(
                "RINGKASAN VISUAL",
                MARGIN,
                y + 4f,
                Paint().apply {
                    color = NAVY
                    textSize = 8.5f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    isAntiAlias = true
                }
            )
            y += 12f
            val barTrackX = MARGIN + 125f
            val barTrackW = (PAGE_WIDTH - 2 * MARGIN) - 215f
            chartBars.take(5).forEach { (lbl, amt) ->
                val ratio = (kotlin.math.abs(amt).toFloat() / maxVal.toFloat()).coerceIn(0.02f, 1f)
                canvas.drawText(lbl.take(24), MARGIN, y + 9f, labelPaint)
                canvas.drawRoundRect(
                    RectF(barTrackX, y + 1f, barTrackX + barTrackW, y + 11f),
                    3f,
                    3f,
                    Paint().apply { color = 0xFFE2E8F0.toInt() }
                )
                val barColor = if (amt < 0L) RED else if (lbl.contains("Laba", true)) GREEN else ACCENT_BLUE
                canvas.drawRoundRect(
                    RectF(barTrackX, y + 1f, barTrackX + (barTrackW * ratio), y + 11f),
                    3f,
                    3f,
                    Paint().apply { color = barColor }
                )
                canvas.drawText(Formatters.formatRupiah(amt), PAGE_WIDTH - MARGIN, y + 9f, valPaint)
                y += 16f
            }
            y += 8f
        }

        // Table
        val tableW = PAGE_WIDTH - 2 * MARGIN
        val rowH = 22f
        canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + rowH, Paint().apply { color = NAVY })
        val thPaint = Paint().apply {
            color = Color.WHITE
            textSize = 8.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        var tx = MARGIN + 6f
        headers.forEachIndexed { idx, h ->
            canvas.drawText(h, tx, y + 14f, thPaint)
            tx += colWidths[idx] * tableW
        }
        y += rowH

        val cellPaint = Paint().apply { color = TEXT_DARK; textSize = 8f; isAntiAlias = true }
        val altPaint = Paint().apply { color = LIGHT_BG }
        val linePaint = Paint().apply { color = BORDER; strokeWidth = 0.6f }

        if (rows.isEmpty()) {
            canvas.drawText("Tidak ada data transaksi pada periode yang dipilih.", MARGIN + 6f, y + 16f, cellPaint)
        } else {
            rows.forEachIndexed { rIdx, row ->
                if (y + rowH > PAGE_HEIGHT - 42f) return@forEachIndexed
                if (rIdx % 2 == 1) canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + rowH, altPaint)
                var cx = MARGIN + 6f
                row.forEachIndexed { cIdx, cell ->
                    val maxCh = (colWidths[cIdx] * 78).toInt().coerceAtLeast(8)
                    val text = if (cell.length > maxCh) cell.take(maxCh - 1) + "…" else cell
                    canvas.drawText(text, cx, y + 14f, cellPaint)
                    cx += colWidths[cIdx] * tableW
                }
                canvas.drawLine(MARGIN, y + rowH, PAGE_WIDTH - MARGIN, y + rowH, linePaint)
                y += rowH
            }
        }

        drawFooter(canvas, pageNum, totalPages)
    }

    private fun drawNarrativePage(
        canvas: Canvas,
        reportType: OwnerFinancialReportType,
        analytics: OwnerFinancialAnalytics,
        ownerName: String,
        pageNum: Int,
        totalPages: Int,
        narrativeText: String
    ) {
        var y = drawHeader(canvas, reportType, analytics, ownerName, pageNum, totalPages)
        val headingPaint = Paint().apply {
            color = NAVY
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val bodyPaint = Paint().apply {
            color = TEXT_DARK
            textSize = 8.8f
            isAntiAlias = true
        }
        canvas.drawText("ANALISIS NARATIF & REKOMENDASI STRATEGIS OWNER", MARGIN, y + 4f, headingPaint)
        y += 18f

        val maxLineChars = 92
        narrativeText.lines().forEach { rawLine ->
            val words = rawLine.split(" ")
            var line = ""
            words.forEach { w ->
                val next = if (line.isEmpty()) w else "$line $w"
                if (next.length > maxLineChars) {
                    if (y < PAGE_HEIGHT - 44f) {
                        canvas.drawText(line, MARGIN, y, bodyPaint)
                        y += 13f
                    }
                    line = w
                } else {
                    line = next
                }
            }
            if (line.isNotEmpty() && y < PAGE_HEIGHT - 44f) {
                canvas.drawText(line, MARGIN, y, bodyPaint)
                y += 13f
            } else if (rawLine.isBlank()) {
                y += 6f
            }
        }
        drawFooter(canvas, pageNum, totalPages)
    }

    private fun buildKpiPairs(
        type: OwnerFinancialReportType,
        a: OwnerFinancialAnalytics
    ): List<Pair<String, String>> {
        val c = a.current
        return when (type) {
            OwnerFinancialReportType.DAILY_OPERATION -> listOf(
                "Total Order Baru:" to "${a.dailyReport.totalNewOrders} order",
                "Total Pasang Baru:" to "${a.dailyReport.totalNewPairs} pasang",
                "Pendapatan Diakui:" to Formatters.formatRupiah(a.dailyReport.totalRecognizedRevenueRp),
                "Kontribusi Harian:" to Formatters.formatRupiah(a.dailyReport.totalDailyContributionRp),
                "Rata-rata/Hari:" to Formatters.formatRupiah(a.dailyReport.avgRevenuePerDayRp),
                "Hari Puncak:" to (a.dailyReport.peakDay?.dateLabel ?: "-")
            )
            OwnerFinancialReportType.OPEX_DETAIL -> listOf(
                "OPEX Disetujui:" to Formatters.formatRupiah(c.totalOpexRp),
                "OPEX Ratio:" to FinancialCalculationEngine.formatPercentOrNa(c.opexRatioPct),
                "Batas Target OPEX:" to FinancialCalculationEngine.formatPercentOrNa(a.target.maxOpexRatioPct),
                "OPEX Draft:" to Formatters.formatRupiah(c.draftOpexRp),
                "Pendapatan Diakui:" to Formatters.formatRupiah(c.recognizedRevenueRp),
                "Laba Operasional:" to Formatters.formatRupiah(c.operatingProfitRp)
            )
            else -> listOf(
                "Pendapatan Diakui:" to Formatters.formatRupiah(c.recognizedRevenueRp),
                "Contribution Profit:" to "${Formatters.formatRupiah(c.contributionProfitRp)} (${FinancialCalculationEngine.formatPercentOrNa(c.contributionMarginPct)})",
                "Total OPEX:" to "${Formatters.formatRupiah(c.totalOpexRp)} (${FinancialCalculationEngine.formatPercentOrNa(c.opexRatioPct)})",
                "Operating Profit:" to "${Formatters.formatRupiah(c.operatingProfitRp)} (${FinancialCalculationEngine.formatPercentOrNa(c.operatingProfitMarginPct)})",
                "Laba Bersih:" to Formatters.formatRupiah(c.netProfitRp),
                "DP Belum Diakui:" to Formatters.formatRupiah(c.unearnedDpRp)
            )
        }
    }

    private fun buildVisualBars(
        type: OwnerFinancialReportType,
        a: OwnerFinancialAnalytics
    ): List<Pair<String, Long>> {
        val c = a.current
        return when (type) {
            OwnerFinancialReportType.OPEX_DETAIL ->
                c.opexByCategory.filter { it.amountRp > 0L }.sortedByDescending { it.amountRp }.take(5).map { it.label to it.amountRp }
            OwnerFinancialReportType.SERVICE_PROFITABILITY ->
                a.serviceProfitability.take(5).map { it.serviceName to it.contributionProfitRp }
            else -> listOf(
                "Pendapatan Diakui" to c.recognizedRevenueRp,
                "Biaya Bahan + Upah" to c.totalDirectCostsRp,
                "Contribution Profit" to c.contributionProfitRp,
                "Total OPEX" to c.totalOpexRp,
                "Laba Operasional" to c.operatingProfitRp
            )
        }
    }

    private fun buildHeaders(type: OwnerFinancialReportType): List<String> = when (type) {
        OwnerFinancialReportType.DAILY_OPERATION -> listOf("Tanggal", "Order", "Pasang", "Pendapatan", "Kontribusi")
        OwnerFinancialReportType.OPEX_DETAIL -> listOf("Tanggal", "Kategori", "Judul", "Status", "Nominal")
        OwnerFinancialReportType.SERVICE_PROFITABILITY -> listOf("Layanan", "Pasang", "Pendapatan", "Kontribusi", "Margin")
        OwnerFinancialReportType.FINANCIAL_PERFORMANCE -> listOf("Metrik Kinerja", "Aktual", "Target/Prev", "Selisih", "Status")
        else -> listOf("Komponen Laba Rugi", "Periode Ini", "Sebelumnya", "Selisih", "Growth")
    }

    private fun buildWidths(type: OwnerFinancialReportType): List<Float> = when (type) {
        OwnerFinancialReportType.DAILY_OPERATION -> listOf(0.22f, 0.12f, 0.12f, 0.27f, 0.27f)
        OwnerFinancialReportType.OPEX_DETAIL -> listOf(0.16f, 0.22f, 0.28f, 0.14f, 0.20f)
        OwnerFinancialReportType.SERVICE_PROFITABILITY -> listOf(0.30f, 0.11f, 0.22f, 0.22f, 0.15f)
        else -> listOf(0.32f, 0.19f, 0.19f, 0.17f, 0.13f)
    }

    private fun buildRows(
        type: OwnerFinancialReportType,
        a: OwnerFinancialAnalytics,
        expenses: List<OperatingExpense>
    ): List<List<String>> {
        val c = a.current
        val p = a.previous
        fun pnlRow(name: String, cur: Long, prev: Long): List<String> = listOf(
            name,
            Formatters.formatRupiah(cur),
            Formatters.formatRupiah(prev),
            Formatters.formatRupiah(cur - prev),
            FinancialCalculationEngine.formatSignedGrowthOrNa(FinancialCalculationEngine.safeGrowthPercent(cur, prev))
        )

        return when (type) {
            OwnerFinancialReportType.DAILY_OPERATION -> a.dailyReport.rows.map { r ->
                listOf(
                    "${r.dayNameId}, ${r.dateLabel}",
                    "${r.newOrdersCount}",
                    "${r.newPairsCount}",
                    Formatters.formatRupiah(r.recognizedRevenueRp),
                    Formatters.formatRupiah(r.dailyContributionRp)
                )
            }
            OwnerFinancialReportType.OPEX_DETAIL -> expenses
                .filter { it.expenseDateMillis in a.window.startMillis..a.window.endMillis }
                .map { e ->
                    listOf(
                        Formatters.formatDate(e.expenseDateMillis),
                        e.categoryName,
                        e.title,
                        e.opexStatus.labelId,
                        Formatters.formatRupiah(e.amountRp)
                    )
                }
            OwnerFinancialReportType.SERVICE_PROFITABILITY -> a.serviceProfitability.map { s ->
                listOf(
                    s.serviceName,
                    "${s.completedPairs}",
                    Formatters.formatRupiah(s.revenueRp),
                    Formatters.formatRupiah(s.contributionProfitRp),
                    FinancialCalculationEngine.formatPercentOrNa(s.contributionMarginPct)
                )
            }
            OwnerFinancialReportType.FINANCIAL_PERFORMANCE -> listOf(
                listOf(
                    "Pendapatan Diakui",
                    Formatters.formatRupiah(c.recognizedRevenueRp),
                    Formatters.formatRupiah(a.target.targetMonthlyRevenueRp),
                    Formatters.formatRupiah(c.recognizedRevenueRp - a.target.targetMonthlyRevenueRp),
                    if (c.recognizedRevenueRp >= a.target.targetMonthlyRevenueRp) "Tercapai" else "Di Bawah"
                ),
                listOf(
                    "Contribution Margin",
                    FinancialCalculationEngine.formatPercentOrNa(c.contributionMarginPct),
                    FinancialCalculationEngine.formatPercentOrNa(a.target.targetContributionMarginPct),
                    "-",
                    if ((c.contributionMarginPct ?: 0.0) >= a.target.targetContributionMarginPct) "Sehat" else "Pantau"
                ),
                listOf(
                    "Operating Profit Margin",
                    FinancialCalculationEngine.formatPercentOrNa(c.operatingProfitMarginPct),
                    FinancialCalculationEngine.formatPercentOrNa(a.target.targetOperatingProfitMarginPct),
                    "-",
                    if ((c.operatingProfitMarginPct ?: 0.0) >= a.target.targetOperatingProfitMarginPct) "Sehat" else "Pantau"
                ),
                listOf(
                    "OPEX Ratio",
                    FinancialCalculationEngine.formatPercentOrNa(c.opexRatioPct),
                    "<= ${FinancialCalculationEngine.formatPercentOrNa(a.target.maxOpexRatioPct)}",
                    "-",
                    if ((c.opexRatioPct ?: 0.0) <= a.target.maxOpexRatioPct) "Terkendali" else "Tinggi"
                ),
                listOf(
                    "Rata-rata Rev / Pasang",
                    c.avgRevenuePerPairRp?.let { Formatters.formatRupiah(it) } ?: "N/A",
                    p.avgRevenuePerPairRp?.let { Formatters.formatRupiah(it) } ?: "N/A",
                    "-",
                    "Unit Econ"
                )
            )
            else -> listOf(
                pnlRow("Pendapatan Jasa Diakui", c.grossServiceRevenueRp, p.grossServiceRevenueRp),
                pnlRow("Biaya Express & Antar-Jemput", c.expressFeeRevenueRp + c.deliveryFeeRevenueRp, p.expressFeeRevenueRp + p.deliveryFeeRevenueRp),
                pnlRow("Diskon / Potongan", -c.discountDeductionRp, -p.discountDeductionRp),
                pnlRow("TOTAL PENDAPATAN DIAKUI", c.recognizedRevenueRp, p.recognizedRevenueRp),
                pnlRow("Biaya Bahan Langsung", c.directMaterialCostRp, p.directMaterialCostRp),
                pnlRow("Upah Teknisi (QC Approved)", c.approvedTechnicianWagesRp, p.approvedTechnicianWagesRp),
                pnlRow("CONTRIBUTION PROFIT", c.contributionProfitRp, p.contributionProfitRp),
                pnlRow("Total OPEX (Approved)", c.totalOpexRp, p.totalOpexRp),
                pnlRow("OPERATING PROFIT", c.operatingProfitRp, p.operatingProfitRp),
                pnlRow("Pendapatan / (Beban) Lain", c.otherIncomeRp - c.otherExpenseRp, p.otherIncomeRp - p.otherExpenseRp),
                pnlRow("Pajak Penghasilan", c.taxExpenseRp, p.taxExpenseRp),
                pnlRow("LABA BERSIH (NET PROFIT)", c.netProfitRp, p.netProfitRp)
            )
        }
    }

    private fun buildNarrativeBlock(
        type: OwnerFinancialReportType,
        a: OwnerFinancialAnalytics,
        aiOverride: String?
    ): String {
        if (!aiOverride.isNullOrBlank() && type == OwnerFinancialReportType.OWNER_EXECUTIVE_SUMMARY) {
            return aiOverride
        }
        val n = a.narrative
        return buildString {
            appendLine("1. EXECUTIVE SUMMARY")
            appendLine(n.executiveSummary)
            appendLine()
            appendLine("2. FINANCIAL PERFORMANCE")
            appendLine(n.financialPerformance)
            appendLine()
            appendLine("3. OPERATIONAL PERFORMANCE")
            appendLine(n.operationalPerformance)
            appendLine()
            appendLine("4. FINANCIAL IMPACT")
            appendLine(n.financialImpact)
            appendLine()
            appendLine("5. BUSINESS RISK")
            appendLine(n.businessRisk)
            appendLine()
            appendLine("6. STRATEGIC INSIGHT")
            appendLine(n.strategicInsight)
            appendLine()
            appendLine("7. RECOMMENDED ACTIONS (Prioritas: ${n.priorityLevel.labelId})")
            n.recommendedActions.forEach { appendLine("- $it") }
            if (n.dataCompletenessNotes.isNotEmpty()) {
                appendLine()
                appendLine("CATATAN KELENGKAPAN DATA:")
                n.dataCompletenessNotes.forEach { appendLine("* $it") }
            }
        }
    }
}
