package dk.langkilde.mindwheel.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import dk.langkilde.mindwheel.remote.int
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.remote.ConnectionState
import dk.langkilde.mindwheel.remote.OutsideSession
import dk.langkilde.mindwheel.remote.bool
import dk.langkilde.mindwheel.remote.jsonOf
import dk.langkilde.mindwheel.remote.obj
import dk.langkilde.mindwheel.remote.objects
import dk.langkilde.mindwheel.remote.string
import dk.langkilde.mindwheel.remote.text
import dk.langkilde.mindwheel.voice.NewSessionSpec
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate
import java.time.LocalTime

/** What Home's tiles share, loaded once for the whole dashboard. */
private class HomeData(
    val mode: Mode,
    val sessions: Loaded<List<SessionInfo>>,
    val all: List<SessionInfo>,
    val retrySessions: () -> Unit,
    val factories: Loaded<List<Factory>>,
    val retryFactories: () -> Unit,
    val waiting: List<SessionInfo>,
    val questions: List<Pair<Factory, Factory.FactoryQuestion>>,
) {
    val waitCount get() = waiting.size + questions.size
}

/**
 * A mode's Home: the Mac and project pickers, then the mode's tiles in a grid the user lays out. Edit (in the top bar,
 * or a long press on a tile) lets them drag tiles into place, resize or remove them, and add others.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(nav: Nav, mode: Mode) {
    val app = LocalApp.current
    val settings by app.settings.collectAsState()
    val phone = LocalPhone.current
    val instance = phone?.instance
    LaunchedEffect(settings.dashboard) {
        LayoutStore.migrate(settings.layouts, settings.dashboard)?.let { migrated ->
            app.updateSettings { it.copy(layouts = migrated, dashboard = "") }
        }
        if (LayoutStore.addOnce(settings.layouts, TileKind.STATISTICS) != null) {
            app.updateSettings { s -> LayoutStore.addOnce(s.layouts, TileKind.STATISTICS)?.let { s.copy(layouts = it) } ?: s }
        }
    }
    val layout = remember(settings.layouts, mode, instance) { LayoutStore.home(settings.layouts, mode, instance) }
    val editing = phone?.editingHome == mode
    fun save(l: DashboardLayout) = app.updateSettings { it.copy(layouts = LayoutStore.saveHome(it.layouts, instance, l)) }
    val data = rememberHomeData(mode, layout)
    var adding by rememberSaveable { mutableStateOf(false) }
    var optionsFor by rememberSaveable { mutableStateOf<String?>(null) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    val columns = Grid.columns(LocalNavContext.current.width)
    val list = rememberLazyListState()
    ScrollToTopEffect { list.animateScrollToItem(0) }

    RefreshList(data.sessions.refreshing, { data.retrySessions(); data.retryFactories(); app.bumpRefresh() }, state = list) {
        item(key = "pickers") {
            FlowRow(
                Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ScopePicker(compact = true) { nav.go(it) }
            }
        }
        item(key = "grid") {
            if (layout.tiles.isEmpty()) {
                ListEmptyState("No tiles on this Home. Edit, then Add tile, to put some here.")
            }
            TileGrid(
                tiles = layout.tiles.map { GridTile(it.kind, it.size) },
                columns = columns,
                frozen = LocalOffline.current,
                onLift = { phone?.setEditingHome(mode) },
                onMenu = if (editing) null else ({ k -> menuFor = k.id }),
                onMoved = { keys -> save(layout.copy(tiles = keys.mapNotNull { k -> layout.tiles.firstOrNull { it.kind == k } })) },
                background = { kind, lifted ->
                    val i = layout.indexOf(kind)
                    val o = layout.tiles.getOrNull(i)?.let(TileOptions::of) ?: TileOptions()
                    TileLook(o) {
                        TileBackground(
                            lifted, editing,
                            onClick = {
                                if (kind == TileKind.STATISTICS) optionsFor = kind.id
                                else tileScreen(kind, mode)?.let { phone?.open?.invoke(nav, it) ?: nav.go(it) }
                            },
                            actions = tileActions(layout, kind, i, ::save) + CustomAccessibilityAction("Customise") { optionsFor = kind.id; true },
                            label = kind.title,
                            style = o.style,
                        )
                    }
                },
            ) { kind ->
                val tile = layout.tiles.firstOrNull { it.kind == kind } ?: return@TileGrid
                val o = TileOptions.of(tile)
                TileLook(o) {
                    Box(Modifier.fillMaxSize()) {
                        TileView(
                            tile, rememberTileModel(tile, data, nav), o, editing,
                            onRemove = { save(layout.hide(kind)) },
                            onSize = { save(layout.cycleSize(kind)) },
                            onOpen = { tileScreen(kind, mode)?.let { phone?.open?.invoke(nav, it) ?: nav.go(it) } },
                            onOptions = { optionsFor = kind.id },
                        )
                        TileMenu(
                            open = menuFor == kind.id, tile = tile, onDismiss = { menuFor = null },
                            onCustomise = { menuFor = null; optionsFor = kind.id },
                            onEdit = { menuFor = null; phone?.setEditingHome(mode) },
                            onSize = { menuFor = null; save(layout.cycleSize(kind)) },
                            onRemove = { menuFor = null; save(layout.hide(kind)) },
                        )
                    }
                }
            }
        }
        if (editing) {
            item(key = "edit") {
                ChipFlow(Modifier.padding(top = 16.dp)) {
                    Button(onClick = { adding = true }) {
                        Icon(MwIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Add tile", modifier = Modifier.padding(start = 8.dp))
                    }
                    OutlinedButton(onClick = { nav.go(Screen.Customise) }) {
                        Icon(MwIcons.Filter, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Customise tabs…", modifier = Modifier.padding(start = 8.dp))
                    }
                }
                Text(
                    "Long-press a tile and drag it to move it. The others make room.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        item(key = "nearby") { NearbyMindWheels(nav) }
    }
    optionsFor?.let { id -> layout.tiles.firstOrNull { it.kind.id == id } }?.let { tile ->
        TileOptionsSheet(tile, data, nav, onSave = { o -> save(layout.withOptions(tile.kind, o)) }, onDismiss = { optionsFor = null })
    }
    if (adding) {
        AddTileSheet(
            layout, data, nav,
            hasGoals = phone?.structure?.sections(Mode.PLAN)?.any { it.id == "goals" } != false,
            onAdd = { kind, size -> save(layout.add(kind, size)) },
            onReset = { app.updateSettings { it.copy(layouts = LayoutStore.resetHome(it.layouts, instance, mode)) } },
            onDismiss = { adding = false },
        )
    }
}

@Composable
private fun rememberHomeData(mode: Mode, layout: DashboardLayout): HomeData {
    val app = LocalApp.current
    val (sessions, retrySessions) = rememberSessions()
    val all = SessionGroups.withOverrides(sessions.value.orEmpty(), SessionArchive.overrides).filter { it.id !in SessionArchive.gone }
    val scopeId = rememberCurrentScope()
    val factoryTick = rememberEventTick("factory.changed", "session.changed", gapMs = 3_000)
    val wantsFactories = mode == Mode.BUILD && (TileKind.FACTORIES in layout || TileKind.NEEDS_YOU in layout)
    val (factories, retryFactories) = rememberLoad(scopeId, wantsFactories, trigger = factoryTick) {
        if (wantsFactories) loadFactories(app, scopeId) else emptyList()
    }
    val waiting = DashboardSessions.needsYou(all)
        .filter { (it.space == "build") == (mode == Mode.BUILD) }
        .filter { app.notNow["session-${it.id}"] != NeedsYou.fingerprint(it.updated) }
    val questions = if (mode != Mode.BUILD) emptyList() else factories.value.orEmpty().flatMap { f -> f.questions.map { f to it } }
        .filter { (_, q) -> app.notNow["question-${q.id}"] == null }
    return HomeData(mode, sessions, all, retrySessions, factories, retryFactories, waiting, questions)
}

/** The screen a tile opens when tapped. */
private fun tileScreen(kind: TileKind, mode: Mode): Screen? = when (kind) {
    TileKind.NEEDS_YOU -> Screen.Sessions(mode.id, SessionFilter.NEEDS_YOU.id)
    TileKind.ASK -> Screen.NewSession(mode.id)
    TileKind.USAGE -> Screen.Usage
    TileKind.CONNECTION -> Screen.Connection
    TileKind.RECENT_PLAN -> Screen.Sessions(Mode.PLAN.id)
    TileKind.FACTS -> Screen.FactsToApprove
    TileKind.TODAY -> Screen.Meetings
    TileKind.FOLLOWUPS -> Screen.Followups()
    TileKind.REMINDERS -> REMINDERS
    TileKind.GOALS -> GOALS
    TileKind.MEETING_NOTES -> Screen.MeetingNotes
    TileKind.WORKING -> Screen.Sessions(Mode.BUILD.id, SessionFilter.WORKING.id)
    TileKind.FACTORIES -> Screen.Factories
    TileKind.PULL_REQUESTS -> Screen.PullRequests
    TileKind.MY_WORK -> Screen.MyWork
    TileKind.LATEST_BUILD -> Screen.Test
    TileKind.BACKLOG -> Screen.Backlog
    TileKind.OUTSIDE -> Screen.Sessions(Mode.BUILD.id)
    TileKind.STATISTICS -> null
}

private val REMINDERS = Screen.ActionView("Reminders", "reminders.list", "Reminders and Goals", listOf("reminder", "list"), "Your open reminders.")
private val GOALS = Screen.ActionView("Goals", "goals.list", "Reminders and Goals", listOf("goal", "list"), "Your goals, and how they are going.")

/** Screen readers move, resize and remove a tile with these instead of dragging. */
private fun tileActions(layout: DashboardLayout, kind: TileKind, i: Int, save: (DashboardLayout) -> Unit): List<CustomAccessibilityAction> = listOfNotNull(
    CustomAccessibilityAction("Move earlier") { save(layout.move(i, i - 1)); true }.takeIf { i > 0 },
    CustomAccessibilityAction("Move later") { save(layout.move(i, i + 1)); true }.takeIf { i < layout.tiles.lastIndex },
    CustomAccessibilityAction("Remove from Home") { save(layout.hide(kind)); true },
) + kind.sizes.filter { s -> layout.tiles.getOrNull(i)?.size != s }.map { s ->
    CustomAccessibilityAction("Make ${s.title.lowercase()}") { save(layout.resize(kind, s)); true }
}

/**
 * A tile's card at its full cell: glass, glass washed in the tile's colour, or solid ([style]); while editing, a little
 * more lift; while being dragged, a faint glow in the accent.
 */
@Composable
fun TileBackground(
    lifted: Boolean,
    editing: Boolean,
    onClick: () -> Unit,
    actions: List<CustomAccessibilityAction> = emptyList(),
    label: String = "",
    style: TileStyle = TileStyle.GLASS,
) {
    val shape = MaterialTheme.shapes.extraLarge
    val look = when (style) {
        TileStyle.GLASS -> GlassLook.GLASS
        TileStyle.TINTED -> GlassLook.TINTED
        TileStyle.SOLID -> GlassLook.SOLID
    }
    Box(
        Modifier.fillMaxSize().glass(shape, lifted = lifted || editing, glow = lifted, look = look, tint = MaterialTheme.colorScheme.primary)
            .clickable(enabled = !editing, onClick = onClick)
            .semantics {
                if (actions.isNotEmpty()) customActions = actions
                if (label.isNotEmpty()) contentDescription = label
            },
    )
}

private fun tileIcon(kind: TileKind, filled: Boolean = false): ImageVector {
    val name = when (kind) {
        TileKind.NEEDS_YOU -> "needs-you"
        TileKind.WORKING -> "working"
        TileKind.CONNECTION -> "connection"
        TileKind.RECENT_PLAN -> "sessions"
        TileKind.MY_WORK -> "my-work"
        TileKind.LATEST_BUILD -> "test"
        TileKind.STATISTICS -> "statistics"
        TileKind.PULL_REQUESTS -> "pull-request"
        TileKind.MEETING_NOTES -> "meeting-notes"
        TileKind.OUTSIDE -> "outside-sessions"
        TileKind.FOLLOWUPS -> "follow-ups"
        TileKind.FACTORIES -> "factory"
        else -> sectionIconName(kind.id)
    }
    return (if (filled) MwIcons.named("$name-fill") else null) ?: MwIcons.named(name) ?: MwIcons.Note
}

/**
 * A line a tile lists: a dot or a short lead (a time), a title, a second line, and inline actions on a large tile.
 * [live]: the dot breathes (it runs now). [since]: time spent so far, ticking at the end (Unix seconds). [trailing]: a
 * small chip at the end (how long it has waited). [progress]: a thin line under it, 0 to 1. [icon]: a status icon in
 * place of the dot.
 */
private class TileRow(
    val key: String,
    val title: String,
    val detail: String? = null,
    val dot: Color? = null,
    val lead: String? = null,
    val onClick: (() -> Unit)? = null,
    val actions: (@Composable () -> Unit)? = null,
    val live: Boolean = false,
    val since: Double? = null,
    val trailing: String? = null,
    val progress: Float? = null,
    val icon: ImageVector? = null,
) {
    fun withoutActions() = TileRow(key, title, detail, dot, lead, null, null, live, since, trailing, progress, icon)
}

