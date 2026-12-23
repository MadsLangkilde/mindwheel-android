package dk.langkilde.mindwheel.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.remote.ConnectionState
import dk.langkilde.mindwheel.remote.GuestState
import dk.langkilde.mindwheel.remote.MindWheelLink
import dk.langkilde.mindwheel.remote.InstanceList
import dk.langkilde.mindwheel.remote.jsonOf
import dk.langkilde.mindwheel.remote.objects
import dk.langkilde.mindwheel.remote.parseJsonObject
import dk.langkilde.mindwheel.remote.string
import dk.langkilde.mindwheel.remote.text
import dk.langkilde.mindwheel.store.StoredPairing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** An instance a Mac had when last asked. */
data class KnownInstance(val id: String, val name: String)

/** A Mac's instances as last seen, and which one was open: kept per Mac in the settings. */
data class KnownInstances(val open: String?, val list: List<KnownInstance>) {
    fun encode(): String = jsonOf("open" to open, "list" to list.map { mapOf("id" to it.id, "name" to it.name) }).toString()

    companion object {
        fun parse(s: String?): KnownInstances? {
            val o = s?.let(::parseJsonObject) ?: return null
            return KnownInstances(o.text("open"), o.objects("list").mapNotNull { i -> i.text("id")?.let { KnownInstance(it, i.string("name") ?: it) } })
        }

        fun of(l: InstanceList) = KnownInstances(l.current, l.instances.filter { it.exists }.map { KnownInstance(it.id, it.name) })
    }
}

/**
 * A MindWheel one could connect to: a paired Mac, when it was last used, and the instances it had. [name] is what its
 * owner named it, else the computer's name; [machine] the computer's, [owner] whose it is, as its `hello` said last.
 */
data class MacOption(
    val fingerprint: String, val name: String, val lastUsed: Long?, val instances: KnownInstances? = null,
    val machine: String? = null, val owner: String? = null,
) {
    /** Instances worth choosing between: only when the Mac has more than one. */
    val choosableInstances: List<KnownInstance> get() = instances?.list?.takeIf { it.size > 1 }.orEmpty()

    /** Whose it is and on which computer, when that says more than [name]: "Anna's · on Studio". */
    val whoLine: String? get() = MacChoice.whoLine(name, owner, machine)
}

/**
 * When to ask "Which MindWheel?" at launch, what it preselects, and in which order it lists them. Pure, so it is tested.
 */
object MacChoice {
    /** How many places there are to choose from: each Mac, or each of its instances when it has several. */
    fun choices(options: List<MacOption>): Int = options.sumOf { it.choosableInstances.size.coerceAtLeast(1) }

    /**
     * Ask at launch when there is more than one place to connect to, unless the user asked to remember the last one
     * and it is still there and reachable ([lastUnreachable] says it failed this launch).
     */
    fun asksAtLaunch(options: List<MacOption>, remember: Boolean, last: String?, lastUnreachable: Boolean): Boolean {
        if (choices(options) <= 1) return false
        val known = last != null && options.any { it.fingerprint == last }
        return !(remember && known && !lastUnreachable)
    }

    /** The last one used when it is still paired, else the most recently used, else the first. */
    fun preselected(options: List<MacOption>, last: String?): String? =
        last?.takeIf { l -> options.any { it.fingerprint == l } }
            ?: options.maxByOrNull { it.lastUsed ?: Long.MIN_VALUE }?.fingerprint

    /** Most recently used first; never used ones after, by name. */
    fun ordered(options: List<MacOption>): List<MacOption> =
        options.sortedWith(compareByDescending<MacOption> { it.lastUsed ?: Long.MIN_VALUE }.thenBy { it.name.lowercase() })

    /** The remembered Mac failed this launch: tried and not connected, or MindWheel is closed there. */
    fun unreachable(state: ConnectionState, everConnected: Boolean): Boolean = !everConnected && when (state) {
        is ConnectionState.Unreachable, is ConnectionState.MacClosed -> true
        is ConnectionState.Reconnecting -> state.attempt >= 1
        else -> false
    }

