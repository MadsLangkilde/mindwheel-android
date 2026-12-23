package dk.langkilde.mindwheel.remote

import kotlinx.serialization.json.JsonObject
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Base64

/**
 * Other people's MindWheels (remote-api.md, "Other people's MindWheels"): the phone joins one with its own key and sees
 * only the factories its owner shares; on the phone's own Mac it manages who may join and what each factory shares.
 */
enum class FactoryPermission(val id: String, val title: String) {
    SEE("see", "See it's there"),
    VIEW("view", "View the board"),
    ANSWER("answer", "Answer its questions"),
    CONTROL("control", "Start, pause and stop"),
    EDIT("edit", "Change allowed settings"),
    COUPLE("couple", "Couple with their factory");

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id }

        fun parse(ids: List<String>): Set<FactoryPermission> = ids.mapNotNull(::of).toSet()

        /** Anything beyond `see` needs `view`, and everything needs `see`, as the Mac stores them. */
        fun normalized(p: Set<FactoryPermission>): Set<FactoryPermission> {
            if (p.isEmpty()) return p
            val out = p + SEE
            return if ((out - SEE - VIEW).isNotEmpty()) out + VIEW else out
        }
    }
}

enum class FactoryRole(val id: String, val title: String, val summary: String, val permissions: Set<FactoryPermission>) {
    NONE("none", "Nothing", "Can't see it.", emptySet()),
    LISTED("listed", "Listed only", "Sees that it exists, nothing more.", setOf(FactoryPermission.SEE)),
    VIEWER("viewer", "Viewer", "Sees the board, status and settings.", setOf(FactoryPermission.SEE, FactoryPermission.VIEW)),
    OPERATOR("operator", "Operator", "Also answers questions, and starts, pauses and stops it.",
        setOf(FactoryPermission.SEE, FactoryPermission.VIEW, FactoryPermission.ANSWER, FactoryPermission.CONTROL)),
    EDITOR("editor", "Editor", "Also changes the settings the owner allows.",
        setOf(FactoryPermission.SEE, FactoryPermission.VIEW, FactoryPermission.ANSWER, FactoryPermission.CONTROL, FactoryPermission.EDIT)),
    PARTNER("partner", "Partner", "Also couples it with a factory of their own.", FactoryPermission.entries.toSet());

    companion object {
        fun matching(p: Set<FactoryPermission>): FactoryRole? = FactoryPermission.normalized(p).let { n -> entries.firstOrNull { it.permissions == n } }

        /** "Operator", or "Custom: view, answer" for a set no role has. */
        fun label(p: Set<FactoryPermission>): String = matching(p)?.title
            ?: ("Custom: " + FactoryPermission.entries.filter { it in p && it != FactoryPermission.SEE }.joinToString { it.title.lowercase() })
    }
}

/** Who a sharing rule is about: `person` (a key id), `email`, `team` (a project), `trusted` or `everyone`. */
data class Audience(val kind: String, val value: String? = null) {
    val namesSomeone get() = kind == "person" || kind == "email" || kind == "team"

    fun toJson(): JsonObject = jsonOf("kind" to kind, "value" to value)

    companion object {
        val EVERYONE = Audience("everyone")
        val TRUSTED = Audience("trusted")
        fun parse(o: JsonObject?): Audience? = o.string("kind")?.let { Audience(it, o.string("value")) }
    }
}

data class AccessRule(val id: String, val who: Audience, val permissions: Set<FactoryPermission>) {
    fun toJson(): JsonObject = jsonOf("id" to id, "who" to who.toJson(),
        "permissions" to FactoryPermission.entries.filter { it in permissions }.map { it.id })

    companion object {
        fun parse(o: JsonObject): AccessRule? {
            val who = Audience.parse(o.obj("who")) ?: return null
            return AccessRule(o.string("id") ?: java.util.UUID.randomUUID().toString(), who,
                FactoryPermission.normalized(FactoryPermission.parse(o.strings("permissions"))))
        }
    }
}

/**
 * A factory's sharing on the phone's own Mac (`factory.sharing.get`). [adding] is null from Macs without
 * `approvals`; it is sent back only when the Mac gave it, so an older Mac never gets it.
 */
