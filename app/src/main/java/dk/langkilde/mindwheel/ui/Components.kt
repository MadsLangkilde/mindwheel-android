package dk.langkilde.mindwheel.ui

import dk.langkilde.mindwheel.remote.CacheMode
import kotlin.coroutines.EmptyCoroutineContext

import androidx.activity.compose.BackHandler
import kotlinx.coroutines.channels.Channel
import androidx.compose.runtime.currentCompositeKeyHash
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Switch
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.mutableLongStateOf
import dk.langkilde.mindwheel.remote.macName
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.State
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.MindWheelApp
import dk.langkilde.mindwheel.remote.ConnectionState
import dk.langkilde.mindwheel.remote.userMessage
import kotlinx.coroutines.CancellationException

val LocalApp = staticCompositionLocalOf<MindWheelApp> { error("No app") }

/**
 * A container colour and its text colour that read well in light and dark themes and with any wallpaper
 * colours: the primary container pair when it has enough contrast, else the secondary or tertiary one, else
 * the plain surface pair.
 */
@Composable
fun readableContainer(): Pair<Color, Color> {
    val cs = MaterialTheme.colorScheme
    return Contrast.pick(
        listOf(
            cs.primaryContainer to cs.onPrimaryContainer,
            cs.secondaryContainer to cs.onSecondaryContainer,
            cs.tertiaryContainer to cs.onTertiaryContainer,
            cs.surfaceContainerHighest to cs.onSurface,
        ),
        argb = { it.toArgb() },
    )
}

@Composable
fun ProvideApp(app: MindWheelApp, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalApp provides app, content = content)

/**
 * A message in the layout, never over content. One that can be closed ([onDismiss]) also goes by itself, once it has
 * been there long enough to read ([SnackTiming]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NoticeBar(
    text: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    error: Boolean = false,
    onDismiss: (() -> Unit)? = null,
) {
    if (onDismiss != null) {
        val dismiss by rememberUpdatedState(onDismiss)
        LaunchedEffect(text) {
            delay(SnackTiming.millis(text, error, hasAction = actionLabel != null, expanded = true))
            dismiss()
        }
    }
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = if (error) cs.errorContainer to cs.onErrorContainer else Contrast.pick(
        listOf(
            cs.secondaryContainer to cs.onSecondaryContainer,
            cs.tertiaryContainer to cs.onTertiaryContainer,
            cs.surfaceContainerHighest to cs.onSurface,
        ),
        argb = { it.toArgb() },
    )
    Surface(color = bg, contentColor = fg, shape = MaterialTheme.shapes.medium, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (error) MwIcons.Failed else MwIcons.Info, contentDescription = null,
                modifier = Modifier.padding(end = 10.dp).size(20.dp),
            )
            Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                Text(text, style = MaterialTheme.typography.bodyMedium)
                if (actionLabel != null && onAction != null) {
                    TextButton(onClick = onAction, modifier = Modifier.padding(top = 2.dp)) { Text(actionLabel, color = fg, fontWeight = FontWeight.SemiBold) }
                }
            }
            if (onDismiss != null) {
                IconButton(onClick = onDismiss) { Icon(MwIcons.Close, contentDescription = "Dismiss") }
            }
        }
    }
}

/** An empty list says so at the top, where the list would start. */
@Composable
fun ListEmptyState(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth().padding(vertical = 12.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipFlow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) { content() }
}

@Composable
fun Choice(label: String, selected: Boolean, onClick: () -> Unit) =
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) })

