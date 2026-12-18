package dk.langkilde.mindwheel.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.key
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dk.langkilde.mindwheel.remote.ConnectionState
import dk.langkilde.mindwheel.remote.jsonOf
import dk.langkilde.mindwheel.remote.objects

/**
 * What the frame knows that screens need: both modes' tabs and More lists, the Mac instance layouts are kept for,
 * and Home's edit mode. [open] shows a place: its tab when it is one of the mode's tabs, else on top of where the
 * user is.
 */
data class PhoneContext(
    val mode: Mode,
    val tabs: Map<Mode, TabSet>,
    val more: Map<Mode, MoreModel>,
    val places: Map<Mode, List<Place>>,
    val structure: AppStructure,
    val instance: String?,
    val editingHome: Mode?,
    val setEditingHome: (Mode?) -> Unit,
    val open: (Nav, Screen) -> Unit,
    val editHome: (Mode) -> Unit,
    /** Opens "Which MindWheel?" as a sheet. */
    val chooseMac: () -> Unit = {},
) {
    fun tabsOf(m: Mode): TabSet = tabs.getValue(m)
}

val LocalPhone = staticCompositionLocalOf<PhoneContext?> { null }

/** True while the offline overlay is up: what is being dragged drops where it is. */
val LocalOffline = compositionLocalOf { false }

/** Bumped when the user taps the tab they are on, at its root: the list on screen scrolls to the top. */
val LocalScrollToTop = compositionLocalOf<MutableIntState> { mutableIntStateOf(0) }

