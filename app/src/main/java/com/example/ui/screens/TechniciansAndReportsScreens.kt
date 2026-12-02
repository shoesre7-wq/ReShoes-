package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.AppRole
import com.example.data.AssignmentStatus
import com.example.data.ReportType
import com.example.data.ServiceCode
import com.example.data.Technician
import com.example.ui.ReShoesUiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.GoldAccentButton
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
import com.example.util.PdfReportData
import com.example.util.PdfReportGenerator
import java.io.File

@Composable
fun TechniciansScreen(
    uiState: ReShoesUiState,
    onSaveTechnician: (String?, String, String, AppRole, List<String>, Long, Boolean, () -> Unit) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    var showFormDialog by remember { mutableStateOf(false) }
    var editingTech by remember { mutableStateOf<Technician?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppColors.Background)
    ) {
        ReShoesTopBar(
            title = "Tim Teknisi",
            subtitle = "${uiState.technicians.count { it.active }} aktif dari ${uiState.technicians.size} anggota",
            onBack = onBack,
            trailing = {
                GoldAccentButton(
                    text = "Tambah",
                    icon = Icons.Outlined.Add,
                    onClick = { editingTech = null; showFormDialog = true },
                    modifier = Modifier.testTag("add_technician_button")
                )
            },
            modifier = Modifier.testTag("technicians_back_button")
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(AppSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
        ) {
            if (uiState.technicians.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "Belum Ada Data Teknisi",
                        subtitle = "Tambahkan anggota tim teknisi atau QC Inspector beserta keahlian layanan mereka.",
                        icon = Icons.Outlined.Groups
                    )
                }
            } else {
                items(uiState.technicians, key = { it.id }) { tech ->
                    val techAssignments = remember(uiState.assignments, tech.id) {
                        uiState.assignments.filter { it.technicianId == tech.id }
                    }
                    val approvedCount = techAssignments.count { it.status == AssignmentStatus.APPROVED.name }
                    val activeCount = techAssignments.count {
                        !it.archived && it.status in listOf(
                            AssignmentStatus.CLAIMED.name,
                            AssignmentStatus.IN_PROGRESS.name,
                            AssignmentStatus.REWORK.name
                        )
                    }
                    val reworkSum = techAssignments.sumOf { it.reworkCount }
                    val qcList = remember(uiState.qcInspections, tech.id) {
                        uiState.qcInspections.filter { it.technicianId == tech.id }
                    }
                    val qcPass = if (qcList.isNotEmpty()) {
                        (qcList.count { it.result == "APPROVED" } * 100) / qcList.size
                    } else 100
                    val totalEarnings = remember(uiState.earnings, tech.id) {
                        uiState.earnings.filter { it.technicianId == tech.id }.sumOf { it.amountRp }
                    }

                    ReShoesCard(
                        containerColor = AppColors.SurfacePrimary,
                        borderColor = AppColors.BorderDefault,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(if (tech.active) AppColors.PrimaryTint else AppColors.SurfaceElevated)
                                    .border(
                                        1.dp,
                                        if (tech.active) AppColors.Primary.copy(alpha = 0.5f) else AppColors.BorderDefault,
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tech.name.take(2).uppercase(),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (tech.active) AppColors.PrimaryHover else AppColors.TextMuted,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.width(AppSpacing.Sm))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = tech.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = AppColors.TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    StatusBadge(
                                        status = if (tech.active) "APPROVED" else "LOCKED",
                                        labelOverride = if (tech.active) AppRole.safeFrom(tech.roleTitle).labelId else "Nonaktif"
                                    )
                                }
                                Text(
                                    text = "${tech.phone ?: "-"} • Beban: $activeCount/${tech.maxActiveTasks}",
                                    style = MaterialTheme.typography.bodySmall.tabular(),
                                    color = AppColors.TextSecondary
                                )
                            }
                            IconButton(
                                onClick = { editingTech = tech; showFormDialog = true },
                                modifier = Modifier
                                    .size(AppComponentSize.MinTouchTarget)
                                    .testTag("edit_tech_${tech.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = "Edit ${tech.name}",
                                    tint = AppColors.TextSecondary
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(tech.skills) { sk ->
                                Surface(
                                    color = AppColors.SurfaceSecondary,
                                    shape = RoundedCornerShape(AppRadius.Pill),
                                    border = BorderStroke(1.dp, AppColors.BorderDefault)
                                ) {
                                    Text(
                                        text = ServiceCode.safeFrom(sk).displayName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AppColors.TextSecondary,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(
                            thickness = AppComponentSize.BorderHairline,
                            color = AppColors.DividerSubtle
                        )
                        Spacer(Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TechStatColumn("Tahap Lolos", "$approvedCount")
                            TechStatColumn("Lolos QC", "$qcPass%")
                            TechStatColumn("Perbaikan", "$reworkSum")
                            TechStatColumn("Total Upah", Formatters.formatRupiah(totalEarnings))
                        }
                    }
                }
            }
        }
    }

    if (showFormDialog) {
        TechnicianFormDialog(
            existing = editingTech,
            onDismiss = { showFormDialog = false },
            onSave = { name, phone, role, skills, maxTasks, active ->
                onSaveTechnician(editingTech?.id, name, phone, role, skills, maxTasks, active) {
                    showFormDialog = false
                }
            }
        )
    }
}

@Composable
private fun TechStatColumn(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = AppColors.TextMuted)
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.tabular(),
            color = AppColors.TextPrimary,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun TechnicianFormDialog(
    existing: Technician?,
    onDismiss: () -> Unit,
    onSave: (String, String, AppRole, List<String>, Long, Boolean) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var phone by remember { mutableStateOf(existing?.phone ?: "") }
    var role by remember { mutableStateOf(AppRole.safeFrom(existing?.roleTitle ?: AppRole.TECHNICIAN.name)) }
    var maxActiveTasks by remember { mutableStateOf((existing?.maxActiveTasks ?: 3L).toString()) }
    var active by remember { mutableStateOf(existing?.active ?: true) }
    val selectedSkills = remember {
        mutableStateListOf<String>().apply {
            if (existing != null) addAll(existing.skills)
            else addAll(listOf(ServiceCode.DEEP_CLEAN.name, ServiceCode.REGLUE.name))
        }
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.ModalBackground,
        shape = RoundedCornerShape(AppRadius.Modal),
        title = {
            Text(
                text = if (existing == null) "Tambah Anggota Tim" else "Ubah Profil Teknisi",
                style = MaterialTheme.typography.titleLarge,
                color = AppColors.TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; errorMsg = null },
                    label = { Text("Nama Lengkap *") },
                    singleLine = true,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tech_name_input")
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("No. WhatsApp / Telepon") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = maxActiveTasks,
                    onValueChange = { maxActiveTasks = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Batas Tugas Aktif Bersamaan") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Peran / Role", style = MaterialTheme.typography.titleMedium, color = AppColors.TextPrimary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(AppRole.entries) { r ->
                        DarkFilterChip(selected = role == r, label = r.labelId, onClick = { role = r })
                    }
                }

                Text("Keahlian Layanan (Skills)", style = MaterialTheme.typography.titleMedium, color = AppColors.TextPrimary)
                val cbColors = CheckboxDefaults.colors(
                    checkedColor = AppColors.Primary,
                    uncheckedColor = AppColors.TextMuted,
                    checkmarkColor = AppColors.TextInverted
                )
                ServiceCode.entries.forEach { code ->
                    val checked = code.name in selectedSkills
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (checked) selectedSkills.remove(code.name) else selectedSkills.add(code.name)
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                if (isChecked) {
                                    if (code.name !in selectedSkills) selectedSkills.add(code.name)
                                } else {
                                    selectedSkills.remove(code.name)
                                }
                            },
                            colors = cbColors
                        )
                        Text(code.displayName, style = MaterialTheme.typography.bodyMedium, color = AppColors.TextPrimary)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Status Aktif", style = MaterialTheme.typography.bodyMedium, color = AppColors.TextPrimary)
                    Switch(
                        checked = active,
                        onCheckedChange = { active = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = AppColors.TextInverted,
                            checkedTrackColor = AppColors.Primary,
                            uncheckedThumbColor = AppColors.TextSecondary,
                            uncheckedTrackColor = AppColors.SurfaceElevated
                        )
                    )
                }

                if (errorMsg != null) {
                    Text(errorMsg ?: "", color = AppColors.Error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            PrimaryButton(
                text = "Simpan",
                onClick = {
                    if (name.isBlank()) {
                        errorMsg = "Nama teknisi wajib diisi."
                        return@PrimaryButton
                    }
                    if (selectedSkills.isEmpty()) {
                        errorMsg = "Pilih minimal satu keahlian layanan."
                        return@PrimaryButton
                    }
                    val maxT = (maxActiveTasks.toLongOrNull() ?: 3L).coerceIn(1L, 20L)
                    onSave(name.trim(), phone.trim(), role, selectedSkills.toList(), maxT, active)
                },
                modifier = Modifier.testTag("save_technician_button")
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = AppColors.TextSecondary)
            }
        }
    )
}

