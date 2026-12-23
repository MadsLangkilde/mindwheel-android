package dk.langkilde.mindwheel.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

@Serializable
sealed interface Screen {
    /** A mode's Home: its dashboard of tiles. */
    @Serializable data class Home(val space: String = "plan") : Screen
    @Serializable data object MyWork : Screen
    /** Build's Work tab: My work, Pull requests, Backlog and Testing, with a strip of counts at the top. */
    @Serializable data object Work : Screen
    /** How much of the AI plan is used. */
    @Serializable data object Usage : Screen
    @Serializable data object Backlog : Screen
    /** A mode's sessions; with [filter] (a [SessionFilter] id), only those a dashboard tile counted. */
    @Serializable data class Sessions(val space: String = "plan", val filter: String? = null) : Screen
    @Serializable data object Voice : Screen
    @Serializable data object More : Screen
    /** Settings → Customise: each mode's tabs, and a way into editing Home. */
    @Serializable data object Customise : Screen
    /** Settings → Always allowed: the tools Claude may use in every session, with a way to take each back. */
    @Serializable data object AlwaysAllowed : Screen
    /**
     * Ask MindWheel: the description and suggestions; a session is made from the first thing written or said. [ask]:
     * a question, kept apart from the work sessions; false for a work session started from a sessions list. With
     * [factory], a Build session about that software factory. With [voice], live voice starts as it opens.
     */
    @Serializable data class NewSession(
        val space: String = "plan",
        val ask: Boolean = true,
        val factory: String? = null,
        val factoryName: String? = null,
        val voice: Boolean = false,
    ) : Screen
    /**
     * New tasks straight into the project's tracker, one per line, without a session (`work.create`); with [factory],
     * queued first in that factory.
     */
    @Serializable data class NewTask(val factory: String? = null, val factoryName: String? = null) : Screen
    @Serializable data class Facts(val proposed: Boolean = false, val section: String = "facts") : Screen
    /** Facts proposed in every scope, to approve or decline (`facts.pending`). */
    @Serializable data object FactsToApprove : Screen
    @Serializable data class Followups(val filter: String = "mine") : Screen
    @Serializable data object Meetings : Screen
    @Serializable data object MacMeeting : Screen
    /** Every meeting's summary and notes, by kind and date (`meetings.notes`). */
    @Serializable data object MeetingNotes : Screen
    /** One meeting's summary and notes, to read and edit; [date] and [scope] help find it when known. */
    @Serializable data class MeetingNote(val id: String, val title: String, val date: String? = null, val scope: String? = null) : Screen
    @Serializable data object Factories : Screen
    /** Only the factories a Home tile counted: `running`, or those with `questions`. */
    @Serializable data class FactoriesOnly(val filter: String) : Screen
    @Serializable data class FactoryEditor(val id: String?, val duplicate: Boolean = false) : Screen
    /** One factory's board: its lanes, what's in main, and what it does now. */
    @Serializable data class FactoryBoard(val id: String, val name: String) : Screen
    /** One work item on a factory's board: why it needs you, where its code is, and what to do with it. */
    @Serializable data class FactoryItem(val factory: String, val workItem: Int, val title: String) : Screen
    @Serializable data object Test : Screen
    @Serializable data object Connection : Screen
    /** Updating MindWheel on the Mac from the phone. */
    @Serializable data object UpdateMindWheel : Screen
    /** Pairing another Mac; with [fingerprint], one found nearby, so only its code is left to type. */
    @Serializable data class PairMac(val name: String = "", val hosts: List<String> = emptyList(), val port: Int = 0, val fingerprint: String = "") : Screen
    @Serializable data object Projects : Screen
    @Serializable data class ProjectEditor(val id: String?) : Screen
    /** The Mac's MindWheel instances: knowledge bases of their own, one open at a time. */
    @Serializable data object Instances : Screen
    @Serializable data class AllActions(val area: String? = null) : Screen
    @Serializable data class RunAction(val name: String, val defaults: Map<String, String> = emptyMap()) : Screen
    @Serializable data object Knowledge : Screen
    @Serializable data class NewEntry(val section: String) : Screen
    @Serializable data object PullRequests : Screen
    @Serializable data class PullRequest(val id: String, val title: String) : Screen
    @Serializable data object Discussions : Screen
    @Serializable data object People : Screen
    @Serializable data object Tags : Screen
    @Serializable data class Command(val title: String, val args: List<String>, val about: String) : Screen
    @Serializable data class ActionView(val title: String, val action: String, val area: String, val fallbackArgs: List<String>, val about: String) : Screen
    @Serializable data class WorkItemDetail(val item: JsonObject) : Screen
    @Serializable data class Entry(val id: String) : Screen
    @Serializable data class SessionChat(val id: String, val title: String, val archived: Boolean = false) : Screen
    /** A session started outside MindWheel (a terminal, Claude desktop): read it, carry it on here or ignore it. */
    @Serializable data class OutsideSession(val id: String, val title: String) : Screen
    @Serializable data class MeetingDetail(val id: String, val title: String) : Screen
    @Serializable data object LiveMeeting : Screen
    @Serializable data class Web(val title: String, val url: String, val preview: Boolean) : Screen
    /** What a reply in [session] links to, as slides; the reply is the one whose text hashes to [reply]. */
    @Serializable data class LinkViewer(val session: String, val reply: Int, val start: Int = 0) : Screen
    /** A page a reply in [session] asks for, opened where the user signs in, to share with the session. */
    @Serializable data class Capture(val session: String, val url: String) : Screen
    /** What building and testing [delivery] printed (`test.log`). */
    @Serializable data class BuildLog(val delivery: String, val title: String) : Screen
    /** What the session's AI can use: skills, plugins and tools (MCP servers). */
    @Serializable data class SkillsTools(val tab: String = "skills") : Screen
    /** One of the user's own skills; [name] null writes a new one. */
    @Serializable data class SkillEditor(val name: String?, val location: String = "user", val scope: String? = null) : Screen
    /** Whether each kind of entry is private or shared by default, in [scope] (the current one when null). */
    @Serializable data class SharingDefaults(val scope: String? = null) : Screen
    /** Other people's MindWheels: nearby, joined before, or by an [invite] link. */
    @Serializable data class OtherMindWheels(val invite: String? = null) : Screen
    /** Someone else's MindWheel, by its link id. */
    @Serializable data class GuestMindWheel(val id: String) : Screen
    /** A factory someone else's MindWheel shares with the phone. */
    @Serializable data class GuestFactory(val mindwheel: String, val factory: String, val name: String) : Screen
    /** On the phone's Mac: who may connect from other MindWheels, and join requests. */
    @Serializable data object Network : Screen
    /** A Mermaid diagram on the whole screen, to zoom. */
    @Serializable data class Diagram(val title: String, val source: String) : Screen
    /** On the phone's Mac: who else may see and use a factory. */
    @Serializable data class FactorySharing(val id: String, val name: String) : Screen
    /** On the phone's Mac: task requests from other people, waiting for approval and decided; one [factory]'s or all. */
    @Serializable data class Approvals(val factory: String? = null, val name: String? = null) : Screen
}

