package com.yazan.jetoverlay.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Brand.Indigo,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E7FF),
    onPrimaryContainer = Color(0xFF1E1B4B),
    secondary = Brand.Sky,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0C4A6E),
    tertiary = Brand.Pink,
    tertiaryContainer = Color(0xFFFCE7F3),
    onTertiaryContainer = Color(0xFF831843),
    background = Color(0xFFF6F7FB),
    onBackground = Color(0xFF14142B),
    surface = Color(0xFFF6F7FB),
    onSurface = Color(0xFF14142B),
    surfaceVariant = Color(0xFFE7E9F2),
    onSurfaceVariant = Color(0xFF545871),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFF0F1F8),
    surfaceContainerHigh = Color(0xFFEAEBF4),
    surfaceContainerHighest = Color(0xFFE4E5EF),
    outlineVariant = Color(0xFFDADCE8),
)

private val Dark = darkColorScheme(
    primary = Brand.IndigoLight,
    onPrimary = Color(0xFF1E1B4B),
    primaryContainer = Color(0xFF3730A3),
    onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = Color(0xFF7DD3FC),
    onSecondary = Color(0xFF0C4A6E),
    secondaryContainer = Color(0xFF075985),
    onSecondaryContainer = Color(0xFFE0F2FE),
    tertiary = Color(0xFFF9A8D4),
    tertiaryContainer = Color(0xFF9D174D),
    onTertiaryContainer = Color(0xFFFCE7F3),
    background = Color(0xFF0E0E1A),
    onBackground = Color(0xFFE8E8F2),
    surface = Color(0xFF0E0E1A),
    onSurface = Color(0xFFE8E8F2),
    surfaceVariant = Color(0xFF2A2B3D),
    onSurfaceVariant = Color(0xFFB4B6CC),
    surfaceContainerLowest = Color(0xFF0A0A14),
    surfaceContainerLow = Color(0xFF17172A),
    surfaceContainer = Color(0xFF1C1C30),
    surfaceContainerHigh = Color(0xFF232338),
    surfaceContainerHighest = Color(0xFF2B2B42),
    outlineVariant = Color(0xFF34354A),
)

@Composable
fun JetoverlayTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (darkTheme) Dark else Light, content = content)
}
