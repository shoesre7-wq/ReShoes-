package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.Order
import com.example.data.OrderPaymentStatus
import com.example.data.OrderStatus
import com.example.data.PrinterConnectionType
import com.example.data.PrinterReceiptSettings
import com.example.data.ReceiptFontSize
import com.example.data.Shoe
import com.example.data.WhatsAppDeliveryStatus
import com.example.data.WhatsAppMessageLog
import com.example.data.WhatsAppTemplate
import com.example.data.WhatsAppTemplateKey
import com.example.ui.ReShoesUiState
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
import com.example.util.PairedBluetoothPrinter
import com.example.util.ReceiptPrintService
import com.example.util.WhatsAppService
import kotlinx.coroutines.launch

@Composable
fun PosPrinterWhatsAppScreen(
    uiState: ReShoesUiState,
    onSavePrinterSettings: (PrinterReceiptSettings, () -> Unit) -> Unit,
    onSaveWhatsAppTemplate: (WhatsAppTemplate, () -> Unit) -> Unit,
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
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    if (!uiState.isManager) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(AppColors.Background)
        ) {
            ReShoesTopBar(title = "Printer & WhatsApp", onBack = onBack)
            EmptyStateCard(
                title = "Khusus Owner & Admin",
                subtitle = "Pengaturan printer thermal, template kwitansi, dan template WhatsApp hanya dapat diakses oleh Owner atau Admin.",
                icon = Icons.Outlined.Lock,
                modifier = Modifier.padding(AppSpacing.Md)
            )
        }
        return
    }

    var activeTab by remember { mutableIntStateOf(0) } // 0 = Printer & Kwitansi, 1 = Template WA, 2 = Log WA
    var editingTemplate by remember { mutableStateOf<WhatsAppTemplate?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppColors.Background)
    ) {
        ReShoesTopBar(
            title = "Printer Thermal & WhatsApp",
            subtitle = "Kwitansi 58/80mm, template WA & log pengiriman",
            onBack = onBack
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(AppColors.SurfacePrimary)
                .padding(horizontal = AppSpacing.Md, vertical = AppSpacing.Xs),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DarkFilterChip(
                selected = activeTab == 0,
                label = "Printer & Kwitansi",
                onClick = { activeTab = 0 },
                modifier = Modifier.testTag("tab_printer_settings")
            )
            DarkFilterChip(
                selected = activeTab == 1,
                label = "Template WA (${uiState.whatsAppTemplates.size})",
                onClick = { activeTab = 1 },
                modifier = Modifier.testTag("tab_wa_templates")
            )
            DarkFilterChip(
                selected = activeTab == 2,
                label = "Log WA (${uiState.whatsAppMessageLogs.size})",
                onClick = { activeTab = 2 },
                modifier = Modifier.testTag("tab_wa_logs")
            )
        }
        HorizontalDivider(thickness = AppComponentSize.BorderHairline, color = AppColors.DividerSubtle)

        when (activeTab) {
            0 -> PrinterAndReceiptConfigTab(
                currentSettings = uiState.printerReceiptSettings,
                cashierName = uiState.currentUserName,
                onSave = onSavePrinterSettings
            )
            1 -> WhatsAppTemplatesTab(
                templates = uiState.whatsAppTemplates,
                onEditTemplate = { editingTemplate = it }
            )
            else -> WhatsAppLogsTab(
                logs = uiState.whatsAppMessageLogs,
                onRecordWhatsAppLog = onRecordWhatsAppLog
            )
        }
    }

    editingTemplate?.let { tpl ->
        EditWhatsAppTemplateDialog(
            template = tpl,
            onDismiss = { editingTemplate = null },
            onSave = { updated ->
                onSaveWhatsAppTemplate(updated) {
                    editingTemplate = null
                }
            }
        )
    }
}

