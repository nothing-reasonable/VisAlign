/**
 * Theme.kt — Material 3 theming with explicit dark/light mode.
 *
 * Always uses the custom Zinc/Cyan palette defined in Color.kt.
 * Dark or light is controlled by the in-app setting, not the system.
 */
package com.example.visalign.ui.theme

import androidx.compose.material3.*
import androidx.compose.runtime.Composable

// ─────────────────────────────────────────────────────────────────────────────
// Color schemes
// ─────────────────────────────────────────────────────────────────────────────

private val DarkScheme = darkColorScheme(
    primary            = DarkPrimary,
    onPrimary          = DarkOnPrimary,
    secondary          = DarkSecondary,
    onSecondary        = DarkOnSecondary,
    background         = DarkBackground,
    onBackground       = DarkOnBackground,
    surface            = DarkSurface,
    onSurface          = DarkOnSurface,
    surfaceVariant     = DarkSurfaceVariant,
    onSurfaceVariant   = DarkOnSurfaceVariant,
    outline            = DarkOutline
)

private val LightScheme = lightColorScheme(
    primary            = LightPrimary,
    onPrimary          = LightOnPrimary,
    secondary          = LightSecondary,
    onSecondary        = LightOnSecondary,
    background         = LightBackground,
    onBackground       = LightOnBackground,
    surface            = LightSurface,
    onSurface          = LightOnSurface,
    surfaceVariant     = LightSurfaceVariant,
    onSurfaceVariant   = LightOnSurfaceVariant,
    outline            = LightOutline
)

// ─────────────────────────────────────────────────────────────────────────────
// Theme composable
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Applies the VisAlign Material 3 theme.
 *
 * @param isDarkMode  Whether to use the dark theme. Controlled by the in-app
 *                    setting — never follows the system or wallpaper colours.
 */
@Composable
fun VisAlignTheme(
    isDarkMode: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (isDarkMode) DarkScheme else LightScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography  = Typography,
        content     = content
    )
}