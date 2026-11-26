package com.nomedia.gallery.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = Color(0xFFE8E8E8),
    onPrimary = Color(0xFF111111),
    background = Color(0xFF0B0B0C),
    onBackground = Color(0xFFF2F2F2),
    surface = Color(0xFF161618),
    onSurface = Color(0xFFF2F2F2),
    surfaceVariant = Color(0xFF222226),
    onSurfaceVariant = Color(0xFFB8B8BE),
)

@Composable
fun NomediaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        content = content,
    )
}
