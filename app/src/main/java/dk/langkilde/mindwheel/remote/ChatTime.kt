package dk.langkilde.mindwheel.remote

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * When a message was written, in words that read at a glance: "14:32" today, "Yesterday 14:32", "Mon 14:32" within the
 * last week, "12 Dec 14:32" before that (with the year when it isn't this year). The clock follows the phone's 24-hour
 * setting, the names its language.
 */
class ChatTime(
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val locale: Locale = Locale.getDefault(),
    private val is24Hour: Boolean = true,
) {
    private val clock = DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a", locale)

    fun label(at: Long, now: Long = System.currentTimeMillis()): String {
        val time = Instant.ofEpochMilli(at).atZone(zone)
        val day = time.toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val hm = clock.format(time)
        val ago = ChronoUnit.DAYS.between(day, today)
        return when {
            ago <= 0L -> hm
            ago == 1L -> "Yesterday $hm"
            ago < 7L -> "${day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale).trimEnd('.')} $hm"
            day.year == today.year -> "${day.dayOfMonth} ${month(day)} $hm"
            else -> "${day.dayOfMonth} ${month(day)} ${day.year} $hm"
        }
    }

    /** The heading over the messages of one day: "Today", "Yesterday", "Monday 15 December", with the year when not this year. */
    fun dayTitle(at: Long, now: Long = System.currentTimeMillis()): String {
        val day = dayOf(at)
        val today = dayOf(now)
        val ago = ChronoUnit.DAYS.between(day, today)
        val weekday = day.dayOfWeek.getDisplayName(TextStyle.FULL, locale).replaceFirstChar { it.titlecase(locale) }
        val month = day.month.getDisplayName(TextStyle.FULL, locale)
        return when {
            ago <= 0L -> "Today"
            ago == 1L -> "Yesterday"
            day.year == today.year -> "$weekday ${day.dayOfMonth} $month"
            else -> "$weekday ${day.dayOfMonth} $month ${day.year}"
        }
    }

    fun dayOf(at: Long): LocalDate = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()

    /**
     * Where a day heading goes among messages written at [times] (null: not known, which neither starts a day nor
     * ends one): before the first message with a time, and before each one written on another day than the one before.
     */
    fun dayBreaks(times: List<Long?>): Set<Int> {
        val out = mutableSetOf<Int>()
        var last: LocalDate? = null
        times.forEachIndexed { i, t ->
            if (t == null) return@forEachIndexed
            val d = dayOf(t)
            if (d != last) out += i
            last = d
        }
        return out
    }

    private fun month(day: LocalDate) = day.month.getDisplayName(TextStyle.SHORT, locale).trimEnd('.')
}
