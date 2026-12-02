package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.PaidStatus
import com.example.data.PayrollStatus
import com.example.data.remote.PayrollSummaryAggregator
import com.example.data.remote.PayrollSummaryFetchState
import com.example.data.remote.PayrollSummarySortField
import com.example.data.remote.TechnicianMonthlyPayrollRow
import com.example.ui.ReShoesUiState
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.PrimaryButton
import com.example.ui.components.ReShoesCard
import com.example.ui.components.ReShoesResponsiveTable
import com.example.ui.components.ReShoesTopBar
import com.example.ui.components.ResponsiveTableCell
import com.example.ui.components.ResponsiveTableColumn
import com.example.ui.components.ResponsiveTableRowData
import com.example.ui.components.SecondaryButton
import com.example.ui.components.StatusBadge
import com.example.ui.components.TableViewMode
import com.example.ui.components.reShoesInputColors
import com.example.ui.theme.AppColors
import com.example.ui.theme.AppComponentSize
import com.example.ui.theme.AppRadius
import com.example.ui.theme.AppSpacing
import com.example.ui.theme.tabular
import com.example.util.Formatters

@Composable
fun PayrollSummaryScreen(
    uiState: ReShoesUiState,
    onSelectMonth: (String) -> Unit,
    onRefreshFromFirestore: (Boolean) -> Unit,
    onGeneratePayroll: (String) -> Unit,
    onOpenFinanceDetail: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val selectedMonth = uiState.selectedPayrollMonth
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var sortField by rememberSaveable { mutableStateOf(PayrollSummarySortField.NET_EARNINGS_DESC) }
    var onlyActiveInMonth by rememberSaveable { mutableStateOf(false) }
    var tableViewMode by rememberSaveable { mutableStateOf(TableViewMode.HORIZONTAL_TABLE) }
    var inspectedRow by remember { mutableStateOf<TechnicianMonthlyPayrollRow?>(null) }

    // Fetch fresh technician work & payroll data directly from Firestore on screen entry
    LaunchedEffect(uiState.activeMember?.uid) {
        onRefreshFromFirestore(false)
    }

    // Use real-time Room state mirrored by Firestore listeners & live refresh upserts;
    // fall back to live snapshot directly if Room mirror is still empty during initial hydration.
    val liveSnap = uiState.payrollSummaryLiveSnapshot
    val effectiveTechnicians = if (uiState.technicians.isNotEmpty()) uiState.technicians else (liveSnap?.technicians ?: emptyList())
    val effectiveAssignments = if (uiState.assignments.isNotEmpty()) uiState.assignments else (liveSnap?.assignments ?: emptyList())
    val effectiveEarnings = if (uiState.scopedEarnings.isNotEmpty()) uiState.scopedEarnings else (liveSnap?.earnings ?: emptyList())
    val effectivePayrolls = if (uiState.scopedPayrolls.isNotEmpty()) uiState.scopedPayrolls else (liveSnap?.payrolls ?: emptyList())
    val effectiveAdjustments = if (uiState.adjustments.isNotEmpty()) uiState.adjustments else (liveSnap?.adjustments ?: emptyList())

    val availableMonths = remember(effectiveEarnings, effectivePayrolls, effectiveAssignments) {
        PayrollSummaryAggregator.availablePeriodMonths(
            earnings = effectiveEarnings,
            payrolls = effectivePayrolls,
            assignments = effectiveAssignments,
            minRecentCount = 6
        )
    }

    val scopedTechId = if (uiState.isTechnician) uiState.loggedInAccount?.linkedTechnicianId else null

    val summary = remember(
        selectedMonth,
        effectiveTechnicians,
        effectiveAssignments,
        effectiveEarnings,
        effectivePayrolls,
        effectiveAdjustments,
        scopedTechId,
        searchQuery,
        sortField,
        onlyActiveInMonth
    ) {
        PayrollSummaryAggregator.buildMonthlySummary(
            periodMonth = selectedMonth,
            technicians = effectiveTechnicians,
            assignments = effectiveAssignments,
            earnings = effectiveEarnings,
            payrolls = effectivePayrolls,
            adjustments = effectiveAdjustments,
            scopedTechnicianId = scopedTechId,
            searchQuery = searchQuery,
            sortField = sortField,
            includeZeroActivityTechnicians = !onlyActiveInMonth
        )
    }

    val fetchState = uiState.payrollSummaryFetchState
    val isRefreshing = fetchState is PayrollSummaryFetchState.Loading

    val tableColumns = remember {
        listOf(
            ResponsiveTableColumn(id = "tech", header = "Teknisi", width = 148.dp, alignEnd = false),
            ResponsiveTableColumn(id = "stages", header = "Tahap Selesai", width = 94.dp, alignEnd = true),
            ResponsiveTableColumn(id = "active", header = "Aktif / Perbaikan", width = 98.dp, alignEnd = true),
            ResponsiveTableColumn(id = "gross", header = "Upah Dasar", width = 120.dp, alignEnd = true),
            ResponsiveTableColumn(id = "adj", header = "Penyesuaian", width = 112.dp, alignEnd = true),
            ResponsiveTableColumn(id = "net", header = "Total Bersih", width = 122.dp, alignEnd = true),
            ResponsiveTableColumn(id = "paid", header = "Dibayar", width = 116.dp, alignEnd = true),
            ResponsiveTableColumn(id = "outstanding", header = "Sisa Bayar", width = 116.dp, alignEnd = true),
            ResponsiveTableColumn(id = "status", header = "Status", width = 122.dp, alignEnd = false)
        )
    }

    val tableRows = remember(summary.rows) {
        summary.rows.map { row ->
            val adjPrefix = if (row.adjustmentsRp > 0L) "+" else ""
            val adjColor = when {
                row.adjustmentsRp > 0L -> AppColors.Success
                row.adjustmentsRp < 0L -> AppColors.Error
                else -> AppColors.TextSecondary
            }
            val outstandingColor = if (row.outstandingRp > 0L) AppColors.Warning else AppColors.Success
            ResponsiveTableRowData(
                key = "${row.periodMonth}_${row.technicianId}",
                item = row,
                cardTitle = row.technicianName,
                cardSubtitle = "${row.completedStagesCount} tahap selesai • ${row.approvedShoesCount} sepatu • ${row.roleTitle}",
                cardStatus = statusDisplayLabel(row.payrollStatus),
                cardHighlightLabel = "Total Bersih",
                cardHighlightValue = Formatters.formatRupiah(row.netPayableRp),
                cardHighlightColor = AppColors.DeepNavy,
                cardActionLabel = "Rincian",
                cells = listOf(
                    ResponsiveTableCell(
                        text = row.technicianName,
                        color = AppColors.TextPrimary,
                        bold = true
                    ),
                    ResponsiveTableCell(
                        text = "${row.completedStagesCount} tahap",
                        color = AppColors.TextPrimary,
                        bold = row.completedStagesCount > 0
                    ),
                    ResponsiveTableCell(
                        text = "${row.activeStagesCount} / ${row.reworkCount}",
                        color = if (row.reworkCount > 0) AppColors.Warning else AppColors.TextSecondary
                    ),
                    ResponsiveTableCell(
                        text = Formatters.formatRupiah(row.grossEarningsRp),
                        color = AppColors.TextPrimary
                    ),
                    ResponsiveTableCell(
                        text = "$adjPrefix${Formatters.formatRupiah(row.adjustmentsRp)}",
                        color = adjColor
                    ),
                    ResponsiveTableCell(
                        text = Formatters.formatRupiah(row.netPayableRp),
                        color = AppColors.DeepNavy,
                        bold = true
                    ),
                    ResponsiveTableCell(
                        text = Formatters.formatRupiah(row.paidRp),
                        color = AppColors.Success
                    ),
                    ResponsiveTableCell(
                        text = Formatters.formatRupiah(row.outstandingRp),
                        color = outstandingColor,
                        bold = row.outstandingRp > 0L
                    ),
                    ResponsiveTableCell(
                        text = statusDisplayLabel(row.payrollStatus),
                        isStatusBadge = true
                    )
                )
            )
        }
    }

    val footerCells = remember(summary.totals) {
        val t = summary.totals
        val adjPrefix = if (t.adjustmentsRp > 0L) "+" else ""
        listOf(
            ResponsiveTableCell(text = "TOTAL (${t.technicianCount} Teknisi)", bold = true),
            ResponsiveTableCell(text = "${t.completedStagesCount} tahap", bold = true),
            ResponsiveTableCell(text = "${t.activeStagesCount} / ${t.reworkCount}", bold = true),
            ResponsiveTableCell(text = Formatters.formatRupiah(t.grossEarningsRp), bold = true),
            ResponsiveTableCell(
                text = "$adjPrefix${Formatters.formatRupiah(t.adjustmentsRp)}",
                color = if (t.adjustmentsRp < 0L) AppColors.Error else AppColors.DeepNavy,
                bold = true
            ),
            ResponsiveTableCell(
                text = Formatters.formatRupiah(t.netPayableRp),
                color = AppColors.DeepNavy,
                bold = true
            ),
            ResponsiveTableCell(
                text = Formatters.formatRupiah(t.paidRp),
                color = AppColors.Success,
                bold = true
            ),
            ResponsiveTableCell(
                text = Formatters.formatRupiah(t.outstandingRp),
                color = if (t.outstandingRp > 0L) AppColors.Warning else AppColors.Success,
                bold = true
            ),
            ResponsiveTableCell(text = "-", bold = true)
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppColors.Background)
    ) {
        ReShoesTopBar(
            title = "Ringkasan Penggajian",
            subtitle = "Periode ${Formatters.formatPeriodMonthLabel(selectedMonth)} • Data cloud",
            onBack = onBack,
            trailing = {
                IconButton(
                    onClick = { onRefreshFromFirestore(true) },
                    enabled = !isRefreshing,
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = AppComponentSize.MinTouchTarget,
                            minHeight = AppComponentSize.MinTouchTarget
                        )
                        .testTag("payroll_summary_refresh_button")
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = AppColors.BrandGold,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Muat ulang ringkasan penggajian",
                            tint = AppColors.BrandGold
                        )
                    }
                }
            }
        )

        AnimatedVisibility(visible = isRefreshing) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = AppColors.BrandGold,
                trackColor = AppColors.DeepNavy
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("payroll_summary_list"),
            contentPadding = PaddingValues(AppSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Md)
        ) {
            // Firestore Sync Status Banner / Error Banner
            item {
                FirestoreSyncStatusBanner(
                    fetchState = fetchState,
                    onRetry = { onRefreshFromFirestore(true) }
                )
            }

            // Month Selector Chips
            item {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.Xs)) {
                    Text(
                        text = "Periode Bulan",
                        style = MaterialTheme.typography.labelLarge,
                        color = AppColors.TextSecondary,
                        fontWeight = FontWeight.SemiBold
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)
                    ) {
                        items(availableMonths, key = { it }) { month ->
                            val selected = month == selectedMonth
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectMonth(month) },
                                label = {
                                    Text(
                                        text = Formatters.formatPeriodMonthLabel(month),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AppColors.DeepNavy,
                                    selectedLabelColor = AppColors.BrandGold,
                                    containerColor = AppColors.SurfacePrimary,
                                    labelColor = AppColors.TextPrimary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = AppColors.BorderStrong,
                                    selectedBorderColor = AppColors.DeepNavy
                                ),
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .testTag("payroll_month_chip_$month")
                            )
                        }
                    }
                }
            }

            // 2x2 Monthly Payroll KPI Summary
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiMetricCard(
                            title = "Total Upah Bersih",
                            value = Formatters.formatRupiah(summary.totals.netPayableRp),
                            subtitle = "Dasar: ${Formatters.formatRupiah(summary.totals.grossEarningsRp)}",
                            icon = Icons.Outlined.AccountBalanceWallet,
                            accentColor = AppColors.DeepNavy,
                            modifier = Modifier.weight(1f)
                        )
                        KpiMetricCard(
                            title = "Sudah Dibayar",
                            value = Formatters.formatRupiah(summary.totals.paidRp),
                            subtitle = "${summary.totals.technicianCount} teknisi ditampilkan",
                            icon = Icons.Outlined.CheckCircle,
                            accentColor = AppColors.Success,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiMetricCard(
                            title = "Sisa Belum Dibayar",
                            value = Formatters.formatRupiah(summary.totals.outstandingRp),
                            subtitle = if (summary.totals.adjustmentsRp != 0L) {
                                "Penyesuaian: ${Formatters.formatRupiah(summary.totals.adjustmentsRp)}"
                            } else {
                                "Belum ada penyesuaian"
                            },
                            icon = Icons.Outlined.Payments,
                            accentColor = if (summary.totals.outstandingRp > 0L) AppColors.Warning else AppColors.Success,
                            modifier = Modifier.weight(1f)
                        )
                        KpiMetricCard(
                            title = "Tahapan Selesai",
                            value = "${summary.totals.completedStagesCount} Tahap",
                            subtitle = "Aktif: ${summary.totals.activeStagesCount} • Perbaikan: ${summary.totals.reworkCount}",
                            icon = Icons.Outlined.TaskAlt,
                            accentColor = AppColors.Info,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Search, Sort & Quick Filter Controls
            item {
                ReShoesCard {
                    if (uiState.isManager) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("payroll_summary_search_input"),
                            placeholder = { Text("Cari nama teknisi atau status...") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Search,
                                    contentDescription = "Cari teknisi",
                                    tint = AppColors.TextSecondary
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(AppRadius.Md),
                            colors = reShoesInputColors()
                        )
                        Spacer(Modifier.height(AppSpacing.Xs))
                    }

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(PayrollSummarySortField.entries, key = { it.name }) { option ->
                            val selected = sortField == option
                            FilterChip(
                                selected = selected,
                                onClick = { sortField = option },
                                label = { Text(option.labelId, style = MaterialTheme.typography.labelMedium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AppColors.DeepNavy,
                                    selectedLabelColor = AppColors.OnNavyPrimary,
                                    containerColor = AppColors.SurfaceSecondary,
                                    labelColor = AppColors.TextPrimary
                                ),
                                modifier = Modifier.testTag("payroll_sort_${option.name.lowercase()}")
                            )
                        }
                        if (uiState.isManager) {
                            item {
                                FilterChip(
                                    selected = onlyActiveInMonth,
                                    onClick = { onlyActiveInMonth = !onlyActiveInMonth },
                                    label = {
                                        Text(
                                            text = "Ada aktivitas",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AppColors.BrandGold,
                                        selectedLabelColor = AppColors.DeepNavy,
                                        containerColor = AppColors.SurfaceSecondary,
                                        labelColor = AppColors.TextPrimary
                                    ),
                                    modifier = Modifier.testTag("payroll_active_only_chip")
                                )
                            }
                        }
                    }

                    if (uiState.isManager) {
                        Spacer(Modifier.height(AppSpacing.Sm))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)
                        ) {
                            PrimaryButton(
                                text = "Buat Penggajian ${Formatters.formatPeriodMonthLabel(selectedMonth)}",
                                onClick = { onGeneratePayroll(selectedMonth) },
                                enabled = !uiState.isBusy && summary.totals.grossEarningsRp > 0L,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("payroll_summary_generate_button")
                            )
                            SecondaryButton(
                                text = "Kelola Bayar",
                                onClick = onOpenFinanceDetail,
                                modifier = Modifier.testTag("payroll_summary_manage_button")
                            )
                        }
                    }
                }
            }

            // Material 3 Monthly Payroll Data Table
            item {
                ReShoesResponsiveTable(
                    columns = tableColumns,
                    rows = tableRows,
                    title = "Rincian Penggajian Bulanan",
                    subtitle = "Ketuk baris teknisi untuk melihat rincian tahapan kerja & upah",
                    footerCells = footerCells,
                    footerTitle = "TOTAL",
                    emptyTitle = "Belum Ada Data Penggajian",
                    emptySubtitle = "Belum ditemukan tahapan selesai atau catatan payroll pada periode ${Formatters.formatPeriodMonthLabel(selectedMonth)}.",
                    externalMode = tableViewMode,
                    onExternalModeChange = { tableViewMode = it },
                    showModeToggle = true,
                    onRowClick = { row -> inspectedRow = row },
                    testTagPrefix = "payroll_summary_table"
                )
            }

            item { Spacer(Modifier.height(AppSpacing.Lg)) }
        }
    }

    inspectedRow?.let { row ->
        TechnicianPayrollDetailDialog(
            row = row,
            isManager = uiState.isManager,
            onDismiss = { inspectedRow = null },
            onOpenFinanceDetail = {
                inspectedRow = null
                onOpenFinanceDetail()
            }
        )
    }
}