    fun lastUsedText(at: Long?, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        if (at == null || at <= 0) return "Not used yet"
        val t = Instant.ofEpochMilli(at).atZone(zone)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val clock = t.format(DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH))
        return when (t.toLocalDate()) {
            today -> "Last used today $clock"
            today.minusDays(1) -> "Last used yesterday $clock"
            else -> "Last used " + t.format(DateTimeFormatter.ofPattern(if (t.year == today.year) "d MMM" else "d MMM yyyy", Locale.ENGLISH))
        }
    }

    fun options(macs: List<StoredPairing>, used: Map<String, String>, instances: Map<String, String>): List<MacOption> =
        macs.map {
            MacOption(it.fingerprint, it.shownName, used[it.fingerprint]?.toLongOrNull(), KnownInstances.parse(instances[it.fingerprint]),
                machine = it.macName, owner = it.owner)
        }

    /**
     * "Anna's · on Studio": whose a MindWheel called [name] is and the computer it runs on, each left out when the
     * name already says it; null when there is nothing to add.
     */
    fun whoLine(name: String, owner: String?, machine: String?): String? {
        val o = owner?.trim()?.takeIf { it.isNotEmpty() }?.takeIf { !name.contains(it, ignoreCase = true) }?.let(::possessive)
        val m = machine?.trim()?.takeIf { it.isNotEmpty() && !it.equals(name.trim(), ignoreCase = true) }?.let { "on $it" }
        return listOfNotNull(o, m).joinToString(" · ").ifEmpty { null }
    }

    /** "Anna's", "Mads'": the first name's possessive, as the Mac makes its default name. */
    fun possessive(person: String): String {
        val first = person.trim().split(Regex("\\s+")).first()
        return if (first.lastOrNull()?.lowercaseChar() in setOf('s', 'x', 'z')) "$first'" else "$first's"
    }
}

private enum class Reach { CHECKING, ONLINE, OFFLINE }

/** Whether a paired Mac answers: the one the phone talks to from its connection, the others by knocking on its port. */
@Composable
private fun rememberReach(mac: StoredPairing, active: Boolean, conn: ConnectionState): Reach {
    if (active) {
        return when (conn) {
            is ConnectionState.Connected -> Reach.ONLINE
            is ConnectionState.Connecting -> Reach.CHECKING
            is ConnectionState.Reconnecting -> if (conn.attempt >= 1) Reach.OFFLINE else Reach.CHECKING
            else -> Reach.OFFLINE
        }
    }
    val r by produceState(Reach.CHECKING, mac.fingerprint) {
        value = withContext(Dispatchers.IO) {
            if (mac.orderedHosts.any { h -> runCatching { Socket().use { it.connect(InetSocketAddress(h, mac.port), 1_200) } }.isSuccess }) Reach.ONLINE
            else Reach.OFFLINE
        }
    }
    return r
}

