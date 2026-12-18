package dk.langkilde.mindwheel.ui

import dk.langkilde.mindwheel.remote.int
import dk.langkilde.mindwheel.remote.objects
import dk.langkilde.mindwheel.remote.string
import kotlinx.serialization.json.JsonObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.max

/** What the Statistics tile can count, by `stats.summary`'s keys. */
enum class StatMetric(val id: String, val title: String, val perDay: String) {
    SESSIONS("sessions", "Sessions", "Sessions started"),
    MESSAGES("messages", "Messages", "Messages sent"),
    QUESTIONS("questionsAnswered", "Questions answered", "Questions answered"),
    FACTORY_DONE("factoryDone", "Factory done", "Factory items done"),
    PRS_MERGED("prsMerged", "PRs merged", "Pull requests merged"),
    BUILDS_OK("buildsOk", "Builds ok", "Builds that worked"),
    BUILDS_FAILED("buildsFailed", "Builds failed", "Builds that failed");

    companion object {
        fun of(id: String?): StatMetric? = entries.firstOrNull { it.id == id }
    }
}

/** How the Statistics tile draws its numbers. */
enum class StatChart(val id: String, val title: String) {
    BARS("bars", "Bars"), LINE("line", "Line"), AREA("area", "Area"), RING("ring", "Ring"), HEATMAP("heatmap", "Calendar");

    companion object {
        fun of(id: String?): StatChart? = entries.firstOrNull { it.id == id }
    }
}

/** One day of [Stats]: how many of each metric. */
data class StatDay(val date: LocalDate, val values: Map<StatMetric, Int>) {
    operator fun get(m: StatMetric): Int = values[m] ?: 0
}

/**
 * What happened each day, oldest first, today last, every day present. [fromMac] false: counted on the phone from what it
 * has (an older Mac without `stats.summary`), so only [counted] metrics mean anything.
 */
data class Stats(val days: List<StatDay>, val fromMac: Boolean, val counted: Set<StatMetric> = StatMetric.entries.toSet()) {
    fun series(m: StatMetric): List<Int> = days.map { it[m] }
    fun total(m: StatMetric): Int = days.sumOf { it[m] }

    companion object {
        /** `stats.summary`'s answer, cut to the last [days]; missing days are filled with zeros. */
        fun parse(o: JsonObject, days: Int, today: LocalDate): Stats {
            val byDate = o.objects("days").mapNotNull { d ->
                val date = d.string("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return@mapNotNull null
                date to StatMetric.entries.associateWith { m -> d.int(m.id) ?: 0 }
            }.toMap()
            val end = byDate.keys.maxOrNull()?.takeIf { it.isAfter(today) } ?: today
            return Stats(range(end, days).map { StatDay(it, byDate[it] ?: emptyMap()) }, fromMac = true)
        }

        /**
         * What the phone can count itself for a Mac without `stats.summary`: sessions by when they last changed, builds by
         * when they started (failed ones apart; those still building don't count).
         */
        fun fallback(sessionTimes: List<Double>, builds: List<Pair<Double, Boolean>>, days: Int, today: LocalDate, zone: ZoneId): Stats {
            val sessions = bucket(sessionTimes, days, today, zone)
            val ok = bucket(builds.filter { !it.second }.map { it.first }, days, today, zone)
            val failed = bucket(builds.filter { it.second }.map { it.first }, days, today, zone)
            val dates = range(today, days)
            return Stats(
                dates.mapIndexed { i, d ->
                    StatDay(d, mapOf(StatMetric.SESSIONS to sessions[i], StatMetric.BUILDS_OK to ok[i], StatMetric.BUILDS_FAILED to failed[i]))
                },
                fromMac = false, counted = setOf(StatMetric.SESSIONS, StatMetric.BUILDS_OK, StatMetric.BUILDS_FAILED),
            )
        }

        /** The [days] dates that end on [end], oldest first. */
        fun range(end: LocalDate, days: Int): List<LocalDate> = (days.coerceAtLeast(1) - 1 downTo 0).map { end.minusDays(it.toLong()) }

        /** How many of [times] (Unix seconds) fall on each of the [days] days ending [today], oldest first. */
        fun bucket(times: List<Double>, days: Int, today: LocalDate, zone: ZoneId): List<Int> {
            val n = days.coerceAtLeast(1)
            val out = IntArray(n)
            times.forEach { t ->
                if (t <= 0) return@forEach
                val d = Instant.ofEpochMilli((t * 1000).toLong()).atZone(zone).toLocalDate()
                val back = java.time.temporal.ChronoUnit.DAYS.between(d, today)
                if (back in 0 until n) out[n - 1 - back.toInt()]++
            }
            return out.toList()
        }
    }
}

/** The ranges the Statistics tile offers, in days. */
val StatRanges = listOf(7, 14, 30, 90)

/** Spoken summaries and the small sums the tiles show, kept apart from drawing so they are tested. */
object TileSummary {
    /** "Factory items done per day, last 14 days: 23 in total, most on Tuesday." */
    fun stats(stats: Stats, m: StatMetric, locale: Locale = Locale.ENGLISH): String {
        val total = stats.total(m)
        val base = "${m.perDay} per day, last ${stats.days.size} days: $total in total"
        if (total == 0) return "$base."
        val best = stats.days.maxBy { it[m] }
        return "$base, most on ${best.date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)}."
    }

