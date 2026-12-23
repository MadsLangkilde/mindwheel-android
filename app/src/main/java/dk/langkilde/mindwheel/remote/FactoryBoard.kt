package dk.langkilde.mindwheel.remote

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** A factory's board as the Mac shows it (`factory.board`): its lanes, what's in main, and what it does now. */
data class FactoryBoard(
    val id: String,
    val name: String,
    val status: String,
    val summary: String,
    val delivers: String,
    val main: MainState,
    val lanes: List<Lane>,
    val checkedAt: Double?,
) {
    data class MainState(
        val branch: String,
        val inMain: List<Int>,
        val waiting: List<Int>,
        val branchOnly: List<Int>,
        val text: String,
    )

    data class Lane(
        val id: String,
        val title: String,
        val caption: String,
        val count: Int,
        val cards: List<Card>,
        val empty: String,
        val more: Int,
    ) {
        val needsYou get() = id == NEEDS_YOU
    }

    data class Card(
        val workItem: Int,
        val title: String,
        val scope: String,
        /** `task`: the factory works or worked on it; `next`: it would take it. */
        val kind: String,
        val lane: String,
        val bug: Boolean,
        val url: String?,
        val strategy: String?,
        val now: String?,
        val outcome: String?,
        val busy: Boolean,
        val active: Boolean,
        val session: String?,
        val sessionTitle: String?,
        val helpers: Int,
        val questions: Int,
        val unassigned: Boolean,
        val continues: Boolean,
        val started: Double?,
        val waits: Waits?,
        val landing: Landing?,
        /** The user queued it: the factory takes it first (`factory.queue`). */
        val queued: Boolean = false,
        /** Waits in In review or Needs you with its session idle: the user may move it to Done (`factory.item.done`). */
        val canFinish: Boolean = false,
        /** In Up next with a place free: the factory takes it within seconds. */
        val starting: Boolean = false,
    ) {
        val isTask get() = kind == "task"

        /** In Up next, waiting to be taken: it can be queued first, or unqueued when [queued]. */
        val inUpNext get() = kind == "next" && (lane.isEmpty() || lane == UP_NEXT)
    }

    /**
     * Why a card needs the user: a factory question, a question its session ended with (with [previews] when it asks
     * about things to look at), something it was refused, its open pull request waiting for the user's review ([pr]),
     * or its session asking whether to move its work item on the board ([trackerAsk]: shown as the work item card).
     */
    data class Waits(
        val kind: String,
        val text: String,
        val options: List<String>,
        val question: String?,
        val previews: ChatPreviews? = null,
        val pr: ReviewPR? = null,
        val trackerAsk: TrackerAsk? = null,
    ) {
        val isReview get() = kind == REVIEW

        val title: String get() = when (kind) {
            "question" -> "The factory asks you"
            "blocked" -> "It needs your OK"
            REVIEW -> "It waits for your review"
            else -> "Its session asks you"
        }

        /** What the board card says of it in a line. */
        val line: String get() = when {
            kind == "blocked" -> title
            kind == REVIEW -> text.ifBlank { pr?.let { "Pull request #${it.number} waits for your review." } ?: title }
            trackerAsk != null -> trackerAsk.line
            else -> "Asks: $text"
        }
    }

    data class ReviewPR(val number: Int, val url: String?, val title: String)

    /** Where a card's code is: in main, in a pull request, only on a branch, or nowhere yet. */
    data class Landing(
        val state: String,
        val title: String,
        val detail: String,
        val main: String,
        val branch: String?,
        val prNumber: Int?,
        val prUrl: String?,
        val prState: String?,
        val after: Int?,
        val unpushed: Int,
        val uncommitted: Boolean,
    ) {
        val inMain get() = state == "main"
        /** On a branch of its own that main doesn't have: testing it means testing its own version. */
        val testOwnVersion get() = state in setOf("pullRequest", "pushed", "local", "mergedElsewhere")

        companion object {
            /**
             * A board card's or a Build session's `landing`; null while where its code is isn't known (`unknown`, or no
             * title), which shows no chip at all rather than "Not known".
             */
            fun parse(l: JsonObject): Landing? = parseAny(l).takeIf { it.state != "unknown" && it.title.isNotBlank() }

            private fun parseAny(l: JsonObject) = Landing(
                state = l.string("state") ?: "unknown", title = l.string("title").orEmpty(), detail = l.string("detail").orEmpty(),
                main = l.string("main") ?: "main", branch = l.string("branch"),
                prNumber = l.obj("pr").int("number"), prUrl = l.obj("pr").string("url")?.takeIf { it.isNotBlank() },
                prState = l.obj("pr").string("state"), after = l.obj("after").int("number"),
                unpushed = l.int("unpushed") ?: 0, uncommitted = l.bool("uncommitted") == true,
            )
        }
    }

    /** What a task card says it does now: it works (its session runs), or in the Working lane it waits. */
    enum class CardState(val title: String) {
        WORKING("Working"), WAITING("Waiting");

        companion object {
            fun of(c: Card): CardState? = when {
                !c.isTask -> null
                c.busy -> WORKING
                c.lane == WORKING_LANE -> WAITING
                else -> null
            }
        }
    }

    fun lane(id: String): Lane? = lanes.firstOrNull { it.id == id }
    fun card(workItem: Int): Card? = lanes.asSequence().flatMap { it.cards }.firstOrNull { it.workItem == workItem }
    val needsYou: Int get() = lane(NEEDS_YOU)?.count ?: 0

    /**
     * The board with [workItems] already in Done, first there, as the user just moved them: what the Mac shows next
     * either way. Cards that are in Done already stay as they are.
     */
    fun movedToDone(workItems: Set<Int>): FactoryBoard {
        if (workItems.isEmpty() || lane(DONE) == null) return this
        val moving = lanes.filter { it.id != DONE }.flatMap { l -> l.cards.filter { it.workItem in workItems } }
        if (moving.isEmpty()) return this
        val gone = moving.map { it.workItem }.toSet()
        return copy(lanes = lanes.map { l ->
            if (l.id == DONE) l.copy(cards = moving.map { it.copy(lane = DONE, waits = null, canFinish = false, busy = false) } + l.cards, count = l.count + moving.size)
            else {
                val kept = l.cards.filter { it.workItem !in gone }
                l.copy(cards = kept, count = (l.count - (l.cards.size - kept.size)).coerceAtLeast(0))
            }
        })
    }

    companion object {
        const val NEEDS_YOU = "needsYou"
        const val UP_NEXT = "upNext"
        const val REVIEW = "review"
        const val DONE = "done"
        const val WORKING_LANE = "working"
        val LANES = listOf(UP_NEXT, "working", NEEDS_YOU, "review", DONE)

        fun parse(o: JsonObject): FactoryBoard {
            val f = o.obj("factory")
            val main = o.obj("main")
            return FactoryBoard(
                id = f.text("id").orEmpty(), name = f.string("name") ?: "Factory", status = f.string("status") ?: "never",
                summary = o.string("summary").orEmpty(), delivers = o.obj("rules").string("delivers").orEmpty(),
                main = MainState(
                    branch = main.string("branch") ?: "main", inMain = main.ints("inMain"), waiting = main.ints("waiting"),
                    branchOnly = main.ints("branchOnly"), text = main.string("text").orEmpty(),
                ),
                lanes = o.objects("lanes").map(::lane).sortedBy { LANES.indexOf(it.id).let { i -> if (i < 0) LANES.size else i } },
                checkedAt = o.double("checked"),
            )
        }

        private fun lane(o: JsonObject) = Lane(
            id = o.string("id").orEmpty(), title = o.string("title").orEmpty(), caption = o.string("caption").orEmpty(),
            count = o.int("count") ?: o.objects("cards").size, cards = o.objects("cards").mapNotNull(::card),
            empty = o.string("empty") ?: "Nothing.", more = o.int("more") ?: 0,
        )

        private fun card(o: JsonObject): Card? {
            val id = o.int("workItem") ?: return null
            return Card(
                workItem = id, title = o.string("title").orEmpty(), scope = o.string("scope").orEmpty(),
                kind = o.string("kind") ?: "task", lane = o.string("lane").orEmpty(), bug = o.bool("bug") == true,
                url = o.string("url")?.takeIf { it.isNotBlank() }, strategy = o.string("strategy")?.takeIf { it.isNotBlank() },
                now = o.string("now")?.takeIf { it.isNotBlank() }, outcome = o.string("outcome"),
                busy = o.bool("busy") == true, active = o.bool("active") ?: true,
                session = o.string("session"), sessionTitle = o.string("sessionTitle"), helpers = o.int("helpers") ?: 0,
                questions = o.int("questions") ?: 0, unassigned = o.bool("unassigned") == true, continues = o.bool("continues") == true,
                started = o.double("started"),
                waits = o.obj("waits")?.let { w ->
                    Waits(
                        w.string("kind") ?: "session", w.string("text").orEmpty(), w.strings("options"), w.string("question"),
                        previews = ChatPreviews.parse(w.obj("previews")),
                        pr = w.obj("pr")?.let { p ->
                            p.int("number")?.let { n -> ReviewPR(n, p.string("url")?.takeIf { it.isNotBlank() }, p.string("title").orEmpty()) }
                        },
                        trackerAsk = TrackerAsk.parse(w.obj("trackerAsk")),
                    )
                },
                landing = o.obj("landing")?.let(Landing::parse),
                queued = o.bool("queued") == true,
                canFinish = o.bool("canFinish") == true,
                starting = o.bool("starting") == true,
            )
        }

        private fun JsonObject?.ints(key: String): List<Int> = array(key).mapNotNull { (it as? JsonPrimitive)?.intOrNull }
    }
}
