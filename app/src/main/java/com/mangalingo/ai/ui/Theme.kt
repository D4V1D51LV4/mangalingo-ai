package com.mangalingo.ai.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.mangalingo.ai.storage.ThemeChoice

val Brand = Color(0xFFFF5C7A)
val BrandDark = Color(0xFFD93A5B)

private val Dark = darkColorScheme(
    primary = Brand,
    onPrimary = Color(0xFF1A0008),
    primaryContainer = Color(0xFF4A1524),
    onPrimaryContainer = Color(0xFFFFD9DF),
    secondary = Color(0xFF8AB4FF),
    background = Color(0xFF101014),
    onBackground = Color(0xFFECE9F1),
    surface = Color(0xFF16161C),
    onSurface = Color(0xFFECE9F1),
    surfaceVariant = Color(0xFF24232D),
    onSurfaceVariant = Color(0xFFC9C5D2),
    surfaceContainer = Color(0xFF1C1B24),
    surfaceContainerHigh = Color(0xFF24232D),
    outline = Color(0xFF6E6A7A),
    error = Color(0xFFFF6B6B),
)

private val Light = lightColorScheme(
    primary = BrandDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFD9DF),
    onPrimaryContainer = Color(0xFF3F0014),
    secondary = Color(0xFF3B6BD6),
    background = Color(0xFFFAF8FC),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFEDE8F0),
    surfaceContainer = Color(0xFFF3EFF6),
    surfaceContainerHigh = Color(0xFFEBE6EF),
)

@Composable
fun MangaLingoTheme(choice: ThemeChoice, content: @Composable () -> Unit) {
    val dark = when (choice) {
        ThemeChoice.DARK -> true
        ThemeChoice.LIGHT -> false
        ThemeChoice.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
}
