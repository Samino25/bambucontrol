package com.example.bambucontrol.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Tmavá Material 3 schéma (optimalizovaná pre AMOLED displeje na Samsungu)
private val PrintControlDarkColors = darkColorScheme(
    primary = Color(0xFF00E5FF),
    onPrimary = Color(0xFF001F24),
    primaryContainer = Color(0xFF004F58),
    onPrimaryContainer = Color(0xFF97F0FF),
    secondary = Color(0xFF00E676),
    onSecondary = Color(0xFF00210E),
    secondaryContainer = Color(0xFF00522A),
    onSecondaryContainer = Color(0xFF8FFFB4),
    tertiary = Color(0xFF7C4DFF),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFF0D1117),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF161B22),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF21262D),
    onSurfaceVariant = Color(0xFF9DA7B3),
    error = Color(0xFFFF5252),
    onError = Color(0xFF3B0000),
    errorContainer = Color(0xFF5C1515),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF30363D)
)

@Composable
fun PrintControlTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = PrintControlDarkColors,
        content = content
    )
}

/**
 * Bezpečne prevedie Hex reťazec z nastavení (napr. "#00E5FF") na Compose Color.
 */
fun parseHexColor(hex: String, fallback: Color = Color(0xFF00E5FF)): Color {
    return try {
        val cleaned = hex.trim().removePrefix("#")
        val colorLong = cleaned.toLong(16)
        when (cleaned.length) {
            6 -> Color(colorLong or 0xFF000000L)
            8 -> Color(colorLong)
            else -> fallback
        }
    } catch (_: Exception) {
        fallback
    }
}
