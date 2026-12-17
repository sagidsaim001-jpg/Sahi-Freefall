package com.sajid.freefall.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Night = Color(0xFF05080F)
val Panel = Color(0xFF0E1526)
val Cyan = Color(0xFF22D3EE)
val Electric = Color(0xFF3B82F6)
val Violet = Color(0xFF8B5CF6)
val Amber = Color(0xFFFBBF24)
val Danger = Color(0xFFF43F5E)
val Mint = Color(0xFF34D399)
val Muted = Color(0xFF8A9BBE)

/** The assistant is designed dark, so it uses the same palette in both system modes. */
@Composable
fun JarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Cyan, onPrimary = Night, secondary = Electric, tertiary = Violet,
            background = Night, onBackground = Color(0xFFE6EDFB),
            surface = Panel, onSurface = Color(0xFFE6EDFB), onSurfaceVariant = Muted,
            surfaceVariant = Color(0xFF16213A), error = Danger, outline = Color(0xFF2A3A5E),
        ),
        content = content,
    )
}