data class FactorySharing(
    val visibility: String = "private",
    val rules: List<AccessRule> = emptyList(),
    val editable: List<String>? = null,
    val adding: FactoryAdding? = null,
) {
    val isOpen get() = visibility == "network"

    fun toJson(): JsonObject = jsonOf("visibility" to visibility, "rules" to rules.map { it.toJson() }, "editable" to editable,
        "adding" to adding?.toJson())

    companion object {
        fun parse(o: JsonObject?) = FactorySharing(
            visibility = o.string("visibility") ?: "private",
            rules = o.objects("rules").mapNotNull(AccessRule::parse),
            editable = (o?.get("editable") as? kotlinx.serialization.json.JsonArray)?.let { o.strings("editable") },
            adding = FactoryAdding.parse(o.obj("adding")),
        )
    }
}

/** Someone to name in a rule, as `network.suggest` gives them. */
data class PersonSuggestion(val name: String, val email: String, val source: String, val who: Audience) {
    companion object {
        fun parse(o: JsonObject): PersonSuggestion? {
            val who = Audience.parse(o.obj("who")) ?: return null
            return PersonSuggestion(o.string("name") ?: "", o.string("email") ?: "", o.string("source") ?: "", who)
        }
    }
}

/** The owner's side (`network.get`). */
data class NetworkInfo(
    val ownerName: String,
    val ownerWords: String,
    val joining: String,
    val advertise: Boolean,
    val defaults: List<AccessRule>,
    val joiningChoices: List<Pair<String, String>>,
    val people: List<Person>,
    val requests: List<Request>,
    /** Task requests waiting, on all factories; 0 from Macs without `approvals`. */
    val pendingRequests: Int = 0,
    /** The Mac gives roles (`approvals`): the role picker shows. */
    val hasRoles: Boolean = false,
) {
    data class Person(val id: String, val name: String, val email: String, val status: String, val via: String,
                      val devices: List<String>, val connected: List<String>, val words: String, val teams: List<String>,
                      val role: MemberRole = MemberRole.MEMBER)

    data class Request(val id: String, val name: String, val email: String, val device: String, val words: String,
                       val waiting: Boolean, val teams: List<String>)

    val isOn get() = joining != "off"

    companion object {
        fun parse(o: JsonObject): NetworkInfo {
            val s = o.obj("settings")
            return NetworkInfo(
                ownerName = o.obj("owner").string("name") ?: "",
                ownerWords = o.obj("owner").string("words") ?: "",
                joining = s.string("joining") ?: "off",
                advertise = s.bool("advertise") ?: true,
                defaults = s.objects("defaults").mapNotNull(AccessRule::parse),
                joiningChoices = o.objects("joiningChoices").mapNotNull { c -> c.string("id")?.let { it to (c.string("title") ?: it) } },
                people = o.objects("people").mapNotNull { p ->
                    Person(p.string("id") ?: return@mapNotNull null, p.string("name") ?: "", p.string("email") ?: "",
                        p.string("status") ?: "approved", p.string("via") ?: "", p.strings("devices"), p.strings("connected"),
                        p.string("words") ?: "", p.strings("teams"), MemberRole.of(p.string("role")) ?: MemberRole.MEMBER)
                },
                requests = o.objects("requests").mapNotNull { r ->
                    Request(r.string("id") ?: return@mapNotNull null, r.string("name") ?: "", r.string("email") ?: "",
                        r.string("device") ?: "", r.string("words") ?: "", r.bool("waiting") ?: false, r.strings("teams"))
                },
                pendingRequests = o.int("pendingRequests") ?: 0,
                hasRoles = o["memberRoles"] != null,
            )
        }
    }
}

