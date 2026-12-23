package dk.langkilde.mindwheel.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dk.langkilde.mindwheel.remote.jsonOf
import dk.langkilde.mindwheel.remote.objects
import kotlinx.serialization.json.JsonObject

/**
 * The More tab: the project, then this mode's places that aren't tabs (in the Mac's order), the places that
 * are everywhere, and Settings last.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MoreScreen(nav: Nav) {
    val phone = LocalPhone.current
    val mode = LocalNavContext.current.mode
    val model = phone?.more?.get(mode) ?: MoreModel(emptyList(), PhoneNav.sharedPlaces(mode))
    val list = rememberLazyListState()
    ScrollToTopEffect { list.animateScrollToItem(0) }
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 16.dp)) {
        item(key = "pickers") {
            FlowRow(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MindWheelPicker(compact = true)
                ScopePicker(compact = true) { nav.go(it) }
            }
        }
        if (model.modePlaces.isNotEmpty()) {
            item(key = "mode") {
                SectionTitle("More in ${mode.title}")
                MoreGroup(model.modePlaces, nav)
            }
        }
        item(key = "shared") {
            SectionTitle("Everywhere")
            MoreGroup(model.shared, nav)
        }
        item(key = "settings") {
            SectionTitle("Settings")
            GroupCard {
                ListRow(
                    "Edit tab bar", subtitle = "Which places are tabs, and in what order",
                    onClick = { nav.go(Screen.Customise) },
                    leading = { IconBadge(sectionIcon("more"), size = 36.dp) },
                )
                ListRow(
                    "Settings", subtitle = "Connection and pairing, voice, notifications, Customise…",
                    onClick = { nav.go(Screen.Connection) }, divider = LocalApp.current.connection.lastHello.collectAsState().value?.canUpdate == true,
                    leading = { IconBadge(MwIcons.Settings, size = 36.dp) },
                )
                UpdateMindWheelRow(nav)
            }
        }
    }
}

@Composable
private fun MoreGroup(rows: List<MoreRow>, nav: Nav) {
    GroupCard {
        rows.forEachIndexed { i, r ->
            ListRow(
                r.place.title, subtitle = r.subtitle.ifBlank { null }, onClick = { nav.go(r.place.screen) },
                leading = { IconBadge(sectionIcon(r.place.icon), size = 36.dp) },
                trailing = if (r.badge > 0) ({ AttentionBadge(r.badge) }) else null,
                divider = i < rows.lastIndex,
                modifier = Modifier.semantics(mergeDescendants = true) {
                    if (r.badge > 0) contentDescription = "${r.place.title}, ${PhoneNav.badgeText(r.badge)} waiting for you"
                },
            )
        }
    }
}

/**
 * Editing the tab bar (More → Edit tab bar, a long press on the tab bar, Settings → Customise): which places are tabs
 * between Home and More in each mode, as many as fit or none, in what order; and a way into editing each mode's Home.
 */
