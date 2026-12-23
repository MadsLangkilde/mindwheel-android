package dk.langkilde.mindwheel.store

import dk.langkilde.mindwheel.remote.HelloInfo
import dk.langkilde.mindwheel.remote.MindWheelLink
import dk.langkilde.mindwheel.remote.TailnetComputer
import dk.langkilde.mindwheel.remote.bool
import dk.langkilde.mindwheel.remote.int
import dk.langkilde.mindwheel.remote.jsonOf
import dk.langkilde.mindwheel.remote.obj
import dk.langkilde.mindwheel.remote.objects
import dk.langkilde.mindwheel.remote.parseJsonObject
import dk.langkilde.mindwheel.remote.string
import dk.langkilde.mindwheel.remote.long
import dk.langkilde.mindwheel.remote.strings
import kotlinx.serialization.json.JsonObject

/**
 * A Mac this phone is paired with, and what the phone keeps for it alone ([scope]). The device token is the only
 * secret, and it only opens this one Mac.
 */
data class StoredPairing(
    val macName: String,
    val hosts: List<String>,
    val port: Int,
    val fingerprint: String,
    val token: String,
    val lastHost: String? = null,
    /** The phone's own current scope on this Mac; the Mac's current one is separate. */
    val scope: String? = null,
    /** The port of the Mac's launcher, which starts MindWheel when asked, as the last `hello` said; null when it is off. */
    val launcherPort: Int? = null,
    /** What its owner named this MindWheel and who that is, as the last `hello` said (null from older Macs). */
    val title: String? = null,
    val owner: String? = null,
    /** The instance open on the Mac at the last `hello`, and the phone's scope in each of its other instances, so
     * switching back finds it again. */
    val instance: String? = null,
    val instanceScopes: Map<String, String> = emptyMap(),
) {
    fun toJson(): JsonObject = jsonOf(
        FIELD_NAME to macName, FIELD_HOSTS to hosts, FIELD_PORT to port,
        FIELD_FINGERPRINT to fingerprint, FIELD_TOKEN to token, FIELD_LAST_HOST to lastHost, FIELD_SCOPE to scope,
        FIELD_LAUNCHER_PORT to launcherPort, FIELD_TITLE to title, FIELD_OWNER to owner, FIELD_INSTANCE to instance,
        FIELD_INSTANCE_SCOPES to instanceScopes,
    )

    /** What to call it: the name its owner gave it, else the computer's. */
    val shownName: String get() = title?.takeIf { it.isNotBlank() } ?: macName

    /** Hosts to try, the one that answered last time first. */
    val orderedHosts: List<String> get() = listOfNotNull(lastHost).plus(hosts).distinct()

    /**
     * What a `hello` from this Mac at [host] changes: where it answered, its [name], its launcher, and the phone's scope,
     * forgotten when the Mac no longer has it (another instance opened there, or the scope was deleted).
     */
    fun afterHello(host: String, name: String?, info: HelloInfo): StoredPairing {
        val now = info.instance?.id
        val before = instance
        val switched = before != null && now != null && now != before
        val kept = if (switched) instanceScopes[now] else scope
        return copy(
            lastHost = host,
            macName = name?.takeIf { it.isNotBlank() } ?: macName,
            launcherPort = info.launcherPort,
            scope = kept?.takeIf { s -> info.scopes.isEmpty() || info.scopes.any { it.id == s } },
            title = info.title ?: title,
            owner = info.ownerName ?: owner,
            instance = now ?: instance,
            instanceScopes = if (switched && scope != null) instanceScopes + (before!! to scope) else instanceScopes,
        )
    }

    fun isMac(fingerprint: String) = this.fingerprint.equals(fingerprint, ignoreCase = true)

    companion object {
        const val FIELD_NAME = "name"
        const val FIELD_HOSTS = "hosts"
        const val FIELD_PORT = "port"
        const val FIELD_FINGERPRINT = "fingerprint"
        const val FIELD_TOKEN = "token"
        const val FIELD_LAST_HOST = "lastHost"
        const val FIELD_SCOPE = "scope"
        const val FIELD_LAUNCHER_PORT = "launcherPort"
        const val FIELD_TITLE = "title"
        const val FIELD_OWNER = "owner"
        const val FIELD_INSTANCE = "instance"
        const val FIELD_INSTANCE_SCOPES = "instanceScopes"
        val FIELDS = setOf(FIELD_NAME, FIELD_HOSTS, FIELD_PORT, FIELD_FINGERPRINT, FIELD_TOKEN, FIELD_LAST_HOST, FIELD_SCOPE, FIELD_LAUNCHER_PORT,
            FIELD_TITLE, FIELD_OWNER, FIELD_INSTANCE, FIELD_INSTANCE_SCOPES)

        fun fromJson(o: JsonObject): StoredPairing? {
            val token = o.string(FIELD_TOKEN)?.takeIf { it.isNotEmpty() } ?: return null
            val fp = o.string(FIELD_FINGERPRINT)?.takeIf { it.isNotEmpty() } ?: return null
            val hosts = o.strings(FIELD_HOSTS).takeIf { it.isNotEmpty() } ?: return null
            return StoredPairing(
                o.string(FIELD_NAME) ?: "Mac", hosts, o.int(FIELD_PORT) ?: 7878, fp, token, o.string(FIELD_LAST_HOST), o.string(FIELD_SCOPE),
                o.int(FIELD_LAUNCHER_PORT)?.takeIf { it in 1..65535 },
                o.string(FIELD_TITLE)?.takeIf { it.isNotBlank() }, o.string(FIELD_OWNER)?.takeIf { it.isNotBlank() }, o.string(FIELD_INSTANCE),
                o.obj(FIELD_INSTANCE_SCOPES)?.mapNotNull { (k, v) -> (v as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content?.let { k to it } }?.toMap().orEmpty(),
            )
        }
    }
}

/**
 * Every Mac this phone is paired with, in the order they were paired, and the one it talks to. A Mac is known by its
 * certificate fingerprint: pairing the same Mac again replaces its entry. Pure, so the rules are tested without a
 * phone.
 */
data class Pairings(val macs: List<StoredPairing> = emptyList(), val activeFingerprint: String? = null) {
    /** The Mac the phone talks to: the chosen one, else the first. */
    val active: StoredPairing? get() = activeFingerprint?.let(::find) ?: macs.firstOrNull()

    val isEmpty get() = macs.isEmpty()

    fun find(fingerprint: String): StoredPairing? = macs.firstOrNull { it.isMac(fingerprint) }

    fun isActive(p: StoredPairing): Boolean = active?.isMac(p.fingerprint) == true

    /** [p] just paired: it replaces the same Mac's entry (keeping the phone's scope there) or is added; it becomes the active one. */
    fun paired(p: StoredPairing): Pairings {
        val old = find(p.fingerprint)
        val entry = if (old != null && p.scope == null) p.copy(scope = old.scope) else p
        val list = if (old != null) macs.map { if (it === old) entry else it } else macs + entry
        return Pairings(list, entry.fingerprint)
    }

    /** Talk to [fingerprint] from now on; an unknown Mac changes nothing. */
    fun activate(fingerprint: String): Pairings = find(fingerprint)?.let { copy(activeFingerprint = it.fingerprint) } ?: this

    /** Forgets [fingerprint]. When it was the active one, the next Mac in the list (or the one before it) takes over. */
    fun removed(fingerprint: String): Pairings {
        val at = macs.indexOfFirst { it.isMac(fingerprint) }
        if (at < 0) return this
        val wasActive = active?.isMac(fingerprint) == true
        val list = macs.filterIndexed { i, _ -> i != at }
        val next = if (wasActive) list.getOrNull(at.coerceAtMost(list.lastIndex))?.fingerprint else active?.fingerprint
        return Pairings(list, next)
    }

    fun updated(fingerprint: String, change: (StoredPairing) -> StoredPairing): Pairings =
        copy(macs = macs.map { if (it.isMac(fingerprint)) change(it) else it })

    fun toJson(): JsonObject = jsonOf(FIELD_ACTIVE to active?.fingerprint, FIELD_MACS to macs.map { it.toJson() })

    companion object {
        const val FIELD_ACTIVE = "active"
        const val FIELD_MACS = "macs"
        val FIELDS = setOf(FIELD_ACTIVE, FIELD_MACS)

        fun fromJson(o: JsonObject?): Pairings {
            val macs = o.objects(FIELD_MACS).mapNotNull(StoredPairing::fromJson).distinctBy { it.fingerprint.lowercase() }
            return Pairings(macs, o.string(FIELD_ACTIVE))
        }
    }
}

/** Plain preferences for the phone as a whole: nothing secret, nothing about one Mac. */
data class AppSettings(
    val keylessOnly: Boolean = false,
    val routeToHeadset: Boolean = true,
    val meetingAutoScreens: Boolean = false,
    /** Plan or Build, as last chosen at the top. */
    val mode: String = "plan",
    /** Take the app's colours from the wallpaper (Android 12 and later) instead of MindWheel's own. */
    val wallpaperColours: Boolean = false,
    /** Picking a scope on the phone also makes it the Mac's current one (`project.select`). */
    val alsoSwitchMac: Boolean = false,
    /** A factory's board as one list to scroll down, instead of lanes side by side. */
    val factoryBoardList: Boolean = false,
    /** The name and email other people's MindWheels see when the phone joins them. */
    val personName: String = "",
    val personEmail: String = "",
    /** Where links in replies open: `ask`, `app` (the phone's viewer) or `browser`; see [dk.langkilde.mindwheel.remote.OpenLinks]. */
    val openLinks: String = "ask",
    /** The language voice listens and speaks in when the Mac's is `auto`: `auto` (the phone's) or a tag such as `da-DK`. */
    val voiceLanguage: String = "auto",
    /** How long a pause after the user's last words ends their turn in live voice. */
    val endOfTurnMs: Long = 2_500L,
    /** Home's cards in the user's order with whether each shows, as [dk.langkilde.mindwheel.ui.Dashboard] writes it; empty: the default. */
    val dashboard: String = "",
    /** Each mode's three free tab slots, as [dk.langkilde.mindwheel.ui.TabChoice] writes them; empty: the defaults. */
    val tabs: String = "",
    /** Home layouts and tile strips per mode and Mac, as [dk.langkilde.mindwheel.ui.LayoutStore] keys them. */
    val layouts: Map<String, String> = emptyMap(),
    /** Skip "Which MindWheel?" at launch and connect to the last one, unless it can't be reached. */
    val rememberMac: Boolean = false,
    /** When each paired Mac was last connected to (milliseconds), by fingerprint. */
    val macUsed: Map<String, String> = emptyMap(),
    /** The instances each Mac had when last asked, by fingerprint, as [dk.langkilde.mindwheel.ui.KnownInstances] writes them. */
    val macInstances: Map<String, String> = emptyMap(),
) {
    fun toJson(): JsonObject = jsonOf(
        FIELD_KEYLESS_ONLY to keylessOnly,
        FIELD_ROUTE_HEADSET to routeToHeadset, FIELD_MEETING_SCREENS to meetingAutoScreens, FIELD_MODE to mode,
        FIELD_WALLPAPER to wallpaperColours, FIELD_ALSO_SWITCH_MAC to alsoSwitchMac, FIELD_FACTORY_BOARD_LIST to factoryBoardList,
        FIELD_PERSON_NAME to personName, FIELD_PERSON_EMAIL to personEmail, FIELD_OPEN_LINKS to openLinks,
        FIELD_VOICE_LANGUAGE to voiceLanguage, FIELD_END_OF_TURN to endOfTurnMs, FIELD_DASHBOARD to dashboard,
        FIELD_TABS to tabs, FIELD_LAYOUTS to layouts, FIELD_REMEMBER_MAC to rememberMac, FIELD_MAC_USED to macUsed,
        FIELD_MAC_INSTANCES to macInstances,
    )

    companion object {
        const val FIELD_KEYLESS_ONLY = "keylessOnly"
        const val FIELD_ROUTE_HEADSET = "routeToHeadset"
        const val FIELD_MEETING_SCREENS = "meetingAutoScreens"
        const val FIELD_MODE = "mode"
        const val FIELD_WALLPAPER = "wallpaperColours"
        const val FIELD_ALSO_SWITCH_MAC = "alsoSwitchMac"
        const val FIELD_FACTORY_BOARD_LIST = "factoryBoardList"
        const val FIELD_PERSON_NAME = "personName"
        const val FIELD_PERSON_EMAIL = "personEmail"
        const val FIELD_OPEN_LINKS = "openLinks"
        const val FIELD_VOICE_LANGUAGE = "voiceLanguage"
        const val FIELD_END_OF_TURN = "endOfTurnMs"
        const val FIELD_DASHBOARD = "dashboard"
        const val FIELD_TABS = "tabs"
        const val FIELD_LAYOUTS = "layouts"
        const val FIELD_REMEMBER_MAC = "rememberMac"
        const val FIELD_MAC_USED = "macUsed"
        const val FIELD_MAC_INSTANCES = "macInstances"
        val FIELDS = setOf(FIELD_KEYLESS_ONLY, FIELD_ROUTE_HEADSET, FIELD_MEETING_SCREENS, FIELD_MODE, FIELD_WALLPAPER, FIELD_ALSO_SWITCH_MAC,
            FIELD_FACTORY_BOARD_LIST, FIELD_PERSON_NAME, FIELD_PERSON_EMAIL, FIELD_OPEN_LINKS, FIELD_VOICE_LANGUAGE, FIELD_END_OF_TURN,
            FIELD_DASHBOARD, FIELD_TABS, FIELD_LAYOUTS, FIELD_REMEMBER_MAC, FIELD_MAC_USED, FIELD_MAC_INSTANCES)

        /** Before several Macs, the one scope lived here; it moves to the migrated Mac. */
        const val LEGACY_FIELD_SCOPE = "scope"

        fun fromJson(o: JsonObject?) = AppSettings(
            keylessOnly = o.bool(FIELD_KEYLESS_ONLY) ?: false,
            routeToHeadset = o.bool(FIELD_ROUTE_HEADSET) ?: true,
            meetingAutoScreens = o.bool(FIELD_MEETING_SCREENS) ?: false,
            mode = o.string(FIELD_MODE) ?: "plan",
            wallpaperColours = o.bool(FIELD_WALLPAPER) ?: false,
            alsoSwitchMac = o.bool(FIELD_ALSO_SWITCH_MAC) ?: false,
            factoryBoardList = o.bool(FIELD_FACTORY_BOARD_LIST) ?: false,
            personName = o.string(FIELD_PERSON_NAME) ?: "",
            personEmail = o.string(FIELD_PERSON_EMAIL) ?: "",
            openLinks = o.string(FIELD_OPEN_LINKS) ?: "ask",
            voiceLanguage = o.string(FIELD_VOICE_LANGUAGE) ?: "auto",
            endOfTurnMs = (o.long(FIELD_END_OF_TURN) ?: 2_500L).coerceIn(1_000L, 5_000L),
            dashboard = o.string(FIELD_DASHBOARD) ?: "",
            tabs = o.string(FIELD_TABS) ?: "",
            layouts = stringMap(o, FIELD_LAYOUTS),
            rememberMac = o.bool(FIELD_REMEMBER_MAC) ?: false,
            macUsed = stringMap(o, FIELD_MAC_USED),
            macInstances = stringMap(o, FIELD_MAC_INSTANCES),
        )

        private fun stringMap(o: JsonObject?, field: String): Map<String, String> =
            o.obj(field)?.mapNotNull { (k, v) -> (v as? kotlinx.serialization.json.JsonPrimitive)?.content?.let { k to it } }?.toMap().orEmpty()
    }
}

interface KeyValueStore {
    fun get(name: String): String?
    fun put(name: String, value: String?)
    fun names(): Set<String>
}

interface BlobCipher {
    fun encrypt(plain: ByteArray): String
    fun decrypt(sealed: String): ByteArray?
}

/** Everything the app persists: the paired Macs (encrypted with a Keystore key) and plain settings. Nothing else. */
class PairingStore(private val kv: KeyValueStore, private val cipher: BlobCipher) {
    /** The paired Macs. The first time after an update from one Mac, that Mac and its scope move over by themselves. */
    fun loadPairings(): Pairings {
        kv.get(ENTRY_PAIRINGS)?.let { sealed ->
            val plain = cipher.decrypt(sealed) ?: return Pairings()
            return Pairings.fromJson(parseJsonObject(String(plain, Charsets.UTF_8)))
        }
        return migrateSinglePairing() ?: Pairings()
    }

    fun savePairings(p: Pairings) = kv.put(ENTRY_PAIRINGS, cipher.encrypt(p.toJson().toString().toByteArray(Charsets.UTF_8)))

    private fun migrateSinglePairing(): Pairings? {
        val sealed = kv.get(LEGACY_ENTRY_PAIRING) ?: return null
        val old = cipher.decrypt(sealed)?.let { parseJsonObject(String(it, Charsets.UTF_8)) }?.let(StoredPairing::fromJson) ?: return null
        val settings = kv.get(ENTRY_SETTINGS)?.let(::parseJsonObject)
        val scope = old.scope ?: settings.string(AppSettings.LEGACY_FIELD_SCOPE)
        val migrated = Pairings(listOf(old.copy(scope = scope)), old.fingerprint)
        savePairings(migrated)
        kv.put(LEGACY_ENTRY_PAIRING, null)
        if (settings != null) saveSettings(AppSettings.fromJson(settings))
        return migrated
    }

    fun loadSettings(): AppSettings = AppSettings.fromJson(kv.get(ENTRY_SETTINGS)?.let(::parseJsonObject))

    fun saveSettings(s: AppSettings) = kv.put(ENTRY_SETTINGS, s.toJson().toString())

    /** Other people's MindWheels the phone joined: where they are and the certificate to pin. Encrypted like the Macs. */
    fun loadLinks(): List<MindWheelLink> = kv.get(ENTRY_LINKS)?.let { sealed ->
        cipher.decrypt(sealed)?.let { parseJsonObject(String(it, Charsets.UTF_8)) }.objects(FIELD_LINKS).mapNotNull(MindWheelLink::fromJson)
    }.orEmpty()

    fun saveLinks(links: List<MindWheelLink>) =
        kv.put(ENTRY_LINKS, cipher.encrypt(jsonOf(FIELD_LINKS to links.map { it.toJson() }).toString().toByteArray(Charsets.UTF_8)))

    /** The computers on the user's tailnet, as a Mac last listed them: where the phone looks for MindWheels itself. */
    fun loadTailnet(): List<TailnetComputer> = kv.get(ENTRY_TAILNET)?.let { sealed ->
        cipher.decrypt(sealed)?.let { parseJsonObject(String(it, Charsets.UTF_8)) }.objects(FIELD_COMPUTERS).mapNotNull(TailnetComputer::fromJson)
    }.orEmpty()

    fun saveTailnet(list: List<TailnetComputer>) =
        kv.put(ENTRY_TAILNET, cipher.encrypt(jsonOf(FIELD_COMPUTERS to list.map { it.toJson() }).toString().toByteArray(Charsets.UTF_8)))

    companion object {
        const val ENTRY_TAILNET = "tailnet"
        const val FIELD_COMPUTERS = "computers"
        const val ENTRY_PAIRINGS = "pairings"
        const val ENTRY_SETTINGS = "settings"
        const val ENTRY_LINKS = "mindwheels"
        const val FIELD_LINKS = "links"
        /** One Mac, as the phone kept it before it could pair with several. */
        const val LEGACY_ENTRY_PAIRING = "pairing"
        val ENTRIES = setOf(ENTRY_PAIRINGS, ENTRY_SETTINGS, ENTRY_LINKS, ENTRY_TAILNET)
    }
}
