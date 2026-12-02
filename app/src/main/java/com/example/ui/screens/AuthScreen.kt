package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Login
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.remote.CloudMembershipState
import com.example.data.remote.WorkshopCloudConstants
import com.example.ui.components.AppearanceModePicker
import com.example.ui.components.DestructiveButton
import com.example.ui.components.PrimaryButton
import com.example.ui.components.ReShoesCard
import com.example.ui.components.SecondaryButton
import com.example.ui.theme.AppColors
import com.example.ui.theme.AppComponentSize
import com.example.ui.theme.AppRadius
import com.example.ui.theme.AppSpacing

/**
 * Unauthenticated entry gate using Firebase Auth + Google Sign-In via Credential Manager.
 * Zero Firestore queries are issued while this screen is active.
 */
@Composable
fun GoogleSignInScreen(
    isBusy: Boolean,
    errorMessage: String?,
    onSignInWithGoogle: () -> Unit,
    onClearError: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AppSpacing.Md, vertical = AppSpacing.Lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Column(
                modifier = Modifier.widthIn(max = 460.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Md)
            ) {
                // Brand Identity Card
                ReShoesCard(
                    containerColor = AppColors.SurfacePrimary,
                    borderColor = AppColors.BorderDefault,
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(AppColors.DeepNavy)
                                .padding(horizontal = AppSpacing.Md, vertical = AppSpacing.Md),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_reshoes_brand_logo),
                                contentDescription = "Logo ReShoes",
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(AppRadius.Lg))
                                    .border(1.5.dp, AppColors.BrandGold, RoundedCornerShape(AppRadius.Lg))
                            )
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "ReShoes Workshop",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = AppColors.OnNavyPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "Ruang kerja terpadu untuk seluruh tim",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AppColors.OnNavySecondary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        HorizontalDivider(
                            thickness = 2.dp,
                            color = AppColors.BrandGold
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(AppSpacing.Md),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(AppSpacing.Sm)
                        ) {

                        // Interactive Google Sign-In CTA
                        Button(
                            onClick = {
                                onClearError()
                                onSignInWithGoogle()
                            },
                            enabled = !isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("google_sign_in_button"),
                            shape = RoundedCornerShape(AppRadius.Lg),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AppColors.Primary,
                                contentColor = AppColors.TextInverted,
                                disabledContainerColor = AppColors.SurfaceElevated,
                                disabledContentColor = AppColors.TextMuted
                            )
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = AppColors.TextInverted
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = "Menghubungkan akun Google...",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Login,
                                    contentDescription = "Masuk dengan Google",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = "Masuk dengan Google",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Text(
                            text = "Tampilan",
                            style = MaterialTheme.typography.labelMedium,
                            color = AppColors.TextSecondary
                        )
                        AppearanceModePicker()

                        if (!errorMessage.isNullOrBlank()) {
                            Surface(
                                color = AppColors.ErrorContainer,
                                shape = RoundedCornerShape(AppRadius.Md),
                                border = BorderStroke(1.dp, AppColors.Error.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = errorMessage,
                                    color = AppColors.Error,
                                    style = MaterialTheme.typography.bodySmall,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                )
                            }
                        }
                        }
                    }
                }

                // Centralized 6-Account Architecture Info Card
                ReShoesCard(
                    containerColor = AppColors.SurfacePrimary,
                    borderColor = AppColors.BorderDefault,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        AuthFeatureRow(
                            icon = Icons.Outlined.Groups,
                            title = "Akses Terkendali 6 Akun Resmi",
                            subtitle = "1 Owner • 1 Admin • 4 Teknisi terdaftar di database pusat milik Owner."
                        )
                        AuthFeatureRow(
                            icon = Icons.Outlined.CloudSync,
                            title = "Sinkronisasi Otomatis Multi-Perangkat",
                            subtitle = "Order POS, antrean sepatu, QC, upah teknisi & laporan Laba Rugi langsung sinkron real-time."
                        )
                        AuthFeatureRow(
                            icon = Icons.Outlined.Security,
                            title = "Keamanan RBAC & Audit Log Permanen",
                            subtitle = "Setiap aksi diverifikasi oleh aturan keamanan server dan dicatat dalam audit log."
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthFeatureRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(AppRadius.Sm))
                .background(AppColors.PrimaryTint),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = AppColors.PrimaryHover,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = AppColors.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = AppColors.TextSecondary
            )
        }
    }
}

