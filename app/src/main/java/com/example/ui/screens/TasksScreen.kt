package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.data.AssignmentStatus
import com.example.data.OrderPhoto
import com.example.data.PhotoType
import com.example.data.StageProgressHistory
import com.example.data.Technician
import com.example.data.WhatsAppDeliveryStatus
import com.example.data.WorkAssignment
import com.example.data.WorkPhoto
import com.example.ui.ReShoesUiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.FullScreenPhotoDialog
import com.example.ui.components.HorizontalScrollProductionTable
import com.example.ui.components.PrimaryButton
import com.example.ui.components.ReShoesCard
import com.example.ui.components.ReShoesTopBar
import com.example.ui.components.ResponsiveTableCell
import com.example.ui.components.ResponsiveTableColumn
import com.example.ui.components.ResponsiveTableRowData
import com.example.ui.components.ResponsiveViewModeToggle
import com.example.ui.components.SecondaryButton
import com.example.ui.components.StatusBadge
import com.example.ui.components.TableViewMode
import com.example.ui.components.WorkPhotoThumbnail
import com.example.ui.components.reShoesInputColors
import com.example.ui.theme.AppColors
import com.example.ui.theme.AppComponentSize
import com.example.ui.theme.AppRadius
import com.example.ui.theme.AppSpacing
import com.example.ui.theme.tabular
import com.example.util.Formatters
import com.example.util.OrderPhotoStorage
import com.example.util.PreparedWorkPhoto
import java.io.File