/** A factory shared with the phone on someone else's MindWheel (`factories.shared`). */
data class SharedFactory(
    val id: String,
    val name: String,
    val status: String,
    val running: Boolean,
    val can: Set<FactoryPermission>,
    val questions: List<Question>,
    /** How the phone may add tasks to it; null from Macs without `approvals`, which take none from guests. */
    val adding: TaskAdding? = null,
    /** The phone's requests on it that wait, and for an admin everyone's. */
    val requestsPending: Int = 0,
) {
    data class Question(val id: String, val text: String, val options: List<String>, val workItem: Int?)

    val role get() = FactoryRole.label(can)

    fun may(p: FactoryPermission) = p in can

    /** Add tasks shows only when the owner lets the phone add, directly or for approval. */
    val mayAdd get() = adding == TaskAdding.DIRECT || adding == TaskAdding.APPROVAL

    companion object {
        fun parse(o: JsonObject): SharedFactory? {
            val id = o.string("id") ?: return null
            return SharedFactory(
                id, o.string("name") ?: "Factory", o.string("status") ?: "never", o.bool("running") ?: false,
                FactoryPermission.parse(o.strings("can")),
                o.objects("questions").mapNotNull { q ->
                    Question(q.string("id") ?: return@mapNotNull null, q.string("text") ?: "", q.strings("options"), q.int("workItem"))
                },
                TaskAdding.of(o.string("adding")),
                o.int("requestsPending") ?: 0,
            )
        }
    }
}

/**
 * Someone else's MindWheel the phone connects to as a guest: found nearby or from an invite link. Known by its
 * certificate (`id` is the start of its fingerprint), which is pinned. Nothing secret: the phone's key stays in the
 * Keystore and no token is kept.
 */
data class MindWheelLink(
    val id: String,
    val name: String,
    val owner: String = "",
    val service: String? = null,
    val hosts: List<String> = emptyList(),
    val port: Int = 7878,
    val fingerprint: String,
    val invite: String? = null,
    /** Who it lets in, as it announces nearby (`off`, `ask`, `teamOrAsk`, `teamOnly`, `anyone`); not kept. */
    val joining: String? = null,
    /** How it lets a phone pair, as it says when found (`open`: no code, `code`, `off`); not kept. */
    val pairing: String? = null,
    /** What its owner named it ("Anna's MindWheel"); null from a Mac before names, which goes by [name]. */
    val title: String? = null,
) {
    /** What to call it: the name its owner gave it, else the computer's. */
    val shownName: String get() = title?.takeIf { it.isNotBlank() } ?: name

    /** Its owner lets any phone pair without a code. */
    val pairsWithoutCode: Boolean get() = pairing == "open"

    /** Takes other people's MindWheels, as far as its announcement says. */
    val takesOthers: Boolean get() = joining != "off"

    fun toJson(): JsonObject = jsonOf("id" to id, "name" to name, "owner" to owner, "service" to service, "hosts" to hosts,
        "port" to port, "fingerprint" to fingerprint, "invite" to invite, "title" to title)

    /** What was saved, updated with how it was just found. */
    fun merged(found: MindWheelLink) = copy(
        name = found.name, owner = found.owner.ifBlank { owner }, service = found.service ?: service,
        hosts = found.hosts.ifEmpty { hosts }, port = if (found.hosts.isEmpty()) port else found.port,
        invite = found.invite ?: invite, joining = found.joining ?: joining, pairing = found.pairing ?: pairing,
        title = found.title ?: title,
    )

    companion object {
        fun idOf(fingerprint: String) = fingerprint.lowercase().take(16)

        fun fromJson(o: JsonObject): MindWheelLink? {
            val fp = o.string("fingerprint")?.takeIf { it.length >= 16 } ?: return null
            return MindWheelLink(o.string("id") ?: idOf(fp), o.string("name") ?: "MindWheel", o.string("owner") ?: "", o.string("service"),
                o.strings("hosts"), o.int("port") ?: 7878, fp.lowercase(), o.string("invite"), title = titleOf(o.string("title")))
        }

        /** One entry of the Mac's `network.nearby`. */
        fun fromNearby(o: JsonObject): MindWheelLink? {
            val fp = o.string("fingerprint")?.takeIf { it.length >= 16 } ?: return null
            val hosts = o.strings("hosts").ifEmpty { return null }
            return MindWheelLink(idOf(fp), o.string("name") ?: "MindWheel", o.string("owner") ?: "", null, hosts, o.int("port") ?: 7878,
                fp.lowercase(), joining = when (o.bool("takesOthers")) { true -> "on"; false -> "off"; null -> null },
                title = titleOf(o.string("title")))
        }

        /** A name as its owner gave it, trimmed; null when there is none. */
        fun titleOf(s: String?): String? = s?.trim()?.takeIf { it.isNotEmpty() }

        /** `mindwheel://join?v=1&hosts=…&port=…&fp=…&invite=…&name=…&owner=…&title=…`; null when it isn't one. */
        fun parseInvite(text: String): MindWheelLink? {
            val uri = runCatching { URI(text.trim()) }.getOrNull() ?: return null
            if (uri.scheme != "mindwheel" || uri.host != "join") return null
            val q = (uri.rawQuery ?: "").split('&').mapNotNull { kv ->
                val i = kv.indexOf('=')
                if (i <= 0) null else kv.substring(0, i) to URLDecoder.decode(kv.substring(i + 1), "UTF-8")
            }.toMap()
            val fp = q["fp"]?.takeIf { it.length >= 16 } ?: return null
            val hosts = q["hosts"].orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
            if (hosts.isEmpty()) return null
            return MindWheelLink(idOf(fp), q["name"]?.ifBlank { null } ?: "MindWheel", q["owner"].orEmpty(), null, hosts,
                q["port"]?.toIntOrNull() ?: 7878, fp.lowercase(), q["invite"]?.ifBlank { null }, title = titleOf(q["title"]))
        }

        /** A MindWheel announced nearby, from its service name, TXT record and resolved address. */
        fun nearby(service: String, txt: Map<String, String>, host: String?, port: Int?): MindWheelLink? {
            val fp = txt["fp"]?.takeIf { it.length >= 16 } ?: return null
            return MindWheelLink(idOf(fp), service, txt["owner"].orEmpty(), service, listOfNotNull(host), port ?: 7878, fp.lowercase(),
                joining = txt["joining"]?.ifBlank { null }, pairing = txt["pair"]?.ifBlank { null }, title = titleOf(txt["title"]))
        }
    }
}

