package dk.langkilde.mindwheel.ui

import dk.langkilde.mindwheel.remote.FactoryBoard
import dk.langkilde.mindwheel.remote.TimeText
import dk.langkilde.mindwheel.remote.array
import dk.langkilde.mindwheel.remote.bool
import dk.langkilde.mindwheel.remote.double
import dk.langkilde.mindwheel.remote.int
import dk.langkilde.mindwheel.remote.obj
import dk.langkilde.mindwheel.remote.objects
import dk.langkilde.mindwheel.remote.string
import dk.langkilde.mindwheel.remote.strings
import dk.langkilde.mindwheel.remote.text
import kotlinx.serialization.json.JsonObject
import java.text.DateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date

data class EntrySummary(
    val id: String,
    val section: String,
    val title: String,
    val date: String,
    val summary: String,
    val tags: List<String>,
    val fields: Map<String, String>,
) {
    fun field(k: String) = fields[k]?.takeIf { it.isNotBlank() }

    companion object {
        fun parse(o: JsonObject) = EntrySummary(
            id = o.text("id").orEmpty(),
            section = o.string("section").orEmpty(),
            title = o.string("title") ?: o.text("id").orEmpty(),
            date = o.string("date").orEmpty(),
            summary = o.string("summary").orEmpty(),
            tags = o.strings("tags"),
            fields = o.obj("fields")?.keys?.associateWith { k -> o.obj("fields").text(k).orEmpty() }.orEmpty(),
        )

        fun list(o: JsonObject, key: String = "entries") = o.objects(key).map(::parse)
    }
}

data class WorkItem(
    val id: Int,
    val type: String,
    val title: String,
    val state: String,
    val stage: String,
    val sprint: String,
    val assignee: String,
    val mine: Boolean,
    val url: String,
    val tags: List<String>,
    val tasks: List<Task>,
    val raw: JsonObject,
) {
    data class Task(val id: Int, val title: String, val state: String, val assignee: String)

    val sprintName get() = sprint.substringAfterLast('\\')

    companion object {
        fun parse(o: JsonObject) = WorkItem(
            id = o.int("id") ?: 0, type = o.string("type").orEmpty(), title = o.string("title").orEmpty(),
            state = o.string("state").orEmpty(), stage = o.string("stage").orEmpty(), sprint = o.string("sprint").orEmpty(),
            assignee = o.string("assignee").orEmpty(), mine = o.bool("mine") == true, url = o.string("url").orEmpty(),
            tags = o.strings("tags"),
            tasks = o.objects("tasks").map {
                Task(it.int("id") ?: 0, it.string("title").orEmpty(), it.string("state").orEmpty(), it.string("assignee").orEmpty())
            },
            raw = o,
        )
    }
}

