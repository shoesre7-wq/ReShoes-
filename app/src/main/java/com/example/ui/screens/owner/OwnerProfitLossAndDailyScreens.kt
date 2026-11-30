package com.example.ui.screens.owner

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.FinancialPeriodSnapshot
import com.example.data.OtherFinancialEntry
import com.example.data.OtherFinancialType
import com.example.domain.FinancialCalculationEngine
import com.example.domain.OwnerFinancialAnalytics
import com.example.ui.components.PrimaryButton
import com.example.ui.components.ReShoesCard
import com.example.ui.components.ReShoesResponsiveTable
import com.example.ui.components.ResponsiveTableCell
import com.example.ui.components.ResponsiveTableColumn
import com.example.ui.components.ResponsiveTableRowData
import com.example.ui.components.SecondaryButton
import com.example.ui.components.SectionHeader
import com.example.ui.components.reShoesInputColors
import com.example.ui.screens.DarkFilterChip
import com.example.ui.theme.AppColors
import com.example.ui.theme.AppComponentSize
import com.example.ui.theme.AppRadius
import com.example.ui.theme.AppSpacing
import com.example.ui.theme.tabular
import com.example.util.Formatters

@Composable
internal fun OwnerProfitLossTab(
    analytics: OwnerFinancialAnalytics,
    otherEntries: List<OtherFinancialEntry>,
    snapshots: List<FinancialPeriodSnapshot>,
    onSaveOtherEntry: (Long, OtherFinancialType, String, String, Long, () -> Unit) -> Unit,
    onDeleteOtherEntry: (String) -> Unit,
    onLockSnapshot: () -> Unit
) {
    var viewMode by remember { mutableStateOf("SUMMARY") } // SUMMARY | DETAIL | COMPARE
    var showAddOtherDialog by remember { mutableStateOf(false) }

    val c = analytics.current
    val p = analytics.previous
    val periodOtherEntries = remember(otherEntries, analytics.window) {
        otherEntries.filter { it.entryDateMillis in analytics.window.startMillis..analytics.window.endMillis }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(AppSpacing.Md),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Md)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DarkFilterChip(selected = viewMode == "SUMMARY", label = "Ringkas", onClick = { viewMode = "SUMMARY" })
                DarkFilterChip(selected = viewMode == "DETAIL", label = "Detail Kategori", onClick = { viewMode = "DETAIL" })
                DarkFilterChip(selected = viewMode == "COMPARE", label = "vs Sebelumnya", onClick = { viewMode = "COMPARE" })
            }
        }

        // Main P&L Statement Card
        item {
            ReShoesCard(contentPadding = PaddingValues(14.dp)) {
                SectionHeader(
                    title = "Laporan Laba Rugi (Profit & Loss)",
                    subtitle = "Akrual • ${analytics.window.label}"
                )
                Spacer(Modifier.height(10.dp))

                // A. Revenue
                PnlSectionLabel("A. PENDAPATAN OPERASIONAL (DIAKUI)")
                if (viewMode == "DETAIL") {
                    c.revenueByCategory.forEach { cat ->
                        if (cat.amountRp > 0L) {
                            PnlRowItem(
                                label = "  ${cat.label} (${cat.count})",
                                currentRp = cat.amountRp,
                                prevRp = p.revenueByCategory.firstOrNull { it.code == cat.code }?.amountRp ?: 0L,
                                showCompare = false
                            )
                        }
                    }
                    if (c.discountDeductionRp > 0L) {
                        PnlRowItem("  Diskon / Potongan POS", -c.discountDeductionRp, -p.discountDeductionRp, false)
                    }
                } else {
                    PnlRowItem("Pendapatan Jasa Diakui", c.grossServiceRevenueRp, p.grossServiceRevenueRp, viewMode == "COMPARE")
                    if (c.expressFeeRevenueRp > 0L || p.expressFeeRevenueRp > 0L) {
                        PnlRowItem("Biaya Express & Prioritas", c.expressFeeRevenueRp, p.expressFeeRevenueRp, viewMode == "COMPARE")
                    }
                    if (c.deliveryFeeRevenueRp > 0L || p.deliveryFeeRevenueRp > 0L) {
                        PnlRowItem("Biaya Antar-Jemput", c.deliveryFeeRevenueRp, p.deliveryFeeRevenueRp, viewMode == "COMPARE")
                    }
                    if (c.discountDeductionRp > 0L || p.discountDeductionRp > 0L) {
                        PnlRowItem("Diskon / Potongan", -c.discountDeductionRp, -p.discountDeductionRp, viewMode == "COMPARE")
                    }
                }
                PnlSubtotalRow(
                    label = "TOTAL PENDAPATAN DIAKUI",
                    currentRp = c.recognizedRevenueRp,
                    prevRp = p.recognizedRevenueRp,
                    showCompare = viewMode == "COMPARE",
                    accentColor = AppColors.PrimaryHover
                )

                Spacer(Modifier.height(8.dp))
                PnlSectionLabel("B. BIAYA LANGSUNG (COGS / DIRECT COSTS)")
                PnlRowItem("Biaya Bahan Langsung", c.directMaterialCostRp, p.directMaterialCostRp, viewMode == "COMPARE")
                PnlRowItem("Upah Teknisi (QC Approved)", c.approvedTechnicianWagesRp, p.approvedTechnicianWagesRp, viewMode == "COMPARE")
                PnlSubtotalRow(
                    label = "CONTRIBUTION PROFIT (${FinancialCalculationEngine.formatPercentOrNa(c.contributionMarginPct)})",
                    currentRp = c.contributionProfitRp,
                    prevRp = p.contributionProfitRp,
                    showCompare = viewMode == "COMPARE",
                    accentColor = AppColors.Success
                )

                Spacer(Modifier.height(8.dp))
                PnlSectionLabel("E. BIAYA OPERASIONAL (OPEX APPROVED)")
                if (viewMode == "DETAIL") {
                    c.opexByCategory.filter { it.amountRp > 0L }.forEach { cat ->
                        PnlRowItem(
                            label = "  ${cat.label} (${cat.count})",
                            currentRp = cat.amountRp,
                            prevRp = p.opexByCategory.firstOrNull { it.code == cat.code }?.amountRp ?: 0L,
                            showCompare = false
                        )
                    }
                }
                PnlRowItem(
                    label = "Total OPEX (Rasio ${FinancialCalculationEngine.formatPercentOrNa(c.opexRatioPct)})",
                    currentRp = c.totalOpexRp,
                    prevRp = p.totalOpexRp,
                    showCompare = viewMode == "COMPARE"
                )
                PnlSubtotalRow(
                    label = "OPERATING PROFIT (${FinancialCalculationEngine.formatPercentOrNa(c.operatingProfitMarginPct)})",
                    currentRp = c.operatingProfitRp,
                    prevRp = p.operatingProfitRp,
                    showCompare = viewMode == "COMPARE",
                    accentColor = if (c.operatingProfitRp >= 0L) AppColors.Success else AppColors.Error
                )

                Spacer(Modifier.height(8.dp))
                PnlSectionLabel("G–J. POS NON-OPERASIONAL & PAJAK")
                PnlRowItem("Pendapatan Lainnya", c.otherIncomeRp, p.otherIncomeRp, viewMode == "COMPARE")
                PnlRowItem("Beban Lainnya (Bank/Admin/Bunga)", c.otherExpenseRp, p.otherExpenseRp, viewMode == "COMPARE")
                PnlRowItem("Laba Sebelum Pajak (PBT)", c.profitBeforeTaxRp, p.profitBeforeTaxRp, viewMode == "COMPARE")
                PnlRowItem("Pajak Penghasilan", c.taxExpenseRp, p.taxExpenseRp, viewMode == "COMPARE")
                PnlSubtotalRow(
                    label = "LABA BERSIH (${FinancialCalculationEngine.formatPercentOrNa(c.netProfitMarginPct)})",
                    currentRp = c.netProfitRp,
                    prevRp = p.netProfitRp,
                    showCompare = viewMode == "COMPARE",
                    accentColor = if (c.netProfitRp >= 0L) AppColors.Success else AppColors.Error
                )

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SecondaryButton(
                        text = "Pos Lain / Pajak",
                        icon = Icons.Outlined.Add,
                        onClick = { showAddOtherDialog = true },
                        modifier = Modifier.weight(1f).testTag("pnl_add_other_button")
                    )
                    PrimaryButton(
                        text = "Kunci Snapshot",
                        icon = Icons.Outlined.Lock,
                        onClick = onLockSnapshot,
                        modifier = Modifier.weight(1f).testTag("pnl_lock_snapshot_button")
                    )
                }
            }
        }

        // Recorded Other Entries for this Period
        if (periodOtherEntries.isNotEmpty()) {
            item {
                ReShoesCard(contentPadding = PaddingValues(14.dp)) {
                    SectionHeader(
                        title = "Pos Non-Operasional & Pajak (${periodOtherEntries.size})",
                        subtitle = "Terpisah dari Pendapatan Jasa & OPEX"
                    )
                    Spacer(Modifier.height(8.dp))
                    periodOtherEntries.forEach { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.title, style = MaterialTheme.typography.bodyMedium, color = AppColors.TextPrimary)
                                Text(
                                    "${entry.typeEnum.labelId} • ${Formatters.formatDate(entry.entryDateMillis)}",
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = AppColors.TextMuted
                                )
                            }
                            Text(
                                Formatters.formatRupiah(entry.amountRp),
                                style = MaterialTheme.typography.labelLarge.tabular(),
                                color = if (entry.typeEnum == OtherFinancialType.OTHER_INCOME) AppColors.Success else AppColors.Error,
                                fontWeight = FontWeight.SemiBold
                            )
                            IconButton(
                                onClick = { onDeleteOtherEntry(entry.id) },
                                modifier = Modifier.size(AppComponentSize.MinTouchTarget)
                            ) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Hapus pos", tint = AppColors.TextMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // Immutable Period Close Snapshots (Preserved Forever Across Operational Resets)
        item {
            ReShoesCard(contentPadding = PaddingValues(14.dp)) {
                SectionHeader(
                    title = "Snapshot Periode Terkunci (${snapshots.size})",
                    subtitle = "Disimpan permanen — tidak ikut terhapus saat reset operasional 2 bulanan"
                )
                Spacer(Modifier.height(8.dp))
                if (snapshots.isEmpty()) {
                    Text(
                        text = "Belum ada snapshot terkunci. Tekan 'Kunci Snapshot' di atas untuk membekukan laporan Laba Rugi periode ini.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextMuted
                    )
                } else {
                    snapshots.forEach { snap ->
                        Surface(
                            color = AppColors.SurfaceSecondary,
                            shape = RoundedCornerShape(AppRadius.Lg),
                            border = BorderStroke(1.dp, AppColors.BorderDefault),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(snap.periodLabel, style = MaterialTheme.typography.labelLarge, color = AppColors.PrimaryHover, fontWeight = FontWeight.Bold)
                                    Text(Formatters.formatDateTime(snap.lockedAtMillis), style = MaterialTheme.typography.labelSmall.tabular(), color = AppColors.TextMuted)
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Rev ${Formatters.formatRupiah(snap.recognizedRevenueRp)} • Contrib ${Formatters.formatRupiah(snap.contributionProfitRp)} • OPEX ${Formatters.formatRupiah(snap.totalOpexRp)}",
                                    style = MaterialTheme.typography.bodySmall.tabular(),
                                    color = AppColors.TextSecondary
                                )
                                Text(
                                    text = "Operating Profit: ${Formatters.formatRupiah(snap.operatingProfitRp)} • Laba Bersih: ${Formatters.formatRupiah(snap.netProfitRp)}",
                                    style = MaterialTheme.typography.labelMedium.tabular(),
                                    color = if (snap.netProfitRp >= 0L) AppColors.Success else AppColors.Error,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddOtherDialog) {
        AddOtherFinancialEntryDialog(
            onDismiss = { showAddOtherDialog = false },
            onSave = { type, title, notes, amt ->
                onSaveOtherEntry(System.currentTimeMillis(), type, title, notes, amt) {
                    showAddOtherDialog = false
                }
            }
        )
    }
}

@Composable
private fun PnlSectionLabel(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        color = AppColors.PrimaryHover,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
    )
}

@Composable
private fun PnlRowItem(label: String, currentRp: Long, prevRp: Long, showCompare: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = AppColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = Formatters.formatRupiah(currentRp),
            style = MaterialTheme.typography.bodySmall.tabular(),
            color = AppColors.TextPrimary,
            fontWeight = FontWeight.Medium
        )
        if (showCompare) {
            Spacer(Modifier.width(8.dp))
            GrowthPill(growthPct = FinancialCalculationEngine.safeGrowthPercent(currentRp, prevRp))
        }
    }
}

@Composable
private fun PnlSubtotalRow(
    label: String,
    currentRp: Long,
    prevRp: Long,
    showCompare: Boolean,
    accentColor: Color
) {
    Surface(
        color = AppColors.SurfaceSecondary,
        shape = RoundedCornerShape(AppRadius.Md),
        border = BorderStroke(1.dp, AppColors.BorderDefault),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = AppColors.TextPrimary,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = Formatters.formatRupiah(currentRp),
                style = MaterialTheme.typography.labelLarge.tabular(),
                color = accentColor,
                fontWeight = FontWeight.Bold
            )
            if (showCompare) {
                Spacer(Modifier.width(8.dp))
                GrowthPill(growthPct = FinancialCalculationEngine.safeGrowthPercent(currentRp, prevRp))
            }
        }
    }
}

