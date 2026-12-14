package dk.langkilde.mindwheel.remote

import kotlinx.serialization.json.JsonObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A kind of meeting the Mac reads from its title, with how many notes of it the current filter has. */
data class MeetingNoteKind(val key: String, val title: String, val count: Int) {
    companion object {
        fun parse(o: JsonObject): MeetingNoteKind? {
            val key = o.string("key")?.takeIf { it.isNotBlank() } ?: return null
            return MeetingNoteKind(key, o.string("title")?.takeIf { it.isNotBlank() } ?: humanize(key), o.int("count") ?: 0)
        }
    }
}

/** A meeting's summary and the notes taken during it (Markdown), from `meetings.notes`. */
data class MeetingNote(
    val id: String,
    val title: String,
    val date: String,
    val start: String?,
    val scope: String,
    val kind: String,
    val kindTitle: String,
    val summary: String,
    val notes: String,
    val preview: String,
) {
    val day: LocalDate? get() = runCatching { LocalDate.parse(date.take(10)) }.getOrNull()

    /** "09:30" from a start that is a clock time or a full date and time. */
    val time: String? get() = start?.let { Regex("(\\d{1,2}:\\d{2})").find(it)?.value }

    companion object {
        fun parse(o: JsonObject): MeetingNote? {
            val id = o.text("id")?.takeIf { it.isNotBlank() } ?: return null
            val summary = o.string("summary").orEmpty().trim()
            val notes = o.string("notes").orEmpty().trim()
            val kind = o.string("kind")?.takeIf { it.isNotBlank() } ?: "other"
            return MeetingNote(
                id = id,
                title = o.string("title")?.takeIf { it.isNotBlank() } ?: "Meeting",
                date = o.string("date").orEmpty(),
                start = o.text("start")?.takeIf { it.isNotBlank() },
                scope = o.string("scope").orEmpty(),
                kind = kind,
                kindTitle = o.string("kindTitle")?.takeIf { it.isNotBlank() } ?: humanize(kind),
                summary = summary,
                notes = notes,
                preview = o.string("preview")?.trim()?.takeIf { it.isNotEmpty() } ?: previewOf(summary.ifBlank { notes }),
            )
        }

        fun previewOf(markdown: String): String = markdown.lines()
            .map { it.trim().replace(Regex("^(#+|[-*+]|\\d+\\.|- \\[[ xX]])\\s+"), "").replace("**", "") }
            .filter { it.isNotEmpty() }.take(3).joinToString(" · ").take(240)

        /** The project of an entry id such as `alpha/meetings/2026-12-07-stand-up`. */
        fun scopeOf(id: String): String? = id.substringBefore("/meetings/", "").takeIf { it.isNotBlank() }

        /** The day a meeting's id starts with, as the Mac names meeting files. */
        fun dateOf(id: String): String? = Regex("^(\\d{4}-\\d{2}-\\d{2})").find(id.substringAfterLast('/'))?.value
    }
}

/** What to ask `meetings.notes` for. A null [scope] is every project; a null [kind] every kind. */
data class MeetingNotesFilter(
    val scope: String? = null,
    val kind: String? = null,
    val range: DayRange? = null,
    val query: String = "",
    val limit: Int = 300,
) {
    val narrowed: Boolean get() = kind != null || range != null || query.isNotBlank()

    fun params(): JsonObject = jsonOf(
        "scope" to scope,
        "kind" to kind,
        "from" to range?.from?.toString(),
        "to" to range?.to?.toString(),
        "query" to query.trim().takeIf { it.isNotEmpty() },
        "limit" to limit,
    )
}

/** `meetings.notes`'s answer: the kinds with notes (with their counts), the notes newest first, and how many there are. */
data class MeetingNotesPage(val kinds: List<MeetingNoteKind>, val notes: List<MeetingNote>, val total: Int) {
    /** The notes by day, newest day first, keeping the Mac's order within a day. */
    fun byDay(): List<Pair<String, List<MeetingNote>>> {
        val days = LinkedHashMap<String, MutableList<MeetingNote>>()
        notes.forEach { days.getOrPut(it.date.take(10)) { mutableListOf() }.add(it) }
        return days.map { it.key to it.value }
    }

    /**
     * The kind chips: the Mac's, and the one picked even when the dates or the search left none of it, so it can
     * still be unpicked.
     */
    fun chips(selected: String?): List<MeetingNoteKind> =
        if (selected == null || kinds.any { it.key == selected }) kinds
        else kinds + MeetingNoteKind(selected, humanize(selected), 0)

    companion object {
        fun parse(o: JsonObject): MeetingNotesPage {
            val notes = o.objects("notes").mapNotNull(MeetingNote::parse)
            return MeetingNotesPage(o.objects("kinds").mapNotNull(MeetingNoteKind::parse), notes, o.int("total") ?: notes.size)
        }
    }
}