data class SessionInfo(
    val id: String,
    val title: String,
    val space: String,
    val role: String,
    val state: String,
    val busy: Boolean,
    val updated: Double,
    val count: Int,
    val scope: String? = null,
    /** What the session is for, as Plan's Sessions page groups it (`assistant`, `workItems`, `research`…). */
    val kind: String? = null,
    val kindTitle: String? = null,
    val archived: Boolean = false,
    /** Where it was started from (an idea, a research entry…), for the row's subtitle. */
    val origin: String? = null,
    /** The Build lead it works under, when the Mac says. */
    val lead: String? = null,
    /** What the Mac says; older Macs don't, and the state tells. */
    val needsYouFlag: Boolean? = null,
    /** Its last reply asks something the user has since left behind in a session of the same work. */
    val questionLeftBehind: Boolean = false,
    /** A conversation that lives in its own place on the Mac (a meeting's chat, a goal's coach, Ask): where. */
    val linkScreen: String? = null,
    val linkId: String? = null,
    /** Why it needs the user, in a line, when the Mac says. */
    val waitsFor: String? = null,
    /** Its last reply ends with a question but no options and nothing else waits: shown quietly, not as Needs you. */
    val waitsForReply: String? = null,
    /** The software factory that started it, and the work item. */
    val factoryId: String? = null,
    val factoryName: String? = null,
    val factoryItem: Int? = null,
    /** A usage limit stopped it; it carries on by itself at [resumesAt] (seconds since 1970). */
    val limitStopped: Boolean = false,
    val resumesAt: Double? = null,
    /** Where a Build session's code is, once the Mac looked: in main, a pull request, only a branch. */
    val landing: FactoryBoard.Landing? = null,
    /** What became of a Build session's pull request once it merged or closed, and whether it offers to archive. */
    val prOutcome: dk.langkilde.mindwheel.remote.PROutcome? = null,
    /** Started from Ask MindWheel: a question, listed apart from the work sessions. */
    val ask: Boolean = false,
    /** Whether the user keeps it: `undecided`, `saved` or `incognito`; null for sessions without the choice. */
    val keeping: String? = null,
    /** Messages waiting for the turn running now. */
    val queued: Int = 0,
    /** The software factory the user started it about (`aboutFactory`), not one a factory started. */
    val aboutFactoryId: String? = null,
    val aboutFactoryName: String? = null,
    /** A question the session put to the overview session, which the user may answer too (`session.send`). */
    val asks: SessionAsk? = null,
    /** It tried to archive itself without the user's word: ask "Archive this session?" with Archive and Keep It Open. */
    val asksArchive: Boolean = false,
    /** Its work is done and it waits for the user to archive it or keep it open (`offersArchive`). */
    val offersArchive: Boolean = false,
    /** A Claude Code background session a project's skill started; its lead talks to it, and the user can too. */
    val background: SessionBackground? = null,
    /** It asked to have folders trusted in Claude Code, which `claude --bg` needs: answered with `session.trust`. */
    val trustAsk: TrustAsk? = null,
    /** The index in its items of the reply whose question waits on the user (Macs with the `asking` feature). */
    val asking: Int? = null,
    /** Where it is in its work (Macs with the `progress` feature). */
    val progress: dk.langkilde.mindwheel.remote.SessionProgress? = null,
    /** Its turn failed because Claude couldn't be reached; the Mac carries on by itself once it answers. */
    val connectionLost: Boolean = false,
    /** Its last error can be retried with `session.retry`. */
    val canRetry: Boolean = false,
    /** Its turn failed because Claude isn't signed in on the Mac; it carries on by itself once signed in. */
    val needsSignIn: Boolean = false,
    /** While it needs the user: the reply it waits on, its choices and previews (Mac 2026-12-17 and later). */
    val question: WaitingQuestion? = null,
    /** A repository it works in that isn't a project in MindWheel, offered to add (`session.folder`). */
    val foreignFolder: String? = null,
    /** It carries on a session started outside MindWheel: `together` or `takeOver`. */
    val carry: String? = null,
    /** It asks whether to move its work item on the board (`trackerAsk`); counts as Needs you. */
    val trackerAsk: dk.langkilde.mindwheel.remote.TrackerAsk? = null,
) {
    /** "Limit · carries on 14:32", for a session a usage limit stopped. */
    fun limitText(now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String? =
        if (!limitStopped) null else "Limit · carries on " + (resumesAt?.let { TimeText.at(it, now, zone) } ?: "by itself")

    /** "Pixel Elements backlog · #7": where a factory session comes from. */
    val factoryText: String? get() = factoryName?.let { n -> n + (factoryItem?.let { " · #$it" } ?: "") }

    /** Nothing of it is kept: archiving deletes it. */
    val incognito: Boolean get() = keeping == "incognito"

    val needsYou: Boolean get() = !archived && (needsYouFlag ?: (state == "waiting" || state == "blocked"))

    /**
     * Done, and waits only for the user's word to archive it: "Can be archived", not counted as waiting. A Mac older
     * than 2026-12-16 sends `needsYou` true with `offersArchive`, and that stays "Needs you".
     */
    val canBeArchived: Boolean get() = offersArchive && !archived && !needsYou

    val isLink: Boolean get() = linkScreen != null || id.startsWith("link:")

    val updatedText: String
        get() = if (updated <= 0) "" else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date((updated * 1000).toLong()))

    companion object {
        fun parse(o: JsonObject) = SessionInfo(
            id = o.text("id").orEmpty(), title = o.string("title") ?: "Session", space = o.string("space") ?: "plan",
            role = o.string("role").orEmpty(), state = o.string("state").orEmpty(), busy = o.bool("busy") == true,
            updated = o.double("updated") ?: 0.0, count = o.int("count") ?: 0,
            scope = o.string("scope"), kind = o.string("kind"), kindTitle = o.string("kindTitle"),
            archived = o.bool("archived") == true,
            origin = o.string("origin") ?: o.obj("origin")?.let { it.string("title") ?: it.text("id") },
            lead = o.string("lead"),
            needsYouFlag = o.bool("needsYou"),
            questionLeftBehind = o.bool("questionLeftBehind") == true,
            linkScreen = o.obj("link")?.string("screen"),
            linkId = o.obj("link")?.text("id"),
            waitsFor = o.string("waitsFor")?.takeIf { it.isNotBlank() },
            waitsForReply = o.string("waitsForReply")?.takeIf { it.isNotBlank() },
            factoryId = o.obj("factory")?.text("id"),
            factoryName = o.obj("factory")?.string("name"),
            factoryItem = o.obj("factory")?.int("workItem"),
            limitStopped = o.bool("limitStopped") == true,
            resumesAt = o.double("resumesAt"),
            landing = o.obj("landing")?.let(FactoryBoard.Landing::parse),
            prOutcome = dk.langkilde.mindwheel.remote.PROutcome.parse(o.obj("prOutcome")),
            ask = o.bool("ask") == true,
            keeping = o.string("keeping") ?: if (o.bool("incognito") == true) "incognito" else null,
            queued = o.int("queued")?.coerceAtLeast(0) ?: 0,
            aboutFactoryId = o.obj("aboutFactory")?.text("id")?.takeIf { it.isNotBlank() },
            aboutFactoryName = o.obj("aboutFactory")?.string("name"),
            asks = SessionAsk.parse(o.obj("asks")),
            question = WaitingQuestion.parse(o.obj("question")),
            asksArchive = o.bool("asksArchive") == true,
            offersArchive = o.bool("offersArchive") == true,
            background = SessionBackground.parse(o.obj("background")),
            trustAsk = TrustAsk.parse(o.obj("trustAsk")),
            asking = o.int("asking")?.takeIf { it >= 0 },
            progress = dk.langkilde.mindwheel.remote.SessionProgress.parse(o.obj("progress")),
            connectionLost = o.bool("connectionLost") == true,
            canRetry = o.bool("canRetry") == true,
            needsSignIn = o.bool("needsSignIn") == true,
            foreignFolder = o.string("foreignFolder")?.takeIf { it.isNotBlank() },
            carry = o.string("carry")?.takeIf { it.isNotBlank() },
            trackerAsk = dk.langkilde.mindwheel.remote.TrackerAsk.parse(o.obj("trackerAsk")),
        )
    }
}