@Composable
private fun FirestoreSyncStatusBanner(
    fetchState: PayrollSummaryFetchState,
    onRetry: () -> Unit
) {
    when (fetchState) {
        is PayrollSummaryFetchState.Error -> {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("payroll_summary_error_banner"),
                color = AppColors.ErrorContainer,
                shape = RoundedCornerShape(AppRadius.Md),
                border = BorderStroke(AppComponentSize.BorderHairline, AppColors.Error.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppSpacing.Md, vertical = AppSpacing.Sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = "Gagal memuat Firestore",
                        tint = AppColors.Error,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Sinkronisasi Firestore Gagal",
                            style = MaterialTheme.typography.labelLarge,
                            color = AppColors.Error,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = fetchState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(
                        onClick = onRetry,
                        modifier = Modifier.testTag("payroll_summary_retry_button")
                    ) {
                        Text("Coba Lagi", fontWeight = FontWeight.Bold, color = AppColors.DeepNavy)
                    }
                }
            }
        }

        is PayrollSummaryFetchState.Success -> {
            val isCache = fetchState.fromCache
            val tint = if (isCache) AppColors.Warning else AppColors.Success
            val container = if (isCache) AppColors.WarningContainer else AppColors.SuccessContainer
            val icon = if (isCache) Icons.Outlined.CloudOff else Icons.Outlined.CloudDone
            val sourceText = if (isCache) {
                "Menampilkan cache offline Firestore • ${Formatters.formatDateTime(fetchState.fetchedAtMillis)}"
            } else {
                "Tersinkron langsung dari Firestore (${fetchState.recordCount} dokumen) • ${Formatters.formatDateTime(fetchState.fetchedAtMillis)}"
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("payroll_summary_sync_banner"),
                color = container,
                shape = RoundedCornerShape(AppRadius.Md),
                border = BorderStroke(AppComponentSize.BorderHairline, tint.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppSpacing.Md, vertical = AppSpacing.Xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = "Status sinkronisasi Firestore",
                        tint = tint,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = sourceText,
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextPrimary,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        PayrollSummaryFetchState.Loading -> {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = AppColors.InfoContainer,
                shape = RoundedCornerShape(AppRadius.Md)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppSpacing.Md, vertical = AppSpacing.Xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = AppColors.DeepNavy
                    )
                    Text(
                        text = "Mengambil data pengerjaan & payroll teknisi dari Firestore...",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextPrimary
                    )
                }
            }
        }

        PayrollSummaryFetchState.Idle -> Unit
    }
}

