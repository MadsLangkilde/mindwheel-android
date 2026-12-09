package dk.langkilde.mindmill.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dk.langkilde.mindmill.remote.ConnectionState
import dk.langkilde.mindmill.remote.DayRange
import dk.langkilde.mindmill.remote.MeetingNote
import dk.langkilde.mindmill.remote.MeetingNotesApi
import dk.langkilde.mindmill.remote.MeetingNotesFilter
import dk.langkilde.mindmill.remote.MonthGrid
import dk.langkilde.mindmill.remote.Scopes
import dk.langkilde.mindmill.remote.dayHeading
import dk.langkilde.mindmill.remote.userMessage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/** Whether each Mac (by name and instance) has meeting notes; an older one answers `unknown_method`. */
object MeetingNotesSupport {
    val known = mutableStateMapOf<String, Boolean>()
}

/**
 * Whether the active Mac has meeting notes: null until known. Asks it once per Mac with the smallest request it can,
 * so places that lead to the notes stay hidden on a Mac older than them.
 */
@Composable
fun rememberMeetingNotesSupport(): Boolean? {
    val app = LocalApp.current
    val hello by app.connection.lastHello.collectAsState()
    val conn by app.connection.state.collectAsState()
    val key = hello?.let { "${it.name}|${it.instance?.id.orEmpty()}" } ?: return null
    val known = MeetingNotesSupport.known[key]
    LaunchedEffect(key, conn is ConnectionState.Connected) {
        if (known != null || conn !is ConnectionState.Connected) return@LaunchedEffect
        runCatching { MeetingNotesApi.supported { m, p -> app.call(m, p) } }.getOrNull()?.let { MeetingNotesSupport.known[key] = it }
    }
    return known
}

/** Records what a request learned about the active Mac's meeting notes. */
private fun learnSupport(app: dk.langkilde.mindmill.MindmillApp, supported: Boolean) {
    val hello = app.connection.lastHello.value ?: return
    MeetingNotesSupport.known["${hello.name}|${hello.instance?.id.orEmpty()}"] = supported
}