@Composable
fun TasksScreen(
    uiState: ReShoesUiState,
    onStartTask: (WorkAssignment) -> Unit,
    onUploadPhoto: (WorkAssignment, PhotoType, PreparedWorkPhoto, String) -> Unit,
    onSubmitToQc: (WorkAssignment, String, String, () -> Unit) -> Unit,
    onReassignTask: (WorkAssignment, Technician, String) -> Unit,
    onRecordWhatsAppLog: (
        eventKey: String,
        orderId: String,
        orderNumber: String,
        shoeId: String?,
        stageCode: String?,
        templateKey: String,
        recipientPhone: String,
        messageBody: String,
        attachmentPath: String?,
        status: WhatsAppDeliveryStatus,
        isResend: Boolean,
        errorMessage: String?,
        toastMessage: String?
    ) -> Unit,
    onRetryWorkPhoto: (WorkPhoto) -> Unit = {},
    onRetryOrderPhoto: (OrderPhoto) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var statusFilter by remember { mutableStateOf("ACTIVE") }
    var selectedAssignmentId by remember { mutableStateOf<String?>(null) }
    var previewPhoto by remember { mutableStateOf<WorkPhoto?>(null) }
    var previewOrderPhoto by remember { mutableStateOf<Pair<OrderPhoto, String>?>(null) }
    var stageWhatsAppAssignment by remember { mutableStateOf<WorkAssignment?>(null) }

    val myTechId = uiState.loggedInAccount?.linkedTechnicianId
    val scopedAssignments = remember(uiState.activeAssignments, uiState.isTechnician, myTechId) {
        if (uiState.isTechnician && !myTechId.isNullOrBlank()) {
            uiState.activeAssignments.filter { it.technicianId == myTechId }
        } else {
            uiState.activeAssignments
        }
    }

    val filteredTasks = remember(scopedAssignments, statusFilter) {
        when (statusFilter) {
            "ACTIVE" -> scopedAssignments.filter {
                it.status in listOf(
                    AssignmentStatus.CLAIMED.name,
                    AssignmentStatus.IN_PROGRESS.name,
                    AssignmentStatus.REWORK.name
                )
            }
            "PENDING_QC" -> scopedAssignments.filter { it.status == AssignmentStatus.PENDING_QC.name }
            "APPROVED" -> scopedAssignments.filter { it.status == AssignmentStatus.APPROVED.name }
            else -> scopedAssignments.filter { it.status != AssignmentStatus.LOCKED.name }
        }
    }

    val selectedAssignment = remember(uiState.assignments, selectedAssignmentId) {
        uiState.assignments.firstOrNull { it.id == selectedAssignmentId }
    }

    var userViewModeName by rememberSaveable { mutableStateOf<String?>(null) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(AppColors.Background)
    ) {
        val isCompactWidth = maxWidth < 600.dp
        val activeViewMode = userViewModeName?.let { saved ->
            TableViewMode.entries.firstOrNull { it.name == saved }
        } ?: if (isCompactWidth) TableViewMode.CARD_LIST else TableViewMode.HORIZONTAL_TABLE

        Column(modifier = Modifier.fillMaxSize()) {
            ReShoesTopBar(
                title = "Tugas & Pengerjaan",
                subtitle = "Mulai tugas, unggah foto (opsional) & kirim ke QC",
                trailing = {
                    ResponsiveViewModeToggle(
                        mode = activeViewMode,
                        onModeChange = { userViewModeName = it.name },
                        onDarkSurface = true,
                        testTagPrefix = "tasks_view_mode"
                    )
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
                    val tabs = listOf(
                        "ACTIVE" to "Aktif & Perbaikan",
                        "PENDING_QC" to "Menunggu QC",
                        "APPROVED" to "Disetujui QC",
                        "ALL" to "Semua"
                    )
                    items(tabs) { (key, label) ->
                        DarkFilterChip(
                            selected = statusFilter == key,
                            label = label,
                            onClick = { statusFilter = key }
                        )
                    }
                }
                HorizontalDivider(thickness = AppComponentSize.BorderHairline, color = AppColors.DividerSubtle)
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(AppSpacing.Md),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
            ) {
                if (filteredTasks.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "Belum Ada Tugas di Kategori Ini",
                            subtitle = "Ambil tahapan pekerjaan dari Antrean untuk mulai bekerja.",
                            icon = Icons.Outlined.Build
                        )
                    }
                } else if (activeViewMode == TableViewMode.HORIZONTAL_TABLE) {
                    item {
                        val taskColumns = remember {
                            listOf(
                                ResponsiveTableColumn("code", "Order & Sepatu", 126.dp),
                                ResponsiveTableColumn("stage", "Layanan & Tahap", 156.dp),
                                ResponsiveTableColumn("tech", "Teknisi", 110.dp),
                                ResponsiveTableColumn("status", "Status", 104.dp),
                                ResponsiveTableColumn("deadline", "Deadline", 88.dp, alignEnd = true),
                                ResponsiveTableColumn("wage", "Upah", 92.dp, alignEnd = true)
                            )
                        }
                        val taskRows = remember(filteredTasks) {
                            filteredTasks.map { task ->
                                ResponsiveTableRowData(
                                    key = task.id,
                                    item = task,
                                    cardTitle = "${task.orderNumber} • ${task.shoeCode}",
                                    cardSubtitle = "${task.serviceName} • ${task.stageName}",
                                    cardStatus = task.status,
                                    cells = listOf(
                                        ResponsiveTableCell("${task.orderNumber}\n${task.shoeCode}", AppColors.PrimaryHover, bold = true),
                                        ResponsiveTableCell("${task.serviceName}\nT${task.stageOrder}: ${task.stageName}", AppColors.TextPrimary),
                                        ResponsiveTableCell(task.technicianName ?: "-", AppColors.TextSecondary),
                                        ResponsiveTableCell(task.status, isStatusBadge = true),
                                        ResponsiveTableCell(Formatters.formatDate(task.deadlineMillis), AppColors.TextSecondary),
                                        ResponsiveTableCell(Formatters.formatRupiah(task.wageSnapshotRp), AppColors.Success, bold = true)
                                    )
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.Xs)) {
                            Text(
                                text = "Ketuk baris tugas untuk membuka detail pengerjaan, foto & kirim QC.",
                                style = MaterialTheme.typography.labelSmall,
                                color = AppColors.TextMuted
                            )
                            HorizontalScrollProductionTable(
                                columns = taskColumns,
                                rows = taskRows,
                                onRowClick = { task -> selectedAssignmentId = task.id },
                                testTagPrefix = "tasks_table"
                            )
                        }
                    }
                } else {
                    items(filteredTasks, key = { it.id }) { task ->
                        TaskListCard(
                            task = task,
                            onClick = { selectedAssignmentId = task.id }
                        )
                    }
                }
            }
        }
    }

    if (selectedAssignment != null) {
        val taskPhotos = uiState.photos.filter { it.assignmentId == selectedAssignment.id }
        val orderRefPhotos = uiState.orderPhotos.filter { it.orderId == selectedAssignment.orderId }
        val shoeRefPhotos = orderRefPhotos.filter { it.shoeId == selectedAssignment.shoeId }
        val primaryOrderPhoto = shoeRefPhotos.firstOrNull { it.isPrimary }
            ?: shoeRefPhotos.firstOrNull()
            ?: orderRefPhotos.firstOrNull { it.shoeId == null && it.isPrimary }
            ?: orderRefPhotos.firstOrNull { it.shoeId == null }
            ?: orderRefPhotos.firstOrNull()
        val shoeHistory = uiState.stageProgressHistory.filter { it.shoeId == selectedAssignment.shoeId }
        TaskDetailDialog(
            assignment = selectedAssignment,
            photos = taskPhotos,
            primaryOrderPhoto = primaryOrderPhoto,
            stageHistory = shoeHistory,
            technicians = uiState.technicians.filter { it.active },
            canReassign = uiState.isManager,
            onDismiss = { selectedAssignmentId = null },
            onStartTask = { onStartTask(selectedAssignment) },
            onUploadPhoto = { type, preparedPhoto, caption ->
                onUploadPhoto(selectedAssignment, type, preparedPhoto, caption)
            },
            onRetryWorkPhoto = onRetryWorkPhoto,
            onRetryOrderPhoto = onRetryOrderPhoto,
            onSubmitToQc = { workResult, notes ->
                val submitted = selectedAssignment
                onSubmitToQc(submitted, workResult, notes) {
                    selectedAssignmentId = null
                    stageWhatsAppAssignment = submitted
                }
            },
            onReassign = { tech, reason ->
                onReassignTask(selectedAssignment, tech, reason)
            },
            onPhotoClick = { previewPhoto = it },
            onOrderPhotoClick = { photo ->
                previewOrderPhoto = photo to "${selectedAssignment.orderNumber} • ${selectedAssignment.shoeCode}"
            },
            onOpenStageWhatsApp = {
                stageWhatsAppAssignment = selectedAssignment
            }
        )
    }

    if (previewPhoto != null) {
        val currentPreview = previewPhoto!!
        FullScreenPhotoDialog(
            photo = currentPreview,
            onRetryUpload = { onRetryWorkPhoto(currentPreview) },
            onDismiss = { previewPhoto = null }
        )
    }

    previewOrderPhoto?.let { (photo, orderNum) ->
        OrderPhotoFullScreenDialog(
            photo = photo,
            orderNumber = orderNum,
            onRetryUpload = { onRetryOrderPhoto(photo) },
            onDismiss = { previewOrderPhoto = null }
        )
    }

    stageWhatsAppAssignment?.let { asg ->
        val parentOrder = uiState.orders.firstOrNull { it.id == asg.orderId }
        val parentShoe = uiState.shoes.firstOrNull { it.id == asg.shoeId }
        StageWhatsAppUpdateDialog(
            assignment = asg,
            order = parentOrder,
            shoe = parentShoe,
            uiState = uiState,
            isFinalApproved = asg.status == AssignmentStatus.APPROVED.name &&
                parentShoe?.status == com.example.data.ShoeStatus.COMPLETED.name,
            onRecordWhatsAppLog = onRecordWhatsAppLog,
            onDismiss = { stageWhatsAppAssignment = null }
        )
    }
}

