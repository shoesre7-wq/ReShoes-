package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ShoppingCartCheckout
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.InventoryItem
import com.example.data.InventoryMovement
import com.example.data.InventoryMovementType
import com.example.ui.ReShoesUiState
import com.example.ui.components.DestructiveButton
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.GoldAccentButton
import com.example.ui.components.PrimaryButton
import com.example.ui.components.ReShoesCard
import com.example.ui.components.ReShoesTopBar
import com.example.ui.components.SecondaryButton
import com.example.ui.components.StatusBadge
import com.example.ui.components.reShoesInputColors
import com.example.ui.theme.AppColors
import com.example.ui.theme.AppRadius
import com.example.ui.theme.AppSpacing
import com.example.ui.theme.tabular
import com.example.util.Formatters

@Composable
fun InventoryScreen(
    uiState: ReShoesUiState,
    onSaveInventoryItem: (InventoryItem, Boolean, () -> Unit) -> Unit,
    onRecordStockMovement: (InventoryItem, InventoryMovementType, Long, Long, String?, String?, () -> Unit) -> Unit,
    onDeleteInventoryItem: (InventoryItem, () -> Unit) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val allItems = uiState.effectiveInventoryItems
    val lowStockItems = uiState.lowStockInventoryItems
    val movements = uiState.inventoryMovements

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Semua Stok, 1 = Perlu Reorder, 2 = Riwayat Mutasi
    var searchQuery by remember { mutableStateOf("") }
    val categories = remember(allItems) {
        listOf("Semua") + allItems.map { it.category }.distinct()
    }
    var selectedCategory by remember { mutableStateOf("Semua") }

    var showCreateItemDialog by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<InventoryItem?>(null) }
    var movementDialogState by remember { mutableStateOf<Pair<InventoryItem, InventoryMovementType>?>(null) }

    val totalUnits = remember(allItems) { allItems.sumOf { it.currentStock.coerceAtLeast(0L) } }
    val totalValuationRp = remember(allItems) {
        allItems.sumOf { it.currentStock.coerceAtLeast(0L) * it.unitCostRp.coerceAtLeast(0L) }
    }

    val filteredItems = remember(allItems, lowStockItems, selectedTab, searchQuery, selectedCategory) {
        val base = if (selectedTab == 1) lowStockItems else allItems
        val q = searchQuery.trim().lowercase()
        base.filter { item ->
            val catOk = selectedCategory == "Semua" || item.category == selectedCategory
            val qOk = q.isEmpty() ||
                item.name.lowercase().contains(q) ||
                item.skuCode.lowercase().contains(q) ||
                item.category.lowercase().contains(q) ||
                (item.supplierName?.lowercase()?.contains(q) == true)
            catOk && qOk
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppColors.Background)
    ) {
        ReShoesTopBar(
            title = "Inventory & Stok Bahan",
            subtitle = "${allItems.size} item • ${lowStockItems.size} perlu reorder",
            onBack = onBack,
            trailing = {
                if (uiState.isManager) {
                    GoldAccentButton(
                        text = "Item",
                        icon = Icons.Outlined.Add,
                        onClick = { showCreateItemDialog = true },
                        modifier = Modifier.testTag("inventory_add_item_button")
                    )
                }
            },
            modifier = Modifier.testTag("inventory_back_button")
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(AppSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
        ) {
            // Summary KPI Strip
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        InventoryKpiBox(
                            label = "Total SKU & Unit",
                            value = "$totalUnits unit",
                            sub = "${allItems.size} item terdaftar",
                            accent = AppColors.Info,
                            modifier = Modifier.weight(1f)
                        )
                        InventoryKpiBox(
                            label = "Perlu Reorder",
                            value = "${lowStockItems.size} item",
                            sub = if (lowStockItems.isEmpty()) "Semua stok aman" else "Segera restock",
                            accent = if (lowStockItems.isEmpty()) AppColors.Success else AppColors.Error,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Surface(
                        color = AppColors.SurfaceSecondary,
                        shape = RoundedCornerShape(AppRadius.Md),
                        border = BorderStroke(1.dp, AppColors.BorderDefault),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Estimasi Nilai Persediaan",
                                style = MaterialTheme.typography.labelMedium,
                                color = AppColors.TextSecondary
                            )
                            Text(
                                text = Formatters.formatRupiah(totalValuationRp),
                                style = MaterialTheme.typography.titleSmall.tabular(),
                                color = AppColors.PrimaryHover,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Tab Switcher
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        DarkFilterChip(
                            selected = selectedTab == 0,
                            label = "Stok Bahan (${allItems.size})",
                            onClick = { selectedTab = 0 },
                            modifier = Modifier.testTag("inventory_tab_stock")
                        )
                    }
                    item {
                        DarkFilterChip(
                            selected = selectedTab == 1,
                            label = "Reorder (${lowStockItems.size})",
                            onClick = { selectedTab = 1 },
                            modifier = Modifier.testTag("inventory_tab_reorder")
                        )
                    }
                    item {
                        DarkFilterChip(
                            selected = selectedTab == 2,
                            label = "Riwayat (${movements.size})",
                            onClick = { selectedTab = 2 },
                            modifier = Modifier.testTag("inventory_tab_history")
                        )
                    }
                }
            }

            if (selectedTab != 2) {
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Cari Vibram, Kulit Sapi, Tali Sepatu, Insole...") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = "Cari stok",
                                tint = AppColors.TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        singleLine = true,
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("inventory_search_input")
                    )
                }

                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(categories, key = { it }) { cat ->
                            DarkFilterChip(
                                selected = selectedCategory == cat,
                                label = cat,
                                onClick = { selectedCategory = cat }
                            )
                        }
                    }
                }

                if (selectedTab == 1 && lowStockItems.isNotEmpty()) {
                    item {
                        Surface(
                            color = AppColors.WarningContainer,
                            shape = RoundedCornerShape(AppRadius.Md),
                            border = BorderStroke(1.dp, AppColors.Warning.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Warning,
                                    contentDescription = "Peringatan reorder",
                                    tint = AppColors.Warning,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "${lowStockItems.size} item berada di bawah atau sama dengan batas minimum reorder. Klik tombol Reorder untuk mencatat restock masuk.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AppColors.Warning
                                )
                            }
                        }
                    }
                }

                if (filteredItems.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = if (selectedTab == 1) "Semua Stok Aman" else "Item Inventory Tidak Ditemukan",
                            subtitle = if (selectedTab == 1) {
                                "Tidak ada bahan yang menyentuh batas minimum reorder saat ini."
                            } else {
                                "Ubah kata kunci pencarian atau tambah item bahan baru."
                            },
                            icon = Icons.Outlined.Inventory2
                        )
                    }
                } else {
                    items(filteredItems, key = { it.id }) { item ->
                        InventoryItemCard(
                            item = item,
                            canManage = uiState.isManager,
                            onStockIn = { movementDialogState = item to InventoryMovementType.STOCK_IN },
                            onStockOut = { movementDialogState = item to InventoryMovementType.STOCK_OUT_MANUAL },
                            onReorder = { movementDialogState = item to InventoryMovementType.REORDER_RESTOCK },
                            onEdit = { editingItem = item }
                        )
                    }
                }
            } else {
                // Movement History Tab
                if (movements.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "Belum Ada Riwayat Mutasi Stok",
                            subtitle = "Stok masuk manual, reorder, dan pengurangan otomatis saat order memilih Vibram/bahan terkait akan tercatat di sini.",
                            icon = Icons.Outlined.History
                        )
                    }
                } else {
                    items(movements, key = { it.id }) { mv ->
                        InventoryMovementCard(movement = mv)
                    }
                }
            }
        }
    }

    if (showCreateItemDialog) {
        EditInventoryItemDialog(
            item = null,
            isNew = true,
            isOwner = uiState.isOwner,
            existingCategories = categories.filter { it != "Semua" },
            onDismiss = { showCreateItemDialog = false },
            onSave = { newItem ->
                onSaveInventoryItem(newItem, true) {
                    showCreateItemDialog = false
                }
            }
        )
    }

    editingItem?.let { current ->
        EditInventoryItemDialog(
            item = current,
            isNew = false,
            isOwner = uiState.isOwner,
            existingCategories = categories.filter { it != "Semua" },
            onDismiss = { editingItem = null },
            onSave = { updated ->
                onSaveInventoryItem(updated, false) {
                    editingItem = null
                }
            },
            onDelete = if (uiState.isOwner) {
                { target ->
                    onDeleteInventoryItem(target) {
                        editingItem = null
                    }
                }
            } else null
        )
    }

    movementDialogState?.let { (targetItem, moveType) ->
        StockMovementDialog(
            item = targetItem,
            movementType = moveType,
            onDismiss = { movementDialogState = null },
            onConfirm = { qty, unitCost, supplier, notes ->
                onRecordStockMovement(targetItem, moveType, qty, unitCost, supplier, notes) {
                    movementDialogState = null
                }
            }
        )
    }
}

