package app.pocketkoan.agent

import app.pocketkoan.service.formatRunningTitle
import app.pocketkoan.service.notificationClock
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RunNotificationTextTest {

    /** Same shape as the notif_running resource: "%1$s · %2$s". */
    private fun title(label: String, seconds: Long): String =
        formatRunningTitle(label, seconds) { name, clock -> "$name · $clock" }

    @Test
    fun showsToolAndClock() {
        assertThat(title("Run Python", 42)).isEqualTo("Run Python · 0:42")
        assertThat(title("Files", 0)).isEqualTo("Files · 0:00")
    }

    @Test
    fun showsFiftyNineSecondsAsZeroFiftyNine() {
        assertThat(title("Python", 59)).isEqualTo("Python · 0:59")
    }

    @Test
    fun showsSixtyOneSecondsAsOneOhOne() {
        assertThat(title("Python", 61)).isEqualTo("Python · 1:01")
    }

    @Test
    fun addsHoursPastAnHour() {
        assertThat(notificationClock(3_723)).isEqualTo("1:02:03")
        assertThat(notificationClock(-5)).isEqualTo("0:00")
    }
}
