package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Warning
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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.data.CatalogInventoryResolver
import com.example.data.DefaultInventoryCatalog
import com.example.data.FinancialCategory
import com.example.data.InventoryItem
import com.example.data.MasterServiceItem
import com.example.data.NewShoeInput
import com.example.data.Order
import com.example.data.OrderPaymentStatus
import com.example.data.OrderPhoto
import com.example.data.OrderSource
import com.example.data.PendingOrderPhoto
import com.example.data.PosOrderBillingInput
import com.example.data.ReShoesMasterCatalog
import com.example.data.ServiceCode
import com.example.data.ServiceStageConfig
import com.example.data.ServiceTemplate
import com.example.data.Shoe
import com.example.data.WhatsAppDeliveryStatus
import com.example.ui.ReShoesUiState
import com.example.ui.components.DestructiveButton
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.GoldAccentButton
import com.example.ui.components.PrimaryButton
import com.example.ui.components.ReShoesCard
import com.example.ui.components.ReShoesTopBar
import com.example.ui.components.SecondaryButton
import com.example.ui.components.ShoeQrCodeDialog
import com.example.ui.components.StatusBadge
import com.example.ui.components.reShoesInputColors
import com.example.ui.theme.AppColors
import com.example.ui.theme.AppComponentSize
import com.example.ui.theme.AppRadius
import com.example.ui.theme.AppSpacing
import com.example.ui.theme.tabular
import com.example.util.Formatters
import com.example.util.OrderPhotoStorage
import java.io.File