@Composable
fun InfoChip(text: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

/** What state something is in, with the same colours everywhere: needs you, running, done, failed, idle, held up. */
enum class Status { NEEDS_YOU, RUNNING, DONE, FAILED, IDLE, WAITING }

@Composable
fun statusColors(status: Status): StatusColors = when (status) {
    Status.NEEDS_YOU -> extras.needsYou
    Status.RUNNING -> extras.running
    Status.DONE -> extras.done
    Status.FAILED -> extras.failed
    Status.IDLE -> extras.idle
    Status.WAITING -> extras.waiting
}

/** A small pill with a dot and the status in words; colour is never the only signal. */
@Composable
fun StatusChip(text: String, status: Status, modifier: Modifier = Modifier) = StatusChip(text, statusColors(status), modifier)

/** An outlined glass chip: a small glowing dot in the status colour, the words in the text colour. */
@Composable
fun StatusChip(text: String, c: StatusColors, modifier: Modifier = Modifier) {
    Surface(
        shape = CircleShape, color = Glass.fill(), contentColor = MaterialTheme.colorScheme.onSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, c.dot.copy(alpha = 0.45f)), modifier = modifier,
    ) {
        Row(Modifier.padding(start = 4.dp, end = 10.dp, top = 1.dp, bottom = 1.dp), verticalAlignment = Alignment.CenterVertically) {
            GlowDot(c.dot, size = 6.dp)
            Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 2.dp))
        }
    }
}

/** A session whose work is done and only waits for the user's word to archive it (`offersArchive`): teal, not "Needs you". */
@Composable
fun CanBeArchivedChip(modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    StatusChip("Can be archived", StatusColors(cs.primaryContainer, cs.onPrimaryContainer, cs.primary), modifier)
}

/** A section's heading: what follows belongs to it. [trailing] is a quiet action on the right. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: (@Composable RowScope.() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 20.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        trailing?.invoke(this)
    }
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.headlineSmall, modifier = modifier.padding(vertical = 8.dp).semantics { heading() })
}

@Composable
fun Loading(modifier: Modifier = Modifier, text: String = "Loading…") {
    Row(modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 10.dp))
    }
}

/** A search box: clears with its ✕, and back clears it before it leaves the screen. */
@Composable
fun SearchField(query: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        query, onChange,
        placeholder = { Text(label) },
        singleLine = true,
        shape = CircleShape,
        leadingIcon = { Icon(MwIcons.Search, contentDescription = null) },
        trailingIcon = if (query.isNotEmpty()) {
            { IconButton(onClick = { onChange("") }) { Icon(MwIcons.Close, contentDescription = "Clear search") } }
        } else null,
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier.fillMaxWidth().semantics { contentDescription = label },
    )
    ClearOnBack(query.isNotEmpty()) { onChange(""); focus.clearFocus() }
}

/** Back undoes [clear] first while [active], before it leaves the screen. */
@Composable
fun ClearOnBack(active: Boolean, clear: () -> Unit) {
    BackHandler(enabled = active, onBack = clear)
}

/** Advanced options stay folded away until asked for. */
@Composable
fun MoreOptions(label: String = "More options", content: @Composable () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        FoldToggle(label, open, { open = !open })
        if (open) content()
    }
}

/** The chevron of something that folds: down while closed, up while open, turning between the two. */
@Composable
fun FoldChevron(open: Boolean, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "chevron")
    Icon(MwIcons.ChevronDown, contentDescription = null, tint = tint, modifier = modifier.rotate(turn))
}

/** A whole header that folds and unfolds what's under it when tapped anywhere, saying so to TalkBack. */
fun Modifier.foldToggle(open: Boolean, onToggle: () -> Unit): Modifier =
    semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
        .clickable(onClickLabel = if (open) "Collapse" else "Expand", role = Role.Button, onClick = onToggle)

/** A full-width line that shows or hides more below it: its label and a chevron, tappable anywhere. */
@Composable
fun FoldToggle(label: String, open: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.small).foldToggle(open, onToggle).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
        FoldChevron(open)
    }
}

/**
 * Never taller than [fraction] of the height the parent offers, so what comes after it in a column keeps its room;
 * put a scroll after it for what doesn't fit.
 */
