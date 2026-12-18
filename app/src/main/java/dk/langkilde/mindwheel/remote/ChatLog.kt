package dk.langkilde.mindwheel.remote

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What a [ChatLog.snapshot] keeps besides the items. */
private val SNAPSHOT_EXTRAS = setOf("denials", "suggestions", "fileGuess")

/** Where a session's transcript is kept between visits (the response cache, on disk for the last few). */
interface ChatSnapshots {
    fun load(id: String): JsonObject?
    fun save(id: String, snapshot: JsonObject)
}

/**
 * Who sent a message that is neither the user's nor Claude's (`from{name, kind}`): another session, the overview,
 * MindWheel itself, a factory, live voice, the command line, or a person the user shares a factory with. A kind the
 * phone doesn't know yet is drawn as a session.
 */
data class Sender(val name: String, val kind: String) {
    companion object {
        fun parse(o: JsonObject?): Sender? {
            val name = o.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return Sender(name, o.string("kind").orEmpty())
        }

        /**
         * The sender and the message of a line from a Mac that doesn't send `from`, as its `CrewMessage.split`:
         * `✉ <label>\n<text>`, the older `✉ <label>: <text>`, or `[From <label>]` as Claude reads it. Null for anything
         * else, and for the user's own words passed on through a lead (`[From you, …]`).
         */
        fun split(text: String): Pair<String, String>? {
            if (text.startsWith("[From ")) {
                val close = text.indexOf(']')
                if (close < 0) return null
                val label = text.substring(6, close)
                if (label.isEmpty() || label.lowercase().startsWith("you")) return null
                return label to text.substring(close + 1).trim()
            }
            if (!text.startsWith("✉ ")) return null
            val rest = text.substring(2)
            val nl = rest.indexOf('\n')
            if (nl >= 0) return rest.substring(0, nl) to rest.substring(nl + 1)
            rest.indexOf("(lead): ").takeIf { it >= 0 }?.let { return rest.substring(0, it) + "(lead)" to rest.substring(it + 8) }
            rest.indexOf(": ").takeIf { it >= 0 }?.let { return rest.substring(0, it) to rest.substring(it + 2) }
            return rest to ""
        }

        /** The label of an old sender line as the Mac names it: "Overview", "MindWheel", "Session “Login” (lead)". */
        fun name(label: String): String = when {
            label == "the overview session" -> "Overview"
            label == APP_LABEL -> "MindWheel"
            label == "the command line" -> "The command line"
            label.endsWith(" (lead)") -> "Session “${label.dropLast(7)}” (lead)"
            label.startsWith("the ") -> label.replaceFirstChar { it.uppercase() }
            else -> "Session “$label”"
        }

        fun kind(label: String): String {
            val l = label.lowercase()
            return when {
                label == "the overview session" -> "overview"
                label == APP_LABEL -> "app"
                label == "the command line" -> "cli"
                l.startsWith("the ") && "factory" in l -> "factory"
                l.startsWith("the ") && "voice" in l -> "voice"
                else -> "session"
            }
        }

        fun of(label: String) = Sender(name(label), kind(label))

        private const val APP_LABEL = "the MindWheel app"
    }
}

/**
 * One message of a session. [from] says who sent it when that wasn't the user or Claude, and [body] is the message
 * without the sender line older Macs start [text] with. [spoken] was said out loud. [local] is the phone's own (what
 * live chat said besides Claude's replies) and never reaches the Mac. A [pending] message is on its way; a [failed]
 * one didn't get there and can be sent again by its [key]. [previews]: what the Mac made to show the options of a
 * reply that asks the user to choose.
 */