/**
 * Everything that shows one Mac's data; drawn afresh for another Mac so nothing of the last one stays on screen.
 * Plan and Build are two apps in one: the switch at the top changes the bottom tabs, Home and the accent colour, and
 * each mode keeps its own tabs and stacks. On a wide window the tabs are a rail at the side.
 *
 * Both modes' screens stay composed once shown ([ModePages]), each in a theme of its own that never changes, so
 * switching only fades one over the other and recolours the bars; nothing is built, measured or fetched again.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MacFrame(navigator: Navigator, conn: ConnectionState, open: Screen?, onOpened: () -> Unit) {
    val app = LocalApp.current
    val settings by app.settings.collectAsState()
    val mode = navigator.state.mode
    val structure = rememberStructure()
    val activeMac by app.activeMac.collectAsState()
    val hello by app.connection.lastHello.collectAsState()
    val kb = hello?.sections.orEmpty()
    val instance = listOfNotNull(activeMac?.take(16), hello?.instance?.id).joinToString("/").ifBlank { null }
    val choice = remember(settings.tabs) { TabChoice.parse(settings.tabs) }
    val openInstance = rememberOpenInstance()

    val inbox = rememberInboxCount(structure)
    val (pending, _) = rememberPendingFacts()
    val facts = pending.value?.takeIf { it.supported }?.entries?.size ?: 0

    // Kept between recompositions, so a mode switch hands the tab bars and the pages the same objects and they skip.
    val places = remember(structure, kb) { Mode.entries.associateWith { m -> PhoneNav.places(m, structure.sections(m), kb) } }
    val tabs = remember(places, choice) { Mode.entries.associateWith { m -> PhoneNav.tabs(m, places.getValue(m), choice.of(m)) } }
    val hasInstances = openInstance != null
    val more = remember(places, tabs, structure, inbox, facts, hasInstances) {
        Mode.entries.associateWith { m -> PhoneNav.more(m, places.getValue(m), tabs.getValue(m), structure.sections(m), inbox, facts, instances = hasInstances) }
    }
    var editingHome by remember { mutableStateOf<Mode?>(null) }
    var choosingMac by remember { mutableStateOf(false) }
    val top = navigator.state.top
    LaunchedEffect(top, mode) { if (top != Screen.Home(mode.id) || editingHome != mode) editingHome = null }

    LaunchedEffect(open) {
        if (open != null) {
            val (m, tab) = PhoneNav.destination(open, mode) { tabs.getValue(it) }
            navigator.open(m, tab, open)
            onOpened()
        }
    }

    val latestTabs by androidx.compose.runtime.rememberUpdatedState(tabs)
    val setEditing = remember { { m: Mode? -> editingHome = m } }
    val openPlace = remember(navigator) {
        { nav: Nav, s: Screen -> if (latestTabs.getValue(navigator.state.mode).tabOf(s) != null) navigator.showTab(s) else nav.go(s) }
    }
    val editHome = remember(navigator) {
        { m: Mode ->
            navigator.open(m, Screen.Home(m.id))
            navigator.state.let { st -> if (st.canGoUp) navigator.selectTab(Screen.Home(m.id)) }
            editingHome = m
        }
    }
    val chooseMac = remember { { choosingMac = true } }
    val phone = PhoneContext(mode, tabs, more, places, structure, instance, editingHome, setEditing, openPlace, editHome, chooseMac)
    val scrollTop = remember { Mode.entries.associateWith { mutableIntStateOf(0) } }
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val base = MaterialTheme.colorScheme
    val accent = remember(base, mode, dark, settings.wallpaperColours) { ModeAccent.scheme(base, mode, dark, settings.wallpaperColours).primary }

    CompositionLocalProvider(LocalChromeMode provides mode) {
        UpdateProgressLayer {
        OfflineOverlayHost(onChooseMac = chooseMac) { offline ->
        BoxWithConstraints(Modifier.fillMaxSize().backdrop(accent)) {
            val width = WidthClass.of(maxWidth.value)
            CompositionLocalProvider(LocalOffline provides offline) {
                val onTab: (Place) -> Unit = remember(navigator, scrollTop) {
                    { p ->
                        val st = navigator.state
                        when {
                            st.tab.root != p.screen -> navigator.showTab(p.screen)
                            st.canGoUp -> navigator.selectTab(p.screen)
                            else -> scrollTop.getValue(st.mode).intValue++
                        }
                    }
                }
                val badges = remember(more, structure, inbox, facts) {
                    { m: Mode, p: Place -> if (p.id == PhoneNav.MORE) more.getValue(m).badge else PhoneNav.placeBadge(p, m, structure.sections(m), inbox, facts) }
                }
                val otherBadge = remember(structure, inbox, facts) { { m: Mode -> PhoneNav.modeBadge(m, structure.sections(m), inbox, facts) } }
                val pages = remember(phone, structure, kb, width) { PageContexts(phone, structure, kb, width, scrollTop) }
                Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
                    if (width == WidthClass.COMPACT) {
                        val keyboard = WindowInsets.isImeVisible
                        MainColumn(navigator, conn, twoPane = false, otherBadge, pages, Modifier.weight(1f).let {
                            if (keyboard) it.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)) else it
                        })
                        if (!keyboard) {
                            TabBarFrame { KeptPerMode(mode, settings.wallpaperColours) { m -> TabBar(m, tabs.getValue(m), navigator.state.of(m).tab.root, badges, onTab) } }
                        }
                    } else {
                        Row(Modifier.weight(1f).fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))) {
                            KeptPerMode(mode, settings.wallpaperColours, Modifier.fillMaxHeight()) { m ->
                                TabRail(m, tabs.getValue(m), navigator.state.of(m).tab.root, badges, onTab)
                            }
                            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            MainColumn(navigator, conn, twoPane = width == WidthClass.EXPANDED, otherBadge, pages, Modifier.weight(1f).fillMaxHeight())
                        }
                    }
                }
            }
        }
        }
        }
        if (choosingMac) {
            val nav = remember(navigator) { Nav(navigator) }
            ChromeTheme { MacChooserSheet(onDismiss = { choosingMac = false }, onPair = { nav.go(Screen.PairMac()) }) }
        }
    }
}

/** What each mode's screens are given: the frame's context with that mode in it, so switching changes nothing they read. */
private data class PageContexts(
    val phone: PhoneContext,
    val structure: AppStructure,
    val kb: List<String>,
    val width: WidthClass,
    val scrollTop: Map<Mode, MutableIntState>,
)