/** What a tile's visual looks like while nothing is loaded yet, so the skeleton has its shape. */
private enum class VizShape { NONE, RING, BAR, STRIP, SPARK, GAUGE, TIMELINE }

/**
 * What a tile shows, the same data drawn three ways: [number] and [label] on a small tile (and the number beside the
 * title on the others), [rows] on wide and large ones. [loaded] false: never loaded yet, so a skeleton in the tile's
 * shape. [body] replaces the rows for tiles that are not lists (Ask MindWheel). The tile's own look, for the visuals in
 * [own] (its default one unless it says more): small tiles add [corner] beside the icon or [strip] across, above the
 * number; wide and large ones draw [visual] above their rows. Any other visual the user picks is drawn from [viz].
 */
private class TileModel(
    val number: String?,
    val label: String,
    val tone: Color? = null,
    val rows: List<TileRow> = emptyList(),
    val total: Int = rows.size,
    val loaded: Boolean = true,
    val empty: String = "",
    val calm: Boolean = false,
    val error: String? = null,
    val retry: (() -> Unit)? = null,
    val body: (@Composable (TileSize) -> Unit)? = null,
    val corner: (@Composable () -> Unit)? = null,
    val strip: (@Composable () -> Unit)? = null,
    val visual: (@Composable (TileSize) -> Unit)? = null,
    val shape: VizShape = VizShape.NONE,
    /** Rows to show at most, when fewer than the size allows (the visual takes the room). */
    val maxRows: Int? = null,
    /** Shows the visual even with no rows (an empty list's calm line goes under it). */
    val visualWhenEmpty: Boolean = true,
    /** The visual is the whole tile: it gets all the room under the title and fits itself to it (no rows). */
    val fills: Boolean = false,
    /** The numbers behind the tile, for whichever visual the user picks. */
    val viz: VizData = VizData(),
    /** The visuals [corner], [strip] and [visual] draw; null: the tile's default one. */
    val own: Set<TileVisual>? = null,
)

/**
 * A tile's inside at its fixed size: small, wide and large each drawn their own way, in the visual its options pick
 * ([TileOptions.visualFor]); in edit mode, remove, options and size first.
 */
