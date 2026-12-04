package app.pocketkoan.ui

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Short, unambiguous timestamps for list rows. The full "2 дек. 2026, 16:41" does not fit
 * next to a title on a phone, and the year is noise for anything recent.
 *
 * Today → "16:41", this year → "2 дек., 16:41", older → "2 дек. 2025".
 */
object Dates {

    fun short(millis: Long, now: Long = System.currentTimeMillis()): String {
        val locale = Locale.getDefault()
        val date = Date(millis)
        val target = Calendar.getInstance().apply { timeInMillis = millis }
        val today = Calendar.getInstance().apply { timeInMillis = now }

        val sameDay = target.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
            target.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR)
        val sameYear = target.get(Calendar.YEAR) == today.get(Calendar.YEAR)

        val pattern = when {
            sameDay -> "HH:mm"
            sameYear -> "d MMM, HH:mm"
            else -> "d MMM yyyy"
        }
        return SimpleDateFormat(pattern, locale).format(date)
    }
}
