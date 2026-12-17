package dk.langkilde.mindwheel.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.ui.draw.clip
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
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.RemoveCircle
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Wifi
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
    }
    val layout = remember(settings.layouts, mode, instance) { LayoutStore.home(settings.layouts, mode, instance) }
    val editing = phone?.editingHome == mode
    fun save(l: DashboardLayout) = app.updateSettings { it.copy(layouts = LayoutStore.saveHome(it.layouts, instance, l)) }
    val data = rememberHomeData(mode, layout)
    var adding by rememberSaveable { mutableStateOf(false) }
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
                onMoved = { keys -> save(layout.copy(tiles = keys.mapNotNull { k -> layout.tiles.firstOrNull { it.kind == k } })) },
                background = { kind, lifted ->
                    val i = layout.indexOf(kind)
                    TileBackground(
                        lifted, editing,
                        onClick = { tileScreen(kind, mode)?.let { phone?.open?.invoke(nav, it) ?: nav.go(it) } },
                        actions = tileActions(layout, kind, i, ::save),
                        label = kind.title,
                    )
                },
            ) { kind ->
                val tile = layout.tiles.firstOrNull { it.kind == kind } ?: return@TileGrid
                TileView(
                    tile, rememberTileModel(tile.kind, data, nav), editing,
                    onRemove = { save(layout.hide(kind)) },
                    onSize = { save(layout.cycleSize(kind)) },
                    onOpen = { tileScreen(kind, mode)?.let { phone?.open?.invoke(nav, it) ?: nav.go(it) } },
                )
            }
        }
        if (editing) {
            item(key = "edit") {
                ChipFlow(Modifier.padding(top = 16.dp)) {
                    Button(onClick = { adding = true }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Add tile", modifier = Modifier.padding(start = 8.dp))
                    }
                    OutlinedButton(onClick = { nav.go(Screen.Customise) }) {
                        Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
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
 * A tile's card at its full cell: frosted glass with the hairline edge; while editing, a little more lift; while being
 * dragged, a faint glow in the accent.
 */
@Composable
fun TileBackground(
    lifted: Boolean,
    editing: Boolean,
    onClick: () -> Unit,
    actions: List<CustomAccessibilityAction> = emptyList(),
    label: String = "",
) {
    val shape = MaterialTheme.shapes.large
    Box(
        Modifier.fillMaxSize().glass(shape, lifted = lifted || editing, glow = lifted)
            .clickable(enabled = !editing, onClick = onClick)
            .semantics {
                if (actions.isNotEmpty()) customActions = actions
                if (label.isNotEmpty()) contentDescription = label
            },
    )
}

private fun tileIcon(kind: TileKind): ImageVector = when (kind) {
    TileKind.NEEDS_YOU -> Icons.Outlined.NotificationsActive
    TileKind.WORKING -> Icons.Outlined.Autorenew
    TileKind.CONNECTION -> Icons.Outlined.Wifi
    TileKind.RECENT_PLAN -> sectionIconOutlined("sessions")
    TileKind.MY_WORK -> sectionIconOutlined("work")
    TileKind.LATEST_BUILD -> sectionIconOutlined("testing")
    else -> sectionIconOutlined(kind.id)
}

/** A line a tile lists: a dot or a short lead (a time), a title, a second line, and inline actions on a large tile. */
private class TileRow(
    val key: String,
    val title: String,
    val detail: String? = null,
    val dot: Color? = null,
    val lead: String? = null,
    val onClick: (() -> Unit)? = null,
    val actions: (@Composable () -> Unit)? = null,
) {
    fun withoutActions() = TileRow(key, title, detail, dot, lead, null, null)
}

/**
 * What a tile shows, the same data drawn three ways: [number] and [label] on a small tile (and the number beside the
 * title on the others), [rows] on wide and large ones. [loaded] false: never loaded yet, so a skeleton in the tile's
 * shape. [body] replaces the rows for tiles that are not lists (Ask MindWheel).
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
)

/** A tile's inside at its fixed size: small, wide and large each drawn their own way; in edit mode, remove and size first. */
@Composable
private fun TileView(tile: Tile, m: TileModel, editing: Boolean, onRemove: () -> Unit, onSize: () -> Unit, onOpen: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
        if (editing) EditBar(tile, onRemove, onSize)
        when (tile.size) {
            TileSize.SMALL -> SmallBody(tile.kind, m, editing)
            TileSize.WIDE, TileSize.LARGE -> {
                if (!editing) TitleRow(tile.kind, m)
                val body = m.body
                Box(Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp)) {
                    when {
                        body != null -> body(tile.size)
                        !m.loaded -> SkeletonLines(TileMetrics.lines(tile.size), twoLine = tile.size == TileSize.LARGE)
                        m.error != null && m.rows.isEmpty() -> TileProblem(m.error, m.retry)
                        m.rows.isEmpty() -> CalmLine(m.empty, m.calm)
                        else -> FitRows(
                            if (editing) m.rows.map { it.withoutActions() } else m.rows, TileMetrics.lines(tile.size), m.total,
                            compact = tile.size == TileSize.WIDE,
                            alwaysFooter = tile.size == TileSize.LARGE,
                        ) { hidden ->
                            if (tile.size == TileSize.LARGE) {
                                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                    TextButton(onClick = onOpen, enabled = !editing, contentPadding = PaddingValues(start = 8.dp, end = 0.dp)) {
                                        Text("See all", style = MaterialTheme.typography.labelLarge)
                                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(18.dp))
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

/** Remove (–) and the size control, which cycles small → wide → large. */
@Composable
private fun EditBar(tile: Tile, onRemove: () -> Unit, onSize: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onRemove, modifier = Modifier.size(32.dp).offset(x = (-6).dp)) {
            Icon(Icons.Default.RemoveCircle, contentDescription = "Remove ${tile.kind.title}", tint = MaterialTheme.colorScheme.error)
        }
        if (tile.size == TileSize.SMALL) Spacer(Modifier.weight(1f))
        else Text(tile.kind.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 6.dp))
        Row(
            Modifier.height(30.dp).glass(CircleShape).clickable(onClick = onSize).padding(horizontal = 10.dp)
                .semantics { contentDescription = "Size: ${tile.size.title}. Change to ${tile.kind.nextSize(tile.size).title.lowercase()}" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.AspectRatio, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
            Text(tile.size.title, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 4.dp), maxLines = 1)
        }
    }
}

private val NumberStyle: TextStyle
    @Composable get() = MaterialTheme.typography.displayMedium.copy(
        fontFamily = SpaceGrotesk, fontWeight = FontWeight.Light, fontSize = 40.sp, lineHeight = 44.sp, fontFeatureSettings = "tnum",
    )

/** A tile's icon in the accent, on a small tinted square. */
@Composable
private fun TileIcon(kind: TileKind) {
    val accent = MaterialTheme.colorScheme.primary
    Box(Modifier.size(30.dp).background(accent.copy(alpha = 0.12f), RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
        Icon(tileIcon(kind), contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
    }
}

/** Small: the icon top left, one big number or state, a one-line label under it. Nothing else. */
@Composable
private fun ColumnScope.SmallBody(kind: TileKind, m: TileModel, editing: Boolean) {
    if (editing) Text(kind.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
    else TileIcon(kind)
    Spacer(Modifier.weight(1f))
    if (!m.loaded) {
        ShimmerBox(Modifier.size(width = 56.dp, height = 34.dp), RoundedCornerShape(8.dp))
        ShimmerBox(Modifier.padding(top = 8.dp).size(width = 88.dp, height = 10.dp))
        return
    }
    Column(Modifier.clearAndSetSemantics { contentDescription = "${kind.title}: ${m.number ?: ""} ${m.label}" }) {
        FitText(m.number ?: "–", NumberStyle, m.tone ?: MaterialTheme.colorScheme.onSurface)
        FitText(m.label, MaterialTheme.typography.bodySmall, MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Wide and large: the icon and title, with the number on the right. */
@Composable
private fun TitleRow(kind: TileKind, m: TileModel) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TileIcon(kind)
        Text(kind.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 10.dp).semantics { heading() })
        if (m.loaded && m.number != null && m.body == null) {
            Text(m.number, style = MaterialTheme.typography.titleLarge.copy(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
                color = m.tone ?: MaterialTheme.colorScheme.onSurface, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
        }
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
        if (calm) Icon(Icons.Default.CheckCircle, contentDescription = null, tint = extras.done.dot, modifier = Modifier.padding(end = 8.dp).size(16.dp))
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
    SubcomposeLayout(Modifier.fillMaxSize()) { c ->
        val loose = Constraints(maxWidth = c.maxWidth)
        val footerHeight = subcompose("footer-size") { footer(1) }.maxOfOrNull { it.measure(loose).height } ?: 0
        val placed = mutableListOf<Placeable>()
        var used = 0
        for ((i, r) in rows.take(max).withIndex()) {
            val ps = subcompose("row-${r.key}") { TileRowView(r, compact) }.map { it.measure(loose) }
            val h = ps.sumOf { it.height }
            val needsFooter = alwaysFooter || total - (i + 1) > 0
            if (used + h + (if (needsFooter) footerHeight else 0) > c.maxHeight) break
            placed += ps
            used += h
        }
        val hidden = (total - placed.size).coerceAtLeast(0)
        val foot = if (alwaysFooter || hidden > 0) subcompose("footer") { footer(hidden) }.map { it.measure(loose) } else emptyList()
        layout(c.maxWidth, c.maxHeight) {
            var y = 0
            placed.forEach { it.place(0, y); y += it.height }
            foot.forEach { it.place(0, c.maxHeight - it.height) }
        }
    }
}

@Composable
private fun TileRowView(r: TileRow, compact: Boolean) {
    val click = r.onClick
    Row(
        Modifier.fillMaxWidth().let { if (click != null && !compact) it.clip(RoundedCornerShape(10.dp)).clickable(onClick = click) else it }
            .padding(vertical = if (compact) 3.dp else 5.dp),
        verticalAlignment = if (compact) Alignment.CenterVertically else Alignment.Top,
    ) {
        when {
            r.lead != null -> Text(r.lead, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.widthIn(min = 44.dp).padding(end = 8.dp, top = if (compact) 0.dp else 1.dp))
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
    }
}

/** Every tile's data, the same for all three sizes. */
@Composable
private fun rememberTileModel(kind: TileKind, data: HomeData, nav: Nav): TileModel = when (kind) {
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
    TileKind.FACTORIES -> factoriesModel(data, nav)
    TileKind.PULL_REQUESTS -> pullRequestsModel(nav)
    TileKind.MY_WORK -> myWorkModel(nav)
    TileKind.LATEST_BUILD -> latestBuildModel(nav)
    TileKind.BACKLOG -> backlogModel(nav)
    TileKind.OUTSIDE -> outsideModel(nav)
}

private fun <T> Loaded<T>.problem(): String? = error?.takeIf { value == null }

/** What waits for the user: the one coral number on Home. A calm line when nothing does, so the layout doesn't jump. */
@Composable
private fun needsYouModel(data: HomeData, nav: Nav): TileModel {
    val n = data.waitCount
    val coral = extras.needsYou.dot
    val rows = data.waiting.map { s ->
        TileRow(
            "s-${s.id}", s.title,
            s.question?.text?.takeIf { it.isNotBlank() } ?: s.waitsFor ?: if (s.asksArchive) "Asks to be archived." else SessionGroups.stateTitle(s.state),
            dot = coral, onClick = { nav.go(Screen.SessionChat(s.id, s.title)) }, actions = { SessionWaitActions(s) },
        )
    } + data.questions.map { (f, q) ->
        TileRow(
            "q-${q.id}", f.name + (q.workItem?.let { " · #$it" } ?: ""), q.text, dot = coral,
            onClick = { nav.go(q.workItem?.let { Screen.FactoryItem(f.id, it, f.name) } ?: Screen.FactoryBoard(f.id, f.name)) },
            actions = { QuestionActions(q) },
        )
    }
    return TileModel(
        number = if (n == 0) "✓" else "$n", label = if (n == 0) "nothing waits" else if (n == 1) "waits for you" else "wait for you",
        tone = if (n > 0) coral else extras.done.dot, rows = rows, loaded = data.sessions.value != null,
        empty = "Nothing waits for you", calm = true, error = data.sessions.problem(), retry = data.retrySessions,
    )
}

/** Answer a waiting session right on the tile: its options, Dismiss; a refused one Allow, Always Allow or Not now. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionWaitActions(s: SessionInfo) {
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
        } else {
            s.question?.options.orEmpty().forEach { o ->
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
        q.options.forEach { o -> SmallAction(o) { run("factory.answer", jsonOf("question" to q.id, "answer" to o)) } }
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
            Icon(Icons.Default.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
        }
    }
}

@Composable
private fun usageModel(): TileModel {
    val app = LocalApp.current
    val usage by app.usage.collectAsState()
    val u = usage
    val top = u?.windows?.filter { it.percent != null }?.maxByOrNull { it.percent ?: -1 }
    val held = extras.waiting.dot
    return TileModel(
        number = top?.percent?.let { "$it%" } ?: "–", label = top?.title ?: "not reported yet",
        tone = if (top?.nearlyFull == true) held else null,
        rows = u?.windows.orEmpty().map { w ->
            TileRow(w.id, w.title, listOfNotNull(w.percent?.let { "$it% used" }, w.resetsAt?.let { "resets ${clockOf(it)}" }).joinToString(" · "),
                dot = if (w.nearlyFull) held else MaterialTheme.colorScheme.primary)
        },
        loaded = true, empty = "Not reported yet.",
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
        number = "● $words", label = name, tone = dot,
        rows = listOfNotNull(
            TileRow("mac", name, (conn as? ConnectionState.Connected)?.host ?: words, dot = dot,
                actions = if (online) null else ({ SmallAction("Retry now", primary = true) { app.connection.retryNow() } })),
            hello?.instance?.let { TileRow("instance", it.name, "Instance") },
            scopeTitle?.let { TileRow("scope", it, "Project") },
            hello?.version?.let { TileRow("version", "MindWheel $it", hello?.brain) },
        ),
    )
}

@Composable
private fun recentPlanModel(data: HomeData, nav: Nav): TileModel {
    val plan = data.all.filter { it.space != "build" && !it.archived }
    val recent = DashboardSessions.recent(plan, 12)
    val dayAgo = System.currentTimeMillis() / 1000.0 - 86_400
    val today = plan.count { it.updated >= dayAgo }
    val outline = MaterialTheme.colorScheme.outline
    return TileModel(
        number = "$today", label = "active today",
        rows = recent.map { s -> TileRow(s.id, s.title, sessionDetail(s), dot = if (s.needsYou) extras.needsYou.dot else outline, onClick = { nav.go(Screen.SessionChat(s.id, s.title)) }) },
        total = plan.size, loaded = data.sessions.value != null, empty = "No Plan sessions yet. Ask MindWheel to start one.",
        error = data.sessions.problem(), retry = data.retrySessions,
    )
}

private fun sessionDetail(s: SessionInfo): String = listOfNotNull(
    s.factoryText?.let { "Factory: $it" } ?: s.kindTitle,
    s.updated.takeIf { it > 0 }?.let { dk.langkilde.mindwheel.remote.TimeText.ago(it) },
).joinToString(" · ")

@Composable
private fun factsModel(nav: Nav): TileModel {
    val (pending, retry) = rememberPendingFacts()
    val p = pending.value
    val list = p?.takeIf { it.supported }?.entries.orEmpty()
    return TileModel(
        number = if (p != null && !p.supported) "–" else "${list.size}", label = "to approve",
        rows = list.map { f -> TileRow(f.id, f.title, if (f.isChange) "A change to a fact" else f.scope.ifBlank { null }, dot = MaterialTheme.colorScheme.primary,
            onClick = { nav.go(Screen.FactsToApprove) }) },
        loaded = p != null,
        empty = if (p != null && !p.supported) "Update MindWheel on the Mac to approve facts here." else "No facts wait for your yes or no.",
        error = pending.problem(), retry = retry,
    )
}

/** Today's calendar: what's still to come, the next with Start on Mac on a large tile. */
@Composable
private fun todayModel(nav: Nav): TileModel {
    val app = LocalApp.current
    val (state, retry) = rememberLoad(rememberCurrentScope()) { app.runAction("calendar.upcoming", jsonOf("days" to 1)).takeIf { it.ok } }
    val data = state.value?.data
    val now = LocalTime.now()
    val events = data?.objects("events").orEmpty().map(CalendarEvent::parse)
        .filter { it.status != "cancelled" && it.status != "filed" }
        .filter { ev ->
            ev.status == "live" || ev.date != LocalDate.now().toString() ||
                runCatching { LocalTime.parse(CalendarEvent.clock(ev.end).padStart(5, '0')) }.getOrNull()?.isAfter(now) != false
        }
        .distinctBy { it.title to it.start }
    val nextId = data?.obj("next")?.text("id") ?: data?.text("next")
    return TileModel(
        number = "${events.size}", label = "left today",
        rows = events.mapIndexed { i, ev ->
            val isNext = ev.id == nextId || ev.status == "live" || (nextId == null && i == 0)
            TileRow(
                ev.id.ifBlank { "e$i" }, ev.title, if (ev.status == "live") "Live now" else ev.statusTitle.takeIf { isNext && it.isNotBlank() },
                lead = CalendarEvent.clock(ev.start), onClick = { nav.go(Screen.Meetings) },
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
    )
}

@Composable
private fun followupsModel(): TileModel {
    val app = LocalApp.current
    val (state, retry) = rememberLoad(rememberCurrentScope()) {
        app.runAction("followups.list", jsonOf("filter" to "mine", "scope" to app.currentScope)).takeIf { it.ok }?.let { EntrySummary.list(it.data) }.orEmpty()
    }
    val list = state.value.orEmpty()
    return TileModel(
        number = "${list.size}", label = if (list.size == 1) "follow-up" else "follow-ups",
        rows = list.map { e -> TileRow(e.id, e.title, e.summary.ifBlank { null }, dot = MaterialTheme.colorScheme.primary) },
        loaded = state.value != null, empty = "No open follow-ups of yours.", error = state.problem(), retry = retry,
    )
}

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
    return TileModel(
        number = "${list.size}", label = "open", tone = if (list.any(::overdue)) held else null,
        rows = list.mapIndexed { i, r ->
            TileRow(r.text("id") ?: "r$i", r.string("title").orEmpty(), r.string("due")?.takeIf { it.isNotBlank() }?.let { "Due $it" },
                dot = if (overdue(r)) held else outline, onClick = { nav.go(REMINDERS) })
        },
        loaded = state.value != null, empty = "No open reminders.", error = state.problem(), retry = retry,
    )
}

@Composable
private fun goalsModel(nav: Nav): TileModel {
    val app = LocalApp.current
    val (state, retry) = rememberLoad(rememberCurrentScope()) {
        app.runAction("goals.list", jsonOf()).takeIf { it.ok }?.data?.objects("goals").orEmpty()
    }
    val list = state.value.orEmpty()
    return TileModel(
        number = "${list.size}", label = if (list.size == 1) "goal" else "goals",
        rows = list.mapIndexed { i, g ->
            TileRow(g.text("id") ?: "g$i", g.string("title").orEmpty(), listOfNotNull(g.string("status"), g.text("progress")?.let { "$it%" }).joinToString(" · "),
                dot = MaterialTheme.colorScheme.primary, onClick = { nav.go(GOALS) })
        },
        loaded = state.value != null, empty = "No goals yet.", error = state.problem(), retry = retry,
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
    return TileModel(
        number = "${entries.size}", label = "notes today",
        rows = entries.map { e -> TileRow(e.id, e.title, e.summary.ifBlank { null }, dot = outline, onClick = { nav.go(Screen.Entry(e.id)) }) },
        loaded = state.value != null || !state.loading, empty = "No meeting notes from today.", error = state.problem(), retry = retry,
    )
}

@Composable
private fun workingModel(data: HomeData, nav: Nav): TileModel {
    val list = SessionFilter.WORKING.pick(data.all, Mode.BUILD).sortedByDescending { it.updated }
    val running = extras.running.dot
    return TileModel(
        number = "${list.size}", label = "working",
        rows = list.map { s -> TileRow(s.id, s.title, s.factoryText?.let { "Factory: $it" } ?: if (s.updated > 0) "Working · ${dk.langkilde.mindwheel.remote.TimeText.ago(s.updated)}" else "Working", dot = running,
            onClick = { nav.go(Screen.SessionChat(s.id, s.title)) }) },
        loaded = data.sessions.value != null, empty = "No Build session is working right now.",
        error = data.sessions.problem(), retry = data.retrySessions,
    )
}

/** One line per factory: what it does and how many items wait in each lane. */
@Composable
private fun factoriesModel(data: HomeData, nav: Nav): TileModel {
    val list = data.factories.value.orEmpty()
    val runningDot = extras.running.dot
    val needs = extras.needsYou.dot
    val outline = MaterialTheme.colorScheme.outline
    return TileModel(
        number = "${list.count { it.status == "running" }}", label = "running",
        rows = list.map { f ->
            val dot = when {
                f.questions.isNotEmpty() || (f.lanes["needsYou"] ?: 0) > 0 -> needs
                f.status == "running" -> runningDot
                else -> outline
            }
            TileRow(f.id, f.name, factorySummary(f), dot = dot, onClick = { nav.go(Screen.FactoryBoard(f.id, f.name)) })
        },
        loaded = data.factories.value != null, empty = "No factories in this project.",
        error = data.factories.problem(), retry = data.retryFactories,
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

@Composable
private fun pullRequestsModel(nav: Nav): TileModel {
    val app = LocalApp.current
    val (state, retry) = rememberLoad { (app.readAction("prs.reviews") { null } as? JsonObject)?.objects("reviews").orEmpty() }
    val reviews = state.value.orEmpty()
    val outline = MaterialTheme.colorScheme.outline
    val accent = MaterialTheme.colorScheme.primary
    return TileModel(
        number = "${reviews.size}", label = "to review",
        rows = reviews.mapIndexed { i, r ->
            TileRow(r.text("id") ?: "p$i", "!${r.text("id").orEmpty()} ${r.string("title").orEmpty()}",
                listOfNotNull(r.string("author")?.takeIf { it.isNotBlank() }?.let { "by $it" }, r.string("repo")).joinToString(" · "),
                dot = if (r.bool("required") == true) accent else outline, onClick = { nav.go(Screen.PullRequests) })
        },
        loaded = state.value != null, empty = "No pull request waits for your review.", error = state.problem(), retry = retry,
    )
}

@Composable
private fun myWorkModel(nav: Nav): TileModel {
    val app = LocalApp.current
    val (state, retry) = rememberLoad(rememberCurrentScope()) {
        app.call("tracker.items", jsonOf("scope" to app.currentScope, "mine" to true)).objects("items").map(WorkItem::parse)
    }
    val items = state.value.orEmpty()
    val outline = MaterialTheme.colorScheme.outline
    return TileModel(
        number = "${items.size}", label = "assigned to you",
        rows = items.map { w -> TileRow("${w.id}", "#${w.id} ${w.title}", listOf(w.type, w.state).filter { it.isNotBlank() }.joinToString(" · "),
            dot = outline, onClick = { nav.go(Screen.WorkItemDetail(w.raw)) }) },
        loaded = state.value != null, empty = "Nothing is assigned to you.", error = state.problem(), retry = retry,
    )
}

@Composable
private fun latestBuildModel(nav: Nav): TileModel {
    val app = LocalApp.current
    val deliveries by app.deliveries.list.collectAsState()
    val sorted = deliveries.sortedByDescending { it.created ?: Double.NEGATIVE_INFINITY }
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
    return TileModel(
        number = latest?.let { d -> d.number?.let { "#$it" } ?: w.replaceFirstChar { it.uppercase() } } ?: "–",
        label = if (latest?.number != null) w else latest?.title ?: w, tone = tone?.takeIf { latest?.hasFailed == true },
        rows = sorted.map { d ->
            val (dw, dot) = words(d)
            TileRow(d.id, d.title, listOfNotNull(dw.replaceFirstChar { it.uppercase() }, d.label, d.versionLabel).joinToString(" · "), dot = dot,
                onClick = { nav.go(Screen.Test) })
        },
        empty = "No test builds yet.",
    )
}

@Composable
private fun backlogModel(nav: Nav): TileModel {
    val app = LocalApp.current
    val (state, retry) = rememberLoad(rememberCurrentScope()) {
        app.call("tracker.items", jsonOf("scope" to app.currentScope, "mine" to false)).objects("items").map(WorkItem::parse)
    }
    val items = state.value.orEmpty()
    val outline = MaterialTheme.colorScheme.outline
    return TileModel(
        number = "${items.size}", label = "open items",
        rows = items.map { w -> TileRow("${w.id}", "#${w.id} ${w.title}", listOf(w.type, w.state).filter { it.isNotBlank() }.joinToString(" · "),
            dot = outline, onClick = { nav.go(Screen.WorkItemDetail(w.raw)) }) },
        loaded = state.value != null, empty = "The backlog is empty.", error = state.problem(), retry = retry,
    )
}

@Composable
private fun outsideModel(nav: Nav): TileModel {
    val app = LocalApp.current
    val tick = rememberEventTick("outside.changed")
    val (state, retry) = rememberLoad(trigger = tick) { loadOutsideSessions(app) }
    val list = state.value?.filter { !it.ignored }?.sortedByDescending { it.updated }.orEmpty()
    val running = extras.running.dot
    val outline = MaterialTheme.colorScheme.outline
    return TileModel(
        number = "${list.count { it.activeNow }}", label = "active now",
        rows = list.map { o: OutsideSession -> TileRow(o.id, o.title, o.caption(), dot = if (o.activeNow) running else outline,
            onClick = { nav.go(Screen.OutsideSession(o.id, o.title)) }) },
        loaded = state.value != null, empty = "No sessions started outside MindWheel.", error = state.problem(), retry = retry,
    )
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
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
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
                TileView(Tile(kind, size), rememberTileModel(kind, data, nav), editing = false, onRemove = {}, onSize = {}, onOpen = {})
            }
        }
    }
}
