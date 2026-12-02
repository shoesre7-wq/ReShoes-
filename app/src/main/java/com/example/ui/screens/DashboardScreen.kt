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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.FinancialCalculationEngine
import com.example.ui.ReShoesUiState
import com.example.ui.components.GoldAccentButton
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.PrimaryButton
import com.example.ui.components.QcPassRateCard
import com.example.ui.components.ReShoesCard
import com.example.ui.components.SecondaryButton
import com.example.ui.components.SectionHeader
import com.example.ui.components.ServiceMixBarChart
import com.example.ui.theme.AppColors
import com.example.ui.theme.AppBreakpoints
import com.example.ui.theme.AppComponentSize
import com.example.ui.theme.AppRadius
import com.example.ui.theme.AppSpacing
import com.example.ui.theme.tabular
import com.example.util.Formatters

@Composable
fun DashboardScreen(
    uiState: ReShoesUiState,
    onNavigateRoute: (String) -> Unit,
    onOpenNewOrder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val kpis = uiState.kpis
    val shopName = uiState.settings?.shopName ?: "ReShoes Shoecare"

    val isCompactWidth = LocalConfiguration.current.screenWidthDp.dp < AppBreakpoints.CompactStandard

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(AppColors.Background),
        contentPadding = PaddingValues(AppSpacing.Md),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Md)
    ) {
        // Executive Compact Brand Header Card (ReShoes Deep Navy + Brand Gold CTA)
        item {
            ReShoesCard(
                containerColor = AppColors.DeepNavy,
                borderColor = AppColors.OnNavyDivider,
                contentPadding = PaddingValues(AppSpacing.Md)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Surface(
                            color = AppColors.BrandGold.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(AppRadius.Pill),
                            border = BorderStroke(1.dp, AppColors.BrandGold.copy(alpha = 0.55f))
                        ) {
                            Text(
                                text = "${uiState.activeViewRole.labelId.uppercase()} • $shopName",
                                color = AppColors.BrandGold,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            )
                        }
                        Spacer(Modifier.height(AppSpacing.Xs))
                        Text(
                            text = "Halo, ${uiState.currentUserName}",
                            style = MaterialTheme.typography.headlineMedium,
                            color = AppColors.OnNavyPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Pantau produksi, kualitas QC & upah transparan.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.OnNavySecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(AppSpacing.Sm))
                    Image(
                        painter = painterResource(id = R.drawable.ic_reshoes_brand_logo),
                        contentDescription = "Logo ReShoes",
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(AppRadius.Lg))
                            .border(1.dp, AppColors.BrandGold.copy(alpha = 0.55f), RoundedCornerShape(AppRadius.Lg))
                    )
                }

                Spacer(Modifier.height(AppSpacing.Md))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)
                ) {
                    if (uiState.isManager) {
                        GoldAccentButton(
                            text = "Order Baru",
                            icon = Icons.Outlined.Add,
                            onClick = onOpenNewOrder,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dashboard_new_order_button")
                        )
                        SecondaryButton(
                            text = "Laporan PDF",
                            icon = Icons.Outlined.PictureAsPdf,
                            onClick = { onNavigateRoute("reports") },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dashboard_reports_button")
                        )
                    } else {
                        GoldAccentButton(
                            text = "Ambil Tugas",
                            icon = Icons.Outlined.HourglassTop,
                            onClick = { onNavigateRoute("waiting") },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dashboard_claim_task_button")
                        )
                        SecondaryButton(
                            text = "Akun & PIN",
                            icon = Icons.Outlined.Tune,
                            onClick = { onNavigateRoute("audit_profile") },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dashboard_account_pin_button")
                        )
                }
                }
            }
        }

        // Owner-Only Financial Intelligence Center Entry Card (Invisible to Admin & Technicians)
        if (uiState.isOwner) {
            item {
                val ownerAnalytics = remember(
                    uiState.orders,
                    uiState.shoes,
                    uiState.earnings,
                    uiState.operatingExpenses,
                    uiState.otherFinancialEntries,
                    uiState.qcInspections,
                    uiState.ownerFinancialTarget,
                    uiState.selectedFinancialFilter,
                    uiState.customFinancialStartMillis,
                    uiState.customFinancialEndMillis
                ) {
                    uiState.computeOwnerAnalytics()
                }
                val currentPnl = ownerAnalytics?.current

                ReShoesCard(
                    containerColor = AppColors.SurfaceSecondary,
                    borderColor = AppColors.Primary.copy(alpha = 0.45f),
                    contentPadding = PaddingValues(14.dp),
                    onClick = { onNavigateRoute("owner_financial_center") },
                    modifier = Modifier.testTag("dashboard_owner_financial_center")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(AppRadius.Md))
                                    .background(AppColors.PrimaryTint)
                                    .border(1.dp, AppColors.Primary.copy(alpha = 0.4f), RoundedCornerShape(AppRadius.Md)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AccountBalance,
                                    contentDescription = "Pusat Keuangan Owner",
                                    tint = AppColors.PrimaryHover,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "KEUANGAN OWNER",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AppColors.PrimaryHover,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Laba Rugi, OPEX, Performa & Analisis AI",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = AppColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = AppColors.Success,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Pendapatan Diakui",
                                style = MaterialTheme.typography.labelSmall,
                                color = AppColors.TextMuted
                            )
                            Text(
                                text = Formatters.formatRupiah(currentPnl?.recognizedRevenueRp ?: 0L),
                                style = MaterialTheme.typography.labelLarge.tabular(),
                                color = AppColors.TextPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Laba Operasional",
                                style = MaterialTheme.typography.labelSmall,
                                color = AppColors.TextMuted
                            )
                            val opProfit = currentPnl?.operatingProfitRp ?: 0L
                            Text(
                                text = Formatters.formatRupiah(opProfit),
                                style = MaterialTheme.typography.labelLarge.tabular(),
                                color = if (opProfit >= 0L) AppColors.Success else AppColors.Error,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Rasio OPEX",
                                style = MaterialTheme.typography.labelSmall,
                                color = AppColors.TextMuted
                            )
                            Text(
                                text = FinancialCalculationEngine.formatPercentOrNa(currentPnl?.opexRatioPct),
                                style = MaterialTheme.typography.labelLarge.tabular(),
                                color = AppColors.Info,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    PrimaryButton(
                        text = "Buka Pusat Keuangan Owner",
                        icon = Icons.Outlined.AccountBalance,
                        onClick = { onNavigateRoute("owner_financial_center") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("open_owner_financial_center_button")
                    )
                }
            }
        }

        // KPI Grid
        item {
            SectionHeader(
                title = "Ringkasan Operasional",
                subtitle = "Metrik produksi & upah aktif"
            )
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiMetricCard(
                        title = "Order Aktif",
                        value = "${kpis.totalOrders}",
                        subtitle = "${kpis.totalShoes} pasang sepatu",
                        icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                        accentColor = AppColors.PrimaryHover,
                        modifier = Modifier.weight(1f),
                        onClick = if (uiState.isManager) ({ onNavigateRoute("orders") }) else ({ onNavigateRoute("waiting") })
                    )
                    KpiMetricCard(
                        title = "Antrean",
                        value = "${kpis.waitingCount}",
                        subtitle = "Siap diklaim teknisi",
                        icon = Icons.Outlined.HourglassTop,
                        accentColor = AppColors.Info,
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigateRoute("waiting") }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiMetricCard(
                        title = "Dikerjakan",
                        value = "${kpis.inProgressCount}",
                        subtitle = "Perbaikan: ${kpis.reworkCount}",
                        icon = Icons.Outlined.Build,
                        accentColor = AppColors.Warning,
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigateRoute("tasks") }
                    )
                    KpiMetricCard(
                        title = "Menunggu QC",
                        value = "${kpis.pendingQcCount}",
                        subtitle = "Selesai: ${kpis.completedShoesCount} pasang",
                        icon = Icons.Outlined.Verified,
                        accentColor = AppColors.AccentPurple,
                        modifier = Modifier.weight(1f),
                        onClick = if (uiState.isManager) ({ onNavigateRoute("qc") }) else ({ onNavigateRoute("tasks") })
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiMetricCard(
                        title = if (uiState.isTechnician) "Upah Saya" else "Total Upah",
                        value = Formatters.formatRupiah(kpis.totalEarningsRp),
                        subtitle = "${kpis.activeTechniciansCount} teknisi aktif",
                        icon = Icons.Outlined.AccountBalanceWallet,
                        accentColor = AppColors.Success,
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigateRoute("finance") }
                    )
                    KpiMetricCard(
                        title = "Belum Dibayar",
                        value = Formatters.formatRupiah(kpis.outstandingPayrollRp),
                        subtitle = "Dibayar: ${Formatters.formatRupiah(kpis.totalPaidRp)}",
                        icon = Icons.Outlined.CheckCircle,
                        accentColor = if (kpis.outstandingPayrollRp > 0) AppColors.Error else AppColors.Success,
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigateRoute("finance") }
                    )
                }
            }
        }

        // Management Hub (Owner & Admin)
        if (uiState.isManager) {
            item {
                SectionHeader(
                    title = "Manajemen Workshop",
                    subtitle = "Akses cepat modul operasional"
                )
                Spacer(Modifier.height(10.dp))
                val lowStockCount = uiState.lowStockInventoryItems.size
                DashboardModuleGrid(
                    modules = listOf(
                        QuickModuleSpec(
                            title = "Order & QR",
                            subtitle = "${uiState.activeOrders.size} order",
                            icon = Icons.AutoMirrored.Outlined.Assignment,
                            route = "orders",
                            testTag = "hub_orders"
                        ),
                        QuickModuleSpec(
                            title = "Layanan",
                            subtitle = "${uiState.activeCatalogItems.size} katalog",
                            icon = Icons.Outlined.Layers,
                            route = "services",
                            testTag = "hub_services"
                        ),
                        QuickModuleSpec(
                            title = "Teknisi",
                            subtitle = "${uiState.technicians.size} akun",
                            icon = Icons.Outlined.Groups,
                            route = "technicians",
                            testTag = "hub_technicians"
                        ),
                        QuickModuleSpec(
                            title = "Laporan PDF",
                            subtitle = "7 laporan",
                            icon = Icons.Outlined.PictureAsPdf,
                            route = "reports",
                            testTag = "hub_reports"
                        ),
                        QuickModuleSpec(
                            title = "Reset & Arsip",
                            subtitle = "Order bulanan",
                            icon = Icons.Outlined.Archive,
                            route = "archive",
                            testTag = "hub_archive"
                        ),
                        QuickModuleSpec(
                            title = "Akun & Audit",
                            subtitle = if (uiState.isOwner) "${uiState.workshopMembers.count { it.active }}/6 akun" else "Sesi Cloud",
                            icon = Icons.Outlined.Tune,
                            route = "audit_profile",
                            testTag = "hub_audit"
                        ),
                        QuickModuleSpec(
                            title = "Persediaan",
                            subtitle = if (lowStockCount > 0) "$lowStockCount perlu restok" else "${uiState.effectiveInventoryItems.size} item stok",
                            icon = Icons.Outlined.Inventory2,
                            route = "inventory",
                            testTag = "hub_inventory"
                        ),
                        QuickModuleSpec(
                            title = "Printer & WA",
                            subtitle = "${uiState.printerReceiptSettings.paperWidthMm}mm • ${uiState.whatsAppTemplates.size} tpl",
                            icon = Icons.Outlined.Print,
                            route = "pos_printer_whatsapp",
                            testTag = "hub_printer_whatsapp"
                        ),
                        QuickModuleSpec(
                            title = "Ringkasan Upah",
                            subtitle = "Ringkasan bulanan",
                            icon = Icons.Outlined.TableChart,
                            route = "payroll_summary",
                            testTag = "hub_payroll_summary"
                        )
                    ),
                    columnCount = if (isCompactWidth) 2 else 3,
                    onNavigateRoute = onNavigateRoute
                )
            }
        }

        // Analytics Section
        item {
            QcPassRateCard(
                qcPassRate = kpis.qcPassRatePercent,
                reworkRate = kpis.reworkRatePercent,
                totalInspections = uiState.qcInspections.size
            )
        }

        item {
            ServiceMixBarChart(serviceMix = kpis.serviceMixCounts)
        }

        // Recent Activity Feed (Owner & Admin)
        if (uiState.isManager && uiState.auditLogs.isNotEmpty()) {
            item {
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
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.History,
                                contentDescription = null,
                                tint = AppColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Aktivitas Terbaru",
                                style = MaterialTheme.typography.titleMedium,
                                color = AppColors.TextPrimary
                            )
                        }
                        Text(
                            text = "Lihat Semua",
                            style = MaterialTheme.typography.labelMedium,
                            color = AppColors.PrimaryHover,
                            modifier = Modifier
                                .clip(RoundedCornerShape(AppRadius.Sm))
                                .clickable { onNavigateRoute("audit_profile") }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    val recent = uiState.auditLogs.take(4)
                    recent.forEachIndexed { idx, log ->
                        Column(modifier = Modifier.padding(vertical = 6.dp)) {
                            Text(
                                text = log.details,
                                style = MaterialTheme.typography.bodySmall,
                                color = AppColors.TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${log.actorName} • ${Formatters.formatDateTime(log.createdAt)}",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = AppColors.TextMuted
                            )
                        }
                        if (idx < recent.lastIndex) {
                            HorizontalDivider(
                                thickness = AppComponentSize.BorderHairline,
                                color = AppColors.DividerSubtle
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class QuickModuleSpec(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val route: String,
    val testTag: String
)

@Composable
private fun DashboardModuleGrid(
    modules: List<QuickModuleSpec>,
    columnCount: Int,
    onNavigateRoute: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.Xs)) {
        modules.chunked(columnCount).forEach { rowModules ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.Xs)
            ) {
                rowModules.forEach { module ->
                    QuickModuleTile(
                        title = module.title,
                        subtitle = module.subtitle,
                        icon = module.icon,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(module.testTag),
                        onClick = { onNavigateRoute(module.route) }
                    )
                }
                repeat(columnCount - rowModules.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun QuickModuleTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(AppRadius.Card)
    Surface(
        modifier = modifier
            .defaultMinSize(minHeight = 88.dp)
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = AppColors.SurfacePrimary,
        border = BorderStroke(AppComponentSize.BorderHairline, AppColors.BorderDefault)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(AppRadius.Md))
                    .background(AppColors.SurfaceElevated)
                    .border(1.dp, AppColors.BorderStrong, RoundedCornerShape(AppRadius.Md)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = AppColors.PrimaryHover,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = AppColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = AppColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