@Composable
private fun TaskListCard(
    task: WorkAssignment,
    onClick: () -> Unit
) {
    ReShoesCard(
        modifier = Modifier.testTag("task_card_${task.id}"),
        containerColor = AppColors.SurfacePrimary,
        borderColor = if (task.status == AssignmentStatus.REWORK.name)
            AppColors.Error.copy(alpha = 0.45f) else AppColors.BorderDefault,
        contentPadding = PaddingValues(14.dp),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${task.shoeCode} • ${task.stageName}",
                style = MaterialTheme.typography.titleMedium.tabular(),
                color = AppColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(AppSpacing.Xs))
            StatusBadge(status = task.status)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "${task.serviceName} • Teknisi: ${task.technicianName ?: "Belum ditugaskan"}",
            style = MaterialTheme.typography.bodySmall,
            color = AppColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (task.status == AssignmentStatus.REWORK.name && !task.qcRejectionReason.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Surface(
                color = AppColors.ErrorContainer,
                shape = RoundedCornerShape(AppRadius.Md),
                border = BorderStroke(1.dp, AppColors.Error.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Warning,
                        contentDescription = "Alasan Perbaikan",
                        tint = AppColors.Error,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Revisi QC (#${task.reworkCount}): ${task.qcRejectionReason}",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.Error
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Upah: ${Formatters.formatRupiah(task.wageSnapshotRp)}",
                style = MaterialTheme.typography.labelLarge.tabular(),
                color = AppColors.Success,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "${task.photoCount} foto • Ketuk kelola",
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = AppColors.TextMuted
            )
        }
    }
}

@Composable
private fun TaskDetailDialog(
    assignment: WorkAssignment,
    photos: List<WorkPhoto>,
    primaryOrderPhoto: OrderPhoto?,
    stageHistory: List<StageProgressHistory>,
    technicians: List<Technician>,
    canReassign: Boolean,
    onDismiss: () -> Unit,
    onStartTask: () -> Unit,
    onUploadPhoto: (PhotoType, PreparedWorkPhoto, String) -> Unit,
    onRetryWorkPhoto: (WorkPhoto) -> Unit,
    onRetryOrderPhoto: (OrderPhoto) -> Unit,
    onSubmitToQc: (String, String) -> Unit,
    onReassign: (Technician, String) -> Unit,
    onPhotoClick: (WorkPhoto) -> Unit,
    onOrderPhotoClick: (OrderPhoto) -> Unit,
    onOpenStageWhatsApp: () -> Unit
) {
    val context = LocalContext.current
    var workResult by remember(assignment.id) { mutableStateOf(assignment.workResult.orEmpty()) }
    var workResultError by remember(assignment.id) { mutableStateOf(false) }
    var workNotes by remember(assignment.id) { mutableStateOf(assignment.workNotes ?: "") }
    var selectedPhotoType by remember { mutableStateOf(PhotoType.BEFORE) }
    var showReassignDialog by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var photoStatusMsg by remember { mutableStateOf<String?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val caption = "${selectedPhotoType.labelId} - ${assignment.stageName}"
            when (val res = OrderPhotoStorage.validateAndPrepareWorkPhotoFromUri(context, uri, caption)) {
                is OrderPhotoStorage.WorkPhotoValidationResult.Valid -> {
                    onUploadPhoto(selectedPhotoType, res.photo, caption)
                    photoStatusMsg = null
                }
                is OrderPhotoStorage.WorkPhotoValidationResult.Invalid -> {
                    photoStatusMsg = res.message
                }
            }
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            val caption = "${selectedPhotoType.labelId} - ${assignment.stageName}"
            when (val res = OrderPhotoStorage.validateAndPrepareWorkPhotoFromUri(context, uri, caption)) {
                is OrderPhotoStorage.WorkPhotoValidationResult.Valid -> {
                    onUploadPhoto(selectedPhotoType, res.photo, caption)
                    photoStatusMsg = null
                }
                is OrderPhotoStorage.WorkPhotoValidationResult.Invalid -> {
                    photoStatusMsg = res.message
                }
            }
        }
    }

    fun launchCameraCapture() {
        val dir = File(context.cacheDir, "photos").apply { mkdirs() }
        val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        pendingCameraUri = uri
        takePictureLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraCapture()
        } else {
            photoStatusMsg = "Izin kamera ditolak. Anda tetap dapat memilih foto melalui Galeri."
        }
    }

    val hasBefore = photos.any { it.photoType == PhotoType.BEFORE.name }
    val hasProcess = photos.any { it.photoType == PhotoType.PROCESS.name }
    val hasAfter = photos.any { it.photoType == PhotoType.AFTER.name }
    val canWork = assignment.status in listOf(
        AssignmentStatus.CLAIMED.name,
        AssignmentStatus.IN_PROGRESS.name,
        AssignmentStatus.REWORK.name
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.ModalBackground,
        titleContentColor = AppColors.TextPrimary,
        textContentColor = AppColors.TextSecondary,
        shape = RoundedCornerShape(AppRadius.Modal),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${assignment.shoeCode} — ${assignment.stageName}",
                        style = MaterialTheme.typography.titleLarge.tabular(),
                        color = AppColors.TextPrimary
                    )
                    Text(
                        text = "${assignment.serviceName} • ${Formatters.formatRupiah(assignment.wageSnapshotRp)}",
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = AppColors.TextSecondary
                    )
                }
                Spacer(Modifier.width(AppSpacing.Xs))
                StatusBadge(status = assignment.status)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
            ) {
                if (assignment.status == AssignmentStatus.REWORK.name && !assignment.qcRejectionReason.isNullOrBlank()) {
                    Surface(
                        color = AppColors.ErrorContainer,
                        shape = RoundedCornerShape(AppRadius.Md),
                        border = BorderStroke(1.dp, AppColors.Error.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Catatan Revisi QC: ${assignment.qcRejectionReason}\n(Perbaikan tidak otomatis menambah upah)",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.Error,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                // Initial POS Order Shoe Reference Photo
                Surface(
                    color = AppColors.SurfaceSecondary,
                    shape = RoundedCornerShape(AppRadius.Lg),
                    border = BorderStroke(1.dp, AppColors.BorderDefault),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OrderPhotoThumbnailBox(
                            photo = primaryOrderPhoto,
                            size = 56.dp,
                            onClick = primaryOrderPhoto?.let { p -> { onOrderPhotoClick(p) } },
                            onRetryUpload = primaryOrderPhoto?.let { p -> { onRetryOrderPhoto(p) } }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Referensi Foto Kondisi Awal POS",
                                style = MaterialTheme.typography.labelLarge,
                                color = AppColors.TextPrimary
                            )
                            Text(
                                text = if (primaryOrderPhoto != null) "Ketuk thumbnail untuk memperbesar foto kondisi awal sepatu."
                                else "Foto awal tidak tersedia untuk order lama.",
                                style = MaterialTheme.typography.labelSmall,
                                color = AppColors.TextMuted
                            )
                        }
                    }
                }

                // Optional Photo Documentation Checklist
                Surface(
                    color = AppColors.SurfaceSecondary,
                    shape = RoundedCornerShape(AppRadius.Lg),
                    border = BorderStroke(1.dp, AppColors.BorderDefault),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Dokumentasi Foto Tahap (Opsional)", style = MaterialTheme.typography.titleMedium, color = AppColors.TextPrimary)
                        Text(
                            text = "• Sebelum: ${if (hasBefore) "Tersimpan" else "Opsional"}\n" +
                                "• Proses: ${if (hasProcess) "Tersimpan" else "Opsional"}\n" +
                                "• Sesudah: ${if (hasAfter) "Tersimpan" else "Opsional"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.TextSecondary
                        )
                    }
                }

                if (canWork) {
                    if (assignment.status == AssignmentStatus.CLAIMED.name || assignment.status == AssignmentStatus.REWORK.name) {
                        PrimaryButton(
                            text = if (assignment.status == AssignmentStatus.REWORK.name) "Mulai Perbaikan" else "Mulai Pengerjaan",
                            icon = Icons.Outlined.PlayArrow,
                            onClick = onStartTask,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("start_task_button")
                        )
                    }

                    Text("Unggah Foto Dokumentasi (Opsional)", style = MaterialTheme.typography.titleMedium, color = AppColors.TextPrimary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf(PhotoType.BEFORE, PhotoType.PROCESS, PhotoType.AFTER)) { type ->
                            DarkFilterChip(
                                selected = selectedPhotoType == type,
                                label = type.name,
                                onClick = { selectedPhotoType = type }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)) {
                        SecondaryButton(
                            text = "Kamera",
                            icon = Icons.Outlined.CameraAlt,
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CAMERA
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) launchCameraCapture()
                                else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("capture_camera_button")
                        )
                        SecondaryButton(
                            text = "Galeri",
                            icon = Icons.Outlined.PhotoLibrary,
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pick_gallery_button")
                        )
                    }
                    if (photoStatusMsg != null) {
                        Text(photoStatusMsg!!, style = MaterialTheme.typography.labelSmall, color = AppColors.Error)
                    }
                }

                if (photos.isNotEmpty()) {
                    Text("Foto Terunggah (${photos.size})", style = MaterialTheme.typography.titleMedium, color = AppColors.TextPrimary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(photos, key = { it.id }) { p ->
                            WorkPhotoThumbnail(
                                photo = p,
                                onRetryUpload = { onRetryWorkPhoto(p) },
                                onClick = { onPhotoClick(p) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = workResult,
                    onValueChange = {
                        workResult = it
                        workResultError = false
                    },
                    label = { Text("Ringkasan hasil pengerjaan") },
                    placeholder = { Text("Jelaskan hasil pekerjaan sebelum dikirim ke QC...") },
                    enabled = canWork,
                    minLines = 2,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth()
                )
                if (workResultError) {
                    Text(
                        text = "Ringkasan minimal 8 karakter diperlukan untuk mengirim ke QC.",
                        style = MaterialTheme.typography.labelSmall,
                        color = AppColors.Error
                    )
                }

                OutlinedTextField(
                    value = workNotes,
                    onValueChange = { workNotes = it },
                    label = { Text("Catatan Teknisi") },
                    placeholder = { Text("Tulis detail pengerjaan atau kondisi sepatu...") },
                    enabled = canWork,
                    minLines = 2,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth()
                )

                // WhatsApp Stage Notification Trigger (Decoupled from task save)
                SecondaryButton(
                    text = "Kirim Update Tahap via WhatsApp",
                    icon = Icons.Outlined.Chat,
                    onClick = onOpenStageWhatsApp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("task_send_stage_wa_button")
                )

                if (stageHistory.isNotEmpty()) {
                    Surface(
                        color = AppColors.SurfaceSecondary,
                        shape = RoundedCornerShape(AppRadius.Md),
                        border = BorderStroke(1.dp, AppColors.BorderDefault),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.History,
                                    contentDescription = null,
                                    tint = AppColors.TextSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Riwayat Tahap Sepatu (${stageHistory.size})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = AppColors.TextPrimary
                                )
                            }
                            stageHistory.take(4).forEach { h ->
                                Text(
                                    text = "• ${h.stageName}: ${h.previousStatus} -> ${h.newStatus} (${h.actorName}, ${Formatters.formatDateTime(h.createdAt)})",
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = AppColors.TextMuted
                                )
                            }
                        }
                    }
                }

                if (
                    canReassign &&
                    technicians.size > 1 &&
                    assignment.status in listOf(
                        AssignmentStatus.WAITING.name,
                        AssignmentStatus.CLAIMED.name,
                        AssignmentStatus.REWORK.name
                    )
                ) {
                    TextButton(
                        onClick = { showReassignDialog = true },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SwapHoriz,
                            contentDescription = null,
                            tint = AppColors.PrimaryHover,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Alihkan ke Teknisi Lain", color = AppColors.PrimaryHover)
                    }
                }
            }
        },
        confirmButton = {
            if (assignment.status in listOf(AssignmentStatus.IN_PROGRESS.name, AssignmentStatus.REWORK.name)) {
                PrimaryButton(
                    text = "Kirim ke QC",
                    icon = Icons.Outlined.Send,
                    onClick = {
                        if (workResult.trim().length < 8) {
                            workResultError = true
                        } else {
                            onSubmitToQc(workResult.trim(), workNotes)
                        }
                    },
                    modifier = Modifier.testTag("submit_to_qc_button")
                )
            } else {
                PrimaryButton(
                    text = "Selesai",
                    icon = Icons.Outlined.CheckCircle,
                    onClick = onDismiss
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup", color = AppColors.TextSecondary)
            }
        }
    )

    if (showReassignDialog) {
        var targetTechId by remember { mutableStateOf(technicians.firstOrNull { it.id != assignment.technicianId }?.id ?: "") }
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showReassignDialog = false },
            containerColor = AppColors.ModalBackground,
            shape = RoundedCornerShape(AppRadius.Modal),
            title = { Text("Alihkan Pekerjaan", style = MaterialTheme.typography.titleLarge, color = AppColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    technicians.forEach { t ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = targetTechId == t.id,
                                onClick = { targetTechId = t.id },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = AppColors.Primary,
                                    unselectedColor = AppColors.TextMuted
                                )
                            )
                            Text(t.name, style = MaterialTheme.typography.bodyMedium, color = AppColors.TextPrimary)
                        }
                    }
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Alasan Pengalihan (Wajib)") },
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
                        val chosen = technicians.firstOrNull { it.id == targetTechId }
                        if (chosen != null && reason.trim().length >= 3) {
                            onReassign(chosen, reason)
                            showReassignDialog = false
                        }
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { showReassignDialog = false }) {
                    Text("Batal", color = AppColors.TextSecondary)
                }
            }
        )
    }
}