    /** "12 min", "3 h", "2 d": how long ago [since] (Unix seconds) was, short. */
    fun age(since: Double, now: Double): String {
        val s = (now - since).coerceAtLeast(0.0).toLong()
        return when {
            s < 60 -> "now"
            s < 3600 -> "${s / 60} min"
            s < 86_400 -> "${s / 3600} h"
            else -> "${s / 86_400} d"
        }
    }

    /** "4:05" or "1:02:09": time spent so far, ticking. */
    fun elapsed(seconds: Long): String {
        val s = seconds.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }
}

/** A ring cut into arcs, one per value, with a small gap between them; start angles from the top, clockwise. */
object Ring {
    data class Arc(val index: Int, val start: Float, val sweep: Float)

    /**
     * Arcs for [values] (zeros take no room); [gap] degrees between arcs when there are two or more. A single value
     * fills the ring. Nothing at all gives no arcs: the caller draws an empty track.
     */
    fun arcs(values: List<Int>, gap: Float = 4f): List<Arc> {
        val shown = values.withIndex().filter { it.value > 0 }
        val total = shown.sumOf { it.value }
        if (total == 0) return emptyList()
        if (shown.size == 1) return listOf(Arc(shown[0].index, -90f, 360f))
        val room = 360f - gap * shown.size
        var at = -90f + gap / 2
        return shown.map { (i, v) ->
            val sweep = room * v / total
            Arc(i, at, sweep).also { at += sweep + gap }
        }
    }

    /** [n] equal segments for [n] things, for counting rings (one per working session). */
    fun equal(n: Int, gap: Float = 6f): List<Arc> = arcs(List(n.coerceAtLeast(0)) { 1 }, if (n > 1) gap else 0f)
}

/** A factory's board as five lanes, in the board's order, for the lane bar. */
object Lanes {
    val order = listOf("upNext", "working", "needsYou", "review", "done")
    val titles = mapOf("upNext" to "Up next", "working" to "Working", "needsYou" to "Needs you", "review" to "In review", "done" to "Done")

    /** Each lane's count, zeros kept, in [order]; a factory's open questions count as Needs you when the lane says less. */
    fun of(lanes: Map<String, Int>, questions: Int = 0): List<Pair<String, Int>> = order.map { id ->
        id to if (id == "needsYou") max(lanes[id] ?: 0, questions) else (lanes[id] ?: 0)
    }

    /** Several factories' lanes added up. */
    fun sum(all: List<List<Pair<String, Int>>>): List<Pair<String, Int>> = order.map { id -> id to all.sumOf { l -> l.firstOrNull { it.first == id }?.second ?: 0 } }

    /**
     * Widths for the bar, as fractions that add up to 1: each lane by its share, but a lane with anything in it never
     * narrower than [min] so it can still be seen. All zeros: no widths.
     */
    fun fractions(counts: List<Int>, min: Float = 0.06f): List<Float> {
        val total = counts.sum()
        if (total == 0) return counts.map { 0f }
        val raw = counts.map { it.toFloat() / total }
        val small = raw.withIndex().filter { it.value > 0f && it.value < min }
        if (small.isEmpty()) return raw
        val lifted = small.size * min
        val rest = raw.withIndex().filter { it.value >= min }.sumOf { it.value.toDouble() }.toFloat()
        val scale = if (rest > 0f) (1f - lifted) / rest else 0f
        return raw.map { v -> when { v == 0f -> 0f; v < min -> min; else -> v * scale } }
    }