@Composable
fun OrdersScreen(
    uiState: ReShoesUiState,
    onOpenNewOrder: () -> Unit,
    onRecordOrderPayment: (Order, Long, String, () -> Unit) -> Unit,
    onUpdateShoeFinancials: (Shoe, Long, Long, () -> Unit) -> Unit,
    onAddPhotosToOrder: (Context, Order, Shoe?, List<PendingOrderPhoto>) -> Unit,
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
    onRetryOrderPhoto: (OrderPhoto) -> Unit = {},
    onDeleteOrder: (Order, () -> Unit) -> Unit = { _, _ -> },
    onOpenMonthlyReset: () -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }
    val context = LocalContext.current

    var searchQuery by remember { mutableStateOf("") }
    var showArchived by remember { mutableStateOf(false) }
    var visibleCount by remember(searchQuery, showArchived) { mutableIntStateOf(20) }
    var photoAddError by remember { mutableStateOf<String?>(null) }
    var selectedQrShoe by remember { mutableStateOf<Shoe?>(null) }
    var paymentOrder by remember { mutableStateOf<Order?>(null) }
    var editingFinancialShoe by remember { mutableStateOf<Shoe?>(null) }
    var receiptDialogOrder by remember { mutableStateOf<Order?>(null) }
    var orderToDelete by remember { mutableStateOf<Order?>(null) }
    var fullScreenPhotoPair by remember { mutableStateOf<Pair<OrderPhoto, String>?>(null) }
    var targetOrderShoeForAddPhoto by remember { mutableStateOf<Pair<Order, Shoe?>?>(null) }

    val addPhotoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val targetPair = targetOrderShoeForAddPhoto
        if (uri != null && targetPair != null) {
            val (targetOrder, targetShoe) = targetPair
            val existingForOrder = uiState.orderPhotos.filter { it.orderId == targetOrder.id }
            val hasExistingForTarget = existingForOrder.any { photo ->
                if (targetShoe != null) photo.shoeId == targetShoe.id else photo.shoeId == null
            }
            val caption = if (targetShoe != null) {
                "${targetShoe.shoeCode} ${targetShoe.brand}".trim()
            } else {
                "Foto Tambahan Order ${targetOrder.orderNumber}"
            }
            when (
                val res = OrderPhotoStorage.validateAndPrepareFromUri(
                    context = context,
                    uri = uri,
                    isPrimary = !hasExistingForTarget,
                    caption = caption
                )
            ) {
                is OrderPhotoStorage.ValidationResult.Valid -> {
                    val limitError = OrderPhotoStorage.validateTransactionPhotoLimits(
                        existingCount = existingForOrder.size,
                        existingTotalBytes = existingForOrder.sumOf { it.fileSizeBytes.coerceAtLeast(0L) },
                        newPhotoSizes = listOf(res.photo.fileSizeBytes)
                    )
                    if (limitError != null) {
                        photoAddError = limitError
                    } else {
                        photoAddError = null
                        onAddPhotosToOrder(context.applicationContext, targetOrder, targetShoe, listOf(res.photo))
                    }
                }
                is OrderPhotoStorage.ValidationResult.Invalid -> {
                    photoAddError = res.message
                }
            }
        }
        targetOrderShoeForAddPhoto = null
    }

    val displayedOrders = remember(uiState.orders, searchQuery, showArchived) {
        uiState.orders
            .filter { showArchived || !it.archived }
            .filter { ord ->
                searchQuery.isBlank() ||
                    ord.orderNumber.contains(searchQuery, ignoreCase = true) ||
                    ord.customerName.contains(searchQuery, ignoreCase = true) ||
                    (ord.customerPhone?.contains(searchQuery, ignoreCase = true) == true)
            }
    }
    val paginatedOrders = remember(displayedOrders, visibleCount) {
        displayedOrders.take(visibleCount)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppColors.Background)
    ) {
        ReShoesTopBar(
            title = "Order & Sepatu",
            subtitle = "${uiState.activeOrders.size} order aktif • ${uiState.activeShoes.size} pasang",
            onBack = onBack,
            trailing = {
                GoldAccentButton(
                    text = "Baru",
                    icon = Icons.Outlined.Add,
                    onClick = onOpenNewOrder,
                    modifier = Modifier.testTag("orders_create_button")
                )
            },
            modifier = Modifier.testTag("orders_back_button")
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
                )
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Cari nomor order atau pelanggan...") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                            tint = AppColors.TextMuted
                        )
                    },
                    singleLine = true,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("orders_search_input")
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)) {
                    item(key = "filter_active") {
                        DarkFilterChip(
                            selected = !showArchived,
                            label = "Order Aktif (${uiState.activeOrders.size})",
                            onClick = { showArchived = false }
                        )
                    }
                    item(key = "filter_all") {
                        DarkFilterChip(
                            selected = showArchived,
                            label = "Semua (${uiState.orders.size})",
                            onClick = { showArchived = true }
                        )
                    }
                    if (uiState.isOwner) {
                        item(key = "shortcut_monthly_reset") {
                            DarkFilterChip(
                                selected = false,
                                label = "Reset Bulanan",
                                onClick = onOpenMonthlyReset,
                                modifier = Modifier.testTag("orders_open_monthly_reset_button")
                            )
                        }
                    }
                }
            }
            HorizontalDivider(thickness = AppComponentSize.BorderHairline, color = AppColors.DividerSubtle)
        }

        if (!photoAddError.isNullOrBlank()) {
            Surface(
                color = AppColors.ErrorContainer,
                shape = RoundedCornerShape(AppRadius.Md),
                border = BorderStroke(1.dp, AppColors.Error.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AppSpacing.Md, vertical = AppSpacing.Xs)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = photoAddError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.Error,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { photoAddError = null },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Tutup galat foto",
                            tint = AppColors.Error,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(AppSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
        ) {
            if (displayedOrders.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "Belum Ada Order",
                        subtitle = "Tekan tombol Baru untuk mencatat sepatu pelanggan dan membentuk tahapan kerja otomatis.",
                        icon = Icons.Outlined.ReceiptLong
                    )
                }
            } else {
                items(paginatedOrders, key = { it.id }) { order ->
                    val orderShoes = remember(uiState.shoes, order.id) {
                        uiState.shoes.filter { it.orderId == order.id }
                    }
                    val orderPhotos = remember(uiState.orderPhotos, order.id) {
                        uiState.orderPhotos.filter { it.orderId == order.id }
                    }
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
                                    text = order.orderNumber,
                                    style = MaterialTheme.typography.titleMedium.tabular(),
                                    color = AppColors.PrimaryHover,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${order.customerName}${if (!order.customerPhone.isNullOrBlank()) " • ${order.customerPhone}" else ""}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AppColors.TextPrimary
                                )
                            }
                            Spacer(Modifier.width(AppSpacing.Xs))
                            StatusBadge(status = order.status)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Deadline: ${Formatters.formatDate(order.deadlineMillis)} • ${order.totalShoes} pasang • ${OrderSource.safeFrom(order.orderSource).labelId}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = AppColors.TextMuted
                        )
                        if (!order.notes.isNullOrBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Catatan: ${order.notes}",
                                style = MaterialTheme.typography.bodySmall,
                                color = AppColors.TextSecondary
                            )
                        }

                        // Legacy order-level photos strip (shown only when unlinked photos exist or order has zero photos)
                        val legacyOrderPhotos = remember(orderPhotos) {
                            orderPhotos.filter { it.shoeId == null }
                        }
                        if (legacyOrderPhotos.isNotEmpty() || orderPhotos.isEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                if (legacyOrderPhotos.isEmpty()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        OrderPhotoThumbnailBox(photo = null, size = 44.dp)
                                        Text(
                                            text = "Belum ada foto sepatu (tambahkan di tiap pasang sepatu di bawah)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AppColors.TextMuted
                                        )
                                    }
                                } else {
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        items(legacyOrderPhotos, key = { it.id }) { p ->
                                            OrderPhotoThumbnailBox(
                                                photo = p,
                                                size = 48.dp,
                                                onClick = { fullScreenPhotoPair = p to order.orderNumber },
                                                onRetryUpload = { onRetryOrderPhoto(p) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // POS Billing & Accrual Recognition Summary Strip
                        Spacer(Modifier.height(8.dp))
                        val payStatusEnum = OrderPaymentStatus.safeFrom(order.paymentStatus)
                        val payStatusBadgeKey = when (payStatusEnum) {
                            OrderPaymentStatus.PAID -> "PAID"
                            OrderPaymentStatus.DP -> "PARTIALLY_PAID"
                            OrderPaymentStatus.UNPAID -> "UNPAID"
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
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Tagihan POS: ${Formatters.formatRupiah(order.totalBillRp)}",
                                            style = MaterialTheme.typography.labelLarge.tabular(),
                                            color = AppColors.TextPrimary,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Dibayar ${Formatters.formatRupiah(order.amountPaidRp)} • Sisa ${Formatters.formatRupiah(order.outstandingBillRp)}",
                                            style = MaterialTheme.typography.labelSmall.tabular(),
                                            color = if (order.outstandingBillRp > 0L) AppColors.Warning else AppColors.Success
                                        )
                                    }
                                    StatusBadge(
                                        status = payStatusBadgeKey,
                                        labelOverride = payStatusEnum.labelId
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val recognized = order.recognizedAtMillis != null
                                    Text(
                                        text = if (recognized) "Laba Rugi: Diakui (${Formatters.formatDate(order.recognizedAtMillis!!)})"
                                        else "Laba Rugi: Menunggu QC Final",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (recognized) AppColors.Success else AppColors.TextMuted,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (uiState.isManager && order.outstandingBillRp > 0L && !order.archived) {
                                        SecondaryButton(
                                            text = "Catat Bayar",
                                            icon = Icons.Outlined.Payments,
                                            onClick = { paymentOrder = order },
                                            modifier = Modifier.testTag("order_pay_${order.orderNumber}")
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val canDeleteOrder = uiState.isManager && (uiState.isOwner || !order.archived)
                                    if (canDeleteOrder) {
                                        DestructiveButton(
                                            text = "Hapus",
                                            icon = Icons.Outlined.Delete,
                                            onClick = { orderToDelete = order },
                                            modifier = Modifier.testTag("order_delete_${order.orderNumber}")
                                        )
                                    }
                                    SecondaryButton(
                                        text = "Kwitansi & WA",
                                        icon = Icons.Outlined.Print,
                                        onClick = { receiptDialogOrder = order },
                                        modifier = Modifier.testTag("order_receipt_${order.orderNumber}")
                                    )
                                }
                            }
                        }

                        if (orderShoes.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            HorizontalDivider(
                                thickness = AppComponentSize.BorderHairline,
                                color = AppColors.DividerSubtle
                            )
                            Spacer(Modifier.height(6.dp))
                            orderShoes.forEach { shoe ->
                                val shoePhotos = orderPhotos.filter { it.shoeId == shoe.id }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = shoe.shoeCode,
                                                    style = MaterialTheme.typography.labelLarge.tabular(),
                                                    color = AppColors.TextPrimary,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                StatusBadge(status = shoe.status)
                                            }
                                            Text(
                                                text = "${shoe.brand} ${shoe.model ?: ""} • ${shoe.serviceName} (v${shoe.templateVersion})",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = AppColors.TextSecondary
                                            )
                                            Text(
                                                text = "Tahap ${shoe.currentStageIndex}/${shoe.totalStages} • Harga ${Formatters.formatRupiah(shoe.posPriceRp)} • Bahan ${Formatters.formatRupiah(shoe.directMaterialCostRp)}",
                                                style = MaterialTheme.typography.labelSmall.tabular(),
                                                color = AppColors.TextMuted
                                            )
                                        }
                                        if (uiState.isManager && !shoe.archived) {
                                            IconButton(
                                                onClick = {
                                                    targetOrderShoeForAddPhoto = order to shoe
                                                    addPhotoPickerLauncher.launch(
                                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                    )
                                                },
                                                modifier = Modifier
                                                    .size(AppComponentSize.MinTouchTarget)
                                                    .testTag("shoe_add_photo_${shoe.shoeCode}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.AddAPhoto,
                                                    contentDescription = "Tambah foto ${shoe.shoeCode}",
                                                    tint = AppColors.PrimaryHover
                                                )
                                            }
                                            IconButton(
                                                onClick = { editingFinancialShoe = shoe },
                                                modifier = Modifier
                                                    .size(AppComponentSize.MinTouchTarget)
                                                    .testTag("shoe_edit_fin_${shoe.shoeCode}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Edit,
                                                    contentDescription = "Edit harga & bahan ${shoe.shoeCode}",
                                                    tint = AppColors.TextSecondary
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = { selectedQrShoe = shoe },
                                            modifier = Modifier
                                                .size(AppComponentSize.MinTouchTarget)
                                                .testTag("shoe_qr_${shoe.shoeCode}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.QrCode2,
                                                contentDescription = "Tampilkan QR ${shoe.shoeCode}",
                                                tint = AppColors.PrimaryHover
                                            )
                                        }
                                    }

                                    // Dedicated Per-Shoe Photo Strip
                                    if (shoePhotos.isNotEmpty()) {
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            items(shoePhotos, key = { it.id }) { p ->
                                                OrderPhotoThumbnailBox(
                                                    photo = p,
                                                    size = 48.dp,
                                                    onClick = {
                                                        fullScreenPhotoPair = p to "${order.orderNumber} • ${shoe.shoeCode}"
                                                    },
                                                    onRetryUpload = { onRetryOrderPhoto(p) }
                                                )
                                            }
                                        }
                                    } else {
                                        Text(
                                            text = "Foto ${shoe.shoeCode}: belum ada foto khusus",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AppColors.TextMuted
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (visibleCount < displayedOrders.size) {
                    item(key = "orders_load_more") {
                        val remaining = displayedOrders.size - visibleCount
                        SecondaryButton(
                            text = "Muat Lebih Banyak ($remaining transaksi tersisa)",
                            onClick = { visibleCount += 20 },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("orders_load_more_button")
                        )
                    }
                }
            }
        }
    }

    selectedQrShoe?.let { shoe ->
        ShoeQrCodeDialog(
            shoeCode = shoe.shoeCode,
            qrPayload = shoe.qrPayload.ifBlank { "RESHOES|${shoe.orderNumber}|${shoe.shoeCode}|${shoe.serviceCode}" },
            subtitle = "${shoe.brand} ${shoe.model ?: ""} • ${shoe.serviceName}\nPelanggan: ${shoe.customerName}",
            onDismiss = { selectedQrShoe = null }
        )
    }

    paymentOrder?.let { ord ->
        RecordPosPaymentDialog(
            order = ord,
            onDismiss = { paymentOrder = null },
            onConfirm = { amount, method ->
                onRecordOrderPayment(ord, amount, method) {
                    paymentOrder = null
                }
            }
        )
    }

    editingFinancialShoe?.let { shoe ->
        EditShoeFinancialsDialog(
            shoe = shoe,
            onDismiss = { editingFinancialShoe = null },
            onConfirm = { price, materialCost ->
                onUpdateShoeFinancials(shoe, price, materialCost) {
                    editingFinancialShoe = null
                }
            }
        )
    }

    receiptDialogOrder?.let { ord ->
        OrderReceiptAndWhatsAppDialog(
            order = ord,
            shoes = uiState.shoes.filter { it.orderId == ord.id },
            orderPhotos = uiState.orderPhotos.filter { it.orderId == ord.id },
            uiState = uiState,
            onRecordWhatsAppLog = onRecordWhatsAppLog,
            onRetryOrderPhoto = onRetryOrderPhoto,
            onDismiss = { receiptDialogOrder = null }
        )
    }

    fullScreenPhotoPair?.let { (photo, orderNum) ->
        OrderPhotoFullScreenDialog(
            photo = photo,
            orderNumber = orderNum,
            onRetryUpload = { onRetryOrderPhoto(photo) },
            onDismiss = { fullScreenPhotoPair = null }
        )
    }

    orderToDelete?.let { ord ->
        val linkedShoes = remember(uiState.shoes, ord.id) {
            uiState.shoes.filter { it.orderId == ord.id }
        }
        val linkedShoeIds = remember(linkedShoes) { linkedShoes.map { it.id }.toSet() }
        val linkedAssignmentsCount = remember(uiState.assignments, ord.id, linkedShoeIds) {
            uiState.assignments.count { it.orderId == ord.id || it.shoeId in linkedShoeIds }
        }
        val linkedOrderPhotosCount = remember(uiState.orderPhotos, ord.id, linkedShoeIds) {
            uiState.orderPhotos.count { it.orderId == ord.id || (it.shoeId != null && it.shoeId in linkedShoeIds) }
        }
        val isDeleting = uiState.inFlightMutations.contains("delete_order_${ord.id}")
        AlertDialog(
            onDismissRequest = { if (!isDeleting) orderToDelete = null },
            containerColor = AppColors.ModalBackground,
            shape = RoundedCornerShape(AppRadius.Modal),
            icon = {
                Icon(
                    imageVector = Icons.Outlined.Warning,
                    contentDescription = null,
                    tint = AppColors.Error
                )
            },
            title = {
                Text(
                    text = "Hapus Order ${ord.orderNumber}?",
                    style = MaterialTheme.typography.titleLarge,
                    color = AppColors.TextPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Order atas nama ${ord.customerName} (${Formatters.formatRupiah(ord.totalBillRp)}) akan dihapus permanen dari database Firestore pada seluruh perangkat.",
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
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "Data operasional yang ikut dibersihkan:",
                                style = MaterialTheme.typography.labelMedium,
                                color = AppColors.Error,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "• 1 Order • ${linkedShoes.size} Sepatu • $linkedAssignmentsCount Tugas Kerja\n" +
                                    "• $linkedOrderPhotosCount Foto Order serta riwayat QC, progres tahapan, & log WA terkait.",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = AppColors.Error
                            )
                        }
                    }
                    Text(
                        text = "Aman: Upah teknisi, payroll, OPEX, & jejak Audit Log permanen tetap tersimpan.",
                        style = MaterialTheme.typography.labelSmall,
                        color = AppColors.Success,
                        fontWeight = FontWeight.Medium
                    )
                }
            },
            confirmButton = {
                DestructiveButton(
                    text = if (isDeleting) "Menghapus..." else "Ya, Hapus",
                    icon = Icons.Outlined.Delete,
                    enabled = !isDeleting,
                    onClick = {
                        onDeleteOrder(ord) {
                            orderToDelete = null
                        }
                    },
                    modifier = Modifier.testTag("confirm_delete_order_button")
                )
            },
            dismissButton = {
                TextButton(
                    enabled = !isDeleting,
                    onClick = { orderToDelete = null }
                ) {
                    Text("Batal", color = AppColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun RecordPosPaymentDialog(
    order: Order,
    onDismiss: () -> Unit,
    onConfirm: (Long, String) -> Unit
) {
    var amountText by remember { mutableStateOf(order.outstandingBillRp.toString()) }
    var method by remember { mutableStateOf(order.paymentMethod ?: "QRIS") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.ModalBackground,
        shape = RoundedCornerShape(AppRadius.Modal),
        title = {
            Text(
                text = "Catat Pembayaran POS",
                style = MaterialTheme.typography.titleLarge,
                color = AppColors.TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${order.orderNumber} • ${order.customerName}\nSisa tagihan: ${Formatters.formatRupiah(order.outstandingBillRp)}",
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = AppColors.TextSecondary
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it.filter { ch -> ch.isDigit() }; errorMsg = null },
                    label = { Text("Nominal Pembayaran (Rp)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pos_payment_amount_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("QRIS", "Transfer Bank", "Tunai").forEach { m ->
                        DarkFilterChip(
                            selected = method == m,
                            label = m,
                            onClick = { method = m }
                        )
                    }
                }
                Text(
                    text = "Catatan: Pembayaran DP/lunas tercatat pada kas, sedangkan pendapatan Laba Rugi diakui otomatis saat sepatu lulus QC final.",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppColors.TextMuted
                )
                if (errorMsg != null) {
                    Text(text = errorMsg ?: "", style = MaterialTheme.typography.bodySmall, color = AppColors.Error)
                }
            }
        },
        confirmButton = {
            PrimaryButton(
                text = "Simpan Bayar",
                onClick = {
                    val amt = amountText.toLongOrNull() ?: 0L
                    if (amt <= 0L) {
                        errorMsg = "Nominal harus lebih besar dari Rp 0."
                        return@PrimaryButton
                    }
                    onConfirm(amt, method)
                },
                modifier = Modifier.testTag("pos_payment_confirm_button")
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
private fun EditShoeFinancialsDialog(
    shoe: Shoe,
    onDismiss: () -> Unit,
    onConfirm: (Long, Long) -> Unit
) {
    var priceText by remember { mutableStateOf(shoe.posPriceRp.toString()) }
    var materialText by remember { mutableStateOf(shoe.directMaterialCostRp.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.ModalBackground,
        shape = RoundedCornerShape(AppRadius.Modal),
        title = {
            Text(
                text = "Harga POS & Bahan Langsung",
                style = MaterialTheme.typography.titleLarge,
                color = AppColors.TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${shoe.shoeCode} • ${shoe.brand} ${shoe.model ?: ""} (${shoe.serviceName})",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.TextSecondary
                )
                OutlinedTextField(
                    value = priceText,
                    onValueChange = { priceText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Harga Jual POS (Rp)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_shoe_price_input")
                )
                OutlinedTextField(
                    value = materialText,
                    onValueChange = { materialText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Biaya Bahan Langsung / COGS (Rp)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_shoe_material_input")
                )
            }
        },
        confirmButton = {
            PrimaryButton(
                text = "Simpan",
                onClick = {
                    val price = priceText.toLongOrNull() ?: 0L
                    val material = materialText.toLongOrNull() ?: 0L
                    onConfirm(price, material)
                },
                modifier = Modifier.testTag("edit_shoe_financial_confirm")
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
fun CreateOrderDialog(
    serviceTemplates: List<ServiceTemplate> = emptyList(),
    catalogItems: List<MasterServiceItem> = ReShoesMasterCatalog.items,
    inventoryItems: List<InventoryItem> = DefaultInventoryCatalog.items,
    isSubmitting: Boolean = false,
    onDismiss: () -> Unit,
    onCreateOrder: (String, String, String, Long, List<NewShoeInput>, PosOrderBillingInput, Context, List<PendingOrderPhoto>) -> Unit
) {
    val context = LocalContext.current
    val effectiveCatalog = remember(catalogItems) {
        catalogItems.filter { it.active }.ifEmpty { ReShoesMasterCatalog.items }
    }
    val inventoryById = remember(inventoryItems) {
        inventoryItems.associateBy { it.id }
    }
    var customerName by remember { mutableStateOf("") }
    var customerPhone by remember { mutableStateOf("") }
    var orderNotes by remember { mutableStateOf("") }
    var deadlineDays by remember { mutableIntStateOf(3) }
    var orderSource by remember { mutableStateOf(OrderSource.POS_COUNTER) }
    var expressFeeText by remember { mutableStateOf("0") }
    var deliveryFeeText by remember { mutableStateOf("0") }
    var discountText by remember { mutableStateOf("0") }
    var amountPaidText by remember { mutableStateOf("0") }
    var paymentMethod by remember { mutableStateOf("QRIS") }
    val customTemplates = remember(serviceTemplates) {
        serviceTemplates.filter { it.active && it.id.startsWith("tpl_custom_") }
    }
    val catalogGroups = remember(effectiveCatalog, customTemplates) {
        buildList {
            addAll(effectiveCatalog.map { it.groupName }.distinct())
            if (customTemplates.isNotEmpty()) add("Layanan Kustom")
            add("Input Manual")
        }
    }
    var selectedCatalogGroup by remember(catalogGroups) { mutableStateOf(catalogGroups.first()) }

    val pendingPhotos = remember { mutableStateListOf<PendingOrderPhoto>() }
    var activePhotoTargetShoeIndex by remember { mutableIntStateOf(0) }
    var photoErrorShoeIndex by remember { mutableStateOf<Int?>(null) }
    var photoErrorText by remember { mutableStateOf<String?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    val shoes = remember {
        val defaultCatalog = effectiveCatalog.firstOrNull { it.workshopServiceCode == ServiceCode.DEEP_CLEAN }
            ?: effectiveCatalog.first()
        mutableStateListOf(
            NewShoeInput(
                brand = "",
                model = "",
                color = "",
                material = "Canvas/Leather",
                serviceCode = defaultCatalog.workshopServiceCode,
                initialConditionNotes = "",
                serviceCatalogCode = defaultCatalog.catalogCode,
                catalogDisplayName = defaultCatalog.displayName,
                financialCategory = defaultCatalog.financialCategory,
                posPriceRp = defaultCatalog.defaultPosPriceRp,
                directMaterialCostRp = defaultCatalog.defaultDirectMaterialCostRp,
                linkedInventoryItemId = defaultCatalog.linkedInventoryItemId,
                inventoryUsageQty = defaultCatalog.inventoryUsageQty
            )
        )
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    fun handleIncomingPhotoUri(uri: Uri) {
        val targetIdx = activePhotoTargetShoeIndex.coerceIn(0, shoes.lastIndex.coerceAtLeast(0))
        photoErrorText = null
        photoErrorShoeIndex = null
        val existingForShoe = pendingPhotos.filter { it.targetShoeIndex == targetIdx }
        val shoeBrandLabel = shoes.getOrNull(targetIdx)?.brand?.trim().orEmpty()
        val captionPrefix = if (shoeBrandLabel.isNotBlank()) "Sepatu #${targetIdx + 1} $shoeBrandLabel" else "Sepatu #${targetIdx + 1}"
        when (
            val res = OrderPhotoStorage.validateAndPrepareFromUri(
                context = context,
                uri = uri,
                isPrimary = existingForShoe.isEmpty(),
                caption = "$captionPrefix - Foto #${existingForShoe.size + 1}"
            )
        ) {
            is OrderPhotoStorage.ValidationResult.Valid -> {
                val limitErr = OrderPhotoStorage.validateTransactionPhotoLimits(
                    existingCount = pendingPhotos.size,
                    existingTotalBytes = pendingPhotos.sumOf { it.fileSizeBytes.coerceAtLeast(0L) },
                    newPhotoSizes = listOf(res.photo.fileSizeBytes)
                )
                if (limitErr != null) {
                    photoErrorShoeIndex = targetIdx
                    photoErrorText = limitErr
                } else {
                    pendingPhotos.add(res.photo.copy(targetShoeIndex = targetIdx))
                    photoErrorText = null
                    photoErrorShoeIndex = null
                    validationError = null
                }
            }
            is OrderPhotoStorage.ValidationResult.Invalid -> {
                photoErrorShoeIndex = targetIdx
                photoErrorText = res.message
            }
        }
    }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) handleIncomingPhotoUri(uri)
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            handleIncomingPhotoUri(uri)
        }
    }

    fun launchCameraForShoe(shoeIdx: Int) {
        activePhotoTargetShoeIndex = shoeIdx
        val dir = File(context.cacheDir, "photos").apply { mkdirs() }
        val file = File(dir, "order_cam_sh${shoeIdx}_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        pendingCameraUri = uri
        takePictureLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraForShoe(activePhotoTargetShoeIndex)
        } else {
            photoErrorShoeIndex = activePhotoTargetShoeIndex
            photoErrorText = "Izin kamera ditolak. Silakan gunakan tombol Galeri untuk memilih foto sepatu."
        }
    }

    val subtotalRp = shoes.sumOf { it.posPriceRp.coerceAtLeast(0L) }
    val expressFeeRp = expressFeeText.toLongOrNull() ?: 0L
    val deliveryFeeRp = deliveryFeeText.toLongOrNull() ?: 0L
    val discountRp = discountText.toLongOrNull() ?: 0L
    val totalBillRp = (subtotalRp + expressFeeRp + deliveryFeeRp - discountRp).coerceAtLeast(0L)
    val amountPaidRp = (amountPaidText.toLongOrNull() ?: 0L).coerceAtLeast(0L)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.ModalBackground,
        shape = RoundedCornerShape(AppRadius.Modal),
        title = {
            Text(
                text = "Buat Order POS Baru",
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
                    value = customerName,
                    onValueChange = { customerName = it; validationError = null },
                    label = { Text("Nama Pelanggan *") },
                    singleLine = true,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("order_customer_name_input")
                )
                OutlinedTextField(
                    value = customerPhone,
                    onValueChange = { customerPhone = it },
                    label = { Text("No. HP / WhatsApp") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Channel Order", style = MaterialTheme.typography.labelLarge, color = AppColors.TextPrimary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(OrderSource.entries) { src ->
                        DarkFilterChip(
                            selected = orderSource == src,
                            label = src.labelId,
                            onClick = { orderSource = src }
                        )
                    }
                }

                Text("Target Deadline", style = MaterialTheme.typography.labelLarge, color = AppColors.TextPrimary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf(1, 2, 3, 5, 7)) { days ->
                        DarkFilterChip(
                            selected = deadlineDays == days,
                            label = "${days}H",
                            onClick = { deadlineDays = days }
                        )
                    }
                }

                OutlinedTextField(
                    value = orderNotes,
                    onValueChange = { orderNotes = it },
                    label = { Text("Catatan Order (Opsional)") },
                    maxLines = 2,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider(color = AppColors.DividerSubtle)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Daftar Sepatu (${shoes.size})",
                            style = MaterialTheme.typography.titleMedium.tabular(),
                            color = AppColors.TextPrimary
                        )
                        val totalMb = pendingPhotos.sumOf { it.fileSizeBytes.coerceAtLeast(0L) }.toDouble() / (1024.0 * 1024.0)
                        Text(
                            text = "Foto transaksi: ${pendingPhotos.size}/${OrderPhotoStorage.MAX_PHOTOS_PER_TRANSACTION} • ${String.format("%.1f", totalMb)}/15.0 MB (maks 2 MB/foto)",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = if (pendingPhotos.size >= OrderPhotoStorage.MAX_PHOTOS_PER_TRANSACTION) AppColors.Warning else AppColors.TextMuted
                        )
                    }
                    TextButton(
                        onClick = {
                            val defaultCatalog = effectiveCatalog.firstOrNull { it.workshopServiceCode == ServiceCode.REGLUE }
                                ?: effectiveCatalog.first()
                            shoes.add(
                                NewShoeInput(
                                    brand = "",
                                    model = "",
                                    color = "",
                                    material = "Leather",
                                    serviceCode = defaultCatalog.workshopServiceCode,
                                    initialConditionNotes = "",
                                    serviceCatalogCode = defaultCatalog.catalogCode,
                                    catalogDisplayName = defaultCatalog.displayName,
                                    financialCategory = defaultCatalog.financialCategory,
                                    posPriceRp = defaultCatalog.defaultPosPriceRp,
                                    directMaterialCostRp = defaultCatalog.defaultDirectMaterialCostRp,
                                    linkedInventoryItemId = defaultCatalog.linkedInventoryItemId,
                                    inventoryUsageQty = defaultCatalog.inventoryUsageQty
                                )
                            )
                        },
                        modifier = Modifier.testTag("order_add_shoe_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = null,
                            tint = AppColors.PrimaryHover,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Tambah Sepatu", color = AppColors.PrimaryHover)
                    }
                }

                Text("Filter Katalog Layanan ReShoes", style = MaterialTheme.typography.labelSmall, color = AppColors.TextMuted)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(catalogGroups) { grp ->
                        DarkFilterChip(
                            selected = selectedCatalogGroup == grp,
                            label = grp,
                            onClick = { selectedCatalogGroup = grp }
                        )
                    }
                }

                val filteredCatalog = remember(selectedCatalogGroup, effectiveCatalog) {
                    effectiveCatalog.filter { it.groupName == selectedCatalogGroup }
                }

                shoes.forEachIndexed { idx, item ->
                    Surface(
                        color = AppColors.SurfaceSecondary,
                        shape = RoundedCornerShape(AppRadius.Card),
                        border = BorderStroke(1.dp, AppColors.BorderDefault),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Sepatu #${idx + 1} • ${item.catalogDisplayName}",
                                    style = MaterialTheme.typography.labelLarge.tabular(),
                                    color = AppColors.PrimaryHover,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (shoes.size > 1) {
                                    IconButton(
                                        onClick = {
                                            shoes.removeAt(idx)
                                            // Keep per-shoe photos cleanly aligned with remaining shoe indices
                                            pendingPhotos.removeAll { it.targetShoeIndex == idx }
                                            for (pIdx in pendingPhotos.indices) {
                                                val tIdx = pendingPhotos[pIdx].targetShoeIndex ?: continue
                                                if (tIdx > idx) {
                                                    pendingPhotos[pIdx] = pendingPhotos[pIdx].copy(targetShoeIndex = tIdx - 1)
                                                }
                                            }
                                            if (photoErrorShoeIndex == idx) {
                                                photoErrorShoeIndex = null
                                                photoErrorText = null
                                            } else if ((photoErrorShoeIndex ?: -1) > idx) {
                                                photoErrorShoeIndex = (photoErrorShoeIndex ?: 1) - 1
                                            }
                                        },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Delete,
                                            contentDescription = "Hapus sepatu",
                                            tint = AppColors.Error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = item.brand,
                                onValueChange = { v -> shoes[idx] = item.copy(brand = v); validationError = null },
                                label = { Text("Merk Sepatu * (cth. Nike)") },
                                singleLine = true,
                                colors = reShoesInputColors(),
                                shape = RoundedCornerShape(AppRadius.Lg),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("order_shoe_brand_$idx")
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = item.model,
                                    onValueChange = { v -> shoes[idx] = item.copy(model = v) },
                                    label = { Text("Model") },
                                    singleLine = true,
                                    colors = reShoesInputColors(),
                                    shape = RoundedCornerShape(AppRadius.Lg),
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = item.color,
                                    onValueChange = { v -> shoes[idx] = item.copy(color = v) },
                                    label = { Text("Warna") },
                                    singleLine = true,
                                    colors = reShoesInputColors(),
                                    shape = RoundedCornerShape(AppRadius.Lg),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            val isManualService = item.serviceCatalogCode.startsWith("MANUAL_")
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isManualService) "Layanan Manual" else "Pilih Layanan ($selectedCatalogGroup)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AppColors.TextSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                                DarkFilterChip(
                                    selected = isManualService,
                                    label = if (isManualService) "Mode Manual Aktif" else "+ Input Manual",
                                    onClick = {
                                        if (isManualService) {
                                            val fallback = effectiveCatalog.firstOrNull { it.workshopServiceCode == item.serviceCode }
                                                ?: ReShoesMasterCatalog.defaultForServiceCode(item.serviceCode)
                                            shoes[idx] = item.copy(
                                                serviceCatalogCode = fallback.catalogCode,
                                                catalogDisplayName = fallback.displayName,
                                                financialCategory = fallback.financialCategory,
                                                posPriceRp = fallback.defaultPosPriceRp,
                                                directMaterialCostRp = fallback.defaultDirectMaterialCostRp,
                                                linkedInventoryItemId = fallback.linkedInventoryItemId,
                                                inventoryUsageQty = fallback.inventoryUsageQty
                                            )
                                        } else {
                                            shoes[idx] = item.copy(
                                                serviceCatalogCode = "MANUAL_${idx + 1}",
                                                catalogDisplayName = "",
                                                linkedInventoryItemId = null,
                                                inventoryUsageQty = 1
                                            )
                                        }
                                        validationError = null
                                    },
                                    modifier = Modifier.testTag("toggle_manual_service_$idx")
                                )
                            }

                            if (!isManualService && selectedCatalogGroup != "Input Manual") {
                                if (selectedCatalogGroup == "Layanan Kustom") {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(customTemplates, key = { it.id }) { tpl ->
                                            val tplStages = tpl.parsedStages().filter { it.active }
                                            val defaultPrice = (tplStages.sumOf { it.tariffRp } * 2L).coerceAtLeast(35_000L)
                                            val baseCode = ServiceCode.safeFrom(tpl.code)
                                            val fallbackCat = ReShoesMasterCatalog.defaultForServiceCode(baseCode).financialCategory
                                            DarkFilterChip(
                                                selected = item.serviceCatalogCode == tpl.id,
                                                label = tpl.name,
                                                onClick = {
                                                    shoes[idx] = item.copy(
                                                        serviceCode = baseCode,
                                                        serviceCatalogCode = tpl.id,
                                                        catalogDisplayName = tpl.name,
                                                        financialCategory = fallbackCat,
                                                        posPriceRp = defaultPrice,
                                                        directMaterialCostRp = 10_000L,
                                                        linkedInventoryItemId = null,
                                                        inventoryUsageQty = 1
                                                    )
                                                    validationError = null
                                                }
                                            )
                                        }
                                    }
                                } else {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(filteredCatalog, key = { it.catalogCode }) { cat ->
                                            DarkFilterChip(
                                                selected = item.serviceCatalogCode == cat.catalogCode,
                                                label = "${cat.displayName} (${cat.defaultPosPriceRp / 1000}rb)",
                                                onClick = {
                                                    shoes[idx] = item.copy(
                                                        serviceCode = cat.workshopServiceCode,
                                                        serviceCatalogCode = cat.catalogCode,
                                                        catalogDisplayName = cat.displayName,
                                                        financialCategory = cat.financialCategory,
                                                        posPriceRp = cat.defaultPosPriceRp,
                                                        directMaterialCostRp = cat.defaultDirectMaterialCostRp,
                                                        linkedInventoryItemId = cat.linkedInventoryItemId,
                                                        inventoryUsageQty = cat.inventoryUsageQty
                                                    )
                                                    validationError = null
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            if (isManualService || selectedCatalogGroup == "Input Manual") {
                                OutlinedTextField(
                                    value = item.catalogDisplayName,
                                    onValueChange = { v ->
                                        shoes[idx] = item.copy(
                                            serviceCatalogCode = if (item.serviceCatalogCode.startsWith("MANUAL_")) item.serviceCatalogCode else "MANUAL_${idx + 1}",
                                            catalogDisplayName = v
                                        )
                                        validationError = null
                                    },
                                    label = { Text("Nama Layanan Manual * (cth. Jahit Sol Khusus)") },
                                    singleLine = true,
                                    colors = reShoesInputColors(),
                                    shape = RoundedCornerShape(AppRadius.Lg),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("order_shoe_manual_service_$idx")
                                )
                                Text(
                                    text = "Alur Pengerjaan Workshop",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AppColors.TextSecondary
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(ServiceCode.entries) { code ->
                                        DarkFilterChip(
                                            selected = item.serviceCode == code,
                                            label = code.displayName,
                                            onClick = {
                                                val defaultFin = ReShoesMasterCatalog.defaultForServiceCode(code).financialCategory
                                                shoes[idx] = item.copy(
                                                    serviceCode = code,
                                                    financialCategory = defaultFin
                                                )
                                            }
                                        )
                                    }
                                }
                                Text(
                                    text = "Kategori Laba Rugi",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AppColors.TextSecondary
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(FinancialCategory.entries) { finCat ->
                                        DarkFilterChip(
                                            selected = item.financialCategory == finCat,
                                            label = finCat.shortLabel,
                                            onClick = {
                                                shoes[idx] = item.copy(financialCategory = finCat)
                                            }
                                        )
                                    }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = item.posPriceRp.toString(),
                                    onValueChange = { v ->
                                        val num = v.filter { it.isDigit() }.toLongOrNull() ?: 0L
                                        shoes[idx] = item.copy(posPriceRp = num)
                                    },
                                    label = { Text("Harga POS (Rp)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    colors = reShoesInputColors(),
                                    shape = RoundedCornerShape(AppRadius.Lg),
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = item.directMaterialCostRp.toString(),
                                    onValueChange = { v ->
                                        val num = v.filter { it.isDigit() }.toLongOrNull() ?: 0L
                                        shoes[idx] = item.copy(directMaterialCostRp = num)
                                    },
                                    label = { Text("Bahan (Rp)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    colors = reShoesInputColors(),
                                    shape = RoundedCornerShape(AppRadius.Lg),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Text(
                                text = "Alur Workshop: ${item.serviceCode.displayName} • Kategori Laba Rugi: ${item.financialCategory.shortLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = AppColors.TextMuted
                            )
                            // Live Inventory Stock-Out Indicator & Optional Override Selector
                            val resolvedInvId = CatalogInventoryResolver.resolveInventoryItemIdForShoe(item, effectiveCatalog)
                            val linkedInv = resolvedInvId?.let { inventoryById[it] }
                            if (linkedInv != null) {
                                Surface(
                                    color = if (linkedInv.isOutOfStock) AppColors.ErrorContainer else if (linkedInv.needsReorder) AppColors.WarningContainer else AppColors.PrimaryTint,
                                    shape = RoundedCornerShape(AppRadius.Md),
                                    border = BorderStroke(
                                        1.dp,
                                        if (linkedInv.isOutOfStock) AppColors.Error.copy(alpha = 0.45f)
                                        else if (linkedInv.needsReorder) AppColors.Warning.copy(alpha = 0.45f)
                                        else AppColors.Primary.copy(alpha = 0.35f)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Stok otomatis berkurang: ${linkedInv.name} (-${item.inventoryUsageQty.coerceAtLeast(1)} • Tersedia ${linkedInv.currentStock} ${linkedInv.unit})" +
                                            if (linkedInv.isOutOfStock) " [HABIS - Reorder!]" else if (linkedInv.needsReorder) " [Stok Menipis]" else "",
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = if (linkedInv.isOutOfStock) AppColors.Error else if (linkedInv.needsReorder) AppColors.Warning else AppColors.PrimaryHover,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Potong Bahan Inventory (Opsional / Otomatis)",
                                style = MaterialTheme.typography.labelSmall,
                                color = AppColors.TextSecondary
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                item {
                                    DarkFilterChip(
                                        selected = resolvedInvId == null,
                                        label = "Tanpa Stok",
                                        onClick = {
                                            shoes[idx] = item.copy(linkedInventoryItemId = null)
                                        }
                                    )
                                }
                                items(inventoryItems, key = { it.id }) { inv ->
                                    DarkFilterChip(
                                        selected = resolvedInvId == inv.id,
                                        label = "${inv.name} (${inv.currentStock})",
                                        onClick = {
                                            shoes[idx] = item.copy(
                                                linkedInventoryItemId = inv.id,
                                                inventoryUsageQty = 1,
                                                directMaterialCostRp = if (item.directMaterialCostRp <= 0L && inv.unitCostRp > 0L) inv.unitCostRp else item.directMaterialCostRp
                                            )
                                        }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = item.initialConditionNotes,
                                onValueChange = { v -> shoes[idx] = item.copy(initialConditionNotes = v) },
                                label = { Text("Kondisi Awal / Kerusakan") },
                                maxLines = 2,
                                colors = reShoesInputColors(),
                                shape = RoundedCornerShape(AppRadius.Lg),
                                modifier = Modifier.fillMaxWidth()
                            )

                            // Dedicated Per-Shoe Optional Photo Section
                            val shoePhotos = pendingPhotos.filter { it.targetShoeIndex == idx }
                            Surface(
                                color = AppColors.SurfacePrimary,
                                shape = RoundedCornerShape(AppRadius.Md),
                                border = BorderStroke(
                                    1.dp,
                                    if (shoePhotos.isEmpty()) AppColors.BorderDefault
                                    else AppColors.Success.copy(alpha = 0.45f)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Foto Sepatu #${idx + 1} (Opsional)",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = AppColors.TextPrimary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        StatusBadge(
                                            status = if (shoePhotos.isEmpty()) "WAITING" else "APPROVED",
                                            labelOverride = if (shoePhotos.isEmpty()) "Opsional" else "${shoePhotos.size} Foto"
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SecondaryButton(
                                            text = "Kamera",
                                            icon = Icons.Outlined.CameraAlt,
                                            onClick = {
                                                activePhotoTargetShoeIndex = idx
                                                val granted = ContextCompat.checkSelfPermission(
                                                    context,
                                                    Manifest.permission.CAMERA
                                                ) == PackageManager.PERMISSION_GRANTED
                                                if (granted) launchCameraForShoe(idx)
                                                else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("create_order_shoe_camera_$idx")
                                        )
                                        SecondaryButton(
                                            text = "Galeri",
                                            icon = Icons.Outlined.PhotoLibrary,
                                            onClick = {
                                                activePhotoTargetShoeIndex = idx
                                                galleryPickerLauncher.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("create_order_shoe_gallery_$idx")
                                        )
                                    }
                                    if (photoErrorShoeIndex == idx && photoErrorText != null) {
                                        Text(
                                            text = photoErrorText!!,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AppColors.Error
                                        )
                                    }
                                    if (shoePhotos.isNotEmpty()) {
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            items(shoePhotos, key = { it.localId }) { photoItem ->
                                                val bmp = remember(photoItem.localId, photoItem.thumbnailBytes, photoItem.thumbnailBase64) {
                                                    val bytes = when {
                                                        photoItem.thumbnailBytes.isNotEmpty() -> photoItem.thumbnailBytes
                                                        photoItem.jpegBytes.isNotEmpty() -> photoItem.jpegBytes
                                                        else -> null
                                                    }
                                                    if (bytes != null) {
                                                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                                    } else {
                                                        Formatters.decodeBase64ToBitmap(photoItem.thumbnailBase64)
                                                    }
                                                }
                                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(64.dp)
                                                            .clip(RoundedCornerShape(AppRadius.Md))
                                                            .background(AppColors.SurfaceSecondary)
                                                            .border(
                                                                width = if (photoItem.isPrimary) 2.dp else 1.dp,
                                                                color = if (photoItem.isPrimary) AppColors.Primary else AppColors.BorderDefault,
                                                                shape = RoundedCornerShape(AppRadius.Md)
                                                            )
                                                    ) {
                                                        if (bmp != null) {
                                                            Image(
                                                                bitmap = bmp.asImageBitmap(),
                                                                contentDescription = photoItem.caption,
                                                                contentScale = ContentScale.Crop,
                                                                modifier = Modifier.fillMaxSize()
                                                            )
                                                        }
                                                        IconButton(
                                                            onClick = {
                                                                val wasPrimary = photoItem.isPrimary
                                                                pendingPhotos.removeAll { it.localId == photoItem.localId }
                                                                if (wasPrimary) {
                                                                    val nextIdx = pendingPhotos.indexOfFirst { it.targetShoeIndex == idx }
                                                                    if (nextIdx >= 0) {
                                                                        pendingPhotos[nextIdx] = pendingPhotos[nextIdx].copy(isPrimary = true)
                                                                    }
                                                                }
                                                            },
                                                            modifier = Modifier
                                                                .align(Alignment.TopEnd)
                                                                .size(22.dp)
                                                                .background(AppColors.SurfacePrimary.copy(alpha = 0.94f), CircleShape)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Outlined.Close,
                                                                contentDescription = "Hapus foto",
                                                                tint = AppColors.Error,
                                                                modifier = Modifier.size(13.dp)
                                                            )
                                                        }
                                                    }
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        modifier = Modifier
                                                            .clickable {
                                                                for (pIdx in pendingPhotos.indices) {
                                                                    if (pendingPhotos[pIdx].targetShoeIndex == idx) {
                                                                        pendingPhotos[pIdx] = pendingPhotos[pIdx].copy(
                                                                            isPrimary = pendingPhotos[pIdx].localId == photoItem.localId
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                            .padding(top = 2.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = if (photoItem.isPrimary) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                                                            contentDescription = "Jadikan foto utama sepatu #${idx + 1}",
                                                            tint = if (photoItem.isPrimary) AppColors.Warning else AppColors.TextMuted,
                                                            modifier = Modifier.size(12.dp)
                                                        )
                                                        Spacer(Modifier.width(2.dp))
                                                        Text(
                                                            text = if (photoItem.isPrimary) "Utama" else "Pilih",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontSize = 10.sp,
                                                            color = if (photoItem.isPrimary) AppColors.PrimaryHover else AppColors.TextMuted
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

                HorizontalDivider(color = AppColors.DividerSubtle)
                Text("Tagihan POS & Pembayaran", style = MaterialTheme.typography.titleMedium, color = AppColors.TextPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = expressFeeText,
                        onValueChange = { expressFeeText = it.filter { c -> c.isDigit() } },
                        label = { Text("Express (Rp)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = deliveryFeeText,
                        onValueChange = { deliveryFeeText = it.filter { c -> c.isDigit() } },
                        label = { Text("Antar-Jemput") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = discountText,
                        onValueChange = { discountText = it.filter { c -> c.isDigit() } },
                        label = { Text("Diskon (Rp)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = amountPaidText,
                        onValueChange = { amountPaidText = it.filter { c -> c.isDigit() } },
                        label = { Text("Bayar / DP (Rp)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("order_dp_input")
                    )
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        DarkFilterChip(
                            selected = amountPaidRp == 0L,
                            label = "Belum Bayar",
                            onClick = { amountPaidText = "0" }
                        )
                    }
                    item {
                        DarkFilterChip(
                            selected = totalBillRp > 0L && amountPaidRp == totalBillRp / 2L,
                            label = "DP 50%",
                            onClick = { amountPaidText = (totalBillRp / 2L).toString() }
                        )
                    }
                    item {
                        DarkFilterChip(
                            selected = totalBillRp > 0L && amountPaidRp >= totalBillRp,
                            label = "Lunas",
                            onClick = { amountPaidText = totalBillRp.toString() }
                        )
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("QRIS", "Transfer Bank", "Tunai")) { m ->
                        DarkFilterChip(
                            selected = paymentMethod == m,
                            label = m,
                            onClick = { paymentMethod = m }
                        )
                    }
                }

                Surface(
                    color = AppColors.SurfaceElevated,
                    shape = RoundedCornerShape(AppRadius.Md),
                    border = BorderStroke(1.dp, AppColors.BorderStrong),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Subtotal Layanan", style = MaterialTheme.typography.bodySmall, color = AppColors.TextSecondary)
                            Text(Formatters.formatRupiah(subtotalRp), style = MaterialTheme.typography.bodySmall.tabular(), color = AppColors.TextPrimary)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Total Tagihan POS", style = MaterialTheme.typography.labelLarge, color = AppColors.TextPrimary, fontWeight = FontWeight.Bold)
                            Text(Formatters.formatRupiah(totalBillRp), style = MaterialTheme.typography.labelLarge.tabular(), color = AppColors.PrimaryHover, fontWeight = FontWeight.Bold)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Sisa Tagihan", style = MaterialTheme.typography.labelSmall, color = AppColors.TextMuted)
                            Text(
                                Formatters.formatRupiah((totalBillRp - amountPaidRp).coerceAtLeast(0L)),
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = if (totalBillRp > amountPaidRp) AppColors.Warning else AppColors.Success
                            )
                        }
                    }
                }

                HorizontalDivider(color = AppColors.DividerSubtle)

                // Optional Per-Shoe Photo Summary Strip
                val shoesWithPhotosCount = shoes.indices.count { sIdx ->
                    pendingPhotos.any { it.targetShoeIndex == sIdx }
                }
                Surface(
                    color = AppColors.SurfaceSecondary,
                    shape = RoundedCornerShape(AppRadius.Md),
                    border = BorderStroke(
                        1.dp,
                        if (pendingPhotos.isNotEmpty()) AppColors.Success.copy(alpha = 0.45f)
                        else AppColors.BorderDefault
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Dokumentasi Foto (Opsional)",
                                style = MaterialTheme.typography.labelLarge,
                                color = AppColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (pendingPhotos.isNotEmpty()) {
                                    "$shoesWithPhotosCount dari ${shoes.size} sepatu dilengkapi foto (${pendingPhotos.size} foto total)."
                                } else {
                                    "Foto bersifat opsional. Order dapat langsung disimpan dan foto bisa ditambah kapan saja."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (pendingPhotos.isNotEmpty()) AppColors.Success else AppColors.TextSecondary
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        StatusBadge(
                            status = if (pendingPhotos.isNotEmpty()) "APPROVED" else "WAITING",
                            labelOverride = if (pendingPhotos.isNotEmpty()) "${pendingPhotos.size} Foto" else "Opsional"
                        )
                    }
                }

                if (validationError != null) {
                    Text(
                        text = validationError ?: "",
                        color = AppColors.Error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            GoldAccentButton(
                text = if (isSubmitting) "Menyimpan..." else "Simpan Order",
                enabled = !isSubmitting,
                onClick = {
                    if (isSubmitting) return@GoldAccentButton
                    val trimmedName = customerName.trim()
                    if (trimmedName.isEmpty()) {
                        validationError = "Nama pelanggan wajib diisi."
                        return@GoldAccentButton
                    }
                    if (shoes.any { it.brand.isBlank() }) {
                        validationError = "Merk untuk setiap sepatu wajib diisi."
                        return@GoldAccentButton
                    }
                    if (shoes.any { it.catalogDisplayName.isBlank() }) {
                        validationError = "Nama layanan untuk setiap sepatu wajib diisi."
                        return@GoldAccentButton
                    }
                    val deadlineMillis = System.currentTimeMillis() + deadlineDays * 24L * 3600L * 1000L
                    onCreateOrder(
                        trimmedName,
                        customerPhone.trim(),
                        orderNotes.trim(),
                        deadlineMillis,
                        shoes.toList(),
                        PosOrderBillingInput(
                            expressFeeRp = expressFeeRp,
                            deliveryFeeRp = deliveryFeeRp,
                            discountRp = discountRp,
                            amountPaidRp = amountPaidRp,
                            paymentMethod = paymentMethod,
                            orderSource = orderSource
                        ),
                        context.applicationContext,
                        pendingPhotos.toList()
                    )
                },
                modifier = Modifier.testTag("confirm_create_order_button")
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSubmitting) {
                Text("Batal", color = AppColors.TextSecondary)
            }
        }
    )
}

@Composable
fun ServicesScreen(
    uiState: ReShoesUiState,
    onSaveTemplate: (ServiceTemplate, String, String, List<ServiceStageConfig>, () -> Unit) -> Unit,
    onCreateCustomTemplate: (String, String, ServiceCode, List<ServiceStageConfig>, () -> Unit) -> Unit = { _, _, _, _, _ -> },
    onSaveCatalogItem: (MasterServiceItem, Boolean, () -> Unit) -> Unit = { _, _, _ -> },
    onDeleteCatalogItem: (MasterServiceItem, () -> Unit) -> Unit = { _, _ -> },
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Katalog & Biaya Bahan, 1 = Template Tahapan Workshop
    var editingTemplate by remember { mutableStateOf<ServiceTemplate?>(null) }
    var showCreateCustomDialog by remember { mutableStateOf(false) }
    var editingCatalogItem by remember { mutableStateOf<MasterServiceItem?>(null) }
    var showCreateCatalogDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppColors.Background)
    ) {
        ReShoesTopBar(
            title = "Master Layanan & Biaya Bahan",
            subtitle = "${uiState.effectiveCatalogItems.size} katalog POS • ${uiState.serviceTemplates.size} alur tahapan",
            onBack = onBack,
            trailing = {
                if (uiState.isManager) {
                    GoldAccentButton(
                        text = "Tambah",
                        icon = Icons.Outlined.Add,
                        onClick = {
                            if (selectedTab == 0) showCreateCatalogDialog = true
                            else showCreateCustomDialog = true
                        },
                        modifier = Modifier.testTag("add_custom_service_button")
                    )
                }
            },
            modifier = Modifier.testTag("services_back_button")
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppSpacing.Md, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DarkFilterChip(
                selected = selectedTab == 0,
                label = "Katalog & Biaya Bahan (${uiState.effectiveCatalogItems.size})",
                onClick = { selectedTab = 0 },
                modifier = Modifier.testTag("services_tab_catalog")
            )
            DarkFilterChip(
                selected = selectedTab == 1,
                label = "Template Tahapan (${uiState.serviceTemplates.size})",
                onClick = { selectedTab = 1 },
                modifier = Modifier.testTag("services_tab_templates")
            )
        }

        if (selectedTab == 0) {
            MasterCatalogTabContent(
                uiState = uiState,
                onEditItem = { item -> editingCatalogItem = item },
                modifier = Modifier.weight(1f)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(AppSpacing.Md),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
            ) {
                if (uiState.serviceTemplates.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "Master Layanan Belum Termuat",
                            subtitle = "Sedang memuat template Reglue, Deep Clean, Repaint, Unyellowing, dan Swap Sole.",
                            icon = Icons.Outlined.Layers
                        )
                    }
                } else {
                items(uiState.serviceTemplates, key = { it.id }) { tpl ->
                    val stages = remember(tpl.stageConfigs) { tpl.parsedStages() }
                    val totalTariff = stages.filter { it.active }.sumOf { it.tariffRp }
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
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = tpl.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = AppColors.TextPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Surface(
                                        color = AppColors.PrimaryTint,
                                        shape = RoundedCornerShape(AppRadius.Pill),
                                        border = BorderStroke(1.dp, AppColors.Primary.copy(alpha = 0.35f))
                                    ) {
                                        Text(
                                            text = "v${tpl.version}",
                                            style = MaterialTheme.typography.labelSmall.tabular(),
                                            color = AppColors.PrimaryHover,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                if (!tpl.description.isNullOrBlank()) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = tpl.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AppColors.TextSecondary
                                    )
                                }
                            }
                            Spacer(Modifier.width(AppSpacing.Xs))
                            SecondaryButton(
                                text = "Edit",
                                icon = Icons.Outlined.Edit,
                                onClick = { editingTemplate = tpl },
                                modifier = Modifier.testTag("edit_service_${tpl.code}")
                            )
                        }

                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Total Tarif Aktif: ${Formatters.formatRupiah(totalTariff)} (${stages.count { it.active }} tahap)",
                            style = MaterialTheme.typography.labelLarge.tabular(),
                            color = AppColors.Success,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(8.dp))

                        stages.forEachIndexed { i, st ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(if (st.active) AppColors.PrimaryTint else AppColors.SurfaceElevated),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${i + 1}",
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = if (st.active) AppColors.PrimaryHover else AppColors.TextMuted,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = st.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (st.active) AppColors.TextPrimary else AppColors.TextMuted,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "${st.estimatedMinutes} mnt • ${if (st.requireQc) "Wajib QC" else "Tanpa QC"} • Foto: " +
                                            listOfNotNull(
                                                if (st.requirePhotoBefore) "Before" else null,
                                                if (st.requirePhotoProcess) "Process" else null,
                                                if (st.requirePhotoAfter) "After" else null
                                            ).joinToString("/").ifEmpty { "Opsional" },
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = AppColors.TextMuted
                                    )
                                }
                                Spacer(Modifier.width(AppSpacing.Xs))
                                Text(
                                    text = Formatters.formatRupiah(st.tariffRp),
                                    style = MaterialTheme.typography.labelLarge.tabular(),
                                    color = AppColors.TextPrimary,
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

    if (showCreateCatalogDialog) {
        EditCatalogItemDialog(
            item = null,
            isNew = true,
            isOwner = uiState.isOwner,
            existingGroups = uiState.effectiveCatalogItems.map { it.groupName }.distinct(),
            inventoryItems = uiState.effectiveInventoryItems,
            onDismiss = { showCreateCatalogDialog = false },
            onSave = { newItem ->
                onSaveCatalogItem(newItem, true) {
                    showCreateCatalogDialog = false
                }
            }
        )
    }

    editingCatalogItem?.let { current ->
        EditCatalogItemDialog(
            item = current,
            isNew = false,
            isOwner = uiState.isOwner,
            existingGroups = uiState.effectiveCatalogItems.map { it.groupName }.distinct(),
            inventoryItems = uiState.effectiveInventoryItems,
            onDismiss = { editingCatalogItem = null },
            onSave = { updated ->
                onSaveCatalogItem(updated, false) {
                    editingCatalogItem = null
                }
            },
            onDelete = if (uiState.isOwner) {
                { target ->
                    onDeleteCatalogItem(target) {
                        editingCatalogItem = null
                    }
                }
            } else null
        )
    }

    editingTemplate?.let { tpl ->
        EditServiceTemplateDialog(
            template = tpl,
            isNew = false,
            onDismiss = { editingTemplate = null },
            onSave = { name, desc, _, updatedStages ->
                onSaveTemplate(tpl, name, desc, updatedStages) {
                    editingTemplate = null
                }
            }
        )
    }

    if (showCreateCustomDialog) {
        val blankTemplate = remember {
            ServiceTemplate(
                id = "tpl_custom_draft",
                code = ServiceCode.DEEP_CLEAN.name,
                name = "",
                description = "",
                version = 0L,
                active = true,
                stageConfigs = listOf(
                    ServiceStageConfig(
                        stageCode = "CUSTOM_STAGE_1",
                        name = "Pengerjaan Utama",
                        description = "Tahap pengerjaan layanan manual",
                        orderIndex = 0L,
                        tariffRp = 20_000L,
                        estimatedMinutes = 45L,
                        requiredSkill = ServiceCode.DEEP_CLEAN.name,
                        requirePhotoBefore = false,
                        requirePhotoProcess = false,
                        requirePhotoAfter = false,
                        requireQc = true,
                        active = true
                    )
                )
            )
        }
        EditServiceTemplateDialog(
            template = blankTemplate,
            isNew = true,
            onDismiss = { showCreateCustomDialog = false },
            onSave = { name, desc, baseCode, stages ->
                onCreateCustomTemplate(name, desc, baseCode, stages) {
                    showCreateCustomDialog = false
                }
            }
        )
    }
}

@Composable
private fun EditServiceTemplateDialog(
    template: ServiceTemplate,
    isNew: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (String, String, ServiceCode, List<ServiceStageConfig>) -> Unit
) {
    var name by remember { mutableStateOf(template.name) }
    var description by remember { mutableStateOf(template.description ?: "") }
    var selectedBaseCode by remember { mutableStateOf(ServiceCode.safeFrom(template.code)) }
    val stages = remember {
        mutableStateListOf<ServiceStageConfig>().apply { addAll(template.parsedStages()) }
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.ModalBackground,
        shape = RoundedCornerShape(AppRadius.Modal),
        title = {
            Text(
                text = if (isNew) "Tambah Layanan Manual" else "Edit ${template.name} → v${template.version + 1}",
                style = MaterialTheme.typography.titleLarge.tabular(),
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
                    label = { Text("Nama Layanan *") },
                    placeholder = { Text("cth. Jahit Sol Custom / Leather Spa") },
                    singleLine = true,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("service_template_name_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Deskripsi Singkat (Opsional)") },
                    maxLines = 2,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth()
                )
                if (isNew) {
                    Text(
                        text = "Alur Skill Teknisi Dasar",
                        style = MaterialTheme.typography.labelLarge,
                        color = AppColors.TextPrimary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(ServiceCode.entries) { code ->
                            DarkFilterChip(
                                selected = selectedBaseCode == code,
                                label = code.displayName,
                                onClick = {
                                    selectedBaseCode = code
                                    for (i in stages.indices) {
                                        stages[i] = stages[i].copy(requiredSkill = code.name)
                                    }
                                }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Tahapan & Tarif (${stages.size})", style = MaterialTheme.typography.titleMedium.tabular(), color = AppColors.TextPrimary)
                    TextButton(
                        onClick = {
                            val nextIdx = stages.size.toLong()
                            stages.add(
                                ServiceStageConfig(
                                    stageCode = "${selectedBaseCode.name}_STAGE_${nextIdx + 1}",
                                    name = "Tahap Baru ${nextIdx + 1}",
                                    description = "Tahap tambahan layanan ${name.ifBlank { selectedBaseCode.displayName }}",
                                    orderIndex = nextIdx,
                                    tariffRp = 15000L,
                                    estimatedMinutes = 30L,
                                    requiredSkill = selectedBaseCode.name,
                                    requirePhotoBefore = false,
                                    requirePhotoProcess = false,
                                    requirePhotoAfter = false,
                                    requireQc = true,
                                    active = true
                                )
                            )
                        }
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, tint = AppColors.PrimaryHover, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Tambah Tahap", color = AppColors.PrimaryHover)
                    }
                }

                stages.forEachIndexed { idx, st ->
                    Surface(
                        color = AppColors.SurfaceSecondary,
                        shape = RoundedCornerShape(AppRadius.Lg),
                        border = BorderStroke(1.dp, AppColors.BorderDefault),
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
                                    text = "Tahap ${idx + 1}",
                                    style = MaterialTheme.typography.labelLarge.tabular(),
                                    color = AppColors.PrimaryHover,
                                    fontWeight = FontWeight.Bold
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Aktif", style = MaterialTheme.typography.labelSmall, color = AppColors.TextSecondary)
                                    Spacer(Modifier.width(6.dp))
                                    Switch(
                                        checked = st.active,
                                        onCheckedChange = { stages[idx] = st.copy(active = it) },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = AppColors.TextInverted,
                                            checkedTrackColor = AppColors.Primary,
                                            uncheckedThumbColor = AppColors.TextSecondary,
                                            uncheckedTrackColor = AppColors.SurfaceElevated
                                        )
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = st.name,
                                onValueChange = { stages[idx] = st.copy(name = it) },
                                label = { Text("Nama Tahap") },
                                singleLine = true,
                                colors = reShoesInputColors(),
                                shape = RoundedCornerShape(AppRadius.Lg),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = st.tariffRp.toString(),
                                    onValueChange = { v ->
                                        val num = v.filter { it.isDigit() }.toLongOrNull() ?: 0L
                                        stages[idx] = st.copy(tariffRp = num)
                                    },
                                    label = { Text("Tarif (Rp)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    colors = reShoesInputColors(),
                                    shape = RoundedCornerShape(AppRadius.Lg),
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = st.estimatedMinutes.toString(),
                                    onValueChange = { v ->
                                        val num = v.filter { it.isDigit() }.toLongOrNull() ?: 15L
                                        stages[idx] = st.copy(estimatedMinutes = num)
                                    },
                                    label = { Text("Est. Mnt") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    colors = reShoesInputColors(),
                                    shape = RoundedCornerShape(AppRadius.Lg),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            val cbColors = CheckboxDefaults.colors(
                                checkedColor = AppColors.Primary,
                                uncheckedColor = AppColors.TextMuted,
                                checkmarkColor = AppColors.TextInverted
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.clickable { stages[idx] = st.copy(requireQc = !st.requireQc) }
                                ) {
                                    Checkbox(checked = st.requireQc, onCheckedChange = { stages[idx] = st.copy(requireQc = it) }, colors = cbColors)
                                    Text("QC", style = MaterialTheme.typography.labelSmall, color = AppColors.TextPrimary)
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.clickable { stages[idx] = st.copy(requirePhotoBefore = !st.requirePhotoBefore) }
                                ) {
                                    Checkbox(checked = st.requirePhotoBefore, onCheckedChange = { stages[idx] = st.copy(requirePhotoBefore = it) }, colors = cbColors)
                                    Text("Before", style = MaterialTheme.typography.labelSmall, color = AppColors.TextPrimary)
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.clickable { stages[idx] = st.copy(requirePhotoAfter = !st.requirePhotoAfter) }
                                ) {
                                    Checkbox(checked = st.requirePhotoAfter, onCheckedChange = { stages[idx] = st.copy(requirePhotoAfter = it) }, colors = cbColors)
                                    Text("After", style = MaterialTheme.typography.labelSmall, color = AppColors.TextPrimary)
                                }
                            }
                        }
                    }
                }

                if (errorMsg != null) {
                    Text(errorMsg ?: "", color = AppColors.Error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            GoldAccentButton(
                text = if (isNew) "Simpan Layanan" else "Simpan Versi Baru",
                onClick = {
                    if (name.isBlank()) {
                        errorMsg = "Nama layanan wajib diisi."
                        return@GoldAccentButton
                    }
                    if (stages.none { it.active }) {
                        errorMsg = "Minimal harus ada 1 tahap aktif."
                        return@GoldAccentButton
                    }
                    val indexed = stages.mapIndexed { idx, s -> s.copy(orderIndex = idx.toLong(), requiredSkill = selectedBaseCode.name) }
                    onSave(name.trim(), description.trim(), selectedBaseCode, indexed)
                },
                modifier = Modifier.testTag("save_service_template_button")
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = AppColors.TextSecondary)
            }
        }
    )
}