/**
 * `background` on a session: its Claude Code id and name, `attach`, the command that opens it in Terminal, and while
 * it is blocked, `prompt`, what it waits for in Claude Code.
 */
data class SessionBackground(val id: String, val name: String, val attach: String, val prompt: BackgroundPrompt? = null) {
    companion object {
        fun parse(o: JsonObject?): SessionBackground? {
            if (o == null) return null
            return SessionBackground(o.text("id").orEmpty(), o.string("name").orEmpty(), o.string("attach").orEmpty(),
                BackgroundPrompt.parse(o.obj("prompt")))
        }
    }
}

/**
 * `background.prompt`: a permission (`permission`, with the command or file in `detail`), a new MCP server or a
 * question; answered by the option's index.
 */
data class BackgroundPrompt(val title: String, val detail: String, val options: List<String>, val permission: Boolean = false) {
    companion object {
        fun parse(o: JsonObject?): BackgroundPrompt? {
            if (o == null) return null
            val options = o.strings("options")
            val title = o.string("title")?.trim().orEmpty()
            if (title.isEmpty() && options.isEmpty()) return null
            return BackgroundPrompt(title, o.string("detail")?.trim().orEmpty(), options, o.bool("permission") == true)
        }
    }
}

/** `trustAsk` on a session: the folders to trust in Claude Code, and why. */
data class TrustAsk(val folders: List<String>, val why: String) {
    val title: String get() = if (folders.size == 1) "Trust this folder in Claude Code?" else "Trust these folders in Claude Code?"