@Composable
private fun PrinterAndReceiptConfigTab(
    currentSettings: PrinterReceiptSettings,
    cashierName: String,
    onSave: (PrinterReceiptSettings, () -> Unit) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var draft by remember(currentSettings) { mutableStateOf(currentSettings) }
    var pairedPrinters by remember { mutableStateOf<List<PairedBluetoothPrinter>>(emptyList()) }
    var btStatusMsg by remember { mutableStateOf<String?>(null) }
    var testPrintStatus by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var isTestingPrint by remember { mutableStateOf(false) }

    fun scanPairedBluetooth() {
        val result = ReceiptPrintService.listPairedBluetoothPrinters(context)
        result.onSuccess { devices ->
            pairedPrinters = devices
            btStatusMsg = if (devices.isEmpty()) {
                "Tidak ada perangkat Bluetooth yang sudah dipasangkan. Pasangkan printer thermal terlebih dahulu melalui Pengaturan Bluetooth Android."
            } else {
                "${devices.size} perangkat Bluetooth terpasang ditemukan. Pilih printer thermal Anda."
            }
        }.onFailure { err ->
            btStatusMsg = err.localizedMessage ?: "Gagal membaca perangkat Bluetooth."
        }
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            scanPairedBluetooth()
        } else {
            btStatusMsg = "Izin BLUETOOTH_CONNECT ditolak. Anda tetap dapat menggunakan mode Android Print."
        }
    }

    val previewSampleOrder = remember {
        Order(
            id = "sample_preview",
            orderNumber = "RS-2026-0001",
            customerName = "Budi Santoso",
            customerPhone = "081234567890",
            notes = "Noda di toebox kiri",
            status = OrderStatus.IN_PROGRESS.name,
            totalShoes = 1,
            posSubtotalRp = 85_000L,
            totalBillRp = 85_000L,
            downPaymentRp = 50_000L,
            amountPaidRp = 50_000L,
            paymentStatus = OrderPaymentStatus.DP.name,
            paymentMethod = "QRIS",
            deadlineMillis = System.currentTimeMillis() + 3L * 24L * 3600L * 1000L
        )
    }
    val previewSampleShoes = remember {
        listOf(
            Shoe(
                id = "s1",
                shoeCode = "SH-001",
                brand = "Nike",
                model = "Air Force 1",
                serviceName = "Deep Clean",
                posPriceRp = 85_000L
            )
        )
    }
    val liveReceiptPreview = remember(draft, cashierName) {
        ReceiptPrintService.buildPlainTextReceipt(
            order = previewSampleOrder,
            shoes = previewSampleShoes,
            settings = draft,
            cashierName = cashierName,
            isReprint = false
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(AppSpacing.Md),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Md)
    ) {
        item {
            ReShoesCard(contentPadding = PaddingValues(14.dp)) {
                SectionHeader(
                    title = "Koneksi Mini Thermal Printer",
                    subtitle = "Pilih metode cetak sesuai perangkat workshop"
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrinterConnectionType.entries.forEach { mode ->
                        DarkFilterChip(
                            selected = draft.connectionEnum == mode,
                            label = if (mode == PrinterConnectionType.ANDROID_PRINT) "Android Print" else "Bluetooth ESC/POS",
                            onClick = { draft = draft.copy(connectionType = mode.name) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = draft.connectionEnum.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.TextSecondary
                )

                if (draft.connectionEnum == PrinterConnectionType.BLUETOOTH_ESCPOS) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        color = AppColors.SurfaceSecondary,
                        shape = RoundedCornerShape(AppRadius.Md),
                        border = BorderStroke(1.dp, AppColors.BorderDefault),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (draft.bluetoothDeviceAddress.isNotBlank()) {
                                    "Printer Terpilih: ${draft.bluetoothDeviceName} (${draft.bluetoothDeviceAddress})"
                                } else {
                                    "Belum ada printer Bluetooth terpilih."
                                },
                                style = MaterialTheme.typography.labelMedium.tabular(),
                                color = if (draft.bluetoothDeviceAddress.isNotBlank()) AppColors.PrimaryHover else AppColors.Warning
                            )
                            Text(
                                text = "Status fisik printer (menyala / kertas habis) diverifikasi secara jujur saat koneksi RFCOMM cetak dijalankan.",
                                style = MaterialTheme.typography.labelSmall,
                                color = AppColors.TextMuted
                            )
                            SecondaryButton(
                                text = "Cari Printer Bluetooth Terpasang",
                                icon = Icons.Outlined.Bluetooth,
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                                        !ReceiptPrintService.hasBluetoothConnectPermission(context)
                                    ) {
                                        btPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                                    } else {
                                        scanPairedBluetooth()
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("scan_bt_printers_button")
                            )
                            if (btStatusMsg != null) {
                                Text(
                                    text = btStatusMsg!!,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AppColors.TextSecondary
                                )
                            }
                            if (pairedPrinters.isNotEmpty()) {
                                pairedPrinters.forEach { dev ->
                                    val selected = draft.bluetoothDeviceAddress == dev.address
                                    Surface(
                                        color = if (selected) AppColors.PrimaryTint else AppColors.SurfacePrimary,
                                        shape = RoundedCornerShape(AppRadius.Md),
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) AppColors.Primary else AppColors.BorderDefault
                                        ),
                                        onClick = {
                                            draft = draft.copy(
                                                bluetoothDeviceName = dev.name,
                                                bluetoothDeviceAddress = dev.address
                                            )
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = dev.name,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = AppColors.TextPrimary
                                                )
                                                Text(
                                                    text = dev.address,
                                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                                    color = AppColors.TextMuted
                                                )
                                            }
                                            if (selected) {
                                                StatusBadge(status = "APPROVED", labelOverride = "Dipilih")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("Ukuran Kertas Thermal", style = MaterialTheme.typography.labelLarge, color = AppColors.TextPrimary)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(58, 80).forEach { mm ->
                        DarkFilterChip(
                            selected = draft.paperWidthMm == mm,
                            label = "$mm mm",
                            onClick = { draft = draft.copy(paperWidthMm = mm) }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text("Ukuran Font & Jumlah Salinan", style = MaterialTheme.typography.labelLarge, color = AppColors.TextPrimary)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ReceiptFontSize.entries) { fs ->
                        DarkFilterChip(
                            selected = draft.fontSizeEnum == fs,
                            label = fs.labelId,
                            onClick = { draft = draft.copy(fontSize = fs.name) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 2, 3).forEach { c ->
                        DarkFilterChip(
                            selected = draft.copies == c,
                            label = "$c Salinan",
                            onClick = { draft = draft.copy(copies = c) }
                        )
                    }
                }
            }
        }

        item {
            ReShoesCard(contentPadding = PaddingValues(14.dp)) {
                SectionHeader(
                    title = "Kustomisasi Template Kwitansi",
                    subtitle = "Konten kwitansi mengikuti nilai transaksi POS tersimpan"
                )
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draft.businessName,
                        onValueChange = { draft = draft.copy(businessName = it) },
                        label = { Text("Nama Usaha") },
                        singleLine = true,
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = draft.tagline,
                        onValueChange = { draft = draft.copy(tagline = it) },
                        label = { Text("Tagline") },
                        singleLine = true,
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = draft.addressContact,
                        onValueChange = { draft = draft.copy(addressContact = it) },
                        label = { Text("Alamat / Kontak Workshop") },
                        maxLines = 2,
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = draft.receiptTitle,
                        onValueChange = { draft = draft.copy(receiptTitle = it) },
                        label = { Text("Judul Kwitansi") },
                        singleLine = true,
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = draft.policyNotes,
                        onValueChange = { draft = draft.copy(policyNotes = it) },
                        label = { Text("Catatan Kebijakan / Ketentuan") },
                        minLines = 2,
                        maxLines = 4,
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = draft.closingMessage,
                        onValueChange = { draft = draft.copy(closingMessage = it) },
                        label = { Text("Pesan Penutup") },
                        minLines = 2,
                        maxLines = 4,
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.fillMaxWidth()
                    )

                    ToggleRow("Tampilkan Logo Siluet ReShoes di Kwitansi", draft.showLogo) {
                        draft = draft.copy(showLogo = it)
                    }
                    ToggleRow("Tampilkan Nomor HP Pelanggan", draft.showCustomerPhone) {
                        draft = draft.copy(showCustomerPhone = it)
                    }
                    ToggleRow("Tampilkan Nama Admin / Kasir", draft.showCashierName) {
                        draft = draft.copy(showCashierName = it)
                    }
                    ToggleRow("Tampilkan Estimasi Target Selesai", draft.showDeadlineEstimate) {
                        draft = draft.copy(showDeadlineEstimate = it)
                    }
                }
            }
        }

        item {
            ReShoesCard(contentPadding = PaddingValues(14.dp)) {
                SectionHeader(
                    title = "Pratinjau & Uji Cetak",
                    subtitle = "Contoh format kertas ${draft.paperWidthMm}mm"
                )
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = Color(0xFFF8FAFC),
                    shape = RoundedCornerShape(AppRadius.Md),
                    border = BorderStroke(1.dp, AppColors.BorderStrong),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp)
                    ) {
                        if (draft.showLogo) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_reshoes_receipt_silhouette),
                                contentDescription = "Logo Siluet Kwitansi ReShoes",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .width(if (draft.paperWidthMm >= 80) 136.dp else 112.dp)
                                    .height(82.dp)
                            )
                            Spacer(Modifier.height(6.dp))
                        }
                        Text(
                            text = liveReceiptPreview,
                            fontFamily = FontFamily.Monospace,
                            fontSize = if (draft.paperWidthMm >= 80) 9.sp else 10.sp,
                            lineHeight = 13.sp,
                            color = Color(0xFF0F172A)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SecondaryButton(
                        text = if (isTestingPrint) "Menguji..." else "Test Print",
                        icon = Icons.Outlined.Print,
                        enabled = !isTestingPrint,
                        onClick = {
                            isTestingPrint = true
                            scope.launch {
                                val res = ReceiptPrintService.printTestPage(context, draft)
                                isTestingPrint = false
                                testPrintStatus = res.success to res.message
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("printer_test_print_button")
                    )
                    PrimaryButton(
                        text = "Simpan",
                        icon = Icons.Outlined.Save,
                        onClick = { onSave(draft) {} },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("printer_save_settings_button")
                    )
                }
                testPrintStatus?.let { (ok, msg) ->
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = if (ok) AppColors.SuccessContainer else AppColors.ErrorContainer,
                        shape = RoundedCornerShape(AppRadius.Md),
                        border = BorderStroke(1.dp, (if (ok) AppColors.Success else AppColors.Error).copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (ok) Icons.Outlined.Info else Icons.Outlined.Warning,
                                contentDescription = null,
                                tint = if (ok) AppColors.Success else AppColors.Error,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (ok) AppColors.Success else AppColors.Error
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = AppColors.TextPrimary,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = AppColors.TextInverted,
                checkedTrackColor = AppColors.Primary,
                uncheckedThumbColor = AppColors.TextSecondary,
                uncheckedTrackColor = AppColors.SurfaceElevated
            )
        )
    }
}

@Composable
private fun WhatsAppTemplatesTab(
    templates: List<WhatsAppTemplate>,
    onEditTemplate: (WhatsAppTemplate) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(AppSpacing.Md),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
    ) {
        item {
            Surface(
                color = AppColors.SurfaceSecondary,
                shape = RoundedCornerShape(AppRadius.Md),
                border = BorderStroke(1.dp, AppColors.BorderDefault),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Placeholder didukung: {{nama_pelanggan}}, {{nomor_order}}, {{tanggal_order}}, {{total_transaksi}}, {{status_pembayaran}}, {{daftar_layanan}}, {{nama_sepatu}}, {{nama_layanan}}, {{nama_tahap}}.",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppColors.TextSecondary,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
        items(templates, key = { it.templateKey }) { tpl ->
            ReShoesCard(
                contentPadding = PaddingValues(14.dp),
                onClick = { onEditTemplate(tpl) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tpl.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = AppColors.TextPrimary
                        )
                        Text(
                            text = tpl.templateKey,
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = AppColors.TextMuted
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (tpl.requireAdminApproval) {
                            StatusBadge(status = "PENDING_QC", labelOverride = "Perlu Admin")
                        }
                        StatusBadge(
                            status = if (tpl.active) "APPROVED" else "REJECTED",
                            labelOverride = if (tpl.active) "Aktif" else "Nonaktif"
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = tpl.body,
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.TextSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    SecondaryButton(
                        text = "Edit Template",
                        icon = Icons.Outlined.Edit,
                        onClick = { onEditTemplate(tpl) },
                        modifier = Modifier.testTag("edit_wa_tpl_${tpl.templateKey}")
                    )
                }
            }
        }
    }
}

@Composable
private fun EditWhatsAppTemplateDialog(
    template: WhatsAppTemplate,
    onDismiss: () -> Unit,
    onSave: (WhatsAppTemplate) -> Unit
) {
    var title by remember(template.templateKey) { mutableStateOf(template.title) }
    var body by remember(template.templateKey) { mutableStateOf(template.body) }
    var active by remember(template.templateKey) { mutableStateOf(template.active) }
    var requireAdminApproval by remember(template.templateKey) { mutableStateOf(template.requireAdminApproval) }

    val renderedPreview = remember(body) {
        WhatsAppService.renderTemplate(
            templateBody = body,
            placeholders = mapOf(
                "nama_pelanggan" to "Budi Santoso",
                "nomor_order" to "RS-2026-0001",
                "tanggal_order" to Formatters.formatDateTime(System.currentTimeMillis()),
                "total_transaksi" to "Rp85.000",
                "status_pembayaran" to "DP / Sebagian",
                "daftar_layanan" to "1. Nike Air Force 1 — Deep Clean (Rp85.000)",
                "nama_sepatu" to "Nike Air Force 1",
                "nama_layanan" to "Deep Clean",
                "nama_tahap" to "Persiapan & Pembersihan"
            )
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.ModalBackground,
        shape = RoundedCornerShape(AppRadius.Modal),
        title = {
            Text(
                text = "Edit Template WhatsApp",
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
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Judul Template") },
                    singleLine = true,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Isi Template Pesan") },
                    minLines = 6,
                    maxLines = 10,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth()
                )
                ToggleRow("Aktifkan Template Ini", active) { active = it }
                if (template.templateKey != WhatsAppTemplateKey.RECEIPT_POS.name) {
                    ToggleRow("Wajib Persetujuan Admin (jika dipicu Teknisi)", requireAdminApproval) {
                        requireAdminApproval = it
                    }
                }
                Text("Pratinjau Hasil Render", style = MaterialTheme.typography.labelLarge, color = AppColors.PrimaryHover)
                Surface(
                    color = AppColors.SurfaceSecondary,
                    shape = RoundedCornerShape(AppRadius.Md),
                    border = BorderStroke(1.dp, AppColors.BorderDefault),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = renderedPreview,
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextPrimary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        },
        confirmButton = {
            PrimaryButton(
                text = "Simpan",
                icon = Icons.Outlined.Save,
                enabled = title.isNotBlank() && body.isNotBlank(),
                onClick = {
                    onSave(
                        template.copy(
                            title = title.trim(),
                            body = body.trim(),
                            active = active,
                            requireAdminApproval = requireAdminApproval
                        )
                    )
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

@Composable
private fun WhatsAppLogsTab(
    logs: List<WhatsAppMessageLog>,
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
    ) -> Unit
) {
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(AppSpacing.Md),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
    ) {
        if (logs.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "Belum Ada Riwayat Pengiriman WhatsApp",
                    subtitle = "Setiap pengiriman kwitansi POS atau notifikasi progres tahap akan tercatat secara jujur di sini.",
                    icon = Icons.Outlined.History
                )
            }
        } else {
            items(logs, key = { it.id }) { log ->
                val statusBadgeKey = when (log.deliveryStatus) {
                    WhatsAppDeliveryStatus.OPENED_IN_WHATSAPP -> "APPROVED"
                    WhatsAppDeliveryStatus.PENDING_APPROVAL -> "PENDING_QC"
                    WhatsAppDeliveryStatus.FAILED -> "REJECTED"
                    WhatsAppDeliveryStatus.NOT_SENT -> "WAITING"
                }
                ReShoesCard(contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${log.orderNumber} • +${log.recipientPhone.ifBlank { "-" }}",
                                style = MaterialTheme.typography.titleMedium.tabular(),
                                color = AppColors.TextPrimary
                            )
                            Text(
                                text = "${log.templateKey}${if (log.isResend) " • KIRIM ULANG" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = AppColors.PrimaryHover
                            )
                        }
                        StatusBadge(
                            status = statusBadgeKey,
                            labelOverride = log.deliveryStatus.labelId
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = log.messageBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextSecondary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!log.errorMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Catatan error: ${log.errorMessage}",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppColors.Error
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${log.sentByName} • ${Formatters.formatDateTime(log.createdAt)}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = AppColors.TextMuted,
                            modifier = Modifier.weight(1f)
                        )
                        SecondaryButton(
                            text = if (log.deliveryStatus == WhatsAppDeliveryStatus.PENDING_APPROVAL) "Setujui & Buka WA" else "Kirim Ulang",
                            icon = if (log.deliveryStatus == WhatsAppDeliveryStatus.PENDING_APPROVAL) Icons.Outlined.Chat else Icons.Outlined.Refresh,
                            onClick = {
                                val res = WhatsAppService.openWhatsAppWithText(context, log.recipientPhone, log.messageBody)
                                onRecordWhatsAppLog(
                                    log.eventKey,
                                    log.orderId,
                                    log.orderNumber,
                                    log.shoeId,
                                    log.stageCode,
                                    log.templateKey,
                                    res.normalizedPhone,
                                    log.messageBody,
                                    log.attachmentPath,
                                    res.status,
                                    log.deliveryStatus != WhatsAppDeliveryStatus.PENDING_APPROVAL,
                                    res.errorDetail,
                                    res.userMessage
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}
