package com.example.ui.screens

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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.HideImage
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import coil.compose.AsyncImage
import coil.request.ImageRequest
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.DefaultPosTemplates
import com.example.data.DrivePhotoCategory
import com.example.data.Order
import com.example.data.OrderPhoto
import com.example.data.OrderPhotoDocType
import com.example.data.Shoe
import com.example.data.WhatsAppDeliveryStatus
import com.example.data.WhatsAppTemplateKey
import com.example.data.WorkAssignment
import com.example.data.remote.GoogleDriveImageLoader
import com.example.data.remote.GoogleDrivePathPolicy
import com.example.ui.ReShoesUiState
import com.example.ui.components.PrimaryButton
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
import com.example.util.ReceiptPrintService
import com.example.util.WhatsAppService
import kotlinx.coroutines.launch
import java.io.File

/**
 * Reusable lazy-loading thumbnail component for POS Order shoe photos.
 * Priority: local staged file -> private Google Drive thumbnail (via authenticated proxy + LRU/disk cache)
 * -> legacy HTTPS Firebase Storage URL -> legacy Base64 fallback.
 * Displays live async upload progress, waiting-sync indicator, and a retry overlay if upload failed.
 */
@Composable
fun OrderPhotoThumbnailBox(
    photo: OrderPhoto?,
    size: Dp = 68.dp,
    onClick: (() -> Unit)? = null,
    onRetryUpload: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val localFile: File? = remember(photo?.id, photo?.filePath) {
        photo?.filePath?.takeIf { it.isNotBlank() }?.let { path ->
            File(path).takeIf { it.exists() && it.length() > 0L }
        }
    }
    val driveThumbFileId: String? = remember(photo?.id, photo?.driveThumbFileId, photo?.driveFileId, photo?.thumbnailUrl, photo?.downloadUrl) {
        photo?.driveThumbFileId?.takeIf { it.isNotBlank() }
            ?: photo?.driveFileId?.takeIf { it.isNotBlank() }
            ?: GoogleDrivePathPolicy.extractDriveFileId(photo?.thumbnailUrl)
            ?: GoogleDrivePathPolicy.extractDriveFileId(photo?.downloadUrl)
    }
    val driveEndpoint = GoogleDriveImageLoader.currentWebAppUrl()
    var driveThumbBmp by remember(photo?.id, driveThumbFileId, driveEndpoint) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(photo?.id, driveThumbFileId, driveEndpoint, localFile) {
        if (localFile == null && !driveThumbFileId.isNullOrBlank()) {
            driveThumbBmp = GoogleDriveImageLoader.loadPrivateDriveBitmap(
                context = context,
                fileId = driveThumbFileId,
                variant = "thumb"
            )
        }
    }

    val httpModel: Any? = remember(photo?.id, photo?.thumbnailUrl, photo?.downloadUrl, localFile, driveThumbFileId) {
        when {
            localFile != null -> localFile
            !driveThumbFileId.isNullOrBlank() -> null
            photo?.thumbnailUrl?.startsWith("http") == true -> photo.thumbnailUrl
            photo?.downloadUrl?.startsWith("http") == true -> photo.downloadUrl
            else -> null
        }
    }
    val legacyBmp = remember(photo?.id, photo?.thumbnailBase64, httpModel, driveThumbBmp) {
        if (httpModel != null || driveThumbBmp != null) null
        else photo?.thumbnailBase64?.takeIf { it.isNotBlank() }?.let { Formatters.decodeBase64ToBitmap(it) }
    }
    val hasVisual = httpModel != null || driveThumbBmp != null || legacyBmp != null
    val shape = RoundedCornerShape(AppRadius.Md)
    val borderColor = when {
        photo?.isFailedUpload == true -> AppColors.Error
        photo?.isWaitingSync == true -> AppColors.Warning
        photo != null -> AppColors.BorderStrong
        else -> AppColors.BorderDefault
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(AppColors.SurfaceSecondary)
            .border(1.dp, borderColor, shape)
            .then(
                when {
                    (photo?.isFailedUpload == true || photo?.isWaitingSync == true) && onRetryUpload != null ->
                        Modifier.clickable(onClick = onRetryUpload)
                    onClick != null && photo != null -> Modifier.clickable(onClick = onClick)
                    else -> Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        when {
            httpModel != null -> {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(httpModel)
                        .crossfade(true)
                        .build(),
                    contentDescription = photo?.caption ?: "Foto sepatu order",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            driveThumbBmp != null -> {
                Image(
                    bitmap = driveThumbBmp!!.asImageBitmap(),
                    contentDescription = photo?.caption ?: "Foto sepatu order",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            legacyBmp != null -> {
                Image(
                    bitmap = legacyBmp.asImageBitmap(),
                    contentDescription = photo?.caption ?: "Foto sepatu order",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            else -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.HideImage,
                        contentDescription = "Foto belum tersedia",
                        tint = AppColors.TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = when {
                            photo?.isUploading == true -> "Mengunggah"
                            photo?.isWaitingSync == true -> "Menunggu"
                            !driveThumbFileId.isNullOrBlank() -> "Memuat..."
                            else -> "Belum ada foto"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = AppColors.TextMuted,
                        fontSize = 9.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        lineHeight = 11.sp
                    )
                }
            }
        }

        // Async Upload Status Overlays
        if (photo?.isUploading == true) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(AppColors.SurfacePrimary.copy(alpha = 0.94f)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 1.6.dp,
                    color = AppColors.DeepNavy
                )
            }
        } else if (photo?.isFailedUpload == true) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(AppColors.PhotoScrim.copy(alpha = 0.56f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (onRetryUpload != null) Icons.Outlined.Refresh else Icons.Outlined.ErrorOutline,
                    contentDescription = "Upload foto gagal, ketuk coba lagi",
                    tint = AppColors.OnNavyPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (photo?.isFailedUpload == true) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(AppColors.ErrorContainer.copy(alpha = 0.95f))
                    .padding(vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (onRetryUpload != null) "Coba Lagi" else "Gagal",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppColors.Error,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        } else if (photo?.isWaitingSync == true) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(AppColors.WarningContainer.copy(alpha = 0.95f))
                    .padding(vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Menunggu Sinkronisasi",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppColors.Warning,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        } else if (photo?.isPrimary == true && hasVisual) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(AppColors.DeepNavy.copy(alpha = 0.86f))
                    .padding(vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Utama",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppColors.BrandGold,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun OrderPhotoFullScreenDialog(
    photo: OrderPhoto,
    orderNumber: String? = null,
    onRetryUpload: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val localFile = remember(photo.id, photo.filePath) {
        photo.filePath.takeIf { it.isNotBlank() }?.let { File(it).takeIf { f -> f.exists() && f.length() > 0L } }
    }
    val driveFullFileId = remember(photo.id, photo.driveFileId, photo.downloadUrl) {
        photo.driveFileId?.takeIf { it.isNotBlank() }
            ?: GoogleDrivePathPolicy.extractDriveFileId(photo.downloadUrl)
    }
    val driveEndpoint = GoogleDriveImageLoader.currentWebAppUrl()
    var driveFullBmp by remember(photo.id, driveFullFileId, driveEndpoint) { mutableStateOf<Bitmap?>(null) }
    var isLoadingDriveFull by remember(photo.id, driveFullFileId, driveEndpoint) {
        mutableStateOf(localFile == null && !driveFullFileId.isNullOrBlank())
    }

    // Full-resolution private Drive photo is loaded ON DEMAND only when this dialog opens
    LaunchedEffect(photo.id, driveFullFileId, driveEndpoint, localFile) {
        if (localFile == null && !driveFullFileId.isNullOrBlank()) {
            isLoadingDriveFull = true
            driveFullBmp = GoogleDriveImageLoader.loadPrivateDriveBitmap(
                context = context,
                fileId = driveFullFileId,
                variant = "full"
            )
            isLoadingDriveFull = false
        } else {
            isLoadingDriveFull = false
        }
    }

    val httpOrLocalModel: Any? = remember(photo.id, photo.downloadUrl, photo.thumbnailUrl, localFile, driveFullFileId) {
        when {
            localFile != null -> localFile
            !driveFullFileId.isNullOrBlank() -> null
            photo.downloadUrl?.startsWith("http") == true -> photo.downloadUrl
            photo.thumbnailUrl?.startsWith("http") == true -> photo.thumbnailUrl
            else -> null
        }
    }
    val legacyBmp = remember(photo.id, photo.filePath, photo.thumbnailBase64, httpOrLocalModel, driveFullBmp) {
        if (httpOrLocalModel != null || driveFullBmp != null) null
        else OrderPhotoStorage.decodeFullPhotoBitmap(photo.filePath, photo.thumbnailBase64)
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AppColors.PhotoScrim.copy(alpha = 0.96f))
                .safeDrawingPadding()
                .padding(AppSpacing.Md)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(AppComponentSize.MinTouchTarget)
                            .clip(CircleShape)
                            .background(AppColors.DeepNavy)
                            .border(1.dp, AppColors.OnNavyDivider, CircleShape)
                            .testTag("order_photo_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Tutup pratinjau foto",
                            tint = AppColors.OnNavyPrimary
                        )
                    }
                }
                Spacer(Modifier.height(AppSpacing.Xs))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        httpOrLocalModel != null -> {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(httpOrLocalModel)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = photo.caption ?: "Foto sepatu order",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(AppRadius.Modal))
                                    .border(1.dp, AppColors.BorderDefault, RoundedCornerShape(AppRadius.Modal))
                            )
                        }
                        driveFullBmp != null -> {
                            Image(
                                bitmap = driveFullBmp!!.asImageBitmap(),
                                contentDescription = photo.caption ?: "Foto sepatu order",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(AppRadius.Modal))
                                    .border(1.dp, AppColors.BorderDefault, RoundedCornerShape(AppRadius.Modal))
                            )
                        }
                        isLoadingDriveFull -> {
                            Surface(
                                color = AppColors.SurfaceSecondary,
                                shape = RoundedCornerShape(AppRadius.Card),
                                border = BorderStroke(1.dp, AppColors.BorderDefault),
                                modifier = Modifier.padding(AppSpacing.Md)
                            ) {
                                Column(
                                    modifier = Modifier.padding(AppSpacing.Md),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(color = AppColors.Primary, strokeWidth = 2.4.dp)
                                    Text(
                                        text = "Memuat foto penuh dari Google Drive Owner...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AppColors.TextSecondary,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                        legacyBmp != null -> {
                            Image(
                                bitmap = legacyBmp.asImageBitmap(),
                                contentDescription = photo.caption ?: "Foto sepatu order",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(AppRadius.Modal))
                                    .border(1.dp, AppColors.BorderDefault, RoundedCornerShape(AppRadius.Modal))
                            )
                        }
                        else -> {
                            Surface(
                                color = AppColors.SurfaceSecondary,
                                shape = RoundedCornerShape(AppRadius.Card),
                                border = BorderStroke(1.dp, AppColors.BorderDefault),
                                modifier = Modifier.padding(AppSpacing.Md)
                            ) {
                                Column(
                                    modifier = Modifier.padding(AppSpacing.Md),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.HideImage,
                                        contentDescription = "File foto tidak ditemukan",
                                        tint = AppColors.TextMuted,
                                        modifier = Modifier.size(32.dp)
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = when {
                                            photo.isUploading -> "Foto sedang diunggah ke Google Drive Owner..."
                                            photo.isWaitingSync -> "Foto menunggu koneksi internet untuk sinkronisasi."
                                            else -> "File foto belum tersedia di server maupun perangkat."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AppColors.TextSecondary,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                val docLabel = photo.driveCategory?.let { DrivePhotoCategory.safeFromFolder(it).labelId }
                    ?: OrderPhotoDocType.safeFrom(photo.docType).labelId
                Text(
                    text = listOfNotNull(orderNumber, docLabel, if (photo.isPrimary) "Foto Utama" else null)
                        .joinToString(" • "),
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    color = AppColors.BrandGold
                )
                if (!photo.caption.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = photo.caption,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppColors.OnNavyPrimary,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(4.dp))
                val kb = (photo.fileSizeBytes / 1024L).coerceAtLeast(1L)
                val statusLabel = photo.uploadStatusEnum.labelId
                val storageBadge = if (photo.isGoogleDriveBacked) "Google Drive Owner" else "Cloud"
                Text(
                    text = "Diunggah ${photo.uploadedByName} • ${Formatters.formatDateTime(photo.createdAt)} • ${kb} KB • $statusLabel ($storageBadge)",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = when {
                        photo.isFailedUpload -> Color(0xFFFCA5A5)
                        photo.isWaitingSync -> AppColors.BrandGold
                        else -> AppColors.OnNavySecondary
                    },
                    textAlign = TextAlign.Center
                )
                if (photo.isFailedUpload || photo.isWaitingSync) {
                    if (!photo.uploadError.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = photo.uploadError,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (photo.isFailedUpload) Color(0xFFFCA5A5) else AppColors.BrandGold,
                            textAlign = TextAlign.Center
                        )
                    }
                    if (onRetryUpload != null) {
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton(
                            text = "Coba Unggah Lagi",
                            icon = Icons.Outlined.Refresh,
                            onClick = {
                                onRetryUpload()
                                onDismiss()
                            },
                            modifier = Modifier.testTag("order_photo_retry_button")
                        )
                    }
                }
            }
        }
    }
}

/**
 * Thermal Receipt Preview, Mini Thermal Print / Reprint, PDF Export, and Direct WhatsApp Handoff Dialog.
 */
@Composable
fun OrderReceiptAndWhatsAppDialog(
    order: Order,
    shoes: List<Shoe>,
    orderPhotos: List<OrderPhoto>,
    uiState: ReShoesUiState,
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
    onRetryOrderPhoto: ((OrderPhoto) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = uiState.printerReceiptSettings

    var isReprint by remember(order.id) { mutableStateOf(false) }
    var isPrinting by remember { mutableStateOf(false) }
    var actionFeedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var fullScreenPhoto by remember { mutableStateOf<OrderPhoto?>(null) }

    val receiptText = remember(order, shoes, settings, uiState.currentUserName, isReprint) {
        ReceiptPrintService.buildPlainTextReceipt(
            order = order,
            shoes = shoes,
            settings = settings,
            cashierName = uiState.currentUserName,
            isReprint = isReprint
        )
    }

    val receiptTemplate = remember(uiState.whatsAppTemplates) {
        uiState.whatsAppTemplates.firstOrNull { it.templateKey == WhatsAppTemplateKey.RECEIPT_POS.name }
            ?: DefaultPosTemplates.defaultWhatsAppTemplates().first()
    }
    var waMessageBody by remember(order.id, receiptTemplate.body, shoes.size) {
        mutableStateOf(WhatsAppService.buildReceiptMessage(receiptTemplate.body, order, shoes))
    }

    val receiptEventKey = remember(order.id) { WhatsAppService.buildReceiptEventKey(order.id) }
    val priorSentCount = remember(uiState.whatsAppMessageLogs, receiptEventKey) {
        uiState.whatsAppMessageLogs.count {
            it.eventKey == receiptEventKey && it.status == WhatsAppDeliveryStatus.OPENED_IN_WHATSAPP.name
        }
    }
    var confirmManualResend by remember(order.id, priorSentCount) { mutableStateOf(priorSentCount == 0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.ModalBackground,
        shape = RoundedCornerShape(AppRadius.Modal),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Kwitansi & WhatsApp",
                        style = MaterialTheme.typography.titleLarge,
                        color = AppColors.TextPrimary
                    )
                    Text(
                        text = "${order.orderNumber} • ${order.customerName}",
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = AppColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(AppComponentSize.MinTouchTarget)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Tutup dialog kwitansi",
                        tint = AppColors.TextSecondary
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Saved Order Shoe Photos Preview Strip
                if (orderPhotos.isNotEmpty()) {
                    Text(
                        text = "Foto Kondisi Awal (${orderPhotos.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = AppColors.TextPrimary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(orderPhotos, key = { it.id }) { p ->
                            OrderPhotoThumbnailBox(
                                photo = p,
                                size = 60.dp,
                                onClick = { fullScreenPhoto = p },
                                onRetryUpload = onRetryOrderPhoto?.let { retry -> { retry(p) } }
                            )
                        }
                    }
                }

                // Mode Switch: Original vs Reprint Watermark
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DarkFilterChip(
                        selected = !isReprint,
                        label = "Kwitansi Asli",
                        onClick = { isReprint = false }
                    )
                    DarkFilterChip(
                        selected = isReprint,
                        label = "Cetak Ulang (Salinan)",
                        onClick = { isReprint = true }
                    )
                }

                // Thermal Receipt Paper Preview (High contrast paper sheet inside dark modal)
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
                        Text(
                            text = "PRATINJAU THERMAL ${settings.paperWidthMm}MM • ${settings.connectionEnum.labelId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF475569),
                            fontWeight = FontWeight.SemiBold
                        )
                        if (settings.showLogo) {
                            Spacer(Modifier.height(8.dp))
                            Image(
                                painter = painterResource(id = R.drawable.ic_reshoes_receipt_silhouette),
                                contentDescription = "Logo Siluet Kwitansi ReShoes",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .width(if (settings.paperWidthMm >= 80) 136.dp else 112.dp)
                                    .height(82.dp)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = receiptText,
                            fontFamily = FontFamily.Monospace,
                            fontSize = if (settings.paperWidthMm >= 80) 9.sp else 10.sp,
                            lineHeight = 13.sp,
                            color = Color(0xFF0F172A)
                        )
                    }
                }

                // Print & PDF Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PrimaryButton(
                        text = if (isPrinting) "Mencetak..." else if (isReprint) "Cetak Salinan" else "Cetak Kwitansi",
                        icon = if (isReprint) Icons.Outlined.ContentCopy else Icons.Outlined.Print,
                        enabled = !isPrinting,
                        onClick = {
                            isPrinting = true
                            scope.launch {
                                val res = ReceiptPrintService.printReceipt(
                                    context = context,
                                    order = order,
                                    shoes = shoes,
                                    settings = settings,
                                    cashierName = uiState.currentUserName,
                                    isReprint = isReprint
                                )
                                isPrinting = false
                                actionFeedback = res.success to res.message
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("receipt_print_button")
                    )
                    SecondaryButton(
                        text = "PDF",
                        icon = Icons.Outlined.PictureAsPdf,
                        onClick = {
                            runCatching {
                                val pdf = ReceiptPrintService.generateReceiptPdf(
                                    context, order, shoes, settings, uiState.currentUserName, isReprint
                                )
                                ReceiptPrintService.shareReceiptPdf(context, pdf, "Kwitansi ${order.orderNumber}")
                                    .getOrThrow()
                                actionFeedback = true to "Kwitansi PDF siap disimpan atau dibagikan."
                            }.onFailure { err ->
                                actionFeedback = false to "Gagal membuat PDF: ${err.localizedMessage ?: "kesalahan sistem"}"
                            }
                        },
                        modifier = Modifier.testTag("receipt_pdf_button")
                    )
                }

                HorizontalDivider(color = AppColors.DividerSubtle)

                // Direct WhatsApp Handoff Section
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Kirim Kwitansi ke WhatsApp",
                        style = MaterialTheme.typography.titleMedium,
                        color = AppColors.TextPrimary
                    )
                    if (priorSentCount > 0) {
                        StatusBadge(
                            status = "APPROVED",
                            labelOverride = "Dibuka ${priorSentCount}x"
                        )
                    }
                }

                val normalizedPhone = remember(order.customerPhone) {
                    WhatsAppService.normalizePhoneNumber(order.customerPhone)
                }
                Text(
                    text = if (normalizedPhone != null) {
                        "Tujuan pelanggan: +$normalizedPhone (akan membuka aplikasi WhatsApp di perangkat)"
                    } else {
                        "Nomor HP pelanggan belum diisi atau format tidak valid."
                    },
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = if (normalizedPhone != null) AppColors.TextSecondary else AppColors.Error
                )

                if (priorSentCount > 0) {
                    Surface(
                        color = AppColors.WarningContainer,
                        shape = RoundedCornerShape(AppRadius.Md),
                        border = BorderStroke(1.dp, AppColors.Warning.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = confirmManualResend,
                                onCheckedChange = { confirmManualResend = it },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = AppColors.Warning,
                                    uncheckedColor = AppColors.TextSecondary
                                )
                            )
                            Text(
                                text = "Kwitansi order ini sudah pernah dibuka di WhatsApp. Centang untuk Kirim Ulang (Manual).",
                                style = MaterialTheme.typography.labelSmall,
                                color = AppColors.Warning
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = waMessageBody,
                    onValueChange = { waMessageBody = it },
                    label = { Text("Pratinjau Pesan WhatsApp (Dapat Diedit)") },
                    minLines = 4,
                    maxLines = 7,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("receipt_wa_message_input")
                )

                val canSendWa = normalizedPhone != null && waMessageBody.isNotBlank() && confirmManualResend && receiptTemplate.active
                PrimaryButton(
                    text = "Buka WhatsApp untuk Mengirim",
                    icon = Icons.Outlined.Chat,
                    enabled = canSendWa,
                    onClick = {
                        val res = WhatsAppService.openWhatsAppWithText(context, order.customerPhone, waMessageBody)
                        actionFeedback = (res.status == WhatsAppDeliveryStatus.OPENED_IN_WHATSAPP) to res.userMessage
                        onRecordWhatsAppLog(
                            receiptEventKey,
                            order.id,
                            order.orderNumber,
                            null,
                            null,
                            WhatsAppTemplateKey.RECEIPT_POS.name,
                            res.normalizedPhone,
                            waMessageBody,
                            null,
                            res.status,
                            priorSentCount > 0,
                            res.errorDetail,
                            res.userMessage
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("receipt_wa_text_button")
                )

                SecondaryButton(
                    text = "Bagikan Kwitansi PDF ke WhatsApp",
                    icon = Icons.Outlined.AttachFile,
                    enabled = canSendWa,
                    onClick = {
                        runCatching {
                            val pdf = ReceiptPrintService.generateReceiptPdf(
                                context, order, shoes, settings, uiState.currentUserName, isReprint
                            )
                            val res = WhatsAppService.shareReceiptPdfToWhatsApp(
                                context, order.customerPhone, waMessageBody, pdf
                            )
                            actionFeedback = (res.status == WhatsAppDeliveryStatus.OPENED_IN_WHATSAPP) to res.userMessage
                            onRecordWhatsAppLog(
                                receiptEventKey,
                                order.id,
                                order.orderNumber,
                                null,
                                null,
                                WhatsAppTemplateKey.RECEIPT_POS.name,
                                res.normalizedPhone,
                                waMessageBody,
                                pdf.absolutePath,
                                res.status,
                                priorSentCount > 0,
                                res.errorDetail,
                                res.userMessage
                            )
                        }.onFailure { err ->
                            actionFeedback = false to "Gagal menyiapkan PDF WhatsApp: ${err.localizedMessage ?: "kesalahan sistem"}"
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("receipt_wa_pdf_button")
                )

                actionFeedback?.let { (ok, msg) ->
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
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup", color = AppColors.TextPrimary)
            }
        }
    )

    fullScreenPhoto?.let { photo ->
        OrderPhotoFullScreenDialog(
            photo = photo,
            orderNumber = order.orderNumber,
            onRetryUpload = onRetryOrderPhoto?.let { retry -> { retry(photo) } },
            onDismiss = { fullScreenPhoto = null }
        )
    }
}

/**
 * Technician / Admin Stage Progress WhatsApp Notification Dialog.
 * Strictly isolated from task status saving: WhatsApp cancellation or error never rolls back progress.
 */
@Composable
fun StageWhatsAppUpdateDialog(
    assignment: WorkAssignment,
    order: Order?,
    shoe: Shoe?,
    uiState: ReShoesUiState,
    isFinalApproved: Boolean = false,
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
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val stageTemplates = remember(uiState.whatsAppTemplates) {
        val list = uiState.whatsAppTemplates.filter { it.templateKey != WhatsAppTemplateKey.RECEIPT_POS.name }
        if (list.isEmpty()) DefaultPosTemplates.defaultWhatsAppTemplates().filter { it.templateKey != WhatsAppTemplateKey.RECEIPT_POS.name }
        else list
    }

    val defaultKey = remember(assignment.stageCode, assignment.stageName, isFinalApproved) {
        WhatsAppTemplateKey.mapFromStage(assignment.stageCode, assignment.stageName, isFinalApproved).name
    }
    var selectedTemplateKey by remember(assignment.id, defaultKey) { mutableStateOf(defaultKey) }
    val selectedTemplate = remember(stageTemplates, selectedTemplateKey) {
        stageTemplates.firstOrNull { it.templateKey == selectedTemplateKey } ?: stageTemplates.first()
    }

    val customerName = order?.customerName ?: shoe?.customerName ?: "Pelanggan ReShoes"
    val customerPhone = order?.customerPhone
    val shoeSummary = listOfNotNull(
        shoe?.brand?.takeIf { it.isNotBlank() },
        shoe?.model?.takeIf { it.isNotBlank() }
    ).joinToString(" ").ifBlank { assignment.shoeSummary ?: assignment.shoeCode }

    var messageBody by remember(selectedTemplate.templateKey, selectedTemplate.body, assignment.id) {
        mutableStateOf(
            WhatsAppService.buildStageUpdateMessage(
                templateBody = selectedTemplate.body,
                orderNumber = assignment.orderNumber,
                customerName = customerName,
                shoeSummary = shoeSummary,
                serviceName = assignment.serviceName,
                stageName = assignment.stageName,
                technicianNotes = assignment.workNotes
            )
        )
    }

    val eventKey = remember(assignment.orderId, assignment.shoeId, assignment.stageCode, selectedTemplateKey) {
        WhatsAppService.buildStageEventKey(
            orderId = assignment.orderId,
            shoeId = assignment.shoeId,
            stageCode = assignment.stageCode,
            eventSuffix = selectedTemplateKey
        )
    }
    val alreadySentCount = remember(uiState.whatsAppMessageLogs, eventKey) {
        uiState.whatsAppMessageLogs.count {
            it.eventKey == eventKey && it.status == WhatsAppDeliveryStatus.OPENED_IN_WHATSAPP.name
        }
    }
    var allowManualResend by remember(eventKey, alreadySentCount) { mutableStateOf(alreadySentCount == 0) }
    var feedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    val normalizedPhone = remember(customerPhone) { WhatsAppService.normalizePhoneNumber(customerPhone) }
    val needsAdminApproval = selectedTemplate.requireAdminApproval && uiState.isTechnician

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.ModalBackground,
        shape = RoundedCornerShape(AppRadius.Modal),
        title = {
            Column {
                Text(
                    text = "Update Progres via WhatsApp",
                    style = MaterialTheme.typography.titleLarge,
                    color = AppColors.TextPrimary
                )
                Text(
                    text = "${assignment.orderNumber} • ${assignment.shoeCode} (${assignment.stageName})",
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = AppColors.TextSecondary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Pilih Template Tahap Pengerjaan",
                    style = MaterialTheme.typography.labelLarge,
                    color = AppColors.TextPrimary
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(stageTemplates, key = { it.templateKey }) { tpl ->
                        DarkFilterChip(
                            selected = selectedTemplateKey == tpl.templateKey,
                            label = tpl.title.take(24),
                            onClick = { selectedTemplateKey = tpl.templateKey }
                        )
                    }
                }

                if (!selectedTemplate.active) {
                    Surface(
                        color = AppColors.WarningContainer,
                        shape = RoundedCornerShape(AppRadius.Md),
                        border = BorderStroke(1.dp, AppColors.Warning.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Template ini sedang dinonaktifkan oleh Owner/Admin di Pengaturan WhatsApp.",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppColors.Warning,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }

                Text(
                    text = if (normalizedPhone != null) {
                        "Pelanggan: $customerName (+$normalizedPhone)"
                    } else {
                        "Pelanggan: $customerName • Nomor WhatsApp kosong/tidak valid"
                    },
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = if (normalizedPhone != null) AppColors.TextSecondary else AppColors.Error
                )

                if (alreadySentCount > 0) {
                    Surface(
                        color = AppColors.WarningContainer,
                        shape = RoundedCornerShape(AppRadius.Md),
                        border = BorderStroke(1.dp, AppColors.Warning.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = allowManualResend,
                                onCheckedChange = { allowManualResend = it },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = AppColors.Warning,
                                    uncheckedColor = AppColors.TextSecondary
                                )
                            )
                            Text(
                                text = "Notifikasi tahap ini sudah pernah dikirim (${alreadySentCount}x). Centang untuk Kirim Ulang (Manual).",
                                style = MaterialTheme.typography.labelSmall,
                                color = AppColors.Warning
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = messageBody,
                    onValueChange = { messageBody = it },
                    label = { Text("Isi Pesan WhatsApp (Dapat Disesuaikan)") },
                    minLines = 5,
                    maxLines = 8,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("stage_wa_message_input")
                )

                Text(
                    text = "Progres tahap di database tetap aman dan tersimpan meskipun pengiriman WhatsApp dibatalkan atau gagal.",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppColors.TextMuted
                )

                feedback?.let { (ok, msg) ->
                    Surface(
                        color = if (ok) AppColors.SuccessContainer else AppColors.ErrorContainer,
                        shape = RoundedCornerShape(AppRadius.Md),
                        border = BorderStroke(1.dp, (if (ok) AppColors.Success else AppColors.Error).copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (ok) AppColors.Success else AppColors.Error,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            val enabled = normalizedPhone != null && messageBody.isNotBlank() && selectedTemplate.active && allowManualResend
            if (needsAdminApproval) {
                PrimaryButton(
                    text = "Ajukan ke Admin",
                    icon = Icons.Outlined.Send,
                    enabled = enabled,
                    onClick = {
                        val msg = "Permintaan kirim update WA untuk ${assignment.orderNumber} dicatat (Menunggu Persetujuan Admin)."
                        onRecordWhatsAppLog(
                            eventKey,
                            assignment.orderId,
                            assignment.orderNumber,
                            assignment.shoeId,
                            assignment.stageCode,
                            selectedTemplate.templateKey,
                            normalizedPhone ?: "",
                            messageBody,
                            null,
                            WhatsAppDeliveryStatus.PENDING_APPROVAL,
                            alreadySentCount > 0,
                            null,
                            msg
                        )
                        feedback = true to msg
                    },
                    modifier = Modifier.testTag("stage_wa_request_approval_button")
                )
            } else {
                PrimaryButton(
                    text = if (alreadySentCount > 0) "Kirim Ulang via WA" else "Buka WhatsApp",
                    icon = if (alreadySentCount > 0) Icons.Outlined.Refresh else Icons.Outlined.Chat,
                    enabled = enabled,
                    onClick = {
                        val res = WhatsAppService.openWhatsAppWithText(context, customerPhone, messageBody)
                        feedback = (res.status == WhatsAppDeliveryStatus.OPENED_IN_WHATSAPP) to res.userMessage
                        onRecordWhatsAppLog(
                            eventKey,
                            assignment.orderId,
                            assignment.orderNumber,
                            assignment.shoeId,
                            assignment.stageCode,
                            selectedTemplate.templateKey,
                            res.normalizedPhone,
                            messageBody,
                            null,
                            res.status,
                            alreadySentCount > 0,
                            res.errorDetail,
                            res.userMessage
                        )
                    },
                    modifier = Modifier.testTag("stage_wa_open_button")
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup", color = AppColors.TextSecondary)
            }
        }
    )
}
