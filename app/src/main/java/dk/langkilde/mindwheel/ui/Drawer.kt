package dk.langkilde.mindwheel.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.remote.jsonOf
import dk.langkilde.mindwheel.remote.objects
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** What the navigation drawer holds for a mode, worked out without UI. */
object DrawerModel {
    /** Shown elsewhere in the drawer: its own sessions part, and the Project picker. */
    private val OWN_PARTS = setOf("sessions", "project", "projects", "more")

    /**
     * The mode's sections from `app.structure`, in the user's order, then More. With [meetingNotes] (the Mac has them),
     * Meeting notes follows Meetings under the same heading, unless the Mac lists it itself.
     */
    fun destinations(sections: List<NavSection>, meetingNotes: Boolean = false): List<NavSection> {
        val shown = sections.filter { it.id !in OWN_PARTS }
        val at = shown.indexOfFirst { it.id == "meetings" }
        val withNotes = if (!meetingNotes || at < 0 || shown.any { it.id == "meetingNotes" }) shown
        else shown.take(at + 1) + NavSection("meetingNotes", "Meeting notes", group = shown[at].group) + shown.drop(at + 1)
        return withNotes + NavSection("more", "More", "ellipsis")
    }

    /**
     * The mode's sessions for the drawer: every one that needs the user first (newest first), then the [recent] most
     * recently touched others. Archived ones stay out, and so do Build's overview session and its questions from Ask
     * MindWheel unless they need the user: the work is what Build lists here.
     */
    fun sessions(all: List<SessionInfo>, mode: Mode, recent: Int = 8): List<SessionInfo> {
        val mine = all.filter { inDrawer(it, mode) }.sortedByDescending { it.updated }
        val needs = mine.filter { it.needsYou }
        return needs + mine.filter { !it.needsYou }.take(recent)
    }

    /**
     * A row's badge: how many things in it wait for the user, counted the way its screen lists them, so opening it
     * shows exactly those. The Mac's other counts (today's plan, open items, sessions in all) are totals, not things
     * that wait, so they get none; nor do due reminders or facts to approve, which the screen a row opens doesn't
     * pick out. [inbox] is the Inbox screen's own list size: everything in the inbox waits to be sorted.
     */
    fun badge(s: NavSection, mode: Mode, inbox: Int? = null): Int = when (s.id) {
        "sessions", "factories" -> s.needsYou
        "overview", "myWork" -> if (mode == Mode.BUILD) s.needsYou else 0
        "inbox" -> if (mode == Mode.PLAN) inbox ?: 0 else 0
        else -> 0
    }

    /**
     * What the Plan | Build switch shows for [mode]: its rows' badges together, sessions that wait for the user
     * included (the drawer lists those first, each marked).
     */
    fun modeBadge(sections: List<NavSection>, mode: Mode, inbox: Int? = null): Int =
        sections.distinctBy { it.id }.sumOf { badge(it, mode, inbox) }

    /** The drawer's first rows: Home, Sessions, Factories, Testing. */
    val MAIN: List<NavSection> = listOf(
        NavSection("home", "Home"), NavSection("sessions", "Sessions"), NavSection("factories", "Factories"), NavSection("testing", "Testing"),
    )
    private val MAIN_IDS = setOf("home", "sessions", "factories", "testing", "test", "overview", "myWork", "more")
    private val BUILD_HOME = setOf("overview", "myWork")

    /** Where a first row goes, and in which mode: Home is Plan's, Factories and Testing are Build's, Sessions stays. */
    fun mainPlace(s: NavSection, mode: Mode): DrawerPlace = when (s.id) {
        "home" -> DrawerPlace(Mode.PLAN, s, Screen.Home)
        "sessions" -> DrawerPlace(mode, s, Screen.Sessions(mode.id))
        "factories" -> DrawerPlace(Mode.BUILD, s, Screen.Factories)
        else -> DrawerPlace(Mode.BUILD, s, Screen.Test)
    }

    /** A first row's badge: sessions that wait (both modes), factory items that need the user. */
    fun mainBadge(s: NavSection, structure: AppStructure): Int = when (s.id) {
        "sessions" -> Mode.entries.sumOf { m -> structure.sections(m).filter { it.id == "sessions" }.sumOf { badge(it, m) } }
        "factories" -> structure.sections(Mode.BUILD).filter { it.id == "factories" }.sumOf { badge(it, Mode.BUILD) }
        else -> 0
    }

