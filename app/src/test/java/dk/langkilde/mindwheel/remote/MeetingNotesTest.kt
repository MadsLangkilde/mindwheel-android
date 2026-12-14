package dk.langkilde.mindwheel.remote

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

class MeetingNotesTest {
    private val answer = parseJsonObject(
        """
        {"kinds": [{"key": "standup", "title": "Stand-up", "count": 2}, {"key": "refinement", "title": "Refinement", "count": 1},
                   {"key": "other", "title": "Other", "count": 1}, {"title": "no key"}],
         "notes": [
           {"id": "beta/meetings/2026-12-08-refinement", "title": "Weekly refinement", "date": "2026-12-08", "scope": "beta",
            "kind": "refinement", "kindTitle": "Refinement", "summary": "Done.", "notes": "", "preview": "Done."},
           {"id": "alpha/meetings/2026-12-07-stand-up-2", "title": "Late stand-up", "date": "2026-12-07", "start": "2026-12-07T15:30:00",
            "scope": "alpha", "kind": "standup", "kindTitle": "Stand-up", "summary": "", "notes": "- a\n- **b**"},
           {"id": "alpha/meetings/2026-12-07-stand-up", "title": "", "date": "2026-12-07", "start": "09:00",
            "scope": "alpha", "kind": "standup", "summary": "We met.", "notes": "- a", "preview": "We met."},
           {"id": "", "title": "no id: skipped"},
           {"id": "alpha/meetings/2026-11-30-chat", "title": "Chat", "date": "2026-11-30", "scope": "alpha", "notes": "x"}
         ],
         "total": 9}
        """.trimIndent(),
    )!!

    @Test fun parsesKindsNotesAndTotal() {
        val p = MeetingNotesPage.parse(answer)
        assertEquals(listOf("standup", "refinement", "other"), p.kinds.map { it.key })
        assertEquals(9, p.total)
        assertEquals(4, p.notes.size)
        val first = p.notes[0]
        assertEquals("Weekly refinement", first.title)
        assertEquals("Refinement", first.kindTitle)
        assertEquals("Done.", first.summary)
        assertNull(first.time)
        assertEquals("15:30", p.notes[1].time)
        assertEquals("a · b", p.notes[1].preview)
        assertEquals("09:00", p.notes[2].time)
        assertEquals("Meeting", p.notes[2].title)
        assertEquals("Standup", p.notes[2].kindTitle)
        assertEquals("other", p.notes[3].kind)
        assertEquals(LocalDate.of(2026, 11, 30), p.notes[3].day)
    }

    @Test fun groupsByDayKeepingTheMacsOrder() {
        val days = MeetingNotesPage.parse(answer).byDay()
        assertEquals(listOf("2026-12-08", "2026-12-07", "2026-11-30"), days.map { it.first })
        assertEquals(listOf("Late stand-up", "Meeting"), days[1].second.map { it.title })
    }

    @Test fun aPickedKindStaysAChipWhenTheFilterLeavesNoneOfIt() {
        val p = MeetingNotesPage.parse(answer)
        assertEquals(p.kinds, p.chips(null))
        assertEquals(p.kinds, p.chips("standup"))
        val chips = p.chips("retrospective")
        assertEquals("retrospective", chips.last().key)
        assertEquals(0, chips.last().count)
    }

    @Test fun filterSendsOnlyWhatIsSet() {
        assertEquals(jsonOf("limit" to 300), MeetingNotesFilter().params())
        val f = MeetingNotesFilter("alpha", "standup", DayRange.of(LocalDate.of(2026, 12, 9), LocalDate.of(2026, 12, 1)), " retro ")
        val p = f.params()
        assertEquals("alpha", p.string("scope"))
        assertEquals("standup", p.string("kind"))
        assertEquals("2026-12-01", p.string("from"))
        assertEquals("2026-12-09", p.string("to"))
        assertEquals("retro", p.string("query"))
        assertTrue(f.narrowed)
        assertFalse(MeetingNotesFilter(scope = "alpha").narrowed)
    }

    @Test fun anOlderMacHasNoMeetingNotesButOtherErrorsAreErrors() = runTest {
        assertNull(MeetingNotesApi.load(MeetingNotesFilter()) { _, _ -> throw RemoteException(ErrorCodes.UNKNOWN_METHOD, "no") })
        assertFalse(MeetingNotesApi.supported { _, _ -> throw RemoteException(ErrorCodes.UNKNOWN_METHOD, "no") })
        try {
            MeetingNotesApi.load(MeetingNotesFilter()) { _, _ -> throw RemoteException("failed", "boom") }
            fail("a failure isn't an older Mac")
        } catch (e: RemoteException) {
            assertEquals("failed", e.code)
        }
        var asked: JsonObject? = null
        assertTrue(MeetingNotesApi.supported { m, p -> assertEquals("meetings.notes", m); asked = p; answer })
        assertEquals(1, asked.int("limit"))
    }

    @Test fun findsOneNoteOnItsDayInItsProject() = runTest {
        var sent: JsonObject? = null
        val found = MeetingNotesApi.find("alpha/meetings/2026-12-07-stand-up", "Stand-up", null, null) { _, p -> sent = p; answer }
        assertTrue(found.supported)
        assertEquals("We met.", found.note?.summary)
        assertEquals("alpha", sent.string("scope"))
        assertEquals("2026-12-07", sent.string("from"))
        assertNull(sent.string("query"))

        val byTitle = MeetingNotesApi.find("odd-id", "Weekly refinement", null, null) { _, p -> sent = p; answer }
        assertNull(byTitle.note)
        assertEquals("Weekly refinement", sent.string("query"))
        assertNull(sent.string("scope"))

        val older = MeetingNotesApi.find("x/meetings/y", "Y", null, null) { _, _ -> throw RemoteException(ErrorCodes.UNKNOWN_METHOD, "no") }
        assertFalse(older.supported)
    }