/**
 * Where a new session starts when the user asks from [on]: on one of the phone's Mac's factories, a Build session
 * about it; elsewhere, one in [mode], a question from Ask MindWheel with [ask] or a work session without.
 */
fun newSessionFrom(on: Screen, mode: Mode, ask: Boolean = true): Screen.NewSession = when (on) {
    is Screen.FactoryBoard -> Screen.NewSession(Mode.BUILD.id, factory = on.id, factoryName = on.name)
    is Screen.FactoryItem -> Screen.NewSession(Mode.BUILD.id, factory = on.factory)
    is Screen.FactorySharing -> Screen.NewSession(Mode.BUILD.id, factory = on.id, factoryName = on.name)
    is Screen.NewTask -> if (on.factory != null) Screen.NewSession(Mode.BUILD.id, factory = on.factory, factoryName = on.factoryName) else Screen.NewSession(mode.id, ask = ask)
    is Screen.FactoryEditor -> if (on.id != null && !on.duplicate) Screen.NewSession(Mode.BUILD.id, factory = on.id) else Screen.NewSession(mode.id, ask = ask)
    else -> Screen.NewSession(mode.id, ask = ask)
}

/** One screen on a back stack; [id] tells two visits of the same screen apart and keys its saved state. */
@Serializable
data class NavEntryKey(val id: Long, val screen: Screen) {
    val contentKey: String get() = "e$id"
}

/** A tab's own back stack; its first entry is the tab's root. */
@Serializable
data class TabStack(val entries: List<NavEntryKey>) {
    val root: Screen get() = entries.first().screen
    val top: NavEntryKey get() = entries.last()
}

/** One mode's tabs that have been visited. The first is the mode's Home and is never removed. */
@Serializable
data class ModeHistory(val tabs: List<TabStack>, val current: Int = 0) {
    val tab: TabStack get() = tabs[current]
    val start: TabStack get() = tabs.first()

    /** What back walks through: this tab's stack, then Home's. */
    val history: List<NavEntryKey> get() = if (current == 0) start.entries else start.entries + tab.entries

    fun withTab(t: TabStack, index: Int = current) = copy(tabs = tabs.toMutableList().also { it[index] = t })
}

