package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AppColors
import com.example.ui.theme.AppComponentSize
import com.example.ui.theme.AppRadius
import com.example.ui.theme.AppSpacing
import com.example.ui.theme.tabular

/**
 * Display modes supported by [ReShoesResponsiveTable].
 * - [CARD_LIST]: Compact mobile-friendly vertical card list (zero horizontal clipping).
 * - [HORIZONTAL_TABLE]: Dense multi-column table with smooth horizontal scroll & visual scroll cue.
 */
enum class TableViewMode(val labelId: String) {
    CARD_LIST("Kartu"),
    HORIZONTAL_TABLE("Tabel")
}

data class ResponsiveTableColumn(
    val id: String,
    val header: String,
    val width: Dp,
    val alignEnd: Boolean = false
)

data class ResponsiveTableCell(
    val text: String,
    val color: Color? = null,
    val bold: Boolean = false,
    val isStatusBadge: Boolean = false
)

data class ResponsiveTableRowData<T>(
    val key: String,
    val item: T,
    val cardTitle: String,
    val cardSubtitle: String? = null,
    val cardStatus: String? = null,
    val cardHighlightLabel: String? = null,
    val cardHighlightValue: String? = null,
    val cardHighlightColor: Color? = null,
    val cardActionLabel: String? = null,
    val cells: List<ResponsiveTableCell>
)

/**
 * Compact ReShoes segmented toggle allowing users on any screen size to switch between
 * Card-List View and Horizontal Scroll Table View.
 */
