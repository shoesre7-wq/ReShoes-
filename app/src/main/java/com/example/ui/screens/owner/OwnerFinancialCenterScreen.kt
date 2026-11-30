package com.example.ui.screens.owner

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.FinancialPeriodFilter
import com.example.data.OpexCategoryCode
import com.example.data.OpexStatus
import com.example.data.OtherFinancialType
import com.example.domain.FinancialCalculationEngine
import com.example.domain.OwnerFinancialAnalytics
import com.example.ui.ReShoesUiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.PrimaryButton
import com.example.ui.components.ReShoesCard
import com.example.ui.components.ReShoesTopBar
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

private enum class OwnerFinanceTab(val label: String, val icon: ImageVector) {
    OVERVIEW("Overview", Icons.Outlined.Analytics),
    PNL("Laba Rugi", Icons.Outlined.AccountBalance),
    DAILY("Harian", Icons.Outlined.CalendarToday),
    OPEX("OPEX", Icons.Outlined.Payments),
    PERFORMANCE("Performa", Icons.Outlined.Insights),
    AI_ANALYSIS("Analisis AI", Icons.Outlined.AutoAwesome),
    REPORTS("Laporan PDF", Icons.Outlined.PictureAsPdf)
}

@Composable
fun OwnerFinancialCenterScreen(
    uiState: ReShoesUiState,
    onSelectPeriodFilter: (FinancialPeriodFilter, Long?, Long?) -> Unit,
    onSaveOpex: (String?, Long, OpexCategoryCode, String, String, Long, String, String, String, String?, OpexStatus, () -> Unit) -> Unit,
    onUpdateOpexStatus: (String, OpexStatus) -> Unit,
    onDeleteOpex: (String) -> Unit,
    onSaveTarget: (Long, Double, Double, Double, () -> Unit) -> Unit,
    onSaveOtherEntry: (Long, OtherFinancialType, String, String, Long, () -> Unit) -> Unit,
    onDeleteOtherEntry: (String) -> Unit,
    onLockSnapshot: () -> Unit,
    onRunAiAnalysis: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    // Strict Owner-Only RBAC Gate at UI Boundary (in addition to Repository enforcement)
    if (!uiState.isOwner) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(AppColors.Background)
        ) {
            ReShoesTopBar(
                title = "Akses Terbatas",
                subtitle = "Owner Financial Center",
                onBack = onBack
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(AppSpacing.Md),
                contentAlignment = Alignment.Center
            ) {
                EmptyStateCard(
                    title = "Khusus Owner ReShoes",
                    subtitle = "Modul Laba Rugi, OPEX, Profitabilitas Layanan, dan Laporan Keuangan hanya dapat diakses menggunakan akun PIN Owner.",
                    icon = Icons.Outlined.Lock
                )
            }
        }
        return
    }

    val analytics = remember(
        uiState.orders,
        uiState.shoes,
        uiState.earnings,
        uiState.operatingExpenses,
        uiState.otherFinancialEntries,
        uiState.qcInspections,
        uiState.ownerFinancialTarget,
        uiState.selectedFinancialFilter,
        uiState.customFinancialStartMillis,
        uiState.customFinancialEndMillis
    ) {
        uiState.computeOwnerAnalytics()
    } ?: return

    var activeTabName by rememberSaveable { mutableStateOf(OwnerFinanceTab.OVERVIEW.name) }
    val activeTab = remember(activeTabName) {
        OwnerFinanceTab.entries.firstOrNull { it.name == activeTabName } ?: OwnerFinanceTab.OVERVIEW
    }
    var showCustomRangeDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppColors.Background)
    ) {
        ReShoesTopBar(
            title = "Owner Financial Center",
            subtitle = "${analytics.window.label} • Khusus Owner",
            onBack = onBack,
            modifier = Modifier.testTag("owner_finance_back_button")
        )

        // Global Period Filter Strip
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(AppColors.SurfacePrimary)
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = AppSpacing.Md, vertical = AppSpacing.Xs),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(FinancialPeriodFilter.entries) { filter ->
                    DarkFilterChip(
                        selected = uiState.selectedFinancialFilter == filter,
                        label = filter.labelId,
                        onClick = {
                            if (filter == FinancialPeriodFilter.CUSTOM) {
                                showCustomRangeDialog = true
                            } else {
                                onSelectPeriodFilter(filter, null, null)
                            }
                        }
                    )
                }
            }

            // 7-Module Navigation Bar
            LazyRow(
                contentPadding = PaddingValues(start = AppSpacing.Md, end = AppSpacing.Md, bottom = AppSpacing.Xs),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(OwnerFinanceTab.entries) { tab ->
                    val selected = tab == activeTab
                    Surface(
                        color = if (selected) AppColors.Primary else AppColors.SurfaceSecondary,
                        shape = RoundedCornerShape(AppRadius.Lg),
                        border = BorderStroke(
                            1.dp,
                            if (selected) AppColors.PrimaryHover else AppColors.BorderDefault
                        ),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 40.dp)
                            .clip(RoundedCornerShape(AppRadius.Lg))
                            .clickable { activeTabName = tab.name }
                            .testTag("owner_tab_${tab.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = if (selected) AppColors.TextInverted else AppColors.TextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) AppColors.TextInverted else AppColors.TextPrimary,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
            HorizontalDivider(thickness = AppComponentSize.BorderHairline, color = AppColors.DividerSubtle)
        }

        // Active Sub-Module Content
        when (activeTab) {
            OwnerFinanceTab.OVERVIEW -> OwnerOverviewTab(
                analytics = analytics,
                onJumpTab = { activeTabName = it.name }
            )
            OwnerFinanceTab.PNL -> OwnerProfitLossTab(
                analytics = analytics,
                otherEntries = uiState.otherFinancialEntries,
                snapshots = uiState.financialSnapshots,
                onSaveOtherEntry = onSaveOtherEntry,
                onDeleteOtherEntry = onDeleteOtherEntry,
                onLockSnapshot = onLockSnapshot
            )
            OwnerFinanceTab.DAILY -> OwnerDailyOperationTab(analytics = analytics)
            OwnerFinanceTab.OPEX -> OwnerOpexTab(
                analytics = analytics,
                expenses = uiState.operatingExpenses,
                onSaveOpex = onSaveOpex,
                onUpdateOpexStatus = onUpdateOpexStatus,
                onDeleteOpex = onDeleteOpex
            )
            OwnerFinanceTab.PERFORMANCE -> OwnerBusinessPerformanceTab(
                analytics = analytics,
                onSaveTarget = onSaveTarget
            )
            OwnerFinanceTab.AI_ANALYSIS -> OwnerAiAnalysisTab(
                analytics = analytics,
                aiState = uiState.aiNarrativeState,
                onRunAiAnalysis = onRunAiAnalysis
            )
            OwnerFinanceTab.REPORTS -> OwnerFinancialReportsTab(
                uiState = uiState,
                analytics = analytics
            )
        }
    }

    if (showCustomRangeDialog) {
        CustomPeriodRangeDialog(
            onDismiss = { showCustomRangeDialog = false },
            onApplyDaysBack = { daysBack ->
                val end = System.currentTimeMillis()
                val start = end - ((daysBack.coerceAtLeast(1) - 1L) * 86_400_000L)
                onSelectPeriodFilter(FinancialPeriodFilter.CUSTOM, start, end)
                showCustomRangeDialog = false
            }
        )
    }
}

