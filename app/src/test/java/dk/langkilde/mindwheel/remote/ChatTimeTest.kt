package dk.langkilde.mindwheel.remote

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

class ChatTimeTest {
    private val zone = ZoneId.of("Europe/Copenhagen")
    private val times = ChatTime(zone, Locale.ENGLISH, is24Hour = true)
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int) = LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()
    private val now = at(2026, 12, 17, 15, 0)

    @Test fun readsAtAGlance() {
        assertEquals("14:32", times.label(at(2026, 12, 17, 14, 32), now))
        assertEquals("Yesterday 14:32", times.label(at(2026, 12, 16, 14, 32), now))
        assertEquals("Mon 14:32", times.label(at(2026, 12, 14, 14, 32), now))
        assertEquals("10 Dec 09:05", times.label(at(2026, 12, 10, 9, 5), now))
        assertEquals("12 Dec 2025 14:32", times.label(at(2025, 12, 12, 14, 32), now))
    }

    @Test fun followsTheTwelveHourClock() {
        val twelve = ChatTime(zone, Locale.US, is24Hour = false)
        assertEquals("2:32 PM", twelve.label(at(2026, 12, 17, 14, 32), now))
    }

    @Test fun daysGetHeadings() {
        assertEquals("Today", times.dayTitle(at(2026, 12, 17, 8, 0), now))
        assertEquals("Yesterday", times.dayTitle(at(2026, 12, 16, 8, 0), now))
        assertEquals("Monday 14 December", times.dayTitle(at(2026, 12, 14, 8, 0), now))
        assertEquals(
            setOf(0, 3),
            times.dayBreaks(listOf(at(2026, 12, 16, 9, 0), null, at(2026, 12, 16, 23, 59), at(2026, 12, 17, 0, 1), null)),
        )
        assertEquals(setOf(1), times.dayBreaks(listOf(null, at(2026, 12, 17, 9, 0), at(2026, 12, 17, 10, 0))))
    }
}
