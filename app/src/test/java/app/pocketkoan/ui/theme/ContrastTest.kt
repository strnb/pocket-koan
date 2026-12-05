package app.pocketkoan.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class ContrastTest {

    @Test
    fun lightTextMeetsAaContrast() {
        val scheme = lightPocketColors()
        assertContrast(
            "light onBackground/background",
            scheme.onBackground.argb(),
            scheme.background.argb(),
            4.5,
        )
        assertContrast(
            "light onSurface/surface",
            scheme.onSurface.argb(),
            scheme.surface.argb(),
            4.5,
        )
        assertContrast(
            "light onSurfaceVariant/surface",
            scheme.onSurfaceVariant.argb(),
            scheme.surface.argb(),
            4.5,
        )
        assertContrast(
            "light onSurfaceVariant/surfaceVariant",
            scheme.onSurfaceVariant.argb(),
            scheme.surfaceVariant.argb(),
            4.5,
        )
    }

    @Test
    fun lightAccentMeetsContrast() {
        val scheme = lightPocketColors()
        assertContrast(
            "light primary/background",
            scheme.primary.argb(),
            scheme.background.argb(),
            3.0,
        )
        assertContrast(
            "light onPrimary/primary",
            scheme.onPrimary.argb(),
            scheme.primary.argb(),
            4.5,
        )
        assertContrast(
            "light onError/error",
            scheme.onError.argb(),
            scheme.error.argb(),
            4.5,
        )
        assertContrast(
            "light error/background",
            scheme.error.argb(),
            scheme.background.argb(),
            3.0,
        )
    }

    @Test
    fun darkTextMeetsAaContrast() {
        assertContrast("dark onBackground/background", 0xFFE8E8EAL, 0xFF101011L, 4.5)
        assertContrast("dark onSurface/surface", 0xFFE8E8EAL, 0xFF18181AL, 4.5)
        assertContrast("dark onSurfaceVariant/surface", 0xFF9A9AA2L, 0xFF18181AL, 4.5)
        assertContrast(
            "dark onSurfaceVariant/surfaceVariant",
            0xFF9A9AA2L,
            0xFF212124L,
            4.5,
        )
    }

    @Test
    fun darkAccentMeetsContrast() {
        assertContrast("dark primary/background", 0xFFE3A566L, 0xFF101011L, 3.0)
        assertContrast("dark onPrimary/primary", 0xFF1C1207L, 0xFFE3A566L, 4.5)
        assertContrast("dark onError/error", 0xFF101011L, 0xFFF87171L, 4.5)
        assertContrast("dark error/background", 0xFFF87171L, 0xFF101011L, 3.0)
    }

    @Test
    fun contrastRatioSanity() {
        assertThat(Contrast.ratio(0xFF123456L, 0xFF123456L)).isWithin(0.01).of(1.0)
        assertThat(Contrast.ratio(0xFFFFFFFFL, 0xFF000000L)).isWithin(0.01).of(21.0)
    }

    private fun assertContrast(
        label: String,
        foreground: Long,
        background: Long,
        minimum: Double,
    ) {
        assertWithMessage(label)
            .that(Contrast.ratio(foreground, background))
            .isAtLeast(minimum)
    }

    private fun Color.argb(): Long = toArgb().toLong() and 0xFFFFFFFFL
}
