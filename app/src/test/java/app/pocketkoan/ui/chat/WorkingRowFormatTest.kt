package app.pocketkoan.ui.chat

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class WorkingRowFormatTest {

    @Test
    fun showsMinutesAndSeconds() {
        assertThat(formatDuration(0)).isEqualTo("0:00")
        assertThat(formatDuration(9)).isEqualTo("0:09")
        assertThat(formatDuration(65)).isEqualTo("1:05")
        assertThat(formatDuration(600)).isEqualTo("10:00")
    }

    @Test
    fun addsHoursPastAnHour() {
        assertThat(formatDuration(3_600)).isEqualTo("1:00:00")
        assertThat(formatDuration(3_723)).isEqualTo("1:02:03")
    }

    @Test
    fun clampsNegativeClockSkew() {
        assertThat(formatDuration(-5)).isEqualTo("0:00")
    }
}