@Composable
private fun TileView(tile: Tile, m: TileModel, o: TileOptions, editing: Boolean, onRemove: () -> Unit, onSize: () -> Unit, onOpen: () -> Unit, onOptions: (() -> Unit)? = null) {
    val visual = o.visualFor(tile.kind)
    val own = visual == null || visual in (m.own ?: setOfNotNull(TileVisuals.default(tile.kind)))
    val compact = o.density == TileDensity.COMPACT
    Column(Modifier.fillMaxSize().padding(horizontal = if (compact) 12.dp else 16.dp, vertical = if (compact) 10.dp else 14.dp)) {
        if (editing) EditBar(tile, onRemove, onSize, onOptions)
        when (tile.size) {
            TileSize.SMALL -> SmallBody(tile.kind, m, editing, visual, own, o)
            TileSize.WIDE, TileSize.LARGE -> {
                val numberIsVisual = !own && (visual == TileVisual.NUMBER || visual == TileVisual.SPARK || visual == TileVisual.GAUGE || visual == TileVisual.RING)
                if (!editing) TitleRow(tile.kind, m, o, showNumber = !numberIsVisual)
                val body = m.body
                val generic = visual?.takeIf { !own && body == null && m.loaded && m.error == null }
                val filling = if (own) m.visual?.takeIf { m.fills && m.loaded && m.error == null && m.body == null } else null
                val rowsMax = o.rows ?: minOf(TileVisuals.defaultRows(tile.size), m.maxRows ?: Int.MAX_VALUE)
                when {
                    filling != null -> Box(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) { filling(tile.size) }
                    generic != null && generic != TileVisual.LIST && (!generic.band || m.rows.isEmpty()) ->
                        Box(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) { GenericVisual(generic, m.viz, tile.size, m.number, m.label, fill = generic.band) }
                    else -> Column(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) {
                        val ownVisual = m.visual
                        when {
                            body != null -> {}
                            !m.loaded && m.shape != VizShape.NONE -> VizSkeleton(m.shape, tile.size)
                            generic != null && generic.band -> GenericVisual(generic, m.viz, tile.size, m.number, m.label)
                            own && m.loaded && ownVisual != null && (m.visualWhenEmpty || m.rows.isNotEmpty()) && m.error == null -> ownVisual(tile.size)
                        }
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            when {
                                body != null -> body(tile.size)
                                !m.loaded -> SkeletonLines(if (m.shape == VizShape.NONE) TileMetrics.lines(tile.size) else 1, twoLine = tile.size == TileSize.LARGE)
                                m.error != null && m.rows.isEmpty() -> TileProblem(m.error, m.retry)
                                m.rows.isEmpty() -> if (m.empty.isNotBlank()) CalmLine(m.empty, m.calm)
                                else -> FitRows(
                                    if (editing) m.rows.map { it.withoutActions() } else m.rows,
                                    rowsMax, m.total,
                                    compact = tile.size == TileSize.WIDE || compact,
                                    alwaysFooter = tile.size == TileSize.LARGE,
                                ) { hidden ->
                                    if (tile.size == TileSize.LARGE) {
                                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                            TextButton(onClick = onOpen, enabled = !editing, contentPadding = PaddingValues(start = 8.dp, end = 0.dp)) {
                                                Text("See all", style = MaterialTheme.typography.labelLarge)
                                                Icon(MwIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    } else if (hidden > 0) {
                                        Text("+$hidden more", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The skeleton of a visual that hasn't loaded, in the visual's own shape. */
@Composable
private fun VizSkeleton(shape: VizShape, size: TileSize) {
    val large = size == TileSize.LARGE
    Box(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        when (shape) {
            VizShape.RING, VizShape.GAUGE -> ShimmerBox(Modifier.size(if (large) 96.dp else 52.dp), CircleShape)
            VizShape.BAR, VizShape.TIMELINE -> ShimmerBox(Modifier.fillMaxWidth().height(12.dp), RoundedCornerShape(6.dp))
            VizShape.STRIP -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(10) { ShimmerBox(Modifier.size(if (large) 22.dp else 16.dp), RoundedCornerShape(4.dp)) }
            }
            VizShape.SPARK -> ShimmerBox(Modifier.fillMaxWidth().height(if (large) 120.dp else 44.dp), RoundedCornerShape(8.dp))
            VizShape.NONE -> {}
        }
    }
}

/** Remove, the tile's options (a gear) and the size control, which cycles small → wide → large. */
@Composable
private fun EditBar(tile: Tile, onRemove: () -> Unit, onSize: () -> Unit, onOptions: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onRemove, modifier = Modifier.size(32.dp).offset(x = (-6).dp)) {
            Icon(MwIcons.CloseFill, contentDescription = "Remove ${tile.kind.title}", tint = MaterialTheme.colorScheme.error)
        }
        if (tile.size == TileSize.SMALL) Spacer(Modifier.weight(1f))
        else Text(tile.kind.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 6.dp))
        if (onOptions != null) {
            IconButton(onClick = onOptions, modifier = Modifier.size(32.dp)) {
                Icon(MwIcons.Settings, contentDescription = "Customise ${tile.kind.title}", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            }
        }
        Row(
            Modifier.height(30.dp).glass(CircleShape).clickable(onClick = onSize).padding(horizontal = 10.dp)
                .semantics { contentDescription = "Size: ${tile.size.title}. Change to ${tile.kind.nextSize(tile.size).title.lowercase()}" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(MwIcons.DragHandle, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
            if (tile.size != TileSize.SMALL || onOptions == null) {
                Text(tile.size.title, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 4.dp), maxLines = 1)
            }
        }
    }
}

private val NumberStyle: TextStyle
    @Composable get() = TileNumberStyle

/** A tile's icon in its colour, on a soft tinted square. */
@Composable
private fun TileIcon(kind: TileKind) {
    val accent = MaterialTheme.colorScheme.primary
    Box(Modifier.size(30.dp).background(accent.copy(alpha = 0.13f), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
        Icon(tileIcon(kind, filled = true), contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
    }
}

/** Small: the icon top left (its mini visual beside it, or across above the number), one big number, a one-line label. */
@Composable
private fun ColumnScope.SmallBody(kind: TileKind, m: TileModel, editing: Boolean, visual: TileVisual?, own: Boolean, o: TileOptions) {
    val mini = if (own || visual == null) null else GenericMini(visual, m.viz)
    val corner = if (own) m.corner else mini?.takeIf { visual?.inCorner() == true }
    val strip = if (own) m.strip else mini?.takeIf { visual?.inCorner() != true }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        if (editing) Text(kind.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(top = 6.dp))
        else {
            TileIcon(kind)
            Spacer(Modifier.weight(1f))
        }
        if (m.loaded && !editing) corner?.let { Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { it() } }
    }
    Spacer(Modifier.weight(1f))
    if (!m.loaded) {
        if (m.shape == VizShape.STRIP || m.shape == VizShape.SPARK || m.shape == VizShape.BAR || m.shape == VizShape.TIMELINE) {
            ShimmerBox(Modifier.padding(bottom = 10.dp).fillMaxWidth().height(14.dp), RoundedCornerShape(4.dp))
        }
        ShimmerBox(Modifier.size(width = 56.dp, height = 34.dp), RoundedCornerShape(8.dp))
        ShimmerBox(Modifier.padding(top = 8.dp).size(width = 88.dp, height = 10.dp))
        return
    }
    strip?.let { Box(Modifier.fillMaxWidth().height(22.dp).padding(bottom = 6.dp)) { it() } }
    Column(Modifier.clearAndSetSemantics { contentDescription = "${kind.title}: ${m.number ?: ""} ${m.label}" }) {
        RollingNumber(m.number ?: "–", NumberStyle, m.tone ?: MaterialTheme.colorScheme.onSurface)
        if (o.subtitle) FitText(m.label, MaterialTheme.typography.bodySmall, MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Wide and large: the icon and title (its subtitle under it), with the number on the right. */
@Composable
private fun TitleRow(kind: TileKind, m: TileModel, o: TileOptions, showNumber: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TileIcon(kind)
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(kind.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() })
            if (o.subtitle && m.loaded && m.label.isNotBlank() && m.body == null) {
                Text(m.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (showNumber && m.loaded && m.number != null && m.body == null) {
            RollingNumber(m.number, MaterialTheme.typography.headlineSmall.copy(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Normal, fontFeatureSettings = "tnum"),
                m.tone ?: MaterialTheme.colorScheme.onSurface, Modifier.padding(start = 8.dp), fit = false)
        }
    }
}

/** Long press on a tile: customise it, resize or remove it, or edit the whole Home. */
@Composable
private fun TileMenu(open: Boolean, tile: Tile, onDismiss: () -> Unit, onCustomise: () -> Unit, onEdit: () -> Unit, onSize: () -> Unit, onRemove: () -> Unit) {
    GlassDropdownMenu(expanded = open, onDismissRequest = onDismiss) {
        androidx.compose.material3.DropdownMenuItem(text = { Text("Customise…") }, leadingIcon = { Icon(MwIcons.Settings, null, Modifier.size(20.dp)) }, onClick = onCustomise)
        androidx.compose.material3.DropdownMenuItem(text = { Text("Make ${tile.kind.nextSize(tile.size).title.lowercase()}") }, leadingIcon = { Icon(MwIcons.DragHandle, null, Modifier.size(20.dp)) }, onClick = onSize)
        androidx.compose.material3.DropdownMenuItem(text = { Text("Edit Home") }, leadingIcon = { Icon(MwIcons.Edit, null, Modifier.size(20.dp)) }, onClick = onEdit)
        androidx.compose.material3.DropdownMenuItem(
            text = { Text("Remove from Home", color = MaterialTheme.colorScheme.error) },
            leadingIcon = { Icon(MwIcons.Trash, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.error) }, onClick = onRemove,
        )
    }
}

@Composable
private fun SkeletonLines(n: Int, twoLine: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(if (twoLine) 14.dp else 10.dp), modifier = Modifier.padding(top = 4.dp).semantics { contentDescription = "Loading" }) {
        repeat(n) { i ->
            Column {
                ShimmerBox(Modifier.fillMaxWidth(if (i % 2 == 0) 0.8f else 0.62f).height(11.dp))
                if (twoLine) ShimmerBox(Modifier.padding(top = 6.dp).fillMaxWidth(0.4f).height(8.dp))
            }
        }
    }
}

@Composable
private fun CalmLine(text: String, calm: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
        if (calm) Icon(MwIcons.SuccessFill, contentDescription = null, tint = extras.done.dot, modifier = Modifier.padding(end = 8.dp).size(16.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TileProblem(text: String, retry: (() -> Unit)?) {
    Column {
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (retry != null) TextButton(onClick = retry, contentPadding = PaddingValues(horizontal = 0.dp)) { Text("Retry") }
    }
}

/**
 * The rows that fit in the tile's fixed height, at most [max], and under them the footer ("+N more", or "See all" when
 * [alwaysFooter]) with how many didn't show. Nothing grows the tile.
 */
@Composable
private fun FitRows(rows: List<TileRow>, max: Int, total: Int, compact: Boolean, alwaysFooter: Boolean, footer: @Composable (hidden: Int) -> Unit) {
    // Rows that leave (an answered question) fold away while the rest move up; new ones slide in.
    val shown = rememberShown(rows.take(max), { it.key })
    SubcomposeLayout(Modifier.fillMaxSize()) { c ->
        val loose = Constraints(maxWidth = c.maxWidth)
        val footerHeight = subcompose("footer-size") { footer(1) }.maxOfOrNull { it.measure(loose).height } ?: 0
        val placed = mutableListOf<Placeable>()
        var used = 0
        var counted = 0
        for (s in shown) {
            val ps = subcompose("row-${s.key}") {
                androidx.compose.animation.AnimatedVisibility(s.state, Modifier.animatePlacement(), enter = ItemEnter, exit = ItemExit) { TileRowView(s.item, compact) }
            }.map { it.measure(loose) }
            val h = ps.sumOf { it.height }
            val staying = s.state.targetState
            val needsFooter = alwaysFooter || total - (counted + if (staying) 1 else 0) > 0
            if (used + h + (if (needsFooter) footerHeight else 0) > c.maxHeight) break
            placed += ps
            used += h
            if (staying) counted++
        }
        val hidden = (total - counted).coerceAtLeast(0)
        val foot = if (alwaysFooter || hidden > 0) subcompose("footer") { footer(hidden) }.map { it.measure(loose) } else emptyList()
        layout(c.maxWidth, c.maxHeight) {
            var y = 0
            placed.forEach { it.place(0, y); y += it.height }
            foot.forEach { it.place(0, c.maxHeight - it.height) }
        }
    }
}

/**
 * As many of [items] as fit the room, top-aligned, with [footer] (told how many didn't fit) always at the bottom: a
 * visual that fills a tile keeps whole pieces and never cuts one off.
 */
@Composable
private fun FitColumn(items: List<@Composable () -> Unit>, gap: androidx.compose.ui.unit.Dp, footer: @Composable (hidden: Int) -> Unit) {
    SubcomposeLayout(Modifier.fillMaxSize()) { c ->
        val loose = Constraints(maxWidth = c.maxWidth)
        val g = gap.roundToPx()
        val footerHeight = subcompose("footer-size") { footer(1) }.maxOfOrNull { it.measure(loose).height } ?: 0
        val placed = mutableListOf<List<Placeable>>()
        var used = 0
        for ((i, item) in items.withIndex()) {
            val ps = subcompose("item-$i") { item() }.map { it.measure(loose) }
            val h = ps.sumOf { it.height } + if (placed.isEmpty()) 0 else g
            if (placed.isNotEmpty() && used + h + g + footerHeight > c.maxHeight) break
            placed += ps
            used += h
        }
        val foot = subcompose("footer") { footer(items.size - placed.size) }.map { it.measure(loose) }
        layout(c.maxWidth, c.maxHeight) {
            var y = 0
            placed.forEach { ps -> ps.forEach { it.place(0, y); y += it.height }; y += g }
            foot.forEach { it.place(0, c.maxHeight - it.height) }
        }
    }
}

@Composable
private fun TileRowView(r: TileRow, compact: Boolean) {
    val click = r.onClick
    Column(
        Modifier.fillMaxWidth().let { if (click != null && !compact) it.clip(RoundedCornerShape(10.dp)).clickable(onClick = click) else it }
            .padding(vertical = if (compact) 3.dp else 5.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = if (compact) Alignment.CenterVertically else Alignment.Top) {
            when {
                r.lead != null -> Text(r.lead, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.widthIn(min = 44.dp).padding(end = 8.dp, top = if (compact) 0.dp else 1.dp))
                r.icon != null -> Icon(r.icon, contentDescription = null, tint = r.dot ?: MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp, top = if (compact) 0.dp else 1.dp).size(16.dp))
                r.dot != null && r.live -> PulsingDot(r.dot, Modifier.padding(end = 4.dp), size = 6.dp)
                r.dot != null -> GlowDot(r.dot, Modifier.padding(end = 4.dp), size = 6.dp)
            }
            Column(Modifier.weight(1f)) {
                if (compact) {
                    Text(
                        buildAnnotatedString {
                            append(r.title)
                            r.detail?.takeIf { it.isNotBlank() }?.let {
                                withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) { append("  ·  $it") }
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Text(r.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    r.detail?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    r.actions?.let { Box(Modifier.padding(top = 4.dp)) { it() } }
                }
            }
            r.since?.let { Ticking(it, Modifier.padding(start = 8.dp)) }
            r.trailing?.let { AgeChip(it, Modifier.padding(start = 8.dp)) }
        }
        r.progress?.let { p ->
            val color = r.dot ?: MaterialTheme.colorScheme.primary
            ProgressLine(p, color, Modifier.padding(top = 4.dp, start = if (r.dot != null) 17.dp else 0.dp).fillMaxWidth().height(3.dp))
        }
    }
}

/** How long something has run, ticking every second while its mode is on screen. */
@Composable
private fun Ticking(since: Double, modifier: Modifier = Modifier) {
    val live = rememberLive()
    var now by remember { mutableStateOf(System.currentTimeMillis() / 1000.0) }
    LaunchedEffect(since, live) {
        while (live) {
            now = System.currentTimeMillis() / 1000.0
            kotlinx.coroutines.delay(1_000)
        }
    }
    Text(
        TileSummary.elapsed((now - since).toLong()), style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = modifier,
    )
}

/** A small rounded chip: how long something has waited. */
@Composable
private fun AgeChip(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
        modifier = modifier.background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f), CircleShape).padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

/** A thin line filled to [fraction], growing in. */
@Composable
private fun ProgressLine(fraction: Float, color: Color, modifier: Modifier) {
    val morph = rememberMorph(listOf(fraction.coerceIn(0f, 1f)))
    val track = chartTrack()
    androidx.compose.foundation.Canvas(modifier) {
        val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        drawRoundRect(color, size = androidx.compose.ui.geometry.Size(size.width * morph.at(0), size.height), cornerRadius = r)
    }
}

/** Every tile's data, the same for all three sizes. */
@Composable
private fun rememberTileModel(tile: Tile, data: HomeData, nav: Nav): TileModel = when (tile.kind) {
    TileKind.NEEDS_YOU -> needsYouModel(data, nav)
    TileKind.ASK -> askModel(data, nav)
    TileKind.USAGE -> usageModel()
    TileKind.CONNECTION -> connectionModel()
    TileKind.RECENT_PLAN -> recentPlanModel(data, nav)
    TileKind.FACTS -> factsModel(nav)
    TileKind.TODAY -> todayModel(nav)
    TileKind.FOLLOWUPS -> followupsModel()
    TileKind.REMINDERS -> remindersModel(nav)
    TileKind.GOALS -> goalsModel(nav)
    TileKind.MEETING_NOTES -> meetingNotesModel(nav)
    TileKind.WORKING -> workingModel(data, nav)
    TileKind.FACTORIES -> factoriesModel(tile, data, nav)
    TileKind.PULL_REQUESTS -> pullRequestsModel(nav)
    TileKind.MY_WORK -> workItemsModel(nav, mine = true)
    TileKind.LATEST_BUILD -> latestBuildModel(tile, nav)
    TileKind.BACKLOG -> workItemsModel(nav, mine = false)
    TileKind.OUTSIDE -> outsideModel(nav)
    TileKind.STATISTICS -> statisticsModel(tile, data)
}

private fun <T> Loaded<T>.problem(): String? = error?.takeIf { value == null }

private fun nowSeconds() = System.currentTimeMillis() / 1000.0

/** A chart's legend: a dot in each colour with its name and number; wraps whole. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend(items: List<Triple<Color, String, Int>>, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items.forEach { (c, name, n) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).background(c, CircleShape))
                Text("$name $n", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp), maxLines = 1)
            }
        }
    }
}

/** A small caption under or beside a chart. */
@Composable
private fun Caption(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
        overflow = TextOverflow.Ellipsis, modifier = modifier)
}

private fun waitIcon(k: WaitKinds.Kind): ImageVector = when (k) {
    WaitKinds.Kind.QUESTION -> MwIcons.Question
    WaitKinds.Kind.REFUSAL -> MwIcons.Refusal
    WaitKinds.Kind.WORK_ITEM -> MwIcons.WorkItem
    WaitKinds.Kind.FACTORY -> MwIcons.Factory
}

/**
 * What waits for the user: the one number in the accent on Home, what kinds wait as a small stack of icons, and how
 * long the oldest has waited. A calm line when nothing does, so the layout doesn't jump.
 */
@Composable
private fun needsYouModel(data: HomeData, nav: Nav): TileModel {
    val n = data.waitCount
    val accent = extras.needsYou.dot
    val now = nowSeconds()
    val waits = data.waiting.map { WaitKinds.Waiting(WaitKinds.kindOf(it.state, it.trackerAsk != null), it.updated) } +
        data.questions.map { WaitKinds.Waiting(WaitKinds.Kind.FACTORY, 0.0) }
    val counts = WaitKinds.counts(waits)
    val kinds = counts.map { (k, c) -> waitIcon(k) to c }
    val oldest = WaitKinds.oldest(waits)?.let { "oldest ${TileSummary.age(it, now)}" }
    val said = counts.joinToString(", ") { (k, c) -> "$c ${k.title}" + if (c == 1) "" else "s" }
    val waitColors = paletteOf(listOf(accent, MaterialTheme.colorScheme.error, extras.waiting.dot, extras.running.dot))
    val viz = VizData(
        count = n, said = said.ifBlank { "Nothing waits for you" },
        parts = WaitKinds.Kind.entries.mapIndexed { i, k -> VizPart(k.title.replaceFirstChar { it.uppercase() } + "s", waits.count { it.kind == k }, waitColors[i]) },
    )
    val rows = data.waiting.map { s ->
        TileRow(
            "s-${s.id}", s.title,
            s.trackerAsk?.line ?: s.question?.text?.takeIf { it.isNotBlank() } ?: s.waitsFor ?: if (s.asksArchive) "Asks to be archived." else SessionGroups.stateTitle(s.state),
            dot = accent, onClick = { nav.go(Screen.SessionChat(s.id, s.title)) }, actions = { SessionWaitActions(s, nav) },
            trailing = s.updated.takeIf { it > 0 }?.let { TileSummary.age(it, now) },
        )
    } + data.questions.map { (f, q) ->
        TileRow(
            "q-${q.id}", f.name + (q.workItem?.let { " · #$it" } ?: ""), q.text, dot = accent,
            onClick = { nav.go(q.workItem?.let { Screen.FactoryItem(f.id, it, f.name) } ?: Screen.FactoryBoard(f.id, f.name)) },
            actions = { QuestionActions(q) },
        )
    }
    return TileModel(
        number = if (n == 0) "✓" else "$n", label = if (n == 0) "nothing waits" else oldest ?: if (n == 1) "waits for you" else "wait for you",
        tone = if (n > 0) accent else extras.done.dot, rows = rows, loaded = data.sessions.value != null,
        empty = "Nothing waits for you", calm = true, error = data.sessions.problem(), retry = data.retrySessions, viz = viz,
        corner = if (kinds.isEmpty()) null else ({
            Box(Modifier.clearAndSetSemantics { contentDescription = said }) { KindStack(kinds.take(3), accent, size = 22.dp) }
        }),
        visual = if (kinds.isEmpty()) null else ({ size ->
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).clearAndSetSemantics { contentDescription = listOfNotNull(said, oldest).joinToString(", ") },
                verticalAlignment = Alignment.CenterVertically) {
                KindStack(kinds, accent, size = if (size == TileSize.LARGE) 30.dp else 24.dp)
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(said, style = MaterialTheme.typography.labelMedium)
                    oldest?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }),
    )
}

/** Answer a waiting session right on the tile: its options, Dismiss; a refused one Allow, Always Allow or Not now. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionWaitActions(s: SessionInfo, nav: Nav) {
    val app = LocalApp.current
    val key = "session-${s.id}"
    var busy by remember(s.id, s.updated) { mutableStateOf(false) }
    val alwaysAllow = rememberAlwaysAllow()
    fun run(block: suspend () -> Boolean) {
        busy = true
        app.scope.launch {
            try {
                if (block()) app.notNow[key] = NeedsYou.fingerprint(s.updated)
            } catch (e: Exception) {
                app.notSent(e)
            } finally {
                busy = false
            }
        }
    }
    if (busy) {
        Loading(text = "Sending…")
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (s.state == "blocked") {
            SmallAction("Allow for this session", primary = true) { run { app.runAndReport("session.allow", jsonOf("id" to s.id))?.ok == true } }
            if (alwaysAllow.offered) SmallAction("Always Allow") { run { alwaysAllow.allow(s.id) } }
            SmallAction("Not now") { app.notNow[key] = NeedsYou.fingerprint(s.updated) }
        } else if (s.trackerAsk != null) {
            val t = s.trackerAsk
            val primary = dk.langkilde.mindwheel.remote.TrackerAsk.primary(s.id, t, null)
            t.primaryTitle?.let { title ->
                if (primary != null) SmallAction(title, primary = true) { run { app.call("session.tracker", primary); true } }
            }
            SmallAction("Another column or state…") { nav.go(Screen.SessionChat(s.id, s.title)) }
            SmallAction("Leave It") { run { app.call("session.tracker", dk.langkilde.mindwheel.remote.TrackerAsk.answer(s.id, null, true, null)); true } }
            SmallAction("Close") { run { app.call("session.tracker", dk.langkilde.mindwheel.remote.TrackerAsk.answer(s.id, null, false, null, dismiss = true)); true } }
        } else {
            val q = s.question
            dk.langkilde.mindwheel.remote.Answers.options(q?.text.orEmpty(), q?.options.orEmpty()).forEach { o ->
                SmallAction(o) { run { app.call("session.send", jsonOf("id" to s.id, "text" to o)); true } }
            }
            SmallAction("Dismiss") { run { app.dismissQuestion(s.id); true } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuestionActions(q: Factory.FactoryQuestion) {
    val app = LocalApp.current
    val key = "question-${q.id}"
    var busy by remember(q.id) { mutableStateOf(false) }
    fun run(action: String, params: kotlinx.serialization.json.JsonObject) {
        busy = true
        app.scope.launch {
            try {
                if (app.runAndReport(action, params)?.ok == true) app.notNow[key] = q.id
            } finally {
                busy = false
            }
        }
    }
    if (busy) {
        Loading(text = "Answering…")
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        dk.langkilde.mindwheel.remote.Answers.options(q.text, q.options).forEach { o -> SmallAction(o) { run("factory.answer", jsonOf("question" to q.id, "answer" to o)) } }
        SmallAction("Dismiss") { run("factory.question.skip", jsonOf("question" to q.id)) }
    }
}

/** A compact action on a tile: an outlined glass pill, or filled in the accent for the main one. */
@Composable
private fun SmallAction(text: String, primary: Boolean = false, onClick: () -> Unit) {
    val shape = CircleShape
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.heightIn(min = 30.dp).clip(shape)
            .let { if (primary) it.background(cs.primary, shape) else it.glass(shape) }
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = if (primary) cs.onPrimary else cs.onSurface, maxLines = 2)
    }
}

/** Ask MindWheel: small is a way in; wide is the composer; large the composer and the questions asked last. */
@Composable
private fun askModel(data: HomeData, nav: Nav): TileModel {
    val mode = data.mode
    val asked = data.all.filter { it.ask && !it.archived }.sortedByDescending { it.updated }
    return TileModel(
        number = "Ask", label = "type or talk",
        body = { size ->
            Column(Modifier.fillMaxSize()) {
                AskComposer(onType = { nav.go(Screen.NewSession(mode.id)) }, onTalk = { nav.go(Screen.NewSession(mode.id, voice = true)) })
                if (size == TileSize.LARGE) {
                    Text("Asked lately", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
                    if (asked.isEmpty()) CalmLine("Nothing asked yet.", calm = false)
                    else FitRows(
                        asked.map { s -> TileRow(s.id, s.title, if (s.updated > 0) dk.langkilde.mindwheel.remote.TimeText.ago(s.updated) else "", onClick = { nav.go(Screen.SessionChat(s.id, s.title)) }) },
                        4, asked.size, compact = false, alwaysFooter = false,
                    ) { hidden -> if (hidden > 0) Text("+$hidden more", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        },
    )
}

@Composable
private fun AskComposer(onType: () -> Unit, onTalk: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.weight(1f).height(44.dp).glass(CircleShape).clickable(onClick = onType).padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text("Ask anything…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        IconButton(
            onClick = onTalk,
            modifier = Modifier.padding(start = 8.dp).size(44.dp).background(MaterialTheme.colorScheme.primary, CircleShape)
                .semantics { contentDescription = "Ask MindWheel by voice" },
        ) {
            Icon(MwIcons.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
        }
    }
}

/** Usage: a gauge per limit window, how full it is and when it resets. */
@Composable
private fun usageModel(): TileModel {
    val app = LocalApp.current
    val usage by app.usage.collectAsState()
    val u = usage
    val windows = u?.windows.orEmpty().filter { it.percent != null }
    val top = windows.maxByOrNull { it.percent ?: -1 }
    val held = extras.waiting.dot
    val accent = MaterialTheme.colorScheme.primary
    fun colorOf(w: dk.langkilde.mindwheel.remote.Usage.Window) = if (w.nearlyFull) held else accent
    return TileModel(
        number = top?.percent?.let { "$it%" } ?: "–", label = top?.title ?: "not reported yet",
        tone = if (top?.nearlyFull == true) held else null,
        viz = VizData(count = top?.percent, limit = top?.percent?.div(100f), limitLabel = top?.title.orEmpty(),
            said = top?.let { "${it.title}: ${it.percent}% used" }.orEmpty()),
        rows = emptyList(), loaded = true, empty = if (windows.isEmpty()) "Not reported yet." else "",
        corner = top?.let { w -> { Gauge((w.percent ?: 0) / 100f, colorOf(w), Modifier.size(44.dp), "${w.title}: ${w.percent}% used") } },
        visual = if (windows.isEmpty()) null else ({ size ->
            val large = size == TileSize.LARGE
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                windows.take(if (large) 3 else 2).forEach { w ->
                    Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Gauge((w.percent ?: 0) / 100f, colorOf(w), Modifier.weight(1f).aspectRatio(1f, matchHeightConstraintsFirst = true),
                            "${w.title}: ${w.percent}% used" + (w.resetsAt?.let { ", resets ${clockOf(it)}" } ?: "")) {
                            Text("${w.percent}%", style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.labelLarge,
                                fontFamily = SpaceGrotesk, maxLines = 1)
                        }
                        Caption(w.title)
                        if (large || windows.size == 1) w.resetsAt?.let { Caption("resets ${clockOf(it)}") }
                    }
                }
            }
        }),
        fills = true,
        shape = VizShape.GAUGE,
    )
}

private fun clockOf(unixSeconds: Double): String =
    java.time.Instant.ofEpochMilli((unixSeconds * 1000).toLong()).atZone(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("EEE HH:mm", java.util.Locale.ENGLISH))

@Composable
private fun connectionModel(): TileModel {
    val app = LocalApp.current
    val conn by app.connection.state.collectAsState()
    val hello by app.connection.lastHello.collectAsState()
    val name = app.connection.pairedMacName ?: "the Mac"
    val online = conn is ConnectionState.Connected
    val words = when (conn) {
        is ConnectionState.Connected -> "Online"
        is ConnectionState.Connecting -> "Connecting"
        else -> "Offline"
    }
    val dot = if (online) extras.running.dot else extras.idle.dot
    val scope = rememberCurrentScope()
    val scopeTitle = hello?.scopes?.firstOrNull { it.id == scope }?.let(dk.langkilde.mindwheel.remote.Scopes::label)
    return TileModel(
        number = words, label = name, tone = dot,
        rows = listOfNotNull(
            TileRow("mac", name, (conn as? ConnectionState.Connected)?.host ?: words, dot = dot, live = online,
                actions = if (online) null else ({ SmallAction("Retry now", primary = true) { app.connection.retryNow() } })),
            hello?.instance?.let { TileRow("instance", it.name, "Instance") },
            scopeTitle?.let { TileRow("scope", it, "Project") },
            hello?.version?.let { TileRow("version", "MindWheel $it", hello?.brain) },
        ),
        corner = { if (online) PulsingDot(dot, size = 12.dp) else GlowDot(dot, size = 12.dp) },
    )
}

/** Recent Plan sessions: how many were active each of the last 7 days, today brightest, then the sessions. */
@Composable
private fun recentPlanModel(data: HomeData, nav: Nav): TileModel {
    val plan = data.all.filter { it.space != "build" && !it.archived }
    val recent = DashboardSessions.recent(plan, 12)
    val dayAgo = nowSeconds() - 86_400
    val today = plan.count { it.updated >= dayAgo }
    val outline = MaterialTheme.colorScheme.outline
    val accent = MaterialTheme.colorScheme.primary
    val week = remember(plan) { lastWeek(plan.map { it.updated }, LocalDate.now(), java.time.ZoneId.systemDefault()) }
    val said = "Plan sessions active each day this week: ${week.joinToString(", ")}."
    val days = LocalTileOptions.current.days
    val series = remember(plan, days) { Stats.bucket(plan.map { it.updated }, days, LocalDate.now(), java.time.ZoneId.systemDefault()) }
    return TileModel(
        number = "$today", label = "active today",
        rows = recent.map { s -> TileRow(s.id, s.title, sessionDetail(s), dot = if (s.needsYou) extras.needsYou.dot else outline, onClick = { nav.go(Screen.SessionChat(s.id, s.title)) }) },
        total = plan.size, loaded = data.sessions.value != null, empty = "No Plan sessions yet. Ask MindWheel to start one.",
        viz = VizData(count = today, series = listOf(VizSeries("Plan sessions", series, accent)), from = LocalDate.now().minusDays(days - 1L),
            said = "Plan sessions active each day, last $days days: ${series.sum()}."),
        error = data.sessions.problem(), retry = data.retrySessions,
        strip = if (week.sum() == 0) null else ({ Spark(week, accent, Modifier.fillMaxSize(), SparkStyle.BARS, description = said) }),
        visual = if (week.sum() == 0) null else ({ size ->
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
                Caption("This week", Modifier.padding(end = 10.dp))
                Spark(week, accent, Modifier.weight(1f).height(if (size == TileSize.LARGE) 44.dp else 22.dp), SparkStyle.BARS, description = said)
            }
        }),
        shape = VizShape.SPARK,
    )
}

private fun sessionDetail(s: SessionInfo): String = listOfNotNull(
    s.waitsForReply?.takeIf { !s.needsYou && !s.busy }?.let { "Waiting for your reply" },
    s.factoryText?.let { "Factory: $it" } ?: s.kindTitle,
    s.updated.takeIf { it > 0 }?.let { dk.langkilde.mindwheel.remote.TimeText.ago(it) },
).joinToString(" · ")

/** Facts to approve: the count, and the newest one's title under it. */
@Composable
private fun factsModel(nav: Nav): TileModel {
    val (pending, retry) = rememberPendingFacts()
    val p = pending.value
    val list = p?.takeIf { it.supported }?.entries.orEmpty()
    val changes = list.count { it.isChange }
    val factColors = paletteOf(listOf(MaterialTheme.colorScheme.primary, extras.waiting.dot))
    return TileModel(
        number = if (p != null && !p.supported) "–" else "${list.size}", label = list.firstOrNull()?.title ?: "to approve",
        rows = list.map { f -> TileRow(f.id, f.title, if (f.isChange) "A change to a fact" else f.scope.ifBlank { null }, dot = MaterialTheme.colorScheme.primary,
            onClick = { nav.go(Screen.FactsToApprove) }) },
        loaded = p != null,
        empty = if (p != null && !p.supported) "Update MindWheel on the Mac to approve facts here." else "No facts wait for your yes or no.",
        error = pending.problem(), retry = retry,
        visual = if (list.isEmpty()) null else ({ _ ->
            SegmentBar(listOf(list.size - changes, changes), factColors,
                Modifier.fillMaxWidth().height(8.dp), "${list.size - changes} new facts, $changes changes")
            if (LocalTileOptions.current.legend) Legend(listOf(Triple(factColors[0], "New", list.size - changes), Triple(factColors[1], "Changes", changes)),
                Modifier.padding(top = 4.dp, bottom = 4.dp))
        }),
        viz = VizData(count = list.size, parts = listOf(VizPart("New", list.size - changes, factColors[0]), VizPart("Changes", changes, factColors[1])),
            said = "${list.size - changes} new facts, $changes changes"),
        shape = VizShape.BAR,
    )
}

/** Today's calendar: the working day as a bar with the meetings and a marker for now; the next named; Start on Mac. */
@Composable
private fun todayModel(nav: Nav): TileModel {
    val app = LocalApp.current
    val (state, retry) = rememberLoad(rememberCurrentScope()) { app.runAction("calendar.upcoming", jsonOf("days" to 1)).takeIf { it.ok } }
    val data = state.value?.data
    var minute by remember { mutableStateOf(LocalTime.now().let { it.hour * 60 + it.minute }) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30_000)
            minute = LocalTime.now().let { it.hour * 60 + it.minute }
        }
    }
    val now = LocalTime.now()
    val all = data?.objects("events").orEmpty().map(CalendarEvent::parse).filter { it.status != "cancelled" }.distinctBy { it.title to it.start }
    val events = all.filter { it.status != "filed" }
        .filter { ev ->
            ev.status == "live" || ev.date != LocalDate.now().toString() ||
                runCatching { LocalTime.parse(CalendarEvent.clock(ev.end).padStart(5, '0')) }.getOrNull()?.isAfter(now) != false
        }
    val todays = all.filter { it.date == LocalDate.now().toString() || it.date.isBlank() }
    val spans = todays.mapNotNull { ev ->
        val s = DayLine.minutes(ev.start) ?: return@mapNotNull null
        Triple(s, DayLine.minutes(ev.end) ?: (s + 30), ev.status == "live")
    }
    val span = DayLine.span(spans.map { it.first to it.second }, minute)
    val blocks = DayLine.blocks(spans, span)
    val at = DayLine.at(minute, span)
    val nextId = data?.obj("next")?.text("id") ?: data?.text("next")
    val next = events.firstOrNull { it.id == nextId } ?: events.firstOrNull()
    val accent = MaterialTheme.colorScheme.primary
    val said = "${spans.size} meetings today" + (next?.let { ", next ${it.title} at ${CalendarEvent.clock(it.start)}" } ?: "") + "."
    return TileModel(
        number = "${events.size}", label = next?.let { "next ${CalendarEvent.clock(it.start)}" } ?: "left today",
        rows = events.mapIndexed { i, ev ->
            val isNext = ev.id == nextId || ev.status == "live" || (nextId == null && i == 0)
            TileRow(
                ev.id.ifBlank { "e$i" }, ev.title, if (ev.status == "live") "Live now" else ev.statusTitle.takeIf { isNext && it.isNotBlank() },
                lead = CalendarEvent.clock(ev.start), onClick = { nav.go(Screen.Meetings) }, live = ev.status == "live",
                actions = when {
                    ev.status == "live" -> ({ SmallAction("Open the live meeting", primary = true) { nav.go(Screen.MacMeeting) } })
                    isNext && ev.canStart -> ({
                        SmallAction("Start on Mac", primary = true) {
                            app.scope.launch { if (app.runAndReport("meeting.mac.start", jsonOf("event" to ev.id))?.ok == true) nav.go(Screen.MacMeeting) }
                        }
                    })
                    else -> null
                },
            )
        },
        loaded = state.value != null || !state.loading, empty = "Nothing more on your calendar today.",
        error = state.problem(), retry = retry,
        strip = { DayLineView(blocks, at, accent, Modifier.fillMaxSize(), said) },
        viz = VizData(count = events.size, said = said),
        visual = { size ->
            Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                DayLineView(blocks, at, accent, Modifier.fillMaxWidth().height(if (size == TileSize.LARGE) 26.dp else 20.dp), said)
                Row(Modifier.fillMaxWidth()) {
                    Caption("%02d".format(span.first / 60))
                    Spacer(Modifier.weight(1f))
                    Caption("%02d".format(span.second / 60))
                }
            }
        },
        shape = VizShape.TIMELINE,
    )
}

/** Follow-ups: the count, the newest's title, and how many came each day this week. */
@Composable
private fun followupsModel(): TileModel {
    val app = LocalApp.current
    val (state, retry) = rememberLoad(rememberCurrentScope()) {
        app.runAction("followups.list", jsonOf("filter" to "mine", "scope" to app.currentScope)).takeIf { it.ok }?.let { EntrySummary.list(it.data) }.orEmpty()
    }
    val list = state.value.orEmpty()
    val week = remember(list) { lastWeek(list.mapNotNull { dateSeconds(it.date) }, LocalDate.now(), java.time.ZoneId.systemDefault()) }
    val accent = MaterialTheme.colorScheme.primary
    val newest = list.maxByOrNull { it.date }
    val days = LocalTileOptions.current.days
    val series = remember(list, days) { Stats.bucket(list.mapNotNull { dateSeconds(it.date) }, days, LocalDate.now(), java.time.ZoneId.systemDefault()) }
    return TileModel(
        number = "${list.size}", label = newest?.title ?: if (list.size == 1) "follow-up" else "follow-ups",
        rows = list.map { e -> TileRow(e.id, e.title, e.summary.ifBlank { null }, dot = accent) },
        loaded = state.value != null, empty = "No open follow-ups of yours.", error = state.problem(), retry = retry,
        viz = VizData(count = list.size, series = listOf(VizSeries("New follow-ups", series, accent)), from = LocalDate.now().minusDays(days - 1L),
            said = "New follow-ups, last $days days: ${series.sum()}."),
        strip = newThisWeek(week, accent),
        visual = newThisWeekRow(week, accent),
    )
}

/** "YYYY-MM-DD…" as Unix seconds at noon that day, or null. */
private fun dateSeconds(date: String?): Double? = date?.take(10)?.let { d ->
    runCatching { LocalDate.parse(d).atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toEpochSecond().toDouble() }.getOrNull()
}

private fun newThisWeek(week: List<Int>, color: Color): (@Composable () -> Unit)? =
    if (week.sum() == 0) null else ({ Spark(week, color, Modifier.fillMaxSize(), SparkStyle.BARS, description = "New this week: ${week.sum()}.") })

private fun newThisWeekRow(week: List<Int>, color: Color): (@Composable (TileSize) -> Unit)? =
    if (week.sum() == 0) null else ({ size ->
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
            Caption("New this week · ${week.sum()}", Modifier.padding(end = 10.dp))
            Spark(week, color, Modifier.weight(1f).height(if (size == TileSize.LARGE) 36.dp else 18.dp), SparkStyle.BARS, description = "New this week: ${week.sum()}.")
        }
    })

@Composable
private fun remindersModel(nav: Nav): TileModel {
    val app = LocalApp.current
    val (state, retry) = rememberLoad(rememberCurrentScope()) {
        app.runAction("reminders.list", jsonOf("status" to "open")).takeIf { it.ok }?.data?.objects("reminders").orEmpty()
    }
    val list = state.value.orEmpty()
    fun overdue(r: JsonObject) = r.string("due")?.takeIf { it.isNotBlank() }?.let { due ->
        runCatching { LocalDate.parse(due.take(10)).isBefore(LocalDate.now().plusDays(1)) }.getOrDefault(false)
    } == true
    val held = extras.waiting.dot
    val outline = MaterialTheme.colorScheme.outline
    val accent = MaterialTheme.colorScheme.primary
    val due = list.count(::overdue)
    val week = remember(list) { lastWeek(list.mapNotNull { dateSeconds(it.string("created")) }, LocalDate.now(), java.time.ZoneId.systemDefault()) }
    val days = LocalTileOptions.current.days
    val series = remember(list, days) { Stats.bucket(list.mapNotNull { dateSeconds(it.string("created")) }, days, LocalDate.now(), java.time.ZoneId.systemDefault()) }
    val remColors = paletteOf(listOf(held, accent))
    return TileModel(
        number = "${list.size}", label = if (due > 0) "$due due by today" else list.firstOrNull()?.string("title") ?: "open", tone = if (due > 0) held else null,
        rows = list.mapIndexed { i, r ->
            TileRow(r.text("id") ?: "r$i", r.string("title").orEmpty(), r.string("due")?.takeIf { it.isNotBlank() }?.let { "Due $it" },
                dot = if (overdue(r)) held else outline, onClick = { nav.go(REMINDERS) })
        },
        loaded = state.value != null, empty = "No open reminders.", error = state.problem(), retry = retry,
        viz = VizData(count = list.size, parts = listOf(VizPart("Due", due, remColors[0]), VizPart("Later", list.size - due, remColors[1])),
            series = listOf(VizSeries("New reminders", series, accent)), from = LocalDate.now().minusDays(days - 1L),
            said = "$due of ${list.size} due by today"),
        corner = if (list.isEmpty()) null else ({
            RingChart(listOf(due, list.size - due), remColors, Modifier.size(40.dp), thickness = 5.dp,
                description = "$due of ${list.size} due by today")
        }),
        visual = newThisWeekRow(week, accent),
    )
}

/** Goals: each with how far it has come, as a line under it; small shows the average as a gauge. */
@Composable
private fun goalsModel(nav: Nav): TileModel {
    val app = LocalApp.current
    val (state, retry) = rememberLoad(rememberCurrentScope()) {
        app.runAction("goals.list", jsonOf()).takeIf { it.ok }?.data?.objects("goals").orEmpty()
    }
    val list = state.value.orEmpty()
    val accent = MaterialTheme.colorScheme.primary
    val progress = list.mapNotNull { it.text("progress")?.toDoubleOrNull() }
    val avg = progress.takeIf { it.isNotEmpty() }?.average()
    return TileModel(
        number = "${list.size}", label = avg?.let { "${it.toInt()}% on average" } ?: if (list.size == 1) "goal" else "goals",
        rows = list.mapIndexed { i, g ->
            TileRow(g.text("id") ?: "g$i", g.string("title").orEmpty(), listOfNotNull(g.string("status"), g.text("progress")?.let { "$it%" }).joinToString(" · "),
                dot = accent, onClick = { nav.go(GOALS) }, progress = g.text("progress")?.toFloatOrNull()?.div(100f))
        },
        loaded = state.value != null, empty = "No goals yet.", error = state.problem(), retry = retry,
        viz = VizData(count = list.size, limit = avg?.let { (it / 100).toFloat() }, limitLabel = "on average",
            said = avg?.let { "Goals ${it.toInt()}% done on average" } ?: "${list.size} goals"),
        corner = avg?.let { a -> { Gauge((a / 100).toFloat(), accent, Modifier.size(44.dp), "Goals ${a.toInt()}% done on average") } },
    )
}

@Composable
private fun meetingNotesModel(nav: Nav): TileModel {
    val app = LocalApp.current
    val (state, retry) = rememberLoad(rememberCurrentScope()) {
        app.runAction("meetings.list", jsonOf("day" to LocalDate.now().toString(), "scope" to app.currentScope)).takeIf { it.ok }
    }
    val entries = state.value?.let { EntrySummary.list(it.data) }.orEmpty()
    val outline = MaterialTheme.colorScheme.outline
    val accent = MaterialTheme.colorScheme.primary
    return TileModel(
        number = "${entries.size}", label = entries.firstOrNull()?.title ?: "notes today",
        rows = entries.map { e -> TileRow(e.id, e.title, e.summary.ifBlank { null }, dot = outline, onClick = { nav.go(Screen.Entry(e.id)) }) },
        loaded = state.value != null || !state.loading, empty = "No meeting notes from today.", error = state.problem(), retry = retry,
        viz = VizData(count = entries.size, said = "${entries.size} meeting notes today"),
        corner = if (entries.isEmpty()) null else ({ RingChart(List(entries.size) { 1 }, listOf(accent), Modifier.size(40.dp), thickness = 5.dp, gap = 12f) }),
    )
}

/** When this phone first saw each working session working: the elapsed time on Working now counts from there. */
private object WorkingSince {
    private val seen = HashMap<String, Double>()

    @Synchronized
    fun of(ids: List<String>): Map<String, Double> {
        val now = nowSeconds()
        seen.keys.retainAll(ids.toSet())
        ids.forEach { seen.getOrPut(it) { now } }
        return HashMap(seen)
    }
}

/**
 * Working now: a live strip per running session (a breathing dot, its title, the step it is on and how long it has
 * run, ticking); small is the count inside a ring of one segment per session that turns slowly while any runs.
 */
@Composable
private fun workingModel(data: HomeData, nav: Nav): TileModel {
    val list = SessionFilter.WORKING.pick(data.all, Mode.BUILD).sortedByDescending { it.updated }
    val running = extras.running.dot
    val since = WorkingSince.of(list.map { it.id })
    return TileModel(
        number = "${list.size}", label = if (list.size == 1) "session working" else "working",
        rows = list.map { s ->
            val p = s.progress
            TileRow(
                s.id, s.title,
                p?.let { if (it.now.isNotBlank()) it.now else it.headline } ?: s.factoryText?.let { "Factory: $it" } ?: "Working",
                dot = running, live = true, since = since[s.id],
                progress = p?.let { if (it.done) 1f else (it.current + 0.5f) / it.steps.size },
                onClick = { nav.go(Screen.SessionChat(s.id, s.title)) },
            )
        },
        loaded = data.sessions.value != null, empty = "No Build session is working right now.",
        viz = VizData(count = list.size, parts = listOf(VizPart("Working", list.size, running)), said = "${list.size} sessions working"),
        error = data.sessions.problem(), retry = data.retrySessions,
        corner = {
            RingChart(List(list.size) { 1 }, listOf(running), Modifier.size(44.dp), thickness = 5.dp, gap = if (list.size > 1) 14f else 0f,
                spin = list.isNotEmpty(), description = "${list.size} sessions working")
        },
    )
}

/** The lanes' colours: up next grey, working sea green, needs you in the accent, in review slate, done green. */
@Composable
private fun laneColors(): List<Color> =
    listOf(MaterialTheme.colorScheme.outline, extras.running.dot, MaterialTheme.colorScheme.primary, extras.waiting.dot, extras.done.dot)

/**
 * Factories: a lane bar per factory (up next, working, needs you, in review, done), and how many items were done each
 * day lately. Small is a ring of all the lanes. Its options pick one factory, or all.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun factoriesModel(tile: Tile, data: HomeData, nav: Nav): TileModel {
    val all = data.factories.value.orEmpty()
    val o = LocalTileOptions.current
    val chosen = o.factory
    val list = chosen?.let { id -> all.filter { it.id == id }.ifEmpty { null } } ?: all
    val colors = paletteOf(laneColors())
    val lanes = list.map { f -> f to Lanes.of(f.lanes, f.questions.size) }
    val total = Lanes.sum(lanes.map { it.second })
    val metric = o.metricsFor(TileKind.FACTORIES).first()
    val stats = rememberStats(o.days, data).value
    val done = stats?.takeIf { it.fromMac }?.series(metric)
    val doneColor = extras.done.dot
    val runningDot = extras.running.dot
    val needs = extras.needsYou.dot
    val outline = MaterialTheme.colorScheme.outline
    return TileModel(
        number = "${list.count { it.status == "running" }}", label = if (list.size == 1) factoryStatusTitle(list[0].status).lowercase() else "running",
        rows = list.map { f ->
            TileRow(
                f.id, f.name, factorySummary(f),
                dot = when {
                    f.questions.isNotEmpty() || (f.lanes["needsYou"] ?: 0) > 0 -> needs
                    f.status == "running" -> runningDot
                    else -> outline
                },
                live = f.status == "running",
                onClick = { nav.go(Screen.FactoryBoard(f.id, f.name)) },
            )
        },
        loaded = data.factories.value != null, empty = if (list.isEmpty()) "No factories in this project." else "",
        error = data.factories.problem(), retry = data.retryFactories,
        viz = VizData(
            count = list.count { it.status == "running" },
            parts = total.mapIndexed { i, (id, n) -> VizPart(Lanes.titles[id] ?: id, n, colors[i]) },
            groups = lanes.map { (f, l) -> VizGroup(f.name, l.map { it.second }) },
            series = done?.let { listOf(VizSeries(metric.perDay, it, doneColor)) }.orEmpty(),
            from = stats?.days?.firstOrNull()?.date,
            said = Lanes.spoken(total),
        ),
        corner = if (list.isEmpty()) null else ({ RingChart(total.map { it.second }, colors, Modifier.size(44.dp), thickness = 6.dp, gap = 6f, description = Lanes.spoken(total)) }),
        visual = if (list.isEmpty()) null else ({ size ->
            val large = size == TileSize.LARGE
            val bars: List<@Composable () -> Unit> = lanes.map { (f, l) ->
                {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { nav.go(Screen.FactoryBoard(f.id, f.name)) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val dot = when {
                                f.questions.isNotEmpty() || (f.lanes["needsYou"] ?: 0) > 0 -> needs
                                f.status == "running" -> runningDot
                                else -> outline
                            }
                            if (f.status == "running") PulsingDot(dot, size = 5.dp) else GlowDot(dot, size = 5.dp)
                            Text(f.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(start = 2.dp))
                            Caption(factoryStatusTitle(f.status), Modifier.padding(start = 6.dp))
                        }
                        SegmentBar(l.map { it.second }, colors, Modifier.padding(top = 3.dp).fillMaxWidth().height(if (large) 10.dp else 7.dp),
                            "${f.name}: ${Lanes.spoken(l)}")
                    }
                }
            }
            val spark: List<@Composable () -> Unit> = if (done == null) emptyList() else listOf {
                Row(verticalAlignment = Alignment.Bottom) {
                    Caption("${if (metric == StatMetric.FACTORY_DONE) "Done" else "Merged"} per day · ${done.sum()}", Modifier.padding(end = 10.dp))
                    Spark(done, doneColor, Modifier.weight(1f).height(if (large) 40.dp else 18.dp), SparkStyle.BARS,
                        description = TileSummary.stats(stats, metric))
                }
            }
            FitColumn(bars + spark, gap = if (large) 8.dp else 5.dp) { hidden ->
                Column {
                    val factoriesHidden = (hidden - spark.size).coerceAtLeast(0)
                    if (o.legend) Legend(total.filter { large || it.second > 0 }.map { (id, n) -> Triple(colors[Lanes.order.indexOf(id)], Lanes.titles[id] ?: id, n) })
                    if (factoriesHidden > 0) Caption("+$factoriesHidden more", Modifier.padding(top = 2.dp))
                }
            }
        }),
        fills = true,
        shape = VizShape.BAR,
    )
}

fun factorySummary(f: Factory): String = (listOf(factoryStatusTitle(f.status)) + listOfNotNull(
    (f.lanes["working"] ?: f.tasks.size).takeIf { it > 0 }?.let { "$it working" },
    maxOf(f.lanes["needsYou"] ?: 0, f.questions.size).takeIf { it > 0 }?.let { "$it need you" },
    f.lanes["review"]?.takeIf { it > 0 }?.let { "$it in review" },
)).joinToString(" · ")

@Composable
fun factoryDot(f: Factory): Color = when {
    f.questions.isNotEmpty() || (f.lanes["needsYou"] ?: 0) > 0 -> extras.needsYou.dot
    f.status == "running" -> extras.running.dot
    else -> MaterialTheme.colorScheme.outlineVariant
}

/**
 * Pull requests: a ring of those waiting for your review, yours waiting for reviewers, approved and with changes
 * asked, with a status icon on each in large.
 */
@Composable
private fun pullRequestsModel(nav: Nav): TileModel {
    val app = LocalApp.current
    val (state, retry) = rememberLoad { (app.readAction("prs.reviews") { null } as? JsonObject)?.objects("reviews").orEmpty() }
    val (mineState, _) = rememberLoad("mine") { (app.readAction("prs.list") { null } as? JsonObject)?.objects("prs").orEmpty() }
    val reviews = state.value.orEmpty()
    val mine = mineState.value.orEmpty()
    val votes = mine.map { pr -> pr.objects("reviewers").mapNotNull { it.int("vote") } }
    val counts = PrStates.counts(reviews.size, votes)
    val accent = MaterialTheme.colorScheme.primary
    val colors = paletteOf(listOf(accent, extras.waiting.dot, extras.done.dot, MaterialTheme.colorScheme.error))
    val icons = mapOf(
        PrStates.Kind.WAITING to MwIcons.Thinking, PrStates.Kind.APPROVED to MwIcons.SuccessFill,
        PrStates.Kind.CHANGES to MwIcons.Failed,
    )
    val said = counts.joinToString(", ") { (k, n) -> "${k.title} $n" }
    val rows = reviews.mapIndexed { i, r ->
        TileRow(r.text("id") ?: "p$i", "!${r.text("id").orEmpty()} ${r.string("title").orEmpty()}",
            listOfNotNull("To review", r.string("author")?.takeIf { it.isNotBlank() }?.let { "by $it" }, r.string("repo")).joinToString(" · "),
            dot = accent, icon = MwIcons.PullRequest, onClick = { nav.go(Screen.PullRequests) })
    } + mine.mapIndexed { i, pr ->
        val kind = PrStates.kindOf(votes[i])
        val color = colors[PrStates.Kind.entries.indexOf(kind)]
        TileRow("m-" + (pr.text("id") ?: "$i"), "!${pr.text("id").orEmpty()} ${pr.string("title").orEmpty()}",
            listOfNotNull(kind.title, pr.string("repo")).joinToString(" · "), dot = color, icon = icons[kind], onClick = { nav.go(Screen.PullRequests) })
    }
    val values = counts.map { it.second }
    return TileModel(
        number = "${reviews.size}", label = "to review",
        rows = rows,
        loaded = state.value != null, empty = "No pull request waits for your review.", error = state.problem(), retry = retry,
        viz = VizData(count = reviews.size, parts = counts.mapIndexed { i, (k, n) -> VizPart(k.title, n, colors[i]) }, said = said),
        corner = { RingChart(values, colors, Modifier.size(44.dp), thickness = 6.dp, description = said) },
        visual = { size ->
            val large = size == TileSize.LARGE
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                RingChart(values, colors, Modifier.size(if (large) 84.dp else 50.dp), thickness = if (large) 9.dp else 6.dp, description = said) {
                    Text("${values.sum()}", style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.labelLarge, fontFamily = SpaceGrotesk)
                }
                if (LocalTileOptions.current.legend) Legend(counts.mapIndexed { i, (k, n) -> Triple(colors[i], k.title, n) }, Modifier.weight(1f).padding(start = 12.dp))
            }
        },
        visualWhenEmpty = true,
        shape = VizShape.RING,
    )
}

private fun typeIcon(type: String): ImageVector = when {
    type.contains("bug", ignoreCase = true) -> MwIcons.Bug
    type.contains("task", ignoreCase = true) -> MwIcons.Task
    type.contains("epic", ignoreCase = true) -> MwIcons.Epic
    type.contains("feature", ignoreCase = true) -> MwIcons.Feature
    else -> MwIcons.Bookmark
}

/** My work and Backlog: a bar by where the items are (new, active, in review, done), and their types with icons. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun workItemsModel(nav: Nav, mine: Boolean): TileModel {
    val app = LocalApp.current
    val (state, retry) = rememberLoad(rememberCurrentScope(), mine) {
        app.call("tracker.items", jsonOf("scope" to app.currentScope, "mine" to mine)).objects("items").map(WorkItem::parse)
    }
    val items = state.value.orEmpty()
    val outline = MaterialTheme.colorScheme.outline
    val colors = paletteOf(listOf(outline, extras.running.dot, extras.waiting.dot, extras.done.dot, MaterialTheme.colorScheme.outlineVariant))
    val counts = remember(items) { WorkStates.counts(items.map { it.state to it.stage }) }
    val types = remember(items) { WorkStates.types(items.map { it.type }) }
    val byType = remember(items) {
        types.map { (t, _) -> VizGroup(t, WorkStates.counts(items.filter { it.type == t }.map { it.state to it.stage }).map { it.second }) }
    }
    val said = counts.filter { it.second > 0 }.joinToString(", ") { (b, n) -> "${b.title} $n" }
    return TileModel(
        number = "${items.size}", label = if (mine) "assigned to you" else "open items",
        rows = items.map { w -> TileRow("${w.id}", "#${w.id} ${w.title}", listOf(w.type, w.state).filter { it.isNotBlank() }.joinToString(" · "),
            dot = outline, icon = typeIcon(w.type), onClick = { nav.go(Screen.WorkItemDetail(w.raw)) }) },
        loaded = state.value != null, empty = if (mine) "Nothing is assigned to you." else "The backlog is empty.", error = state.problem(), retry = retry,
        viz = VizData(count = items.size, parts = counts.mapIndexed { i, (b, n) -> VizPart(b.title, n, colors[i]) }, groups = byType, said = said),
        own = setOf(TileVisual.SEGMENTED),
        strip = if (items.isEmpty()) null else ({
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                SegmentBar(counts.map { it.second }, colors, Modifier.fillMaxWidth().height(10.dp), said)
            }
        }),
        visual = if (items.isEmpty()) null else ({ size ->
            Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                SegmentBar(counts.map { it.second }, colors, Modifier.fillMaxWidth().height(if (size == TileSize.LARGE) 12.dp else 9.dp), said)
                FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    counts.forEachIndexed { i, (b, n) ->
                        if (n > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).background(colors[i], CircleShape))
                            Caption("${b.title} $n", Modifier.padding(start = 4.dp))
                        }
                    }
                    types.take(if (size == TileSize.LARGE) 5 else 3).forEach { (t, n) ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) {}) {
                            Icon(typeIcon(t), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(12.dp))
                            Caption("$t $n", Modifier.padding(start = 3.dp))
                        }
                    }
                }
            }
        }),
        shape = VizShape.BAR,
    )
}

/**
 * Latest builds: the last ten as a strip of squares (green worked, red failed, violet building with a moving light,
 * grey sent), then the newest's title, number, version and when, and its step while it builds. Its options pick an
 * app.
 */
@Composable
private fun latestBuildModel(tile: Tile, nav: Nav): TileModel {
    val app = LocalApp.current
    val deliveries by app.deliveries.list.collectAsState()
    val scopeId = rememberCurrentScope()
    val (state, retry) = rememberLoad(scopeId, shared = "test.status/$scopeId") {
        app.call("test.status", jsonOf("scope" to scopeId)).also { r ->
            app.deliveries.replaceScope(scopeId, r.objects("deliveries").mapNotNull(dk.langkilde.mindwheel.delivery.Delivery::parse))
        }
    }
    val o = LocalTileOptions.current
    val target = o.target
    val list = deliveries.filter { target == null || it.target == target }
    val sorted = list.sortedByDescending { it.created ?: Double.NEGATIVE_INFINITY }
    val cells = BuildStrip.of(list.map { BuildStrip.Build(it.created, it.state, it.hasFailed, it.isBuilding) })
    val running = extras.running.dot
    val failed = MaterialTheme.colorScheme.error
    val done = extras.done.dot
    fun words(d: dk.langkilde.mindwheel.delivery.Delivery) = when {
        d.isBuilding -> "building" to running
        d.hasFailed -> "failed" to failed
        d.state == "installed" -> "installed" to done
        else -> "build ready" to done
    }
    val latest = sorted.firstOrNull()
    val (w, tone) = latest?.let(::words) ?: ("no builds yet" to null)
    val cellColors = paletteOf(listOf(done, failed, running, extras.idle.dot))
    val zone = java.time.ZoneId.systemDefault()
    val okDays = remember(list, o.days) { Stats.bucket(list.filter { !it.hasFailed && !it.isBuilding }.mapNotNull { it.created }, o.days, LocalDate.now(), zone) }
    val failedDays = remember(list, o.days) { Stats.bucket(list.filter { it.hasFailed }.mapNotNull { it.created }, o.days, LocalDate.now(), zone) }
    val from = LocalDate.now().minusDays(o.days - 1L)
    val viz = VizData(
        count = list.size,
        parts = listOf(
            VizPart("Worked", cells.count { it == BuildStrip.Cell.OK }, cellColors[0]), VizPart("Failed", cells.count { it == BuildStrip.Cell.FAILED }, cellColors[1]),
            VizPart("Building", cells.count { it == BuildStrip.Cell.BUILDING }, cellColors[2]), VizPart("Sent", cells.count { it == BuildStrip.Cell.SENT }, cellColors[3]),
        ),
        groups = okDays.indices.map { i -> VizGroup(from.plusDays(i.toLong()).dayOfMonth.toString(), listOf(okDays[i], failedDays[i])) },
        series = listOf(VizSeries("Worked", okDays, done), VizSeries("Failed", failedDays, failed)), from = from,
        groupKeys = listOf(VizPart("Worked", okDays.sum(), cellColors[0]), VizPart("Failed", failedDays.sum(), cellColors[1])),
        said = BuildStrip.spoken(cells),
    )
    val now = nowSeconds()
    return TileModel(
        number = latest?.let { d -> d.number?.let { "#$it" } ?: w.replaceFirstChar { it.uppercase() } } ?: "–",
        label = if (latest?.number != null) w else latest?.title ?: w, tone = tone?.takeIf { latest?.hasFailed == true },
        rows = sorted.drop(1).map { d ->
            val (dw, dot) = words(d)
            TileRow(d.id, d.title, listOfNotNull(dw.replaceFirstChar { it.uppercase() }, d.label, d.versionLabel).joinToString(" · "), dot = dot,
                onClick = { nav.go(Screen.Test) })
        },
        empty = if (latest == null) "No test builds yet." else "",
        loaded = state.value != null || deliveries.isNotEmpty(), error = state.problem().takeIf { deliveries.isEmpty() }, retry = retry, viz = viz,
        strip = { BuildStripView(cells, Modifier.fillMaxSize()) },
        visual = if (latest == null) null else ({ size ->
            val large = size == TileSize.LARGE
            Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                BuildStripView(cells, Modifier.fillMaxWidth().height(if (large) 24.dp else 16.dp))
                Text(listOfNotNull(latest.number?.let { "#$it" }, latest.title, latest.versionLabel).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                Caption(listOfNotNull(w.replaceFirstChar { it.uppercase() }, latest.created?.let { TileSummary.age(it, now).let { a -> if (a == "now") "just now" else "$a ago" } }).joinToString(" · "))
                if (latest.isBuilding) {
                    latest.step?.takeIf { it.isNotBlank() }?.let { Caption(it) }
                    if (rememberLive()) androidx.compose.material3.LinearProgressIndicator(Modifier.padding(top = 4.dp).fillMaxWidth().height(3.dp), color = running)
                }
            }
        }),
        shape = VizShape.STRIP,
    )
}

/** Outside sessions: a ring of those active now and the rest. */
@Composable
private fun outsideModel(nav: Nav): TileModel {
    val app = LocalApp.current
    val tick = rememberEventTick("outside.changed")
    val (state, retry) = rememberLoad(trigger = tick) { loadOutsideSessions(app) }
    val list = state.value?.filter { !it.ignored }?.sortedByDescending { it.updated }.orEmpty()
    val running = extras.running.dot
    val outline = MaterialTheme.colorScheme.outline
    val active = list.count { it.activeNow }
    return TileModel(
        number = "$active", label = "active now",
        rows = list.map { o: OutsideSession -> TileRow(o.id, o.title, o.caption(), dot = if (o.activeNow) running else outline, live = o.activeNow,
            onClick = { nav.go(Screen.OutsideSession(o.id, o.title)) }) },
        loaded = state.value != null, empty = "No sessions started outside MindWheel.", error = state.problem(), retry = retry,
        viz = VizData(count = active, parts = paletteOf(listOf(running, outline)).let { c -> listOf(VizPart("Active", active, c[0]), VizPart("Idle", list.size - active, c[1])) },
            said = "$active of ${list.size} active now"),
        corner = if (list.isEmpty()) null else ({
            RingChart(listOf(active, list.size - active), listOf(running, outline), Modifier.size(40.dp), thickness = 5.dp, spin = active > 0,
                description = "$active of ${list.size} active now")
        }),
    )
}

/** What happened lately, from the Mac (`stats.summary`), or counted on the phone for a Mac without it. */
@Composable
private fun rememberStats(days: Int, data: HomeData): Loaded<Stats> {
    val app = LocalApp.current
    val hello by app.connection.lastHello.collectAsState()
    val hasStats = "stats" in (hello?.features ?: emptySet())
    val deliveries by app.deliveries.list.collectAsState()
    val (state, retry) = rememberLoad(days, hasStats, shared = if (hasStats) "stats.summary/$days" else null) {
        if (hasStats) app.call("stats.summary", jsonOf("days" to days)) else null
    }
    val today = LocalDate.now()
    return if (hasStats) {
        val parsed = remember(state.value, days) { state.value?.let { Stats.parse(it, days, today) } }
        Loaded(parsed, state.loading, state.error, state.waiting)
    } else {
        val zone = java.time.ZoneId.systemDefault()
        val counted = remember(data.all, deliveries, days) {
            data.sessions.value?.let {
                Stats.fallback(data.all.map { s -> s.updated }, deliveries.filter { d -> !d.isBuilding }.mapNotNull { d -> d.created?.let { c -> c to d.hasFailed } }, days, today, zone)
            }
        }
        Loaded(counted, data.sessions.loading, data.sessions.problem(), data.sessions.waiting)
    }
}

/** Each metric's colour in the Statistics tile: builds green and red; the rest from the mode's palette. */
@Composable
private fun metricColor(m: StatMetric, index: Int = 0): Color {
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val other = if (LocalNavContext.current.mode == Mode.PLAN) (if (dark) ModeAccent.BuildDark.primary else ModeAccent.BuildLight.primary)
    else (if (dark) Brand.TealTint else Brand.Teal)
    return when (m) {
        StatMetric.BUILDS_OK -> extras.done.dot
        StatMetric.BUILDS_FAILED -> MaterialTheme.colorScheme.error
        StatMetric.FACTORY_DONE -> if (index == 0) MaterialTheme.colorScheme.primary else extras.done.dot
        StatMetric.PRS_MERGED -> if (index == 0) MaterialTheme.colorScheme.primary else other
        StatMetric.SESSIONS -> if (index == 0) MaterialTheme.colorScheme.primary else other
        StatMetric.MESSAGES -> if (index == 0) MaterialTheme.colorScheme.primary else extras.running.dot
        StatMetric.QUESTIONS -> if (index == 0) MaterialTheme.colorScheme.primary else extras.waiting.dot
    }
}

/** The ring's colours, one per metric, all different. */
@Composable
private fun ringPalette(): Map<StatMetric, Color> {
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val other = if (LocalNavContext.current.mode == Mode.PLAN) (if (dark) ModeAccent.BuildDark.primary else ModeAccent.BuildLight.primary)
    else (if (dark) Brand.TealTint else Brand.Teal)
    return mapOf(
        StatMetric.SESSIONS to MaterialTheme.colorScheme.primary, StatMetric.MESSAGES to extras.running.dot,
        StatMetric.QUESTIONS to extras.waiting.dot, StatMetric.FACTORY_DONE to extras.done.dot, StatMetric.PRS_MERGED to other,
        StatMetric.BUILDS_OK to MaterialTheme.colorScheme.outline, StatMetric.BUILDS_FAILED to MaterialTheme.colorScheme.error,
    )
}

/**
 * Statistics: what happened each day lately, as the chart the user chose (bars, line, area, a ring of each metric's
 * share, or a calendar), for one metric or two, over 7 to 90 days. An older Mac counts only sessions and builds.
 */
@Composable
private fun statisticsModel(tile: Tile, data: HomeData): TileModel {
    val to = LocalTileOptions.current
    val chart = when (to.visualFor(TileKind.STATISTICS)) {
        TileVisual.LINE -> StatChart.LINE
        TileVisual.AREA -> StatChart.AREA
        TileVisual.RING -> StatChart.RING
        TileVisual.HEATMAP -> StatChart.HEATMAP
        else -> StatChart.BARS
    }
    val o = StatOptions(chart, to.metricsFor(TileKind.STATISTICS), to.days)
    val loaded = rememberStats(o.days, data)
    val stats = loaded.value
    val metrics = if (stats == null) o.metrics else o.metrics.filter { it in stats.counted }.ifEmpty { listOf(StatMetric.SESSIONS) }
    val missing = stats != null && o.metrics.any { it !in stats.counted }
    val m1 = metrics.first()
    val m2 = metrics.getOrNull(1)
    val pair = paletteOf(listOf(metricColor(m1, 0), m2?.let { metricColor(it, 1) } ?: metricColor(m1, 0)))
    val c1 = pair[0]
    val c2 = if (m2 != null) pair[1] else c1
    val palette = ringPalette().let { p -> val keys = p.keys.toList(); keys.zip(paletteOf(keys.map { p.getValue(it) })).toMap() }
    val said = stats?.let { s -> metrics.joinToString(" ") { TileSummary.stats(s, it) } } ?: ""
    val ringMetrics = stats?.let { s -> StatMetric.entries.filter { it in s.counted && s.total(it) > 0 } }.orEmpty()

    @Composable
    fun chart(modifier: Modifier, small: Boolean) {
        val s = stats ?: return
        when (o.chart) {
            StatChart.BARS -> Spark(s.series(m1), c1, modifier, SparkStyle.BARS, second = m2?.takeIf { !small }?.let(s::series), secondColor = c2, description = said)
            StatChart.LINE -> Spark(s.series(m1), c1, modifier, SparkStyle.LINE, second = m2?.takeIf { !small }?.let(s::series), secondColor = c2, description = said)
            StatChart.AREA -> Spark(s.series(m1), c1, modifier, SparkStyle.AREA, second = m2?.takeIf { !small }?.let(s::series), secondColor = c2, description = said)
            StatChart.RING -> RingChart(ringMetrics.map(s::total), ringMetrics.map { palette.getValue(it) }, modifier, thickness = if (small) 5.dp else 9.dp,
                description = "Share of each count, last ${o.days} days: " + ringMetrics.joinToString(", ") { "${it.title} ${s.total(it)}" } + ".") {
                if (!small) Text("${ringMetrics.sumOf(s::total)}", style = MaterialTheme.typography.titleMedium, fontFamily = SpaceGrotesk)
            }
            StatChart.HEATMAP -> HeatmapView(Heatmap.cells(s.days, m1), c1, modifier, TileSummary.stats(s, m1))
        }
    }

    val cornerChart = o.chart == StatChart.RING || o.chart == StatChart.HEATMAP
    val total = stats?.total(m1)
    return TileModel(
        number = if (o.chart == StatChart.RING) stats?.let { s -> "${ringMetrics.sumOf(s::total)}" } else total?.let { "$it" },
        label = (if (o.chart == StatChart.RING) "in all" else m1.title.lowercase()) + " · ${o.days} d",
        loaded = stats != null, error = loaded.problem(), empty = "",
        own = setOf(TileVisual.BARS, TileVisual.LINE, TileVisual.AREA, TileVisual.RING, TileVisual.HEATMAP),
        viz = VizData(
            count = total,
            series = stats?.let { s -> metrics.mapIndexed { i, m -> VizSeries(m.title, s.series(m), if (i == 0) c1 else c2) } }.orEmpty(),
            from = stats?.days?.firstOrNull()?.date,
            parts = stats?.let { s -> ringMetrics.map { VizPart(it.title, s.total(it), palette.getValue(it)) } }.orEmpty(),
            groups = stats?.let { s -> s.days.map { d -> VizGroup(d.date.dayOfMonth.toString(), metrics.map { d[it] }) } }.orEmpty(),
            groupKeys = stats?.let { s -> metrics.mapIndexed { i, m -> VizPart(m.title, s.total(m), if (i == 0) c1 else c2) } }.orEmpty(),
            said = said,
        ),
        corner = if (cornerChart) ({ chart(Modifier.size(46.dp), small = true) }) else null,
        strip = if (!cornerChart) ({ chart(Modifier.fillMaxSize(), small = true) }) else null,
        visual = { size ->
            val large = size == TileSize.LARGE
            val s = stats
            val most = { m: StatMetric ->
                s?.days?.takeIf { s.total(m) > 0 }?.maxBy { it[m] }?.date?.dayOfWeek
                    ?.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH)?.let { " · most $it" }.orEmpty()
            }
            Column(Modifier.fillMaxSize()) {
                if (s != null && o.chart == StatChart.HEATMAP) {
                    metrics.take(if (large) 2 else 1).forEachIndexed { i, m ->
                        val c = if (i == 0) c1 else c2
                        HeatmapView(Heatmap.cells(s.days, m), c, Modifier.padding(top = if (i == 0) 0.dp else 8.dp).weight(1f).fillMaxWidth(), TileSummary.stats(s, m))
                        Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).background(c, CircleShape))
                            Caption("${m.title}: ${s.total(m)} in ${o.days} days${most(m)}", Modifier.padding(start = 4.dp))
                        }
                    }
                } else if (s != null && o.chart == StatChart.RING) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        chart(Modifier.fillMaxHeight().aspectRatio(1f), small = false)
                        Legend(ringMetrics.map { Triple(palette.getValue(it), it.title, s.total(it)) }, Modifier.weight(1f).padding(start = 14.dp))
                    }
                } else if (s != null) {
                    chart(Modifier.weight(1f).fillMaxWidth(), small = false)
                    if (s.days.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                        Caption(s.days.first().date.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH)))
                        Spacer(Modifier.weight(1f))
                        Caption("today")
                    }
                    if (m2 != null) Legend(metrics.mapIndexed { i, m -> Triple(if (i == 0) c1 else c2, m.title, s.total(m)) }, Modifier.padding(top = 2.dp))
                    else Caption("${m1.title}: $total in ${o.days} days${most(m1)}", Modifier.padding(top = 2.dp))
                }
                if (missing) Caption("Update MindWheel on the Mac to count more than sessions and builds.", Modifier.padding(top = 4.dp))
            }
        },
        fills = true,
        shape = if (o.chart == StatChart.RING) VizShape.RING else VizShape.SPARK,
    )
}

/**
 * Customise a tile, in a glass sheet: a live preview of the tile at its size stays at the top while the choices under it
 * change it at once. Its visual (a row of small previews of those that fit its data), its colour and palette, the
 * details that apply to it (rows, legend, values, subtitle, range, what it counts, which factory or app, density) and
 * the card it sits on. Reset to default at the foot. Every choice is segmented pills or chips that wrap, never a menu.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TileOptionsSheet(tile: Tile, data: HomeData, nav: Nav, onSave: (Map<String, String>) -> Unit, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var o by remember(tile.kind) { mutableStateOf(TileOptions.of(tile)) }
    fun set(n: TileOptions) { o = n; onSave(n.toOptions()) }
    val kind = tile.kind
    val shapes = TileVisuals.shapes(kind)
    val visuals = TileVisuals.allowed(kind)
    val visual = o.visualFor(kind)
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = sheet, containerColor = glassSheetColor(),
        shape = RoundedCornerShape(topStart = Radii.tile, topEnd = Radii.tile), tonalElevation = 0.dp,
    ) {
        GlassSheetEffect()
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Text("Customise ${kind.title}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            // The tile as it will look, at its size, kept in view while the choices scroll under it.
            BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
                val gap = 12.dp
                val cell = ((maxWidth - gap) / 2) * if (tile.size == TileSize.LARGE) 0.72f else 0.9f
                val w = if (tile.size == TileSize.SMALL) cell else cell * 2 + gap
                val h = if (tile.size == TileSize.LARGE) cell * 2 + gap else cell
                val preview = tile.copy(options = o.toOptions())
                TileLook(o) {
                    Box(Modifier.size(w, h).clearAndSetSemantics { contentDescription = "Preview of ${kind.title}" }) {
                        TileBackground(lifted = false, editing = false, onClick = {}, style = o.style)
                        TileView(preview, rememberTileModel(preview, data, nav), o, editing = false, onRemove = {}, onSize = {}, onOpen = {})
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            if (visuals.isNotEmpty()) {
                SectionTitle("Visual")
                TileLook(o) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        visuals.forEach { v -> VisualChoice(v, v == visual) { set(o.copy(visual = v)) } }
                    }
                }
            }
            SectionTitle("Colour")
            ColorChoices(o.color) { set(o.copy(color = it)) }
            if (DataShape.BREAKDOWN in shapes || DataShape.GROUPS in shapes) {
                SectionTitle("Palette")
                Pills(TilePalette.entries.map { it to it.title }, o.palette) { set(o.copy(palette = it)) }
            }
            SectionTitle("Details")
            Pills(
                listOfNotNull("subtitle" to "Subtitle", ("legend" to "Legend").takeIf { TileVisuals.hasLegend(visual) || kind == TileKind.FACTORIES }, "values" to "Values"),
                null, multi = setOfNotNull("subtitle".takeIf { o.subtitle }, "legend".takeIf { o.legend }, "values".takeIf { o.values }),
            ) { k ->
                set(when (k) { "subtitle" -> o.copy(subtitle = !o.subtitle); "legend" -> o.copy(legend = !o.legend); else -> o.copy(values = !o.values) })
            }
            if (DataShape.LIST in shapes) {
                Caption("Rows", Modifier.padding(top = 12.dp, bottom = 4.dp))
                Pills(listOf<Pair<Int?, String>>(null to "Auto") + (1..8).map { it to "$it" }, o.rows) { set(o.copy(rows = it)) }
                Caption("Density", Modifier.padding(top = 12.dp, bottom = 4.dp))
                Pills(TileDensity.entries.map { it to it.title }, o.density) { set(o.copy(density = it)) }
            }
            if (TileVisuals.usesRange(kind, visual)) {
                Caption("Range", Modifier.padding(top = 12.dp, bottom = 4.dp))
                Pills(StatRanges.map { it to "$it days" }, o.days) { set(o.copy(days = it)) }
            }
            val metrics = TileVisuals.metrics(kind)
            if (metrics.isNotEmpty()) {
                Caption(if (kind == TileKind.STATISTICS) "What it counts · one, or two to compare" else "What it counts", Modifier.padding(top = 12.dp, bottom = 4.dp))
                val chosen = o.metricsFor(kind)
                Pills(metrics.map { it to it.title }, null, multi = chosen.map { it.id }.toSet().let { ids -> metrics.filter { it.id in ids }.toSet() }) { m ->
                    val next = when {
                        kind != TileKind.STATISTICS -> listOf(m)
                        m in chosen && chosen.size > 1 -> chosen - m
                        m in chosen -> chosen
                        chosen.size >= 2 -> listOf(chosen.last(), m)
                        else -> chosen + m
                    }
                    set(o.copy(metrics = next))
                }
                val hello by app.connection.lastHello.collectAsState()
                if ("stats" !in (hello?.features ?: emptySet())) Text(
                    "MindWheel on this Mac doesn't count these yet, so the phone counts sessions and builds itself. Update MindWheel on the Mac for the rest.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (kind == TileKind.FACTORIES) {
                Caption("Which factory", Modifier.padding(top = 12.dp, bottom = 4.dp))
                Pills(listOf<Pair<String?, String>>(null to "All factories") + data.factories.value.orEmpty().map { it.id to it.name }, o.factory) { set(o.copy(factory = it)) }
            }
            if (kind == TileKind.LATEST_BUILD) {
                val deliveries by app.deliveries.list.collectAsState()
                val targets = deliveries.mapNotNull { d -> d.target?.let { it to d.title } }.distinctBy { it.first }
                Caption("Which app", Modifier.padding(top = 12.dp, bottom = 4.dp))
                Pills(listOf<Pair<String?, String>>(null to "Every app") + targets, o.target) { set(o.copy(target = it)) }
            }
            SectionTitle("Tile")
            Pills(TileStyle.entries.map { it to if (it == TileStyle.TINTED) "Tinted" else it.title }, o.style) { set(o.copy(style = it)) }
            Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { set(TileOptions()) }, enabled = o != TileOptions()) { Text("Reset to default") }
                Spacer(Modifier.weight(1f))
                Button(onClick = onDismiss) { Text("Done") }
            }
        }
    }
}

/** One visual to pick: a small preview of it in the tile's colours, with its name under it. */
@Composable
private fun VisualChoice(v: TileVisual, selected: Boolean, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(Radii.chip)
    Column(
        Modifier.width(74.dp).clip(shape)
            .clickable(role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected; contentDescription = v.title }
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(width = 70.dp, height = 48.dp).glass(shape, lifted = selected, look = if (selected) GlassLook.TINTED else GlassLook.GLASS, tint = accent)
                .let { if (selected) it.border(1.5.dp, accent, shape) else it },
            contentAlignment = Alignment.Center,
        ) { VisualSample(v, Modifier.fillMaxSize().padding(6.dp)) }
        Text(v.title, style = MaterialTheme.typography.labelSmall, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Auto and the curated colours as swatches that wrap; the chosen one ringed, its name above. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorChoices(chosen: TileColor, onPick: (TileColor) -> Unit) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val auto = MaterialTheme.colorScheme.primary
    Text(chosen.title + if (chosen == TileColor.AUTO) " · the mode's colour" else "", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TileColor.entries.forEach { c ->
            val color = if (c == TileColor.AUTO) auto else c.tone(dark)
            val on = c == chosen
            Box(
                Modifier.size(34.dp).clip(CircleShape)
                    .clickable(role = androidx.compose.ui.semantics.Role.RadioButton) { onPick(c) }
                    .semantics { selected = on; contentDescription = c.title }
                    .drawBehind {
                        val r = size.minDimension / 2
                        if (on) drawCircle(color, r, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                        drawCircle(color, r - if (on) 5.dp.toPx() else 2.dp.toPx())
                        if (c == TileColor.AUTO) drawCircle(Color.White.copy(alpha = 0.9f), 3.dp.toPx())
                    },
            )
        }
    }
}

/**
 * Choices as pills in a row that wraps whole pills: one chosen ([selected]), or with [multi] any number on and off.
 * The chosen ones are filled in the accent.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Pills(options: List<Pair<T, String>>, selected: T?, multi: Set<T>? = null, onPick: (T) -> Unit) {
    val cs = MaterialTheme.colorScheme
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (v, title) ->
            val on = if (multi != null) v in multi else v == selected
            val shape = RoundedCornerShape(Radii.chip)
            Box(
                Modifier.heightIn(min = 36.dp).clip(shape)
                    .let { if (on) it.background(cs.primary.copy(alpha = 0.18f), shape).border(1.dp, cs.primary.copy(alpha = 0.55f), shape) else it.glass(shape) }
                    .clickable(role = if (multi != null) androidx.compose.ui.semantics.Role.Checkbox else androidx.compose.ui.semantics.Role.RadioButton) { onPick(v) }
                    .semantics { this.selected = on }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(title, style = MaterialTheme.typography.labelLarge, color = if (on) cs.onSurface else cs.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

/**
 * Add tile: the tiles of this mode not on Home yet, grouped, each with a line about it, a choice of small, wide or large,
 * and a live preview at that size and shape. Reset to default at the foot.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddTileSheet(
    layout: DashboardLayout,
    data: HomeData,
    nav: Nav,
    hasGoals: Boolean,
    onAdd: (TileKind, TileSize) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val missing = layout.missing().filter { it != TileKind.GOALS || hasGoals }
    val groups = listOf(
        "${layout.mode.title} only" to missing.filter { it.modes.size == 1 },
        "In both modes" to missing.filter { it.modes.size > 1 },
    ).filter { it.second.isNotEmpty() }
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = sheet, containerColor = glassSheetColor(),
        shape = RoundedCornerShape(topStart = Radii.tile, topEnd = Radii.tile), tonalElevation = 0.dp,
    ) {
        GlassSheetEffect()
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("Add a tile", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            if (missing.isEmpty()) ListEmptyState("Every tile is on this Home already.")
            groups.forEach { (title, kinds) ->
                SectionTitle(title)
                kinds.forEach { kind -> AddTileRow(kind, data, nav) { size -> onAdd(kind, size); onDismiss() } }
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            OutlinedButton(onClick = { onReset(); onDismiss() }, enabled = !layout.isDefault) { Text("Reset to default") }
        }
    }
}

@Composable
private fun AddTileRow(kind: TileKind, data: HomeData, nav: Nav, onAdd: (TileSize) -> Unit) {
    var size by remember(kind) { mutableStateOf(kind.defaultSize) }
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Text(kind.title, style = MaterialTheme.typography.titleMedium)
        Text(kind.about, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ChipFlow(Modifier.padding(top = 6.dp)) {
            kind.sizes.forEach { s -> FilterChip(selected = s == size, onClick = { size = s }, label = { Text(s.title) }) }
            Button(onClick = { onAdd(size) }) { Text("Add") }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            val gap = 12.dp
            val cell = (maxWidth - gap) / 2
            val w = if (size == TileSize.SMALL) cell else maxWidth
            val h = if (size == TileSize.LARGE) cell * 2 + gap else cell
            Box(Modifier.size(w, h).clearAndSetSemantics { contentDescription = "Preview of ${kind.title}, ${size.title.lowercase()}" }) {
                TileBackground(lifted = false, editing = false, onClick = {})
                TileView(Tile(kind, size), rememberTileModel(Tile(kind, size), data, nav), TileOptions(), editing = false, onRemove = {}, onSize = {}, onOpen = {})
            }
        }
    }
}
