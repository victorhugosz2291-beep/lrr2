package com.victorhugosz.lrr.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LrrColors = darkColorScheme(
    primary = Color(0xFFB9A6FF),
    onPrimary = Color(0xFF21134E),
    secondary = Color(0xFFB7C8D8),
    background = Color(0xFF20232A),
    surface = Color(0xFF292D35),
    surfaceVariant = Color(0xFF363B45),
    onBackground = Color(0xFFF3F4F7),
    onSurface = Color(0xFFF3F4F7),
    onSurfaceVariant = Color(0xFFC1C5CE),
    outline = Color(0xFF727984),
    outlineVariant = Color(0xFF4A505B),
    error = Color(0xFFFFB4AB),
)

private val LrrShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun LrrTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) LrrColors else lightColorScheme(
            primary = Color(0xFF3659A5),
            onPrimary = Color.White,
            secondary = Color(0xFF52617B),
            background = Color(0xFFF7F8FC),
            surface = Color.White,
            surfaceVariant = Color(0xFFE7EAF2),
            onBackground = Color(0xFF171B24),
            onSurface = Color(0xFF171B24),
            onSurfaceVariant = Color(0xFF4A5363),
            error = Color(0xFFBA1A1A),
        ),
        shapes = LrrShapes,
        content = content,
    )
}