/** The text a guest signs to join: the host's challenge and the certificate the guest saw. */
object JoinProof {
    fun message(nonce: String, fingerprint: String): ByteArray = "mindwheel-join-v1\n$nonce\n${fingerprint.lowercase()}".toByteArray()

    fun keyId(publicKeyBase64: String): String =
        MessageDigest.getInstance("SHA-256").digest(Base64.getDecoder().decode(publicKeyBase64)).joinToString("") { "%02x".format(it) }

    /** Four words from a key id, the same ones the Mac shows, to compare. */
    fun words(keyId: String): String = (0 until 4).mapNotNull { i ->
        keyId.substring(i * 2, i * 2 + 2).toIntOrNull(16)?.let { WORDS[it % WORDS.size] }
    }.joinToString(" ")

    private val WORDS = listOf(
        "acorn", "anchor", "apple", "arrow", "badge", "basil", "beach", "bell", "berry", "birch", "bison", "blade",
        "bloom", "board", "boat", "bolt", "bread", "brick", "bridge", "brook", "cabin", "cactus", "camel", "candle",
        "canoe", "cedar", "chalk", "cherry", "cliff", "clock", "cloud", "clover", "coast", "comet", "coral", "crane",
        "crown", "daisy", "delta", "desk", "dove", "dune", "eagle", "ember", "fern", "field", "flame", "flute",
        "forest", "fox", "frost", "garden", "gecko", "ginger", "glacier", "globe", "grape", "harbor", "hazel", "heron",
        "hill", "honey", "island", "ivy", "jade", "jungle", "kayak", "kettle", "kiwi", "ladder", "lake", "lantern",
        "lemon", "lily", "lime", "lotus", "maple", "marble", "meadow", "melon", "mint", "moon", "moss", "nest",
        "oak", "ocean", "olive", "orbit", "otter", "owl", "palm", "panda", "pearl", "pebble", "pepper", "pine",
        "planet", "plum", "pond", "poppy", "prism", "quartz", "rabbit", "rain", "raven", "reef", "ridge", "river",
        "robin", "rose", "ruby", "sage", "salmon", "sand", "shell", "silver", "sky", "slate", "snow", "spark",
        "spruce", "star", "stone", "storm", "sun", "swan", "thistle", "tiger", "trail", "tulip", "valley", "violet",
        "wave", "whale", "willow", "wind", "wolf", "zebra",
    )
}