/**
 * Where the user is, in both modes. Pure: every change returns a new state, so the rules are tested without UI.
 * Plan and Build are two apps in one: each keeps its own tabs, each tab its own back stack, and switching mode
 * returns to exactly where the user was in it.
 *
 * Back rules, in order:
 * 1. Pop the current tab's stack (detail → list → the tab's root).
 * 2. At a tab's root that isn't Home, go to the mode's Home (as it was left).
 * 3. At Home's root there is nothing to go back to and the system closes the app.
 */
@Serializable
data class NavState(
    val mode: Mode,
    val plan: ModeHistory,
    val build: ModeHistory,
    val nextId: Long,
) {
    fun of(m: Mode): ModeHistory = if (m == Mode.PLAN) plan else build
    val current: ModeHistory get() = of(mode)
    val tab: TabStack get() = current.tab
    val top: Screen get() = tab.top.screen

    /** The back stack as the screen shows it: back drops the last entry. */
    val history: List<NavEntryKey> get() = current.history

    /** Whether the current tab has something of its own to go back to (the top bar's back arrow). */
    val canGoUp: Boolean get() = tab.entries.size > 1

    val allIds: Set<Long> get() = (plan.tabs + build.tabs).flatMap { t -> t.entries.map { it.id } }.toSet()

    /** The section an entry belongs to, as "plan/2"; entries of different sections never share a pane. */
    fun sectionOf(id: Long): String? = Mode.entries.firstNotNullOfOrNull { m ->
        of(m).tabs.indexOfFirst { t -> t.entries.any { it.id == id } }.takeIf { it >= 0 }?.let { "${m.id}/$it" }
    }

    private fun withMode(m: Mode, h: ModeHistory) = if (m == Mode.PLAN) copy(plan = h) else copy(build = h)
    private fun withCurrent(h: ModeHistory) = withMode(mode, h)

    /** Opens [screen] on top of the current tab; opening what's already on top does nothing. */
    fun go(screen: Screen): NavState {
        if (top == screen) return this
        return withCurrent(current.withTab(TabStack(tab.entries + NavEntryKey(nextId, screen)))).copy(nextId = nextId + 1)
    }

    /** Swaps the top screen for [screen] (after creating something); a tab's root is never replaced. */
    fun replace(screen: Screen): NavState {
        if (tab.entries.size == 1) return go(screen)
        if (top == screen) return this
        val kept = tab.entries.dropLast(1)
        return withCurrent(current.withTab(TabStack(kept + NavEntryKey(nextId, screen)))).copy(nextId = nextId + 1)
    }

    /**
     * The top screen turns into [screen] where it is, keeping its place in the stack, so nothing slides in: a new
     * session that has just started becomes that session's screen. A tab's root opens [screen] on top instead.
     */
    fun become(screen: Screen): NavState {
        if (tab.entries.size == 1) return go(screen)
        val last = tab.top
        if (last.screen == screen) return this
        return withCurrent(current.withTab(TabStack(tab.entries.dropLast(1) + last.copy(screen = screen))))
    }

    /** Pops back to the entry [id] in the current tab; nothing happens if it isn't there. */
    fun popTo(id: Long): NavState {
        val at = tab.entries.indexOfFirst { it.id == id }
        if (at < 0 || at == tab.entries.lastIndex) return this
        return withCurrent(current.withTab(TabStack(tab.entries.take(at + 1))))
    }

    /** A list beside its detail opens [screen] in place of the detail shown now. */
    fun openFromList(listId: Long, screen: Screen): NavState = popTo(listId).go(screen)

    fun popToRoot(): NavState = popTo(tab.entries.first().id)

    /** Shows the tab [root] as it was left, adding it the first time. */
    fun showTab(root: Screen): NavState {
        if (tab.root == root) return this
        val at = current.tabs.indexOfFirst { it.root == root }
        if (at >= 0) return withCurrent(current.copy(current = at))
        val tabs = current.tabs + TabStack(listOf(NavEntryKey(nextId, root)))
        return withCurrent(ModeHistory(tabs, tabs.lastIndex)).copy(nextId = nextId + 1)
    }

    /** A tap on a tab: shows it as it was left; a tap on the tab already shown takes it back to its root. */
    fun selectTab(root: Screen): NavState = if (tab.root == root) popToRoot() else showTab(root)

    /** Opens [screen] in [to]'s tab [tabRoot]: the mode and tab first, then the screen on top (notifications, links). */
    fun open(to: Mode, tabRoot: Screen, screen: Screen = tabRoot): NavState {
        val there = switchMode(to).showTab(tabRoot)
        return if (screen == tabRoot) there else there.go(screen)
    }

    /** Plan | Build: each mode keeps its tabs and their stacks, so switching back returns to where the user was. */
    fun switchMode(to: Mode): NavState = if (to == mode) this else copy(mode = to)

    /** One step back, or null when there's nothing left and the app should close. */
    fun back(): NavState? = when {
        tab.entries.size > 1 -> withCurrent(current.withTab(TabStack(tab.entries.dropLast(1))))
        current.current != 0 -> withCurrent(current.copy(current = 0))
        else -> null
    }

    /**
     * Without the screens of sessions that are [gone] (deleted on the Mac): taken off every stack, in both modes, so
     * coming back to a tab never lands on one. The screen on top of the tab the user is in stays, to say it calmly.
     */
    fun withoutSessions(gone: Set<String>): NavState {
        if (gone.isEmpty()) return this
        val shown = tab.top.id
        fun keep(e: NavEntryKey) = e.id == shown || sessionOf(e.screen) !in gone
        fun clean(h: ModeHistory) = h.copy(tabs = h.tabs.map { t -> TabStack(listOf(t.entries.first()) + t.entries.drop(1).filter(::keep)) })
        val next = copy(plan = clean(plan), build = clean(build))
        return if (next == this) this else next
    }

    /** Another Mac is active: nothing on the stacks belongs to it, so both modes start over in the mode the user is in. */
    fun restarted(): NavState = initial(mode).copy(nextId = nextId)

    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun startOf(m: Mode): Screen = Screen.Home(m.id)

        fun initial(mode: Mode) = NavState(
            mode = mode,
            plan = ModeHistory(listOf(TabStack(listOf(NavEntryKey(1, startOf(Mode.PLAN)))))),
            build = ModeHistory(listOf(TabStack(listOf(NavEntryKey(2, startOf(Mode.BUILD)))))),
            nextId = 3,
        )

        /** A saved state, or null when it can't be read or comes from before each mode started on its own Home. */
        fun decode(s: String): NavState? = runCatching { json.decodeFromString(serializer(), s) }.getOrNull()
            ?.takeIf { st -> Mode.entries.all { st.of(it).start.root == startOf(it) } }
    }
}

