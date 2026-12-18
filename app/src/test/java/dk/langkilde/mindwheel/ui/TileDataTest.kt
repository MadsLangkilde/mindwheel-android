package dk.langkilde.mindwheel.ui

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class TileDataTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 18)
    private fun at(date: LocalDate, hour: Int = 12) = date.atTime(hour, 0).toEpochSecond(zone).toDouble()

    @Test fun bucketingCountsPerDayOldestFirstAndDropsOutOfRange() {
        val times = listOf(at(today), at(today, 1), at(today.minusDays(2)), at(today.minusDays(7)), at(today.plusDays(1)), 0.0)
        assertEquals(listOf(0, 0, 0, 0, 1, 0, 2), Stats.bucket(times, 7, today, zone))
        assertEquals(listOf(today.minusDays(2), today.minusDays(1), today), Stats.range(today, 3))
    }

    @Test fun theMacsSummaryIsFilledToEveryDay() {
        val o = Json.parseToJsonElement(
            """{"days":[{"date":"2026-12-16","sessions":3,"factoryDone":2},{"date":"2026-12-18","sessions":1,"buildsFailed":1}],"totals":{}}""",
        ) as JsonObject
        val s = Stats.parse(o, 4, today)
        assertTrue(s.fromMac)
        assertEquals(listOf(0, 3, 0, 1), s.series(StatMetric.SESSIONS))
        assertEquals(2, s.total(StatMetric.FACTORY_DONE))
        assertEquals(today, s.days.last().date)
        assertEquals("Factory items done per day, last 4 days: 2 in total, most on Wednesday.", TileSummary.stats(s, StatMetric.FACTORY_DONE))
        assertEquals("Messages sent per day, last 4 days: 0 in total.", TileSummary.stats(s, StatMetric.MESSAGES))
    }

    @Test fun anOlderMacIsCountedOnThePhone() {
        val s = Stats.fallback(
            listOf(at(today), at(today.minusDays(1))),
            listOf(at(today) to false, at(today) to true, at(today.minusDays(3)) to false),
            3, today, zone,
        )
        assertFalse(s.fromMac)
        assertEquals(setOf(StatMetric.SESSIONS, StatMetric.BUILDS_OK, StatMetric.BUILDS_FAILED), s.counted)
        assertEquals(listOf(0, 1, 1), s.series(StatMetric.SESSIONS))
        assertEquals(listOf(0, 0, 1), s.series(StatMetric.BUILDS_OK))
        assertEquals(listOf(0, 0, 1), s.series(StatMetric.BUILDS_FAILED))
        assertEquals(0, s.total(StatMetric.MESSAGES))
    }

    @Test fun ringSegmentsSkipZerosLeaveGapsAndFillAlone() {
        assertEquals(emptyList<Ring.Arc>(), Ring.arcs(listOf(0, 0)))
        assertEquals(listOf(Ring.Arc(1, -90f, 360f)), Ring.arcs(listOf(0, 5)))
        val arcs = Ring.arcs(listOf(1, 0, 3), gap = 4f)
        assertEquals(listOf(0, 2), arcs.map { it.index })
        assertEquals(352f, arcs.sumOf { it.sweep.toDouble() }.toFloat(), 0.01f)
        assertEquals(88f, arcs[0].sweep, 0.01f)
        assertEquals(arcs[0].start + arcs[0].sweep + 4f, arcs[1].start, 0.01f)
        assertEquals(3, Ring.equal(3).size)
        assertEquals(0, Ring.equal(0).size)
    }

    @Test fun theLaneBarKeepsTheBoardsOrderAndSmallLanesVisible() {
        val lanes = Lanes.of(mapOf("done" to 90, "working" to 2, "review" to 0), questions = 1)
        assertEquals(listOf("upNext" to 0, "working" to 2, "needsYou" to 1, "review" to 0, "done" to 90), lanes)
        val f = Lanes.fractions(lanes.map { it.second }, min = 0.06f)
        assertEquals(1f, f.sum(), 0.001f)
        assertEquals(0f, f[0], 0f)
        assertEquals(0.06f, f[1], 0.001f)
        assertEquals(0.06f, f[2], 0.001f)
        assertEquals(listOf(0f, 0f), Lanes.fractions(listOf(0, 0)))
        assertEquals(listOf("upNext" to 1, "working" to 2, "needsYou" to 0, "review" to 0, "done" to 3),
            Lanes.sum(listOf(Lanes.of(mapOf("upNext" to 1, "working" to 1)), Lanes.of(mapOf("working" to 1, "done" to 3)))))
        assertEquals("Up next 0, working 2, needs you 1, in review 0, done 90.", Lanes.spoken(lanes))
    }

    @Test fun theBuildStripShowsTheLastTenOldestFirst() {
        val builds = (1..12).map { i -> BuildStrip.Build(i.toDouble(), if (i % 4 == 0) "failed" else "ready", failed = i % 4 == 0, building = false) } +
            BuildStrip.Build(20.0, "building", failed = false, building = true) + BuildStrip.Build(null, "sent", failed = false, building = false)
        val cells = BuildStrip.of(builds)
        assertEquals(10, cells.size)
        assertEquals(BuildStrip.Cell.BUILDING, cells.last())
        assertEquals(BuildStrip.Cell.FAILED, cells[cells.size - 2])
        assertTrue(BuildStrip.Cell.SENT !in cells)
        val few = BuildStrip.of(listOf(BuildStrip.Build(1.0, "installed", failed = false, building = false)), n = 4)
        assertEquals(listOf(BuildStrip.Cell.EMPTY, BuildStrip.Cell.EMPTY, BuildStrip.Cell.EMPTY, BuildStrip.Cell.OK), few)
        assertEquals("Last 1 builds: 1 worked.", BuildStrip.spoken(few))
        assertEquals("No builds yet.", BuildStrip.spoken(BuildStrip.of(emptyList(), 3)))
    }

    @Test fun whatWaitsIsCountedByKindWithTheOldest() {
        val all = listOf(
            WaitKinds.Waiting(WaitKinds.kindOf("waiting", trackerAsk = false), 100.0),
            WaitKinds.Waiting(WaitKinds.kindOf("blocked", trackerAsk = false), 50.0),
            WaitKinds.Waiting(WaitKinds.kindOf("waiting", trackerAsk = true), 0.0),
            WaitKinds.Waiting(WaitKinds.Kind.QUESTION, 200.0),
        )
        assertEquals(listOf(WaitKinds.Kind.QUESTION to 2, WaitKinds.Kind.REFUSAL to 1, WaitKinds.Kind.WORK_ITEM to 1), WaitKinds.counts(all))
        assertEquals(50.0, WaitKinds.oldest(all)!!, 0.0)
        assertEquals("12 min", TileSummary.age(1000.0, 1000.0 + 12 * 60 + 5))
        assertEquals("now", TileSummary.age(1000.0, 1010.0))
        assertEquals("3 h", TileSummary.age(0.0, 3 * 3600.0 + 1))
        assertEquals("4:05", TileSummary.elapsed(245))
        assertEquals("1:02:09", TileSummary.elapsed(3729))
    }

    @Test fun workItemsFallIntoFewBuckets() {
        assertEquals(WorkStates.Bucket.NEW, WorkStates.bucketOf("New"))
        assertEquals(WorkStates.Bucket.ACTIVE, WorkStates.bucketOf("Committed", "InProgress"))
        assertEquals(WorkStates.Bucket.REVIEW, WorkStates.bucketOf("Resolved"))
        assertEquals(WorkStates.Bucket.DONE, WorkStates.bucketOf("Closed", "Completed"))
        assertEquals(WorkStates.Bucket.OTHER, WorkStates.bucketOf("Parked"))
        assertEquals(listOf("Bug" to 2, "Task" to 1), WorkStates.types(listOf("Task", "Bug", "Bug", "")))
    }

    @Test fun theDayLineCoversTheWorkingDayAndNow() {
        assertEquals(570, DayLine.minutes("09:30"))
        assertEquals(570, DayLine.minutes("9.30"))
        val span = DayLine.span(listOf(7 * 60 + 30 to 8 * 60), now = 20 * 60 + 10)
        assertEquals(7 * 60 to 21 * 60, span)
        val b = DayLine.blocks(listOf(Triple(14 * 60, 14 * 60, true)), 8 * 60 to 18 * 60)
        assertEquals(0.6f, b[0].start, 0.001f)
        assertTrue(b[0].end > b[0].start)
        assertEquals(1f, DayLine.at(23 * 60, 8 * 60 to 18 * 60), 0f)
    }

    @Test fun pullRequestsByVotes() {
        assertEquals(PrStates.Kind.CHANGES, PrStates.kindOf(listOf(10, -5)))
        assertEquals(PrStates.Kind.APPROVED, PrStates.kindOf(listOf(0, 10)))
        assertEquals(PrStates.Kind.WAITING, PrStates.kindOf(emptyList()))
        assertEquals(listOf(PrStates.Kind.TO_REVIEW to 2, PrStates.Kind.WAITING to 1, PrStates.Kind.APPROVED to 1, PrStates.Kind.CHANGES to 0),
            PrStates.counts(2, listOf(emptyList(), listOf(10))))
    }

    @Test fun theHeatmapStartsItsWeeksOnMonday() {
        val days = Stats.range(today, 10).map { StatDay(it, mapOf(StatMetric.SESSIONS to it.dayOfMonth)) }
        val cells = Heatmap.cells(days, StatMetric.SESSIONS)
        assertEquals(days.first().date.dayOfWeek.value - 1, cells.first().row)
        assertEquals(today.dayOfWeek.value - 1, cells.last().row)
        assertEquals(18, cells.last().value)
        assertEquals(2, Heatmap.columns(days))
    }
}
