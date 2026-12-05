package app.pocketkoan.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import kotlin.math.pow

private val LightBackground = Color(0xFFFAFAF9)
private val LightSurface = Color(0xFFFFFFFF)
private val LightSurfaceVariant = Color(0xFFF1F1EF)
private val LightBorder = Color(0xFFE2E2DF)
private val LightTextPrimary = Color(0xFF1A1A1B)
private val LightTextMuted = Color(0xFF6B6B72)
private val LightAccent = Color(0xFFA6631F)
private val LightAccentInk = Color(0xFFFFFFFF)
private val LightDanger = Color(0xFFB3261E)

/**
 * Material colour scheme for the light theme: warm off-white surfaces with a deep amber
 * accent, mirroring the role structure of the dark scheme.
 */
fun lightPocketColors(): ColorScheme = lightColorScheme(
    primary = LightAccent,
    onPrimary = LightAccentInk,
    secondary = LightTextMuted,
    onSecondary = LightBackground,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextMuted,
    outline = LightBorder,
    outlineVariant = LightBorder,
    error = LightDanger,
    onError = LightAccentInk,
)

/**
 * WCAG 2.1 relative luminance and contrast ratio for palette tests.
 */
internal object Contrast {

    /**
     * Returns the WCAG 2.1 contrast ratio between two opaque 0xAARRGGBB colours.
     */
    fun ratio(foreground: Long, background: Long): Double {
        val first = luminance(foreground)
        val second = luminance(background)
        return (maxOf(first, second) + 0.05) / (minOf(first, second) + 0.05)
    }

    private fun luminance(color: Long): Double {
        val rgb = color and 0xFFFFFFFFL
        return 0.2126 * channel((rgb shr 16) and 0xFF) +
            0.7152 * channel((rgb shr 8) and 0xFF) +
            0.0722 * channel(rgb and 0xFF)
    }

    private fun channel(value: Long): Double {
        val c = value / 255.0
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }
}
