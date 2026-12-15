package com.dsh.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val DshBg = Color(0xFF131315)
val DshSurface = Color(0xFF1C1C1F)
val DshSurfaceAlt = Color(0xFF25252A)
val DshBorder = Color(0xFF2E2E34)
val DshAccent = Color(0xFF3ECF8E)
val DshText = Color(0xFFE8E8EA)
val DshSubtext = Color(0xFF8E8E96)
val DshDanger = Color(0xFFE88D8D)
val DshWarn = Color(0xFFD9A441)

private val DshDarkColors = darkColorScheme(
    primary = DshAccent,
    onPrimary = Color(0xFF0A2418),
    background = DshBg,
    onBackground = DshText,
    surface = DshSurface,
    onSurface = DshText,
    surfaceVariant = DshSurfaceAlt,
    onSurfaceVariant = DshSubtext,
    outline = DshBorder,
    error = DshDanger,
)

@Composable
fun DshTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DshDarkColors,
        content = content,
    )
}
