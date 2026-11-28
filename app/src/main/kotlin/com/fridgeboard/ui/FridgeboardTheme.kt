package com.fridgeboard.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val FridgeboardColors = lightColorScheme(
    primary = Color(0xFF315C4C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5E8DB),
    onPrimaryContainer = Color(0xFF183C2E),
    secondary = Color(0xFF526558),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE5EBE5),
    onSecondaryContainer = Color(0xFF303D34),
    tertiary = Color(0xFF805441),
    background = Color(0xFFFAF8F3),
    onBackground = Color(0xFF242824),
    surface = Color(0xFFFAF8F3),
    onSurface = Color(0xFF242824),
    surfaceVariant = Color(0xFFE5EBE5),
    onSurfaceVariant = Color(0xFF526057),
    surfaceContainer = Color(0xFFF0F2EA),
    surfaceContainerHigh = Color(0xFFE9EDE4),
    outline = Color(0xFF737F74),
    outlineVariant = Color(0xFFCDD5CB),
)

@Composable
fun FridgeboardTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = FridgeboardColors, content = content)
}
