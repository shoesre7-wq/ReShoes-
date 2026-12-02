package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SensorsOff
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.localfirst.LocalFirstSyncSummary
import com.example.data.remote.CloudSyncState
import com.example.data.remote.OrderSyncCacheState
import com.example.data.remote.SyncStage
import com.example.data.supabase.SupabaseGatewayStatus
import com.example.data.supabase.SupabaseRealtimeConnectionState
import com.example.ui.theme.AppColors
import com.example.ui.theme.AppRadius
import com.example.ui.theme.AppSpacing
import com.example.ui.theme.tabular

data class SystemModuleHealth(
    val id: String,
    val title: String,
    val detail: String,
    val isActive: Boolean
)

data class LiveSystemHealthSnapshot(
    val modules: List<SystemModuleHealth>
) {
    val activeCount: Int get() = modules.count { it.isActive }
    val totalCount: Int get() = modules.size
    val allSystemsLive: Boolean get() = modules.isNotEmpty() && modules.all { it.isActive }
}

/**
 * Pure evaluator computing whether every core ReShoes operational system is simultaneously active.
 * Never fabricates status: strictly derives from live network, auth, cloud sync, Supabase,
 * operational catalogs, photo queue, and local outbox states.
 */
fun evaluateLiveSystemHealth(
    cloudSyncState: CloudSyncState,
    orderSyncState: OrderSyncCacheState,
    hasActiveMember: Boolean,
    sessionExpired: Boolean,
    supabaseStatus: SupabaseGatewayStatus,
    hasServiceTemplates: Boolean,
    hasCatalogItems: Boolean,
    hasInventoryItems: Boolean,
    totalFailedPhotos: Int,
    localFirstSyncSummary: LocalFirstSyncSummary
): LiveSystemHealthSnapshot {
    val networkActive = cloudSyncState.isOnline

    val authActive = hasActiveMember &&
        !sessionExpired &&
        cloudSyncState.stage != SyncStage.SESSION_EXPIRED

    val cloudRealtimeActive = networkActive &&
        cloudSyncState.stage == SyncStage.SYNCED &&
        orderSyncState.lastError.isNullOrBlank()

    val supabaseActive = supabaseStatus.isConfigured &&
        supabaseStatus.lastError.isNullOrBlank() &&
        supabaseStatus.failedQueueCount == 0 &&
        supabaseStatus.conflictQueueCount == 0

    val operationsActive = hasServiceTemplates && hasCatalogItems && hasInventoryItems

    val storageActive = totalFailedPhotos == 0
    val localFirstActive = localFirstSyncSummary.totalUnsyncedCount == 0
    val localFirstDetail = buildList {
        if (localFirstSyncSummary.pendingCount > 0) {
            add("${localFirstSyncSummary.pendingCount} menunggu sinkronisasi")
        }
        if (localFirstSyncSummary.syncingCount > 0) {
            add("${localFirstSyncSummary.syncingCount} sedang dikirim")
        }
        if (localFirstSyncSummary.failedCount > 0) {
            add("${localFirstSyncSummary.failedCount} gagal")
        }
        if (localFirstSyncSummary.conflictCount > 0) {
            add("${localFirstSyncSummary.conflictCount} konflik perlu ditinjau")
        }
        if (isEmpty()) add("Tidak ada perubahan lokal yang tertunda")
    }.joinToString(" • ")

    val supabaseDetail = when {
        !supabaseStatus.isConfigured -> supabaseStatus.configMessage.ifBlank {
            "SUPABASE_URL / SUPABASE_ANON_KEY belum dikonfigurasi"
        }
        !supabaseStatus.lastError.isNullOrBlank() -> supabaseStatus.lastError
        supabaseStatus.conflictQueueCount > 0 -> "${supabaseStatus.conflictQueueCount} konflik sinkronisasi"
        supabaseStatus.failedQueueCount > 0 -> "${supabaseStatus.failedQueueCount} antrean gagal kirim"
        supabaseStatus.realtimeState == SupabaseRealtimeConnectionState.CONNECTED ->
            "PostgREST, Auth & Realtime terhubung"
        else -> "Konfigurasi valid & siap sinkronisasi (${supabaseStatus.backendMode.name})"
    }

    val operationsDetail = when {
        operationsActive -> "POS, Layanan, Katalog & Inventory siap"
        else -> buildList {
            if (!hasServiceTemplates) add("Template Layanan")
            if (!hasCatalogItems) add("Katalog")
            if (!hasInventoryItems) add("Inventory")
        }.joinToString(", ") + " belum termuat"
    }

    return LiveSystemHealthSnapshot(
        modules = listOf(
            SystemModuleHealth(
                id = "network",
                title = "Koneksi Internet",
                detail = if (networkActive) "Terhubung online" else "Perangkat sedang offline",
                isActive = networkActive
            ),
            SystemModuleHealth(
                id = "auth",
                title = "Autentikasi & Hak Akses",
                detail = if (authActive) "Sesi pengguna & RBAC aktif" else "Sesi berakhir atau belum login",
                isActive = authActive
            ),
            SystemModuleHealth(
                id = "cloud_sync",
                title = "Sinkronisasi Cloud Real-Time",
                detail = if (cloudRealtimeActive) {
                    "Semua listener order & workspace tersinkron"
                } else {
                    "Status: ${cloudSyncState.stage.labelId}"
                },
                isActive = cloudRealtimeActive
            ),
            SystemModuleHealth(
                id = "supabase",
                title = "Database Supabase",
                detail = supabaseDetail,
                isActive = supabaseActive
            ),
            SystemModuleHealth(
                id = "operations",
                title = "Modul Operasional Workshop",
                detail = operationsDetail,
                isActive = operationsActive
            ),
            SystemModuleHealth(
                id = "storage",
                title = "Penyimpanan Foto & Antrean",
                detail = if (storageActive) {
                    "Tidak ada unggahan foto gagal"
                } else {
                    "$totalFailedPhotos foto gagal diunggah"
                },
                isActive = storageActive
            ),
            SystemModuleHealth(
                id = "local_first",
                title = "Data Lokal & Antrean Sinkronisasi",
                detail = localFirstDetail,
                isActive = localFirstActive
            )
        )
    )
}

