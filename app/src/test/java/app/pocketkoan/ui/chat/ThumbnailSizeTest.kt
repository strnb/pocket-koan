package app.pocketkoan.ui.chat

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ThumbnailSizeTest {

    @Test
    fun largePhotoIsDownsampledEightTimes() {
        assertThat(Thumbnails.sampleSize(4000, 3000, 300)).isEqualTo(8)
    }

    @Test
    fun targetLargerThanTheHalfSizeLeavesTheImageAlone() {
        assertThat(Thumbnails.sampleSize(4000, 3000, 2048)).isEqualTo(1)
    }

    @Test
    fun nonPositiveTargetReturnsOne() {
        assertThat(Thumbnails.sampleSize(1024, 768, 0)).isEqualTo(1)
    }

    @Test
    fun imageSmallerThanTheTargetIsNotDownsampled() {
        assertThat(Thumbnails.sampleSize(100, 100, 200)).isEqualTo(1)
    }

    @Test
    fun exactlyTwiceTheTargetIsNotDownsampled() {
        assertThat(Thumbnails.sampleSize(2000, 2000, 1000)).isEqualTo(1)
        assertThat(Thumbnails.sampleSize(2001, 2001, 1000)).isEqualTo(1)
    }

    @Test
    fun squarePhotoStopsBeforeHalvingDropsBelowTheTarget() {
        assertThat(Thumbnails.sampleSize(3000, 3000, 300)).isEqualTo(8)
    }
}