@Composable
private fun TechnicianPayrollDetailDialog(
    row: TechnicianMonthlyPayrollRow,
    isManager: Boolean,
    onDismiss: () -> Unit,
    onOpenFinanceDetail: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.SurfacePrimary,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = row.technicianName,
                        style = MaterialTheme.typography.titleMedium,
                        color = AppColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Periode ${Formatters.formatPeriodMonthLabel(row.periodMonth)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextSecondary
                    )
                }
                Spacer(Modifier.width(AppSpacing.Xs))
                StatusBadge(
                    status = row.payrollStatus,
                    labelOverride = statusDisplayLabel(row.payrollStatus)
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
            ) {
                Surface(
                    color = AppColors.SurfaceSecondary,
                    shape = RoundedCornerShape(AppRadius.Md),
                    border = BorderStroke(AppComponentSize.BorderHairline, AppColors.DividerSubtle)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(AppSpacing.Sm),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DetailAmountRow("Tahap Selesai", "${row.completedStagesCount} tahap (${row.approvedShoesCount} sepatu)")
                        DetailAmountRow("Aktif / Perbaikan", "${row.activeStagesCount} aktif • ${row.reworkCount} perbaikan")
                        HorizontalDivider(color = AppColors.DividerSubtle)
                        DetailAmountRow("Upah Dasar", Formatters.formatRupiah(row.grossEarningsRp))
                        DetailAmountRow(
                            "Penyesuaian",
                            Formatters.formatRupiah(row.adjustmentsRp),
                            valueColor = when {
                                row.adjustmentsRp > 0L -> AppColors.Success
                                row.adjustmentsRp < 0L -> AppColors.Error
                                else -> AppColors.TextSecondary
                            }
                        )
                        DetailAmountRow(
                            "Total Bersih",
                            Formatters.formatRupiah(row.netPayableRp),
                            valueColor = AppColors.DeepNavy,
                            bold = true
                        )
                        DetailAmountRow(
                            "Sudah Dibayar",
                            Formatters.formatRupiah(row.paidRp),
                            valueColor = AppColors.Success
                        )
                        DetailAmountRow(
                            "Sisa Bayar",
                            Formatters.formatRupiah(row.outstandingRp),
                            valueColor = if (row.outstandingRp > 0L) AppColors.Warning else AppColors.Success,
                            bold = true
                        )
                    }
                }

                if (row.adjustmentsBreakdown.isNotEmpty()) {
                    Text(
                        text = "Penyesuaian (${row.adjustmentsBreakdown.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = AppColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    row.adjustmentsBreakdown.take(3).forEach { adj ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = adj.reason.ifBlank { "Penyesuaian" },
                                style = MaterialTheme.typography.bodySmall,
                                color = AppColors.TextSecondary,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = Formatters.formatRupiah(adj.amountRp),
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                fontWeight = FontWeight.SemiBold,
                                color = if (adj.amountRp < 0L) AppColors.Error else AppColors.Success
                            )
                        }
                    }
                }

                Text(
                    text = "Rincian Upah Tahapan (${row.earningsBreakdown.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = AppColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )

                if (row.earningsBreakdown.isEmpty()) {
                    Text(
                        text = "Belum ada catatan upah tahapan yang disetujui QC di bulan ini.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextMuted
                    )
                } else {
                    Box(modifier = Modifier.heightIn(max = 200.dp)) {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(row.earningsBreakdown, key = { it.id }) { earning ->
                                Surface(
                                    color = AppColors.SurfacePrimary,
                                    shape = RoundedCornerShape(AppRadius.Sm),
                                    border = BorderStroke(AppComponentSize.BorderHairline, AppColors.DividerSubtle)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = AppSpacing.Sm, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${earning.shoeCode} • ${earning.stageName}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = AppColors.TextPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${earning.serviceName} • ${Formatters.formatDate(earning.earnedAtMillis)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = AppColors.TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(Modifier.width(AppSpacing.Xs))
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = Formatters.formatRupiah(earning.amountRp),
                                                style = MaterialTheme.typography.bodySmall.tabular(),
                                                color = AppColors.DeepNavy,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = PaidStatus.safeFrom(earning.paidStatus).labelId,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (earning.paidStatus == PaidStatus.PAID.name) {
                                                    AppColors.Success
                                                } else {
                                                    AppColors.Warning
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (isManager) {
                TextButton(
                    onClick = onOpenFinanceDetail,
                    modifier = Modifier.testTag("payroll_detail_open_finance_button")
                ) {
                    Text("Kelola Penggajian", fontWeight = FontWeight.Bold, color = AppColors.DeepNavy)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup", color = AppColors.TextSecondary)
            }
        }
    )
}

@Composable
private fun DetailAmountRow(
    label: String,
    value: String,
    valueColor: Color = AppColors.TextPrimary,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = AppColors.TextSecondary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.tabular(),
            color = valueColor,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium
        )
    }
}

private fun statusDisplayLabel(rawStatus: String): String = when (rawStatus) {
    PayrollStatus.PAID.name -> "LUNAS"
    PayrollStatus.PARTIALLY_PAID.name -> "SEBAGIAN"
    PayrollStatus.APPROVED.name -> "DISETUJUI"
    PayrollStatus.REVIEWED.name -> "DITINJAU"
    PayrollStatus.DRAFT.name -> "DRAF"
    "BELUM_GENERATE" -> "BELUM DIBUAT"
    "PROSES" -> "DIPROSES"
    else -> "BELUM ADA"
}