@Composable
fun ReportsScreen(
    uiState: ReShoesUiState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    var selectedMonth by remember { mutableStateOf("ALL") }
    var selectedService by remember { mutableStateOf("ALL") }
    var selectedTechId by remember { mutableStateOf("ALL") }

    var previewPdfFile by remember { mutableStateOf<File?>(null) }
    var previewTitle by remember { mutableStateOf("") }
    var previewPages by remember { mutableStateOf<List<Bitmap>>(emptyList()) }

    val months = remember { listOf("ALL") + Formatters.recentPeriodMonths(6) }

    fun buildReportData(type: ReportType): PdfReportData {
        val filteredShoes = uiState.shoes.filter { selectedService == "ALL" || it.serviceCode == selectedService }
        val filteredAssignments = uiState.assignments
            .filter { selectedService == "ALL" || it.serviceCode == selectedService }
            .filter { selectedTechId == "ALL" || it.technicianId == selectedTechId }
        val filteredQc = uiState.qcInspections
            .filter { selectedTechId == "ALL" || it.technicianId == selectedTechId }
        val filteredEarnings = uiState.earnings
            .filter { selectedMonth == "ALL" || it.periodMonth == selectedMonth }
            .filter { selectedTechId == "ALL" || it.technicianId == selectedTechId }
        val filteredPayrolls = uiState.payrolls
            .filter { selectedMonth == "ALL" || it.periodMonth == selectedMonth }
            .filter { selectedTechId == "ALL" || it.technicianId == selectedTechId }

        val techLabel = if (selectedTechId == "ALL") "Semua Teknisi"
        else uiState.technicians.firstOrNull { it.id == selectedTechId }?.name ?: selectedTechId
        val svcLabel = if (selectedService == "ALL") "Semua Layanan" else ServiceCode.safeFrom(selectedService).displayName
        val periodLabel = if (selectedMonth == "ALL") "Semua Periode" else selectedMonth

        return PdfReportData(
            reportType = type,
            periodLabel = periodLabel,
            filterSummary = "Layanan: $svcLabel | Teknisi: $techLabel | Periode: $periodLabel",
            generatedBy = uiState.currentUserName,
            orders = uiState.orders,
            shoes = filteredShoes,
            assignments = filteredAssignments,
            technicians = uiState.technicians,
            qcInspections = filteredQc,
            earnings = filteredEarnings,
            payrolls = filteredPayrolls,
            archiveBatches = uiState.archiveBatches
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppColors.Background)
    ) {
        ReShoesTopBar(
            title = "Pusat Laporan PDF",
            subtitle = "Pratinjau, bagikan, atau cetak 7 laporan operasional & keuangan",
            onBack = onBack,
            modifier = Modifier.testTag("reports_back_button")
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(AppColors.SurfacePrimary)
        ) {
            Spacer(Modifier.height(AppSpacing.Xs))

            Column(
                modifier = Modifier.padding(
                    start = AppSpacing.Md,
                    end = AppSpacing.Md,
                    bottom = AppSpacing.Sm
                ),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Periode", style = MaterialTheme.typography.labelSmall, color = AppColors.TextMuted)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(months) { m ->
                        DarkFilterChip(
                            selected = selectedMonth == m,
                            label = if (m == "ALL") "Semua" else m,
                            onClick = { selectedMonth = m }
                        )
                    }
                }
                Text("Layanan & Teknisi", style = MaterialTheme.typography.labelSmall, color = AppColors.TextMuted)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        DarkFilterChip(
                            selected = selectedService == "ALL",
                            label = "Semua Layanan",
                            onClick = { selectedService = "ALL" }
                        )
                    }
                    items(ServiceCode.entries) { code ->
                        DarkFilterChip(
                            selected = selectedService == code.name,
                            label = code.displayName,
                            onClick = { selectedService = code.name }
                        )
                    }
                }
                if (uiState.technicians.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            DarkFilterChip(
                                selected = selectedTechId == "ALL",
                                label = "Semua Teknisi",
                                onClick = { selectedTechId = "ALL" }
                            )
                        }
                        items(uiState.technicians, key = { it.id }) { tech ->
                            DarkFilterChip(
                                selected = selectedTechId == tech.id,
                                label = tech.name,
                                onClick = { selectedTechId = tech.id }
                            )
                        }
                    }
                }
            }
            HorizontalDivider(thickness = AppComponentSize.BorderHairline, color = AppColors.DividerSubtle)
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(AppSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
        ) {
            items(ReportType.entries) { reportType ->
                ReShoesCard(
                    containerColor = AppColors.SurfacePrimary,
                    borderColor = AppColors.BorderDefault,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(AppRadius.Lg))
                                .background(AppColors.SurfaceElevated)
                                .border(1.dp, AppColors.BorderStrong, RoundedCornerShape(AppRadius.Lg)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PictureAsPdf,
                                contentDescription = reportType.titleId,
                                tint = AppColors.PrimaryHover,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(AppSpacing.Sm))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = reportType.titleId,
                                style = MaterialTheme.typography.titleMedium,
                                color = AppColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = reportType.subtitleId,
                                style = MaterialTheme.typography.bodySmall,
                                color = AppColors.TextSecondary
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)
                    ) {
                        PrimaryButton(
                            text = "Pratinjau",
                            icon = Icons.Outlined.Visibility,
                            onClick = {
                                val file = PdfReportGenerator.generateReportPdf(context, buildReportData(reportType))
                                previewPdfFile = file
                                previewTitle = reportType.titleId
                                previewPages = PdfReportGenerator.renderPdfPagesToBitmaps(file, maxPages = 6)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("preview_pdf_${reportType.name}")
                        )
                        SecondaryButton(
                            text = "Unduh",
                            icon = Icons.Outlined.Share,
                            onClick = {
                                val file = PdfReportGenerator.generateReportPdf(context, buildReportData(reportType))
                                PdfReportGenerator.sharePdf(context, file, reportType.titleId)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("share_pdf_${reportType.name}")
                        )
                        IconButton(
                            onClick = {
                                val file = PdfReportGenerator.generateReportPdf(context, buildReportData(reportType))
                                PdfReportGenerator.printPdf(context, file, reportType.titleId)
                            },
                            modifier = Modifier
                                .size(AppComponentSize.MinTouchTarget)
                                .clip(RoundedCornerShape(AppRadius.Lg))
                                .background(AppColors.SurfaceSecondary)
                                .border(1.dp, AppColors.BorderStrong, RoundedCornerShape(AppRadius.Lg))
                                .testTag("print_pdf_${reportType.name}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Print,
                                contentDescription = "Cetak ${reportType.titleId}",
                                tint = AppColors.TextPrimary
                            )
                        }
                    }
                }
            }
        }
    }

    if (previewPdfFile != null) {
        PdfPreviewDialog(
            title = previewTitle,
            pages = previewPages,
            onShare = {
                previewPdfFile?.let { PdfReportGenerator.sharePdf(context, it, previewTitle) }
            },
            onPrint = {
                previewPdfFile?.let { PdfReportGenerator.printPdf(context, it, previewTitle) }
            },
            onDismiss = {
                previewPdfFile = null
                previewPages = emptyList()
            }
        )
    }
}

