package com.example.ui.screens.owner

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.OwnerFinancialReportType
import com.example.data.OwnerFinancialTarget
import com.example.domain.AiNarrativeUiState
import com.example.domain.FinancialCalculationEngine
import com.example.domain.OwnerFinancialAnalytics
import com.example.domain.PriorityLevel
import com.example.domain.ServiceQuadrant
import com.example.ui.ReShoesUiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.PrimaryButton
import com.example.ui.components.ReShoesCard
import com.example.ui.components.SecondaryButton
import com.example.ui.components.SectionHeader
import com.example.ui.components.reShoesInputColors
import com.example.ui.theme.AppColors
import com.example.ui.theme.AppRadius
import com.example.ui.theme.AppSpacing
import com.example.ui.theme.tabular
import com.example.util.Formatters
import com.example.util.OwnerFinancialPdfGenerator
import com.example.util.PdfReportGenerator
import java.io.File
import kotlin.math.roundToLong

@Composable
internal fun OwnerBusinessPerformanceTab(
    analytics: OwnerFinancialAnalytics,
    onSaveTarget: (Long, Double, Double, Double, () -> Unit) -> Unit
) {
    var showTargetDialog by remember { mutableStateOf(false) }
    var simPriceBumpPct by remember { mutableFloatStateOf(5f) }
    var simMaterialSavePct by remember { mutableFloatStateOf(5f) }

    val c = analytics.current
    val t = analytics.target

    val revAchievementPct = FinancialCalculationEngine.safePercent(c.recognizedRevenueRp, t.targetMonthlyRevenueRp)
    val projectedRev = (c.recognizedRevenueRp * (1.0 + simPriceBumpPct / 100.0)).roundToLong()
    val projectedMat = (c.directMaterialCostRp * (1.0 - simMaterialSavePct / 100.0)).roundToLong()
    val projectedContrib = projectedRev - projectedMat - c.approvedTechnicianWagesRp
    val projectedOpProfit = projectedContrib - c.totalOpexRp

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(AppSpacing.Md),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Md)
    ) {
        // Target vs Actual Achievement Card
        item {
            ReShoesCard(contentPadding = PaddingValues(14.dp)) {
                SectionHeader(
                    title = "Target vs Aktual Owner",
                    subtitle = "Benchmark kinerja periode ${analytics.window.label}",
                    trailing = {
                        SecondaryButton(
                            text = "Atur Target",
                            icon = Icons.Outlined.Tune,
                            onClick = { showTargetDialog = true },
                            modifier = Modifier.testTag("owner_edit_target_button")
                        )
                    }
                )
                Spacer(Modifier.height(10.dp))
                HorizontalMetricBar(
                    label = "Target Pendapatan (${Formatters.formatRupiah(t.targetMonthlyRevenueRp)})",
                    valueText = "${Formatters.formatRupiah(c.recognizedRevenueRp)} (${FinancialCalculationEngine.formatPercentOrNa(revAchievementPct)})",
                    fraction = ((revAchievementPct ?: 0.0) / 100.0).toFloat().coerceIn(0.02f, 1f),
                    barColor = AppColors.Primary
                )
                HorizontalMetricBar(
                    label = "Contribution Margin (Target ${FinancialCalculationEngine.formatPercentOrNa(t.targetContributionMarginPct)})",
                    valueText = FinancialCalculationEngine.formatPercentOrNa(c.contributionMarginPct),
                    fraction = ((c.contributionMarginPct ?: 0.0) / 100.0).toFloat().coerceIn(0.02f, 1f),
                    barColor = if ((c.contributionMarginPct ?: 0.0) >= t.targetContributionMarginPct) AppColors.Success else AppColors.Warning
                )
                HorizontalMetricBar(
                    label = "Operating Profit Margin (Target ${FinancialCalculationEngine.formatPercentOrNa(t.targetOperatingProfitMarginPct)})",
                    valueText = FinancialCalculationEngine.formatPercentOrNa(c.operatingProfitMarginPct),
                    fraction = ((c.operatingProfitMarginPct ?: 0.0).coerceAtLeast(0.0) / 100.0).toFloat().coerceIn(0.02f, 1f),
                    barColor = if ((c.operatingProfitMarginPct ?: 0.0) >= t.targetOperatingProfitMarginPct) AppColors.Success else AppColors.Error
                )
                HorizontalMetricBar(
                    label = "Rasio OPEX (Batas Maks ${FinancialCalculationEngine.formatPercentOrNa(t.maxOpexRatioPct)})",
                    valueText = FinancialCalculationEngine.formatPercentOrNa(c.opexRatioPct),
                    fraction = ((c.opexRatioPct ?: 0.0) / 100.0).toFloat().coerceIn(0.02f, 1f),
                    barColor = if ((c.opexRatioPct ?: 0.0) <= t.maxOpexRatioPct) AppColors.Success else AppColors.Error
                )
            }
        }

        // Interactive Pricing & Margin Simulator
        item {
            ReShoesCard(contentPadding = PaddingValues(14.dp)) {
                SectionHeader(
                    title = "Simulasi Pricing & Efisiensi Margin",
                    subtitle = "Proyeksi dampak terhadap Operating Profit (berbasis data aktual)"
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Kenaikan Harga POS: +${simPriceBumpPct.toInt()}%",
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = AppColors.TextPrimary
                )
                Slider(
                    value = simPriceBumpPct,
                    onValueChange = { simPriceBumpPct = it },
                    valueRange = 0f..25f,
                    colors = SliderDefaults.colors(thumbColor = AppColors.Primary, activeTrackColor = AppColors.Primary)
                )
                Text(
                    text = "Efisiensi Biaya Bahan: -${simMaterialSavePct.toInt()}%",
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = AppColors.TextPrimary
                )
                Slider(
                    value = simMaterialSavePct,
                    onValueChange = { simMaterialSavePct = it },
                    valueRange = 0f..25f,
                    colors = SliderDefaults.colors(thumbColor = AppColors.Success, activeTrackColor = AppColors.Success)
                )
                Surface(
                    color = AppColors.SurfaceSecondary,
                    shape = RoundedCornerShape(AppRadius.Lg),
                    border = BorderStroke(1.dp, AppColors.BorderDefault),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Proyeksi Operating Profit: ${Formatters.formatRupiah(projectedOpProfit)}",
                            style = MaterialTheme.typography.titleMedium.tabular(),
                            color = if (projectedOpProfit >= c.operatingProfitRp) AppColors.Success else AppColors.Warning,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Potensi Kenaikan Laba: ${Formatters.formatRupiah(projectedOpProfit - c.operatingProfitRp)} • Proyeksi Rev: ${Formatters.formatRupiah(projectedRev)}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = AppColors.TextSecondary
                        )
                    }
                }
            }
        }

        // 4-Quadrant Service Profitability Matrix
        item {
            SectionHeader(
                title = "Matriks Profitabilitas Layanan (${analytics.serviceProfitability.size})",
                subtitle = "Kontribusi margin aktual per jenis layanan selesai QC"
            )
        }
        if (analytics.serviceProfitability.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "Belum Ada Data Profitabilitas Layanan",
                    subtitle = "Selesaikan tahap QC sepatu dari order POS agar peringkat layanan dan rekomendasi kuadran muncul otomatis."
                )
            }
        } else {
            items(analytics.serviceProfitability, key = { it.serviceName }) { svc ->
                val quadColor = when (svc.quadrant) {
                    ServiceQuadrant.SCALE_UP -> AppColors.Success
                    ServiceQuadrant.OPTIMIZE_PRICE -> AppColors.Warning
                    ServiceQuadrant.PROMOTE_UPSELL -> AppColors.PrimaryHover
                    ServiceQuadrant.REVIEW_RESTRUCTURE -> AppColors.Error
                }
                ReShoesCard(contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(svc.serviceName, style = MaterialTheme.typography.titleMedium, color = AppColors.TextPrimary, fontWeight = FontWeight.Bold)
                            Text(
                                "${svc.financialCategory.labelId} • ${svc.completedPairs} pasang",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = AppColors.TextMuted
                            )
                        }
                        Surface(
                            color = quadColor.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(AppRadius.Pill),
                            border = BorderStroke(1.dp, quadColor.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = svc.quadrant.strategyId,
                                style = MaterialTheme.typography.labelSmall,
                                color = quadColor,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Rev ${Formatters.formatRupiah(svc.revenueRp)} • Bahan ${Formatters.formatRupiah(svc.materialCostRp)} • Upah ${Formatters.formatRupiah(svc.laborCostRp)}",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = AppColors.TextSecondary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Contribution Profit: ${Formatters.formatRupiah(svc.contributionProfitRp)} (${FinancialCalculationEngine.formatPercentOrNa(svc.contributionMarginPct)})",
                        style = MaterialTheme.typography.labelLarge.tabular(),
                        color = if (svc.contributionProfitRp >= 0L) AppColors.Success else AppColors.Error,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(svc.recommendation, style = MaterialTheme.typography.bodySmall, color = AppColors.TextSecondary)
                }
            }
        }
    }

    if (showTargetDialog) {
        EditFinancialTargetDialog(
            current = t,
            onDismiss = { showTargetDialog = false },
            onSave = { rev, cm, opm, opex ->
                onSaveTarget(rev, cm, opm, opex) { showTargetDialog = false }
            }
        )
    }
}