    val caption: String
        get() = (if (why.isEmpty()) "" else "$why. ") +
            "Claude Code can then run sessions there that read and change its files, as the trust prompt in a terminal allows."

    companion object {
        fun parse(o: JsonObject?): TrustAsk? {
            if (o == null) return null
            val folders = o.strings("folders").filter { it.isNotBlank() }
            if (folders.isEmpty()) return null
            return TrustAsk(folders, o.string("why")?.trim().orEmpty())
        }

        /** /Users/me/projects/app as ~/projects/app. */
        fun tilde(path: String): String =
            Regex("^/Users/[^/]+(?=/|$)").find(path)?.let { "~" + path.substring(it.range.last + 1) } ?: path
    }
}

/** `asks` on a session: the question, and the answers offered (a "(Recommended)" one marked, as in ```choices). */
/** `sessions.list`'s `question`: what a session that needs the user waits on, so its card needs no `session.get`. */
data class WaitingQuestion(val text: String, val options: List<String>, val previews: dk.langkilde.mindwheel.remote.ChatPreviews?) {
    companion object {
        fun parse(o: JsonObject?): WaitingQuestion? {
            if (o == null) return null
            val text = o.string("text")?.trim().orEmpty()
            val options = o.strings("options").filter { it.isNotBlank() }
            if (text.isEmpty() && options.isEmpty()) return null
            return WaitingQuestion(text, options, dk.langkilde.mindwheel.remote.ChatPreviews.parse(o.obj("previews")))
        }
    }
}

data class SessionAsk(val question: String, val options: List<dk.langkilde.mindwheel.remote.ChoiceOption>) {
    companion object {
        fun parse(o: JsonObject?): SessionAsk? {
            val question = o.string("question")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val options = o.strings("options").map(dk.langkilde.mindwheel.remote.ReplyParts::option).filter { it.label.isNotEmpty() }
            return SessionAsk(question, options)
        }
    }
}

/** What `session.restore` answered: the session is back (as `sessions.list` lists it), or the Mac deleted it. */
sealed interface RestoreOutcome {
    data class Restored(val session: SessionInfo?) : RestoreOutcome
    data class Gone(val message: String) : RestoreOutcome

    companion object {
        fun parse(o: JsonObject): RestoreOutcome =
            if (o.bool("gone") == true) Gone(o.string("message")?.takeIf { it.isNotBlank() } ?: "It couldn't be brought back: the Mac no longer has it.")
            else Restored(o.obj("session")?.let(SessionInfo::parse))

        /** Where a linked conversation lives once it's back, in a sentence: it opens there, not as a session. */
        fun linkHome(s: SessionInfo): String = when (s.linkScreen ?: s.id.removePrefix("link:").substringBefore(':')) {
            "meeting" -> "It lives with its meeting."
            "goals" -> "It lives with your goals."
            "ask" -> "It lives in Ask on the Mac."
            else -> "It lives in its own place on the Mac."
        }
    }
}