@Composable
fun PdfPreviewDialog(
    title: String,
    pages: List<Bitmap>,
    onShare: () -> Unit,
    onPrint: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(AppSpacing.Sm),
            shape = RoundedCornerShape(AppRadius.Modal),
            color = AppColors.Background,
            border = BorderStroke(1.dp, AppColors.BorderStrong)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Column(modifier = Modifier.background(AppColors.DeepNavy)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AppSpacing.Sm, vertical = AppSpacing.Xs),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(start = 6.dp)) {
                            Text(
                                text = "Pratinjau PDF",
                                style = MaterialTheme.typography.labelSmall,
                                color = AppColors.BrandGold
                            )
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                color = AppColors.OnNavyPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = onShare, modifier = Modifier.size(AppComponentSize.MinTouchTarget)) {
                            Icon(Icons.Outlined.Share, contentDescription = "Bagikan PDF", tint = AppColors.OnNavyPrimary)
                        }
                        IconButton(onClick = onPrint, modifier = Modifier.size(AppComponentSize.MinTouchTarget)) {
                            Icon(Icons.Outlined.Print, contentDescription = "Cetak PDF", tint = AppColors.BrandGold)
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(AppComponentSize.MinTouchTarget)) {
                            Icon(Icons.Outlined.Close, contentDescription = "Tutup preview", tint = AppColors.OnNavyPrimary)
                        }
                    }
                    HorizontalDivider(thickness = AppComponentSize.BorderHairline, color = AppColors.DividerSubtle)
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
                ) {
                    if (pages.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "Pratinjau Tidak Tersedia",
                                subtitle = "Gunakan tombol Bagikan atau Cetak untuk membuka dokumen PDF.",
                                icon = Icons.Outlined.PictureAsPdf
                            )
                        }
                    } else {
                        items(pages.size) { index ->
                            Surface(
                                shape = RoundedCornerShape(AppRadius.Lg),
                                color = AppColors.SurfacePrimary,
                                border = BorderStroke(1.dp, AppColors.BorderDefault)
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text(
                                        text = "Halaman ${index + 1} dari ${pages.size}",
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = AppColors.TextSecondary,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                                    )
                                    Image(
                                        bitmap = pages[index].asImageBitmap(),
                                        contentDescription = "Halaman PDF ${index + 1}",
                                        contentScale = ContentScale.FillWidth,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(AppRadius.Sm))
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
