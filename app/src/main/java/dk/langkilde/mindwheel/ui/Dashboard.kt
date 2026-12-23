package dk.langkilde.mindwheel.ui

/** A card Home can show; the user picks which and in what order (Customise). */
enum class DashboardCard(val id: String, val title: String, val about: String, val byDefault: Boolean) {
    ASK("ask", "Ask MindWheel", "The questions you asked lately; tap it to ask another", true),
    NEEDS_YOU("needsYou", "Needs you", "Questions and sessions that wait for you; hidden while nothing waits", true),
    WORKING("working", "Working now", "Sessions working right now", true),
    RECENT("recent", "Recent sessions", "The five sessions you were in last", true),
    FACTORIES("factories", "Factories", "One line each: what it does and what waits", true),
    TODAY("today", "Today", "What's on your calendar today", false),
    FACTS("facts", "Facts to approve", "New facts waiting for your yes or no", false),
    BUILDS("builds", "Builds", "The latest test build", false),
    USAGE("usage", "Usage", "How much of your AI plan is used", false),
    PULL_REQUESTS("pullRequests", "Pull requests", "Pull requests waiting for your review", false),
    REMINDERS("reminders", "Reminders", "Your open reminders", false),
    MEETINGS("meetings", "Meetings", "Today's meetings and their notes", false),
    ;

    companion object {
        fun of(id: String): DashboardCard? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Which cards Home shows, in the user's order: every card is listed once, on or off. Stored on the phone as one line,
 * `ask,needsYou,-today,…` (a `-` for an off card); cards it doesn't name (new ones) come last, as they are by default.
 */
data class DashboardConfig(val cards: List<Pair<DashboardCard, Boolean>>) {
    val shown: List<DashboardCard> get() = cards.filter { it.second }.map { it.first }

    fun isOn(card: DashboardCard): Boolean = cards.firstOrNull { it.first == card }?.second == true

    fun toggled(card: DashboardCard, on: Boolean): DashboardConfig = copy(cards = cards.map { if (it.first == card) card to on else it })

    /** [card] moved to [to] (0 = first). */
    fun moved(card: DashboardCard, to: Int): DashboardConfig {
        val from = cards.indexOfFirst { it.first == card }
        if (from < 0) return this
        val list = cards.toMutableList()
        val item = list.removeAt(from)
        list.add(to.coerceIn(0, list.size), item)
        return copy(cards = list)
    }

    val isDefault: Boolean get() = this == DEFAULT

    fun encode(): String = if (isDefault) "" else cards.joinToString(",") { (c, on) -> (if (on) "" else "-") + c.id }

    companion object {
        val DEFAULT = DashboardConfig(DashboardCard.entries.map { it to it.byDefault })

        fun parse(s: String?): DashboardConfig {
            if (s.isNullOrBlank()) return DEFAULT
            val named = s.split(',').map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull { part ->
                val off = part.startsWith("-")
                DashboardCard.of(part.removePrefix("-"))?.let { it to !off }
            }.distinctBy { it.first }
            val rest = DashboardCard.entries.filter { c -> named.none { it.first == c } }.map { it to it.byDefault }
            return DashboardConfig(named + rest)
        }
    }
}

/** The sessions Home's cards list, from `sessions.list`, so a card follows the Mac as soon as a session changes. */
object DashboardSessions {
    private fun open(all: List<SessionInfo>) = all.filter { !it.archived }

    fun isWorking(s: SessionInfo) = !s.needsYou && (s.busy || s.state == "working")

    /** Those that wait for the user, newest first. */
    fun needsYou(all: List<SessionInfo>): List<SessionInfo> = open(all).filter { it.needsYou }.sortedByDescending { it.updated }

    fun working(all: List<SessionInfo>): List<SessionInfo> = open(all).filter(::isWorking).sortedByDescending { it.updated }

    /** The [n] last touched that neither wait nor work (those have cards of their own). */
    fun recent(all: List<SessionInfo>, n: Int = 5): List<SessionInfo> =
        open(all).filter { !it.needsYou && !isWorking(it) }.sortedByDescending { it.updated }.take(n)
}