data class Factory(
    val id: String,
    val name: String,
    val status: String,
    val progress: Double?,
    val maxParallel: Int,
    val tasks: List<FactoryTask>,
    val questions: List<FactoryQuestion>,
    /** How many items are in each lane of its board (working, needsYou, review, done). */
    val lanes: Map<String, Int> = emptyMap(),
    /** What's in the default branch, once its board has been looked at. */
    val mainText: String? = null,
    /** The scopes it works in; empty from a Mac older than that. */
    val scopes: List<String> = emptyList(),
) {
    data class FactoryTask(val workItem: Int?, val title: String, val session: String?, val milestone: String?)
    data class FactoryQuestion(val id: String, val text: String, val options: List<String>, val workItem: Int?)

    companion object {
        fun parse(o: JsonObject) = Factory(
            id = o.text("id").orEmpty(), name = o.string("name") ?: "Factory", status = o.string("status") ?: "never",
            progress = o.double("progress"), maxParallel = o.int("maxParallel") ?: 1,
            tasks = o.objects("tasks").map {
                FactoryTask(it.int("workItem"), it.string("title").orEmpty(), it.string("session"), it.string("milestone"))
            },
            questions = o.objects("questions").map {
                FactoryQuestion(it.text("id").orEmpty(), it.string("text").orEmpty(), it.strings("options"), it.int("workItem"))
            },
            lanes = o.obj("lanes")?.keys?.associateWith { k -> o.obj("lanes").int(k) ?: 0 }.orEmpty(),
            mainText = o.string("mainText")?.takeIf { it.isNotBlank() },
            scopes = scopeIds(o),
        )

        /** `scopes[]` as ids, or as `{id, title}` objects. */
        fun scopeIds(o: JsonObject): List<String> =
            o.array("scopes").mapNotNull { e ->
                ((e as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
                    ?: (e as? JsonObject)?.text("id"))?.takeIf { it.isNotBlank() }
            }

        /**
         * The factories that matter in [scope]: those that work in it, in a scope of its project when it is the
         * project-wide one, or in its project-wide scope. A factory that doesn't say where it works counts
         * everywhere (an older Mac), and so does every factory when no scope is picked.
         */
        fun relevant(factories: List<Factory>, scope: String?, allScopes: List<dk.langkilde.mindwheel.remote.Scope>): List<Factory> {
            if (scope == null) return factories
            val picked = allScopes.firstOrNull { it.id == scope }
            val project = picked?.project
            val sameProject = allScopes.filter { project != null && it.project == project }
            val wideOfProject = sameProject.filter { it.wide }.map { it.id }.toSet()
            val inProject = sameProject.map { it.id }.toSet()
            return factories.filter { f ->
                f.scopes.isEmpty() || scope in f.scopes ||
                    (picked?.wide == true && f.scopes.any { it in inProject }) ||
                    f.scopes.any { it in wideOfProject }
            }
        }
    }
}

fun sectionTitle(s: String) = when (s) {
    "followups" -> "Follow-ups"
    else -> s.replaceFirstChar { it.uppercase() }
}

/** One event of `calendar.upcoming`. */
data class CalendarEvent(
    val id: String,
    val title: String,
    val scope: String,
    val date: String,
    val start: String,
    val end: String,
    val attendees: List<String>,
    val online: Boolean,
    val status: String,
    val open: Boolean,
) {
    val whenText: String
        get() {
            val time = listOf(clock(start), clock(end)).filter { it.isNotBlank() }.joinToString("–")
            return listOf(dayTitle(date), time, if (online) "online" else "", statusTitle).filter { it.isNotBlank() }.joinToString(" · ")
        }

    val statusTitle: String
        get() = when (status) {
            "live" -> "live now"
            "prepared" -> "prepared"
            "review" -> "to review"
            "filed" -> "filed"
            "cancelled" -> "cancelled"
            else -> ""
        }

    val canStart get() = status == "scheduled" || status == "prepared" || status.isBlank()

    companion object {
        /** "Today", "Tomorrow", "Yesterday", or the date as the Mac wrote it. */
        fun dayTitle(date: String): String {
            val d = runCatching { java.time.LocalDate.parse(date) }.getOrNull() ?: return date
            val today = java.time.LocalDate.now()
            return when (d) {
                today -> "Today"
                today.plusDays(1) -> "Tomorrow"
                today.minusDays(1) -> "Yesterday"
                else -> d.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM"))
            }
        }

        /** "2026-11-23T09:30:00+01:00" or "09:30" → "09:30". */
        fun clock(s: String): String = Regex("(\\d{1,2}:\\d{2})").find(s)?.value ?: s

        fun parse(o: JsonObject) = CalendarEvent(
            id = o.text("id").orEmpty(), title = o.string("title") ?: "Meeting", scope = o.string("scope").orEmpty(),
            date = o.string("date").orEmpty(), start = o.text("start").orEmpty(), end = o.text("end").orEmpty(),
            attendees = o.strings("attendees").ifEmpty { o.objects("attendees").mapNotNull { it.string("name") } },
            online = o.bool("online") == true || !o.string("online").isNullOrBlank(),
            status = o.string("status").orEmpty(), open = o.bool("open") == true,
        )
    }
}
