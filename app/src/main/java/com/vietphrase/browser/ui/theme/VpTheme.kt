package com.vietphrase.browser.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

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