    /** "Up next 2, working 3, needs you 1, in review 1, done 7." */
    fun spoken(counts: List<Pair<String, Int>>): String =
        counts.joinToString(", ") { (id, n) -> "${(titles[id] ?: id).lowercase()} $n" }.replaceFirstChar { it.uppercase() } + "."
}

/** The last builds as a strip of squares, oldest left, newest right. */
object BuildStrip {
    enum class Cell { OK, FAILED, BUILDING, SENT, EMPTY }

    data class Build(val created: Double?, val state: String?, val failed: Boolean, val building: Boolean)

    /** A build's square: building, failed, sent (built but not installed or confirmed) or ok. */
    fun cellOf(b: Build): Cell = when {
        b.building -> Cell.BUILDING
        b.failed -> Cell.FAILED
        b.state == "installed" || b.state == "ready" || b.state == "done" -> Cell.OK
        else -> Cell.SENT
    }

    /** The newest [n] builds as cells, oldest first, padded with empty ones on the left so the strip keeps its length. */
    fun of(builds: List<Build>, n: Int = 10): List<Cell> {
        val last = builds.sortedBy { it.created ?: Double.NEGATIVE_INFINITY }.takeLast(n).map(::cellOf)
        return List(n - last.size) { Cell.EMPTY } + last
    }

    /** "Last 10 builds: 7 worked, 2 failed, 1 building." */
    fun spoken(cells: List<Cell>): String {
        val real = cells.filter { it != Cell.EMPTY }
        if (real.isEmpty()) return "No builds yet."
        val parts = listOfNotNull(
            real.count { it == Cell.OK }.takeIf { it > 0 }?.let { "$it worked" },
            real.count { it == Cell.FAILED }.takeIf { it > 0 }?.let { "$it failed" },
            real.count { it == Cell.BUILDING }.takeIf { it > 0 }?.let { "$it building" },
            real.count { it == Cell.SENT }.takeIf { it > 0 }?.let { "$it sent" },
        )
        return "Last ${real.size} builds: ${parts.joinToString(", ")}."
    }
}

/** What waits for the user, by kind, for the Needs you tile's stacked icons. */
object WaitKinds {
    enum class Kind(val title: String) { QUESTION("question"), REFUSAL("refusal"), WORK_ITEM("work item"), FACTORY("factory question") }

    data class Waiting(val kind: Kind, val since: Double)

    /** What one waiting session is: a refused tool, a work item to move, or a question. */
    fun kindOf(state: String, trackerAsk: Boolean): Kind = when {
        state == "blocked" -> Kind.REFUSAL
        trackerAsk -> Kind.WORK_ITEM
        else -> Kind.QUESTION
    }

    /** How many of each kind, in [Kind] order, kinds with none left out. */
    fun counts(all: List<Waiting>): List<Pair<Kind, Int>> =
        Kind.entries.map { k -> k to all.count { it.kind == k } }.filter { it.second > 0 }

    /** When the one that has waited longest started, or null when none says. */
    fun oldest(all: List<Waiting>): Double? = all.map { it.since }.filter { it > 0 }.minOrNull()
}

/** Work items by where they are, for the Backlog and My work bars. */
object WorkStates {
    enum class Bucket(val title: String) { NEW("New"), ACTIVE("Active"), REVIEW("In review"), DONE("Done"), OTHER("Other") }

    /** The tracker's state (or its category, [stage]) as one of a few buckets. */
    fun bucketOf(state: String, stage: String = ""): Bucket {
        val s = (stage.ifBlank { state }).lowercase()
        val st = state.lowercase()
        return when {
            s in setOf("proposed", "new", "to do", "todo", "backlog") || st in setOf("new", "to do", "todo", "proposed", "approved") -> Bucket.NEW
            s in setOf("inprogress", "in progress", "active", "committed", "doing") || st in setOf("active", "committed", "in progress", "doing") -> Bucket.ACTIVE
            "review" in s || "review" in st || st == "resolved" || s == "resolved" -> Bucket.REVIEW
            s in setOf("completed", "done", "closed") || st in setOf("done", "closed", "completed") -> Bucket.DONE
            else -> Bucket.OTHER
        }
    }