/** The session a screen shows or belongs to (its chat, a reply's links, a page it asks for); null for other screens. */
fun sessionOf(s: Screen): String? = when (s) {
    is Screen.SessionChat -> s.id
    is Screen.LinkViewer -> s.session
    is Screen.Capture -> s.session
    else -> null
}

/**
 * A screen that asks before the user leaves it. [ask] gets what leaving does, to run once the user has answered, and
 * returns whether it asks; false lets the user leave at once.
 */
fun interface LeaveGuard {
    fun ask(leave: () -> Unit): Boolean
}

/** Holds the navigation state for the UI; survives rotation and process death through [saver]. */
class Navigator(initial: NavState) {
    private var _state by mutableStateOf(initial)
    var state: NavState
        get() = _state
        private set(v) {
            if (v != _state) LoadTimer.mark(v.top)
            _state = v
        }

    /** The screen on top that asks before it is left; back, the tabs and Plan | Build go through it. */
    var guard: LeaveGuard? = null

    private fun leave(move: () -> Unit) {
        val g = guard
        if (g == null || !g.ask { guard = null; move() }) move()
    }

    fun go(s: Screen) { state = state.go(s) }
    fun replace(s: Screen) { state = state.replace(s) }
    fun become(s: Screen) { state = state.become(s) }
    fun selectTab(root: Screen) = leave { state = state.selectTab(root) }
    fun switchMode(to: Mode) = leave { state = state.switchMode(to) }
    fun showTab(root: Screen) = leave { state = state.showTab(root) }
    fun open(to: Mode, tabRoot: Screen, screen: Screen = tabRoot) = leave { state = state.open(to, tabRoot, screen) }
    fun openFromList(listId: Long, s: Screen) = leave { state = state.openFromList(listId, s) }
    fun restart() { state = state.restarted() }
    fun dropSessions(gone: Set<String>) { state = state.withoutSessions(gone) }

    /** False when there's nothing to go back to. */
    fun back(): Boolean {
        if (state.back() == null) return false
        leave { state.back()?.let { state = it } }
        return true
    }

    companion object {
        fun saver(fallback: () -> NavState) = Saver<Navigator, String>(
            save = { it.state.encode() },
            restore = { Navigator(NavState.decode(it) ?: fallback()) },
        )
    }
}

/** What screens use to move around. A list shown beside its detail opens items in place of that detail. */
open class Nav(private val navigator: Navigator) {
    val current: Screen get() = navigator.state.top
    open fun go(s: Screen) = navigator.go(s)
    fun replace(s: Screen) = navigator.replace(s)
    fun become(s: Screen) = navigator.become(s)
    fun back(): Boolean = navigator.back()

    /** Asks [guard] before this screen is left, until [release]d. */
    fun guardLeaving(guard: LeaveGuard) { navigator.guard = guard }
    fun release(guard: LeaveGuard) { if (navigator.guard === guard) navigator.guard = null }
}

class ListPaneNav(private val navigator: Navigator, private val listId: Long) : Nav(navigator) {
    override fun go(s: Screen) = navigator.openFromList(listId, s)
}