@Composable
private fun MainColumn(navigator: Navigator, conn: ConnectionState, twoPane: Boolean, otherBadge: (Mode) -> Int, pages: PageContexts, modifier: Modifier) {
    Column(modifier) {
        ChromeTheme {
            Column {
                val nav = remember(navigator) { Nav(navigator) }
                val ctx = NavContext(navigator.state.mode, pages.structure.sections(navigator.state.mode), pages.kb, pages.width)
                CompositionLocalProvider(LocalNavContext provides ctx, LocalPhone provides pages.phone) {
                    EndLiveWhenLeft(navigator)
                    TopBar(navigator, otherBadge)
                    val app = LocalApp.current
                    val active by app.loads.active.collectAsState()
                    RefreshHairline(rememberSteady(active > 0, holdMs = 400) { _, next -> !next })
                    Column(Modifier.padding(horizontal = 16.dp).heightAtMost(0.45f).verticalScroll(rememberScrollState())) {
                        ConnectionNotices()
                        LimitBanner()
                        AppNotice(nav)
                    }
                }
            }
        }
        ModePages(navigator, twoPane, pages, Modifier.weight(1f).fillMaxWidth())
    }
}

/**
 * Plan's and Build's screens, each kept composed once it has been shown (the other mode is made ready in the background
 * a moment after start), in its own theme and context. The mode on screen is on top and takes taps and back; the other
 * stays laid out but fully transparent, its loads wait until it shows again ([LocalPageActive]) and its endless
 * animations rest. Switching fades the one in over the other, in the draw phase only.
 */
@Composable
private fun ModePages(navigator: Navigator, twoPane: Boolean, pages: PageContexts, modifier: Modifier) {
    val mode = navigator.state.mode
    var shown by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(setOf(mode.id)) }
    if (mode.id !in shown) shown = shown + mode.id
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(PREPARE_OTHER_MODE_MS)
        shown = Mode.entries.map { it.id }.toSet()
    }
    androidx.compose.foundation.layout.Box(modifier) {
        Mode.entries.forEach { m ->
            if (m.id in shown) androidx.compose.runtime.key(m) { ModePage(navigator, m, m == mode, twoPane, pages) }
        }
    }
}

/** How long after start the mode not on screen is composed, so the first switch is as quick as the rest. */
private const val PREPARE_OTHER_MODE_MS = 2_500L

/** How long after a page comes on screen its live things start: once the fade is done. */
private const val ACTIVATE_AFTER_MS = 220L

