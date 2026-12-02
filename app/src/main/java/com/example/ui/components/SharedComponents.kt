package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.HideImage
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.DrivePhotoCategory
import com.example.data.WorkPhoto
import com.example.data.remote.GoogleDriveImageLoader
import com.example.data.remote.GoogleDrivePathPolicy
import com.example.ui.theme.AppColors
import com.example.ui.theme.AppComponentSize
import com.example.ui.theme.AppIconSize
import com.example.ui.theme.AppRadius
import com.example.ui.theme.AppSpacing
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LocalThemeController
import com.example.ui.theme.tabular
import com.example.util.Formatters
import java.io.File

/**
 * Standardized ReShoes OutlinedTextField color tokens — calibrated for both Warm Paper Light
 * and Obsidian Dark modes.
 */
@Composable
fun reShoesInputColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = AppColors.FocusRing,
    unfocusedBorderColor = AppColors.BorderStrong,
    disabledBorderColor = AppColors.DividerSubtle,
    errorBorderColor = AppColors.Error,
    focusedTextColor = AppColors.TextPrimary,
    unfocusedTextColor = AppColors.TextPrimary,
    disabledTextColor = AppColors.TextDisabled,
    focusedContainerColor = if (AppColors.isDark) AppColors.SurfaceSecondary else AppColors.SurfacePrimary,
    unfocusedContainerColor = if (AppColors.isDark) AppColors.SurfaceSecondary else AppColors.SurfacePrimary,
    disabledContainerColor = AppColors.SurfaceSecondary,
    focusedLabelColor = AppColors.PrimaryHover,
    unfocusedLabelColor = AppColors.TextSecondary,
    cursorColor = AppColors.FocusRing,
    focusedPlaceholderColor = AppColors.TextMuted,
    unfocusedPlaceholderColor = AppColors.TextMuted
)

@Composable
fun AppearanceModePicker(modifier: Modifier = Modifier) {
    val themeController = LocalThemeController.current

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)
    ) {
        AppThemeMode.entries.forEach { mode ->
            FilterChip(
                selected = themeController.mode == mode,
                onClick = { themeController.onSelectMode(mode) },
                label = {
                    Text(
                        text = mode.shortLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("appearance_mode_${mode.storageKey}")
            )
        }
    }
}

/**
 * Editorial Surface-Integrated Header Bar (Warm Ivory in Light Mode, Deep Obsidian in Dark Mode)
 * with a crisp 1dp hairline rule.
 */
@Composable
fun ReShoesTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(AppColors.SurfacePrimary)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = AppComponentSize.TopBarHeight)
                .padding(horizontal = AppSpacing.Md, vertical = AppSpacing.Xxs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(AppComponentSize.MinTouchTarget)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Kembali",
                        tint = AppColors.TextPrimary,
                        modifier = Modifier.size(AppIconSize.Nav)
                    )
                }
                Spacer(Modifier.width(AppSpacing.Xxs))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = AppColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(AppSpacing.Xs))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs),
                    content = trailing
                )
            }
        }
        HorizontalDivider(thickness = AppComponentSize.BorderHairline, color = AppColors.BorderDefault)
    }
}

/**
 * Layered Surface Card — subtle 1dp hairline border instead of heavy elevation shadows.
 */
@Composable
fun ReShoesCard(
    modifier: Modifier = Modifier,
    containerColor: Color = AppColors.SurfacePrimary,
    borderColor: Color = AppColors.BorderDefault,
    contentPadding: PaddingValues = PaddingValues(AppSpacing.Md),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(AppRadius.Card)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = containerColor,
        border = BorderStroke(AppComponentSize.BorderHairline, borderColor)
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

/**
 * Consistent Section Header with optional right-aligned action or metadata.
 */
@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = AppColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(AppSpacing.Xs))
            trailing()
        }
    }
}

