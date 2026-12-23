package dk.langkilde.mindwheel.remote

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.coroutines.CancellationException
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * How a read may use the [ResponseCache], set on the coroutine that asks: [FORCE] skips the 5-second freshness (pull to
 * refresh, Retry), [PEEK] only looks at what is cached and fails with [CacheMiss] at once instead of asking the Mac
 * (to draw a screen's first frame from what the phone already has).
 */
class CacheMode private constructor(val force: Boolean, val peek: Boolean) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<CacheMode> {
        val FORCE = CacheMode(force = true, peek = false)
        val PEEK = CacheMode(force = false, peek = true)
    }
}

/** A [CacheMode.PEEK] read found nothing cached. */
class CacheMiss : Exception("Not cached")

/** Where the cache keeps lists and recent sessions between launches. */
interface CacheDisk {
    /** Every stored entry, by [ResponseCache.Owner] id and then key. */
    fun load(): Map<String, Map<String, ResponseCache.Entry>>
    fun save(owner: String, entries: Map<String, ResponseCache.Entry>)
}

/**
 * One cache of the Mac's answers to reads, keyed by method and params, kept per Mac instance ([owner]) so one Mac's
 * data never shows for another. Screens draw what it has at once and refresh in the background:
 *
 * - identical reads in flight are one request;
 * - a read within [freshMs] of the last answer for the same key is served from the cache unless forced, or unless
 *   something has changed since ([invalidate], on the Mac's events and after any write);
 * - only the newest request for a key writes its answer, so a slow old one never overwrites a newer one;
 * - lists and the last few sessions are kept on disk too ([persists]), so a cold start shows something at once.
 */