@Composable
private fun ModePage(navigator: Navigator, m: Mode, active: Boolean, twoPane: Boolean, pages: PageContexts) {
    val app = LocalApp.current
    val settings by app.settings.collectAsState()
    val reduce = rememberReducedMotion()
    // Leaving turns the page's live things off at once; coming back turns them on after the fade, so the switch's own
    // frames don't also restart every breathing dot and shimmer on the page.
    val activeState = remember { mutableStateOf(active) }
    androidx.compose.runtime.SideEffect { if (!active) activeState.value = false }
    LaunchedEffect(active) {
        if (active) {
            if (!reduce) kotlinx.coroutines.delay(ACTIVATE_AFTER_MS)
            activeState.value = true
        }
    }
    val fade = remember { androidx.compose.animation.core.Animatable(if (active) 1f else 0f) }
    LaunchedEffect(active) {
        val to = if (active) 1f else 0f
        if (reduce) fade.snapTo(to)
        else fade.animateTo(to, tween(if (active) 180 else 120, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
    }
    val parentBack = androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner.current
    val back = remember(parentBack) {
        object : androidx.navigationevent.NavigationEventDispatcherOwner {
            override val navigationEventDispatcher = parentBack?.let { androidx.navigationevent.NavigationEventDispatcher(it.navigationEventDispatcher) }
                ?: androidx.navigationevent.NavigationEventDispatcher()
        }
    }
    androidx.compose.runtime.DisposableEffect(back) { onDispose { back.navigationEventDispatcher.dispose() } }
    androidx.compose.runtime.SideEffect { back.navigationEventDispatcher.isEnabled = active }
    val phone = remember(pages.phone, m) { pages.phone.copy(mode = m) }
    val ctx = NavContext(m, pages.structure.sections(m), pages.kb, pages.width)
    // Both stay placed where they are: unplacing a screen throws away what was laid out and drawn, and placing it again
    // costs a whole frame. The one on screen is on top and takes every touch; the other is fully transparent, which
    // the renderer skips, and hidden from TalkBack.
    androidx.compose.foundation.layout.Box(
        Modifier.fillMaxSize()
            .zIndex(if (active) 1f else 0f)
            .graphicsLayer {
                val a = fade.value
                alpha = a
                val s = 0.985f + 0.015f * a
                scaleX = s
                scaleY = s
            }
            .let { if (active) it.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } } else it.semantics { hideFromAccessibility() } },
    ) {
        ModeTheme(m, settings.wallpaperColours) {
            CompositionLocalProvider(
                LocalNavContext provides ctx,
                LocalPhone provides phone,
                LocalScrollToTop provides pages.scrollTop.getValue(m),
                LocalPageActive provides activeState,
                androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner provides back,
            ) {
                MindWheelNavDisplay(navigator, m, twoPane, Modifier.fillMaxSize()) { n, s -> ScreenContent(n, s) }
            }
        }
    }
}

/**
 * On a tab's root: the Plan | Build switch, then the tab's actions (Home: Edit; Sessions: a new session) and Ask
 * MindWheel by voice. Deeper in: back, the screen's title, and a session's own menu.
 */
@Composable
private fun TopBar(navigator: Navigator, otherBadge: (Mode) -> Int) {
    val state = navigator.state
    val phone = LocalPhone.current
    val ctx = LocalNavContext.current
    val mode = state.mode
    val current = state.top
    AnimatedContent(state.canGoUp, transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(100)) }, label = "topBar") { up ->
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!up) {
                ModeSwitch(mode, otherBadge(mode.other()), Modifier.padding(start = 8.dp)) { navigator.switchMode(it) }
                MacChip(Modifier.weight(1f).padding(start = 8.dp)) { phone?.chooseMac?.invoke() }
                val home = current == Screen.Home(mode.id)
                if (home && phone != null) {
                    val editing = phone.editingHome == mode
                    if (editing) androidx.compose.material3.Button(onClick = { phone.setEditingHome(null) }) { Text("Done") }
                    else TextButton(onClick = { phone.setEditingHome(mode) }) { Text("Edit") }
                }
                if (current is Screen.Sessions) {
                    IconButton(onClick = { navigator.go(Screen.NewSession(mode.id, ask = false)) }) {
                        Icon(Icons.Default.Add, contentDescription = "New ${mode.title} session")
                    }
                }
                IconButton(onClick = { navigator.go(Screen.NewSession(mode.id, voice = true)) }) {
                    Icon(Icons.Default.Mic, contentDescription = "Ask MindWheel by voice")
                }
            } else {
                IconButton(onClick = { navigator.back() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                val title = current.title()
                Text(
                    title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 4.dp, end = 4.dp).semantics { heading() },
                )
                if (ctx.width != WidthClass.COMPACT) ModeChip(mode, Modifier.padding(end = 4.dp))
                (current as? Screen.SessionChat)?.let { SessionMenu(it) { s -> navigator.go(s) } }
            }
        }
    }
}

fun Mode.other(): Mode = if (this == Mode.PLAN) Mode.BUILD else Mode.PLAN

/**
 * Plan | Build as a glass capsule: an indicator in the mode's accent, with a soft glow, glides to the chosen side on a
 * spring. What waits in the other mode is a tiny coral dot with its count. A light tick on switching.
 */
