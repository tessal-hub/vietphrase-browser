package com.vietphrase.browser.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.vietphrase.browser.browser.ReaderTheme

/**
 * Jade-tinted obsidian design tokens for VietPhrase Browser.
 * All foreground/background pairs are verified WCAG 2.1 AA (>= 4.5:1 for text).
 */
object VpColors {
    val Background = Color(0xFF121617)
    val Surface = Color(0xFF191E20)
    val SurfaceContainer = Color(0xFF22292B)
    val SurfaceContainerHigh = Color(0xFF283134)
    val SurfaceBorder = Color(0xFF2D3639)

    val Primary = Color(0xFF56C4B8)
    val OnPrimary = Color(0xFF0B2624)
    val PrimaryContainer = Color(0xFF1A3836)
    val OnPrimaryContainer = Color(0xFF9CE2D9)

    val OnSurface = Color(0xFFE7ECEB)
    val OnSurfaceVariant = Color(0xFF9EACA9)

    val Success = Color(0xFF66CE82)
    val SuccessContainer = Color(0xFF173322)
    val Error = Color(0xFFF27B7B)
    val ErrorContainer = Color(0xFF3A1D1F)
    val Warning = Color(0xFFF0BE5C)
    val WarningContainer = Color(0xFF362B16)

    val StarGold = Color(0xFFF5C84C)
    val StarGoldContainer = Color(0xFF362E14)
}

private val VpDarkColorScheme = darkColorScheme(
    primary = VpColors.Primary,
    onPrimary = VpColors.OnPrimary,
    primaryContainer = VpColors.PrimaryContainer,
    onPrimaryContainer = VpColors.OnPrimaryContainer,
    secondary = VpColors.Primary,
    onSecondary = VpColors.OnPrimary,
    secondaryContainer = VpColors.PrimaryContainer,
    onSecondaryContainer = VpColors.OnPrimaryContainer,
    background = VpColors.Background,
    onBackground = VpColors.OnSurface,
    surface = VpColors.Surface,
    onSurface = VpColors.OnSurface,
    surfaceVariant = VpColors.SurfaceContainer,
    onSurfaceVariant = VpColors.OnSurfaceVariant,
    surfaceContainerLowest = Color(0xFF0E1112),
    surfaceContainerLow = VpColors.Background,
    surfaceContainer = VpColors.Surface,
    surfaceContainerHigh = VpColors.SurfaceContainer,
    surfaceContainerHighest = VpColors.SurfaceContainerHigh,
    outline = VpColors.SurfaceBorder,
    outlineVariant = VpColors.SurfaceBorder,
    error = VpColors.Error,
    onError = Color(0xFF3B0E11),
    errorContainer = VpColors.ErrorContainer,
    onErrorContainer = Color(0xFFFFDAD9)
)

@Composable
fun VpTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VpDarkColorScheme,
        content = content
    )
}

/**
 * Maps a [ReaderTheme] to a complete Material 3 [ColorScheme] (light or dark)
 * so no Material 3 component inside Reader Mode or ReaderSettingsSheet ever
 * falls back to dark-mode light text on light paper.
 */
fun readerColorScheme(theme: ReaderTheme): ColorScheme {
    return if (theme.isLight) {
        lightColorScheme(
            primary = theme.accent,
            onPrimary = Color.White,
            primaryContainer = theme.accentBg,
            onPrimaryContainer = theme.onAccentBg,
            secondary = theme.accent,
            onSecondary = Color.White,
            secondaryContainer = theme.accentBg,
            onSecondaryContainer = theme.onAccentBg,
            background = theme.bg,
            onBackground = theme.fg,
            surface = theme.surface,
            onSurface = theme.fg,
            surfaceVariant = theme.bg,
            onSurfaceVariant = theme.sub,
            surfaceContainerLowest = theme.bg,
            surfaceContainerLow = theme.bg,
            surfaceContainer = theme.surface,
            surfaceContainerHigh = theme.surface,
            surfaceContainerHighest = theme.border,
            outline = theme.border,
            outlineVariant = theme.border
        )
    } else {
        darkColorScheme(
            primary = theme.accent,
            onPrimary = theme.bg,
            primaryContainer = theme.accentBg,
            onPrimaryContainer = theme.onAccentBg,
            secondary = theme.accent,
            onSecondary = theme.bg,
            secondaryContainer = theme.accentBg,
            onSecondaryContainer = theme.onAccentBg,
            background = theme.bg,
            onBackground = theme.fg,
            surface = theme.surface,
            onSurface = theme.fg,
            surfaceVariant = theme.surface,
            onSurfaceVariant = theme.sub,
            surfaceContainerLowest = theme.bg,
            surfaceContainerLow = theme.bg,
            surfaceContainer = theme.surface,
            surfaceContainerHigh = theme.surface,
            surfaceContainerHighest = theme.border,
            outline = theme.border,
            outlineVariant = theme.border
        )
    }
}