@Composable
private fun AddOtherFinancialEntryDialog(
    onDismiss: () -> Unit,
    onSave: (OtherFinancialType, String, String, Long) -> Unit
) {
    var selectedType by remember { mutableStateOf(OtherFinancialType.TAX_EXPENSE) }
    var title by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.ModalBackground,
        shape = RoundedCornerShape(AppRadius.Modal),
        title = { Text("Catat Pos Non-Operasional / Pajak", style = MaterialTheme.typography.titleLarge, color = AppColors.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OtherFinancialType.entries.forEach { t ->
                        DarkFilterChip(
                            selected = selectedType == t,
                            label = t.labelId,
                            onClick = { selectedType = t }
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; err = null },
                    label = { Text("Judul (cth. PPh Final UMKM 0.5%)") },
                    singleLine = true,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it.filter { c -> c.isDigit() }; err = null },
                    label = { Text("Nominal (Rp)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Catatan (Opsional)") },
                    maxLines = 2,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth()
                )
                if (err != null) {
                    Text(err!!, style = MaterialTheme.typography.bodySmall, color = AppColors.Error)
                }
            }
        },
        confirmButton = {
            PrimaryButton(
                text = "Simpan",
                onClick = {
                    val amt = amountText.toLongOrNull() ?: 0L
                    if (title.isBlank() || amt <= 0L) {
                        err = "Judul dan nominal (> Rp0) wajib diisi."
                        return@PrimaryButton
                    }
                    onSave(selectedType, title.trim(), notes.trim(), amt)
                }
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal", color = AppColors.TextSecondary) }
        }
    )
}