@Composable
fun ModeSwitch(mode: Mode, otherNeedsYou: Int, modifier: Modifier = Modifier, onSwitch: (Mode) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val reduce = rememberReducedMotion()
    val at = androidx.compose.animation.core.animateFloatAsState(
        if (mode == Mode.PLAN) 0f else 1f,
        if (reduce) androidx.compose.animation.core.snap() else androidx.compose.animation.core.spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "modeSwitch",
    )
    val brand = if (dark) Brand.Dark else Brand.Light
    val plan = ModeAccent.scheme(brand, Mode.PLAN, dark, false).primary
    val build = ModeAccent.scheme(brand, Mode.BUILD, dark, false).primary
    val shape = androidx.compose.foundation.shape.CircleShape
    val fillAlpha = if (dark) 0.22f else 0.14f
    // Both halves keep one fixed size, whatever is selected or waiting, so tapping never resizes the bar. The
    // indicator's place and colour are read while laying out and drawing only: its glide recomposes nothing.
    androidx.compose.foundation.layout.Box(modifier.height(46.dp).glass(shape).padding(3.dp)) {
        androidx.compose.ui.layout.Layout(
            content = {
                androidx.compose.foundation.layout.Box(
                    Modifier.drawBehind {
                        val accent = androidx.compose.ui.graphics.lerp(plan, build, at.value)
                        val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
                        drawRoundRect(
                            androidx.compose.ui.graphics.Brush.radialGradient(listOf(accent.copy(alpha = 0.35f), Color.Transparent), radius = size.width * 0.8f),
                            cornerRadius = r,
                        )
                        drawRoundRect(accent.copy(alpha = fillAlpha), cornerRadius = r)
                        val stroke = 1.dp.toPx()
                        drawRoundRect(
                            accent.copy(alpha = 0.55f), topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
                            size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2 - stroke / 2),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(stroke),
                        )
                    },
                )
                Mode.entries.forEach { m ->
                    val badge = if (m != mode) otherNeedsYou else 0
                    androidx.compose.foundation.layout.Box(
                        Modifier.clip(shape).clickable(role = androidx.compose.ui.semantics.Role.Tab) {
                            if (m != mode) {
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                onSwitch(m)
                            }
                        }.semantics(mergeDescendants = true) {
                            selected = m == mode
                            contentDescription = m.title + if (badge > 0) ", ${PhoneNav.badgeText(badge)} waiting for you" else ""
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            m.title, maxLines = 1, softWrap = false,
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = SpaceGrotesk, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                            color = if (m == mode) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (badge > 0) SparkBadge(badge, Modifier.align(Alignment.TopEnd).padding(top = 3.dp, end = 6.dp))
                    }
                }
            },
        ) { ms, c ->
            val w = ModeSwitchSegment.roundToPx()
            val segs = ms.drop(1).map { it.measure(androidx.compose.ui.unit.Constraints.fixed(w, c.maxHeight)) }
            val ind = ms[0].measure(androidx.compose.ui.unit.Constraints.fixed(w, c.maxHeight))
            layout(w * segs.size, c.maxHeight) {
                ind.place((w * at.value).toInt(), 0)
                segs.forEachIndexed { i, p -> p.place(i * w + (w - p.width) / 2, 0) }
            }
        }
    }
}

private val ModeSwitchSegment = 84.dp

/** What waits for the user, as the coral spark: a tiny dot with the count. */
@Composable
fun SparkBadge(n: Int, modifier: Modifier = Modifier) {
    if (n <= 0) return
    val coral = if (androidx.compose.foundation.isSystemInDarkTheme()) Brand.CoralTint else Brand.Coral
    androidx.compose.foundation.layout.Box(
        modifier.heightIn(min = 16.dp).widthIn(min = 16.dp).background(coral, androidx.compose.foundation.shape.CircleShape).padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(PhoneNav.badgeText(n), color = Color.White, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 14.sp), maxLines = 1)
    }
}

/**
 * The MindWheel in use, beside the mode switch on every tab root: a dot for its connection and its name when there is
 * room for all of it, else just the mark. Tapping opens "Which MindWheel?".
 */