/**
 * Compact header pill displayed on the dark navy status strip.
 * Shows an animated emerald pulsing "LIVE" broadcast icon ONLY when all systems are active;
 * otherwise displays an actionable partial status counter (e.g. "5/6") to inspect issues.
 */
@Composable
fun LiveSystemStatusBadge(
    snapshot: LiveSystemHealthSnapshot,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLive = snapshot.allSystemsLive
    val infiniteTransition = rememberInfiniteTransition(label = "live_status_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.45f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "live_pulse_scale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "live_pulse_alpha"
    )

    val liveEmerald = Color(0xFF34D399)
    val liveContainer = Color(0xFF0B3B2E)
    val warnAmber = AppColors.BrandGold
    val warnContainer = AppColors.BrandGold.copy(alpha = 0.16f)
    val errorRed = Color(0xFFF87171)
    val errorContainer = Color(0xFF45161B)

    val isCriticalDown = snapshot.activeCount <= 2
    val accentColor = when {
        isLive -> liveEmerald
        isCriticalDown -> errorRed
        else -> warnAmber
    }
    val containerColor = when {
        isLive -> liveContainer
        isCriticalDown -> errorContainer
        else -> warnContainer
    }

    val liveLabel = stringResource(R.string.system_status_live_badge)
    val badgeAccessibilityText = if (isLive) {
        stringResource(R.string.system_status_live_cd, snapshot.activeCount, snapshot.totalCount)
    } else {
        stringResource(R.string.system_status_partial_cd, snapshot.activeCount, snapshot.totalCount)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(AppRadius.Pill))
            .clickable(
                role = Role.Button,
                onClickLabel = badgeAccessibilityText,
                onClick = onClick
            )
            .semantics { contentDescription = badgeAccessibilityText }
            .testTag("system_live_status_badge")
    ) {
        Surface(
            color = containerColor,
            shape = RoundedCornerShape(AppRadius.Pill),
            border = BorderStroke(1.dp, accentColor.copy(alpha = if (isLive) 0.8f else 0.55f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(14.dp)
                ) {
                    if (isLive) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .scale(pulseScale)
                                .clip(CircleShape)
                                .background(liveEmerald.copy(alpha = pulseAlpha))
                        )
                        Icon(
                            imageVector = Icons.Rounded.Sensors,
                            contentDescription = null,
                            tint = liveEmerald,
                            modifier = Modifier.size(13.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.SensorsOff,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
                Text(
                    text = when {
                        isLive -> liveLabel
                        compact -> "${snapshot.activeCount}/${snapshot.totalCount}"
                        else -> "${snapshot.activeCount}/${snapshot.totalCount} Aktif"
                    },
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = accentColor,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun LiveSystemHealthDialog(
    snapshot: LiveSystemHealthSnapshot,
    totalFailedPhotos: Int,
    localFirstSyncSummary: LocalFirstSyncSummary,
    onReconnectSupabase: () -> Unit,
    onRetryFailedPhotos: () -> Unit,
    onRetryFailedOutbox: () -> Unit,
    onResolveConflictKeepLocal: (String) -> Unit,
    onResolveConflictAcceptServer: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val isLive = snapshot.allSystemsLive
    val headerAccent = if (isLive) AppColors.Success else AppColors.Warning

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.ModalBackground,
        modifier = Modifier.testTag("live_system_health_dialog"),
        icon = {
            Surface(
                color = if (isLive) AppColors.SuccessContainer else AppColors.WarningContainer,
                shape = CircleShape,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isLive) Icons.Rounded.Sensors else Icons.Outlined.SensorsOff,
                        contentDescription = null,
                        tint = headerAccent,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (isLive) {
                        stringResource(R.string.system_status_dialog_title_live)
                    } else {
                        stringResource(R.string.system_status_dialog_title_check)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = AppColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${snapshot.activeCount}/${snapshot.totalCount} sistem & fitur utama aktif",
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = if (isLive) AppColors.Success else AppColors.TextSecondary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Xs)
            ) {
                snapshot.modules.forEach { module ->
                    Surface(
                        color = AppColors.SurfaceSecondary,
                        shape = RoundedCornerShape(AppRadius.Md),
                        border = BorderStroke(
                            1.dp,
                            if (module.isActive) {
                                AppColors.Success.copy(alpha = 0.35f)
                            } else {
                                AppColors.Warning.copy(alpha = 0.45f)
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("system_module_${module.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = AppSpacing.Sm, vertical = AppSpacing.Xs),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (module.isActive) {
                                    Icons.Filled.CheckCircle
                                } else {
                                    Icons.Outlined.ErrorOutline
                                },
                                contentDescription = if (module.isActive) "Aktif" else "Perlu perhatian",
                                tint = if (module.isActive) AppColors.Success else AppColors.Warning,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(AppSpacing.Sm))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = module.title,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AppColors.TextPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = module.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AppColors.TextSecondary
                                )
                            }
                        }
                    }
                }

                if (totalFailedPhotos > 0) {
                    OutlinedButton(
                        onClick = {
                            onRetryFailedPhotos()
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = AppSpacing.Xs)
                            .testTag("dialog_retry_failed_photos_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(text = "Coba Ulang Upload ($totalFailedPhotos Foto)")
                    }
                }

                if (localFirstSyncSummary.failedCount > 0) {
                    OutlinedButton(
                        onClick = {
                            onRetryFailedOutbox()
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = AppSpacing.Xs)
                            .testTag("dialog_retry_failed_outbox_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(text = "Coba Ulang ${localFirstSyncSummary.failedCount} Antrean")
                    }
                }

                if (localFirstSyncSummary.conflictItems.isNotEmpty()) {
                    Text(
                        text = "Pilih versi yang dipertahankan untuk tiap konflik:",
                        style = MaterialTheme.typography.labelMedium,
                        color = AppColors.TextPrimary,
                        modifier = Modifier.padding(top = AppSpacing.Xs)
                    )
                    localFirstSyncSummary.conflictItems.forEach { operation ->
                        Surface(
                            color = AppColors.SurfaceSecondary,
                            shape = RoundedCornerShape(AppRadius.Md),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("outbox_conflict_${operation.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = AppSpacing.Sm, vertical = AppSpacing.Xs)
                            ) {
                                Text(
                                    text = "${operation.tableName}: ${operation.recordLegacyId}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AppColors.TextPrimary
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(
                                        onClick = { onResolveConflictKeepLocal(operation.id) },
                                        modifier = Modifier.testTag("outbox_conflict_keep_local_${operation.id}")
                                    ) {
                                        Text("Pertahankan lokal")
                                    }
                                    TextButton(
                                        onClick = { onResolveConflictAcceptServer(operation.id) },
                                        modifier = Modifier.testTag("outbox_conflict_accept_server_${operation.id}")
                                    ) {
                                        Text("Gunakan server")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onReconnectSupabase()
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.Primary,
                    contentColor = AppColors.TextInverted
                ),
                modifier = Modifier.testTag("dialog_reconnect_supabase_button")
            ) {
                Text(text = stringResource(R.string.system_status_reconnect_supabase))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("dialog_close_live_health_button")
            ) {
                Text(text = stringResource(R.string.action_close))
            }
        }
    )
}