@Composable
internal fun OwnerDailyOperationTab(analytics: OwnerFinancialAnalytics) {
    val daily = analytics.dailyReport
    val chartRows = remember(daily.rows) { daily.rows.take(14).reversed() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(AppSpacing.Md),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Md)
    ) {
        // Daily Narrative Summary
        item {
            ReShoesCard(
                containerColor = AppColors.SurfacePrimary,
                borderColor = AppColors.BorderStrong,
                contentPadding = PaddingValues(14.dp)
            ) {
                Text(
                    text = "Ringkasan Operasional Harian",
                    style = MaterialTheme.typography.titleMedium,
                    color = AppColors.PrimaryHover,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = daily.dailyNarrative,
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.TextPrimary
                )
            }
        }

        // Daily Totals KPI Strip
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FinanceKpiCard(
                    title = "Total Order / Pasang",
                    value = "${daily.totalNewOrders} / ${daily.totalNewPairs}",
                    sub = "Rata2 ${String.format("%.1f", daily.avgOrdersPerDay)} ord/hari",
                    growthPct = null,
                    accent = AppColors.PrimaryHover,
                    modifier = Modifier.weight(1f)
                )
                FinanceKpiCard(
                    title = "Kontribusi Harian",
                    value = Formatters.formatRupiah(daily.totalDailyContributionRp),
                    sub = "Rev: ${Formatters.formatRupiah(daily.totalRecognizedRevenueRp)}",
                    growthPct = null,
                    accent = if (daily.totalDailyContributionRp >= 0L) AppColors.Success else AppColors.Error,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Mini Daily Revenue Bar Chart
        if (chartRows.isNotEmpty()) {
            item {
                val maxRev = chartRows.maxOfOrNull { it.recognizedRevenueRp }?.coerceAtLeast(1L) ?: 1L
                ReShoesCard(contentPadding = PaddingValues(14.dp)) {
                    SectionHeader(
                        title = "Tren Pendapatan Diakui Harian",
                        subtitle = "Maks 14 hari terakhir dalam periode aktif"
                    )
                    Spacer(Modifier.height(10.dp))
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(100.dp)
                    ) {
                        val slot = size.width / chartRows.size
                        val barW = (slot * 0.58f).coerceAtMost(24.dp.toPx())
                        val maxH = size.height - 4.dp.toPx()
                        chartRows.forEachIndexed { idx, r ->
                            val frac = (r.recognizedRevenueRp.toFloat() / maxRev.toFloat()).coerceIn(0f, 1f)
                            val h = if (r.recognizedRevenueRp == 0L) 2.dp.toPx() else (maxH * frac).coerceAtLeast(5.dp.toPx())
                            drawRoundRect(
                                color = if (r.dailyContributionRp >= 0L) AppColors.Primary else AppColors.Error,
                                topLeft = Offset(idx * slot + (slot - barW) / 2f, maxH - h),
                                size = Size(barW, h),
                                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(chartRows.first().dateLabel, style = MaterialTheme.typography.labelSmall.tabular(), color = AppColors.TextMuted)
                        Text(chartRows.last().dateLabel, style = MaterialTheme.typography.labelSmall.tabular(), color = AppColors.TextMuted)
                    }
                }
            }
        }

        // Responsive Daily Operations Table (Card-List View on Mobile / Horizontal Scroll Table + Toggle)
        item {
            val dailyColumns = remember {
                listOf(
                    ResponsiveTableColumn("date", "Tanggal", 96.dp),
                    ResponsiveTableColumn("orders", "Ord", 44.dp, alignEnd = true),
                    ResponsiveTableColumn("pairs", "Psg", 44.dp, alignEnd = true),
                    ResponsiveTableColumn("revenue", "Pendapatan", 104.dp, alignEnd = true),
                    ResponsiveTableColumn("material", "Bahan", 92.dp, alignEnd = true),
                    ResponsiveTableColumn("wages", "Upah QC", 92.dp, alignEnd = true),
                    ResponsiveTableColumn("contribution", "Kontribusi", 104.dp, alignEnd = true)
                )
            }
            val dailyRows = remember(daily.rows) {
                daily.rows.map { row ->
                    val contribColor = if (row.dailyContributionRp >= 0L) AppColors.Success else AppColors.Error
                    ResponsiveTableRowData(
                        key = row.dateLabel,
                        item = row,
                        cardTitle = "${row.dayNameId}, ${row.dateLabel}",
                        cardSubtitle = "${row.newOrdersCount} order • ${row.newPairsCount} pasang",
                        cardHighlightLabel = "Kontribusi",
                        cardHighlightValue = Formatters.formatRupiah(row.dailyContributionRp),
                        cardHighlightColor = contribColor,
                        cells = listOf(
                            ResponsiveTableCell("${row.dayNameId}, ${row.dateLabel}", AppColors.TextPrimary, bold = true),
                            ResponsiveTableCell("${row.newOrdersCount}", AppColors.TextSecondary),
                            ResponsiveTableCell("${row.newPairsCount}", AppColors.TextSecondary),
                            ResponsiveTableCell(Formatters.formatRupiah(row.recognizedRevenueRp), AppColors.PrimaryHover, bold = true),
                            ResponsiveTableCell(Formatters.formatRupiah(row.directMaterialCostRp), AppColors.TextSecondary),
                            ResponsiveTableCell(Formatters.formatRupiah(row.approvedWagesRp), AppColors.TextSecondary),
                            ResponsiveTableCell(Formatters.formatRupiah(row.dailyContributionRp), contribColor, bold = true)
                        )
                    )
                }
            }
            val dailyFooter = remember(daily) {
                listOf(
                    ResponsiveTableCell("TOTAL", AppColors.DeepNavy, bold = true),
                    ResponsiveTableCell("${daily.totalNewOrders}", AppColors.TextPrimary, bold = true),
                    ResponsiveTableCell("${daily.totalNewPairs}", AppColors.TextPrimary, bold = true),
                    ResponsiveTableCell(Formatters.formatRupiah(daily.totalRecognizedRevenueRp), AppColors.PrimaryHover, bold = true),
                    ResponsiveTableCell(Formatters.formatRupiah(daily.totalDirectMaterialRp), AppColors.TextPrimary, bold = true),
                    ResponsiveTableCell(Formatters.formatRupiah(daily.totalApprovedWagesRp), AppColors.TextPrimary, bold = true),
                    ResponsiveTableCell(
                        Formatters.formatRupiah(daily.totalDailyContributionRp),
                        if (daily.totalDailyContributionRp >= 0L) AppColors.Success else AppColors.Error,
                        bold = true
                    )
                )
            }

            ReShoesCard(contentPadding = PaddingValues(12.dp)) {
                ReShoesResponsiveTable(
                    columns = dailyColumns,
                    rows = dailyRows,
                    title = "Tabel Operasional Harian",
                    subtitle = "Pilih tampilan Kartu (ringkas HP) atau Tabel (geser horizontal)",
                    footerCells = dailyFooter,
                    footerTitle = "TOTAL PERIODE (${daily.rows.size} HARI)",
                    emptyTitle = "Belum Ada Data Harian",
                    emptySubtitle = "Transaksi harian dan upah QC yang disetujui akan muncul di sini.",
                    testTagPrefix = "owner_daily_table"
                )
            }
        }
    }
}