fun Modifier.heightAtMost(fraction: Float): Modifier = layout { measurable, constraints ->
    val capped = if (constraints.hasBoundedHeight) {
        constraints.copy(maxHeight = (constraints.maxHeight * fraction).toInt().coerceAtLeast(constraints.minHeight))
    } else constraints
    val placeable = measurable.measure(capped)
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    divider: Boolean = true,
    below: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp)
                .let { if (onClick != null) it.clip(MaterialTheme.shapes.small).clickable(onClick = onClick) else it }
                .padding(vertical = 12.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leading != null) {
                Box(Modifier.padding(end = 14.dp)) { leading() }
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp))
                }
                if (below != null) Box(Modifier.padding(top = 6.dp)) { below() }
            }
            if (trailing != null) {
                Row(Modifier.padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) { trailing() }
            }
        }
        if (divider) HorizontalDivider(
            Modifier.padding(start = if (leading != null) 58.dp else 4.dp), thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant,
        )
    }
}

/** A tinted circle holding an icon, at the start of a row or tile. */
@Composable
fun IconBadge(icon: ImageVector, container: Color = MaterialTheme.colorScheme.secondaryContainer, content: Color = MaterialTheme.colorScheme.onSecondaryContainer, size: Dp = 40.dp) {
    Box(Modifier.size(size).background(container, CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(size * 0.5f))
    }
}

/**
 * How many things in a place are new or wait for the user: white on coral, a circle that grows into a pill, 99+ at
 * most. Nothing for 0. Only for those counts: a plain total gets no number at all.
 */
