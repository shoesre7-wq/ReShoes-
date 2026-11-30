package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

// Backward-compatible theme-aware aliases backed by AppColors
val ReShoesDeepNavy: Color @Composable @ReadOnlyComposable get() = AppColors.DeepNavy
val ReShoesDarkNavy: Color @Composable @ReadOnlyComposable get() = AppColors.DarkNavy
val ReShoesBrandGold: Color @Composable @ReadOnlyComposable get() = AppColors.BrandGold
val ReShoesSoftGold: Color @Composable @ReadOnlyComposable get() = AppColors.SoftGold

val DarkAppBackground: Color @Composable @ReadOnlyComposable get() = AppColors.Background
val DarkSurfacePrimary: Color @Composable @ReadOnlyComposable get() = AppColors.SurfacePrimary
val DarkSurfaceSecondary: Color @Composable @ReadOnlyComposable get() = AppColors.SurfaceSecondary
val DarkSurfaceElevated: Color @Composable @ReadOnlyComposable get() = AppColors.SurfaceElevated
val DarkModalBackground: Color @Composable @ReadOnlyComposable get() = AppColors.ModalBackground

val DarkTextPrimary: Color @Composable @ReadOnlyComposable get() = AppColors.TextPrimary
val DarkTextSecondary: Color @Composable @ReadOnlyComposable get() = AppColors.TextSecondary
val DarkTextMuted: Color @Composable @ReadOnlyComposable get() = AppColors.TextMuted
val DarkTextDisabled: Color @Composable @ReadOnlyComposable get() = AppColors.TextDisabled
val DarkTextInverted: Color @Composable @ReadOnlyComposable get() = AppColors.TextInverted

val BrandPrimary: Color @Composable @ReadOnlyComposable get() = AppColors.Primary
val BrandPrimaryHover: Color @Composable @ReadOnlyComposable get() = AppColors.PrimaryHover
val BrandPrimaryPressed: Color @Composable @ReadOnlyComposable get() = AppColors.PrimaryPressed
val BrandPrimaryTint: Color @Composable @ReadOnlyComposable get() = AppColors.PrimaryTint
val BrandSecondary: Color @Composable @ReadOnlyComposable get() = AppColors.Secondary
val BrandFocusRing: Color @Composable @ReadOnlyComposable get() = AppColors.FocusRing

val BorderDefault: Color @Composable @ReadOnlyComposable get() = AppColors.BorderDefault
val BorderStrong: Color @Composable @ReadOnlyComposable get() = AppColors.BorderStrong
val DividerSubtle: Color @Composable @ReadOnlyComposable get() = AppColors.DividerSubtle

val StatusSuccess: Color @Composable @ReadOnlyComposable get() = AppColors.Success
val StatusSuccessBg: Color @Composable @ReadOnlyComposable get() = AppColors.SuccessContainer
val StatusWarning: Color @Composable @ReadOnlyComposable get() = AppColors.Warning
val StatusWarningBg: Color @Composable @ReadOnlyComposable get() = AppColors.WarningContainer
val StatusError: Color @Composable @ReadOnlyComposable get() = AppColors.Error
val StatusErrorBg: Color @Composable @ReadOnlyComposable get() = AppColors.ErrorContainer
val StatusInfo: Color @Composable @ReadOnlyComposable get() = AppColors.Info
val StatusInfoBg: Color @Composable @ReadOnlyComposable get() = AppColors.InfoContainer
val StatusPurple: Color @Composable @ReadOnlyComposable get() = AppColors.AccentPurple
val StatusPurpleBg: Color @Composable @ReadOnlyComposable get() = AppColors.AccentPurpleContainer
