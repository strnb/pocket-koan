package app.pocketkoan.files

import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class ImageEditorTest {

    @Test
    fun rotatedSizeSwapsAxesForQuarterTurns() {
        assertThat(CropGeometry.rotatedSize(1200, 800, 0)).isEqualTo(IntSize(1200, 800))
        assertThat(CropGeometry.rotatedSize(1200, 800, 90)).isEqualTo(IntSize(800, 1200))
        assertThat(CropGeometry.rotatedSize(1200, 800, 180)).isEqualTo(IntSize(1200, 800))
        assertThat(CropGeometry.rotatedSize(1200, 800, 270)).isEqualTo(IntSize(800, 1200))
    }

    @Test
    fun fullTurnIsIdempotent() {
        assertThat(CropGeometry.normalizeRotation(360)).isEqualTo(0)
        assertThat(CropGeometry.normalizeRotation(720)).isEqualTo(0)
        assertThat(CropGeometry.rotatedSize(1200, 800, 360))
            .isEqualTo(CropGeometry.rotatedSize(1200, 800, 0))
        assertThat(CropGeometry.rotatedSize(1200, 800, -90)).isEqualTo(IntSize(800, 1200))
    }

    @Test
    fun clampKeepsARectInsideTheBounds() {
        val crop = BoxF(10f, 20f, 110f, 220f)
        val clamped = CropGeometry.clamp(crop, 1000, 800)
        assertThat(clamped).isEqualTo(crop)
    }

    @Test
    fun clampPullsAnOutsideRectInsideWithoutChangingItsSize() {
        val topLeft = CropGeometry.clamp(BoxF(-100f, -50f, -20f, 10f), 500, 400)
        assertThat(topLeft).isEqualTo(BoxF(0f, 0f, 80f, 60f))

        val bottomRight = CropGeometry.clamp(BoxF(450f, 380f, 550f, 480f), 500, 400)
        assertThat(bottomRight).isEqualTo(BoxF(400f, 300f, 500f, 400f))
    }

    @Test
    fun clampNeverReturnsAnEmptyRect() {
        val empty = CropGeometry.clamp(BoxF(10f, 10f, 10f, 10f), 500, 400)
        assertThat(empty).isEqualTo(BoxF(0f, 0f, 500f, 400f))

        val oversized = CropGeometry.clamp(BoxF(-10f, -10f, 2000f, 2000f), 500, 400)
        assertThat(oversized).isEqualTo(BoxF(0f, 0f, 500f, 400f))
        assertThat(oversized.width).isGreaterThan(0f)
        assertThat(oversized.height).isGreaterThan(0f)
    }

    @Test
    fun aspectRectFitsThePresetInPortraitAndLandscape() {
        for (aspect in listOf(1f, 16f / 9f, 4f / 3f)) {
            assertAspect(aspect, 1200, 800)
            assertAspect(aspect, 800, 1200)
        }
    }

    @Test
    fun aspectRectWithoutAPresetIsTheWholeImage() {
        assertThat(CropGeometry.aspectRect(null, 700, 500)).isEqualTo(BoxF(0f, 0f, 700f, 500f))
        assertThat(CropGeometry.aspectRect(0f, 700, 500)).isEqualTo(BoxF(0f, 0f, 700f, 500f))
    }

    private fun assertAspect(aspect: Float, width: Int, height: Int) {
        val rect = CropGeometry.aspectRect(aspect, width, height)
        val label = "$aspect in ${width}x$height"
        assertWithMessage(label).that(rect.left).isAtLeast(0f)
        assertWithMessage(label).that(rect.top).isAtLeast(0f)
        assertWithMessage(label).that(rect.right).isAtMost(width.toFloat())
        assertWithMessage(label).that(rect.bottom).isAtMost(height.toFloat())
        assertWithMessage(label).that(rect.width).isGreaterThan(0f)
        assertWithMessage(label).that(rect.height).isGreaterThan(0f)
        assertWithMessage(label).that(rect.width / rect.height).isWithin(0.001f).of(aspect)
    }
}
