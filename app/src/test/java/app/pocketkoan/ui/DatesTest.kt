package app.pocketkoan.ui

import com.google.common.truth.Truth.assertThat
import java.util.Calendar
import java.util.Locale
import org.junit.Test

class DatesTest {

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance().apply {
            set(year, month - 1, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private val now = at(2026, 12, 4, 18, 30)

    @Test
    fun todayShowsOnlyTheTime() {
        val result = Dates.short(at(2026, 12, 4, 9, 5), now)

        assertThat(result).isEqualTo("09:05")
    }

    @Test
    fun thisYearShowsDayMonthAndTime() {
        val result = Dates.short(at(2026, 12, 2, 16, 41), now)

        // Locale-dependent month name; the shape is what matters.
        assertThat(result).contains("16:41")
        assertThat(result).doesNotContain("2026")
        assertThat(result).contains("2")
    }

    @Test
    fun olderShowsTheYearAndNoTime() {
        val result = Dates.short(at(2025, 11, 30, 16, 41), now)

        assertThat(result).contains("2025")
        assertThat(result).doesNotContain(":")
    }

    @Test
    fun isShortEnoughForARow() {
        // "2 дек., 16:41" in Russian is the longest recent form.
        val result = Dates.short(at(2026, 12, 2, 16, 41), now)
        assertThat(result.length).isAtMost(16)
    }

    @Test
    fun usesTheDefaultLocale() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ru-RU"))
            val russian = Dates.short(at(2026, 12, 2, 16, 41), now)

            Locale.setDefault(Locale.forLanguageTag("en-US"))
            val english = Dates.short(at(2026, 12, 2, 16, 41), now)

            assertThat(russian).isNotEqualTo(english)
        } finally {
            Locale.setDefault(previous)
        }
    }
}