/** The way into meeting notes from Meetings, at the top. */
@Composable
fun MeetingNotesEntry(nav: Nav) {
    OutlinedCard(onClick = { nav.go(Screen.MeetingNotes) }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        ListRow(
            "Meeting notes",
            subtitle = "Every meeting's summary and notes, by type and date. Read and edit them.",
            leading = { IconBadge(Icons.AutoMirrored.Filled.Notes) },
            trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
            divider = false,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
    }
}

/**
 * Every meeting's summary and notes, newest first by day: filtered by kind (with counts), by a day or a run of days on
 * a calendar that folds out of the Dates chip, by search, and to this project or every one.
 */
@Composable
fun MeetingNotesScreen(nav: Nav) {
    val app = LocalApp.current
    val currentScope = rememberCurrentScope()
    val hello by app.connection.lastHello.collectAsState()
    var kind by rememberSaveable { mutableStateOf<String?>(null) }
    var rangeText by rememberSaveable { mutableStateOf<String?>(null) }
    val range = DayRange.decode(rangeText)
    var everyProject by rememberSaveable { mutableStateOf(false) }
    var datesOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var sentQuery by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(query) {
        if (query.isNotBlank()) delay(350)
        sentQuery = query
    }
    val filter = MeetingNotesFilter(scope = if (everyProject) null else currentScope, kind = kind, range = range, query = sentQuery)
    val (state, retry) = rememberLoad(trigger = filter) {
        NotesAnswer(MeetingNotesApi.load(filter) { m, p -> app.call(m, p) }.also { learnSupport(app, it != null) })
    }
    val page = state.value?.page
    val scopeTitles = hello?.scopes.orEmpty().associate { it.id to Scopes.label(it) }

    RefreshList(state.refreshing, retry) {
        item {
            SearchField(query, { query = it }, "Search meeting notes", Modifier.padding(top = 4.dp, bottom = 6.dp))
            ChipFlow {
                Choice("All", kind == null) { kind = null }
                page?.chips(kind)?.forEach { k ->
                    Choice(k.title, kind == k.key) { kind = if (kind == k.key) null else k.key }
                }
                FilterChip(
                    selected = range != null,
                    onClick = { datesOpen = !datesOpen },
                    label = { Text(range?.label() ?: "Dates") },
                    leadingIcon = { Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = { FoldChevron(datesOpen, Modifier.size(18.dp)) },
                )
                Choice("Every project", everyProject) { everyProject = !everyProject }
            }
            AnimatedVisibility(datesOpen, enter = CalmEnter, exit = CalmExit) {
                DateRangePanel(range, onChange = { rangeText = it?.encode() })
            }
            LoadStatus(state, retry)
        }
        if (state.value != null && page == null) {
            item {
                EmptyState("Meeting notes need a newer Mindmill on the Mac.", detail = "Update Mindmill on the Mac to read and edit them here.")
            }
            return@RefreshList
        }
        if (page == null) return@RefreshList
        if (page.notes.isEmpty()) {
            item {
                if (filter.narrowed) {
                    EmptyState("No notes match.", actionLabel = "Clear filters", onAction = {
                        kind = null; rangeText = null; query = ""
                    })
                } else {
                    EmptyState(
                        "No meeting notes.",
                        detail = if (everyProject) "Summaries and notes from meetings show here." else "Try Every project.",
                    )
                }
            }
            return@RefreshList
        }
        if (page.total > page.notes.size) {
            item {
                Text(
                    "The newest ${page.notes.size} of ${page.total}. Pick dates or a type to see others.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        page.byDay().forEach { (day, notes) ->
            item(key = "day:$day") {
                Text(
                    dayHeading(day), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 14.dp, bottom = 4.dp).semantics { heading() },
                )
            }
            items(notes, key = { "note:" + it.id }) { n ->
                MeetingNoteCard(n, scopeTitles[n.scope] ?: n.scope) {
                    nav.go(Screen.MeetingNote(n.id, n.title, n.date, n.scope))
                }
            }
        }
    }
}

private class NotesAnswer(val page: dk.langkilde.mindmill.remote.MeetingNotesPage?)

@Composable
private fun MeetingNoteCard(n: MeetingNote, scopeTitle: String, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(n.title, style = MaterialTheme.typography.titleMedium)
            Text(
                listOfNotNull(n.time, n.kindTitle, scopeTitle.takeIf { it.isNotBlank() }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
            if (n.preview.isNotBlank()) {
                Text(n.preview, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

/** The calendar under the Dates chip, with what is picked and Clear. */
@Composable
private fun DateRangePanel(range: DayRange?, onChange: (DayRange?) -> Unit) {
    var monthText by rememberSaveable { mutableStateOf((range?.to?.let(YearMonth::from) ?: YearMonth.now()).toString()) }
    val month = YearMonth.parse(monthText)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
            MonthCalendar(month, { monthText = it.toString() }, range, onTap = { onChange(DayRange.tapping(it, range)) })
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        range == null -> "Tap a day, then another to cover the days between."
                        range.isDay -> "${range.label()}. Tap another day for a range."
                        else -> range.label()
                    },
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                )
                if (range != null) TextButton(onClick = { onChange(null) }) { Text("Clear") }
            }
        }
    }
}

/** A month to pick days on: the picked run is shaded, its ends filled, today ringed. */
@Composable
fun MonthCalendar(month: YearMonth, onMonth: (YearMonth) -> Unit, range: DayRange?, onTap: (LocalDate) -> Unit) {
    val locale = Locale.getDefault()
    val firstDay = WeekFields.of(locale).firstDayOfWeek
    val today = LocalDate.now()
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onMonth(month.minusMonths(1)) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Month before")
            }
            Text(
                month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)).replaceFirstChar { it.titlecase(locale) },
                style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { onMonth(month.plusMonths(1)) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Month after")
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            MonthGrid.weekdays(firstDay).forEach { d ->
                Text(
                    d.getDisplayName(TextStyle.NARROW_STANDALONE, locale), style = MaterialTheme.typography.labelMedium,
                    color = cs.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
            }
        }
        MonthGrid.weeks(month, firstDay).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    Box(Modifier.weight(1f).heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                        if (day != null) {
                            val inRange = range != null && day in range
                            val end = range != null && (day == range.from || day == range.to)
                            if (range != null && inRange && !range.isDay) {
                                Box(
                                    Modifier.matchParentSize().padding(vertical = 4.dp)
                                        .background(cs.secondaryContainer, if (day == range.from) RightHalf else if (day == range.to) LeftHalf else NoShape),
                                )
                            }
                            Box(
                                Modifier.sizeIn(minWidth = 36.dp, minHeight = 36.dp)
                                    .background(if (end) cs.primary else androidx.compose.ui.graphics.Color.Transparent, CircleShape)
                                    .let { if (day == today && !end) it.border(1.dp, cs.primary, CircleShape) else it }
                                    .clickable { onTap(day) }
                                    .semantics {
                                        contentDescription = DayRange.dayLabel(day, today, locale)
                                        selected = inRange
                                    }
                                    .padding(6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    day.dayOfMonth.toString(), style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (day == today) FontWeight.SemiBold else null,
                                    color = when {
                                        end -> cs.onPrimary
                                        inRange -> cs.onSecondaryContainer
                                        else -> cs.onSurface
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private val NoShape = androidx.compose.ui.graphics.RectangleShape
private val RightHalf = androidx.compose.foundation.shape.RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50)
private val LeftHalf = androidx.compose.foundation.shape.RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50)

/**
 * One meeting's notes: its summary and the notes taken during it, as Markdown, and Edit to change them as plain text.
 * Save sends only what changed (`meeting.notes.save`); the rest of the meeting stays as it is.
 */
@Composable
fun MeetingNoteScreen(nav: Nav, id: String, title: String, date: String?, scope: String?) {
    val app = LocalApp.current
    val ui = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    val (state, retry) = rememberLoad(id, trigger = tick) {
        MeetingNotesApi.find(id, title, date, scope) { m, p -> app.call(m, p) }.also { learnSupport(app, it.supported) }
    }
    var saved by remember(id) { mutableStateOf<MeetingNote?>(null) }
    LaunchedEffect(state.value) { saved = null }
    val note = saved ?: state.value?.note
    var editing by rememberSaveable(id) { mutableStateOf(false) }
    var summary by rememberSaveable(id) { mutableStateOf("") }
    var notes by rememberSaveable(id) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val hello by app.connection.lastHello.collectAsState()
    val scopeTitle = hello?.scopes.orEmpty().firstOrNull { it.id == (note?.scope ?: scope) }?.let(Scopes::label) ?: note?.scope ?: scope

    fun startEditing() {
        summary = note?.summary.orEmpty()
        notes = note?.notes.orEmpty()
        editing = true
    }

    fun save() {
        val params = MeetingNotesApi.saveParams(id, note, summary, notes)
        if (params == null) {
            editing = false
            app.done("Nothing changed.")
            return
        }
        busy = true
        ui.launch {
            try {
                val back = MeetingNotesApi.save(params) { m, p -> app.call(m, p) }
                saved = back ?: (note ?: MeetingNote(id, title, date.orEmpty(), null, scope.orEmpty(), "other", "Other", "", "", ""))
                    .copy(summary = summary.trim(), notes = notes.trim())
                editing = false
                app.done("Saved the notes of ${back?.title ?: note?.title ?: title}.")
                app.bumpRefresh()
            } catch (e: Exception) {
                app.done(e.userMessage(), error = true)
            } finally {
                busy = false
            }
        }
    }

    ClearOnBack(editing && !busy) { editing = false }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        Text(note?.title ?: title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(vertical = 6.dp))
        val day = note?.date ?: date ?: MeetingNote.dateOf(id)
        Text(
            listOfNotNull(day?.let { dayHeading(it) }, note?.time, note?.kindTitle, scopeTitle?.takeIf { it.isNotBlank() }).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ChipFlow(Modifier.padding(top = 4.dp)) {
            TextButton(onClick = { nav.go(Screen.MeetingDetail(id, note?.title ?: title)) }) { Text("Open the meeting") }
        }
        LoadStatus(state, { saved = null; retry() })
        val looked = state.value ?: return@Column
        if (!looked.supported) {
            EmptyState("Meeting notes need a newer Mindmill on the Mac.", detail = "Update Mindmill on the Mac to edit them here.")
            return@Column
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 6.dp))
        if (editing) {
            SectionTitle("Summary")
            OutlinedTextField(summary, { summary = it }, enabled = !busy, minLines = 4, placeholder = { Text("What came of the meeting") },
                modifier = Modifier.fillMaxWidth())
            SectionTitle("Notes")
            OutlinedTextField(notes, { notes = it }, enabled = !busy, minLines = 6, placeholder = { Text("What was noted during it") },
                modifier = Modifier.fillMaxWidth())
            Text(
                "Markdown works: # headings, - lists, **bold**. The prep and the transcript stay as they are.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
            ChipFlow(Modifier.padding(top = 8.dp)) {
                Button(enabled = !busy, onClick = ::save) { Text(if (busy) "Saving…" else "Save") }
                OutlinedButton(enabled = !busy, onClick = { editing = false }) { Text("Cancel") }
            }
        } else {
            NotePart("Summary", note?.summary.orEmpty(), "No summary yet.", note?.title ?: title, nav, onEdit = ::startEditing)
            NotePart("Notes", note?.notes.orEmpty(), "No notes yet.", note?.title ?: title, nav, onEdit = ::startEditing)
        }
    }
}

@Composable
private fun NotePart(heading: String, markdown: String, empty: String, title: String, nav: Nav, onEdit: () -> Unit) {
    SectionTitle(heading, trailing = { TextButton(onClick = onEdit) { Text("Edit") } })
    if (markdown.isBlank()) {
        ListEmptyState(empty)
    } else {
        MarkdownWithDiagrams(markdown, title, nav)
    }
}
