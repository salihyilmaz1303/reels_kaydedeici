package com.salih.reelskutusu.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Coral = Color(0xFFE8364F)
val Electric = Color(0xFF2B59FF)

private val Light = lightColorScheme(
    primary = Coral, onPrimary = Color.White,
    primaryContainer = Color(0xFFFFD9DE), onPrimaryContainer = Color(0xFF410010),
    secondary = Electric, onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE1FF), onSecondaryContainer = Color(0xFF00105C),
    background = Color(0xFFFFF7F2), onBackground = Color(0xFF221A1B),
    surface = Color(0xFFFFF7F2), onSurface = Color(0xFF221A1B),
    surfaceVariant = Color(0xFFF4E4E2), onSurfaceVariant = Color(0xFF5A4446),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFFF6B7D), onPrimary = Color(0xFF4A0013),
    primaryContainer = Color(0xFF8E1328), onPrimaryContainer = Color(0xFFFFD9DE),
    secondary = Color(0xFF8FA6FF), onSecondary = Color(0xFF001A8A),
    secondaryContainer = Color(0xFF2440C4), onSecondaryContainer = Color(0xFFDCE1FF),
    background = Color(0xFF1A1014), onBackground = Color(0xFFF1DEDF),
    surface = Color(0xFF1A1014), onSurface = Color(0xFFF1DEDF),
    surfaceVariant = Color(0xFF3A2A2D), onSurfaceVariant = Color(0xFFDDC0C2),
)

@Composable
fun ReelsTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
