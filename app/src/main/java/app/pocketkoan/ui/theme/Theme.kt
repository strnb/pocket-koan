package app.pocketkoan.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val Background = Color(0xFF101011)
private val Surface = Color(0xFF18181A)
private val SurfaceVariant = Color(0xFF212124)
private val Border = Color(0xFF2E2E33)
private val TextPrimary = Color(0xFFE8E8EA)
private val TextMuted = Color(0xFF9A9AA2)
private val Accent = Color(0xFFE3A566)
private val AccentInk = Color(0xFF1C1207)
private val Danger = Color(0xFFF87171)

private val PocketColors = darkColorScheme(
    primary = Accent,
    onPrimary = AccentInk,
    secondary = TextMuted,
    onSecondary = Background,
    background = Background,
    onBackground = TextPrimary,
    surface = Surface,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceVariant,
    onSurfaceVariant = TextMuted,
    outline = Border,
    outlineVariant = Border,
    error = Danger,
    onError = Background,
)

private val PocketTypography = Typography().run {
    copy(
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.Medium),
        bodyLarge = bodyLarge.copy(lineHeight = 24.sp),
    )
}

@Composable
fun PocketKoanTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PocketColors,
        typography = PocketTypography,
        content = content,
    )
}