object MeetingNotesApi {
    /** The notes for [filter], or null from a Mac older than meeting notes. */
    suspend fun load(filter: MeetingNotesFilter, call: suspend (String, JsonObject) -> JsonObject): MeetingNotesPage? = try {
        MeetingNotesPage.parse(call("meetings.notes", filter.params()))
    } catch (e: RemoteException) {
        if (!e.isUnknownMethod) throw e
        null
    }

    /** Whether the Mac has meeting notes, asking for as little as it can. */
    suspend fun supported(call: suspend (String, JsonObject) -> JsonObject): Boolean =
        load(MeetingNotesFilter(limit = 1), call) != null

    /**
     * One meeting's notes by its id: looked for on its day in its project when the id or the caller says which,
     * else by its title. [Lookup.note] is null for a meeting with nothing written yet.
     */
    suspend fun find(
        id: String, title: String, date: String?, scope: String?,
        call: suspend (String, JsonObject) -> JsonObject,
    ): Lookup {
        val day = (date ?: MeetingNote.dateOf(id))?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
        val filter = MeetingNotesFilter(
            scope = scope?.takeIf { it.isNotBlank() } ?: MeetingNote.scopeOf(id),
            range = day?.let { DayRange.of(it) },
            query = if (day == null) title else "",
        )
        val page = load(filter, call) ?: return Lookup(false, null)
        return Lookup(true, page.notes.firstOrNull { it.id == id })
    }

    data class Lookup(val supported: Boolean, val note: MeetingNote?)

    /** `meeting.notes.save` with only the parts that changed; null when nothing did. */
    fun saveParams(id: String, before: MeetingNote?, summary: String, notes: String): JsonObject? {
        val newSummary = summary.trim().takeIf { it != before?.summary.orEmpty() }
        val newNotes = notes.trim().takeIf { it != before?.notes.orEmpty() }
        if (newSummary == null && newNotes == null) return null
        return jsonOf("id" to id, "summary" to newSummary, "notes" to newNotes)
    }

    /** Saves and gives back the note as the Mac now has it (null when it sent none back). */
    suspend fun save(params: JsonObject, call: suspend (String, JsonObject) -> JsonObject): MeetingNote? =
        call("meeting.notes.save", params).obj("note")?.let(MeetingNote::parse)
}

/**
 * A day or a run of days picked on a calendar, as on the Mac: the first tap picks a day, a tap on another day makes
 * the run from one to the other, and the next tap starts again.
 */
data class DayRange(val from: LocalDate, val to: LocalDate) {
    val isDay: Boolean get() = from == to

    operator fun contains(day: LocalDate): Boolean = !day.isBefore(from) && !day.isAfter(to)

    /** "Mon 7 Dec" or "Mon 7 Dec – Fri 11 Dec"; the year only when it isn't this one. */
    fun label(today: LocalDate = LocalDate.now(), locale: Locale = Locale.getDefault()): String =
        if (isDay) dayLabel(from, today, locale) else "${dayLabel(from, today, locale)} – ${dayLabel(to, today, locale)}"

    /** Saved as "from..to" so the screen keeps it across rotation. */
    fun encode(): String = "$from..$to"

    companion object {
        fun of(from: LocalDate, to: LocalDate = from) = if (to.isBefore(from)) DayRange(to, from) else DayRange(from, to)

        fun tapping(day: LocalDate, current: DayRange?): DayRange =
            if (current == null || !current.isDay || current.from == day) of(day) else of(current.from, day)

        fun decode(s: String?): DayRange? {
            val parts = s?.split("..")?.takeIf { it.size == 2 } ?: return null
            return runCatching { of(LocalDate.parse(parts[0]), LocalDate.parse(parts[1])) }.getOrNull()
        }

        fun dayLabel(day: LocalDate, today: LocalDate = LocalDate.now(), locale: Locale = Locale.getDefault()): String =
            day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "EEE d MMM" else "EEE d MMM yyyy", locale))
    }
}

/** The weeks of a month for a calendar, starting on [firstDay]; days outside the month are null. */
object MonthGrid {
    fun weeks(month: YearMonth, firstDay: DayOfWeek): List<List<LocalDate?>> {
        val first = month.atDay(1)
        val lead = (first.dayOfWeek.value - firstDay.value + 7) % 7
        val cells = List<LocalDate?>(lead) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
        return cells.chunked(7).map { it + List(7 - it.size) { null } }
    }

    fun weekdays(firstDay: DayOfWeek): List<DayOfWeek> = (0L until 7L).map { firstDay.plus(it) }
}

/** A heading for a day in a list: Today, Yesterday, or the day written out. */
fun dayHeading(date: String, today: LocalDate = LocalDate.now(), locale: Locale = Locale.getDefault()): String {
    val day = runCatching { LocalDate.parse(date.take(10)) }.getOrNull() ?: return date.ifBlank { "No date" }
    return when (day) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "EEEE d MMMM" else "EEEE d MMMM yyyy", locale))
    }
}
