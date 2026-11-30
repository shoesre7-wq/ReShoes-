package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Immutable dual-theme palette for the ReShoes Atelier design system.
 *
 * - Light Atelier ("Warm Paper & Espresso Ink"): tactile warm alabaster canvas (#F6F3EC),
 *   ivory card paper (#FFFDF9), warm stone hairlines (#E2DCD0), deep workshop ink (#131B24),
 *   and burnished brass gold (#DCA628).
 * - Dark Atelier ("Obsidian Leather & Burnished Brass"): rich obsidian canvas (#0B0E13),
 *   elevated dark slate cards (#131820), crisp rim borders (#242D3B), warm chalk ink (#F2EFE9),
 *   and luminous brass gold (#E8BA46) primary highlights.
 */
@Immutable
data class ReShoesColorPalette(
    val isDark: Boolean,
    // 1. Brand & Signature Surfaces
    val deepNavy: Color,
    val darkNavy: Color,
    val brandGold: Color,
    val softGold: Color,
    val goldContainer: Color,
    val onGold: Color,
    val onNavyPrimary: Color,
    val onNavySecondary: Color,
    val onNavyMuted: Color,
    val onNavyDivider: Color,
    val photoScrim: Color,

    // 2. Background & Surface Hierarchy
    val background: Color,
    val surfacePrimary: Color,
    val surfaceSecondary: Color,
    val surfaceElevated: Color,
    val modalBackground: Color,

    // 3. Typography Colors (WCAG 2.2 AA >= 4.5:1)
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val textDisabled: Color,
    val textInverted: Color,

    // 4. Brand & Interaction Colors
    val primary: Color,
    val primaryHover: Color,
    val primaryPressed: Color,
    val primaryTint: Color,
    val secondary: Color,
    val focusRing: Color,

    // 5. Semantic Status Colors
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val error: Color,
    val errorContainer: Color,
    val info: Color,
    val infoContainer: Color,
    val accentPurple: Color,
    val accentPurpleContainer: Color,

    // 6. Border & Divider Tokens
    val borderDefault: Color,
    val borderStrong: Color,
    val dividerSubtle: Color,

    // 7. Utility (Optical QR paper pad stays high-contrast white in both modes)
    val qrPaperLight: Color
)

val LightAtelierPalette = ReShoesColorPalette(
    isDark = false,
    // Signature Workshop Hero / Brand Dark Ink
    deepNavy = Color(0xFF101C28),
    darkNavy = Color(0xFF0A131C),
    brandGold = Color(0xFFE5B339),
    softGold = Color(0xFFC9951E),
    goldContainer = Color(0xFFFDF5DE),
    onGold = Color(0xFF111820),
    onNavyPrimary = Color(0xFFF9F7F2),
    onNavySecondary = Color(0xFFC1CBD4),
    onNavyMuted = Color(0xFF8C9AA8),
    onNavyDivider = Color(0xFF213142),
    photoScrim = Color(0xFF0A1118),

    // Warm Paper & Ivory Surfaces (eliminates sterile cool-gray template aesthetic)
    background = Color(0xFFF6F3EC),
    surfacePrimary = Color(0xFFFFFDF9),
    surfaceSecondary = Color(0xFFEFECE3),
    surfaceElevated = Color(0xFFE6E1D5),
    modalBackground = Color(0xFFFFFDF9),

    // Crisp Espresso-Charcoal Typography
    textPrimary = Color(0xFF131B24),
    textSecondary = Color(0xFF4C5764),
    textMuted = Color(0xFF6B747E),
    textDisabled = Color(0xFF9EA5AD),
    textInverted = Color(0xFFFFFDF9),

    // Interactive Brand Accents
    primary = Color(0xFF131B24),
    primaryHover = Color(0xFF1B3A57),
    primaryPressed = Color(0xFF091017),
    primaryTint = Color(0xFFECE9E0),
    secondary = Color(0xFFFFFDF9),
    focusRing = Color(0xFF131B24),

    // Refined Semantic Tones (WCAG AA >= 4.5:1)
    success = Color(0xFF167942),
    successContainer = Color(0xFFE8F6EE),
    warning = Color(0xFFB35C09),
    warningContainer = Color(0xFFFDF3E1),
    error = Color(0xFFC92A2A),
    errorContainer = Color(0xFFFCECEC),
    info = Color(0xFF0E628A),
    infoContainer = Color(0xFFEAF4F9),
    accentPurple = Color(0xFF5D39B8),
    accentPurpleContainer = Color(0xFFF2EEFC),

    // Warm Stone Hairlines
    borderDefault = Color(0xFFE2DCD0),
    borderStrong = Color(0xFFC9C1B2),
    dividerSubtle = Color(0xFFECE7DC),

    qrPaperLight = Color(0xFFFFFFFF)
)

val DarkAtelierPalette = ReShoesColorPalette(
    isDark = true,
    // Deep Obsidian Leather & Burnished Brass
    deepNavy = Color(0xFF111620),
    darkNavy = Color(0xFF090C11),
    brandGold = Color(0xFFE8BA46),
    softGold = Color(0xFFCFA234),
    goldContainer = Color(0xFF2B2312),
    onGold = Color(0xFF0B0E13),
    onNavyPrimary = Color(0xFFF2EFE9),
    onNavySecondary = Color(0xFFA6B0BE),
    onNavyMuted = Color(0xFF7B8696),
    onNavyDivider = Color(0xFF252E3C),
    photoScrim = Color(0xFF07090D),

    // Layered Obsidian Surfaces
    background = Color(0xFF0B0E13),
    surfacePrimary = Color(0xFF131820),
    surfaceSecondary = Color(0xFF19202B),
    surfaceElevated = Color(0xFF212A38),
    modalBackground = Color(0xFF161C26),

    // Warm Chalk Ink Typography (WCAG AA >= 4.5:1 on dark slate)
    textPrimary = Color(0xFFF2EFE9),
    textSecondary = Color(0xFFA6B0BE),
    textMuted = Color(0xFF838F9F),
    textDisabled = Color(0xFF4F5A69),
    textInverted = Color(0xFF0B0E13),

    // High-Contrast Burnished Gold Interactive Accents on Dark
    primary = Color(0xFFE8BA46),
    primaryHover = Color(0xFFF2CA63),
    primaryPressed = Color(0xFFD0A230),
    primaryTint = Color(0xFF292213),
    secondary = Color(0xFF1A222E),
    focusRing = Color(0xFFE8BA46),

    // Luminous Dark-Calibrated Semantic Tones
    success = Color(0xFF34D399),
    successContainer = Color(0xFF102A22),
    warning = Color(0xFFFBBF24),
    warningContainer = Color(0xFF2C220E),
    error = Color(0xFFF87171),
    errorContainer = Color(0xFF30161A),
    info = Color(0xFF60A5FA),
    infoContainer = Color(0xFF12233B),
    accentPurple = Color(0xFFA78BFA),
    accentPurpleContainer = Color(0xFF211B36),

    // Crisp Graphite Rim Hairlines
    borderDefault = Color(0xFF242D3B),
    borderStrong = Color(0xFF354255),
    dividerSubtle = Color(0xFF1C2431),

    qrPaperLight = Color(0xFFFFFFFF)
)

val LocalReShoesPalette = staticCompositionLocalOf { LightAtelierPalette }

/**
 * Dynamic theme-aware design tokens. Every screen referencing `AppColors.*` automatically
 * adapts between Light Atelier and Dark Obsidian modes via `LocalReShoesPalette`.
 */
object AppColors {
    private var activePaletteState by mutableStateOf(LightAtelierPalette)

    internal fun syncPalette(palette: ReShoesColorPalette) {
        if (activePaletteState != palette) {
            activePaletteState = palette
        }
    }

    val isDark: Boolean get() = activePaletteState.isDark

    // 1. Brand & Signature Surfaces
    val DeepNavy: Color get() = activePaletteState.deepNavy
    val DarkNavy: Color get() = activePaletteState.darkNavy
    val BrandGold: Color get() = activePaletteState.brandGold
    val SoftGold: Color get() = activePaletteState.softGold
    val GoldContainer: Color get() = activePaletteState.goldContainer
    val OnGold: Color get() = activePaletteState.onGold
    val OnNavyPrimary: Color get() = activePaletteState.onNavyPrimary
    val OnNavySecondary: Color get() = activePaletteState.onNavySecondary
    val OnNavyMuted: Color get() = activePaletteState.onNavyMuted
    val OnNavyDivider: Color get() = activePaletteState.onNavyDivider
    val PhotoScrim: Color get() = activePaletteState.photoScrim

    // 2. Background & Surface Hierarchy
    val Background: Color get() = activePaletteState.background
    val SurfacePrimary: Color get() = activePaletteState.surfacePrimary
    val SurfaceSecondary: Color get() = activePaletteState.surfaceSecondary
    val SurfaceElevated: Color get() = activePaletteState.surfaceElevated
    val ModalBackground: Color get() = activePaletteState.modalBackground

    // 3. Typography Colors
    val TextPrimary: Color get() = activePaletteState.textPrimary
    val TextSecondary: Color get() = activePaletteState.textSecondary
    val TextMuted: Color get() = activePaletteState.textMuted
    val TextDisabled: Color get() = activePaletteState.textDisabled
    val TextInverted: Color get() = activePaletteState.textInverted

    // 4. Brand & Interaction Colors
    val Primary: Color get() = activePaletteState.primary
    val PrimaryHover: Color get() = activePaletteState.primaryHover
    val PrimaryPressed: Color get() = activePaletteState.primaryPressed
    val PrimaryTint: Color get() = activePaletteState.primaryTint
    val Secondary: Color get() = activePaletteState.secondary
    val FocusRing: Color get() = activePaletteState.focusRing

    // 5. Semantic Status Colors
    val Success: Color get() = activePaletteState.success
    val SuccessContainer: Color get() = activePaletteState.successContainer
    val Warning: Color get() = activePaletteState.warning
    val WarningContainer: Color get() = activePaletteState.warningContainer
    val Error: Color get() = activePaletteState.error
    val ErrorContainer: Color get() = activePaletteState.errorContainer
    val Info: Color get() = activePaletteState.info
    val InfoContainer: Color get() = activePaletteState.infoContainer
    val AccentPurple: Color get() = activePaletteState.accentPurple
    val AccentPurpleContainer: Color get() = activePaletteState.accentPurpleContainer

    // 6. Border & Divider Tokens
    val BorderDefault: Color get() = activePaletteState.borderDefault
    val BorderStrong: Color get() = activePaletteState.borderStrong
    val DividerSubtle: Color get() = activePaletteState.dividerSubtle

    // Utility: QR high-contrast light pad for optical scanner reliability
    val QrPaperLight: Color get() = activePaletteState.qrPaperLight
}

/**
 * Strict 4dp Spacing Scale: 4, 8, 12, 16, 20, 24dp.
 */
object AppSpacing {
    val Xxs: Dp = 4.dp
    val Xs: Dp = 8.dp
    val Sm: Dp = 8.dp
    val Md: Dp = 12.dp
    val Lg: Dp = 16.dp
    val Xl: Dp = 20.dp
    val Xxl: Dp = 24.dp
}

/**
 * Refined tactile radii (12dp cards, 16dp modals, 10dp controls).
 */
object AppRadius {
    val Sm: Dp = 6.dp
    val Md: Dp = 8.dp
    val Lg: Dp = 10.dp
    val Card: Dp = 12.dp
    val Modal: Dp = 16.dp
    val Pill: Dp = 999.dp
}

object AppElevation {
    val None: Dp = 0.dp
    val Subtle: Dp = 1.dp
    val Raised: Dp = 2.dp
    val Modal: Dp = 4.dp
}

object AppIconSize {
    val Xs: Dp = 14.dp
    val Sm: Dp = 16.dp
    val Default: Dp = 18.dp
    val Nav: Dp = 20.dp
    val Lg: Dp = 22.dp
    val EmptyHero: Dp = 24.dp
}

object AppComponentSize {
    val MinTouchTarget: Dp = 48.dp
    val ButtonHeight: Dp = 44.dp
    val CompactButtonHeight: Dp = 36.dp
    val InputHeight: Dp = 48.dp
    val TopBarHeight: Dp = 52.dp
    val NavBarHeight: Dp = 60.dp
    val BorderHairline: Dp = 1.dp
    val MaxContentWidth: Dp = 960.dp
}

object AppMotion {
    const val FastMs: Int = 120
    const val StandardMs: Int = 200
    const val EmphasizedMs: Int = 260
}

object AppBreakpoints {
    val CompactSmall: Dp = 360.dp
    val CompactStandard: Dp = 390.dp
    val CompactLarge: Dp = 430.dp
    val TabletRail: Dp = 640.dp
    val DesktopWide: Dp = 1200.dp
}

object AppAccessibility {
    const val MinContrastNormalText: Float = 4.5f
    const val MinContrastLargeText: Float = 3.0f
    val MinTouchTargetDp: Dp = 48.dp
}