@Composable
private fun MacChip(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val app = LocalApp.current
    val pairings by app.connection.pairings.collectAsState()
    val conn by app.connection.state.collectAsState()
    val mac = pairings.active ?: return
    val dot = when (conn) {
        is ConnectionState.Connected -> extras.running.dot
        is ConnectionState.Connecting -> MaterialTheme.colorScheme.primary
        else -> extras.idle.dot
    }
    val shape = androidx.compose.foundation.shape.CircleShape
    androidx.compose.foundation.layout.Box(modifier, contentAlignment = Alignment.CenterStart) {
        androidx.compose.ui.layout.SubcomposeLayout { c ->
            fun chip(withName: Boolean): @Composable () -> Unit = {
                Row(
                    Modifier.height(36.dp).clip(shape).glass(shape).clickable(onClick = onClick).padding(start = 6.dp, end = 10.dp)
                        .semantics { contentDescription = "MindWheel: ${mac.macName}. Choose another" },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlowDot(dot, size = 7.dp)
                    if (withName) Text(mac.macName, style = MaterialTheme.typography.labelMedium, maxLines = 1, modifier = Modifier.padding(end = 2.dp))
                    else Icon(sectionIconOutlined("instances"), contentDescription = null, modifier = Modifier.size(16.dp))
                    Icon(Icons.Default.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
            val loose = c.copy(minWidth = 0, maxWidth = androidx.compose.ui.unit.Constraints.Infinity)
            val full = subcompose("full", chip(true)).map { it.measure(loose) }
            val p = if (full.maxOf { it.width } <= c.maxWidth) full else subcompose("short", chip(false)).map { it.measure(c.copy(minWidth = 0)) }
            layout(p.maxOf { it.width }, p.maxOf { it.height }) { p.forEach { it.place(0, 0) } }
        }
    }
}

/** A small "Plan" or "Build" in the mode's accent, beside a pushed screen's title where it fits. */
@Composable
private fun ModeChip(mode: Mode, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.small, modifier = modifier) {
        Text(mode.title, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

/** A tab's label: one line, made a little smaller rather than cut off when a long title meets a narrow tab. */
@Composable
private fun TabLabel(text: String) {
    BasicText(
        text, maxLines = 1,
        style = MaterialTheme.typography.labelMedium.merge(TextStyle(color = LocalContentColor.current, textAlign = TextAlign.Center)),
        autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = MaterialTheme.typography.labelMedium.fontSize),
    )
}

@Composable
private fun TabIcon(p: Place, badge: Int, selected: Boolean) {
    val accent = MaterialTheme.colorScheme.primary
    BadgedBox(badge = { if (badge > 0) SparkBadge(badge) }) {
        Icon(
            if (selected) sectionIcon(p.icon) else sectionIconOutlined(p.icon), contentDescription = null,
            modifier = if (selected) Modifier.drawBehind {
                drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(listOf(accent.copy(alpha = 0.30f), Color.Transparent)), radius = size.maxDimension)
            } else Modifier,
        )
    }
}

private fun tabDescription(p: Place, badge: Int) = p.title + if (badge > 0) ", ${PhoneNav.badgeText(badge)} waiting for you" else ""

/**
 * The mode's tabs at the bottom: a translucent bar with a hairline on top; the selected tab gets an accent pill with a
 * faint glow and its filled icon, the others outlined icons. The set cross-fades when the mode changes.
 */
/**
 * The tab bar's backdrop and hairline in the mode's chrome colours, under the bars. The bars stay outside the chrome
 * theme: each has its own mode's colours, so a switch doesn't recolour (and recompose) them.
 */
@Composable
private fun TabBarFrame(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        ChromeTheme {
            val dark = androidx.compose.foundation.isSystemInDarkTheme()
            val bar = MaterialTheme.colorScheme.background.copy(alpha = if (dark) 0.82f else 0.86f)
            val line = MaterialTheme.colorScheme.outlineVariant
            Box(Modifier.matchParentSize().drawBehind {
                drawRect(bar)
                drawRect(line, size = androidx.compose.ui.geometry.Size(size.width, 0.5.dp.toPx()))
            })
        }
        Box(Modifier.padding(top = 0.5.dp)) { content() }
    }
}

/**
 * Both modes' versions of a piece of chrome, kept composed in their own colours; switching mode only fades one in and
 * the other out, so a switch builds nothing. The hidden one takes no touches and is left out for screen readers.
 */
@Composable
private fun KeptPerMode(mode: Mode, wallpaper: Boolean, modifier: Modifier = Modifier, content: @Composable (Mode) -> Unit) {
    val reduced = rememberReducedMotion()
    Box(modifier) {
        Mode.entries.forEach { m ->
            key(m) {
                val active = m == mode
                val fade = androidx.compose.animation.core.animateFloatAsState(
                    if (active) 1f else 0f, if (reduced) androidx.compose.animation.core.snap() else tween(if (active) 180 else 120), label = "chrome",
                )
                Box(
                    Modifier.zIndex(if (active) 1f else 0f).graphicsLayer { alpha = fade.value }.let {
                        if (active) it.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
                        else it.semantics { hideFromAccessibility() }
                    },
                ) { ModeTheme(m, wallpaper) { content(m) } }
            }
        }
    }
}

@Composable
private fun TabBar(mode: Mode, tabs: TabSet, root: Screen, badge: (Mode, Place) -> Int, onTab: (Place) -> Unit) {
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    NavigationBar(containerColor = Color.Transparent, tonalElevation = 0.dp) {
        tabs.tabs.forEach { p ->
            val n = badge(mode, p)
            val on = root == p.screen
            NavigationBarItem(
                selected = on,
                onClick = { onTab(p) },
                icon = { TabIcon(p, n, on) },
                label = { TabLabel(p.title) },
                colors = NavigationBarItemDefaults.colors(
                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = if (dark) 0.20f else 0.13f),
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                modifier = Modifier.semantics { contentDescription = tabDescription(p, n) },
            )
        }
    }
}

/** The mode's tabs as a rail at the side of a wide window. */
@Composable
private fun TabRail(mode: Mode, tabs: TabSet, root: Screen, badge: (Mode, Place) -> Int, onTab: (Place) -> Unit) {
    NavigationRail(
        containerColor = Color.Transparent, windowInsets = WindowInsets(0),
        header = { BrandMark(Modifier.padding(vertical = 12.dp).size(28.dp)) },
    ) {
        tabs.tabs.forEach { p ->
            val n = badge(mode, p)
            NavigationRailItem(
                selected = root == p.screen,
                onClick = { onTab(p) },
                icon = { TabIcon(p, n, root == p.screen) },
                label = { TabLabel(p.title) },
                colors = NavigationRailItemDefaults.colors(
                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                ),
                modifier = Modifier.semantics { contentDescription = tabDescription(p, n) },
            )
        }
    }
}

/** How many entries wait in Plan's Inbox, for its badge; null when the Mac's Plan has no Inbox. */
@Composable
private fun rememberInboxCount(structure: AppStructure): Int? {
    val app = LocalApp.current
    val tick = rememberEventTick("session.changed", "index.changed", gapMs = 1_000)
    val scopeId = rememberCurrentScope()
    val hasInbox = structure.sections(Mode.PLAN).any { it.id == "inbox" }
    val (load, _) = rememberLoad(scopeId, hasInbox, trigger = tick) {
        if (!hasInbox) null
        else app.call("entries.list", jsonOf("scope" to scopeId, "section" to "inbox", "limit" to 200)).objects("entries").size
    }
    return load.value
}

/** Content of a tab's root list scrolls to the top when the user taps that tab again. */
@Composable
fun ScrollToTopEffect(scroll: suspend () -> Unit) {
    val signal = LocalScrollToTop.current
    val start = remember { signal.intValue }
    val now = signal.intValue
    LaunchedEffect(now) { if (now != start) scroll() }
}
