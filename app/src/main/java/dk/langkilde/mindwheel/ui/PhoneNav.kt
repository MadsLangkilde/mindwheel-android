package dk.langkilde.mindwheel.ui

/**
 * A place the phone can show: as a bottom tab, or as a row in More. [covers] are the `app.structure` section ids it
 * holds, so their needs-you counts show on it and they aren't listed again in More.
 */
data class Place(
    val id: String,
    val title: String,
    val icon: String,
    val screen: Screen,
    val covers: Set<String> = setOf(id),
)

/** The tabs of one mode: Home, the user's own, and More. */
data class TabSet(val mode: Mode, val tabs: List<Place>) {
    val ids: List<String> get() = tabs.map { it.id }

    /** The tab whose root is [root], or null when [root] is not a tab of this mode. */
    fun tabOf(root: Screen): Place? = tabs.firstOrNull { it.screen == root }
}

/**
 * The user's tabs between Home and More in each mode, as many as they like (none too), stored on the phone as
 * `plan=a,b,c;build=d` (`build=` for none). A mode it doesn't name takes [PhoneNav.DEFAULT_TABS].
 */
data class TabChoice(val picks: Map<Mode, List<String>> = emptyMap()) {
    fun of(mode: Mode): List<String> = picks[mode] ?: PhoneNav.DEFAULT_TABS.getValue(mode)

    fun with(mode: Mode, ids: List<String>): TabChoice {
        val clean = ids.filter { it != PhoneNav.HOME && it != PhoneNav.MORE }.distinct().take(PhoneNav.MOST_FREE)
        return if (clean == PhoneNav.DEFAULT_TABS[mode]) TabChoice(picks - mode) else TabChoice(picks + (mode to clean))
    }

    fun reset(mode: Mode): TabChoice = TabChoice(picks - mode)

    fun encode(): String = Mode.entries.mapNotNull { m -> picks[m]?.let { "${m.id}=${it.joinToString(",")}" } }.joinToString(";")

    companion object {
        fun parse(s: String?): TabChoice {
            if (s.isNullOrBlank()) return TabChoice()
            val picks = s.split(';').mapNotNull { part ->
                val (mode, list) = part.split('=', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
                val m = Mode.entries.firstOrNull { it.id == mode.trim() } ?: return@mapNotNull null
                m to list.split(',').map { it.trim() }.filter { it.isNotEmpty() && it != PhoneNav.HOME && it != PhoneNav.MORE }.distinct()
            }.toMap()
            return TabChoice(picks)
        }
    }
}

/** A row in More: the place, and how many things in it wait for the user. */
data class MoreRow(val place: Place, val subtitle: String = "", val badge: Int = 0)

/** What the More tab lists for a mode: the mode's own places first, then the shared ones; Settings comes after. */
data class MoreModel(val modePlaces: List<MoreRow>, val shared: List<MoreRow>) {
    val badge: Int get() = modePlaces.sumOf { it.badge } + shared.sumOf { it.badge }
}

/** The sessions the sessions menu shows at the top, and Home's Recent tile: what needs you, what works, the latest. */
data class SessionGlance(val needsYou: List<SessionInfo>, val working: List<SessionInfo>, val recent: List<SessionInfo>) {
    val isEmpty: Boolean get() = needsYou.isEmpty() && working.isEmpty() && recent.isEmpty()
}

/**
 * The phone's navigation, without UI: Plan and Build are two apps in one, each with its own bottom tabs (Home, those
 * the user picks, More), badges from `app.structure`, its own More list, and where a notification or link lands.
 * Sessions are never a tab: they are in the menu the top bar opens from the left, in either mode.
 */
object PhoneNav {
    const val HOME = "home"
    const val MORE = "more"

    /** The phone's own places, by their stable ids. */
    val TAB_IDS = listOf("home", "knowledge", "meetings", "factories", "work", "test", "voice", "more")

    /** The most tabs there may be between Home and More, on the widest window. */
    const val MOST_FREE = 6

    /** How narrow a tab on the phone's tab bar may get before its label no longer fits. */
    private const val MIN_TAB_DP = 56f

    /** The tab bar's inset from the window's edges on a phone. */
    private const val BAR_INSET_DP = 28f

    /**
     * How many tabs fit between Home and More in a window [widthDp] wide: on a phone, as many as leave each tab room
     * for its label; beside a wide window's rail, [MOST_FREE].
     */
    fun freeSlots(widthDp: Float): Int =
        if (WidthClass.of(widthDp) != WidthClass.COMPACT) MOST_FREE
        else (((widthDp - BAR_INSET_DP) / MIN_TAB_DP).toInt() - 2).coerceIn(0, MOST_FREE)