@Composable
private fun OwnerOverviewTab(
    analytics: OwnerFinancialAnalytics,
    onJumpTab: (OwnerFinanceTab) -> Unit
) {
    val c = analytics.current
    val t = analytics.target

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(AppSpacing.Md),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Md)
    ) {
        // Executive Hero Banner (Operating & Net Profit)
        item {
            ReShoesCard(
                containerColor = AppColors.SurfacePrimary,
                borderColor = AppColors.BorderStrong,
                contentPadding = PaddingValues(AppSpacing.Md)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "LABA OPERASIONAL (OPERATING PROFIT)",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppColors.TextSecondary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = Formatters.formatRupiah(c.operatingProfitRp),
                            style = MaterialTheme.typography.headlineLarge.tabular(),
                            color = if (c.operatingProfitRp >= 0L) AppColors.Success else AppColors.Error,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Margin: ${FinancialCalculationEngine.formatPercentOrNa(c.operatingProfitMarginPct)} • Laba Bersih: ${Formatters.formatRupiah(c.netProfitRp)}",
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = AppColors.TextSecondary
                        )
                    }
                    GrowthPill(growthPct = analytics.operatingProfitGrowthPct)
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = AppColors.DividerSubtle)
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MiniBridgeStat("Pendapatan Diakui", Formatters.formatRupiah(c.recognizedRevenueRp), AppColors.PrimaryHover)
                    MiniBridgeStat("DP Belum Diakui", Formatters.formatRupiah(c.unearnedDpRp), AppColors.Warning)
                    MiniBridgeStat("Piutang POS", Formatters.formatRupiah(c.posReceivablesRp), AppColors.Info)
                }
            }
        }

        // Data Completeness Banner (Honest Zero-Fabrication Signal)
        if (analytics.narrative.dataCompletenessNotes.isNotEmpty()) {
            item {
                Surface(
                    color = AppColors.WarningContainer,
                    shape = RoundedCornerShape(AppRadius.Card),
                    border = BorderStroke(1.dp, AppColors.Warning.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Catatan Kelengkapan Data Keuangan",
                            style = MaterialTheme.typography.labelLarge,
                            color = AppColors.Warning,
                            fontWeight = FontWeight.Bold
                        )
                        analytics.narrative.dataCompletenessNotes.forEach { note ->
                            Text(
                                text = "• $note",
                                style = MaterialTheme.typography.bodySmall,
                                color = AppColors.TextPrimary
                            )
                        }
                    }
                }
            }
        }

        // 12-Metric Executive KPI Grid
        item {
            SectionHeader(
                title = "Ringkasan KPI Keuangan",
                subtitle = "Akrual berbasis QC selesai • Pembanding: ${analytics.window.prevLabel}"
            )
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FinanceKpiCard(
                        title = "Pendapatan Diakui",
                        value = Formatters.formatRupiah(c.recognizedRevenueRp),
                        sub = "Target: ${Formatters.formatRupiah(t.targetMonthlyRevenueRp)}",
                        growthPct = analytics.revenueGrowthPct,
                        accent = AppColors.PrimaryHover,
                        modifier = Modifier.weight(1f),
                        onClick = { onJumpTab(OwnerFinanceTab.PNL) }
                    )
                    FinanceKpiCard(
                        title = "Contribution Profit",
                        value = Formatters.formatRupiah(c.contributionProfitRp),
                        sub = "Margin ${FinancialCalculationEngine.formatPercentOrNa(c.contributionMarginPct)} (Tgt ${FinancialCalculationEngine.formatPercentOrNa(t.targetContributionMarginPct)})",
                        growthPct = analytics.contributionGrowthPct,
                        accent = AppColors.Success,
                        modifier = Modifier.weight(1f),
                        onClick = { onJumpTab(OwnerFinanceTab.PNL) }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FinanceKpiCard(
                        title = "Biaya Bahan Langsung",
                        value = Formatters.formatRupiah(c.directMaterialCostRp),
                        sub = "Per pasang: ${c.materialCostPerPairRp?.let { Formatters.formatRupiah(it) } ?: "N/A"}",
                        growthPct = null,
                        accent = AppColors.Info,
                        modifier = Modifier.weight(1f)
                    )
                    FinanceKpiCard(
                        title = "Upah Teknisi (QC)",
                        value = Formatters.formatRupiah(c.approvedTechnicianWagesRp),
                        sub = "Per pasang: ${c.laborCostPerPairRp?.let { Formatters.formatRupiah(it) } ?: "N/A"}",
                        growthPct = null,
                        accent = AppColors.AccentPurple,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FinanceKpiCard(
                        title = "Total OPEX Approved",
                        value = Formatters.formatRupiah(c.totalOpexRp),
                        sub = "Rasio ${FinancialCalculationEngine.formatPercentOrNa(c.opexRatioPct)} (Maks ${FinancialCalculationEngine.formatPercentOrNa(t.maxOpexRatioPct)})",
                        growthPct = analytics.opexGrowthPct,
                        invertGrowthGood = true,
                        accent = if ((c.opexRatioPct ?: 0.0) > t.maxOpexRatioPct) AppColors.Error else AppColors.Warning,
                        modifier = Modifier.weight(1f),
                        onClick = { onJumpTab(OwnerFinanceTab.OPEX) }
                    )
                    FinanceKpiCard(
                        title = "Laba Bersih (Net)",
                        value = Formatters.formatRupiah(c.netProfitRp),
                        sub = "Margin ${FinancialCalculationEngine.formatPercentOrNa(c.netProfitMarginPct)}",
                        growthPct = analytics.netProfitGrowthPct,
                        accent = if (c.netProfitRp >= 0L) AppColors.Success else AppColors.Error,
                        modifier = Modifier.weight(1f),
                        onClick = { onJumpTab(OwnerFinanceTab.PNL) }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FinanceKpiCard(
                        title = "Order & Pasang Baru",
                        value = "${c.newOrdersCount} / ${c.newPairsCount}",
                        sub = "Selesai QC: ${c.completedPairsCount} pasang",
                        growthPct = analytics.ordersGrowthPct,
                        accent = AppColors.PrimaryHover,
                        modifier = Modifier.weight(1f),
                        onClick = { onJumpTab(OwnerFinanceTab.DAILY) }
                    )
                    FinanceKpiCard(
                        title = "Rata-rata / Pasang",
                        value = c.avgRevenuePerPairRp?.let { Formatters.formatRupiah(it) } ?: "N/A",
                        sub = "Kontribusi/psg: ${c.contributionPerPairRp?.let { Formatters.formatRupiah(it) } ?: "N/A"}",
                        growthPct = null,
                        accent = AppColors.Info,
                        modifier = Modifier.weight(1f),
                        onClick = { onJumpTab(OwnerFinanceTab.PERFORMANCE) }
                    )
                }
            }
        }

        // Visual Profit Waterfall Chart (Canvas)
        item {
            ProfitBridgeChartCard(analytics = analytics)
        }

        // Top Revenue Categories & Top OPEX Categories side-by-side / stacked
        item {
            val activeRevCats = c.revenueByCategory.filter { it.amountRp > 0L }.sortedByDescending { it.amountRp }
            ReShoesCard(contentPadding = PaddingValues(14.dp)) {
                SectionHeader(
                    title = "Pendapatan per Kategori Layanan",
                    subtitle = "Hanya order/sepatu yang sudah diakui (selesai QC)"
                )
                Spacer(Modifier.height(10.dp))
                if (activeRevCats.isEmpty()) {
                    Text(
                        text = "Belum ada pendapatan diakui pada periode ini.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextMuted
                    )
                } else {
                    val maxAmt = activeRevCats.maxOf { it.amountRp }.coerceAtLeast(1L)
                    activeRevCats.take(6).forEach { row ->
                        HorizontalMetricBar(
                            label = "${row.label} (${row.count})",
                            valueText = "${Formatters.formatRupiah(row.amountRp)} • ${FinancialCalculationEngine.formatPercentOrNa(row.shareOfRevenuePct)}",
                            fraction = (row.amountRp.toFloat() / maxAmt.toFloat()).coerceIn(0.05f, 1f),
                            barColor = AppColors.Primary
                        )
                    }
                }
            }
        }

        item {
            val activeOpexCats = c.opexByCategory.filter { it.amountRp > 0L }.sortedByDescending { it.amountRp }
            ReShoesCard(contentPadding = PaddingValues(14.dp)) {
                SectionHeader(
                    title = "Komposisi OPEX Disetujui",
                    subtitle = "10 kategori operasional terpisah dari bahan langsung"
                )
                Spacer(Modifier.height(10.dp))
                if (activeOpexCats.isEmpty()) {
                    Text(
                        text = "Belum ada OPEX disetujui pada periode ini.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextMuted
                    )
                } else {
                    val maxAmt = activeOpexCats.maxOf { it.amountRp }.coerceAtLeast(1L)
                    activeOpexCats.take(6).forEach { row ->
                        HorizontalMetricBar(
                            label = "${row.label} (${row.count})",
                            valueText = "${Formatters.formatRupiah(row.amountRp)} • ${FinancialCalculationEngine.formatPercentOrNa(row.shareOfTotalPct)}",
                            fraction = (row.amountRp.toFloat() / maxAmt.toFloat()).coerceIn(0.05f, 1f),
                            barColor = AppColors.Warning
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun FinanceKpiCard(
    title: String,
    value: String,
    sub: String,
    growthPct: Double?,
    accent: Color,
    modifier: Modifier = Modifier,
    invertGrowthGood: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val shape = RoundedCornerShape(AppRadius.Card)
    Surface(
        modifier = modifier.then(if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = AppColors.SurfacePrimary,
        border = BorderStroke(AppComponentSize.BorderHairline, AppColors.BorderDefault)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = AppColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (growthPct != null) {
                    Spacer(Modifier.width(4.dp))
                    GrowthPill(growthPct = growthPct, invertGood = invertGrowthGood)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.tabular(),
                color = accent,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = AppColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun GrowthPill(growthPct: Double?, invertGood: Boolean = false) {
    val text = FinancialCalculationEngine.formatSignedGrowthOrNa(growthPct)
    val isGood = when {
        growthPct == null -> null
        invertGood -> growthPct <= 0.0
        else -> growthPct >= 0.0
    }
    val bg = when (isGood) {
        true -> AppColors.SuccessContainer
        false -> AppColors.ErrorContainer
        null -> AppColors.SurfaceElevated
    }
    val fg = when (isGood) {
        true -> AppColors.Success
        false -> AppColors.Error
        null -> AppColors.TextMuted
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(AppRadius.Pill),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.3f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.tabular(),
            color = fg,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun MiniBridgeStat(label: String, value: String, color: Color) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = AppColors.TextMuted)
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.tabular(),
            color = color,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
internal fun HorizontalMetricBar(
    label: String,
    valueText: String,
    fraction: Float,
    barColor: Color
) {
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = AppColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = AppColors.TextSecondary,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(AppRadius.Pill))
                .background(AppColors.SurfaceElevated)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0.04f, 1f))
                    .height(7.dp)
                    .clip(RoundedCornerShape(AppRadius.Pill))
                    .background(barColor)
            )
        }
    }
}

@Composable
private fun ProfitBridgeChartCard(analytics: OwnerFinancialAnalytics) {
    val c = analytics.current
    val bars = listOf(
        Triple("Revenue", c.recognizedRevenueRp, AppColors.Primary),
        Triple("Direct Cost", c.totalDirectCostsRp, AppColors.Info),
        Triple("Contrib", c.contributionProfitRp, AppColors.Success),
        Triple("OPEX", c.totalOpexRp, AppColors.Warning),
        Triple("Op. Profit", c.operatingProfitRp, if (c.operatingProfitRp >= 0L) AppColors.Success else AppColors.Error),
        Triple("Net Profit", c.netProfitRp, if (c.netProfitRp >= 0L) AppColors.PrimaryHover else AppColors.Error)
    )
    val maxAbs = bars.maxOfOrNull { kotlin.math.abs(it.second) }?.coerceAtLeast(1L) ?: 1L

    ReShoesCard(contentPadding = PaddingValues(14.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.TrendingUp,
                contentDescription = null,
                tint = AppColors.PrimaryHover,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Struktur Laba Rugi (Profit Bridge)",
                style = MaterialTheme.typography.titleMedium,
                color = AppColors.TextPrimary
            )
        }
        Spacer(Modifier.height(12.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(124.dp)
        ) {
            val slotW = size.width / bars.size
            val barW = (slotW * 0.56f).coerceAtMost(36.dp.toPx())
            val chartH = size.height - 8.dp.toPx()
            drawLine(
                color = AppColors.DividerSubtle,
                start = Offset(0f, chartH),
                end = Offset(size.width, chartH),
                strokeWidth = 1.dp.toPx()
            )
            bars.forEachIndexed { idx, (_, amt, color) ->
                val ratio = (kotlin.math.abs(amt).toFloat() / maxAbs.toFloat()).coerceIn(0.04f, 1f)
                val h = if (amt == 0L) 3.dp.toPx() else (chartH * ratio).coerceAtLeast(6.dp.toPx())
                val x = idx * slotW + (slotW - barW) / 2f
                val y = chartH - h
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x, y),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            bars.forEach { (lbl, amt, _) ->
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = lbl,
                        style = MaterialTheme.typography.labelSmall,
                        color = AppColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = compactRupiah(amt),
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = AppColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

internal fun compactRupiah(amount: Long): String {
    val sign = if (amount < 0L) "-" else ""
    val absVal = kotlin.math.abs(amount)
    return when {
        absVal >= 1_000_000_000L -> "${sign}${String.format("%.1fM", absVal / 1_000_000_000.0)}"
        absVal >= 1_000_000L -> "${sign}${String.format("%.1fJt", absVal / 1_000_000.0)}"
        absVal >= 1_000L -> "${sign}${absVal / 1_000L}rb"
        else -> "${sign}$absVal"
    }
}

@Composable
private fun CustomPeriodRangeDialog(
    onDismiss: () -> Unit,
    onApplyDaysBack: (Int) -> Unit
) {
    var daysText by remember { mutableStateOf("14") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.ModalBackground,
        shape = RoundedCornerShape(AppRadius.Modal),
        title = { Text("Rentang Periode Kustom", style = MaterialTheme.typography.titleLarge, color = AppColors.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Pilih jumlah hari ke belakang untuk dibandingkan dengan rentang durasi yang sama sebelumnya:",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.TextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(14, 30, 60, 90).forEach { d ->
                        DarkFilterChip(
                            selected = daysText == "$d",
                            label = "${d}H",
                            onClick = { daysText = "$d" }
                        )
                    }
                }
                OutlinedTextField(
                    value = daysText,
                    onValueChange = { daysText = it.filter { ch -> ch.isDigit() }.take(3) },
                    label = { Text("Jumlah Hari (1 - 365)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            PrimaryButton(
                text = "Terapkan",
                onClick = {
                    val d = (daysText.toIntOrNull() ?: 14).coerceIn(1, 365)
                    onApplyDaysBack(d)
                }
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = AppColors.TextSecondary)
            }
        }
    )
}