    /**
     * The folded More group: both modes' other places, each once and opened in its own mode (Build's overview as My
     * Work), then Skills and tools, Network and Everything else.
     */
    fun more(structure: AppStructure, kb: Collection<String> = emptyList(), meetingNotes: Boolean = false): List<DrawerPlace> {
        val places = Mode.entries.flatMap { m ->
            destinations(structure.sections(m), meetingNotes).filter { it.id !in MAIN_IDS || (m == Mode.BUILD && it.id in BUILD_HOME) }
                .map { s -> DrawerPlace(m, if (s.id in BUILD_HOME) s.copy(title = "My Work") else s, s.screen(m, kb)) }
        }
        val extras = listOf(
            DrawerPlace(Mode.PLAN, NavSection("skills", "Skills and tools"), Screen.SkillsTools()),
            DrawerPlace(Mode.PLAN, NavSection("network", "Network"), Screen.Network),
            DrawerPlace(Mode.PLAN, NavSection("more", "Everything else"), Screen.More),
        )
        return (places + extras).distinctBy { it.screen }
    }

    /**
     * The drawer's short sessions list, from both modes: those that need the user, then those working, then the most
     * recent, [max] in all. Archived ones, and Build's overview and questions unless they need the user, stay out.
     */
    fun shortList(all: List<SessionInfo>, max: Int = 6): List<SessionInfo> {
        val mine = all.filter { inDrawer(it, Mode.PLAN) || inDrawer(it, Mode.BUILD) }.sortedByDescending { it.updated }
        val needs = mine.filter { it.needsYou }
        val working = mine.filter { !it.needsYou && (it.busy || it.state == "working") }
        val rest = mine.filter { it !in needs && it !in working }
        return (needs + working + rest).take(max)
    }

    /** A badge's text: the count, or 99+. */
    fun badgeText(n: Int): String = if (n > 99) "99+" else "$n"

    private fun inDrawer(s: SessionInfo, mode: Mode): Boolean = !s.archived && when (mode) {
        Mode.BUILD -> s.space == "build" && (s.needsYou || (s.role != "overseer" && !s.ask))
        else -> s.space != "build"
    }
}

/** A place in the drawer: its row, the screen it opens and the mode that screen belongs to. */
data class DrawerPlace(val mode: Mode, val section: NavSection, val screen: Screen)

/** Opening from the drawer: a session or a new one takes the place of the one on screen instead of piling up. */
private class DrawerNav(private val navigator: Navigator) : Nav(navigator) {
    override fun go(s: Screen) {
        val top = navigator.state.top
        if (top is Screen.SessionChat || top is Screen.NewSession) navigator.replace(s) else navigator.go(s)
    }
}

