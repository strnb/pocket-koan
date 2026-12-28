package app.pocketkoan.ui.theme

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AmoledThemeTest {

    @Test
    fun amoledIsPureBlackWithReadableTextAndUnchangedAccent() {
        val dark = darkPocketColors()
        val amoled = darkAmoledColors()

        assertThat(amoled.background).isEqualTo(Color(0xFF000000))
        assertThat(amoled.surface).isNotEqualTo(amoled.background)
        // Text and accent are the tested dark palette values, only the background changes.
        assertThat(amoled.onSurface).isEqualTo(dark.onSurface)
        assertThat(amoled.onSurfaceVariant).isEqualTo(dark.onSurfaceVariant)
        assertThat(amoled.primary).isEqualTo(dark.primary)
        assertThat(amoled.error).isEqualTo(dark.error)
    }
}