@Composable
fun AttentionBadge(n: Int, modifier: Modifier = Modifier) {
    if (n <= 0) return
    Box(
        modifier.heightIn(min = 20.dp).widthIn(min = 20.dp).background(Brand.Attention, CircleShape).padding(horizontal = 6.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(PhoneNav.badgeText(n), color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Rows grouped on one rounded card, the way Settings groups them. */
@Composable
fun GroupCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().glass(MaterialTheme.shapes.large).padding(horizontal = 12.dp, vertical = 4.dp), content = content)
}

@Composable
fun ConfirmationDialog() {
    val app = LocalApp.current
    val q by app.confirmations.pending.collectAsState()
    val question = q ?: return
    AlertDialog(
        onDismissRequest = { app.confirmations.answer(false) },
        title = { Text("The Mac asks") },
        text = { Text(question.text, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { app.confirmations.answer(true) }) { Text("Confirm") } },
        dismissButton = { TextButton(onClick = { app.confirmations.answer(false) }) { Text("Cancel") } },
    )
}

/** The scope requests go to ([MindWheelApp.currentScope]), as state: lists that depend on it load again when it changes. */
@Composable
fun rememberCurrentScope(): String? {
    val app = LocalApp.current
    val chosen by app.chosenScope.collectAsState()
    val hello by app.connection.lastHello.collectAsState()
    return dk.langkilde.mindwheel.remote.Scopes.resolve(chosen, hello?.scope, hello?.scopes)
}

/** The test builds of the scopes the current scope shows; one without a scope (from an older Mac) shows in all. */
@Composable
fun rememberScopeDeliveries(): List<dk.langkilde.mindwheel.delivery.Delivery> {
    val all by LocalApp.current.deliveries.list.collectAsState()
    val visible = rememberVisibleScopes()
    return remember(all, visible) { all.filter { dk.langkilde.mindwheel.remote.Scopes.shows(visible, it.scope, unscoped = true) } }
}

/** What the current scope shows of sessions, factories, pull requests and builds, as state ([MindWheelApp.visibleScopes]). */
@Composable
fun rememberVisibleScopes(): Set<String>? {
    val current = rememberCurrentScope()
    val hello by LocalApp.current.connection.lastHello.collectAsState()
    return remember(current, hello?.scopes) { dk.langkilde.mindwheel.remote.Scopes.visible(current, hello?.scopes) }
}

/**
 * Whether the mode these screens belong to is the one on screen. The other mode's screens stay composed but hold their
 * loads until they show again, and their endless animations rest. A [State], so only code that reads it reacts.
 */
val LocalPageActive = staticCompositionLocalOf<State<Boolean>> { AlwaysActive }

private object AlwaysActive : State<Boolean> {
    override val value: Boolean get() = true
}

/** True while something here may move on its own: the phone's animations are on and this mode is on screen. */
@Composable
fun rememberLive(): Boolean = !rememberReducedMotion() && LocalPageActive.current.value

/** After its mode shows again, a screen waits this long before it catches up, so the switch itself stays smooth. */
internal const val PAGE_SETTLE_MS = 350L

/** [waiting]: nothing loaded yet because the Mac isn't connected; not an error, the load runs once it is. */
class Loaded<T>(val value: T?, val loading: Boolean, val error: String?, val waiting: Boolean = false, val pulled: Boolean = false) {
    /** A reload the user asked for (pull to refresh, Retry) is running; background reloads stay quiet. */
    val refreshing get() = loading && pulled && value != null
}

/**
 * Where [rememberLoad] keeps what a place on screen loaded. The calls in one composable share its composite key hash
 * ([site]), so the load's own class tells them apart; [shared] names a value several screens show (a factory's board).
 */
internal fun loadCacheKey(site: Int, load: Any, keys: Array<out Any?>, shared: String? = null): String =
    shared ?: "$site/${load.javaClass.name}/${keys.contentDeepHashCode()}"

/**
 * Loads from the Mac through the phone's response cache, again on `index.changed`, on reconnect, when [trigger] changes and when the returned refresh is
 * called. New [keys] start from what this place on screen showed last (or empty), so coming back to a screen shows
 * its last data at once while it loads again (from the response cache when this place has none, even after a cold
 start), and a refresh within a few seconds of the last one is answered from the cache; a reload keeps showing the old value until the new one is in. A load
 * finishes even when its screen closes, and a screen coming back joins it ([SharedLoads]). Reloads asked for while
 * one runs wait for it and then run once, so a stream of changes (a session talking live) never keeps the list from
 * loading. While the Mac isn't connected it waits instead of failing. [shared]: see [loadCacheKey].
 */
@Composable
fun <T> rememberLoad(vararg keys: Any?, trigger: Any? = null, shared: String? = null, load: suspend () -> T): Pair<Loaded<T>, () -> Unit> {
    val app = LocalApp.current
    val refresh by app.refresh.collectAsState()
    val conn by app.connection.state.collectAsState()
    val connected = conn is ConnectionState.Connected
    val latestLoad by rememberUpdatedState(load)
    val pageActive = LocalPageActive.current
    var manual by remember { mutableIntStateOf(0) }
    var pulled by remember { mutableStateOf(false) }
    val site = currentCompositeKeyHash
    val cacheKey = remember(shared, *keys) { loadCacheKey(site, load, keys, shared) }
    var state by remember(shared, *keys) {
        @Suppress("UNCHECKED_CAST")
        val last = (app.lastLoaded[cacheKey] as T?) ?: app.peekLoad { latestLoad() }
        mutableStateOf(Loaded(last, true, null, waiting = !connected && last == null))
    }
    val asks = remember(shared, *keys) { Channel<Unit>(Channel.CONFLATED) }
    LaunchedEffect(shared, *keys, trigger, refresh, manual) { asks.trySend(Unit) }
    LaunchedEffect(shared, *keys, connected) {
        if (!connected) {
            state = Loaded(state.value, false, null, waiting = state.value == null)
            return@LaunchedEffect
        }
        asks.trySend(Unit)
        var first = true
        for (ask in asks) {
            if (!pageActive.value) {
                snapshotFlow { pageActive.value }.first { it }
                delay(PAGE_SETTLE_MS)
            }
            state = Loaded(state.value, true, null, pulled = pulled)
            val join = first && !pulled
            first = false
            state = try {
                val value = app.loads.load(cacheKey, join, if (pulled) CacheMode.FORCE else EmptyCoroutineContext) { latestLoad() }
                Loaded(value, false, null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Loaded(state.value, false, e.userMessage())
            }
            pulled = false
        }
    }
    return state to {
        if (!connected) app.connection.retryNow()
        pulled = true
        manual++
    }
}

/**
 * Counts the Mac's [names] events, once per burst: a working session sends `session.changed` many times a second, and
 * a list reloads once, [dk.langkilde.mindwheel.REFRESH_QUIET_MS] after the last of them (or every [gapMs] while they
 * keep coming), instead of once for each.
 */
@Composable
fun rememberEventTick(vararg names: String, gapMs: Long = 1_000): Int {
    val app = LocalApp.current
    var tick by remember { mutableIntStateOf(0) }
    val wanted = remember(*names) { names.toSet() }
    LaunchedEffect(wanted, gapMs) {
        val signals = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
        launch { app.events.filter { it.name in wanted }.collect { signals.trySend(Unit) } }
        dk.langkilde.mindwheel.remote.coalesce(signals, dk.langkilde.mindwheel.REFRESH_QUIET_MS, gapMs.coerceAtLeast(dk.langkilde.mindwheel.REFRESH_QUIET_MS)) { tick++ }
    }
    return tick
}

/** Loading, waiting for the Mac, or what went wrong, in the place the content goes. */
@Composable
fun LoadStatus(state: Loaded<*>, onRetry: () -> Unit, skeletonRows: Int = 4) {
    when {
        state.waiting -> WaitingForMac(onRetry)
        state.loading && state.value == null -> SkeletonRows(skeletonRows)
    }
    state.error?.let { ErrorState(it, onRetry, compact = state.value != null) }
}

/**
 * Where a list goes that hasn't loaded yet while the Mac isn't connected: the same quiet skeleton as loading, so
 * nothing moves when the offline overlay comes or goes; the overlay says what is happening.
 */
@Composable
fun WaitingForMac(@Suppress("UNUSED_PARAMETER") onRetry: () -> Unit) {
    SkeletonRows(3)
}

@Composable
fun ErrorState(message: String, onRetry: (() -> Unit)?, compact: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    Surface(
        color = cs.errorContainer, contentColor = cs.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        Row(Modifier.padding(start = 14.dp, end = 8.dp, top = if (compact) 8.dp else 12.dp, bottom = 4.dp)) {
            Icon(MwIcons.Failed, contentDescription = null, modifier = Modifier.padding(top = 2.dp, end = 10.dp).size(20.dp))
            Column(Modifier.weight(1f)) {
                if (!compact) Text("Couldn't load this", style = MaterialTheme.typography.titleSmall)
                Text(message, style = MaterialTheme.typography.bodyMedium)
                if (onRetry != null) {
                    TextButton(onClick = onRetry) { Text("Retry", color = cs.onErrorContainer) }
                } else {
                    Box(Modifier.height(8.dp))
                }
            }
        }
    }
}

/** An empty list says so at the top, with the next step when there is one. */
@Composable
fun EmptyState(text: String, actionLabel: String? = null, onAction: (() -> Unit)? = null, detail: String? = null, icon: ImageVector? = null) {
    Surface(
        color = Color.Transparent, shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).glass(MaterialTheme.shapes.large),
    ) {
        Row(Modifier.padding(16.dp)) {
            IconBadge(icon ?: MwIcons.Inbox, size = 36.dp)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(text, style = MaterialTheme.typography.bodyLarge)
                if (detail != null) {
                    Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp))
                }
                if (actionLabel != null && onAction != null) {
                    FilledTonalButton(onClick = onAction, modifier = Modifier.padding(top = 10.dp)) { Text(actionLabel) }
                }
            }
        }
    }
}

