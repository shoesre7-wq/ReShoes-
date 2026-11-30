package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private fun ReShoesColorPalette.toMaterialColorScheme(): ColorScheme =
    if (isDark) {
        darkColorScheme(
            primary = primary,
            onPrimary = textInverted,
            primaryContainer = primaryTint,
            onPrimaryContainer = primaryHover,
            secondary = brandGold,
            onSecondary = onGold,
            secondaryContainer = goldContainer,
            onSecondaryContainer = brandGold,
            tertiary = info,
            onTertiary = textInverted,
            tertiaryContainer = infoContainer,
            onTertiaryContainer = info,
            background = background,
            onBackground = textPrimary,
            surface = surfacePrimary,
            onSurface = textPrimary,
            surfaceVariant = surfaceSecondary,
            onSurfaceVariant = textSecondary,
            surfaceContainerLowest = background,
            surfaceContainerLow = surfacePrimary,
            surfaceContainer = surfaceSecondary,
            surfaceContainerHigh = surfaceElevated,
            surfaceContainerHighest = modalBackground,
            outline = borderStrong,
            outlineVariant = borderDefault,
            error = error,
            onError = textInverted,
            errorContainer = errorContainer,
            onErrorContainer = error
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = textInverted,
            primaryContainer = primaryTint,
            onPrimaryContainer = textPrimary,
            secondary = brandGold,
            onSecondary = onGold,
            secondaryContainer = goldContainer,
            onSecondaryContainer = textPrimary,
            tertiary = info,
            onTertiary = textInverted,
            tertiaryContainer = infoContainer,
            onTertiaryContainer = info,
            background = background,
            onBackground = textPrimary,
            surface = surfacePrimary,
            onSurface = textPrimary,
            surfaceVariant = surfaceSecondary,
            onSurfaceVariant = textSecondary,
            surfaceContainerLowest = surfacePrimary,
            surfaceContainerLow = surfacePrimary,
            surfaceContainer = surfaceSecondary,
            surfaceContainerHigh = surfaceElevated,
            surfaceContainerHighest = modalBackground,
            outline = borderStrong,
            outlineVariant = borderDefault,
            error = error,
            onError = textInverted,
            errorContainer = errorContainer,
            onErrorContainer = error
        )
    }

private val ReShoesShapes = Shapes(
    extraSmall = RoundedCornerShape(AppRadius.Sm),
    small = RoundedCornerShape(AppRadius.Md),
    medium = RoundedCornerShape(AppRadius.Card),
    large = RoundedCornerShape(AppRadius.Modal),
    extraLarge = RoundedCornerShape(AppSpacing.Lg)
)

@Composable
fun ReShoesTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    themeController: ThemeController = ThemeController(isDark = darkTheme),
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) DarkAtelierPalette else LightAtelierPalette
    AppColors.syncPalette(palette)
    val colorScheme = palette.toMaterialColorScheme()

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(
        LocalReShoesPalette provides palette,
        LocalThemeController provides themeController
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = ReShoesShapes,
            content = content
        )
    }
}