@Composable
private fun EditFinancialTargetDialog(
    current: OwnerFinancialTarget,
    onDismiss: () -> Unit,
    onSave: (Long, Double, Double, Double) -> Unit
) {
    var revText by remember { mutableStateOf(current.targetMonthlyRevenueRp.toString()) }
    var cmText by remember { mutableStateOf(current.targetContributionMarginPct.toInt().toString()) }
    var opmText by remember { mutableStateOf(current.targetOperatingProfitMarginPct.toInt().toString()) }
    var opexText by remember { mutableStateOf(current.maxOpexRatioPct.toInt().toString()) }
    var err by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.ModalBackground,
        shape = RoundedCornerShape(AppRadius.Modal),
        title = { Text("Target Keuangan Owner", style = MaterialTheme.typography.titleLarge, color = AppColors.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = revText,
                    onValueChange = { revText = it.filter { c -> c.isDigit() } },
                    label = { Text("Target Revenue Bulanan (Rp)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = cmText,
                    onValueChange = { cmText = it.filter { c -> c.isDigit() }.take(2) },
                    label = { Text("Target Contribution Margin (%)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = opmText,
                    onValueChange = { opmText = it.filter { c -> c.isDigit() }.take(2) },
                    label = { Text("Target Operating Profit Margin (%)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = opexText,
                    onValueChange = { opexText = it.filter { c -> c.isDigit() }.take(2) },
                    label = { Text("Batas Maksimal OPEX Ratio (%)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = reShoesInputColors(),
                    shape = RoundedCornerShape(AppRadius.Lg),
                    modifier = Modifier.fillMaxWidth()
                )
                if (err != null) Text(err!!, style = MaterialTheme.typography.bodySmall, color = AppColors.Error)
            }
        },
        confirmButton = {
            PrimaryButton(
                text = "Simpan Target",
                onClick = {
                    val r = revText.toLongOrNull() ?: 0L
                    val cm = cmText.toDoubleOrNull() ?: 0.0
                    val opm = opmText.toDoubleOrNull() ?: 0.0
                    val opex = opexText.toDoubleOrNull() ?: 0.0
                    if (r <= 0L || cm !in 1.0..99.0 || opm !in 1.0..95.0 || opex !in 1.0..90.0) {
                        err = "Pastikan seluruh nilai target valid."
                        return@PrimaryButton
                    }
                    onSave(r, cm, opm, opex)
                }
            )
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal", color = AppColors.TextSecondary) } }
    )
}

@Composable
internal fun OwnerAiAnalysisTab(
    analytics: OwnerFinancialAnalytics,
    aiState: AiNarrativeUiState,
    onRunAiAnalysis: () -> Unit
) {
    val n = analytics.narrative
    val prioColor = when (n.priorityLevel) {
        PriorityLevel.HIGH -> AppColors.Error
        PriorityLevel.MEDIUM -> AppColors.Warning
        PriorityLevel.LOW -> AppColors.Success
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(AppSpacing.Md),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Md)
    ) {
        // Live Gemini AI Executive Advisor Card (Firebase AI Logic — gemini-3.8-flash)
        item {
            ReShoesCard(
                containerColor = AppColors.SurfacePrimary,
                borderColor = AppColors.Primary.copy(alpha = 0.45f),
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AI Executive Financial Advisor",
                            style = MaterialTheme.typography.titleMedium,
                            color = AppColors.PrimaryHover,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Narasi mendalam berbasis angka aktual ${analytics.window.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.TextSecondary
                        )
                    }
                    Surface(
                        color = prioColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(AppRadius.Pill),
                        border = BorderStroke(1.dp, prioColor.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = "Prioritas ${n.priorityLevel.labelId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = prioColor,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                PrimaryButton(
                    text = if (aiState is AiNarrativeUiState.Loading || aiState is AiNarrativeUiState.Streaming)
                        "Menyusun Analisis AI..." else "Generate Analisis Mendalam AI",
                    icon = Icons.Outlined.AutoAwesome,
                    enabled = aiState !is AiNarrativeUiState.Loading && aiState !is AiNarrativeUiState.Streaming,
                    onClick = onRunAiAnalysis,
                    modifier = Modifier.fillMaxWidth().testTag("owner_run_ai_analysis_button")
                )

                when (aiState) {
                    is AiNarrativeUiState.Idle -> Unit
                    is AiNarrativeUiState.Loading -> {
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AppColors.Primary)
                            Text("Menganalisis Laba Rugi, OPEX & Profitabilitas Layanan...", style = MaterialTheme.typography.bodySmall, color = AppColors.TextSecondary)
                        }
                    }
                    is AiNarrativeUiState.Streaming -> {
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider(color = AppColors.DividerSubtle)
                        Spacer(Modifier.height(8.dp))
                        Text(aiState.text, style = MaterialTheme.typography.bodySmall, color = AppColors.TextPrimary)
                    }
                    is AiNarrativeUiState.Success -> {
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider(color = AppColors.DividerSubtle)
                        Spacer(Modifier.height(8.dp))
                        Text(aiState.text, style = MaterialTheme.typography.bodySmall, color = AppColors.TextPrimary)
                    }
                    is AiNarrativeUiState.Error -> {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            color = AppColors.ErrorContainer,
                            shape = RoundedCornerShape(AppRadius.Lg),
                            border = BorderStroke(1.dp, AppColors.Error.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = aiState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = AppColors.Error,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }

        // Structured 8-Part Deterministic Data-Grounded Narrative (Always Available Offline/Instantly)
        item { NarrativeSectionCard("1. Executive Summary", n.executiveSummary, AppColors.PrimaryHover) }
        item { NarrativeSectionCard("2. Financial Performance", n.financialPerformance, AppColors.Success) }
        item { NarrativeSectionCard("3. Operational Performance", n.operationalPerformance, AppColors.Info) }
        item { NarrativeSectionCard("4. Financial Impact", n.financialImpact, AppColors.AccentPurple) }
        item { NarrativeSectionCard("5. Business Risk", n.businessRisk, AppColors.Error) }
        item { NarrativeSectionCard("6. Strategic Insight", n.strategicInsight, AppColors.Warning) }

        // Action Plan Table
        item {
            ReShoesCard(contentPadding = PaddingValues(14.dp)) {
                SectionHeader(
                    title = "7. Rencana Aksi Prioritas Owner",
                    subtitle = "Disusun berdasarkan deviasi target & profitabilitas aktual"
                )
                Spacer(Modifier.height(8.dp))
                n.actionPlan.forEach { act ->
                    val actColor = when (act.priority) {
                        PriorityLevel.HIGH -> AppColors.Error
                        PriorityLevel.MEDIUM -> AppColors.Warning
                        PriorityLevel.LOW -> AppColors.Success
                    }
                    Surface(
                        color = AppColors.SurfaceSecondary,
                        shape = RoundedCornerShape(AppRadius.Lg),
                        border = BorderStroke(1.dp, AppColors.BorderDefault),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(act.area, style = MaterialTheme.typography.labelLarge, color = AppColors.TextPrimary, fontWeight = FontWeight.Bold)
                                Text(act.priority.labelId.uppercase(), style = MaterialTheme.typography.labelSmall, color = actColor, fontWeight = FontWeight.Bold)
                            }
                            Text("Temuan: ${act.issueOrOpportunity}", style = MaterialTheme.typography.bodySmall, color = AppColors.TextSecondary)
                            Text("Aksi: ${act.action}", style = MaterialTheme.typography.bodySmall, color = AppColors.TextPrimary, fontWeight = FontWeight.Medium)
                            Text("Dampak: ${act.expectedImpact}", style = MaterialTheme.typography.labelSmall, color = AppColors.Success)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NarrativeSectionCard(title: String, body: String, accent: androidx.compose.ui.graphics.Color) {
    ReShoesCard(contentPadding = PaddingValues(14.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = accent, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodySmall, color = AppColors.TextPrimary)
    }
}

@Composable
internal fun OwnerFinancialReportsTab(
    uiState: ReShoesUiState,
    analytics: OwnerFinancialAnalytics
) {
    val context = LocalContext.current
    var previewFile by remember { mutableStateOf<File?>(null) }
    var previewBitmaps by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var previewTitle by remember { mutableStateOf("") }
    var exportError by remember { mutableStateOf<String?>(null) }

    val aiText = (uiState.aiNarrativeState as? AiNarrativeUiState.Success)?.text

    fun generateAndAction(type: OwnerFinancialReportType, action: String) {
        try {
            exportError = null
            val file = OwnerFinancialPdfGenerator.generateOwnerReportPdf(
                context = context,
                actor = uiState.loggedInAccount,
                reportType = type,
                analytics = analytics,
                operatingExpenses = uiState.operatingExpenses,
                aiNarrativeOverride = aiText
            )
            when (action) {
                "PREVIEW" -> {
                    previewFile = file
                    previewTitle = type.titleId
                    previewBitmaps = PdfReportGenerator.renderPdfPagesToBitmaps(file, maxPages = 4)
                }
                "SHARE" -> PdfReportGenerator.sharePdf(context, file, "${type.titleId} (${analytics.window.label})")
                "PRINT" -> PdfReportGenerator.printPdf(context, file, "ReShoes_${type.name}")
            }
        } catch (e: Exception) {
            exportError = e.localizedMessage ?: "Gagal membuat laporan PDF Owner."
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(AppSpacing.Md),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
    ) {
        item {
            SectionHeader(
                title = "7 Laporan Keuangan Eksekutif Owner (PDF)",
                subtitle = "Periode aktif: ${analytics.window.label} • Ekspor khusus Owner"
            )
        }
        if (exportError != null) {
            item {
                Text(exportError!!, style = MaterialTheme.typography.bodySmall, color = AppColors.Error)
            }
        }
        items(OwnerFinancialReportType.entries, key = { it.name }) { reportType ->
            ReShoesCard(contentPadding = PaddingValues(14.dp)) {
                Text(reportType.titleId, style = MaterialTheme.typography.titleMedium, color = AppColors.TextPrimary, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                Text(reportType.subtitleId, style = MaterialTheme.typography.bodySmall, color = AppColors.TextSecondary)
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PrimaryButton(
                        text = "Preview",
                        icon = Icons.Outlined.PictureAsPdf,
                        onClick = { generateAndAction(reportType, "PREVIEW") },
                        modifier = Modifier.weight(1f).testTag("owner_pdf_preview_${reportType.name.lowercase()}")
                    )
                    SecondaryButton(
                        text = "Bagikan",
                        icon = Icons.Outlined.Share,
                        onClick = { generateAndAction(reportType, "SHARE") },
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryButton(
                        text = "Cetak",
                        icon = Icons.Outlined.Print,
                        onClick = { generateAndAction(reportType, "PRINT") },
                        modifier = Modifier.weight(0.9f)
                    )
                }
            }
        }
    }

    if (previewFile != null) {
        Dialog(
            onDismissRequest = { previewFile = null; previewBitmaps = emptyList() },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                color = AppColors.ModalBackground,
                shape = RoundedCornerShape(AppRadius.Modal),
                border = BorderStroke(1.dp, AppColors.BorderStrong),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(AppSpacing.Md)
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(AppSpacing.Md)) {
                    Text(previewTitle, style = MaterialTheme.typography.titleLarge, color = AppColors.TextPrimary, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        previewBitmaps.forEachIndexed { idx, bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Halaman ${idx + 1}",
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryButton(
                            text = "Bagikan PDF",
                            icon = Icons.Outlined.Share,
                            onClick = { previewFile?.let { PdfReportGenerator.sharePdf(context, it, previewTitle) } },
                            modifier = Modifier.weight(1f)
                        )
                        PrimaryButton(
                            text = "Tutup",
                            onClick = { previewFile = null; previewBitmaps = emptyList() },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
