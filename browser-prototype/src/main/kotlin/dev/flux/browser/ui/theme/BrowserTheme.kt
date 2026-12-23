package dev.flux.browser.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Matches Flux Engine's dark palette so the prototype stays visually aligned if merged into :app.
 */
object BrowserColors {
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

private val BrowserDarkColorScheme = darkColorScheme(
    primary = BrowserColors.Primary,
    onPrimary = Color.White,
    secondary = BrowserColors.LiveSpeed,
    onSecondary = Color(0xFF062118),
    background = BrowserColors.Background,
    onBackground = BrowserColors.TextPrimary,
    surface = BrowserColors.Card,
    onSurface = BrowserColors.TextPrimary,
    surfaceVariant = BrowserColors.CardElevated,
    onSurfaceVariant = BrowserColors.TextSecondary,
    error = BrowserColors.Danger,
    onError = Color.White,
    outline = BrowserColors.Border
)

@Composable
fun BrowserPrototypeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BrowserDarkColorScheme,
        content = content
    )
}