    val DEFAULT_TABS: Map<Mode, List<String>> = mapOf(
        Mode.PLAN to listOf("backlog", "knowledge", "meetings"),
        Mode.BUILD to listOf("factories", "work", "test"),
    )

    private val KNOWLEDGE_SECTIONS = setOf(
        "knowledge", "notes", "inbox", "decisions", "facts", "architecture", "ideas", "research", "references", "followups",
        "discussions", "tags", "people",
    )

    /** Sections that are shared places in More, the sessions menu's, or ones the phone has no use for as a mode's place. */
    private val NOT_MODE_PLACES = setOf(HOME, MORE, "project", "projects", "assistant", "voice", "sessions", "archived")

    fun home(mode: Mode) = Place(HOME, "Home", "home", Screen.Home(mode.id))
    val more = Place(MORE, "More", "more", Screen.More)

    /** One of the phone's own places in [mode]; null for an id that isn't one. */
    fun phonePlace(id: String, mode: Mode): Place? = when (id) {
        HOME -> home(mode)
        "knowledge" -> Place("knowledge", "Knowledge", "knowledge", Screen.Knowledge, KNOWLEDGE_SECTIONS)
        "meetings" -> Place("meetings", "Meetings", "meetings", Screen.Meetings, setOf("meetings", "meetingNotes"))
        "factories" -> Place("factories", "Factories", "factories", Screen.Factories, setOf("factories"))
        "work" -> Place("work", "Work", "work", Screen.Work, setOf("work", "overview", "myWork", "pullRequests", "prs", "backlog"))
        "test" -> Place("test", "Test", "testing", Screen.Test, setOf("test", "testing"))
        "voice" -> Place("voice", "Voice", "voice", Screen.Voice, setOf("voice"))
        MORE -> more
        else -> null
    }

    /** The phone's own places each mode offers, Home and More aside. Voice is in both. */
    fun phonePlaceIds(mode: Mode): List<String> = when (mode) {
        Mode.PLAN -> listOf("knowledge", "meetings", "voice")
        Mode.BUILD -> listOf("factories", "work", "test", "voice")
    }

    /**
     * Every place of [mode] that can be a tab, Home and More aside: the phone's own, then the mode's `app.structure`
     * sections that none of those holds, in the Mac's order.
     */
    fun places(mode: Mode, sections: List<NavSection>, kb: Collection<String> = emptyList()): List<Place> {
        val own = phonePlaceIds(mode).mapNotNull { phonePlace(it, mode) }
        val covered = own.flatMap { it.covers }.toSet()
        val fromMac = sections.distinctBy { it.id }
            .filter { it.id !in NOT_MODE_PLACES && it.id !in covered && !it.id.startsWith("scope:") }
            .map { Place(it.id, it.title, it.id, it.screen(mode, kb)) }
        return own + fromMac
    }

    /**
     * The mode's tabs: Home, the user's picks in their order, and More; as many picks as there are, up to [slots]
     * (what fits). A pick that is gone (the Mac no longer has that section, or hasn't said yet) leaves its slot to the
     * defaults, then to the other places in order, so the bar keeps the length the user chose.
     */
    fun tabs(mode: Mode, places: List<Place>, picks: List<String>, slots: Int = MOST_FREE): TabSet {
        val byId = places.associateBy { it.id }
        val wanted = picks.filter { it != HOME && it != MORE }.distinct()
        val count = minOf(wanted.size, slots.coerceAtLeast(0))
        val chosen = (wanted + DEFAULT_TABS.getValue(mode) + places.map { it.id })
            .filter { it in byId }.distinct().take(count)
        return TabSet(mode, listOf(home(mode)) + chosen.map(byId::getValue) + more)
    }

    /**
     * A section's badge: how many things in it wait for the user, counted the way its screen lists them, so opening
     * it shows exactly those. The Mac's other counts (today's plan, open items, sessions in all) are totals, not things
     * that wait, so they get none. [inbox] is the Inbox screen's own list size: everything in the inbox waits.
     */
    fun badge(s: NavSection, mode: Mode, inbox: Int? = null): Int = when (s.id) {
        "sessions", "factories" -> s.needsYou
        "overview", "myWork" -> if (mode == Mode.BUILD) s.needsYou else 0
        "inbox" -> if (mode == Mode.PLAN) inbox ?: 0 else 0
        else -> 0
    }

    /** What waits for the user in the mode's sessions: the count on the button that opens the sessions menu. */
    fun sessionsBadge(mode: Mode, sections: List<NavSection>): Int =
        sections.filter { it.id == "sessions" }.sumOf { badge(it, mode) }