/**
 * Post-sign-in membership verification gate (Loading / Uninvited / Deactivated / Error).
 */
@Composable
fun MembershipGateScreen(
    state: CloudMembershipState,
    onRetry: () -> Unit,
    onSignOut: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(AppSpacing.Md),
        contentAlignment = Alignment.Center
    ) {
        ReShoesCard(
            containerColor = AppColors.SurfacePrimary,
            borderColor = AppColors.BorderDefault,
            contentPadding = PaddingValues(20.dp),
            modifier = Modifier.widthIn(max = 460.dp)
        ) {
            when (state) {
                is CloudMembershipState.Loading -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            color = AppColors.Primary,
                            trackColor = AppColors.SurfaceElevated,
                            strokeWidth = 2.5.dp
                        )
                        Text(
                            text = "Memverifikasi Akses Workshop...",
                            style = MaterialTheme.typography.titleMedium,
                            color = AppColors.TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Menghubungkan sesi Google ke database pusat ReShoes.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                is CloudMembershipState.Uninvited -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MarkEmailRead,
                            contentDescription = "Menunggu Undangan Owner",
                            tint = AppColors.Warning,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = "Akun Belum Terdaftar di Slot ReShoes",
                            style = MaterialTheme.typography.titleLarge,
                            color = AppColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Surface(
                            color = AppColors.SurfaceSecondary,
                            shape = RoundedCornerShape(AppRadius.Md),
                            border = BorderStroke(1.dp, AppColors.BorderStrong)
                        ) {
                            Text(
                                text = state.email.ifBlank { state.displayName },
                                style = MaterialTheme.typography.labelLarge,
                                color = AppColors.PrimaryHover,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                        Text(
                            text = "Aplikasi ReShoes dibatasi untuk 6 akun resmi (1 Owner, 1 Admin, 4 Teknisi). Minta Owner (${WorkshopCloudConstants.OWNER_BOOTSTRAP_EMAIL}) mengundang email Google Anda dari menu Akun & Audit, lalu tekan Cek Ulang Akses.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        PrimaryButton(
                            text = "Cek Ulang Akses",
                            icon = Icons.Outlined.Refresh,
                            onClick = onRetry,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("retry_membership_button")
                        )
                        SecondaryButton(
                            text = "Keluar & Ganti Akun Google",
                            icon = Icons.AutoMirrored.Outlined.Logout,
                            onClick = onSignOut,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("gate_sign_out_button")
                        )
                    }
                }

                is CloudMembershipState.Deactivated -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Block,
                            contentDescription = "Akun Dinonaktifkan",
                            tint = AppColors.Error,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = "Akun Dinonaktifkan oleh Owner",
                            style = MaterialTheme.typography.titleLarge,
                            color = AppColors.Error,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Akses untuk ${state.member.displayName} (${state.member.email}) telah dinonaktifkan oleh Owner. Hubungi Owner jika Anda memerlukan akses kembali.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        DestructiveButton(
                            text = "Keluar Akun Google",
                            icon = Icons.AutoMirrored.Outlined.Logout,
                            onClick = onSignOut,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("gate_sign_out_button")
                        )
                    }
                }

                is CloudMembershipState.Error -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = "Gangguan Koneksi",
                            tint = AppColors.Error,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = "Gagal Menghubungkan Database Pusat",
                            style = MaterialTheme.typography.titleMedium,
                            color = AppColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        PrimaryButton(
                            text = "Coba Lagi",
                            icon = Icons.Outlined.Refresh,
                            onClick = onRetry,
                            modifier = Modifier.fillMaxWidth()
                        )
                        SecondaryButton(
                            text = "Keluar Akun Google",
                            icon = Icons.AutoMirrored.Outlined.Logout,
                            onClick = onSignOut,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                is CloudMembershipState.Active -> Unit
            }
        }
    }
}