@Composable
private fun ReachDot(r: Reach) {
    val color = when (r) {
        Reach.ONLINE -> extras.running.dot
        Reach.OFFLINE -> extras.idle.dot
        Reach.CHECKING -> MaterialTheme.colorScheme.primary
    }
    val t = rememberInfiniteTransition(label = "reach")
    val a by t.animateFloat(0.35f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a")
    GlowDot(color, Modifier.alpha(if (r == Reach.CHECKING) a else 1f))
}

/**
 * "Which MindWheel?": a card per paired Mac with its name, whose it is, whether it is online, when it was last used,
 * and its instances when it has several; the one the phone is on says so. One tap switches (and opens that instance).
 * [onGuest] lists the other people's MindWheels joined before too, to open one. [launch]: shown before the app, with
 * "Remember this choice".
 */
@Composable
fun MacChooser(launch: Boolean, onPicked: () -> Unit, onPair: () -> Unit, modifier: Modifier = Modifier, onGuest: ((MindWheelLink) -> Unit)? = null) {
    val app = LocalApp.current
    val pairings by app.connection.pairings.collectAsState()
    val conn by app.connection.state.collectAsState()
    val settings by app.settings.collectAsState()
    val hello by app.connection.lastHello.collectAsState()
    val options = MacChoice.ordered(MacChoice.options(pairings.macs, settings.macUsed, settings.macInstances))
    val selected = MacChoice.preselected(options, pairings.active?.fingerprint)
    val guests by app.guests.saved.collectAsState()
    val connections by app.guests.connections.collectAsState()
    val shared = if (onGuest == null) emptyList() else guests.filter { g -> pairings.macs.none { it.isMac(g.fingerprint) } }
    val now = System.currentTimeMillis()

    fun pick(fp: String, instance: KnownInstance?) {
        app.updateSettings { it.copy(macUsed = it.macUsed + (fp to System.currentTimeMillis().toString())) }
        val switched = app.switchMac(fp)
        if (switched && instance != null) {
            app.scope.launch {
                if (!app.connection.awaitConnected(15_000)) return@launch
                if (app.connection.hello?.instance?.id != instance.id) runCatching { app.switchInstance(instance.id, instance.name) }.onFailure(app::problem)
            }
        }
        if (switched) onPicked()
    }

    Column(modifier.fillMaxWidth()) {
        Text("Which MindWheel?", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        Text(
            if (launch) "Pick the one to work with. You can switch any time from the top bar." else "Tap one to switch to it. Each keeps its own projects, data and layout.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
        )
        if (shared.isNotEmpty()) ChooserHeading("Yours")
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            options.forEach { o ->
                val mac = pairings.find(o.fingerprint) ?: return@forEach
                val isActive = pairings.isActive(mac)
                val reach = rememberReach(mac, isActive, conn)
                val openId = if (isActive) hello?.instance?.id ?: o.instances?.open else o.instances?.open
                MacCard(
                    name = o.name,
                    who = o.whoLine,
                    detail = listOf(
                        when (reach) { Reach.ONLINE -> "Online"; Reach.OFFLINE -> "Offline"; Reach.CHECKING -> "Checking…" },
                        MacChoice.lastUsedText(o.lastUsed, now),
                    ).joinToString(" · "),
                    reach = reach,
                    selected = o.fingerprint == selected,
                    onIt = isActive && !launch,
                    instances = o.choosableInstances,
                    openInstance = openId,
                    onPick = { pick(o.fingerprint, null) },
                    onInstance = { pick(o.fingerprint, it.takeIf { i -> i.id != openId || !isActive }) },
                )
            }
        }
        if (shared.isNotEmpty() && onGuest != null) {
            ChooserHeading("Shared with you", Modifier.padding(top = 16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                shared.forEach { l ->
                    val st = connections[l.id]?.state?.collectAsState()?.value
                    val reach = when (st) {
                        GuestState.Admitted -> Reach.ONLINE
                        GuestState.Connecting, is GuestState.Pending -> Reach.CHECKING
                        else -> Reach.OFFLINE
                    }
                    MacCard(
                        name = l.shownName,
                        who = MacChoice.whoLine(l.shownName, l.owner, l.name),
                        detail = st?.title ?: "Not connected",
                        reach = reach,
                        selected = false,
                        onIt = false,
                        instances = emptyList(),
                        openInstance = null,
                        onPick = { onGuest(l) },
                        onInstance = {},
                    )
                }
            }
        }
        if (MacChoice.choices(options) > 1) {
            Row(
                Modifier.fillMaxWidth().padding(top = 14.dp).clickable { app.updateSettings { it.copy(rememberMac = !it.rememberMac) } }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Remember this choice", style = MaterialTheme.typography.bodyLarge)
                    Text("At start it connects straight away instead of asking, unless it can't be reached.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = settings.rememberMac, onCheckedChange = { on -> app.updateSettings { it.copy(rememberMac = on) } })
            }
        }
        TextButton(onClick = onPair, modifier = Modifier.padding(top = 6.dp)) {
            Icon(MwIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Add another MindWheel", modifier = Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun ChooserHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(bottom = 8.dp).semantics { heading() },
    )
}

@Composable
private fun MacCard(
    name: String, who: String?, detail: String, reach: Reach, selected: Boolean, onIt: Boolean, instances: List<KnownInstance>,
    openInstance: String?, onPick: () -> Unit, onInstance: (KnownInstance) -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    Column(Modifier.fillMaxWidth().glass(shape, lifted = selected, glow = selected)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable(onClick = onPick).padding(horizontal = 16.dp, vertical = 12.dp)
                .semantics {
                    contentDescription = listOfNotNull(name, who, detail, "you're on it".takeIf { onIt } ?: "in use".takeIf { selected }).joinToString(", ")
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(MwIcons.Mac, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                who?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ReachDot(reach)
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (onIt) {
                    Text("You're on it", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 2.dp))
                }
            }
            if (selected) Icon(MwIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        instances.forEach { i ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onInstance(i) }.padding(start = 56.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(MwIcons.Instances, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                Text(i.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(start = 10.dp))
                if (i.id == openInstance) Text("Open", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (instances.isNotEmpty()) Box(Modifier.padding(bottom = 6.dp))
    }
}

/** "Which MindWheel?" before the app, when there is more than one to choose from. */
@Composable
fun MacChooserScreen(onPicked: () -> Unit, onPair: () -> Unit) {
    Backdrop {
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
        ) {
            BrandMark(Modifier.padding(bottom = 18.dp).size(40.dp))
            MacChooser(launch = true, onPicked = onPicked, onPair = onPair)
        }
    }
}

/** The same choice as a sheet, from the top bar's MindWheel chip, Home, More or the offline overlay. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MacChooserSheet(onDismiss: () -> Unit, onPair: () -> Unit, onGuest: ((MindWheelLink) -> Unit)? = null) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = sheet, containerColor = glassSheetColor(),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = Radii.tile, topEnd = Radii.tile), tonalElevation = 0.dp,
    ) {
        GlassSheetEffect()
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            MacChooser(launch = false, onPicked = onDismiss, onPair = { onDismiss(); onPair() }, onGuest = onGuest?.let { g -> { l -> onDismiss(); g(l) } })
        }
    }
}
