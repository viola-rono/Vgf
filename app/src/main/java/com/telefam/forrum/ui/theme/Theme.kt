package com.telefam.forrum.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

private val TelefamDarkColorScheme = darkColorScheme(
    primary = TelefamRed,
    onPrimary = Color.White,
    primaryContainer = TelefamRedSoftDark,
    onPrimaryContainer = Color(0xFFFFB3BC),
    secondary = TelefamRedBright,
    onSecondary = Color.White,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceMuted,
    outline = DarkOutline,
    outlineVariant = Color(0xFF23232B),
    error = StatusErrorDark,
    onError = Color(0xFF2D0505),
    surfaceContainerLowest = DarkBackground,
    surfaceContainerLow = DarkSurface,
    surfaceContainer = DarkSurfaceElevated,
    surfaceContainerHigh = DarkSurfaceVariant,
    surfaceContainerHighest = Color(0xFF2A2A34)
)

private val TelefamLightColorScheme = lightColorScheme(
    primary = TelefamRed,
    onPrimary = Color.White,
    primaryContainer = TelefamRedSoftLight,
    onPrimaryContainer = TelefamRedDeep,
    secondary = TelefamRedDark,
    onSecondary = Color.White,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceMuted,
    outline = LightOutline,
    outlineVariant = Color(0xFFECEEF3),
    error = StatusError,
    onError = Color.White,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFFF9FA),
    surfaceContainer = LightSurface,
    surfaceContainerHigh = LightSurfaceVariant,
    surfaceContainerHighest = Color(0xFFECEEF4)
)

@Composable
fun TelefamTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val useDarkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    MaterialTheme(
        colorScheme = if (useDarkTheme) TelefamDarkColorScheme else TelefamLightColorScheme,
        typography = TelefamTypography,
        shapes = TelefamShapes,
        content = content
    )
}
