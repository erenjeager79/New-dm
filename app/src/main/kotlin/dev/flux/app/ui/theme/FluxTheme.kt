package dev.flux.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object FluxColors {
    val Background = Color(0xFF090B10)
    val Card = Color(0xFF151922)
    val CardElevated = Color(0xFF1C2230)
    val Border = Color(0xFF252C3B)
    val Primary = Color(0xFF4388FF)
    val LiveSpeed = Color(0xFF42D6A4)
    val Warning = Color(0xFFF5B041)
    val Danger = Color(0xFFFF5C6C)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
}

private val FluxDarkColorScheme = darkColorScheme(
    primary = FluxColors.Primary,
    onPrimary = Color.White,
    secondary = FluxColors.LiveSpeed,
    onSecondary = Color(0xFF062118),
    background = FluxColors.Background,
    onBackground = FluxColors.TextPrimary,
    surface = FluxColors.Card,
    onSurface = FluxColors.TextPrimary,
    surfaceVariant = FluxColors.CardElevated,
    onSurfaceVariant = FluxColors.TextSecondary,
    error = FluxColors.Danger,
    onError = Color.White,
    outline = FluxColors.Border
)

@Composable
fun FluxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FluxDarkColorScheme,
        content = content
    )
}