@Composable
fun ResponsiveViewModeToggle(
    mode: TableViewMode,
    onModeChange: (TableViewMode) -> Unit,
    modifier: Modifier = Modifier,
    onDarkSurface: Boolean = false,
    testTagPrefix: String = "table_mode"
) {
    val containerColor = if (onDarkSurface) AppColors.DarkNavy else AppColors.SurfaceSecondary
    val borderColor = if (onDarkSurface) AppColors.OnNavyDivider else AppColors.BorderStrong

    Surface(
        modifier = modifier,
        color = containerColor,
        shape = RoundedCornerShape(AppRadius.Md),
        border = BorderStroke(AppComponentSize.BorderHairline, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TableViewMode.entries.forEach { option ->
                val selected = mode == option
                val pillColor = when {
                    selected && onDarkSurface -> AppColors.BrandGold
                    selected -> AppColors.DeepNavy
                    else -> Color.Transparent
                }
                val contentColor = when {
                    selected && onDarkSurface -> AppColors.DeepNavy
                    selected -> AppColors.OnNavyPrimary
                    onDarkSurface -> AppColors.OnNavySecondary
                    else -> AppColors.TextSecondary
                }
                val icon = if (option == TableViewMode.CARD_LIST) {
                    Icons.Outlined.ViewAgenda
                } else {
                    Icons.Outlined.TableChart
                }

                Box(
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .clip(RoundedCornerShape(AppRadius.Sm))
                        .background(pillColor)
                        .clickable { onModeChange(option) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("${testTagPrefix}_${option.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = "Tampilan ${option.labelId}",
                            tint = contentColor,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = option.labelId,
                            style = MaterialTheme.typography.labelSmall,
                            color = contentColor,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Container-aware responsive table component for production & operational datasets.
 *
 * Uses [BoxWithConstraints] to default to [TableViewMode.CARD_LIST] on compact screens (< 600.dp)
 * and [TableViewMode.HORIZONTAL_TABLE] on tablet/expanded screens (>= 600.dp), while giving users
 * an instant toggle between Card-List View and Horizontal Scroll Table View.
 */
@Composable
fun <T> ReShoesResponsiveTable(
    columns: List<ResponsiveTableColumn>,
    rows: List<ResponsiveTableRowData<T>>,
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    footerCells: List<ResponsiveTableCell>? = null,
    footerTitle: String = "TOTAL",
    emptyTitle: String = "Belum Ada Data",
    emptySubtitle: String = "Data produksi akan muncul di sini saat tersedia.",
    externalMode: TableViewMode? = null,
    onExternalModeChange: ((TableViewMode) -> Unit)? = null,
    showModeToggle: Boolean = true,
    onRowClick: ((T) -> Unit)? = null,
    cardItemContent: (@Composable (ResponsiveTableRowData<T>) -> Unit)? = null,
    testTagPrefix: String = "responsive_table"
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val isCompactWidth = maxWidth < 600.dp
        var userSelectedModeName by rememberSaveable(testTagPrefix) { mutableStateOf<String?>(null) }

        val effectiveMode = externalMode
            ?: userSelectedModeName?.let { saved -> TableViewMode.entries.firstOrNull { it.name == saved } }
            ?: if (isCompactWidth) TableViewMode.CARD_LIST else TableViewMode.HORIZONTAL_TABLE

        val handleModeChange: (TableViewMode) -> Unit = { newMode ->
            if (onExternalModeChange != null) {
                onExternalModeChange(newMode)
            } else {
                userSelectedModeName = newMode.name
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Xs)
        ) {
            if (!title.isNullOrBlank() || showModeToggle) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!title.isNullOrBlank()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                color = AppColors.TextPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!subtitle.isNullOrBlank()) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AppColors.TextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }

                    if (showModeToggle) {
                        Spacer(Modifier.width(AppSpacing.Xs))
                        ResponsiveViewModeToggle(
                            mode = effectiveMode,
                            onModeChange = handleModeChange,
                            testTagPrefix = testTagPrefix
                        )
                    }
                }
            }

            if (rows.isEmpty()) {
                EmptyStateCard(
                    title = emptyTitle,
                    subtitle = emptySubtitle
                )
            } else {
                AnimatedContent(
                    targetState = effectiveMode,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "responsive_table_mode"
                ) { mode ->
                    when (mode) {
                        TableViewMode.HORIZONTAL_TABLE -> {
                            HorizontalScrollProductionTable(
                                columns = columns,
                                rows = rows,
                                footerCells = footerCells,
                                onRowClick = onRowClick,
                                testTagPrefix = testTagPrefix
                            )
                        }
                        TableViewMode.CARD_LIST -> {
                            CardListProductionView(
                                columns = columns,
                                rows = rows,
                                footerCells = footerCells,
                                footerTitle = footerTitle,
                                onRowClick = onRowClick,
                                cardItemContent = cardItemContent,
                                testTagPrefix = testTagPrefix
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dense multi-column table wrapped in horizontal scroll with a live scroll hint indicator so mobile
 * users always see when extra columns exist off-screen.
 */
@Composable
fun <T> HorizontalScrollProductionTable(
    columns: List<ResponsiveTableColumn>,
    rows: List<ResponsiveTableRowData<T>>,
    modifier: Modifier = Modifier,
    footerCells: List<ResponsiveTableCell>? = null,
    onRowClick: ((T) -> Unit)? = null,
    testTagPrefix: String = "horizontal_table"
) {
    val scrollState = rememberScrollState()
    val canScrollHorizontally = scrollState.maxValue > 0
    val scrollFraction = if (scrollState.maxValue > 0) {
        (scrollState.value.toFloat() / scrollState.maxValue.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("${testTagPrefix}_scroll_view"),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Xxs)
    ) {
        if (canScrollHorizontally) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Compact scroll progress bar
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(AppRadius.Pill))
                        .background(AppColors.BorderDefault)
                ) {
                    val thumbFrac = (0.28f + scrollFraction * 0.72f).coerceIn(0.28f, 1f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(thumbFrac)
                            .height(4.dp)
                            .clip(RoundedCornerShape(AppRadius.Pill))
                            .background(AppColors.DeepNavy)
                    )
                }
                Spacer(Modifier.width(AppSpacing.Xs))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (scrollState.canScrollForward) "Geser kanan" else "Akhir kolom",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (scrollState.canScrollForward) AppColors.PrimaryHover else AppColors.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    )
                    if (scrollState.canScrollForward) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = "Geser tabel ke kanan",
                            tint = AppColors.PrimaryHover,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = AppColors.SurfacePrimary,
            shape = RoundedCornerShape(AppRadius.Lg),
            border = BorderStroke(AppComponentSize.BorderHairline, AppColors.BorderDefault)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(scrollState)
            ) {
                // Header Row — ReShoes Deep Navy #06243A
                Row(
                    modifier = Modifier
                        .background(AppColors.DeepNavy)
                        .padding(horizontal = AppSpacing.Sm, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)
                ) {
                    columns.forEach { col ->
                        Text(
                            text = col.header,
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = AppColors.OnNavyPrimary,
                            fontWeight = FontWeight.Bold,
                            textAlign = if (col.alignEnd) TextAlign.End else TextAlign.Start,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(col.width)
                        )
                    }
                }

                // Body Rows — Alternating Pure White / Off White
                rows.forEachIndexed { rowIndex, row ->
                    val rowBg = if (rowIndex % 2 == 1) AppColors.SurfaceSecondary else AppColors.SurfacePrimary
                    val rowModifier = Modifier
                        .background(rowBg)
                        .then(
                            if (onRowClick != null) {
                                Modifier.clickable { onRowClick(row.item) }
                            } else Modifier
                        )
                        .heightIn(min = AppComponentSize.MinTouchTarget)
                        .padding(horizontal = AppSpacing.Sm, vertical = 8.dp)
                        .testTag("${testTagPrefix}_row_${row.key}")

                    Row(
                        modifier = rowModifier,
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)
                    ) {
                        columns.forEachIndexed { colIndex, col ->
                            val cell = row.cells.getOrNull(colIndex)
                            if (cell != null && cell.isStatusBadge) {
                                Box(
                                    modifier = Modifier.width(col.width),
                                    contentAlignment = if (col.alignEnd) Alignment.CenterEnd else Alignment.CenterStart
                                ) {
                                    StatusBadge(status = cell.text)
                                }
                            } else {
                                Text(
                                    text = cell?.text ?: "-",
                                    style = MaterialTheme.typography.bodySmall.tabular(),
                                    color = cell?.color ?: AppColors.TextPrimary,
                                    fontWeight = if (cell?.bold == true) FontWeight.SemiBold else FontWeight.Normal,
                                    textAlign = if (col.alignEnd) TextAlign.End else TextAlign.Start,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.width(col.width)
                                )
                            }
                        }
                    }

                    if (rowIndex < rows.lastIndex || footerCells != null) {
                        HorizontalDivider(
                            thickness = AppComponentSize.BorderHairline,
                            color = AppColors.DividerSubtle
                        )
                    }
                }

                // Optional Totals Footer Row
                if (footerCells != null) {
                    Row(
                        modifier = Modifier
                            .background(AppColors.PrimaryTint)
                            .padding(horizontal = AppSpacing.Sm, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)
                    ) {
                        columns.forEachIndexed { colIndex, col ->
                            val cell = footerCells.getOrNull(colIndex)
                            Text(
                                text = cell?.text ?: "",
                                style = MaterialTheme.typography.labelMedium.tabular(),
                                color = cell?.color ?: AppColors.DeepNavy,
                                fontWeight = FontWeight.Bold,
                                textAlign = if (col.alignEnd) TextAlign.End else TextAlign.Start,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.width(col.width)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Automatic Card-List View for mobile screens: transforms multi-column table records into clean,
 * scannable ReShoes cards with a 2-column metric grid so no text ever gets squeezed or clipped.
 */
@Composable
private fun <T> CardListProductionView(
    columns: List<ResponsiveTableColumn>,
    rows: List<ResponsiveTableRowData<T>>,
    footerCells: List<ResponsiveTableCell>?,
    footerTitle: String,
    onRowClick: ((T) -> Unit)?,
    cardItemContent: (@Composable (ResponsiveTableRowData<T>) -> Unit)?,
    testTagPrefix: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${testTagPrefix}_card_view"),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Xs)
    ) {
        rows.forEach { row ->
            if (cardItemContent != null) {
                cardItemContent(row)
            } else {
                AutoProductionRecordCard(
                    columns = columns,
                    row = row,
                    onClick = onRowClick?.let { click -> { click(row.item) } },
                    modifier = Modifier.testTag("${testTagPrefix}_card_${row.key}")
                )
            }
        }

        // Summary Card for Totals (when footerCells are provided)
        if (footerCells != null && columns.isNotEmpty()) {
            val metricPairs = remember(columns, footerCells) {
                columns.drop(1).mapIndexedNotNull { idx, col ->
                    val cell = footerCells.getOrNull(idx + 1) ?: return@mapIndexedNotNull null
                    if (cell.text.isBlank()) null else Triple(col.header, cell.text, cell.color ?: AppColors.DeepNavy)
                }
            }
            ReShoesCard(
                containerColor = AppColors.PrimaryTint,
                borderColor = AppColors.DeepNavy.copy(alpha = 0.25f),
                contentPadding = PaddingValues(AppSpacing.Sm)
            ) {
                Text(
                    text = footerTitle,
                    style = MaterialTheme.typography.labelLarge,
                    color = AppColors.DeepNavy,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(AppSpacing.Xs))
                metricPairs.chunked(2).forEachIndexed { chunkIdx, pair ->
                    if (chunkIdx > 0) Spacer(Modifier.height(AppSpacing.Xs))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
                    ) {
                        pair.forEach { (label, value, color) ->
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AppColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = value,
                                    style = MaterialTheme.typography.labelLarge.tabular(),
                                    color = color,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> AutoProductionRecordCard(
    columns: List<ResponsiveTableColumn>,
    row: ResponsiveTableRowData<T>,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    // Build 2-column key-value metrics from non-primary, non-status columns
    val metricItems = remember(columns, row.cells) {
        columns.drop(1).mapIndexedNotNull { idx, col ->
            val cell = row.cells.getOrNull(idx + 1) ?: return@mapIndexedNotNull null
            if (cell.isStatusBadge) null else Triple(col.header, cell.text, cell)
        }
    }

    ReShoesCard(
        modifier = modifier,
        containerColor = AppColors.SurfacePrimary,
        borderColor = AppColors.BorderDefault,
        contentPadding = PaddingValues(AppSpacing.Sm),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.cardTitle,
                    style = MaterialTheme.typography.titleSmall.tabular(),
                    color = AppColors.DeepNavy,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!row.cardSubtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = row.cardSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (!row.cardStatus.isNullOrBlank()) {
                Spacer(Modifier.width(AppSpacing.Xs))
                StatusBadge(status = row.cardStatus)
            } else if (!row.cardHighlightValue.isNullOrBlank()) {
                Spacer(Modifier.width(AppSpacing.Xs))
                Column(horizontalAlignment = Alignment.End) {
                    if (!row.cardHighlightLabel.isNullOrBlank()) {
                        Text(
                            text = row.cardHighlightLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = AppColors.TextMuted,
                            fontSize = 10.sp
                        )
                    }
                    Text(
                        text = row.cardHighlightValue,
                        style = MaterialTheme.typography.labelLarge.tabular(),
                        color = row.cardHighlightColor ?: AppColors.PrimaryHover,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (metricItems.isNotEmpty()) {
            Spacer(Modifier.height(AppSpacing.Xs))
            HorizontalDivider(thickness = AppComponentSize.BorderHairline, color = AppColors.DividerSubtle)
            Spacer(Modifier.height(AppSpacing.Xs))
            metricItems.chunked(2).forEachIndexed { rowIdx, pair ->
                if (rowIdx > 0) Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
                ) {
                    pair.forEach { (label, value, cell) ->
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = AppColors.TextMuted,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = value,
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = cell.color ?: AppColors.TextPrimary,
                                fontWeight = if (cell.bold) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        if (!row.cardActionLabel.isNullOrBlank() && onClick != null) {
            Spacer(Modifier.height(AppSpacing.Xs))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = row.cardActionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = AppColors.PrimaryHover,
                    fontWeight = FontWeight.SemiBold
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = row.cardActionLabel,
                    tint = AppColors.PrimaryHover,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