    fun counts(items: List<Pair<String, String>>): List<Pair<Bucket, Int>> {
        val buckets = items.map { (state, stage) -> bucketOf(state, stage) }
        return Bucket.entries.map { b -> b to buckets.count { it == b } }
    }

    /** Item types, most common first: ("Bug", 3), ("Task", 2). */
    fun types(types: List<String>): List<Pair<String, Int>> =
        types.filter { it.isNotBlank() }.groupingBy { it }.eachCount().entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key to it.value }
}

/** Today's meetings on a bar of the working day, as fractions of it, and where now is. */
object DayLine {
    data class Block(val start: Float, val end: Float, val live: Boolean)

    /** "09:30" or "9.30" as minutes since midnight. */
    fun minutes(clock: String): Int? {
        val m = Regex("""(\d{1,2})[:.](\d{2})""").find(clock) ?: return null
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        return if (h in 0..24 && min in 0..59) h * 60 + min else null
    }

    /** The span the bar covers: 8 to 18, widened to the hour around anything earlier or later, now included. */
    fun span(events: List<Pair<Int, Int>>, now: Int): Pair<Int, Int> {
        val first = (events.map { it.first } + now).minOrNull() ?: now
        val last = (events.map { it.second } + now).maxOrNull() ?: now
        val start = minOf(8 * 60, first / 60 * 60)
        val end = maxOf(18 * 60, ((last + 59) / 60) * 60).coerceAtMost(24 * 60)
        return start to max(end, start + 60)
    }

    fun blocks(events: List<Triple<Int, Int, Boolean>>, span: Pair<Int, Int>): List<Block> {
        val (a, b) = span
        val len = (b - a).toFloat()
        return events.map { (s, e, live) ->
            Block(((s - a) / len).coerceIn(0f, 1f), ((max(e, s + 10) - a) / len).coerceIn(0f, 1f), live)
        }
    }

    fun at(now: Int, span: Pair<Int, Int>): Float = ((now - span.first).toFloat() / (span.second - span.first)).coerceIn(0f, 1f)
}

/** Pull requests by where they stand, for the ring. */
object PrStates {
    enum class Kind(val title: String) { TO_REVIEW("To review"), WAITING("Waiting for review"), APPROVED("Approved"), CHANGES("Changes asked") }

    /** One of the user's own pull requests by its reviewers' votes (10 approved, 5 with suggestions, -5 wait, -10 rejected). */
    fun kindOf(votes: List<Int>): Kind = when {
        votes.any { it < 0 } -> Kind.CHANGES
        votes.any { it > 0 } -> Kind.APPROVED
        else -> Kind.WAITING
    }

    fun counts(toReview: Int, mine: List<List<Int>>): List<Pair<Kind, Int>> {
        val kinds = mine.map(::kindOf)
        return listOf(Kind.TO_REVIEW to toReview) + listOf(Kind.WAITING, Kind.APPROVED, Kind.CHANGES).map { k -> k to kinds.count { it == k } }
    }
}

/** The calendar heatmap's cells: a column per week (Monday first), a row per weekday. */
object Heatmap {
    data class Cell(val column: Int, val row: Int, val value: Int, val date: LocalDate)

    fun cells(days: List<StatDay>, m: StatMetric): List<Cell> {
        if (days.isEmpty()) return emptyList()
        val first = days.first().date
        val offset = first.dayOfWeek.value - DayOfWeek.MONDAY.value
        return days.mapIndexed { i, d -> Cell((i + offset) / 7, (i + offset) % 7, d[m], d.date) }
    }

    fun columns(days: List<StatDay>): Int = cells(days, StatMetric.SESSIONS).maxOfOrNull { it.column + 1 } ?: 0
}

/** "New this week" for lists with dates: how many began on each of the last 7 days. */
fun lastWeek(times: List<Double>, today: LocalDate, zone: ZoneId): List<Int> = Stats.bucket(times, 7, today, zone)
