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

/** Exposed so tests can check contrast without copying hex values around. */
internal fun darkPocketColors() = PocketColors

/**
 * Material defaults read too small on a phone held at arm's length, especially the muted
 * secondary text. Every step is one size up with more line height.
 */
private val PocketTypography = Typography().run {
    copy(
        headlineMedium = headlineMedium.copy(fontSize = 29.sp, lineHeight = 36.sp),
        headlineSmall = headlineSmall.copy(fontSize = 25.sp, lineHeight = 32.sp),
        titleLarge = titleLarge.copy(
            fontSize = 23.sp,
            lineHeight = 30.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.sp,
        ),
        titleMedium = titleMedium.copy(
            fontSize = 17.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.SemiBold,
        ),
        titleSmall = titleSmall.copy(
            fontSize = 15.sp,
            lineHeight = 21.sp,
            fontWeight = FontWeight.Medium,
        ),
        bodyLarge = bodyLarge.copy(fontSize = 17.sp, lineHeight = 26.sp),
        bodyMedium = bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp),
        bodySmall = bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
        labelLarge = labelLarge.copy(
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Medium,
        ),
        labelMedium = labelMedium.copy(
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
        ),
        labelSmall = labelSmall.copy(
            fontSize = 12.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.Medium,
        ),
    )
}

@Composable
fun PocketKoanTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) PocketColors else lightPocketColors(),
        typography = PocketTypography,
        content = content,
    )
}