/**
 * The app's navigation, most used first: the Mac and project on one row; Home, Sessions, Factories and Testing; a
 * short list of sessions (those that need you, then working, then recent) with All sessions; both modes' other places
 * folded under More, each opening in its own mode; Settings last.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DrawerContent(
    navigator: Navigator,
    structure: AppStructure,
    kb: List<String>,
    visible: Boolean,
    close: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val app = LocalApp.current
    val ui = rememberCoroutineScope()
    val mode = navigator.state.mode
    val sections = structure.sections(mode)
    val nav = remember(navigator) { DrawerNav(navigator) }
    val state = navigator.state
    val selected = state.tab.root

    var tick by remember { mutableIntStateOf(0) }
    val shown by rememberUpdatedState(visible)
    LaunchedEffect(Unit) {
        app.events.collectLatest { e ->
            if ((e.name == "session.changed" || e.name == "index.changed") && shown) {
                delay(1_000)
                tick++
            }
        }
    }
    LaunchedEffect(visible) { if (visible) tick++ }
    val scopeId = rememberCurrentScope()
    val (loaded, _) = rememberLoad(scopeId, mode, trigger = tick) {
        app.call("sessions.list", jsonOf("scope" to scopeId)).objects("sessions").map(SessionInfo::parse)
    }
    val all = SessionGroups.withOverrides(loaded.value.orEmpty(), SessionArchive.overrides)
    val sessions = DrawerModel.sessions(all, mode)
    val hasInbox = structure.sections(Mode.PLAN).any { it.id == "inbox" }
    val (inboxLoad, _) = rememberLoad(scopeId, hasInbox, trigger = tick) {
        if (!hasInbox) null
        else app.call("entries.list", jsonOf("scope" to scopeId, "section" to "inbox", "limit" to 200)).objects("entries").size
    }
    val inbox = inboxLoad.value

    val short = DrawerModel.shortList(all)
    var moreOpen by rememberSaveable { mutableStateOf(false) }
    val more = DrawerModel.more(structure, kb, meetingNotes = rememberMeetingNotesSupport() == true)
    val inMore = more.any { it.screen == selected && it.mode == mode }

    Column(modifier.fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 12.dp)) {
        Row(Modifier.padding(start = 8.dp, bottom = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            BrandMark(Modifier.size(28.dp))
            FlowRow(
                Modifier.weight(1f).padding(start = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MacPicker(compact = true) { navigator.go(it); close() }
                ScopePicker(compact = true) { navigator.go(it); close() }
            }
        }

        DrawerModel.MAIN.forEach { s ->
            val p = DrawerModel.mainPlace(s, mode)
            DrawerRow(
                s.title, sectionIcon(s.id), selected = selected == p.screen && p.mode == mode && !state.canGoUp,
                badge = DrawerModel.mainBadge(s, structure),
            ) { navigator.open(p.mode, p.screen); close() }
        }

        DrawerHeading("Sessions")
        when {
            loaded.value == null && loaded.loading -> Row(Modifier.padding(start = 16.dp, top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                Text("Loading sessions…", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 8.dp))
            }
            loaded.value == null && loaded.error != null -> Text(loaded.error, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp))
            loaded.value != null && short.isEmpty() -> Text("No sessions yet.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp))
        }
        short.forEach { s ->
            val open = (state.top as? Screen.SessionChat)?.id == s.id
            DrawerSessionRow(s, open) { openSession(app, ui, nav, s); close() }
        }
        TextButton(onClick = { navigator.selectTab(Screen.Sessions(mode.id)); close() }, modifier = Modifier.padding(start = 4.dp)) {
            Text("All sessions")
        }

        NavigationDrawerItem(
            label = { Text("More", style = MaterialTheme.typography.labelLarge) },
            selected = false,
            onClick = { moreOpen = !moreOpen },
            icon = { Icon(sectionIcon("more"), contentDescription = null) },
            badge = { FoldChevron(moreOpen || inMore) },
            colors = drawerItemColors(),
            modifier = Modifier.heightIn(min = 48.dp).semantics { stateDescription = if (moreOpen || inMore) "Open" else "Folded" },
        )
        AnimatedVisibility(moreOpen || inMore) {
            Column(Modifier.padding(start = 12.dp)) {
                more.forEach { p ->
                    DrawerRow(
                        p.section.title, sectionIcon(p.section.id, p.section.icon), selected = selected == p.screen && p.mode == mode && !state.canGoUp,
                        badge = DrawerModel.badge(p.section, p.mode, inbox),
                    ) { navigator.open(p.mode, p.screen); close() }
                }
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 8.dp, horizontal = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
        DrawerRow("Settings", Icons.Default.Settings, selected = selected == Screen.Connection && !state.canGoUp) {
            navigator.selectTab(Screen.Connection); close()
        }
    }
}

@Composable
private fun DrawerHeading(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp).semantics { heading() },
    )
}

@Composable
private fun drawerItemColors() = NavigationDrawerItemDefaults.colors(
    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
    selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
    unselectedContainerColor = Color.Transparent,
)

@Composable
private fun DrawerRow(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, selected: Boolean, badge: Int = 0, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(title, style = MaterialTheme.typography.labelLarge) },
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = null) },
        badge = { AttentionBadge(badge) },
        colors = drawerItemColors(),
        modifier = Modifier.heightIn(min = 48.dp)
            .semantics { if (badge > 0) contentDescription = "$title, ${DrawerModel.badgeText(badge)} waiting for you" },
    )
}

/** A session in the drawer: its title (two lines at most, then the rest on its screen) and what it is doing. */
@Composable
private fun DrawerSessionRow(s: SessionInfo, open: Boolean, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = {
            Column(Modifier.padding(vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (s.incognito) IncognitoMark(Modifier.padding(end = 4.dp).size(14.dp))
                    Text(s.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        fontWeight = if (s.needsYou) FontWeight.SemiBold else null)
                }
                val status = when {
                    s.needsYou -> listOfNotNull(s.waitsFor ?: SessionGroups.stateTitle(s.state.ifBlank { "waiting" }), s.factoryName).joinToString(" · ")
                    s.busy || s.state == "working" -> "Working"
                    s.canBeArchived -> "Can be archived"
                    else -> ""
                }
                if (status.isNotEmpty()) {
                    Text(status, style = MaterialTheme.typography.labelSmall, maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        color = when {
                            s.needsYou -> extras.needsYou.dot
                            s.canBeArchived && !s.busy -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        })
                }
            }
        },
        selected = open,
        onClick = onClick,
        icon = {
            when {
                s.needsYou -> Surface(shape = CircleShape, color = extras.needsYou.dot, modifier = Modifier.size(10.dp)) {}
                s.busy || s.state == "working" -> CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                else -> Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        },
        colors = drawerItemColors(),
        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = s.title + if (s.needsYou) ", needs you" else "" },
    )
}