/**
 * High-contrast Primary CTA Button (Deep Navy #06243A with Pure White #FFFFFF text -> 15.4:1 contrast).
 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.defaultMinSize(minHeight = AppComponentSize.ButtonHeight),
        shape = RoundedCornerShape(AppRadius.Lg),
        colors = ButtonDefaults.buttonColors(
            containerColor = AppColors.Primary,
            contentColor = AppColors.TextInverted,
            disabledContainerColor = AppColors.SurfaceElevated,
            disabledContentColor = AppColors.TextDisabled
        ),
        contentPadding = PaddingValues(horizontal = AppSpacing.Md, vertical = AppSpacing.Xs)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(AppIconSize.Default)
            )
            Spacer(Modifier.width(AppSpacing.Xs))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Brand Gold Priority Accent Button (#F5C744 with Deep Navy #06243A text -> 10.8:1 contrast).
 * Reserved exclusively for high-priority primary CTAs (e.g., Order Baru, Tambah Layanan).
 */
@Composable
fun GoldAccentButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.defaultMinSize(minHeight = AppComponentSize.ButtonHeight),
        shape = RoundedCornerShape(AppRadius.Lg),
        colors = ButtonDefaults.buttonColors(
            containerColor = AppColors.BrandGold,
            contentColor = AppColors.OnGold,
            disabledContainerColor = AppColors.SurfaceElevated,
            disabledContentColor = AppColors.TextDisabled
        ),
        contentPadding = PaddingValues(horizontal = AppSpacing.Md, vertical = AppSpacing.Xs)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(AppIconSize.Default)
            )
            Spacer(Modifier.width(AppSpacing.Xs))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Secondary Neutral Action Button (Pure White surface with Cool Gray border and Deep Navy text).
 */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.defaultMinSize(minHeight = AppComponentSize.ButtonHeight),
        shape = RoundedCornerShape(AppRadius.Lg),
        border = BorderStroke(1.dp, if (enabled) AppColors.BorderStrong else AppColors.DividerSubtle),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = AppColors.Secondary,
            contentColor = AppColors.TextPrimary,
            disabledContainerColor = AppColors.SurfaceSecondary,
            disabledContentColor = AppColors.TextDisabled
        ),
        contentPadding = PaddingValues(horizontal = AppSpacing.Md, vertical = AppSpacing.Xs)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(AppIconSize.Default)
            )
            Spacer(Modifier.width(AppSpacing.Xs))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Destructive Action Button (#F06A73 semantic error container with icon + high contrast label).
 */
@Composable
fun DestructiveButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.defaultMinSize(minHeight = AppComponentSize.ButtonHeight),
        shape = RoundedCornerShape(AppRadius.Lg),
        border = BorderStroke(1.dp, AppColors.Error.copy(alpha = 0.55f)),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = AppColors.ErrorContainer,
            contentColor = AppColors.Error,
            disabledContainerColor = AppColors.SurfaceSecondary,
            disabledContentColor = AppColors.TextDisabled
        ),
        contentPadding = PaddingValues(horizontal = AppSpacing.Md, vertical = AppSpacing.Xs)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(AppSpacing.Xs))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private data class StatusVisual(
    val bg: Color,
    val fg: Color,
    val label: String,
    val icon: ImageVector
)

/**
 * Semantic Status Badge — pairs color with an icon indicator and concise text
 * (never relies on color alone to convey meaning).
 */