@Composable
private fun InventoryKpiBox(
    label: String,
    value: String,
    sub: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = AppColors.SurfacePrimary,
        shape = RoundedCornerShape(AppRadius.Card),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = AppColors.TextMuted)
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.tabular(),
                color = accent,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = AppColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun InventoryItemCard(
    item: InventoryItem,
    canManage: Boolean,
    onStockIn: () -> Unit,
    onStockOut: () -> Unit,
    onReorder: () -> Unit,
    onEdit: () -> Unit
) {
    val badgeStatus = when {
        item.isOutOfStock -> "REJECTED"
        item.needsReorder -> "REWORK"
        else -> "APPROVED"
    }
    val badgeLabel = when {
        item.isOutOfStock -> "HABIS"
        item.needsReorder -> "PERLU REORDER"
        else -> "AMAN"
    }

    ReShoesCard(
        containerColor = AppColors.SurfacePrimary,
        borderColor = when {
            item.isOutOfStock -> AppColors.Error.copy(alpha = 0.55f)
            item.needsReorder -> AppColors.Warning.copy(alpha = 0.55f)
            else -> AppColors.BorderDefault
        },
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = AppColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${item.skuCode} • ${item.category}",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppColors.TextMuted
                )
            }
            Spacer(Modifier.width(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusBadge(status = badgeStatus, labelOverride = badgeLabel)
                if (canManage) {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("inventory_edit_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = "Edit ${item.name}",
                            tint = AppColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                color = AppColors.SurfaceSecondary,
                shape = RoundedCornerShape(AppRadius.Md),
                border = BorderStroke(1.dp, AppColors.BorderDefault),
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                    Text("Stok Saat Ini", style = MaterialTheme.typography.labelSmall, color = AppColors.TextMuted)
                    Text(
                        text = "${item.currentStock} ${item.unit}",
                        style = MaterialTheme.typography.titleSmall.tabular(),
                        color = if (item.isOutOfStock) AppColors.Error else if (item.needsReorder) AppColors.Warning else AppColors.Success,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Surface(
                color = AppColors.SurfaceSecondary,
                shape = RoundedCornerShape(AppRadius.Md),
                border = BorderStroke(1.dp, AppColors.BorderDefault),
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                    Text("Min / Target", style = MaterialTheme.typography.labelSmall, color = AppColors.TextMuted)
                    Text(
                        text = "Min ${item.reorderLevel} • Target ${item.reorderTargetQty}",
                        style = MaterialTheme.typography.labelMedium.tabular(),
                        color = AppColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Surface(
                color = AppColors.SurfaceSecondary,
                shape = RoundedCornerShape(AppRadius.Md),
                border = BorderStroke(1.dp, AppColors.BorderDefault),
                modifier = Modifier.weight(1f)
            ) {
                Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                    Text("HPP / Unit", style = MaterialTheme.typography.labelSmall, color = AppColors.TextMuted)
                    Text(
                        text = Formatters.formatRupiah(item.unitCostRp),
                        style = MaterialTheme.typography.labelMedium.tabular(),
                        color = AppColors.PrimaryHover,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (!item.supplierName.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Supplier: ${item.supplierName}",
                style = MaterialTheme.typography.labelSmall,
                color = AppColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (canManage) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PrimaryButton(
                    text = "Masuk",
                    icon = Icons.Outlined.Add,
                    onClick = onStockIn,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("inventory_stock_in_${item.id}")
                )
                SecondaryButton(
                    text = "Keluar",
                    icon = Icons.Outlined.Remove,
                    onClick = onStockOut,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("inventory_stock_out_${item.id}")
                )
            }
            if (item.needsReorder) {
                Spacer(Modifier.height(6.dp))
                GoldAccentButton(
                    text = "Reorder Stok (+${item.suggestedRestockQty} ${item.unit})",
                    icon = Icons.Outlined.ShoppingCartCheckout,
                    onClick = onReorder,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("inventory_reorder_${item.id}")
                )
            }
        }
    }
}

@Composable
private fun InventoryMovementCard(movement: InventoryMovement) {
    val typeEnum = movement.typeEnum
    val isInbound = movement.quantityDelta >= 0L
    val deltaText = if (isInbound) "+${movement.quantityDelta}" else "${movement.quantityDelta}"
    val deltaColor = when (typeEnum) {
        InventoryMovementType.STOCK_IN, InventoryMovementType.REORDER_RESTOCK -> AppColors.Success
        InventoryMovementType.STOCK_OUT_ORDER -> AppColors.Warning
        InventoryMovementType.STOCK_OUT_MANUAL -> AppColors.Error
        InventoryMovementType.ADJUSTMENT -> AppColors.Info
    }
    val movementTotalCostRp = kotlin.math.abs(movement.quantityDelta) * movement.unitCostRp.coerceAtLeast(0L)

    ReShoesCard(
        containerColor = AppColors.SurfacePrimary,
        borderColor = AppColors.BorderDefault,
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = movement.itemName,
                    style = MaterialTheme.typography.titleSmall,
                    color = AppColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${typeEnum.labelId} • ${movement.stockBefore} → ${movement.stockAfter}",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = deltaColor,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Surface(
                color = deltaColor.copy(alpha = 0.16f),
                shape = RoundedCornerShape(AppRadius.Pill),
                border = BorderStroke(1.dp, deltaColor.copy(alpha = 0.45f))
            ) {
                Text(
                    text = deltaText,
                    style = MaterialTheme.typography.labelLarge.tabular(),
                    color = deltaColor,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        if (!movement.referenceOrderNumber.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Order: ${movement.referenceOrderNumber}" +
                    (movement.referenceShoeCode?.let { " • $it" } ?: ""),
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = AppColors.PrimaryHover
            )
        }
        if (!movement.notes.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = movement.notes,
                style = MaterialTheme.typography.bodySmall,
                color = AppColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "${movement.actorName} • ${Formatters.formatDateTime(movement.createdAt)}" +
                if (movementTotalCostRp > 0L) " • ${Formatters.formatRupiah(movementTotalCostRp)}" else "",
            style = MaterialTheme.typography.labelSmall.tabular(),
            color = AppColors.TextMuted
        )
    }
}

@Composable
private fun StockMovementDialog(
    item: InventoryItem,
    movementType: InventoryMovementType,
    onDismiss: () -> Unit,
    onConfirm: (Long, Long, String?, String?) -> Unit
) {
    val defaultQty = when (movementType) {
        InventoryMovementType.REORDER_RESTOCK -> item.suggestedRestockQty
        InventoryMovementType.STOCK_IN -> 5L
        else -> 1L
    }
    var qtyText by remember(item, movementType) { mutableStateOf(defaultQty.toString()) }
    var unitCostText by remember(item) { mutableStateOf(item.unitCostRp.toString()) }
    var supplierText by remember(item) { mutableStateOf(item.supplierName ?: "") }
    var notesText by remember(item, movementType) {
        mutableStateOf(
            if (movementType == InventoryMovementType.REORDER_RESTOCK) "Restock reorder otomatis dari batas minimum"
            else ""
        )
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val titleText = when (movementType) {
        InventoryMovementType.STOCK_IN -> "Input Stok Masuk Manual"
        InventoryMovementType.REORDER_RESTOCK -> "Reorder / Restock Bahan"
        InventoryMovementType.STOCK_OUT_MANUAL -> "Catat Stok Keluar Manual"
        else -> "Mutasi Stok"
    }
    val isInbound = movementType == InventoryMovementType.STOCK_IN || movementType == InventoryMovementType.REORDER_RESTOCK

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.ModalBackground,
        shape = RoundedCornerShape(AppRadius.Modal),
        title = {
            Text(text = titleText, style = MaterialTheme.typography.titleLarge, color = AppColors.TextPrimary)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = AppColors.SurfaceSecondary,
                    shape = RoundedCornerShape(AppRadius.Md),
                    border = BorderStroke(1.dp, AppColors.BorderDefault),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(item.name, style = MaterialTheme.typography.titleSmall, color = AppColors.TextPrimary, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Stok saat ini: ${item.currentStock} ${item.unit} • Min reorder: ${item.reorderLevel} • Target: ${item.reorderTargetQty}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = AppColors.TextSecondary
                        )
                    }
                }

                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it.filter { ch -> ch.isDigit() }; errorMsg = null },
                    label = { Text("Jumlah (${item.unit}) *") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("stock_movement_qty_input")
                )

                if (isInbound) {
                    OutlinedTextField(
                        value = unitCostText,
                        onValueChange = { unitCostText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Harga Beli / HPP per ${item.unit} (Rp)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = supplierText,
                        onValueChange = { supplierText = it },
                        label = { Text("Nama Supplier / Toko (Opsional)") },
                        singleLine = true,
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = notesText,
                    onValueChange = { notesText = it },
                    label = { Text("Catatan / No. Nota (Opsional)") },
                    maxLines = 2,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth()
                )

                val previewQty = qtyText.toLongOrNull() ?: 0L
                val afterStock = if (isInbound) item.currentStock + previewQty else (item.currentStock - previewQty).coerceAtLeast(0L)
                Text(
                    text = "Proyeksi stok setelah disimpan: ${item.currentStock} → $afterStock ${item.unit}",
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = if (afterStock <= item.reorderLevel) AppColors.Warning else AppColors.Success,
                    fontWeight = FontWeight.SemiBold
                )

                if (errorMsg != null) {
                    Text(text = errorMsg!!, style = MaterialTheme.typography.bodySmall, color = AppColors.Error)
                }
            }
        },
        confirmButton = {
            GoldAccentButton(
                text = if (isInbound) "Simpan Stok Masuk" else "Simpan Stok Keluar",
                onClick = {
                    val qty = qtyText.toLongOrNull() ?: 0L
                    if (qty <= 0L) {
                        errorMsg = "Jumlah harus lebih besar dari 0."
                        return@GoldAccentButton
                    }
                    if (!isInbound && qty > item.currentStock) {
                        errorMsg = "Stok tidak mencukupi (tersedia ${item.currentStock} ${item.unit})."
                        return@GoldAccentButton
                    }
                    val cost = unitCostText.toLongOrNull() ?: item.unitCostRp
                    onConfirm(qty, cost, supplierText.trim().takeIf { it.isNotBlank() }, notesText.trim().takeIf { it.isNotBlank() })
                },
                modifier = Modifier.testTag("stock_movement_confirm_button")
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
private fun EditInventoryItemDialog(
    item: InventoryItem?,
    isNew: Boolean,
    isOwner: Boolean,
    existingCategories: List<String>,
    onDismiss: () -> Unit,
    onSave: (InventoryItem) -> Unit,
    onDelete: ((InventoryItem) -> Unit)? = null
) {
    var name by remember(item) { mutableStateOf(item?.name ?: "") }
    var sku by remember(item) { mutableStateOf(item?.skuCode ?: "") }
    var category by remember(item) { mutableStateOf(item?.category ?: existingCategories.firstOrNull() ?: "Custom Sole") }
    var unit by remember(item) { mutableStateOf(item?.unit ?: "pasang") }
    var currentStockText by remember(item) { mutableStateOf((item?.currentStock ?: 0L).toString()) }
    var reorderLevelText by remember(item) { mutableStateOf((item?.reorderLevel ?: 3L).toString()) }
    var reorderTargetText by remember(item) { mutableStateOf((item?.reorderTargetQty ?: 10L).toString()) }
    var unitCostText by remember(item) { mutableStateOf((item?.unitCostRp ?: 0L).toString()) }
    var supplier by remember(item) { mutableStateOf(item?.supplierName ?: "") }
    var notes by remember(item) { mutableStateOf(item?.notes ?: "") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    val quickCategories = remember(existingCategories) {
        (listOf("Custom Sole", "Custom Kulit", "Komponen & Aksesoris", "Bahan Lem & Cairan") + existingCategories).distinct()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.ModalBackground,
        shape = RoundedCornerShape(AppRadius.Modal),
        title = {
            Text(
                text = if (isNew) "Tambah Barang Inventory" else "Edit Pengaturan Barang",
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
                    label = { Text("Nama Barang / Bahan *") },
                    placeholder = { Text("cth. Custom Sole - Vibram") },
                    singleLine = true,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("inv_dialog_name_input")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = sku,
                        onValueChange = { sku = it },
                        label = { Text("Kode SKU") },
                        placeholder = { Text("Otomatis") },
                        singleLine = true,
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it },
                        label = { Text("Satuan") },
                        placeholder = { Text("pasang / lembar / pcs") },
                        singleLine = true,
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.weight(0.9f)
                    )
                }

                Text("Kategori Barang", style = MaterialTheme.typography.labelSmall, color = AppColors.TextSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(quickCategories) { cat ->
                        DarkFilterChip(
                            selected = category == cat,
                            label = cat,
                            onClick = { category = cat }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = currentStockText,
                        onValueChange = { currentStockText = it.filter { ch -> ch.isDigit() } },
                        label = { Text(if (isNew) "Stok Awal" else "Stok Saat Ini") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = unitCostText,
                        onValueChange = { unitCostText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("HPP / Unit (Rp)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = reorderLevelText,
                        onValueChange = { reorderLevelText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Batas Min Reorder") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = reorderTargetText,
                        onValueChange = { reorderTargetText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Target Restock") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = supplier,
                    onValueChange = { supplier = it },
                    label = { Text("Supplier Utama (Opsional)") },
                    singleLine = true,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Catatan / Spesifikasi (Opsional)") },
                    maxLines = 2,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth()
                )

                if (!isNew && isOwner && item != null && onDelete != null) {
                    HorizontalDivider(color = AppColors.DividerSubtle)
                    if (!confirmDelete) {
                        DestructiveButton(
                            text = "Hapus Barang Inventory",
                            icon = Icons.Outlined.Delete,
                            onClick = { confirmDelete = true },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SecondaryButton(
                                text = "Batal",
                                onClick = { confirmDelete = false },
                                modifier = Modifier.weight(1f)
                            )
                            DestructiveButton(
                                text = "Ya, Hapus",
                                onClick = { onDelete(item) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                if (errorMsg != null) {
                    Text(text = errorMsg!!, style = MaterialTheme.typography.bodySmall, color = AppColors.Error)
                }
            }
        },
        confirmButton = {
            GoldAccentButton(
                text = if (isNew) "Tambah Barang" else "Simpan",
                onClick = {
                    val cleanName = name.trim()
                    if (cleanName.isEmpty()) {
                        errorMsg = "Nama barang wajib diisi."
                        return@GoldAccentButton
                    }
                    val stock = (currentStockText.toLongOrNull() ?: 0L).coerceAtLeast(0L)
                    val minReorder = (reorderLevelText.toLongOrNull() ?: 3L).coerceAtLeast(0L)
                    val targetRestock = (reorderTargetText.toLongOrNull() ?: 10L).coerceAtLeast(minReorder + 1L)
                    val unitCost = (unitCostText.toLongOrNull() ?: 0L).coerceAtLeast(0L)
                    onSave(
                        InventoryItem(
                            id = item?.id ?: "",
                            skuCode = sku.trim(),
                            name = cleanName,
                            category = category.trim().ifBlank { "Komponen & Aksesoris" },
                            unit = unit.trim().ifBlank { "pasang" },
                            currentStock = stock,
                            reorderLevel = minReorder,
                            reorderTargetQty = targetRestock,
                            unitCostRp = unitCost,
                            supplierName = supplier.trim().takeIf { it.isNotBlank() },
                            notes = notes.trim().takeIf { it.isNotBlank() },
                            active = item?.active ?: true
                        )
                    )
                },
                modifier = Modifier.testTag("inv_dialog_save_button")
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = AppColors.TextSecondary)
            }
        }
    )
}