data class ChatItem(
    val role: String,
    val text: String,
    val pending: Boolean = false,
    val from: Sender? = null,
    val body: String = text,
    val spoken: Boolean = false,
    val local: Boolean = false,
    val failed: Boolean = false,
    val key: Long? = null,
    val previews: ChatPreviews? = null,
    /** A question the user dismissed: shown small and greyed out. */
    val dismissed: Boolean = false,
    /** When it was written (`at`, ISO 8601), as epoch milliseconds; null when the Mac doesn't know. */
    val at: Long? = null,
    /** A pending message the Mac took: it shows here until the transcript has it. */
    val delivered: Boolean = false,
) {
    /** Written in the session's terminal or Claude desktop app while carried on together: the user's own words. */
    val outside: Boolean get() = from?.kind == "outside"

    companion object {
        fun parse(o: JsonObject): ChatItem {
            val role = o.string("role") ?: "status"
            val text = o.string("text").orEmpty()
            val sent = Sender.parse(o.obj("from"))
            val line = if (sent != null || role == "user") Sender.split(text) else null
            return ChatItem(
                role = role,
                text = text,
                from = sent ?: line?.let { Sender.of(it.first) },
                body = o.string("body") ?: line?.second ?: text,
                spoken = o.bool("spoken") == true,
                previews = ChatPreviews.parse(o.obj("previews")),
                dismissed = o.bool("dismissed") == true,
                at = o.string("at")?.let(::parseInstant),
            )
        }

        fun parseInstant(s: String): Long? = runCatching { java.time.Instant.parse(s).toEpochMilli() }.getOrNull()
            ?: runCatching { java.time.OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrNull()
    }
}

/**
 * Tells whether a user message in the Mac's transcript is the one the phone shows as on its way: the same words once
 * case, spacing and punctuation are set aside, with the note the Mac adds to what was said out loud left off.
 */
object PendingMatch {
    private const val SPOKEN_NOTE = "(Said out loud on the phone"

    fun normalize(text: String): String {
        val cut = text.indexOf(SPOKEN_NOTE).takeIf { it >= 0 }?.let { text.substring(0, it) } ?: text
        return cut.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
    }

    fun matches(pending: String, transcript: String): Boolean {
        val a = normalize(pending)
        val b = normalize(transcript)
        if (a.isEmpty() || b.isEmpty()) return false
        return a == b || (a.length >= 12 && b.startsWith(a))
    }
}

/**
 * Previews the Mac attached to a reply that asks the user to choose (`previews` on a `session.get` item): a slideshow
 * served as the preview [id]'s `index.html` through `preview.get`, one slide per title.
 */
data class ChatPreviews(val id: String, val titles: List<String>) {
    companion object {
        fun parse(o: JsonObject?): ChatPreviews? {
            val id = o.text("id")?.takeIf { it.isNotBlank() } ?: return null
            return ChatPreviews(id, o.strings("titles").filter { it.isNotBlank() })
        }
    }
}

/**
 * A session's messages as the phone has them, kept in step with `session.get` and `since`. When the Mac's count
 * goes down (the session was cleared or replaced) it starts over. Messages the user just sent show at once and
 * give way to the Mac's copy when it arrives; one that failed stays, marked, until it is sent again or removed. The
 * phone's own notes sit after what was there when they were added.
 */
class ChatLog(private val clock: () -> Long = System::currentTimeMillis) {
    /**
     * [base]: how many confirmed messages there were when it was added, so only what came after can be its copy.
     * [delivered]: the Mac took it. [echo]: what live voice through the Mac heard, which the Mac writes itself.
     */
    private data class Pending(
        val key: Long, val text: String, val spoken: Boolean, val failed: Boolean = false, val display: String? = null,
        val base: Int = 0, val at: Long = 0, val delivered: Boolean = false, val echo: Boolean = false,
    )

    /** After the first [count] confirmed messages, or right after the pending message [after]. */
    private data class Note(val text: String, val count: Int, val after: Long? = null)

    private var confirmed: List<ChatItem> = emptyList()
    /** The Mac's items as it sent them, beside [confirmed], to keep a copy of the transcript ([snapshot]). */
    private var raw: List<JsonObject> = emptyList()
    private var lastExtras: JsonObject = EmptyJson
    private var pending: List<Pending> = emptyList()
    private var notes: List<Note> = emptyList()
    private var keys = 0L

    val items: List<ChatItem>
        get() {
            val out = ArrayList<ChatItem>(confirmed.size + pending.size + notes.size)
            val placed = notes.filter { it.after == null }.groupBy { minOf(it.count, confirmed.size) }
            for (i in 0..confirmed.size) {
                placed[i]?.forEach { out += note(it) }
                if (i < confirmed.size) out += confirmed[i]
            }
            pending.forEach { p ->
                out += ChatItem("user", p.display ?: p.text, pending = true, spoken = p.spoken, failed = p.failed,
                    key = p.key.takeIf { !p.echo }, at = p.at, delivered = p.delivered)
                notes.filter { it.after == p.key }.forEach { out += note(it) }
            }
            return out
        }

    /** What the Mac has, without what the phone shows besides. */
    val confirmedItems: List<ChatItem> get() = confirmed

    private fun note(n: Note) = ChatItem("status", n.text, local = true)

    var busy = false
        private set
    var title: String? = null
        private set
    var state: String = ""
        private set
    var scope: String? = null
        private set
    var space: String = ""
        private set
    /** Messages that wait for the turn running now (`session.queued`); 0 from older Macs. */
    var queued: Int = 0
        private set
    /** The session as `sessions.list` lists it, from the last answer. */
    var session: JsonObject? = null
        private set
    /** What Claude was refused in its last turn (`state` blocked), when the Mac says. */
    var denials: List<String> = emptyList()
        private set
    /** What the session suggests adding to the knowledge base, waiting for the user. */
    var suggestions: List<Suggestion> = emptyList()
        private set
    /** A question from Ask MindWheel: where it most likely belongs if kept (`plan`/`build`); null from older Macs. */
    var fileGuess: String? = null
        private set

    /** What to pass as `since` next. */
    val since get() = confirmed.size

    /**
     * Applies a `session.get` answer asked with `since` = [askedSince]. True when the Mac has fewer messages than
     * that (the session was cleared): fetch again with `since` 0.
     */
    fun apply(result: JsonObject, askedSince: Int): Boolean {
        val total = result.int("count")
        result.obj("session")?.let { s ->
            session = s
            busy = s.bool("busy") == true
            s.string("title")?.let { title = it }
            state = s.string("state").orEmpty()
            scope = s.string("scope")
            space = s.string("space").orEmpty()
            queued = s.int("queued") ?: 0
        }
        denials = result.strings("denials")
        suggestions = Suggestion.list(result)
        fileGuess = result.string("fileGuess")
        if (askedSince > 0 && total != null && total < askedSince) return true
        val freshRaw = result.objects("items")
        val fresh = freshRaw.map(ChatItem::parse)
        val kept = if (askedSince == 0) emptyList() else confirmed.take(askedSince)
        confirmed = kept + fresh
        raw = (if (askedSince == 0) emptyList() else raw.take(askedSince)) + freshRaw
        lastExtras = JsonObject(result.filterKeys { it in SNAPSHOT_EXTRAS })
        val left = pending.toMutableList()
        val size = total ?: (kept.size + fresh.size)
        fresh.forEachIndexed { k, item ->
            if (item.role != "user" || item.from != null) return@forEachIndexed
            val at = kept.size + k
            val i = left.indexOfFirst { p ->
                at >= (if (size < p.base) 0 else p.base) &&
                    (PendingMatch.matches(p.text, item.body) || p.display?.let { PendingMatch.matches(it, item.body) } == true)
            }
            if (i < 0) return@forEachIndexed
            val p = left.removeAt(i)
            notes = notes.map { if (it.after == p.key) Note(it.text, at + 1) else it }
        }
        pending = left
        return false
    }

    /**
     * The reply whose question waits on the user as an index in [items], where the Mac names it (`asking`, an index in
     * its own items) and the phone [follows] that.
     */
    fun asking(follows: Boolean): Asking {
        if (!follows) return Asking.LAST
        val reply = session.int("asking")?.let(confirmed::getOrNull) ?: return Asking(true)
        return Asking(true, items.indexOfFirst { it === reply }.takeIf { it >= 0 })
    }

    /**
     * The transcript as the phone has it from the Mac, as one `session.get` answer: applied with `since` 0 it gives
     * the same messages back, to show a session at once on coming back to it.
     */
    fun snapshot(): JsonObject = JsonObject(
        lastExtras + mapOf("items" to JsonArray(raw), "count" to JsonPrimitive(raw.size)) +
            (session?.let { mapOf("session" to it) } ?: emptyMap()),
    )

    /** `session.changed` says how many there are: is a fetch needed? */
    fun isBehind(count: Int?): Boolean = count == null || count != confirmed.size

    /**
     * A message on its way, shown at once (as [display] when the conversation shows something else than [text]); the
     * key it is known by until the Mac's copy arrives.
     */
    fun addPending(text: String, spoken: Boolean = false, display: String? = null): Long {
        val key = ++keys
        pending = pending + Pending(key, text, spoken, display = display, base = confirmed.size, at = clock())
        return key
    }

    /** What live voice through the Mac heard the user say: shown until the Mac writes it into the transcript. */
    fun addEcho(text: String): Long? {
        if (text.isBlank() || pending.any { it.echo && PendingMatch.normalize(it.text) == PendingMatch.normalize(text) }) return null
        val key = ++keys
        pending = pending + Pending(key, text.trim(), spoken = true, base = confirmed.size, at = clock(), delivered = true, echo = true)
        return key
    }

    /** Whether the message [key] still waits for the transcript to have it. */
    fun hasPending(key: Long): Boolean = pending.any { it.key == key }

    /** The Mac took the pending message [key]: it waits for the transcript, quietly. */
    fun deliveredPending(key: Long) {
        pending = pending.map { if (it.key == key) it.copy(delivered = true, failed = false) else it }
    }

    fun dropPending(text: String) {
        pending.lastOrNull { it.text == text }?.let { dropPending(it.key) }
    }

    fun dropPending(key: Long) {
        if (pending.none { it.key == key }) return
        pending = pending.filter { it.key != key }
        notes = notes.map { if (it.after == key) Note(it.text, confirmed.size) else it }
    }

    fun failPending(key: Long) {
        pending = pending.map { if (it.key == key) it.copy(failed = true) else it }
    }

    /** A failed message goes again: its text and whether it was said, or null when it is gone. */
    fun retryPending(key: Long): Pair<String, Boolean>? {
        val p = pending.firstOrNull { it.key == key } ?: return null
        pending = pending.map { if (it.key == key) it.copy(failed = false, delivered = false) else it }
        return p.text to p.spoken
    }

    /** What the conversation shows for the pending message [key] instead of its text, if anything. */
    fun pendingDisplay(key: Long): String? = pending.firstOrNull { it.key == key }?.display

    /** Something the phone said or noticed, shown after everything there now. */
    fun note(text: String) {
        notes = notes + Note(text, confirmed.size, pending.lastOrNull()?.key)
    }

    fun reset() {
        confirmed = emptyList()
        raw = emptyList()
        lastExtras = EmptyJson
        pending = emptyList()
        notes = emptyList()
        busy = false
        state = ""
        title = null
        scope = null
        space = ""
        queued = 0
        session = null
        denials = emptyList()
        suggestions = emptyList()
        fileGuess = null
    }
}

/**
 * One session's transcript, shared by every screen that shows it and by live chat, so what is typed or said shows
 * in all of them at once. Loads with `session.get` and `since`, sends with `session.send`; [version] moves on every
 * change, and listeners hear of it right away. Use it on the main thread.
 */
class SessionChat(
    val id: String,
    private val call: suspend (String, JsonObject) -> JsonObject,
    private val snapshots: ChatSnapshots? = null,
) {
    val log = ChatLog()

    /** Where the user was in it when they left: the first visible row and its offset, and how many messages there were. */
    var scroll: Triple<Int, Int, Int>? = null
    private val lock = Mutex()
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version
    private val listeners = mutableListOf<() -> Unit>()
    private var waiting: CompletableDeferred<Unit>? = null

    var loaded = false
        private set

    init {
        snapshots?.load(id)?.let { snap ->
            log.apply(snap, 0)
            loaded = true
        }
    }
    /** Why the last fetch failed, or null. */
    var problem: String? = null
        private set

    fun addListener(l: () -> Unit) { listeners += l }
    fun removeListener(l: () -> Unit) { listeners -= l }

    /** Fetches what is new. Asked again before a fetch has started, it waits for that one instead of making another. */
    suspend fun fetch() {
        waiting?.let { return it.await() }
        val mine = CompletableDeferred<Unit>()
        waiting = mine
        try {
            fetchNow(mine)
        } finally {
            if (waiting === mine) waiting = null
            mine.complete(Unit)
        }
        changed()
    }

    private suspend fun fetchNow(mine: CompletableDeferred<Unit>) {
        lock.withLock {
            if (waiting === mine) waiting = null
            try {
                val since = log.since
                val r = call("session.get", jsonOf("id" to id, "since" to since))
                if (log.apply(r, since)) log.apply(call("session.get", jsonOf("id" to id, "since" to 0)), 0)
                problem = null
                snapshots?.save(id, log.snapshot())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = e.userMessage()
            }
            loaded = true
        }
    }

    /** Shows [text] as on its way at once; [deliver] sends it. */
    fun queue(text: String, spoken: Boolean = false, display: String? = null): Long = log.addPending(text, spoken, display).also { changed() }

    /**
     * Sends the queued message [key] with `session.send` and fetches what follows. It stays in the chat until the
     * Mac's transcript has it; when sending fails it stays marked, to send again or remove. [display] is what the
     * conversation shows instead of [text]. Throws what went wrong.
     */
    suspend fun deliver(key: Long, text: String, spoken: Boolean, display: String? = null) {
        try {
            call("session.send", jsonOf("id" to id, "text" to text, "spoken" to (if (spoken) true else null), "display" to display))
        } catch (e: Exception) {
            if (e is RemoteException && e.code == ErrorCodes.OFFLINE && !e.unsent) {
                // The socket took it but closed before the answer: it may well have arrived. Never send it twice; look.
                log.deliveredPending(key)
                changed()
                fetch()
                if (!log.hasPending(key)) return
            }
            if (e !is CancellationException) log.failPending(key) else log.dropPending(key)
            changed()
            throw e
        }
        log.deliveredPending(key)
        changed()
        fetch()
    }

    /** What live voice through the Mac heard, shown at once; the Mac writes it into the transcript itself. */
    fun echo(text: String) {
        if (log.addEcho(text) != null) changed()
    }

    suspend fun send(text: String, spoken: Boolean = false, display: String? = null) =
        deliver(queue(text, spoken, display), text, spoken, display = display)

    /** Sends a message that failed again. */
    suspend fun resend(key: Long) {
        val display = log.pendingDisplay(key)
        val (text, spoken) = log.retryPending(key) ?: return
        changed()
        deliver(key, text, spoken, display = display)
    }

    /** Takes a message that failed out of the chat. */
    fun discard(key: Long) {
        log.dropPending(key)
        changed()
    }

    fun note(text: String) {
        if (text.isBlank()) return
        log.note(text)
        changed()
    }

    private fun changed() {
        _version.value += 1
        listeners.toList().forEach { it() }
    }
}

/**
 * The session transcripts open on the phone: one per session while something shows or follows it, and the last few
 * after that, so a message that failed or a note from live chat is still there on coming back.
 */
class SessionChats(private val call: suspend (String, JsonObject) -> JsonObject, private val keep: Int = 8) {
    /** Where transcripts are kept between visits and launches, so a session opens with its messages at once. */
    var snapshots: ChatSnapshots? = null

    private val open = mutableMapOf<String, SessionChat>()
    private val holders = mutableMapOf<String, Int>()
    private val recent = ArrayDeque<String>()

    fun acquire(id: String): SessionChat {
        holders[id] = (holders[id] ?: 0) + 1
        recent.remove(id)
        return open.getOrPut(id) { SessionChat(id, call, snapshots) }
    }

    fun release(id: String) {
        val n = (holders[id] ?: return) - 1
        if (n > 0) {
            holders[id] = n
            return
        }
        holders.remove(id)
        recent.remove(id)
        recent.addLast(id)
        while (recent.size > keep) open.remove(recent.removeFirst())
    }

    operator fun get(id: String): SessionChat? = open[id]
}
