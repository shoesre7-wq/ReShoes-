package com.example.ui.screens.owner

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.OperatingExpense
import com.example.data.OpexCategoryCode
import com.example.data.OpexStatus
import com.example.domain.FinancialCalculationEngine
import com.example.domain.OwnerFinancialAnalytics
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.PrimaryButton
import com.example.ui.components.ReShoesCard
import com.example.ui.components.SecondaryButton
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.components.reShoesInputColors
import com.example.ui.screens.DarkFilterChip
import com.example.ui.theme.AppColors
import com.example.ui.theme.AppComponentSize
import com.example.ui.theme.AppRadius
import com.example.ui.theme.AppSpacing
import com.example.ui.theme.tabular
import com.example.util.Formatters

@Composable
internal fun OwnerOpexTab(
    analytics: OwnerFinancialAnalytics,
    expenses: List<OperatingExpense>,
    onSaveOpex: (String?, Long, OpexCategoryCode, String, String, Long, String, String, String, String?, OpexStatus, () -> Unit) -> Unit,
    onUpdateOpexStatus: (String, OpexStatus) -> Unit,
    onDeleteOpex: (String) -> Unit
) {
    var statusFilter by remember { mutableStateOf("ALL") }
    var editingExpense by remember { mutableStateOf<OperatingExpense?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    val periodExpenses = remember(expenses, analytics.window, statusFilter) {
        expenses
            .filter { it.expenseDateMillis in analytics.window.startMillis..analytics.window.endMillis }
            .filter { statusFilter == "ALL" || it.status == statusFilter }
    }

    val c = analytics.current
    val t = analytics.target

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(AppSpacing.Md),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Md)
    ) {
        // OPEX KPIs & Add CTA
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FinanceKpiCard(
                        title = "OPEX Approved",
                        value = Formatters.formatRupiah(c.totalOpexRp),
                        sub = "Rasio: ${FinancialCalculationEngine.formatPercentOrNa(c.opexRatioPct)} (Maks ${FinancialCalculationEngine.formatPercentOrNa(t.maxOpexRatioPct)})",
                        growthPct = analytics.opexGrowthPct,
                        invertGrowthGood = true,
                        accent = if ((c.opexRatioPct ?: 0.0) > t.maxOpexRatioPct) AppColors.Error else AppColors.Warning,
                        modifier = Modifier.weight(1f)
                    )
                    FinanceKpiCard(
                        title = "Draft / Ditolak",
                        value = Formatters.formatRupiah(c.draftOpexRp),
                        sub = "Ditolak: ${Formatters.formatRupiah(c.rejectedOpexRp)}",
                        growthPct = null,
                        accent = AppColors.TextSecondary,
                        modifier = Modifier.weight(1f)
                    )
                }
                PrimaryButton(
                    text = "Catat Pengeluaran OPEX Baru",
                    icon = Icons.Outlined.Add,
                    onClick = { showCreateDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("owner_add_opex_button")
                )
            }
        }

        // Category Breakdown Card
        item {
            val nonZero = c.opexByCategory.filter { it.amountRp > 0L }.sortedByDescending { it.amountRp }
            ReShoesCard(contentPadding = PaddingValues(14.dp)) {
                SectionHeader(
                    title = "Distribusi OPEX per Kategori (A–J)",
                    subtitle = "Hanya OPEX berstatus Disetujui yang masuk Laba Rugi"
                )
                Spacer(Modifier.height(10.dp))
                if (nonZero.isEmpty()) {
                    Text(
                        text = "Belum ada pengeluaran OPEX disetujui pada periode ${analytics.window.label}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextMuted
                    )
                } else {
                    val maxAmt = nonZero.maxOf { it.amountRp }.coerceAtLeast(1L)
                    nonZero.forEach { cat ->
                        HorizontalMetricBar(
                            label = "${cat.label} (${cat.count})",
                            valueText = "${Formatters.formatRupiah(cat.amountRp)} • ${FinancialCalculationEngine.formatPercentOrNa(cat.shareOfTotalPct)}",
                            fraction = (cat.amountRp.toFloat() / maxAmt.toFloat()).coerceIn(0.05f, 1f),
                            barColor = AppColors.Warning
                        )
                    }
                }
            }
        }

        // Status Filter Chips
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DarkFilterChip(selected = statusFilter == "ALL", label = "Semua", onClick = { statusFilter = "ALL" })
                DarkFilterChip(selected = statusFilter == OpexStatus.APPROVED.name, label = "Disetujui", onClick = { statusFilter = OpexStatus.APPROVED.name })
                DarkFilterChip(selected = statusFilter == OpexStatus.DRAFT.name, label = "Draft", onClick = { statusFilter = OpexStatus.DRAFT.name })
                DarkFilterChip(selected = statusFilter == OpexStatus.REJECTED.name, label = "Ditolak", onClick = { statusFilter = OpexStatus.REJECTED.name })
            }
        }

        if (periodExpenses.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "Belum Ada Transaksi OPEX",
                    subtitle = "Catat biaya operasional seperti sewa ruko, listrik, gaji non-teknisi, marketing, dan packaging untuk perhitungan Operating Profit akurat.",
                    icon = Icons.Outlined.Payments
                )
            }
        } else {
            items(periodExpenses, key = { it.id }) { item ->
                ReShoesCard(contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = AppColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${item.categoryName} • ${Formatters.formatDate(item.expenseDateMillis)}",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = AppColors.TextSecondary
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        StatusBadge(status = item.status)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = Formatters.formatRupiah(item.amountRp),
                            style = MaterialTheme.typography.titleLarge.tabular(),
                            color = AppColors.Warning,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${item.paymentMethod}${if (!item.vendorName.isNullOrBlank()) " • ${item.vendorName}" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppColors.TextMuted
                        )
                    }
                    if (!item.description.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = item.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.TextSecondary
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (item.opexStatus != OpexStatus.APPROVED) {
                            SecondaryButton(
                                text = "Approve",
                                icon = Icons.Outlined.Check,
                                onClick = { onUpdateOpexStatus(item.id, OpexStatus.APPROVED) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (item.opexStatus == OpexStatus.DRAFT) {
                            SecondaryButton(
                                text = "Tolak",
                                icon = Icons.Outlined.Close,
                                onClick = { onUpdateOpexStatus(item.id, OpexStatus.REJECTED) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        IconButton(
                            onClick = { editingExpense = item },
                            modifier = Modifier.size(AppComponentSize.MinTouchTarget)
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Edit OPEX", tint = AppColors.PrimaryHover, modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = { onDeleteOpex(item.id) },
                            modifier = Modifier.size(AppComponentSize.MinTouchTarget)
                        ) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Hapus OPEX", tint = AppColors.Error, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog || editingExpense != null) {
        OpexFormDialog(
            existing = editingExpense,
            onDismiss = {
                showCreateDialog = false
                editingExpense = null
            },
            onSave = { dateMillis, cat, title, desc, amt, method, vendor, acc, receipt, status ->
                onSaveOpex(
                    editingExpense?.id,
                    dateMillis,
                    cat,
                    title,
                    desc,
                    amt,
                    method,
                    vendor,
                    acc,
                    receipt,
                    status
                ) {
                    showCreateDialog = false
                    editingExpense = null
                }
            }
        )
    }
}

@Composable
private fun OpexFormDialog(
    existing: OperatingExpense?,
    onDismiss: () -> Unit,
    onSave: (Long, OpexCategoryCode, String, String, Long, String, String, String, String?, OpexStatus) -> Unit
) {
    val context = LocalContext.current
    var selectedCat by remember {
        mutableStateOf(OpexCategoryCode.safeFrom(existing?.categoryCode))
    }
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var amountText by remember { mutableStateOf(existing?.amountRp?.toString() ?: "") }
    var description by remember { mutableStateOf(existing?.description ?: "") }
    var vendor by remember { mutableStateOf(existing?.vendorName ?: "") }
    var paymentMethod by remember { mutableStateOf(existing?.paymentMethod ?: "Transfer Bank") }
    var paymentAccount by remember { mutableStateOf(existing?.paymentAccount ?: "Kas / Bank Operasional") }
    var status by remember { mutableStateOf(existing?.opexStatus ?: OpexStatus.APPROVED) }
    var daysAgo by remember { mutableIntStateOf(0) }
    var receiptBase64 by remember { mutableStateOf(existing?.receiptImageBase64) }
    var err by remember { mutableStateOf<String?>(null) }

    // Zero-permission Android Photo Picker per Google Play Policy
    val receiptPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            receiptBase64 = Formatters.compressUriToBase64(context, uri)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.ModalBackground,
        shape = RoundedCornerShape(AppRadius.Modal),
        title = {
            Text(
                text = if (existing == null) "Catat Pengeluaran OPEX" else "Edit Pengeluaran OPEX",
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
                Text("Kategori OPEX (A–J)", style = MaterialTheme.typography.labelMedium, color = AppColors.TextSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(OpexCategoryCode.entries) { cat ->
                        DarkFilterChip(
                            selected = selectedCat == cat,
                            label = cat.labelId,
                            onClick = { selectedCat = cat }
                        )
                    }
                }
                Text(
                    text = "Contoh: ${selectedCat.examples}",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppColors.TextMuted
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; err = null },
                    label = { Text("Judul Pengeluaran *") },
                    singleLine = true,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth().testTag("opex_title_input")
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it.filter { c -> c.isDigit() }; err = null },
                    label = { Text("Nominal (Rp) *") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth().testTag("opex_amount_input")
                )

                if (existing == null) {
                    Text("Tanggal Pengeluaran", style = MaterialTheme.typography.labelMedium, color = AppColors.TextSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0 to "Hari Ini", 1 to "Kemarin", 7 to "7H Lalu").forEach { (d, lbl) ->
                            DarkFilterChip(selected = daysAgo == d, label = lbl, onClick = { daysAgo = d })
                        }
                    }
                }

                Text("Metode Pembayaran", style = MaterialTheme.typography.labelMedium, color = AppColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Transfer Bank", "QRIS", "Tunai").forEach { m ->
                        DarkFilterChip(selected = paymentMethod == m, label = m, onClick = { paymentMethod = m })
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = vendor,
                        onValueChange = { vendor = it },
                        label = { Text("Vendor / Toko") },
                        singleLine = true,
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = paymentAccount,
                        onValueChange = { paymentAccount = it },
                        label = { Text("Sumber Kas") },
                        singleLine = true,
                        colors = reShoesInputColors(),
                        shape = RoundedCornerShape(AppRadius.Lg),
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Catatan / Keterangan") },
                    maxLines = 2,
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Status OPEX", style = MaterialTheme.typography.labelMedium, color = AppColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DarkFilterChip(
                        selected = status == OpexStatus.APPROVED,
                        label = "Langsung Approve",
                        onClick = { status = OpexStatus.APPROVED }
                    )
                    DarkFilterChip(
                        selected = status == OpexStatus.DRAFT,
                        label = "Simpan Draft",
                        onClick = { status = OpexStatus.DRAFT }
                    )
                }

                SecondaryButton(
                    text = if (receiptBase64 != null) "Bukti Nota Terlampir (Ganti)" else "Lampirkan Foto Nota (Opsional)",
                    icon = Icons.Outlined.Image,
                    onClick = {
                        receiptPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (err != null) {
                    Text(err!!, style = MaterialTheme.typography.bodySmall, color = AppColors.Error)
                }
            }
        },
        confirmButton = {
            PrimaryButton(
                text = "Simpan OPEX",
                onClick = {
                    val amt = amountText.toLongOrNull() ?: 0L
                    if (title.isBlank() || amt <= 0L) {
                        err = "Judul dan nominal (> Rp0) wajib diisi."
                        return@PrimaryButton
                    }
                    val dateMillis = existing?.expenseDateMillis
                        ?: (System.currentTimeMillis() - daysAgo * 86_400_000L)
                    onSave(dateMillis, selectedCat, title.trim(), description.trim(), amt, paymentMethod, vendor.trim(), paymentAccount.trim(), receiptBase64, status)
                },
                modifier = Modifier.testTag("confirm_save_opex_button")
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal", color = AppColors.TextSecondary) }
        }
    )
}
