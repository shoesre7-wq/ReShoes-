package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.AttachMoney
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.Payroll
import com.example.data.PayrollStatus
import com.example.data.TechnicianEarning
import com.example.ui.ReShoesUiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.PrimaryButton
import com.example.ui.components.ReShoesCard
import com.example.ui.components.ReShoesTopBar
import com.example.ui.components.SecondaryButton
import com.example.ui.components.StatusBadge
import com.example.ui.components.reShoesInputColors
import com.example.ui.theme.AppColors
import com.example.ui.theme.AppComponentSize
import com.example.ui.theme.AppRadius
import com.example.ui.theme.AppSpacing
import com.example.ui.theme.tabular
import com.example.util.Formatters
import com.example.util.OrderPhotoStorage
import com.example.util.PdfReportGenerator
import com.example.util.PreparedWorkPhoto

@Composable
fun FinanceScreen(
    uiState: ReShoesUiState,
    onSelectPayrollMonth: (String) -> Unit,
    onGeneratePayroll: (String) -> Unit,
    onAdvancePayrollStatus: (Payroll, PayrollStatus) -> Unit,
    onAddAdjustment: (Payroll, Long, String) -> Unit,
    onRecordPayment: (Payroll, Long, String, String, PreparedWorkPhoto?) -> Unit,
    onOpenPayrollSummary: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var activeTab by remember { mutableStateOf("EARNINGS") }
    var selectedTechFilter by remember { mutableStateOf("ALL") }
    var selectedMonthFilter by remember { mutableStateOf("ALL") }

    var adjustTarget by remember { mutableStateOf<Payroll?>(null) }
    var paymentTarget by remember { mutableStateOf<Payroll?>(null) }

    val months = remember { Formatters.recentPeriodMonths(6) }
    val scopedEarnings = uiState.scopedEarnings
    val scopedPayrolls = uiState.scopedPayrolls

    val summary = remember(scopedEarnings, selectedTechFilter) {
        uiState.computeEarningsSummary(if (selectedTechFilter == "ALL") null else selectedTechFilter)
    }

    val filteredEarnings = remember(scopedEarnings, selectedTechFilter, selectedMonthFilter) {
        scopedEarnings
            .filter { selectedTechFilter == "ALL" || it.technicianId == selectedTechFilter }
            .filter { selectedMonthFilter == "ALL" || it.periodMonth == selectedMonthFilter }
    }

    val monthPayrolls = remember(scopedPayrolls, uiState.selectedPayrollMonth) {
        scopedPayrolls.filter { it.periodMonth == uiState.selectedPayrollMonth }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppColors.Background)
    ) {
        ReShoesTopBar(
            title = if (uiState.isTechnician) "Pendapatan & Slip Saya" else "Pendapatan & Payroll",
            subtitle = "Stage-Based Piece Rate • Upah diakui setelah QC disetujui",
            trailing = {
                Surface(
                    onClick = onOpenPayrollSummary,
                    color = AppColors.BrandGold,
                    shape = RoundedCornerShape(AppRadius.Md),
                    modifier = Modifier.testTag("open_payroll_summary_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        androidx.compose.material3.Icon(
                            imageVector = Icons.Outlined.TableChart,
                            contentDescription = "Buka Tabel Ringkasan Payroll",
                            tint = AppColors.DeepNavy,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Tabel",
                            style = MaterialTheme.typography.labelMedium,
                            color = AppColors.DeepNavy,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(AppColors.SurfacePrimary)
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = AppSpacing.Md, vertical = AppSpacing.Xs),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)
            ) {
                item {
                    DarkFilterChip(
                        selected = activeTab == "EARNINGS",
                        label = "Pendapatan (${scopedEarnings.size})",
                        onClick = { activeTab = "EARNINGS" }
                    )
                }
                item {
                    DarkFilterChip(
                        selected = activeTab == "PAYROLL",
                        label = "Payroll Bulanan (${monthPayrolls.size})",
                        onClick = { activeTab = "PAYROLL" }
                    )
                }
                item {
                    DarkFilterChip(
                        selected = false,
                        label = "Ringkasan Tabel Payroll",
                        onClick = onOpenPayrollSummary
                    )
                }
            }
            HorizontalDivider(thickness = AppComponentSize.BorderHairline, color = AppColors.DividerSubtle)
        }

        if (activeTab == "EARNINGS") {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(AppSpacing.Md),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            KpiMetricCard(
                                title = "Hari Ini",
                                value = Formatters.formatRupiah(summary.todayRp),
                                icon = Icons.Outlined.AttachMoney,
                                accentColor = AppColors.Success,
                                modifier = Modifier.weight(1f)
                            )
                            KpiMetricCard(
                                title = "Minggu Ini",
                                value = Formatters.formatRupiah(summary.weekRp),
                                icon = Icons.Outlined.AccountBalanceWallet,
                                accentColor = AppColors.Info,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            KpiMetricCard(
                                title = "Bulan Ini",
                                value = Formatters.formatRupiah(summary.monthRp),
                                subtitle = "Total: ${Formatters.formatRupiah(summary.totalRp)}",
                                icon = Icons.Outlined.Receipt,
                                accentColor = AppColors.PrimaryHover,
                                modifier = Modifier.weight(1f)
                            )
                            KpiMetricCard(
                                title = "Belum Dibayar",
                                value = Formatters.formatRupiah(summary.unpaidRp),
                                subtitle = "Dibayar: ${Formatters.formatRupiah(summary.paidRp)}",
                                icon = Icons.Outlined.CheckCircle,
                                accentColor = if (summary.unpaidRp > 0) AppColors.Warning else AppColors.Success,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)) {
                        item {
                            DarkFilterChip(
                                selected = selectedMonthFilter == "ALL",
                                label = "Semua Periode",
                                onClick = { selectedMonthFilter = "ALL" }
                            )
                        }
                        items(months) { m ->
                            DarkFilterChip(
                                selected = selectedMonthFilter == m,
                                label = m,
                                onClick = { selectedMonthFilter = m }
                            )
                        }
                    }
                    if (uiState.isManager && uiState.technicians.size > 1) {
                        Spacer(Modifier.height(6.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)) {
                            item {
                                DarkFilterChip(
                                    selected = selectedTechFilter == "ALL",
                                    label = "Semua Teknisi",
                                    onClick = { selectedTechFilter = "ALL" }
                                )
                            }
                            items(uiState.technicians) { t ->
                                DarkFilterChip(
                                    selected = selectedTechFilter == t.id,
                                    label = t.name,
                                    onClick = { selectedTechFilter = t.id }
                                )
                            }
                        }
                    }
                }

                if (filteredEarnings.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "Belum Ada Transaksi Pendapatan",
                            subtitle = "Pendapatan tercatat otomatis saat tahapan pekerjaan disetujui oleh Quality Control.",
                            icon = Icons.Outlined.AccountBalanceWallet
                        )
                    }
                } else {
                    items(filteredEarnings, key = { it.id }) { earn ->
                        EarningLedgerRow(earn = earn)
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(AppSpacing.Md),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
            ) {
                item {
                    ReShoesCard(
                        containerColor = AppColors.SurfacePrimary,
                        borderColor = AppColors.BorderDefault,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Text(
                            text = "Periode Penggajian Bulanan",
                            style = MaterialTheme.typography.titleMedium,
                            color = AppColors.TextPrimary
                        )
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)) {
                            items(months) { m ->
                                DarkFilterChip(
                                    selected = uiState.selectedPayrollMonth == m,
                                    label = m,
                                    onClick = { onSelectPayrollMonth(m) }
                                )
                            }
                        }
                        if (uiState.isManager) {
                            Spacer(Modifier.height(12.dp))
                            PrimaryButton(
                                text = "Generate Payroll ${uiState.selectedPayrollMonth}",
                                icon = Icons.Outlined.AddCircleOutline,
                                onClick = { onGeneratePayroll(uiState.selectedPayrollMonth) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("generate_payroll_button")
                            )
                        }
                    }
                }

                if (monthPayrolls.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "Belum Ada Payroll ${uiState.selectedPayrollMonth}",
                            subtitle = if (uiState.isManager) "Klik tombol Generate Payroll di atas setelah ada pendapatan teknisi yang disetujui QC."
                            else "Slip payroll Anda untuk periode ini akan tampil setelah diproses oleh Admin / Owner.",
                            icon = Icons.Outlined.Receipt
                        )
                    }
                } else {
                    items(monthPayrolls, key = { it.id }) { payroll ->
                        PayrollItemCard(
                            payroll = payroll,
                            isOwner = uiState.isOwner,
                            isManager = uiState.isManager,
                            onAdvanceStatus = { next -> onAdvancePayrollStatus(payroll, next) },
                            onAdjustClick = { adjustTarget = payroll },
                            onPayClick = { paymentTarget = payroll },
                            onExportSlip = {
                                val techEarnings = scopedEarnings.filter {
                                    it.technicianId == payroll.technicianId && it.periodMonth == payroll.periodMonth
                                }
                                val file = PdfReportGenerator.generatePayrollSlipPdf(
                                    context = context,
                                    payroll = payroll,
                                    earnings = techEarnings,
                                    generatedBy = uiState.currentUserName
                                )
                                PdfReportGenerator.sharePdf(context, file, "Slip Payroll ${payroll.technicianName}")
                            }
                        )
                    }
                }
            }
        }
    }

    // Financial Adjustment Dialog
    val adjPayroll = adjustTarget
    if (adjPayroll != null) {
        var amountStr by remember { mutableStateOf("") }
        var reason by remember { mutableStateOf("") }
        var isDeduction by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { adjustTarget = null },
            containerColor = AppColors.ModalBackground,
            shape = RoundedCornerShape(AppRadius.Modal),
            title = { Text("Adjustment Keuangan", style = MaterialTheme.typography.titleLarge, color = AppColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Koreksi payroll ${adjPayroll.technicianName} (${adjPayroll.periodMonth}) dengan jejak audit.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)) {
                        DarkFilterChip(selected = !isDeduction, label = "+ Bonus", onClick = { isDeduction = false })
                        DarkFilterChip(selected = isDeduction, label = "- Potongan", onClick = { isDeduction = true })
                    }
                    OutlinedTextField(
                        value = amountStr,
                        onValueChange = { amountStr = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Nominal (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Alasan Adjustment (Wajib)") },
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                PrimaryButton(
                    text = "Simpan",
                    onClick = {
                        val raw = amountStr.toLongOrNull() ?: 0L
                        val signed = if (isDeduction) -raw else raw
                        if (signed != 0L && reason.trim().length >= 3) {
                            onAddAdjustment(adjPayroll, signed, reason)
                            adjustTarget = null
                        }
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { adjustTarget = null }) {
                    Text("Batal", color = AppColors.TextSecondary)
                }
            }
        )
    }

    // Record Payment Dialog
    val payPayroll = paymentTarget
    if (payPayroll != null) {
        var amountStr by remember { mutableStateOf(payPayroll.outstandingRp.coerceAtLeast(0L).toString()) }
        var method by remember { mutableStateOf("Transfer Bank") }
        var refNote by remember { mutableStateOf("") }
        var receiptPhoto by remember { mutableStateOf<PreparedWorkPhoto?>(null) }
        var receiptError by remember { mutableStateOf<String?>(null) }

        val receiptPicker = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickVisualMedia()
        ) { uri ->
            if (uri != null) {
                when (
                    val res = OrderPhotoStorage.validateAndPrepareWorkPhotoFromUri(
                        context = context,
                        uri = uri,
                        caption = "Bukti Bayar Payroll ${payPayroll.technicianName}"
                    )
                ) {
                    is OrderPhotoStorage.WorkPhotoValidationResult.Valid -> {
                        receiptPhoto = res.photo
                        receiptError = null
                    }
                    is OrderPhotoStorage.WorkPhotoValidationResult.Invalid -> {
                        receiptError = res.message
                    }
                }
            }
        }

        AlertDialog(
            onDismissRequest = { paymentTarget = null },
            containerColor = AppColors.ModalBackground,
            shape = RoundedCornerShape(AppRadius.Modal),
            title = { Text("Catat Pembayaran Payroll", style = MaterialTheme.typography.titleLarge, color = AppColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${payPayroll.technicianName} • Sisa: ${Formatters.formatRupiah(payPayroll.outstandingRp)}",
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.PrimaryHover
                    )
                    OutlinedTextField(
                        value = amountStr,
                        onValueChange = { amountStr = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Nominal Dibayar (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)) {
                        items(listOf("Transfer Bank", "Tunai", "E-Wallet")) { m ->
                            DarkFilterChip(selected = method == m, label = m, onClick = { method = m })
                        }
                    }
                    OutlinedTextField(
                        value = refNote,
                        onValueChange = { refNote = it },
                        label = { Text("Catatan / No. Referensi") },
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.fillMaxWidth()
                    )
                    SecondaryButton(
                        text = if (receiptPhoto == null) "Unggah Bukti Bayar (Opsional)" else "Bukti Pembayaran Siap (${(receiptPhoto!!.fileSizeBytes / 1024L).coerceAtLeast(1L)} KB)",
                        onClick = {
                            receiptPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (receiptError != null) {
                        Text(
                            text = receiptError!!,
                            style = MaterialTheme.typography.labelSmall,
                            color = AppColors.Error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val amt = amountStr.toLongOrNull() ?: 0L
                        if (amt > 0L) {
                            onRecordPayment(payPayroll, amt, method, refNote, receiptPhoto)
                            paymentTarget = null
                        }
                    },
                    shape = RoundedCornerShape(AppRadius.Lg),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AppColors.Success,
                        contentColor = AppColors.TextInverted
                    )
                ) { Text("Konfirmasi Bayar", style = MaterialTheme.typography.labelLarge) }
            },
            dismissButton = {
                TextButton(onClick = { paymentTarget = null }) {
                    Text("Batal", color = AppColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun EarningLedgerRow(earn: TechnicianEarning) {
    ReShoesCard(
        containerColor = AppColors.SurfacePrimary,
        borderColor = AppColors.BorderDefault,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${earn.shoeCode} • ${earn.stageName}",
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    color = AppColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${earn.serviceName} • ${earn.technicianName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = Formatters.formatDateTimeMillis(earn.earnedAtMillis),
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = AppColors.TextMuted
                )
            }
            Spacer(Modifier.width(AppSpacing.Xs))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = Formatters.formatRupiah(earn.amountRp),
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    color = AppColors.Success,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                StatusBadge(status = earn.paidStatus)
            }
        }
    }
}

@Composable
private fun PayrollItemCard(
    payroll: Payroll,
    isOwner: Boolean,
    isManager: Boolean,
    onAdvanceStatus: (PayrollStatus) -> Unit,
    onAdjustClick: () -> Unit,
    onPayClick: () -> Unit,
    onExportSlip: () -> Unit
) {
    val status = PayrollStatus.safeFrom(payroll.status)
    ReShoesCard(
        containerColor = AppColors.SurfacePrimary,
        borderColor = AppColors.BorderDefault,
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = payroll.technicianName,
                        style = MaterialTheme.typography.titleMedium,
                        color = AppColors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${payroll.periodMonth} • ${payroll.stageCount} tahapan disetujui",
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = AppColors.TextSecondary
                    )
                }
                Spacer(Modifier.width(AppSpacing.Xs))
                StatusBadge(status = payroll.status, labelOverride = status.labelId)
            }

            Surface(
                color = AppColors.SurfaceSecondary,
                shape = RoundedCornerShape(AppRadius.Lg),
                border = BorderStroke(1.dp, AppColors.BorderDefault),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PayrollLine("Gross Earnings", Formatters.formatRupiah(payroll.grossEarningsRp))
                    PayrollLine("Adjustment", Formatters.formatRupiah(payroll.adjustmentTotalRp))
                    PayrollLine("Total Dibayar", Formatters.formatRupiah(payroll.totalPaidRp))
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        thickness = AppComponentSize.BorderHairline,
                        color = AppColors.DividerSubtle
                    )
                    PayrollLine(
                        label = "Saldo Outstanding",
                        value = Formatters.formatRupiah(payroll.outstandingRp),
                        bold = true,
                        valueColor = if (payroll.outstandingRp > 0) AppColors.Error else AppColors.Success
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)
            ) {
                when (status) {
                    PayrollStatus.DRAFT -> {
                        if (isManager) {
                            PrimaryButton(
                                text = "Tinjau",
                                onClick = { onAdvanceStatus(PayrollStatus.REVIEWED) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    PayrollStatus.REVIEWED -> {
                        if (isOwner) {
                            Button(
                                onClick = { onAdvanceStatus(PayrollStatus.APPROVED) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(AppComponentSize.ButtonHeight),
                                shape = RoundedCornerShape(AppRadius.Lg),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AppColors.Success,
                                    contentColor = AppColors.TextInverted
                                )
                            ) { Text("Setujui", style = MaterialTheme.typography.labelLarge) }
                        }
                    }
                    PayrollStatus.APPROVED, PayrollStatus.PARTIALLY_PAID -> {
                        if (isOwner) {
                            Button(
                                onClick = onPayClick,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(AppComponentSize.ButtonHeight),
                                shape = RoundedCornerShape(AppRadius.Lg),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AppColors.Success,
                                    contentColor = AppColors.TextInverted
                                )
                            ) { Text("Catat Bayar", style = MaterialTheme.typography.labelLarge) }
                        }
                    }
                    PayrollStatus.PAID -> {}
                }
                if (isOwner) {
                    SecondaryButton(
                        text = "Adjust",
                        icon = Icons.Outlined.Tune,
                        onClick = onAdjustClick
                    )
                }
                SecondaryButton(
                    text = if (!isManager) "Unduh Slip PDF" else "Slip",
                    icon = Icons.Outlined.PictureAsPdf,
                    onClick = onExportSlip,
                    modifier = if (!isManager) Modifier.weight(1f) else Modifier
                )
            }
        }
    }
}

@Composable
private fun PayrollLine(
    label: String,
    value: String,
    bold: Boolean = false,
    valueColor: Color = AppColors.TextPrimary
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            text = label,
            style = if (bold) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodySmall,
            color = if (bold) AppColors.TextPrimary else AppColors.TextSecondary
        )
        Text(
            text = value,
            style = (if (bold) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodySmall).tabular(),
            color = valueColor,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium
        )
    }
}