@Composable
fun CustomiseScreen(nav: Nav) {
    val app = LocalApp.current
    val settings by app.settings.collectAsState()
    val phone = LocalPhone.current ?: return
    var mode by rememberSaveable { mutableStateOf(phone.mode) }
    val choice = TabChoice.parse(settings.tabs)
    val places = phone.places.getValue(mode)
    val tabs = phone.tabsOf(mode)
    val slots = PhoneNav.freeSlots(androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.toFloat())
    val chosen = tabs.tabs.filter { it.id != PhoneNav.HOME && it.id != PhoneNav.MORE }
    val others = places.filter { p -> chosen.none { it.id == p.id } }
    val full = chosen.size >= slots
    fun save(ids: List<String>) = app.updateSettings { it.copy(tabs = TabChoice.parse(it.tabs).with(mode, ids).encode()) }

    Column(Modifier.fillMaxSize().scrollUnderBars().padding(bottom = 24.dp)) {
        Text("Plan and Build each have their own tabs and Home. Pick the mode to change.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
        ModeSwitch(mode, 0) { mode = it }

        SectionTitle("${mode.title} tab bar")
        Text(
            "Home and More are always there. Add up to $slots ${if (slots == 1) "tab" else "tabs"} between them, or none; " +
                "drag to reorder. Whatever isn't a tab is in More.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp),
        )
        GroupCard {
            FixedRow(PhoneNav.home(mode))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            if (chosen.isEmpty()) {
                Text("No tabs between Home and More.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
            ReorderableTabs(chosen, onMove = { from, to ->
                val ids = chosen.map { it.id }.toMutableList()
                ids.add(to.coerceIn(0, ids.size - 1), ids.removeAt(from))
                save(ids)
            }, onRemove = { p -> save(chosen.map { it.id } - p.id) })
            FixedRow(PhoneNav.more)
        }

        if (others.isNotEmpty()) {
            SectionTitle("In More")
            Text(
                if (full) "The tab bar is full. Take a tab off to add one of these." else "Tap one to add it to the tab bar.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp),
            )
            GroupCard {
                others.forEachIndexed { i, p ->
                    ListRow(
                        p.title, onClick = if (full) null else ({ save(chosen.map { it.id } + p.id) }),
                        leading = { IconBadge(sectionIcon(p.icon), size = 36.dp) },
                        trailing = if (full) null else ({
                            Icon(MwIcons.Add, contentDescription = "Add ${p.title} to the tab bar", tint = MaterialTheme.colorScheme.primary)
                        }),
                        divider = i < others.lastIndex,
                    )
                }
            }
        }
        ChipFlow(Modifier.padding(top = 12.dp)) {
            OutlinedButton(onClick = { app.updateSettings { it.copy(tabs = choice.reset(mode).encode()) } },
                enabled = choice.picks.containsKey(mode)) { Text("Reset ${mode.title} tabs") }
        }

        SectionTitle("${mode.title} Home")
        Text("Drag tiles into place, resize them, remove the ones you don't need and add others.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FilledTonalButton(onClick = { phone.editHome(mode) }, modifier = Modifier.padding(top = 8.dp)) { Text("Edit ${mode.title} Home") }
    }
}

@Composable
private fun FixedRow(p: Place) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(MwIcons.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(12.dp).size(20.dp))
        IconBadge(sectionIcon(p.icon), size = 32.dp)
        Text(p.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp).weight(1f))
        Text("Fixed", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
    }
}

/** The chosen tabs, dragged by their handle; screen readers get Move up and Move down instead. */
@Composable
private fun ReorderableTabs(tabs: List<Place>, onMove: (Int, Int) -> Unit, onRemove: (Place) -> Unit) {
    var order by remember(tabs) { mutableStateOf(tabs) }
    var dragging by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val heights = remember { mutableMapOf<String, Int>() }
    fun indexOf(id: String) = order.indexOfFirst { it.id == id }
    fun finish(id: String) {
        val to = indexOf(id)
        val from = tabs.indexOfFirst { it.id == id }
        dragging = null
        offset = 0f
        if (to != from) onMove(from, to)
    }
    order.forEachIndexed { i, p ->
        key(p.id) {
            val lifted = dragging == p.id
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    .zIndex(if (lifted) 1f else 0f)
                    .graphicsLayer { translationY = if (lifted) offset else 0f; shadowElevation = if (lifted) 8f else 0f }
                    .background(if (lifted) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent, MaterialTheme.shapes.medium)
                    .onSizeChanged { heights[p.id] = it.height }
                    .semantics(mergeDescendants = true) {
                        customActions = listOfNotNull(
                            CustomAccessibilityAction("Move up") { onMove(i, i - 1); true }.takeIf { i > 0 },
                            CustomAccessibilityAction("Move down") { onMove(i, i + 1); true }.takeIf { i < order.lastIndex },
                        )
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    MwIcons.DragHandle, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(44.dp).padding(12.dp).pointerInput(p.id) {
                        detectDragGestures(
                            onDragStart = { dragging = p.id; offset = 0f },
                            onDragEnd = { finish(p.id) },
                            onDragCancel = { finish(p.id) },
                        ) { change, amount ->
                            change.consume()
                            offset += amount.y
                            val at = indexOf(p.id)
                            fun swap(a: Int, b: Int) {
                                val l = order.toMutableList(); val t = l[a]; l[a] = l[b]; l[b] = t; order = l
                            }
                            if (offset > 0 && at < order.lastIndex) {
                                val h = heights[order[at + 1].id] ?: return@detectDragGestures
                                if (offset > h / 2f) { swap(at, at + 1); offset -= h }
                            } else if (offset < 0 && at > 0) {
                                val h = heights[order[at - 1].id] ?: return@detectDragGestures
                                if (-offset > h / 2f) { swap(at, at - 1); offset += h }
                            }
                        }
                    },
                )
                IconBadge(sectionIcon(p.icon), size = 32.dp)
                Text(p.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 12.dp).weight(1f))
                IconButton(onClick = { onRemove(p) }) {
                    Icon(MwIcons.CloseFill, contentDescription = "Move ${p.title} to More", tint = MaterialTheme.colorScheme.error)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }
    }
}

/** How much of the AI plan is used, each limit window with when it resets. */
@Composable
fun UsageScreen() {
    val app = LocalApp.current
    val usage by app.usage.collectAsState()
    Column(Modifier.fillMaxSize().scrollUnderBars().padding(vertical = 8.dp)) {
        GroupCard {
            Box(Modifier.padding(vertical = 12.dp)) {
                usage?.let { UsageSummary(it) } ?: ListEmptyState("The Mac hasn't said how much is used yet.")
            }
        }
    }
}

/** Opens the phone's notification settings for MindWheel. */
@Composable
fun NotificationSettingsButton() {
    val context = LocalContext.current
    OutlinedButton(onClick = {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }) { Text("Notification settings") }
}

/** One small tile in a strip: a title, a value in large type and a line under it. */
data class StripTile(val id: String, val title: String, val value: String, val detail: String, val tone: Color? = null, val onClick: () -> Unit)

/**
 * The small tiles at the top of Factories and Work, one row or two: long-press one to rearrange them (drag), hide
 * some, show hidden ones again and pick the rows, as on Home.
 */
@Composable
fun TileStrip(strip: String, tiles: List<StripTile>, modifier: Modifier = Modifier) {
    if (tiles.isEmpty()) return
    val app = LocalApp.current
    val settings by app.settings.collectAsState()
    val instance = LocalPhone.current?.instance
    val layout = LayoutStore.strip(settings.layouts, strip, instance)
    fun save(l: StripLayout) = app.updateSettings { it.copy(layouts = LayoutStore.saveStrip(it.layouts, strip, instance, l)) }
    var editing by rememberSaveable(strip) { mutableStateOf(false) }
    val ids = tiles.map { it.id }
    val columns = if (LocalNavContext.current.width == WidthClass.COMPACT) 3 else 6
    val shownIds = layout.arrange(ids).let { if (editing) it else it.take(columns * layout.rows) }
    val byId = tiles.associateBy { it.id }
    Column(modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp)) {
        if (editing) {
            ChipFlow(Modifier.padding(bottom = 8.dp)) {
                FilterChip(selected = layout.rows == 1, onClick = { save(layout.withRows(1)) }, label = { Text("1 row") })
                FilterChip(selected = layout.rows == 2, onClick = { save(layout.withRows(2)) }, label = { Text("2 rows") })
                layout.hiddenOf(ids).forEach { h ->
                    OutlinedButton(onClick = { save(layout.show(h)) }) { Text("Show ${byId[h]?.title ?: h}") }
                }
                Button(onClick = { editing = false }) { Text("Done") }
            }
            Text("Drag to reorder. The first ${columns * layout.rows} show.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
        }
        if (shownIds.isEmpty()) {
            TextButton(onClick = { editing = true }) { Text("All tiles are hidden. Show some") }
            return@Column
        }
        TileGrid(
            tiles = shownIds.map { GridTile(it, TileSize.SMALL) },
            columns = columns,
            onLift = { editing = true },
            onMoved = { keys -> save(keys.withIndex().fold(layout) { l, (i, k) -> l.move(k, i, ids) }) },
            gap = 8.dp,
            frozen = LocalOffline.current,
            rowRatio = 0.72f,
            background = { id, lifted ->
                TileBackground(lifted, editing, onClick = { byId[id]?.onClick?.invoke() }, label = byId[id]?.let { "${it.title}: ${it.value} ${it.detail}" } ?: "")
            },
        ) { id ->
            val t = byId[id] ?: return@TileGrid
            Column(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FitText(t.title, MaterialTheme.typography.labelMedium, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.weight(1f))
                    if (editing) {
                        IconButton(onClick = { save(layout.hide(id)) }, modifier = Modifier.size(24.dp)) {
                            Icon(MwIcons.CloseFill, contentDescription = "Hide ${t.title}", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                FitText(t.value, MaterialTheme.typography.titleLarge.copy(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Medium),
                    t.tone ?: MaterialTheme.colorScheme.onSurface, Modifier.clearAndSetSemantics { })
                if (t.detail.isNotBlank()) FitText(t.detail, MaterialTheme.typography.bodySmall, MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private enum class WorkPart(val title: String) { MINE("My work"), PRS("Pull requests"), BACKLOG("Backlog"), TESTING("Testing") }

/**
 * Build's Work tab: counts for pull requests, your items and builds, and the parts (My work, Pull requests, Backlog,
 * Testing), at the top of the part's list, scrolling with it.
 */
@Composable
fun WorkScreen(nav: Nav) {
    val app = LocalApp.current
    var part by rememberSaveable { mutableStateOf(WorkPart.MINE) }
    val (reviews, _) = rememberLoad(rememberCurrentScope()) { app.readScopedList("prs.reviews", "reviews", "project") { null }?.objects("reviews").orEmpty() }
    val (items, _) = rememberLoad(rememberCurrentScope()) {
        app.call("tracker.items", jsonOf("scope" to app.currentScope, "mine" to true)).objects("items").size
    }
    val deliveries = rememberScopeDeliveries()
    val latest = deliveries.maxByOrNull { it.created ?: Double.NEGATIVE_INFINITY }
    val needs = extras.needsYou.dot
    val failed = MaterialTheme.colorScheme.error
    val tiles = listOf(
        StripTile("reviews", "To review", reviews.value?.size?.toString() ?: "–", "pull requests",
            if (!reviews.value.isNullOrEmpty()) needs else null) { part = WorkPart.PRS },
        StripTile("items", "Your items", items.value?.toString() ?: "–", "assigned to you") { part = WorkPart.MINE },
        StripTile("builds", "Latest build", when {
            latest == null -> "None"
            latest.isBuilding -> "Building"
            latest.hasFailed -> "Failed"
            latest.state == "installed" -> "Installed"
            else -> "Ready"
        }, latest?.title.orEmpty(), if (latest?.hasFailed == true) failed else null) { part = WorkPart.TESTING },
    )
    val header: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth()) {
            TileStrip("work", tiles)
            ChipFlow(Modifier.padding(bottom = 4.dp)) {
                WorkPart.entries.forEach { p -> FilterChip(selected = part == p, onClick = { part = p }, label = { Text(p.title) }) }
            }
        }
    }
    // The tiles and parts are the first row of whichever list shows, so they scroll away with it.
    androidx.compose.runtime.CompositionLocalProvider(LocalListHeader provides header) {
        Box(Modifier.fillMaxSize()) {
            when (part) {
                WorkPart.MINE -> MyWorkScreen(nav, embedded = true)
                WorkPart.PRS -> PullRequestsScreen(nav)
                WorkPart.BACKLOG -> BacklogScreen(nav)
                WorkPart.TESTING -> TestScreen(nav)
            }
        }
    }
}

