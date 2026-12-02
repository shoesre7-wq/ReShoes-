package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LockReset
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AppRole
import com.example.data.ArchiveBatch
import com.example.data.ArchiveStatus
import com.example.data.ImageStorageProvider
import com.example.data.PinAccount
import com.example.data.remote.BatchResetConfirmation
import com.example.data.remote.DrivePingResult
import com.example.data.remote.GoogleDrivePathPolicy
import com.example.data.remote.MonthlyBatchResetResult
import com.example.data.remote.OrderDeletionResult
import com.example.data.ReportType
import com.example.ui.ReShoesUiState
import com.example.ui.components.AppearanceModePicker
import com.example.ui.components.DestructiveButton
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.PrimaryButton
import com.example.ui.components.ReShoesCard
import com.example.ui.components.ReShoesTopBar
import com.example.ui.components.SecondaryButton
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.components.reShoesInputColors
import com.example.ui.theme.AppColors
import com.example.ui.theme.AppComponentSize
import com.example.ui.theme.AppRadius
import com.example.ui.theme.AppSpacing
import com.example.ui.theme.tabular
import com.example.util.Formatters
import com.example.util.PdfReportData
import com.example.util.PdfReportGenerator

@Composable
fun ArchiveScreen(
    uiState: ReShoesUiState,
    onRunDryRun: () -> Unit,
    onGenerateArchive: () -> Unit,
    onVerifyArchive: (ArchiveBatch) -> Unit,
    onApproveReset: (ArchiveBatch) -> Unit,
    onExecuteReset: (ArchiveBatch) -> Unit,
    onResetMonthlyOrders: (String, Boolean, Boolean, (OrderDeletionResult) -> Unit) -> Unit = { _, _, _, _ -> },
    onBatchResetMonthlyOrders: (List<String>, Boolean, Boolean, BatchResetConfirmation, (MonthlyBatchResetResult) -> Unit) -> Unit = { _, _, _, _, _ -> },
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    var resetConfirmBatch by remember { mutableStateOf<ArchiveBatch?>(null) }

    val settings = uiState.settings
    val dryRun = uiState.lastDryRunSummary

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppColors.Background)
    ) {
        ReShoesTopBar(
            title = "Reset Bulanan & Arsip Data",
            subtitle = "Bersihkan data orderan per bulan agar database tetap ringan",
            onBack = onBack,
            modifier = Modifier.testTag("archive_back_button")
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(AppSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
        ) {
            item(key = "monthly_order_reset_card") {
                MonthlyOrderResetCard(
                    uiState = uiState,
                    onResetMonthlyOrders = onResetMonthlyOrders,
                    onBatchResetMonthlyOrders = onBatchResetMonthlyOrders
                )
            }

            item {
                ReShoesCard(
                    containerColor = AppColors.PrimaryTint,
                    borderColor = AppColors.Primary.copy(alpha = 0.4f),
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Shield,
                            contentDescription = null,
                            tint = AppColors.PrimaryHover,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Kebijakan Proteksi Data ReShoes",
                            style = MaterialTheme.typography.titleMedium,
                            color = AppColors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "• Data operasional selesai dipindah ke Historical Archive (bukan dihapus permanen).\n" +
                            "• Data teknisi, katalog layanan, penggajian, pendapatan, pembayaran, penyesuaian, dan audit tidak pernah dihapus.\n" +
                            "• Persetujuan & Eksekusi Reset hanya dapat dijalankan oleh akun Owner.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextSecondary
                    )
                }
            }

            item {
                ReShoesCard(
                    containerColor = AppColors.SurfacePrimary,
                    borderColor = AppColors.BorderDefault,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Status Siklus Dua Bulanan",
                            style = MaterialTheme.typography.titleMedium,
                            color = AppColors.TextPrimary
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Periode Aktif", style = MaterialTheme.typography.bodySmall, color = AppColors.TextSecondary)
                            Text(Formatters.currentPeriodMonth(), style = MaterialTheme.typography.labelLarge.tabular(), color = AppColors.PrimaryHover)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Arsip Terakhir", style = MaterialTheme.typography.bodySmall, color = AppColors.TextSecondary)
                            Text(settings?.lastArchivePeriod ?: "Belum pernah", style = MaterialTheme.typography.labelLarge.tabular(), color = AppColors.TextPrimary)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Jadwal Berikutnya", style = MaterialTheme.typography.bodySmall, color = AppColors.TextSecondary)
                            Text(
                                text = settings?.nextArchiveSchedule ?: "Setiap ${settings?.biMonthlyCycleMonths ?: 2} bulan",
                                style = MaterialTheme.typography.labelLarge.tabular(),
                                color = AppColors.TextPrimary
                            )
                        }

                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)) {
                            SecondaryButton(
                                text = "Dry-Run",
                                icon = Icons.Outlined.PlayArrow,
                                onClick = onRunDryRun,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("archive_dry_run_button")
                            )
                            PrimaryButton(
                                text = "Buat Arsip",
                                icon = Icons.Outlined.Archive,
                                onClick = onGenerateArchive,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("archive_generate_button")
                            )
                        }
                    }
                }
            }

            if (dryRun != null) {
                item {
                    ReShoesCard(
                        containerColor = if (dryRun.canExecute) AppColors.SuccessContainer else AppColors.WarningContainer,
                        borderColor = (if (dryRun.canExecute) AppColors.Success else AppColors.Warning).copy(alpha = 0.45f),
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (dryRun.canExecute) Icons.Outlined.CheckCircle else Icons.Outlined.Warning,
                                    contentDescription = null,
                                    tint = if (dryRun.canExecute) AppColors.Success else AppColors.Warning,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (dryRun.canExecute) "Dry-Run Lulus — Siap Arsip & Reset" else "Dry-Run: Ada Item Tertunda",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (dryRun.canExecute) AppColors.Success else AppColors.Warning
                                )
                            }
                            Text(
                                text = "Siap Arsip: ${dryRun.eligibleOrders} order (${dryRun.eligibleShoes} sepatu, ${dryRun.eligibleAssignments} tahap)",
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = AppColors.TextPrimary
                            )
                            Text(
                                text = "Tertahan — Menunggu QC: ${dryRun.blockedPendingQc} • Perbaikan: ${dryRun.blockedRework} • Upah belum lunas: ${dryRun.blockedUnpaidPayrolls}",
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = if (dryRun.canExecute) AppColors.Success else AppColors.Error,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            item {
                SectionHeader(title = "Riwayat Batch Arsip (${uiState.archiveBatches.size})")
            }

            if (uiState.archiveBatches.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "Belum Ada Batch Arsip",
                        subtitle = "Jalankan Dry-Run lalu Buat Arsip untuk mendokumentasikan periode produksi sebelum reset operasional.",
                        icon = Icons.Outlined.Archive
                    )
                }
            } else {
                items(uiState.archiveBatches, key = { it.id }) { batch ->
                    val statusEnum = ArchiveStatus.safeFrom(batch.status)
                    ReShoesCard(
                        containerColor = AppColors.SurfacePrimary,
                        borderColor = AppColors.BorderDefault,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = batch.periodLabel,
                                        style = MaterialTheme.typography.titleMedium.tabular(),
                                        color = AppColors.TextPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Hash: ${batch.integrityHash.take(16)}…",
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = AppColors.TextMuted
                                    )
                                }
                                StatusBadge(status = batch.status, labelOverride = statusEnum.labelId)
                            }

                            Text(
                                text = "${batch.orderCount} order • ${batch.shoeCount} sepatu • ${batch.assignmentCount} tahap • ${batch.photoCount} foto",
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = AppColors.TextSecondary
                            )
                            Text(
                                text = "Total Upah: ${Formatters.formatRupiah(batch.totalEarningsRp)} • Dibayar: ${Formatters.formatRupiah(batch.totalPaidRp)}",
                                style = MaterialTheme.typography.labelMedium.tabular(),
                                color = AppColors.TextPrimary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatusBadge(
                                    status = if (batch.qcClear) "APPROVED" else "REWORK",
                                    labelOverride = if (batch.qcClear) "Lolos QC" else "Menunggu QC"
                                )
                                StatusBadge(
                                    status = if (batch.payrollClear) "PAID" else "PARTIALLY_PAID",
                                    labelOverride = if (batch.payrollClear) "Upah Lunas" else "Belum Lunas"
                                )
                            }

                            HorizontalDivider(
                                thickness = AppComponentSize.BorderHairline,
                                color = AppColors.DividerSubtle
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)
                            ) {
                                SecondaryButton(
                                    text = "PDF",
                                    icon = Icons.Outlined.PictureAsPdf,
                                    onClick = {
                                        val file = PdfReportGenerator.generateReportPdf(
                                            context,
                                            PdfReportData(
                                                reportType = ReportType.ARCHIVE_REPORT,
                                                periodLabel = batch.periodLabel,
                                                filterSummary = "Batch ID: ${batch.id} | Status: ${statusEnum.labelId}",
                                                generatedBy = uiState.currentUserName,
                                                orders = uiState.orders,
                                                shoes = uiState.shoes,
                                                assignments = uiState.assignments,
                                                technicians = uiState.technicians,
                                                qcInspections = uiState.qcInspections,
                                                earnings = uiState.earnings,
                                                payrolls = uiState.payrolls,
                                                archiveBatches = listOf(batch)
                                            )
                                        )
                                        PdfReportGenerator.sharePdf(context, file, "Arsip ${batch.periodLabel}")
                                    }
                                )

                                when (statusEnum) {
                                    ArchiveStatus.GENERATED -> {
                                        PrimaryButton(
                                            text = "Verifikasi Arsip",
                                            icon = Icons.Outlined.Verified,
                                            onClick = { onVerifyArchive(batch) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("verify_archive_${batch.id}")
                                        )
                                    }
                                    ArchiveStatus.VERIFIED -> {
                                        if (uiState.isOwner) {
                                            Button(
                                                onClick = { onApproveReset(batch) },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(AppComponentSize.ButtonHeight)
                                                    .testTag("approve_reset_${batch.id}"),
                                                shape = RoundedCornerShape(AppRadius.Lg),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = AppColors.Success,
                                                    contentColor = AppColors.TextInverted
                                                )
                                            ) {
                                                Icon(Icons.Outlined.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Setujui Reset", style = MaterialTheme.typography.labelLarge)
                                            }
                                        } else {
                                            Surface(
                                                color = AppColors.WarningContainer,
                                                shape = RoundedCornerShape(AppRadius.Lg),
                                                border = BorderStroke(1.dp, AppColors.Warning.copy(alpha = 0.35f)),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(AppComponentSize.ButtonHeight)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = "Menunggu Owner",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = AppColors.Warning
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    ArchiveStatus.APPROVED -> {
                                        if (uiState.isOwner) {
                                            DestructiveButton(
                                                text = "Eksekusi Reset",
                                                icon = Icons.Outlined.CleaningServices,
                                                onClick = { resetConfirmBatch = batch },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("execute_reset_${batch.id}")
                                            )
                                        } else {
                                            Surface(
                                                color = AppColors.WarningContainer,
                                                shape = RoundedCornerShape(AppRadius.Lg),
                                                border = BorderStroke(1.dp, AppColors.Warning.copy(alpha = 0.35f)),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(AppComponentSize.ButtonHeight)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = "Khusus Owner",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = AppColors.Warning
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    ArchiveStatus.RESET_EXECUTED -> {
                                        Surface(
                                            color = AppColors.SuccessContainer,
                                            shape = RoundedCornerShape(AppRadius.Lg),
                                            border = BorderStroke(1.dp, AppColors.Success.copy(alpha = 0.35f)),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(AppComponentSize.ButtonHeight)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = "Reset Operasional Selesai",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = AppColors.Success,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    resetConfirmBatch?.let { batch ->
        AlertDialog(
            onDismissRequest = { resetConfirmBatch = null },
            containerColor = AppColors.ModalBackground,
            shape = RoundedCornerShape(AppRadius.Modal),
            icon = { Icon(Icons.Outlined.Warning, contentDescription = null, tint = AppColors.Error) },
            title = {
                Text(
                    text = "Konfirmasi Pembersihan Data",
                    style = MaterialTheme.typography.titleLarge,
                    color = AppColors.TextPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Apakah Anda yakin ingin membersihkan data operasional periode ini? Pastikan seluruh data telah diarsipkan dan diverifikasi.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppColors.TextPrimary
                    )
                    Surface(
                        color = AppColors.ErrorContainer,
                        shape = RoundedCornerShape(AppRadius.Md),
                        border = BorderStroke(1.dp, AppColors.Error.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = "Order, sepatu, dan tugas selesai periode ${batch.periodLabel} akan dipindah ke arsip riwayat. Data upah, pendapatan, dan audit tetap aman.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.Error,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            },
            confirmButton = {
                DestructiveButton(
                    text = "Ya, Jalankan Reset",
                    onClick = {
                        val target = batch
                        resetConfirmBatch = null
                        onExecuteReset(target)
                    },
                    modifier = Modifier.testTag("confirm_execute_reset_button")
                )
            },
            dismissButton = {
                TextButton(onClick = { resetConfirmBatch = null }) {
                    Text("Batal", color = AppColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
fun AuditAndProfileScreen(
    uiState: ReShoesUiState,
    onUpdateSettings: (String, Long, Long) -> Unit,
    onUpdateDriveStorageConfig: (ImageStorageProvider, String?, String?) -> Unit = { _, _, _ -> },
    onTestDriveConnection: (String, (DrivePingResult) -> Unit) -> Unit = { _, _ -> },
    onInviteAccount: (
        email: String,
        displayName: String,
        role: AppRole,
        slotCode: String,
        linkedTechnicianId: String?,
        onSuccess: () -> Unit
    ) -> Unit,
    onToggleMemberActive: (com.example.data.remote.WorkshopMember, Boolean) -> Unit,
    onDeleteInvite: (com.example.data.remote.WorkshopInvite) -> Unit,
    onDeleteMember: (com.example.data.remote.WorkshopMember) -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
    showBackButton: Boolean = true,
    modifier: Modifier = Modifier
) {
    if (showBackButton) {
        BackHandler { onBack() }
    }

    val loggedIn = uiState.loggedInAccount
    val settings = uiState.settings
    var shopName by remember(settings?.shopName) { mutableStateOf(settings?.shopName ?: "ReShoes Shoecare") }
    var maxTasks by remember(settings?.maxActiveTasksPerTech) {
        mutableStateOf((settings?.maxActiveTasksPerTech ?: 3L).toString())
    }
    var cycleMonths by remember(settings?.biMonthlyCycleMonths) {
        mutableStateOf((settings?.biMonthlyCycleMonths ?: 2L).toString())
    }
    var selectedStorageProvider by remember(settings?.imageStorageProvider) {
        mutableStateOf(settings?.storageProviderEnum ?: ImageStorageProvider.GOOGLE_DRIVE)
    }
    var driveWebAppUrl by remember(settings?.driveWebAppUrl) {
        mutableStateOf(settings?.driveWebAppUrl.orEmpty())
    }
    var driveRootFolderId by remember(settings?.driveRootFolderId) {
        mutableStateOf(settings?.driveRootFolderId.orEmpty())
    }
    var isTestingDrive by remember { mutableStateOf(false) }
    var driveTestResult by remember { mutableStateOf<DrivePingResult?>(null) }
    var showInviteDialog by remember { mutableStateOf(false) }
    var memberToDelete by remember { mutableStateOf<com.example.data.remote.WorkshopMember?>(null) }
    var showSignOutConfirm by remember { mutableStateOf(false) }

    val activeMemberCount = uiState.workshopMembers.count { it.active }
    val pendingInvites = remember(uiState.workshopInvites) {
        uiState.workshopInvites.filter { it.active && it.claimedByUid.isNullOrBlank() }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppColors.Background)
    ) {
        ReShoesTopBar(
            title = if (uiState.isOwner) "Akun (6 Slot) & Audit Log" else if (uiState.isAdmin) "Akun & Audit Log" else "Akun & Sinkronisasi",
            subtitle = if (uiState.isOwner) "Kelola 1 Owner, 1 Admin, 4 Teknisi & pantau jejak aktivitas"
            else "Identitas Google, status sinkronisasi real-time & sesi akun",
            onBack = if (showBackButton) onBack else null,
            modifier = Modifier.testTag("audit_back_button")
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(AppSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
        ) {
            // Active Cloud Session Card
            item {
                ReShoesCard(
                    containerColor = AppColors.SurfacePrimary,
                    borderColor = AppColors.BorderDefault,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(AppColors.PrimaryTint)
                                    .border(1.dp, AppColors.Primary.copy(alpha = 0.5f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = uiState.currentUserName.take(2).uppercase(),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = AppColors.PrimaryHover,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.width(AppSpacing.Sm))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = uiState.currentUserName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = AppColors.TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = uiState.currentUserEmail.ifBlank { loggedIn?.accountCode ?: "-" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AppColors.TextSecondary
                                )
                                Text(
                                    text = "Slot: ${loggedIn?.accountCode ?: "-"} • ${if (uiState.cloudSyncState.isOnline) "ONLINE" else "OFFLINE"} • ${uiState.cloudSyncState.stage.labelId}",
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = if (uiState.cloudSyncState.isOnline) AppColors.Success else AppColors.Warning
                                )
                            }
                            StatusBadge(
                                status = "APPROVED",
                                labelOverride = uiState.activeViewRole.labelId
                            )
                        }

                        HorizontalDivider(
                            thickness = AppComponentSize.BorderHairline,
                            color = AppColors.DividerSubtle
                        )

                        DestructiveButton(
                            text = "Keluar Akun Google",
                            icon = Icons.AutoMirrored.Outlined.Logout,
                            onClick = { showSignOutConfirm = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sign_out_button")
                        )
                    }
                }
            }

            item {
                ReShoesCard(
                    containerColor = AppColors.SurfacePrimary,
                    borderColor = AppColors.BorderDefault,
                    contentPadding = PaddingValues(AppSpacing.Md)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.Xs)) {
                        SectionHeader(
                            title = "Tampilan Aplikasi",
                            subtitle = "Pilih mode yang nyaman atau ikuti perangkat."
                        )
                        AppearanceModePicker()
                    }
                }
            }

            // Owner-Only 6-Account Workshop Access Management Card
            if (uiState.isOwner) {
                item {
                    ReShoesCard(
                        containerColor = AppColors.SurfacePrimary,
                        borderColor = AppColors.BorderDefault,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Key,
                                    contentDescription = null,
                                    tint = AppColors.PrimaryHover,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Kelola 6 Akun Workshop ($activeMemberCount/6 Aktif)",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = AppColors.TextPrimary
                                    )
                                    Text(
                                        text = "Kuota tetap: 1 Owner • 1 Admin • 4 Teknisi terhubung ke database pusat.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AppColors.TextSecondary
                                    )
                                }
                            }

                            PrimaryButton(
                                text = "Undang Akun Google Baru",
                                icon = Icons.Outlined.Security,
                                onClick = { showInviteDialog = true },
                                enabled = (activeMemberCount + pendingInvites.size) < com.example.data.remote.WorkshopCloudConstants.MAX_ACTIVE_ACCOUNTS,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("invite_account_button")
                            )

                            HorizontalDivider(
                                thickness = AppComponentSize.BorderHairline,
                                color = AppColors.DividerSubtle
                            )

                            Text(
                                text = "Akun Terdaftar (${uiState.workshopMembers.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = AppColors.TextSecondary
                            )

                            uiState.workshopMembers.forEachIndexed { idx, member ->
                                val isOwnerAccount = member.appRole == AppRole.OWNER
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = member.displayName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = AppColors.TextPrimary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            StatusBadge(
                                                status = if (member.active) "APPROVED" else "REWORK",
                                                labelOverride = if (member.active) "Aktif" else "Nonaktif"
                                            )
                                        }
                                        Text(
                                            text = "${member.email} • ${member.slotCode} (${member.appRole.labelId})",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AppColors.TextMuted
                                        )
                                        if (!member.linkedTechnicianId.isNullOrBlank()) {
                                            Text(
                                                text = "Profil Teknisi: ${member.linkedTechnicianId}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = AppColors.PrimaryHover
                                            )
                                        }
                                    }
                                    if (!isOwnerAccount) {
                                        androidx.compose.material3.Switch(
                                            checked = member.active,
                                            onCheckedChange = { checked ->
                                                onToggleMemberActive(member, checked)
                                            },
                                            modifier = Modifier.testTag("toggle_member_${member.uid}")
                                        )
                                        TextButton(
                                            onClick = { memberToDelete = member },
                                            modifier = Modifier.testTag("delete_member_${member.uid}")
                                        ) {
                                            Text("Hapus", color = AppColors.Error, style = MaterialTheme.typography.labelSmall)
                                        }
                                    } else {
                                        StatusBadge(status = "APPROVED", labelOverride = "Utama")
                                    }
                                }
                                if (idx < uiState.workshopMembers.lastIndex) {
                                    HorizontalDivider(
                                        thickness = AppComponentSize.BorderHairline,
                                        color = AppColors.DividerSubtle
                                    )
                                }
                            }

                            if (pendingInvites.isNotEmpty()) {
                                HorizontalDivider(
                                    thickness = AppComponentSize.BorderHairline,
                                    color = AppColors.DividerSubtle
                                )
                                Text(
                                    text = "Undangan Menunggu Login (${pendingInvites.size})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AppColors.Warning
                                )
                                pendingInvites.forEach { invite ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${invite.displayName} (${invite.slotCode})",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = AppColors.TextPrimary,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Text(
                                                text = "${invite.email} • ${invite.appRole.labelId}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = AppColors.TextMuted
                                            )
                                        }
                                        TextButton(
                                            onClick = { onDeleteInvite(invite) },
                                            modifier = Modifier.testTag("cancel_invite_${invite.id}")
                                        ) {
                                            Text("Cabut", color = AppColors.Error, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Workshop Settings Card (Owner only)
            if (uiState.isOwner) {
                item {
                    ReShoesCard(
                        containerColor = AppColors.SurfacePrimary,
                        borderColor = AppColors.BorderDefault,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Pengaturan Workshop (Owner)",
                                style = MaterialTheme.typography.titleMedium,
                                color = AppColors.TextPrimary
                            )
                            OutlinedTextField(
                                value = shopName,
                                onValueChange = { shopName = it },
                                label = { Text("Nama Workshop") },
                                singleLine = true,
                                colors = reShoesInputColors(),
                                shape = RoundedCornerShape(AppRadius.Lg),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = maxTasks,
                                    onValueChange = { maxTasks = it.filter { c -> c.isDigit() } },
                                    label = { Text("Maks Tugas/Teknisi") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    colors = reShoesInputColors(),
                                    shape = RoundedCornerShape(AppRadius.Lg),
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = cycleMonths,
                                    onValueChange = { cycleMonths = it.filter { c -> c.isDigit() } },
                                    label = { Text("Siklus Arsip (Bln)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    colors = reShoesInputColors(),
                                    shape = RoundedCornerShape(AppRadius.Lg),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            PrimaryButton(
                                text = "Simpan Pengaturan",
                                onClick = {
                                    val mt = (maxTasks.toLongOrNull() ?: 3L).coerceIn(1L, 20L)
                                    val cm = (cycleMonths.toLongOrNull() ?: 2L).coerceIn(1L, 12L)
                                    onUpdateSettings(shopName.trim().ifEmpty { "ReShoes Shoecare" }, mt, cm)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("save_settings_button")
                            )
                        }
                    }
                }

                // Centralized Google Drive Owner Photo Storage Card (Owner only)
                item {
                    val trimmedUrl = driveWebAppUrl.trim()
                    val isUrlFormatValid = trimmedUrl.isEmpty() || GoogleDrivePathPolicy.isValidAppsScriptWebAppUrl(trimmedUrl)
                    ReShoesCard(
                        containerColor = AppColors.SurfacePrimary,
                        borderColor = AppColors.BorderDefault,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CloudUpload,
                                    contentDescription = null,
                                    tint = AppColors.PrimaryHover,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Penyimpanan Foto Terpusat (Google Drive Owner)",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = AppColors.TextPrimary
                                    )
                                    Text(
                                        text = "Semua 6 akun menyimpan foto ke 1 folder privat RESHOES_DATABASE_OWNER milik Owner via Apps Script terautentikasi.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AppColors.TextSecondary
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    ImageStorageProvider.GOOGLE_DRIVE,
                                    ImageStorageProvider.FIREBASE_STORAGE
                                ).forEach { provider ->
                                    androidx.compose.material3.FilterChip(
                                        selected = selectedStorageProvider == provider,
                                        onClick = { selectedStorageProvider = provider },
                                        label = {
                                            Text(
                                                text = if (provider == ImageStorageProvider.GOOGLE_DRIVE) "Google Drive" else "Firebase Legacy",
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        modifier = Modifier.testTag("storage_provider_${provider.name.lowercase()}")
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = driveWebAppUrl,
                                onValueChange = {
                                    driveWebAppUrl = it
                                    driveTestResult = null
                                },
                                label = { Text("URL Google Apps Script (/exec)") },
                                placeholder = { Text("https://script.google.com/macros/s/.../exec") },
                                singleLine = true,
                                isError = !isUrlFormatValid,
                                supportingText = {
                                    Text(
                                        text = if (!isUrlFormatValid) {
                                            "Harus berformat https://script.google.com/macros/s/<ID>/exec"
                                        } else {
                                            "Endpoint publik non-rahasia. Token Owner tetap di Apps Script."
                                        },
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors = reShoesInputColors(),
                                shape = RoundedCornerShape(AppRadius.Lg),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("drive_webapp_url_input")
                            )

                            if (driveRootFolderId.isNotBlank()) {
                                Text(
                                    text = "Root ID: $driveRootFolderId (Privat)",
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = AppColors.Success,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            driveTestResult?.let { res ->
                                Surface(
                                    color = if (res.ok) AppColors.SuccessContainer else AppColors.ErrorContainer,
                                    shape = RoundedCornerShape(AppRadius.Md),
                                    border = BorderStroke(
                                        1.dp,
                                        (if (res.ok) AppColors.Success else AppColors.Error).copy(alpha = 0.4f)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = res.message,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (res.ok) AppColors.Success else AppColors.Error,
                                        modifier = Modifier.padding(8.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SecondaryButton(
                                    text = if (isTestingDrive) "Menguji..." else "Uji Drive",
                                    enabled = !isTestingDrive && trimmedUrl.isNotEmpty() && isUrlFormatValid,
                                    onClick = {
                                        isTestingDrive = true
                                        driveTestResult = null
                                        onTestDriveConnection(trimmedUrl) { result ->
                                            isTestingDrive = false
                                            driveTestResult = result
                                            if (result.ok && !result.rootFolderId.isNullOrBlank()) {
                                                driveRootFolderId = result.rootFolderId
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("test_drive_connection_button")
                                )
                                PrimaryButton(
                                    text = "Simpan",
                                    enabled = isUrlFormatValid && (selectedStorageProvider != ImageStorageProvider.GOOGLE_DRIVE || trimmedUrl.isNotEmpty()),
                                    onClick = {
                                        onUpdateDriveStorageConfig(
                                            selectedStorageProvider,
                                            trimmedUrl.ifBlank { null },
                                            driveRootFolderId.trim().ifBlank { null }
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("save_drive_config_button")
                                )
                            }
                        }
                    }
                }
            }

            // Immutable Audit Log Section (Owner & Admin)
            if (uiState.isManager) {
                item {
                    SectionHeader(
                        title = "Audit Log Permanen (${uiState.auditLogs.size})",
                        subtitle = "Riwayat aktivitas keamanan & operasional terpusat"
                    )
                }

                if (uiState.auditLogs.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "Belum Ada Catatan Audit",
                            subtitle = "Setiap pengelolaan akun, perubahan order, klaim tugas, QC, payroll, dan arsip tercatat permanen di database pusat.",
                            icon = Icons.Outlined.History
                        )
                    }
                } else {
                    items(uiState.auditLogs, key = { it.id }) { log ->
                        ReShoesCard(
                            containerColor = AppColors.SurfacePrimary,
                            borderColor = AppColors.BorderDefault,
                            contentPadding = PaddingValues(12.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        color = AppColors.SurfaceElevated,
                                        shape = RoundedCornerShape(AppRadius.Sm),
                                        border = BorderStroke(1.dp, AppColors.BorderStrong)
                                    ) {
                                        Text(
                                            text = log.action,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AppColors.PrimaryHover,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                    Text(
                                        text = Formatters.formatDateTime(log.createdAt),
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = AppColors.TextMuted
                                    )
                                }
                                Text(
                                    text = log.details,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AppColors.TextPrimary
                                )
                                Text(
                                    text = "${log.actorName} (${AppRole.safeFrom(log.actorRole).labelId}) • ${log.entityType}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AppColors.TextMuted
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showInviteDialog) {
        InviteWorkshopAccountDialog(
            technicians = uiState.technicians,
            onDismiss = { showInviteDialog = false },
            onSubmit = { email, displayName, role, slotCode, linkedTechId ->
                onInviteAccount(email, displayName, role, slotCode, linkedTechId) {
                    showInviteDialog = false
                }
            }
        )
    }

    memberToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { memberToDelete = null },
            containerColor = AppColors.ModalBackground,
            shape = RoundedCornerShape(AppRadius.Modal),
            title = {
                Text(
                    text = "Hapus Akun dari Workshop?",
                    style = MaterialTheme.typography.titleLarge,
                    color = AppColors.TextPrimary
                )
            },
            text = {
                Text(
                    text = "Akses ${target.displayName} (${target.email}) akan dicabut permanen dan slot ${target.slotCode} dapat digunakan ulang. Riwayat kerja & audit log tetap tersimpan.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppColors.TextSecondary
                )
            },
            confirmButton = {
                DestructiveButton(
                    text = "Hapus Akses",
                    onClick = {
                        val m = target
                        memberToDelete = null
                        onDeleteMember(m)
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { memberToDelete = null }) {
                    Text("Batal", color = AppColors.TextSecondary)
                }
            }
        )
    }

    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            containerColor = AppColors.ModalBackground,
            shape = RoundedCornerShape(AppRadius.Modal),
            title = {
                Text(
                    text = "Keluar dari Akun Google?",
                    style = MaterialTheme.typography.titleLarge,
                    color = AppColors.TextPrimary
                )
            },
            text = {
                Text(
                    text = "Sesi ${uiState.currentUserName} (${uiState.currentUserEmail}) akan ditutup dan sinkronisasi real-time dihentikan sementara.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppColors.TextSecondary
                )
            },
            confirmButton = {
                DestructiveButton(
                    text = "Keluar",
                    onClick = {
                        showSignOutConfirm = false
                        onSignOut()
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirm = false }) {
                    Text("Batal", color = AppColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun InviteWorkshopAccountDialog(
    technicians: List<com.example.data.Technician>,
    onDismiss: () -> Unit,
    onSubmit: (email: String, displayName: String, role: AppRole, slotCode: String, linkedTechId: String?) -> Unit
) {
    var email by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var selectedRole by remember { mutableStateOf(AppRole.TECHNICIAN) }
    var selectedSlot by remember { mutableStateOf("TEK-01") }
    var selectedTechId by remember(technicians) { mutableStateOf(technicians.firstOrNull()?.id ?: "tech_01") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val techSlots = listOf("TEK-01", "TEK-02", "TEK-03", "TEK-04")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.ModalBackground,
        shape = RoundedCornerShape(AppRadius.Modal),
        title = {
            Text(
                text = "Undang Akun Google (Slot 6 Akun)",
                style = MaterialTheme.typography.titleLarge,
                color = AppColors.TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Masukkan alamat email Google Admin atau Teknisi. Saat mereka login dengan email tersebut, akses otomatis aktif sesuai role.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.TextSecondary
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it; errorMsg = null },
                    label = { Text("Email Google (contoh: staff@gmail.com)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("invite_email_input")
                )
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it; errorMsg = null },
                    label = { Text("Nama Tampilan") },
                    singleLine = true,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("invite_name_input")
                )
                Text("Pilih Role", style = MaterialTheme.typography.labelMedium, color = AppColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(AppRole.ADMIN, AppRole.TECHNICIAN).forEach { role ->
                        val chosen = selectedRole == role
                        androidx.compose.material3.FilterChip(
                            selected = chosen,
                            onClick = {
                                selectedRole = role
                                selectedSlot = if (role == AppRole.ADMIN) "ADMIN" else "TEK-01"
                                errorMsg = null
                            },
                            label = { Text(role.labelId) }
                        )
                    }
                }
                if (selectedRole == AppRole.TECHNICIAN) {
                    Text("Slot Teknisi (1-4)", style = MaterialTheme.typography.labelMedium, color = AppColors.TextSecondary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(techSlots) { slot ->
                            androidx.compose.material3.FilterChip(
                                selected = selectedSlot == slot,
                                onClick = { selectedSlot = slot },
                                label = { Text(slot, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    if (technicians.isNotEmpty()) {
                        Text("Hubungkan Profil Teknisi", style = MaterialTheme.typography.labelMedium, color = AppColors.TextSecondary)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(technicians.take(4), key = { it.id }) { tech ->
                                androidx.compose.material3.FilterChip(
                                    selected = selectedTechId == tech.id,
                                    onClick = { selectedTechId = tech.id },
                                    label = { Text(tech.name.take(12), style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                }
                if (errorMsg != null) {
                    Text(
                        text = errorMsg ?: "",
                        color = AppColors.Error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            PrimaryButton(
                text = "Buat Undangan",
                onClick = {
                    val cleanEmail = email.trim()
                    if (!cleanEmail.contains("@") || !cleanEmail.contains(".")) {
                        errorMsg = "Email Google tidak valid."
                        return@PrimaryButton
                    }
                    if (displayName.isBlank()) {
                        errorMsg = "Nama tampilan wajib diisi."
                        return@PrimaryButton
                    }
                    onSubmit(
                        cleanEmail,
                        displayName.trim(),
                        selectedRole,
                        selectedSlot,
                        if (selectedRole == AppRole.TECHNICIAN) selectedTechId else null
                    )
                },
                modifier = Modifier.testTag("invite_submit_button")
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = AppColors.TextSecondary)
            }
        }
    )
}