/** Placeholder rows while a list loads, shaped like the rows that will come. */
@Composable
fun SkeletonRows(count: Int = 4) {
    val alpha = if (rememberLive()) {
        val transition = rememberInfiniteTransition(label = "skeleton")
        transition.animateFloat(0.45f, 0.9f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "alpha")
    } else remember { mutableStateOf(0.7f) }
    val tone = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).graphicsLayer { this.alpha = alpha.value / 0.9f }.semantics { contentDescription = "Loading" }) {
        repeat(count) { i ->
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).background(tone, CircleShape))
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Box(Modifier.fillMaxWidth(if (i % 2 == 0) 0.75f else 0.6f).height(14.dp).background(tone, RoundedCornerShape(7.dp)))
                    Box(Modifier.padding(top = 8.dp).fillMaxWidth(0.4f).height(10.dp).background(tone, RoundedCornerShape(5.dp)))
                }
            }
        }
    }
}

/**
 * What a screen puts at the top of the list of the screen it holds (Work's tiles and parts above My work, Pull
 * requests…): the list shows it as its first row, so it scrolls away with the rest instead of taking room for good.
 */
val LocalListHeader = androidx.compose.runtime.compositionLocalOf<(@Composable () -> Unit)?> { null }

/** A list that refreshes when pulled down; its first row is [LocalListHeader], when a screen around it gives one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefreshList(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    ScrollToTopEffect { state.animateScrollToItem(0) }
    val header = LocalListHeader.current
    val bars = claimBars()
    ReportScrolledUnder(state)
    val pull = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = refreshing, onRefresh = onRefresh, modifier = modifier.fillMaxSize(), state = pull,
        indicator = {
            androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                state = pull, isRefreshing = refreshing, modifier = Modifier.align(Alignment.TopCenter).padding(top = bars.calculateTopPadding()),
            )
        },
    ) {
        CompositionLocalProvider(LocalListHeader provides null) {
            LazyColumn(
                Modifier.fillMaxSize().let { if (bars.calculateTopPadding() > 0.dp) it.fadingEdges(state, length = 12.dp) else it.fadingEdges(state) },
                state = state,
                contentPadding = PaddingValues(top = bars.calculateTopPadding(), bottom = bars.calculateBottomPadding() + 16.dp),
            ) {
                if (header != null) item(key = "list-header") { header() }
                content()
            }
        }
    }
}

/** Asks before something that can't be undone. */
@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onConfirm() }) {
                Text(confirmLabel, color = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Seconds left until [atMillis], ticking. */
@Composable
fun secondsUntil(atMillis: Long): Int {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(atMillis) {
        while (true) {
            now = System.currentTimeMillis()
            if (now >= atMillis) break
            delay(250)
        }
    }
    return ((atMillis - now + 999) / 1000).toInt().coerceAtLeast(0)
}

/** A card with a title, used for groups on detail screens. */
@Composable
fun SectionCard(title: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = Color.Transparent, shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth().padding(vertical = 6.dp).glass(MaterialTheme.shapes.large),
    ) {
        Column(Modifier.padding(16.dp)) {
            if (title != null) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp).semantics { heading() })
            }
            content()
        }
    }
}

/** A labelled switch row that wraps its text instead of squeezing. */
@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, detail: String? = null, enabled: Boolean = true) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) Color.Unspecified else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

/** Pick one of [options] (id to title) from a menu; the field shows the current title. */
@Composable
fun ChoiceField(label: String, value: String, options: List<Pair<String, String>>, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val current = options.firstOrNull { it.first == value }?.second ?: value.ifBlank { "—" }
    Box(modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        OutlinedCard(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(current, style = MaterialTheme.typography.bodyLarge)
                }
                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
            }
        }
        GlassDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (id, title) ->
                DropdownMenuItem(text = { Text(title) }, onClick = { open = false; onPick(id) })
            }
        }
    }
}
