package com.cauc.campus.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

enum class ThemePalette { DYNAMIC, BRAND, TEAL, PURPLE, ROSE, CYAN, BLUE, GREEN, RED, PINK, AMBER }
enum class ThemeMode { SYSTEM, LIGHT, DARK }

fun defaultThemePalette() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ThemePalette.DYNAMIC else ThemePalette.PURPLE

@Composable
internal fun paletteColorScheme(palette: ThemePalette, dark: Boolean): ColorScheme {
    if (palette == ThemePalette.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val context = LocalContext.current
        return if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    return presetColorScheme(palette, dark)
}

@Composable
fun CampusTheme(
    palette: ThemePalette = defaultThemePalette(),
    mode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    MaterialTheme(colorScheme = paletteColorScheme(palette, dark), content = content)
}
