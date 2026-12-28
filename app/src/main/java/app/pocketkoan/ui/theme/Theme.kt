package app.pocketkoan.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val Background = Color(0xFF0A0A0A)
private val Surface = Color(0xFF1C1C1C)
private val SurfaceVariant = Color(0xFF262626)
private val Border = Color(0xFF333333)
private val TextPrimary = Color(0xFFEDEDED)
private val TextMuted = Color(0xFF9E9E9E)
private val Accent = Color(0xFFE3A566)
private val AccentInk = Color(0xFF1C1207)
private val AccentContainer = Color(0xFF3A2A16)
private val AccentOnContainer = Color(0xFFF2DCC0)
private val Danger = Color(0xFFF87171)

/**
 * Material's default `surfaceContainer*` and `surfaceDim/Bright` roles are violet-tinted,
 * which shows on every Card and menu as a purple cast. Every one of them is an exactly
 * neutral grey here: R, G and B are the same number, so no blue can leak in.
 */
private val ContainerLowest = Color(0xFF121212)
private val ContainerLow = Color(0xFF171717)
private val Container = Color(0xFF202020)
private val ContainerHigh = Color(0xFF262626)
private val ContainerHighest = Color(0xFF2B2B2B)

private val PocketColors = darkColorScheme(
    primary = Accent,
    onPrimary = AccentInk,
    primaryContainer = AccentContainer,
    onPrimaryContainer = AccentOnContainer,
    secondary = TextMuted,
    onSecondary = Background,
    secondaryContainer = ContainerHigh,
    onSecondaryContainer = TextPrimary,
    tertiary = TextMuted,
    onTertiary = Background,
    tertiaryContainer = Container,
    onTertiaryContainer = TextPrimary,
    background = Background,
    onBackground = TextPrimary,
    surface = Surface,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceVariant,
    onSurfaceVariant = TextMuted,
    surfaceContainerLowest = ContainerLowest,
    surfaceContainerLow = ContainerLow,
    surfaceContainer = Container,
    surfaceContainerHigh = ContainerHigh,
    surfaceContainerHighest = ContainerHighest,
    surfaceDim = Background,
    surfaceBright = Container,
    // No elevation tint at all: an amber or violet tint on a dark grey reads as a
    // colour cast, and this app does not need tonal elevation.
    surfaceTint = Color.Transparent,
    inverseSurface = TextPrimary,
    inverseOnSurface = Background,
    inversePrimary = AccentContainer,
    scrim = Color.Black,
    outline = Border,
    outlineVariant = Border,
    error = Danger,
    onError = Background,
)

/** Exposed so tests can check contrast without copying hex values around. */
internal fun darkPocketColors() = PocketColors

/**
 * The dark palette with pure black behind the content and near-black containers. Text,
 * accent and error colours are exactly those of [PocketColors], so contrast is unchanged.
 */
internal fun darkAmoledColors() = PocketColors.copy(
    background = Color(0xFF000000),
    surface = Color(0xFF121212),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0A0A0A),
    surfaceContainer = Color(0xFF121212),
    surfaceContainerHigh = Color(0xFF181818),
    surfaceContainerHighest = Color(0xFF202020),
    surfaceDim = Color(0xFF000000),
    surfaceBright = Color(0xFF1A1A1A),
)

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
    /** Material You colours from the wallpaper; only honoured on Android 12+. */
    dynamicColor: Boolean = false,
    /** Pure black background in the dark theme. */
    amoled: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else if (darkTheme) {
        if (amoled) darkAmoledColors() else PocketColors
    } else {
        lightPocketColors()
    }
    MaterialTheme(
        colorScheme = colors,
        typography = PocketTypography,
        content = content,
    )
}