@Composable
fun StatusBadge(
    status: String,
    labelOverride: String? = null,
    modifier: Modifier = Modifier
) {
    val visual = when (status) {
        "WAITING", "OPEN" -> StatusVisual(
            AppColors.InfoContainer,
            AppColors.Info,
            "Menunggu",
            Icons.Outlined.HourglassEmpty
        )
        "CLAIMED" -> StatusVisual(
            AppColors.AccentPurpleContainer,
            AppColors.AccentPurple,
            "Diambil",
            Icons.Outlined.TaskAlt
        )
        "IN_PROGRESS" -> StatusVisual(
            AppColors.WarningContainer,
            AppColors.Warning,
            "Dikerjakan",
            Icons.Outlined.Schedule
        )
        "PENDING_QC", "REVIEWED" -> StatusVisual(
            AppColors.PrimaryTint,
            AppColors.PrimaryHover,
            "Menunggu QC",
            Icons.Outlined.Verified
        )
        "APPROVED", "COMPLETED", "PAID", "VERIFIED", "RESET_EXECUTED" -> StatusVisual(
            AppColors.SuccessContainer,
            AppColors.Success,
            when (status) {
                "COMPLETED" -> "Selesai"
                "PAID" -> "Lunas"
                "VERIFIED" -> "Terverifikasi"
                "RESET_EXECUTED" -> "Reset Selesai"
                else -> "Disetujui"
            },
            Icons.Outlined.CheckCircle
        )
        "REWORK", "REJECTED" -> StatusVisual(
            AppColors.ErrorContainer,
            AppColors.Error,
            if (status == "REWORK") "Perbaikan" else "Ditolak",
            Icons.Outlined.ErrorOutline
        )
        "PARTIALLY_PAID" -> StatusVisual(
            AppColors.WarningContainer,
            AppColors.Warning,
            "Sebagian",
            Icons.Outlined.Schedule
        )
        "ARCHIVED" -> StatusVisual(
            AppColors.SurfaceElevated,
            AppColors.TextSecondary,
            "Diarsipkan",
            Icons.Outlined.Inventory2
        )
        "LOCKED", "DRAFT", "GENERATED" -> StatusVisual(
            AppColors.SurfaceElevated,
            AppColors.TextSecondary,
            when (status) {
                "LOCKED" -> "Terkunci"
                "DRAFT" -> "Draf"
                else -> "Dibuat"
            },
            Icons.Outlined.Inventory2
        )
        else -> StatusVisual(
            AppColors.PrimaryTint,
            AppColors.PrimaryHover,
            status,
            Icons.Outlined.TaskAlt
        )
    }
    Surface(
        color = visual.bg,
        shape = RoundedCornerShape(AppRadius.Pill),
        border = BorderStroke(AppComponentSize.BorderHairline, visual.fg.copy(alpha = 0.24f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(visual.fg)
            )
            Text(
                text = labelOverride ?: visual.label,
                color = visual.fg,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Editorial Ledger KPI Card — clean left accent rule, tracked uppercase label,
 * subtle unboxed micro-icon, and crisp JetBrains Mono tabular value.
 */
@Composable
fun KpiMetricCard(
    title: String,
    value: String,
    subtitle: String? = null,
    icon: ImageVector,
    accentColor: Color = AppColors.Primary,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val shape = RoundedCornerShape(AppRadius.Card)
    Surface(
        modifier = modifier
            .then(if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = AppColors.SurfacePrimary,
        border = BorderStroke(AppComponentSize.BorderHairline, AppColors.BorderDefault)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(34.dp)
                    .padding(top = 2.dp)
                    .clip(RoundedCornerShape(AppRadius.Pill))
                    .background(accentColor)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            letterSpacing = 0.6.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = AppColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = accentColor.copy(alpha = 0.85f),
                        modifier = Modifier.size(15.dp)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineSmall.tabular(),
                    color = AppColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = AppColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun EmptyStateCard(
    title: String,
    subtitle: String,
    icon: ImageVector = Icons.Outlined.Inbox,
    modifier: Modifier = Modifier
) {
    ReShoesCard(
        modifier = modifier,
        containerColor = AppColors.SurfacePrimary,
        borderColor = AppColors.BorderDefault,
        contentPadding = PaddingValues(AppSpacing.Xl)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = AppColors.TextMuted,
                modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.height(AppSpacing.Sm))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = AppColors.TextPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(AppSpacing.Xxs))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = AppColors.TextMuted,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun ServiceMixBarChart(
    serviceMix: Map<String, Int>,
    modifier: Modifier = Modifier
) {
    ReShoesCard(
        modifier = modifier,
        containerColor = AppColors.SurfacePrimary,
        borderColor = AppColors.BorderDefault,
        contentPadding = PaddingValues(14.dp)
    ) {
        Text(
            text = "Distribusi Layanan",
            style = MaterialTheme.typography.titleMedium,
            color = AppColors.TextPrimary
        )
        Spacer(Modifier.height(10.dp))
        if (serviceMix.isEmpty()) {
            Text(
                text = "Belum ada sepatu aktif untuk ditampilkan.",
                style = MaterialTheme.typography.bodySmall,
                color = AppColors.TextMuted
            )
        } else {
            val maxCount = (serviceMix.values.maxOrNull() ?: 1).coerceAtLeast(1)
            val barColors = listOf(
                AppColors.Primary,
                AppColors.Success,
                AppColors.Info,
                AppColors.Warning,
                AppColors.AccentPurple
            )
            serviceMix.entries.forEachIndexed { idx, (service, count) ->
                val ratio = count.toFloat() / maxCount.toFloat()
                val color = barColors[idx % barColors.size]
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = service,
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.TextPrimary,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(AppSpacing.Xs))
                        Text(
                            text = "$count pasang",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = AppColors.TextSecondary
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
                                .fillMaxWidth(ratio.coerceIn(0.06f, 1f))
                                .height(7.dp)
                                .clip(RoundedCornerShape(AppRadius.Pill))
                                .background(color)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun QcPassRateCard(
    qcPassRate: Int,
    reworkRate: Int,
    totalInspections: Int,
    modifier: Modifier = Modifier
) {
    ReShoesCard(
        modifier = modifier,
        containerColor = AppColors.SurfacePrimary,
        borderColor = AppColors.BorderDefault,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(72.dp),
                contentAlignment = Alignment.Center
            ) {
                val trackColor = AppColors.SurfaceElevated
                val passColor = AppColors.Success
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidth = 8.dp.toPx()
                    val inset = strokeWidth / 2f
                    val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                    drawArc(
                        color = trackColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = passColor,
                        startAngle = -90f,
                        sweepAngle = (qcPassRate / 100f) * 360f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }
                Text(
                    text = "$qcPassRate%",
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextPrimary
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Tingkat Lolos QC",
                    style = MaterialTheme.typography.titleMedium,
                    color = AppColors.TextPrimary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "$totalInspections pemeriksaan QC tercatat",
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = AppColors.TextSecondary
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusBadge(status = "APPROVED", labelOverride = "Lolos $qcPassRate%")
                    StatusBadge(status = "REWORK", labelOverride = "Perbaikan $reworkRate%")
                }
            }
        }
    }
}

@Composable
fun WorkPhotoThumbnail(
    photo: WorkPhoto,
    size: Dp = 80.dp,
    onRetryUpload: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val localFile: File? = remember(photo.id, photo.localFilePath) {
        photo.localFilePath?.takeIf { it.isNotBlank() }?.let { File(it).takeIf { f -> f.exists() && f.length() > 0L } }
    }
    val driveThumbFileId: String? = remember(photo.id, photo.driveThumbFileId, photo.driveFileId, photo.thumbnailUrl, photo.downloadUrl) {
        photo.driveThumbFileId?.takeIf { it.isNotBlank() }
            ?: photo.driveFileId?.takeIf { it.isNotBlank() }
            ?: GoogleDrivePathPolicy.extractDriveFileId(photo.thumbnailUrl)
            ?: GoogleDrivePathPolicy.extractDriveFileId(photo.downloadUrl)
    }
    val driveEndpoint = GoogleDriveImageLoader.currentWebAppUrl()
    var driveThumbBmp by remember(photo.id, driveThumbFileId, driveEndpoint) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(photo.id, driveThumbFileId, driveEndpoint, localFile) {
        if (localFile == null && !driveThumbFileId.isNullOrBlank()) {
            driveThumbBmp = GoogleDriveImageLoader.loadPrivateDriveBitmap(
                context = context,
                fileId = driveThumbFileId,
                variant = "thumb"
            )
        }
    }

    val httpOrLocalModel: Any? = remember(photo.id, photo.thumbnailUrl, photo.downloadUrl, localFile, driveThumbFileId) {
        when {
            localFile != null -> localFile
            !driveThumbFileId.isNullOrBlank() -> null
            photo.thumbnailUrl?.startsWith("http") == true -> photo.thumbnailUrl
            photo.downloadUrl?.startsWith("http") == true -> photo.downloadUrl
            else -> null
        }
    }
    val legacyBmp: Bitmap? = remember(photo.id, photo.imageBase64, httpOrLocalModel, driveThumbBmp) {
        if (httpOrLocalModel != null || driveThumbBmp != null) null
        else photo.imageBase64.takeIf { it.isNotBlank() }?.let { Formatters.decodeBase64ToBitmap(it) }
    }
    val borderColor = when {
        photo.isFailedUpload -> AppColors.Error
        photo.isWaitingSync -> AppColors.Warning
        else -> AppColors.BorderDefault
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(size)
            .clickable(onClick = {
                if ((photo.isFailedUpload || photo.isWaitingSync) && onRetryUpload != null) onRetryUpload() else onClick()
            })
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(AppRadius.Lg))
                .background(AppColors.SurfaceSecondary)
                .border(1.dp, borderColor, RoundedCornerShape(AppRadius.Lg)),
            contentAlignment = Alignment.Center
        ) {
            when {
                httpOrLocalModel != null -> {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(httpOrLocalModel)
                            .crossfade(true)
                            .build(),
                        contentDescription = photo.photoType,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                driveThumbBmp != null -> {
                    Image(
                        bitmap = driveThumbBmp!!.asImageBitmap(),
                        contentDescription = photo.photoType,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                legacyBmp != null -> {
                    Image(
                        bitmap = legacyBmp.asImageBitmap(),
                        contentDescription = photo.photoType,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                else -> {
                    Icon(
                        imageVector = Icons.Outlined.HideImage,
                        contentDescription = "Foto belum tersedia",
                        tint = AppColors.TextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (photo.isUploading) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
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
            } else if (photo.isFailedUpload) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(AppColors.PhotoScrim.copy(alpha = 0.56f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (onRetryUpload != null) Icons.Outlined.Refresh else Icons.Outlined.ErrorOutline,
                        contentDescription = "Upload gagal, ketuk coba lagi",
                        tint = AppColors.OnNavyPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(AppColors.ErrorContainer.copy(alpha = 0.92f))
                        .padding(vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (onRetryUpload != null) "Coba Lagi" else "Gagal",
                        style = MaterialTheme.typography.labelSmall,
                        color = AppColors.Error,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            } else if (photo.isWaitingSync) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(AppColors.WarningContainer.copy(alpha = 0.92f))
                        .padding(vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Menunggu Sync",
                        style = MaterialTheme.typography.labelSmall,
                        color = AppColors.Warning,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = photo.photoType.replace("_", " "),
            style = MaterialTheme.typography.labelSmall,
            color = when {
                photo.isFailedUpload -> AppColors.Error
                photo.isWaitingSync -> AppColors.Warning
                else -> AppColors.TextSecondary
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun FullScreenPhotoDialog(
    photo: WorkPhoto,
    onRetryUpload: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val localFile = remember(photo.id, photo.localFilePath) {
        photo.localFilePath?.takeIf { it.isNotBlank() }?.let { File(it).takeIf { f -> f.exists() && f.length() > 0L } }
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

    // Full-resolution photo is fetched ONLY when opened in full-screen view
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
    val legacyBmp = remember(photo.id, photo.imageBase64, httpOrLocalModel, driveFullBmp) {
        if (httpOrLocalModel != null || driveFullBmp != null) null
        else photo.imageBase64.takeIf { it.isNotBlank() }?.let { Formatters.decodeBase64ToBitmap(it) }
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
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Tutup foto",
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
                                contentDescription = photo.caption ?: photo.photoType,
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
                                contentDescription = photo.caption ?: photo.photoType,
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
                                contentDescription = photo.caption ?: photo.photoType,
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
                                        contentDescription = "Foto tidak tersedia",
                                        tint = AppColors.TextMuted,
                                        modifier = Modifier.size(32.dp)
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = when {
                                            photo.isUploading -> "Foto sedang diunggah ke Google Drive Owner..."
                                            photo.isWaitingSync -> "Foto menunggu koneksi internet untuk sinkronisasi."
                                            else -> "File foto belum tersedia."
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
                val catLabel = photo.driveCategory?.let { DrivePhotoCategory.safeFromFolder(it).labelId }
                Text(
                    text = listOfNotNull(photo.shoeCode?.takeIf { it.isNotBlank() }, photo.photoType, catLabel)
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
                val statusLabel = photo.uploadStatusEnum.labelId
                val storageBadge = if (photo.isGoogleDriveBacked) "Google Drive Owner" else "Cloud"
                Text(
                    text = "Diunggah oleh ${photo.uploadedByName} • ${Formatters.formatDateTime(photo.createdAt)} • $statusLabel ($storageBadge)",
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
                            text = "Coba Lagi Upload",
                            icon = Icons.Outlined.Refresh,
                            onClick = {
                                onRetryUpload()
                                onDismiss()
                            },
                            modifier = Modifier.testTag("work_photo_retry_button")
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ShoeQrCodeDialog(
    shoeCode: String,
    qrPayload: String,
    subtitle: String,
    onDismiss: () -> Unit
) {
    val matrix = remember(qrPayload) { Formatters.buildQrMatrix(qrPayload) }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(AppRadius.Modal),
            color = AppColors.ModalBackground,
            border = BorderStroke(1.dp, AppColors.BorderStrong)
        ) {
            Column(
                modifier = Modifier.padding(AppSpacing.Lg),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.QrCode2,
                        contentDescription = "QR Sepatu",
                        tint = AppColors.PrimaryHover,
                        modifier = Modifier.size(AppIconSize.Default)
                    )
                    Text(
                        text = "Label QR Sepatu",
                        style = MaterialTheme.typography.titleLarge,
                        color = AppColors.TextPrimary
                    )
                }
                Spacer(Modifier.height(14.dp))
                // High-contrast light pad strictly for QR optical scanner legibility
                Box(
                    modifier = Modifier
                        .size(196.dp)
                        .clip(RoundedCornerShape(AppRadius.Card))
                        .background(AppColors.QrPaperLight)
                        .border(1.dp, AppColors.BorderStrong, RoundedCornerShape(AppRadius.Card))
                        .padding(14.dp)
                ) {
                    val qrDotColor = AppColors.DeepNavy
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val n = matrix.size
                        val cellW = size.width / n
                        val cellH = size.height / n
                        for (r in 0 until n) {
                            for (c in 0 until n) {
                                if (matrix[r][c]) {
                                    drawRect(
                                        color = qrDotColor,
                                        topLeft = Offset(c * cellW, r * cellH),
                                        size = Size(cellW + 0.5f, cellH + 0.5f)
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(AppSpacing.Sm))
                Text(
                    text = shoeCode,
                    style = MaterialTheme.typography.headlineSmall.tabular(),
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextPrimary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = qrPayload,
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = AppColors.TextMuted
                )
                Spacer(Modifier.height(AppSpacing.Md))
                SecondaryButton(
                    text = "Tutup",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