class ResponseCache(
    private val scope: CoroutineScope,
    private val disk: CacheDisk? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    val freshMs: Long = 5_000,
    private val maxEntries: Int = 400,
    private val keepSessions: Int = 8,
    private val saveDelayMs: Long = 1_500,
) {
    data class Entry(val value: JsonObject, val at: Long, val stale: Boolean = false, val seq: Long = 0)

    /** A Mac instance: the paired Mac's certificate fingerprint and the instance open there (null before its first hello). */
    data class Owner(val mac: String, val instance: String?) {
        val id: String get() = "$mac/${instance.orEmpty()}"
    }

    private class Flight(val seq: Long, val result: CompletableDeferred<JsonObject>)

    private val entries = HashMap<String, LinkedHashMap<String, Entry>>()
    private val flights = HashMap<String, Flight>()
    private var seq = 0L
    private var dirty = HashSet<String>()
    private var saving: Job? = null

    /** Whose data reads go to and come from; set when the phone talks to another Mac or instance. */
    @Volatile var owner: Owner? = null
        private set

    init {
        disk?.let { d -> runCatching { d.load() }.getOrNull()?.forEach { (o, m) -> entries[o] = LinkedHashMap(m) } }
    }

    /** Talks to [o] from now on: what it cached before shows at once; nothing of another's does. */
    @Synchronized fun use(o: Owner?) {
        owner = o
    }

    /** The instance id [mac] was last seen with in the cache, to show its data on a cold start before the hello. */
    @Synchronized fun lastInstance(mac: String): String? =
        entries.keys.filter { it.startsWith("$mac/") }.maxByOrNull { k -> entries[k]?.values?.maxOfOrNull { it.at } ?: 0 }
            ?.substringAfter('/')?.ifEmpty { null }

    /** What is cached for [method] with [params], for the current owner, fresh or not. */
    @Synchronized fun peek(method: String, params: JsonObject = EmptyJson): JsonObject? {
        val o = owner ?: return null
        return entries[o.id]?.get(key(method, params))?.value
    }

    /** Puts [value] in for [method] with [params] as the newest answer (a session's transcript as the phone has it). */
    @Synchronized fun put(method: String, params: JsonObject, value: JsonObject) {
        val o = owner ?: return
        store(o.id, key(method, params), Entry(value, clock(), seq = ++seq))
    }

    /**
     * The answer to [method] with [params]: from the cache when it is fresh (and not [force]d), else from [fetch],
     * shared with an identical read already in flight. With [peek], only from the cache, or [CacheMiss].
     */
    suspend fun read(method: String, params: JsonObject, force: Boolean = false, peek: Boolean = false, fetch: suspend () -> JsonObject): JsonObject {
        val k = key(method, params)
        val flight: Flight
        val mine: Boolean
        val ownerId: String
        synchronized(this) {
            val o = owner
            ownerId = o?.id ?: ""
            val e = entries[ownerId]?.get(k)
            if (peek) return e?.value ?: throw CacheMiss()
            if (o != null && e != null && !force && !e.stale && clock() - e.at < freshMs) return e.value
            val fk = "$ownerId|$k"
            val existing = flights[fk]
            if (existing != null) {
                flight = existing
                mine = false
            } else {
                flight = Flight(++seq, CompletableDeferred())
                flights[fk] = flight
                mine = true
            }
        }
        if (mine) {
            scope.launch {
                try {
                    val v = fetch()
                    synchronized(this@ResponseCache) {
                        flights.remove("$ownerId|$k")
                        if (ownerId.isNotEmpty() && owner?.id == ownerId) {
                            val e = entries[ownerId]?.get(k)
                            if (e == null || e.seq <= flight.seq) store(ownerId, k, Entry(v, clock(), seq = flight.seq))
                        }
                    }
                    flight.result.complete(v)
                } catch (e: Throwable) {
                    synchronized(this@ResponseCache) { flights.remove("$ownerId|$k") }
                    flight.result.completeExceptionally(if (e is CancellationException) RemoteException(ErrorCodes.OFFLINE, "The request stopped.") else e)
                }
            }
        }
        return flight.result.await()
    }

    /** Marks what [affects] says changed as stale for the current owner: still shown, but the next read asks the Mac. */
    @Synchronized fun invalidate(affects: (method: String) -> Boolean = { true }) {
        val o = owner ?: return
        val m = entries[o.id] ?: return
        m.entries.forEach { entry -> if (!entry.value.stale && affects(entry.key.substringBefore(' '))) entry.setValue(entry.value.copy(stale = true)) }
    }

    /** Forgets everything of [mac] (it was unpaired). */
    @Synchronized fun forget(mac: String) {
        entries.keys.filter { it.startsWith("$mac/") }.forEach { entries.remove(it); dirty += it }
        scheduleSave()
    }

    @Synchronized fun size(o: Owner? = owner): Int = o?.let { entries[it.id]?.size } ?: 0

    private fun store(ownerId: String, k: String, e: Entry) {
        val m = entries.getOrPut(ownerId) { LinkedHashMap(16, 0.75f, true) }
        m.remove(k)
        m[k] = e
        while (m.size > maxEntries) m.remove(m.keys.first())
        if (persists(k.substringBefore(' '))) {
            dirty += ownerId
            scheduleSave()
        }
    }

    private fun scheduleSave() {
        val d = disk ?: return
        if (saving?.isActive == true) return
        saving = scope.launch {
            delay(saveDelayMs)
            flush(d)
        }
    }

    /** Writes what changed to disk now. */
    fun flush() { disk?.let(::flush) }

    private fun flush(d: CacheDisk) {
        val out = synchronized(this) {
            val owners = dirty.toList()
            dirty = HashSet()
            owners.associateWith { o -> onDisk(entries[o].orEmpty()) }
        }
        out.forEach { (o, m) -> runCatching { d.save(o, m) } }
    }

    /** The entries worth keeping between launches: lists, and the newest [keepSessions] sessions. */
    internal fun onDisk(m: Map<String, Entry>): Map<String, Entry> {
        val sessions = m.entries.filter { it.key.startsWith("session.get ") && scrub("session.get", it.value.value) != null }
            .sortedByDescending { it.value.at }.take(keepSessions).map { it.key }.toSet()
        return m.filter { (k, _) -> val method = k.substringBefore(' '); if (method == "session.get") k in sessions else persists(method) }
            .mapNotNull { (k, e) -> scrub(k.substringBefore(' '), e.value)?.let { k to e.copy(value = it, stale = true) } }.toMap()
    }

    /** What may be written to disk: never an incognito session, nor its title in a list. */
    private fun scrub(method: String, v: JsonObject): JsonObject? = when (method) {
        "session.get" -> v.takeIf { !incognito(v["session"] as? JsonObject) }
        "sessions.list" -> (v["sessions"] as? JsonArray)?.let { list ->
            JsonObject(v + ("sessions" to JsonArray(list.filter { !incognito(it as? JsonObject) })))
        } ?: v
        else -> v
    }

    private fun incognito(s: JsonObject?): Boolean =
        s != null && ((s["keeping"] as? JsonPrimitive)?.content == "incognito" || (s["incognito"] as? JsonPrimitive)?.content == "true")

    enum class Kind { CACHED, READ, WRITE }

    companion object {
        /** Reads that are safe to cache and share. Anything else is a write: it marks the cache stale. */
        private val READS = setOf(
            "sessions.list", "session.get", "test.status", "tracker.items", "entries.list", "entry.get", "usage.get",
            "app.structure", "facts.pending", "facts.proposed", "skills.list", "instances.list", "projects.config.get", "network.get",
            "factories.shared", "meetings.notes", "plugins.list", "mcp.list", "actions.list", "sharing.defaults", "meeting.get",
            "test.sources", "voice.config", "voice.providers", "folders.list", "factory.config.get", "factory.sharing.get",
        )

        /** Lists worth keeping on disk. `session.get` is kept for the last few sessions only. */
        private val DISK = setOf(
            "sessions.list", "session.get", "test.status", "tracker.items", "entries.list", "usage.get", "app.structure",
            "facts.pending", "instances.list", "action.run",
        )

        private val READ_ACTION_SUFFIXES = listOf(".list", ".status", ".reviews", ".upcoming", ".get", ".search", ".show")

        fun persists(method: String) = method in DISK

        /** Reads whose answer is only good right now: neither cached nor a change. */
        private val LIVE_READS = setOf(
            "state", "hello", "test.log", "preview.get", "network.nearby", "entries.search", "skill.get", "join.challenge",
            "voice.test", "test.installed", "test.download", "meeting.review.ask", "app.update.check",
            "factory.requests",
        )

        /** Cached read, live read, or a write that may change anything (so the cache goes stale). */
        fun kind(method: String, params: JsonObject): Kind = when {
            cacheable(method, params) -> Kind.CACHED
            method == "session.get" || method in LIVE_READS || method.startsWith("voice.") -> Kind.READ
            else -> Kind.WRITE
        }

        /** Whether [method] with [params] only reads, so its answer can be cached. */
        fun cacheable(method: String, params: JsonObject): Boolean = when (method) {
            "session.get" -> (params["since"] as? JsonPrimitive)?.content?.toIntOrNull()?.let { it == 0 } ?: true
            "action.run" -> {
                val name = (params["name"] as? JsonPrimitive)?.content.orEmpty()
                params["voice"].let { it == null || it is JsonNull } && READ_ACTION_SUFFIXES.any { name.endsWith(it) }
            }
            else -> method in READS
        }

        /**
         * The methods an event from the Mac may have changed. Unknown events change everything, which costs at most a
         * fetch.
         */
        fun affectedBy(event: String): (String) -> Boolean = when {
            event == "voice.sentence" || event == "voice.transcript" || event.startsWith("voice.") || event == "meeting.level" -> { _ -> false }
            event.startsWith("session") -> { m -> m in setOf("sessions.list", "session.get", "app.structure", "entries.list", "action.run", "facts.pending", "facts.proposed") }
            event.startsWith("factory") -> { m -> m in setOf("action.run", "sessions.list", "tracker.items", "factory.config.get") }
            event.startsWith("test") || event.startsWith("delivery") -> { m -> m == "test.status" || m == "test.sources" }
            event.startsWith("outside") -> { m -> m == "action.run" || m == "sessions.list" }
            event.startsWith("usage") -> { m -> m == "usage.get" }
            else -> { _ -> true }
        }

        /** The key of [method] with [params]: the params in a canonical order, so the same read always has one key. */
        fun key(method: String, params: JsonObject): String = "$method ${canonical(params)}"

        private fun canonical(e: JsonElement?): String = when (e) {
            null, JsonNull -> "null"
            is JsonObject -> e.entries.filter { it.value !is JsonNull }.sortedBy { it.key }
                .joinToString(",", "{", "}") { (k, v) -> "\"$k\":${canonical(v)}" }
            is JsonArray -> e.joinToString(",", "[", "]") { canonical(it) }
            is JsonPrimitive -> e.toString()
        }
    }
}
