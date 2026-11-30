package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.remote.BatchResetConfirmation
import com.example.data.remote.MonthlyBatchResetPlan
import com.example.data.remote.MonthlyBatchResetResult
import com.example.data.remote.MonthlyOrderBatchResetPlanner
import com.example.data.remote.OrderDeletionResult
import com.example.ui.ReShoesUiState
import com.example.ui.components.DestructiveButton
import com.example.ui.components.ReShoesCard
import com.example.ui.components.StatusBadge
import com.example.ui.components.reShoesInputColors
import com.example.ui.theme.AppColors
import com.example.ui.theme.AppComponentSize
import com.example.ui.theme.AppRadius
import com.example.ui.theme.AppSpacing
import com.example.ui.theme.tabular
import com.example.util.Formatters

@Composable
fun MonthlyOrderResetCard(
    uiState: ReShoesUiState,
    onResetMonthlyOrders: (
        periodMonth: String,
        includeActiveOrders: Boolean,
        resetOrderSequence: Boolean,
        onSuccess: (OrderDeletionResult) -> Unit
    ) -> Unit = { _, _, _, _ -> },
    onBatchResetMonthlyOrders: (
        selectedMonths: List<String>,
        includeActiveOrders: Boolean,
        resetOrderSequence: Boolean,
        confirmation: BatchResetConfirmation,
        onSuccess: (MonthlyBatchResetResult) -> Unit
    ) -> Unit = { months, includeActive, resetSeq, _, onDone ->
        val firstMonth = months.firstOrNull()
        if (!firstMonth.isNullOrBlank()) {
            onResetMonthlyOrders(firstMonth, includeActive, resetSeq) { res ->
                onDone(
                    MonthlyBatchResetResult(
                        resetMonths = listOf(firstMonth),
                        deletionResult = res,
                        batchesCommitted = 1,
                        serverReconciledOrdersCount = res.deletedOrders
                    )
                )
            }
        }
    },
    modifier: Modifier = Modifier
) {
    var includeActiveOrders by remember { mutableStateOf(false) }
    var resetOrderSequence by remember { mutableStateOf(false) }
    var showConfirmDialog by remember { mutableStateOf(false) }
    var confirmText by remember { mutableStateOf("") }
    var acknowledgedPermanent by remember { mutableStateOf(false) }

    val monthGroups = remember(
        includeActiveOrders,
        uiState.orders,
        uiState.shoes,
        uiState.assignments,
        uiState.orderPhotos,
        uiState.photos,
        uiState.qcInspections,
        uiState.stageProgressHistory,
        uiState.whatsAppMessageLogs
    ) {
        MonthlyOrderBatchResetPlanner.groupOrdersByMonth(
            includeActiveOrders = includeActiveOrders,
            orders = uiState.orders,
            shoes = uiState.shoes,
            assignments = uiState.assignments,
            orderPhotos = uiState.orderPhotos,
            workPhotos = uiState.photos,
            qcInspections = uiState.qcInspections,
            stageHistory = uiState.stageProgressHistory,
            whatsAppLogs = uiState.whatsAppMessageLogs
        )
    }

    var selectedMonths by remember(monthGroups.map { it.periodMonth }) {
        val defaultMonth = monthGroups.firstOrNull { it.totalOrders > 0 }?.periodMonth
            ?: monthGroups.firstOrNull()?.periodMonth
            ?: Formatters.currentPeriodMonth()
        mutableStateOf(listOf(defaultMonth))
    }

    val batchPlan = remember(
        selectedMonths,
        includeActiveOrders,
        uiState.orders,
        uiState.shoes,
        uiState.assignments,
        uiState.orderPhotos,
        uiState.photos,
        uiState.qcInspections,
        uiState.stageProgressHistory,
        uiState.whatsAppMessageLogs
    ) {
        MonthlyOrderBatchResetPlanner.buildBatchResetPlan(
            selectedMonths = selectedMonths,
            includeActiveOrders = includeActiveOrders,
            orders = uiState.orders,
            shoes = uiState.shoes,
            assignments = uiState.assignments,
            orderPhotos = uiState.orderPhotos,
            workPhotos = uiState.photos,
            qcInspections = uiState.qcInspections,
            stageHistory = uiState.stageProgressHistory,
            whatsAppLogs = uiState.whatsAppMessageLogs
        )
    }

    val completedPastMonths = remember(monthGroups) {
        MonthlyOrderBatchResetPlanner.selectCompletedPastMonths(monthGroups)
    }
    val isResetting = uiState.inFlightMutations.any {
        it.startsWith("monthly_batch_reset_") || it.startsWith("monthly_reset_")
    }

    ReShoesCard(
        containerColor = AppColors.SurfacePrimary,
        borderColor = AppColors.Error.copy(alpha = 0.35f),
        contentPadding = PaddingValues(14.dp),
        modifier = modifier
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CalendarMonth,
                        contentDescription = null,
                        tint = AppColors.Error,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Batch Reset Orderan Perbulan",
                            style = MaterialTheme.typography.titleMedium,
                            color = AppColors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Pilih satu atau beberapa bulan order untuk dibersihkan secara batch di Firestore",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppColors.TextSecondary
                        )
                    }
                }
                StatusBadge(
                    status = if (uiState.isOwner) "REWORK" else "WAITING",
                    labelOverride = if (uiState.isOwner) "${selectedMonths.size} Bln" else "Owner"
                )
            }

            // Month selector chips (multi-select grouped by month)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Pilih Bulan Order (Ketuk untuk multi-pilih)",
                    style = MaterialTheme.typography.labelMedium,
                    color = AppColors.TextSecondary,
                    modifier = Modifier.weight(1f)
                )
                if (completedPastMonths.isNotEmpty()) {
                    Text(
                        text = "Pilih Bulan Lalu (${completedPastMonths.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = AppColors.PrimaryHover,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clickable { selectedMonths = completedPastMonths }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("monthly_reset_select_past_months")
                    )
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(monthGroups, key = { it.periodMonth }) { grp ->
                    val isSelected = grp.periodMonth in selectedMonths
                    val shortLabel = "${grp.periodLabel} (${grp.totalOrders})"
                    DarkFilterChip(
                        selected = isSelected,
                        label = shortLabel,
                        onClick = {
                            selectedMonths = if (isSelected) {
                                if (selectedMonths.size > 1) selectedMonths - grp.periodMonth
                                else selectedMonths
                            } else {
                                (selectedMonths + grp.periodMonth).distinct().sortedDescending()
                            }
                        },
                        modifier = Modifier.testTag("monthly_reset_chip_${grp.periodMonth}")
                    )
                }
            }

            // Live batch impact breakdown across selected months
            MonthlyBatchImpactSummaryBox(plan = batchPlan)

            if (batchPlan.protectedActiveOrdersCount > 0 && !includeActiveOrders) {
                Surface(
                    color = AppColors.WarningContainer,
                    shape = RoundedCornerShape(AppRadius.Md),
                    border = BorderStroke(1.dp, AppColors.Warning.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = AppColors.Warning,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Ada ${batchPlan.protectedActiveOrdersCount} order masih aktif/diproses pada bulan terpilih dan otomatis dilindungi.",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppColors.Warning
                        )
                    }
                }
            }

            if (uiState.isOwner) {
                HorizontalDivider(
                    thickness = AppComponentSize.BorderHairline,
                    color = AppColors.DividerSubtle
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Sertakan order aktif/berjalan",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Default aman hanya menghapus order Selesai & Arsip",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppColors.TextMuted
                        )
                    }
                    Switch(
                        checked = includeActiveOrders,
                        onCheckedChange = { includeActiveOrders = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = AppColors.TextInverted,
                            checkedTrackColor = AppColors.Error
                        ),
                        modifier = Modifier.testTag("monthly_reset_include_active_switch")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Reset nomor urut ke ORD-0001",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Opsional untuk memulai penomoran baru di awal bulan",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppColors.TextMuted
                        )
                    }
                    Switch(
                        checked = resetOrderSequence,
                        onCheckedChange = { resetOrderSequence = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = AppColors.TextInverted,
                            checkedTrackColor = AppColors.Primary
                        ),
                        modifier = Modifier.testTag("monthly_reset_sequence_switch")
                    )
                }

                val targetPeriodSummary = if (batchPlan.selectedMonths.size == 1) {
                    batchPlan.monthSummaries.firstOrNull()?.periodLabel ?: ""
                } else {
                    "${batchPlan.selectedMonths.size} Bulan"
                }

                DestructiveButton(
                    text = if (isResetting) {
                        "Menjalankan Batch Reset..."
                    } else if (batchPlan.totalTargetOrders == 0) {
                        "Tidak Ada Order Target ($targetPeriodSummary)"
                    } else {
                        "Batch Reset ${batchPlan.totalTargetOrders} Order ($targetPeriodSummary)"
                    },
                    icon = Icons.Outlined.DeleteForever,
                    enabled = !isResetting && batchPlan.totalTargetOrders > 0,
                    onClick = {
                        confirmText = ""
                        acknowledgedPermanent = false
                        showConfirmDialog = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("monthly_reset_trigger_button")
                )
            } else {
                Surface(
                    color = AppColors.WarningContainer,
                    shape = RoundedCornerShape(AppRadius.Md),
                    border = BorderStroke(1.dp, AppColors.Warning.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier.padding(10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Batch reset database bulanan hanya dapat dijalankan oleh akun Owner.",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppColors.Warning,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }

    if (showConfirmDialog) {
        val candidateConfirmation = BatchResetConfirmation(
            selectedMonths = batchPlan.selectedMonths,
            expectedChallenge = batchPlan.confirmationChallenge,
            typedInput = confirmText,
            acknowledgedPermanentDeletion = acknowledgedPermanent
        )
        val isConfirmationValid = MonthlyOrderBatchResetPlanner.validateConfirmation(
            confirmation = candidateConfirmation,
            selectedMonths = batchPlan.selectedMonths
        )
        val monthsDisplay = batchPlan.monthSummaries.joinToString(", ") { it.periodLabel }

        AlertDialog(
            onDismissRequest = { if (!isResetting) showConfirmDialog = false },
            containerColor = AppColors.ModalBackground,
            shape = RoundedCornerShape(AppRadius.Modal),
            icon = {
                Icon(
                    imageVector = Icons.Outlined.Warning,
                    contentDescription = "Peringatan penghapusan permanen",
                    tint = AppColors.Error
                )
            },
            title = {
                Text(
                    text = "Konfirmasi Batch Reset (${batchPlan.selectedMonths.size} Bulan)",
                    style = MaterialTheme.typography.titleLarge,
                    color = AppColors.TextPrimary
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Anda akan menghapus permanen koleksi orderan Firestore pada bulan: $monthsDisplay. Tindakan ini tidak dapat dibatalkan.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextPrimary
                    )
                    Surface(
                        color = AppColors.ErrorContainer,
                        shape = RoundedCornerShape(AppRadius.Md),
                        border = BorderStroke(1.dp, AppColors.Error.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Data yang dihapus permanen (${batchPlan.totalDocumentsToDelete} dokumen • ~${batchPlan.estimatedFirestoreBatches} batch):",
                                style = MaterialTheme.typography.labelMedium,
                                color = AppColors.Error,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "• ${batchPlan.totalTargetOrders} Order • ${batchPlan.totalTargetShoes} Sepatu • ${batchPlan.totalTargetAssignments} Tugas Kerja\n" +
                                    "• ${batchPlan.totalTargetOrderPhotos + batchPlan.totalTargetWorkPhotos} Metadata Foto • ${batchPlan.totalTargetQcInspections + batchPlan.totalTargetStageHistory + batchPlan.totalTargetWhatsAppLogs} Log QC/Progres/WA" +
                                    if (resetOrderSequence) "\n• Nomor urut order direset ke ORD-0001" else "",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = AppColors.Error
                            )
                            if (batchPlan.monthSummaries.size > 1) {
                                HorizontalDivider(color = AppColors.Error.copy(alpha = 0.25f))
                                batchPlan.monthSummaries.forEach { m ->
                                    Text(
                                        text = "— ${m.periodLabel}: ${m.targetOrders} order (${m.totalDocumentsToDelete} dok.)",
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = AppColors.Error
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = "Aman: Master Layanan, Inventory, Teknisi, Payroll, Upah Teknisi, OPEX, Snapshot Laba Rugi, & Audit Log tetap utuh.",
                        style = MaterialTheme.typography.labelSmall,
                        color = AppColors.Success,
                        fontWeight = FontWeight.Medium
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { acknowledgedPermanent = !acknowledgedPermanent },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = acknowledgedPermanent,
                            onCheckedChange = { acknowledgedPermanent = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = AppColors.Error,
                                uncheckedColor = AppColors.TextSecondary
                            ),
                            modifier = Modifier.testTag("monthly_reset_ack_checkbox")
                        )
                        Text(
                            text = "Saya mengerti data order bulan terpilih akan dihapus permanen dari Firestore.",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppColors.TextPrimary
                        )
                    }
                    OutlinedTextField(
                        value = confirmText,
                        onValueChange = { confirmText = it },
                        label = { Text("Ketik '${batchPlan.confirmationChallenge}' untuk konfirmasi") },
                        placeholder = { Text(batchPlan.confirmationChallenge) },
                        singleLine = true,
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Md),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("monthly_reset_confirm_input")
                    )
                }
            },
            confirmButton = {
                DestructiveButton(
                    text = "Eksekusi Batch Reset",
                    icon = Icons.Outlined.CleaningServices,
                    enabled = isConfirmationValid && !isResetting,
                    onClick = {
                        showConfirmDialog = false
                        onBatchResetMonthlyOrders(
                            batchPlan.selectedMonths,
                            includeActiveOrders,
                            resetOrderSequence,
                            candidateConfirmation
                        ) {
                            confirmText = ""
                            acknowledgedPermanent = false
                            includeActiveOrders = false
                            resetOrderSequence = false
                        }
                    },
                    modifier = Modifier.testTag("confirm_monthly_reset_button")
                )
            },
            dismissButton = {
                TextButton(
                    enabled = !isResetting,
                    onClick = { showConfirmDialog = false }
                ) {
                    Text("Batal", color = AppColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun MonthlyBatchImpactSummaryBox(plan: MonthlyBatchResetPlan) {
    val headerLabel = when (plan.monthSummaries.size) {
        0 -> "Belum ada bulan dipilih"
        1 -> "Ringkasan ${plan.monthSummaries.first().periodLabel}"
        else -> "Ringkasan Batch (${plan.monthSummaries.size} Bulan)"
    }

    Surface(
        color = AppColors.SurfaceSecondary,
        shape = RoundedCornerShape(AppRadius.Md),
        border = BorderStroke(AppComponentSize.BorderHairline, AppColors.BorderDefault),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = headerLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = AppColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${plan.totalDocumentsToDelete} dok. dibersihkan",
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = if (plan.totalDocumentsToDelete > 0) AppColors.Error else AppColors.TextMuted,
                    fontWeight = FontWeight.Bold
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)
            ) {
                ImpactStatCell(
                    label = "Order Target",
                    value = "${plan.totalTargetOrders}/${plan.totalOrdersInSelectedMonths}",
                    modifier = Modifier.weight(1f)
                )
                ImpactStatCell(
                    label = "Sepatu",
                    value = "${plan.totalTargetShoes}",
                    modifier = Modifier.weight(1f)
                )
                ImpactStatCell(
                    label = "Tugas",
                    value = "${plan.totalTargetAssignments}",
                    modifier = Modifier.weight(1f)
                )
                ImpactStatCell(
                    label = "Foto & Log",
                    value = "${plan.totalTargetOrderPhotos + plan.totalTargetWorkPhotos + plan.totalTargetQcInspections + plan.totalTargetStageHistory + plan.totalTargetWhatsAppLogs}",
                    modifier = Modifier.weight(1f)
                )
            }
            if (plan.monthSummaries.size > 1) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    plan.monthSummaries.forEach { m ->
                        Text(
                            text = "• ${m.periodLabel}: ${m.targetOrders}/${m.totalOrders} order • ${m.totalDocumentsToDelete} dok. (${Formatters.formatRupiah(m.totalBillRp)})",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = AppColors.TextSecondary
                        )
                    }
                }
            }
            Text(
                text = "Nilai Tagihan Target: ${Formatters.formatRupiah(plan.totalBillRpInTarget)} • Estimasi ${plan.estimatedFirestoreBatches} batch Firestore",
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = AppColors.TextMuted
            )
        }
    }
}

@Composable
private fun ImpactStatCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = AppColors.SurfacePrimary,
        shape = RoundedCornerShape(AppRadius.Sm),
        border = BorderStroke(AppComponentSize.BorderHairline, AppColors.DividerSubtle),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.tabular(),
                color = AppColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = AppColors.TextMuted,
                maxLines = 1
            )
        }
    }
}