    @Test fun savingSendsOnlyThePartsThatChanged() = runTest {
        val note = MeetingNotesPage.parse(answer).notes[2]
        assertNull(MeetingNotesApi.saveParams(note.id, note, " We met.\n", "- a"))
        val notesOnly = MeetingNotesApi.saveParams(note.id, note, "We met.", "- a\n- b")!!
        assertEquals(note.id, notesOnly.string("id"))
        assertNull(notesOnly["summary"])
        assertEquals("- a\n- b", notesOnly.string("notes"))
        val cleared = MeetingNotesApi.saveParams(note.id, note, "", "- a")!!
        assertEquals("", cleared.string("summary"))
        val fresh = MeetingNotesApi.saveParams("a/meetings/b", null, "S", "")!!
        assertEquals("S", fresh.string("summary"))
        assertNull(fresh["notes"])

        val back = MeetingNotesApi.save(notesOnly) { m, p ->
            assertEquals("meeting.notes.save", m)
            assertEquals(notesOnly, p)
            jsonOf("saved" to true, "note" to mapOf("id" to note.id, "title" to "Team stand-up", "notes" to "- a\n- b", "kind" to "standup"))
        }
        assertEquals("Team stand-up", back?.title)
        assertEquals("- a\n- b", back?.notes)
        assertNull(MeetingNotesApi.save(notesOnly) { _, _ -> jsonOf("saved" to true) })
    }

    @Test fun idsSayTheirProjectAndDay() {
        assertEquals("alpha", MeetingNote.scopeOf("alpha/meetings/2026-12-07-stand-up"))
        assertEquals("2026-12-07", MeetingNote.dateOf("alpha/meetings/2026-12-07-stand-up"))
        assertNull(MeetingNote.scopeOf("event-123"))
        assertNull(MeetingNote.dateOf("alpha/meetings/stand-up"))
    }

    private val d1 = LocalDate.of(2026, 12, 7)
    private val d2 = LocalDate.of(2026, 12, 11)
    private val d3 = LocalDate.of(2026, 12, 2)

    @Test fun firstTapPicksADayAnotherMakesTheRangeTheNextStartsAgain() {
        val one = DayRange.tapping(d1, null)
        assertEquals(DayRange(d1, d1), one)
        assertTrue(one.isDay)
        assertEquals(DayRange(d1, d2), DayRange.tapping(d2, one))
        assertEquals(DayRange(d3, d1), DayRange.tapping(d3, one))
        assertEquals(DayRange(d2, d2), DayRange.tapping(d2, DayRange(d1, d2)))
        assertEquals(one, DayRange.tapping(d1, one))
        assertTrue(d1 in DayRange(d3, d2))
        assertFalse(LocalDate.of(2026, 12, 12) in DayRange(d3, d2))
    }

    @Test fun rangesReadAsOnTheMacAndSurviveSaving() {
        val today = LocalDate.of(2026, 12, 9)
        assertEquals("Mon 7 Dec", DayRange.of(d1).label(today, Locale.UK))
        assertEquals("Mon 7 Dec – Fri 11 Dec", DayRange.of(d1, d2).label(today, Locale.UK))
        assertEquals("Wed 31 Dec 2025", DayRange.of(LocalDate.of(2025, 12, 31)).label(today, Locale.UK))
        val r = DayRange.of(d2, d1)
        assertEquals(r, DayRange.decode(r.encode()))
        assertNull(DayRange.decode(null))
        assertNull(DayRange.decode("rubbish"))
    }

    @Test fun dayHeadingsSayTodayAndYesterday() {
        val today = LocalDate.of(2026, 12, 9)
        assertEquals("Today", dayHeading("2026-12-09", today, Locale.UK))
        assertEquals("Yesterday", dayHeading("2026-12-08", today, Locale.UK))
        assertEquals("Monday 7 December", dayHeading("2026-12-07", today, Locale.UK))
        assertEquals("No date", dayHeading("", today, Locale.UK))
    }

    @Test fun monthGridStartsOnTheWeeksFirstDay() {
        val dec = MonthGrid.weeks(YearMonth.of(2026, 12), DayOfWeek.MONDAY)
        assertEquals(5, dec.size)
        assertTrue(dec.all { it.size == 7 })
        assertEquals(listOf(null, LocalDate.of(2026, 12, 1)), dec[0].take(2))
        assertEquals(LocalDate.of(2026, 12, 31), dec[4][3])
        assertNull(dec[4][4])
        val sunday = MonthGrid.weeks(YearMonth.of(2026, 2), DayOfWeek.SUNDAY)
        assertEquals(LocalDate.of(2026, 2, 1), sunday[0][0])
        assertEquals(4, sunday.size)
        assertEquals(DayOfWeek.SUNDAY, MonthGrid.weekdays(DayOfWeek.SUNDAY).first())
        assertEquals(DayOfWeek.SATURDAY, MonthGrid.weekdays(DayOfWeek.SUNDAY).last())
    }
}
