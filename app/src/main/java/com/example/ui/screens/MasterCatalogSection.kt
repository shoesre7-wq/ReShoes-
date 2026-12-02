package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Search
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
import com.example.data.FinancialCategory
import com.example.data.InventoryItem
import com.example.data.MasterServiceItem
import com.example.data.ServiceCode
import com.example.ui.ReShoesUiState
import com.example.ui.components.DestructiveButton
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.GoldAccentButton
import com.example.ui.components.ReShoesCard
import com.example.ui.components.SecondaryButton
import com.example.ui.components.StatusBadge
import com.example.ui.components.reShoesInputColors
import com.example.ui.theme.AppColors
import com.example.ui.theme.AppRadius
import com.example.ui.theme.AppSpacing
import com.example.ui.theme.tabular
import com.example.util.Formatters

@Composable
fun MasterCatalogTabContent(
    uiState: ReShoesUiState,
    onEditItem: (MasterServiceItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val allCatalog = uiState.effectiveCatalogItems
    val inventoryById = remember(uiState.effectiveInventoryItems) {
        uiState.effectiveInventoryItems.associateBy { it.id }
    }
    var searchQuery by remember { mutableStateOf("") }
    val groups = remember(allCatalog) {
        listOf("Semua") + allCatalog.map { it.groupName }.distinct()
    }
    var selectedGroup by remember { mutableStateOf("Semua") }

    val filteredItems = remember(allCatalog, searchQuery, selectedGroup) {
        val q = searchQuery.trim().lowercase()
        allCatalog.filter { item ->
            val groupMatch = selectedGroup == "Semua" || item.groupName == selectedGroup
            val queryMatch = q.isEmpty() ||
                item.displayName.lowercase().contains(q) ||
                item.groupName.lowercase().contains(q) ||
                item.workshopServiceCode.displayName.lowercase().contains(q)
            groupMatch && queryMatch
        }
    }

    val linkedCount = remember(allCatalog) { allCatalog.count { !it.linkedInventoryItemId.isNullOrBlank() } }
    val activeCount = remember(allCatalog) { allCatalog.count { it.active } }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(AppSpacing.Md),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
    ) {
        item {
            ReShoesCard(
                containerColor = AppColors.SurfaceSecondary,
                borderColor = AppColors.BorderDefault,
                contentPadding = PaddingValues(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CatalogMiniStat(
                        label = "Total Katalog",
                        value = "${allCatalog.size} layanan",
                        sub = "$activeCount aktif",
                        modifier = Modifier.weight(1f)
                    )
                    CatalogMiniStat(
                        label = "Potong Stok Otomatis",
                        value = "$linkedCount layanan",
                        sub = "Terhubung ke Persediaan",
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Atur harga jual POS, biaya bahan langsung (HPP) per kategori seperti Reglue Minor, dan link potong stok otomatis.",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppColors.TextSecondary
                )
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Cari layanan (cth. Reglue Minor, Vibram, Deep Clean)...") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = "Cari layanan",
                        tint = AppColors.TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                },
                singleLine = true,
                colors = reShoesInputColors(),
                shape = RoundedCornerShape(AppRadius.Lg),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("catalog_search_input")
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(groups, key = { it }) { grp ->
                    DarkFilterChip(
                        selected = selectedGroup == grp,
                        label = grp,
                        onClick = { selectedGroup = grp }
                    )
                }
            }
        }

        if (filteredItems.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "Layanan Tidak Ditemukan",
                    subtitle = "Coba ubah kata kunci pencarian atau tambah layanan katalog manual lewat tombol Tambah.",
                    icon = Icons.Outlined.Layers
                )
            }
        } else {
            items(filteredItems, key = { it.catalogCode }) { item ->
                val linkedInv = item.linkedInventoryItemId?.let { inventoryById[it] }
                val marginRp = (item.defaultPosPriceRp - item.defaultDirectMaterialCostRp).coerceAtLeast(0L)
                ReShoesCard(
                    containerColor = AppColors.SurfacePrimary,
                    borderColor = if (!item.active) AppColors.DividerSubtle else if (linkedInv?.needsReorder == true) AppColors.Warning.copy(alpha = 0.5f) else AppColors.BorderDefault,
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = item.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (item.active) AppColors.TextPrimary else AppColors.TextMuted,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (!item.active) {
                                    StatusBadge(status = "REJECTED", labelOverride = "Nonaktif")
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${item.groupName} • Alur: ${item.workshopServiceCode.displayName} • ${item.financialCategory.shortLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = AppColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (uiState.isManager) {
                            Spacer(Modifier.width(8.dp))
                            SecondaryButton(
                                text = "Atur",
                                icon = Icons.Outlined.Edit,
                                onClick = { onEditItem(item) },
                                modifier = Modifier.testTag("edit_catalog_${item.catalogCode}")
                            )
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
                                Text(
                                    text = "Harga POS",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AppColors.TextMuted
                                )
                                Text(
                                    text = Formatters.formatRupiah(item.defaultPosPriceRp),
                                    style = MaterialTheme.typography.labelLarge.tabular(),
                                    color = AppColors.TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Surface(
                            color = AppColors.PrimaryTint,
                            shape = RoundedCornerShape(AppRadius.Md),
                            border = BorderStroke(1.dp, AppColors.Primary.copy(alpha = 0.35f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                                Text(
                                    text = "Biaya Bahan (HPP)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AppColors.PrimaryHover
                                )
                                Text(
                                    text = Formatters.formatRupiah(item.defaultDirectMaterialCostRp),
                                    style = MaterialTheme.typography.labelLarge.tabular(),
                                    color = AppColors.PrimaryHover,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Surface(
                            color = AppColors.SurfaceSecondary,
                            shape = RoundedCornerShape(AppRadius.Md),
                            border = BorderStroke(1.dp, AppColors.BorderDefault),
                            modifier = Modifier.weight(0.9f)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                                Text(
                                    text = "Margin Kotor",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AppColors.TextMuted
                                )
                                Text(
                                    text = Formatters.formatRupiah(marginRp),
                                    style = MaterialTheme.typography.labelLarge.tabular(),
                                    color = AppColors.Success,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (linkedInv != null) {
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            color = if (linkedInv.isOutOfStock) AppColors.ErrorContainer else if (linkedInv.needsReorder) AppColors.WarningContainer else AppColors.SurfaceElevated,
                            shape = RoundedCornerShape(AppRadius.Md),
                            border = BorderStroke(
                                1.dp,
                                if (linkedInv.isOutOfStock) AppColors.Error.copy(alpha = 0.45f)
                                else if (linkedInv.needsReorder) AppColors.Warning.copy(alpha = 0.45f)
                                else AppColors.BorderDefault
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Inventory2,
                                    contentDescription = "Stok terhubung",
                                    tint = if (linkedInv.isOutOfStock) AppColors.Error else if (linkedInv.needsReorder) AppColors.Warning else AppColors.Info,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Auto potong stok: ${linkedInv.name} (-${item.inventoryUsageQty} ${linkedInv.unit}/order • Sisa ${linkedInv.currentStock})",
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = if (linkedInv.isOutOfStock) AppColors.Error else if (linkedInv.needsReorder) AppColors.Warning else AppColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogMiniStat(
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = AppColors.SurfacePrimary,
        shape = RoundedCornerShape(AppRadius.Md),
        border = BorderStroke(1.dp, AppColors.BorderDefault),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = AppColors.TextMuted)
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.tabular(),
                color = AppColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Text(text = sub, style = MaterialTheme.typography.labelSmall, color = AppColors.PrimaryHover)
        }
    }
}

@Composable
fun EditCatalogItemDialog(
    item: MasterServiceItem?,
    isNew: Boolean,
    isOwner: Boolean,
    existingGroups: List<String>,
    inventoryItems: List<InventoryItem>,
    onDismiss: () -> Unit,
    onSave: (MasterServiceItem) -> Unit,
    onDelete: ((MasterServiceItem) -> Unit)? = null
) {
    val defaultGroup = item?.groupName ?: existingGroups.firstOrNull() ?: "Deep Clean & Care"
    var displayName by remember(item) { mutableStateOf(item?.displayName ?: "") }
    var groupName by remember(item) { mutableStateOf(defaultGroup) }
    var posPriceText by remember(item) { mutableStateOf((item?.defaultPosPriceRp ?: 50_000L).toString()) }
    var materialCostText by remember(item) { mutableStateOf((item?.defaultDirectMaterialCostRp ?: 10_000L).toString()) }
    var serviceCode by remember(item) { mutableStateOf(item?.workshopServiceCode ?: ServiceCode.DEEP_CLEAN) }
    var financialCategory by remember(item) { mutableStateOf(item?.financialCategory ?: FinancialCategory.DEEP_CLEANING) }
    var linkedInvId by remember(item) { mutableStateOf(item?.linkedInventoryItemId) }
    var usageQtyText by remember(item) { mutableStateOf((item?.inventoryUsageQty ?: 1).toString()) }
    var active by remember(item) { mutableStateOf(item?.active ?: true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    val quickGroups = remember(existingGroups) {
        (listOf(
            "Deep Clean & Care",
            "Reglue & Repair",
            "Custom Sole & Kulit",
            "Paket, Add-On & B2B"
        ) + existingGroups).distinct()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.ModalBackground,
        shape = RoundedCornerShape(AppRadius.Modal),
        title = {
            Text(
                text = if (isNew) "Tambah Layanan Katalog Manual" else "Atur Layanan & Biaya Bahan",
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
                    value = displayName,
                    onValueChange = { displayName = it; errorMsg = null },
                    label = { Text("Nama Layanan Katalog *") },
                    placeholder = { Text("cth. Reglue Minor, Custom Sole - Vibram") },
                    singleLine = true,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("catalog_dialog_name_input")
                )

                Text("Kategori / Grup Katalog", style = MaterialTheme.typography.labelSmall, color = AppColors.TextSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(quickGroups) { grp ->
                        DarkFilterChip(
                            selected = groupName == grp,
                            label = grp,
                            onClick = { groupName = grp }
                        )
                    }
                }
                OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it; errorMsg = null },
                    label = { Text("Atau ketik nama grup manual") },
                    singleLine = true,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = posPriceText,
                        onValueChange = { posPriceText = it.filter { ch -> ch.isDigit() }; errorMsg = null },
                        label = { Text("Harga POS (Rp)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("catalog_dialog_price_input")
                    )
                    OutlinedTextField(
                        value = materialCostText,
                        onValueChange = { materialCostText = it.filter { ch -> ch.isDigit() }; errorMsg = null },
                        label = { Text("Biaya Bahan (Rp)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("catalog_dialog_material_input")
                    )
                }
                Text(
                    text = "Biaya Bahan (HPP) ini otomatis terisi saat Admin membuat order untuk layanan ini dan dipakai pada laporan Laba Rugi.",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppColors.TextMuted
                )

                HorizontalDivider(color = AppColors.DividerSubtle)
                Text("Alur Pengerjaan Workshop", style = MaterialTheme.typography.labelSmall, color = AppColors.TextSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ServiceCode.entries) { code ->
                        DarkFilterChip(
                            selected = serviceCode == code,
                            label = code.displayName,
                            onClick = { serviceCode = code }
                        )
                    }
                }

                Text("Kategori Laporan Laba Rugi", style = MaterialTheme.typography.labelSmall, color = AppColors.TextSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(FinancialCategory.entries) { fin ->
                        DarkFilterChip(
                            selected = financialCategory == fin,
                            label = fin.shortLabel,
                            onClick = { financialCategory = fin }
                        )
                    }
                }

                HorizontalDivider(color = AppColors.DividerSubtle)
                Text(
                    text = "Kurangi stok otomatis saat membuat order",
                    style = MaterialTheme.typography.labelMedium,
                    color = AppColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        DarkFilterChip(
                            selected = linkedInvId.isNullOrBlank(),
                            label = "Tanpa Potong Stok",
                            onClick = { linkedInvId = null }
                        )
                    }
                    items(inventoryItems, key = { it.id }) { inv ->
                        DarkFilterChip(
                            selected = linkedInvId == inv.id,
                            label = "${inv.name} (${inv.currentStock})",
                            onClick = { linkedInvId = inv.id }
                        )
                    }
                }

                if (!linkedInvId.isNullOrBlank()) {
                    OutlinedTextField(
                        value = usageQtyText,
                        onValueChange = { usageQtyText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Jumlah Stok Dipakai per Pasang") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Tampilkan di POS Order", style = MaterialTheme.typography.bodySmall, color = AppColors.TextPrimary)
                        Text("Nonaktifkan jika layanan sedang tidak ditawarkan", style = MaterialTheme.typography.labelSmall, color = AppColors.TextMuted)
                    }
                    Switch(
                        checked = active,
                        onCheckedChange = { active = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = AppColors.Background,
                            checkedTrackColor = AppColors.Primary
                        )
                    )
                }

                if (!isNew && isOwner && item != null && onDelete != null) {
                    HorizontalDivider(color = AppColors.DividerSubtle)
                    if (!confirmDelete) {
                        DestructiveButton(
                            text = "Hapus Layanan Katalog",
                            icon = Icons.Outlined.Delete,
                            onClick = { confirmDelete = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("catalog_dialog_delete_button")
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SecondaryButton(
                                text = "Batal Hapus",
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
                text = if (isNew) "Tambah Layanan" else "Simpan Perubahan",
                onClick = {
                    val cleanName = displayName.trim()
                    val cleanGroup = groupName.trim()
                    if (cleanName.isEmpty()) {
                        errorMsg = "Nama layanan wajib diisi."
                        return@GoldAccentButton
                    }
                    if (cleanGroup.isEmpty()) {
                        errorMsg = "Grup katalog wajib diisi."
                        return@GoldAccentButton
                    }
                    val posPrice = posPriceText.toLongOrNull() ?: 0L
                    val matCost = materialCostText.toLongOrNull() ?: 0L
                    val qty = (usageQtyText.toIntOrNull() ?: 1).coerceIn(1, 50)
                    onSave(
                        MasterServiceItem(
                            catalogCode = item?.catalogCode ?: "",
                            displayName = cleanName,
                            groupName = cleanGroup,
                            workshopServiceCode = serviceCode,
                            financialCategory = financialCategory,
                            defaultPosPriceRp = posPrice.coerceAtLeast(0L),
                            defaultDirectMaterialCostRp = matCost.coerceAtLeast(0L),
                            linkedInventoryItemId = linkedInvId?.takeIf { it.isNotBlank() },
                            inventoryUsageQty = qty,
                            active = active,
                            sortOrder = item?.sortOrder ?: 900
                        )
                    )
                },
                modifier = Modifier.testTag("catalog_dialog_save_button")
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = AppColors.TextSecondary)
            }
        }
    )
}
