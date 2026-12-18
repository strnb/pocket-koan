package app.pocketkoan.service

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RunServiceTest {

    @Test
    fun clockShowsMinutesAndSecondsUnderAnHour() {
        assertThat(notificationClock(0)).isEqualTo("0:00")
        assertThat(notificationClock(42)).isEqualTo("0:42")
        assertThat(notificationClock(59 * 60 + 59)).isEqualTo("59:59")
        assertThat(notificationClock(60)).isEqualTo("1:00")
    }

    @Test
    fun clockShowsHoursFromOneHourOn() {
        assertThat(notificationClock(3600)).isEqualTo("1:00:00")
        assertThat(notificationClock(3725)).isEqualTo("1:02:05")
        assertThat(notificationClock(10 * 3600 + 9 * 60 + 8)).isEqualTo("10:09:08")
    }

    @Test
    fun clockNeverShowsNegativeTime() {
        assertThat(notificationClock(-1)).isEqualTo("0:00")
        assertThat(notificationClock(-3600)).isEqualTo("0:00")
    }

    @Test
    fun runningTitleCombinesTheToolLabelAndTheClock() {
        val title = formatRunningTitle("run_python", 42) { name, clock -> "$name · $clock" }

        assertThat(title).isEqualTo("run_python · 0:42")
    }

    @Test
    fun runningTitlePassesTheWholeClockThrough() {
        val seen = mutableListOf<String>()
        val title = formatRunningTitle("web_search", 3725) { name, clock ->
            seen += clock
            "$name ($clock)"
        }

        assertThat(seen).containsExactly("1:02:05")
        assertThat(title).isEqualTo("web_search (1:02:05)")
    }
}