    /** A place's badge: its sections' badges, and facts to approve on Knowledge (its first row). */
    fun placeBadge(p: Place, mode: Mode, sections: List<NavSection>, inbox: Int? = null, factsToApprove: Int = 0): Int =
        sections.distinctBy { it.id }.filter { it.id in p.covers }.sumOf { badge(it, mode, inbox) } +
            if (p.id == "knowledge") factsToApprove else 0

    /** What waits in [mode] as a whole: the count on its segment of the switch when the user is in the other mode. */
    fun modeBadge(mode: Mode, sections: List<NavSection>, inbox: Int? = null, factsToApprove: Int = 0): Int =
        sections.distinctBy { it.id }.sumOf { badge(it, mode, inbox) } + if (mode == Mode.PLAN) factsToApprove else 0

    /** The shared places, in the order More lists them; Instances only when the Mac has more than one. */
    fun sharedPlaces(mode: Mode, instances: Boolean = true): List<MoreRow> = listOfNotNull(
        MoreRow(Place("ask", "Ask MindWheel", "ask", Screen.NewSession(mode.id)), "Type or talk; anything the Mac can do"),
        MoreRow(phonePlace("voice", mode)!!, "Talk to MindWheel, hands free"),
        MoreRow(Place("usage", "Usage", "usage", Screen.Usage), "How much of your AI plan is used"),
        MoreRow(Place("projects", "Projects", "projects", Screen.Projects), "The Mac's projects: their folders and scopes"),
        if (instances) MoreRow(Place("instances", "Instances", "instances", Screen.Instances), "Knowledge bases of their own, one open at a time") else null,
        MoreRow(Place("network", "Network", "network", Screen.Network), "Who may connect to your Mac, and join requests"),
        MoreRow(Place("otherMindWheels", "Other MindWheels", "factories", Screen.OtherMindWheels()), "Other people's MindWheels and what they share"),
        MoreRow(Place("skills", "Skills and plugins", "skills", Screen.SkillsTools()), "The AI's skills, plugins and tools"),
        MoreRow(Place("allActions", "All actions", "allActions", Screen.AllActions()), "Everything the Mac can do, by area"),
        MoreRow(Place("people", "People", "people", Screen.People), "Colleagues and people added by name"),
        MoreRow(Place("tags", "Tags", "tags", Screen.Tags), "Everything with a tag"),
        MoreRow(Place("sharing", "Private and shared", "sharing", Screen.SharingDefaults()), "Which kinds of entries go into the project's repository"),
    )

    /**
     * The More tab of [mode]: the mode's places that aren't tabs, in the Mac's order (a phone place where the first
     * section it holds is), then the shared places that aren't tabs.
     */
    fun more(
        mode: Mode,
        places: List<Place>,
        tabs: TabSet,
        sections: List<NavSection>,
        inbox: Int? = null,
        factsToApprove: Int = 0,
        instances: Boolean = true,
    ): MoreModel {
        val order = sections.map { it.id }
        fun rank(p: Place): Int = order.indexOfFirst { it in p.covers }.let { if (it < 0) Int.MAX_VALUE else it }
        val tabIds = tabs.ids.toSet()
        val own = places.filter { it.id !in tabIds && it.id != "voice" }
            .withIndex().sortedWith(compareBy({ rank(it.value) }, { it.index })).map { it.value }
            .map { MoreRow(it, badge = placeBadge(it, mode, sections, inbox, factsToApprove)) }
        val shared = sharedPlaces(mode, instances).filter { it.place.id !in tabIds }
        return MoreModel(own, shared)
    }

    /** A badge's text: the count, or 99+. */
    fun badgeText(n: Int): String = if (n > 99) "99+" else "$n"

    /**
     * The mode's sessions at a glance: every one that needs the user (newest first), those working, then the [recent]
     * latest others. Archived ones stay out, and so do Build's overview session and its questions from Ask MindWheel
     * unless they need the user: the work is what Build lists here.
     */
    fun glance(all: List<SessionInfo>, mode: Mode, recent: Int = 3): SessionGlance {
        val mine = all.filter { inMode(it, mode) }.sortedByDescending { it.updated }
        val needs = mine.filter { it.needsYou }
        val working = mine.filter { !it.needsYou && (it.busy || it.state == "working") }
        val rest = mine.filter { !it.needsYou && !(it.busy || it.state == "working") }.take(recent)
        return SessionGlance(needs, working, rest)
    }

    private fun inMode(s: SessionInfo, mode: Mode): Boolean = !s.archived && when (mode) {
        Mode.BUILD -> s.space == "build" && (s.needsYou || (s.role != "overseer" && !s.ask))
        else -> s.space != "build"
    }

    /** The mode a screen belongs to; null when it fits either (it then opens in the mode the user is in). */
    fun modeOf(s: Screen): Mode? = when (s) {
        is Screen.Home -> Mode.of(s.space)
        is Screen.Sessions -> Mode.of(s.space)
        is Screen.NewSession -> if (s.factory != null) Mode.BUILD else null
        Screen.Factories, is Screen.FactoriesOnly, is Screen.FactoryBoard, is Screen.FactoryItem, is Screen.FactoryEditor,
        is Screen.FactorySharing, is Screen.GuestFactory, Screen.Test, is Screen.BuildLog, Screen.Work, Screen.MyWork,
        Screen.Backlog, Screen.PullRequests, is Screen.PullRequest, is Screen.NewTask, is Screen.OutsideSession,
        is Screen.WorkItemDetail -> Mode.BUILD
        Screen.Knowledge, is Screen.Facts, Screen.FactsToApprove, is Screen.Followups, Screen.Meetings, is Screen.MeetingDetail,
        Screen.LiveMeeting, Screen.MacMeeting, Screen.MeetingNotes, is Screen.MeetingNote, Screen.Discussions, is Screen.NewEntry -> Mode.PLAN
        else -> null
    }

    /** The phone place that holds a screen, by id; null for one that is only reached from More. */
    fun placeOf(s: Screen): String? = when (s) {
        is Screen.Home -> HOME
        is Screen.Sessions, is Screen.SessionChat, is Screen.OutsideSession -> "sessions"
        is Screen.NewSession -> if (s.ask) null else "sessions"
        Screen.Knowledge, is Screen.Facts, Screen.FactsToApprove, is Screen.Followups, is Screen.Entry, is Screen.NewEntry,
        Screen.Discussions, Screen.Tags, Screen.People -> "knowledge"
        Screen.Meetings, is Screen.MeetingDetail, Screen.LiveMeeting, Screen.MacMeeting, Screen.MeetingNotes, is Screen.MeetingNote -> "meetings"
        Screen.Factories, is Screen.FactoriesOnly, is Screen.FactoryBoard, is Screen.FactoryItem, is Screen.FactoryEditor,
        is Screen.FactorySharing -> "factories"
        Screen.Test, is Screen.BuildLog -> "test"
        Screen.Work, Screen.MyWork, Screen.Backlog, Screen.PullRequests, is Screen.PullRequest, is Screen.WorkItemDetail, is Screen.NewTask -> "work"
        Screen.Voice -> "voice"
        Screen.More -> MORE
        else -> null
    }

    /**
     * Where a notification or link lands: the mode first (the screen's own, else [current]), then the tab of that mode
     * that holds it; when none does, More. Test falls back to Work, which shows Testing too; a session opens over Home.
     */
    fun destination(s: Screen, current: Mode, tabsOf: (Mode) -> TabSet): Pair<Mode, Screen> {
        val mode = modeOf(s) ?: current
        val tabs = tabsOf(mode)
        val place = placeOf(s)
        val tab = tabs.tabs.firstOrNull { it.id == place }
            ?: (if (place == "test") tabs.tabs.firstOrNull { it.id == "work" } else null)
            ?: (if (place == "sessions") tabs.tabs.first() else null)
            ?: tabs.tabs.firstOrNull { it.screen == s }
            ?: more
        return mode to tab.screen
    }
}

/**
 * The Sessions tab's source chips: in Plan, Questions apart from the rest; in Build, MindWheel's own sessions or
 * those started outside it, by where (a terminal, Claude desktop). Only shown when there is more than one source.
 */
object SessionSources {
    const val QUESTIONS = "questions"
    const val MINDWHEEL = "mindwheel"

    fun of(mode: Mode, sessions: List<SessionInfo>, outside: List<dk.langkilde.mindwheel.remote.OutsideSession>): List<Pair<String, String>> = when (mode) {
        Mode.PLAN -> if (sessions.any { it.space != "build" && !it.archived && SessionGroups.kindOf(it) == QUESTIONS }) listOf(QUESTIONS to "Questions") else emptyList()
        Mode.BUILD -> {
            val origins = outside.filter { !it.ignored }.distinctBy { it.origin }.map { it.origin to it.originTitle }
            if (origins.isEmpty()) emptyList() else listOf(MINDWHEEL to "MindWheel") + origins
        }
    }

    fun sessions(all: List<SessionInfo>, mode: Mode, source: String?): List<SessionInfo> = when {
        source == null || source == MINDWHEEL -> all
        mode == Mode.PLAN && source == QUESTIONS -> all.filter { SessionGroups.kindOf(it) == QUESTIONS }
        else -> emptyList()
    }

    fun outside(all: List<dk.langkilde.mindwheel.remote.OutsideSession>, source: String?): List<dk.langkilde.mindwheel.remote.OutsideSession> = when (source) {
        null -> all
        MINDWHEEL, QUESTIONS -> emptyList()
        else -> all.filter { it.origin == source }
    }
}
