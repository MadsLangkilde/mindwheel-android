package dk.langkilde.mindwheel.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.FilterChip
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.remote.jsonOf
import dk.langkilde.mindwheel.remote.objects
import dk.langkilde.mindwheel.remote.text
import dk.langkilde.mindwheel.remote.userMessage
import kotlinx.coroutines.launch

@Composable
fun SessionsScreen(nav: Nav, mode: Mode, filter: SessionFilter? = null) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var showArchived by rememberSaveable { mutableStateOf(false) }
    var showOlder by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var bringBack by remember { mutableStateOf<SessionInfo?>(null) }
    val tick = rememberEventTick("session.changed")
    val factoryTick = rememberEventTick("factory.changed")
    val quickWork = rememberQuickWork()
    val scopeId = rememberCurrentScope()
    val (state, retry) = rememberLoad(scopeId, trigger = tick) {
        app.call("sessions.list", jsonOf("archived" to true, "scope" to scopeId))
    }
    val (factoryState, retryFactories) = rememberLoad(scopeId, mode, trigger = factoryTick) {
        if (mode == Mode.BUILD && filter == null) runCatching { loadFactories(app, scopeId) }.getOrDefault(emptyList()) else emptyList()
    }
    val outsideTick = rememberEventTick("outside.changed")
    val (outsideState, retryOutside) = rememberLoad(mode, filter, scopeId, trigger = outsideTick) {
        if (mode == Mode.BUILD && filter == null) loadOutsideSessions(app) else emptyList()
    }
    var showIgnored by rememberSaveable { mutableStateOf(false) }
    var source by rememberSaveable(mode) { mutableStateOf<String?>(null) }
    val fromMac = state.value?.objects("sessions")?.map(SessionInfo::parse).orEmpty()
    FirstContent("sessions.list", state.value != null)
    LaunchedEffect(fromMac) {
        fromMac.forEach { s -> if (SessionArchive.overrides[s.id] == s.archived) SessionArchive.overrides.remove(s.id) }
    }
    val live = SessionGroups.withOverrides(fromMac, SessionArchive.overrides).filter { it.id !in SessionArchive.gone }
    val outsideAll = outsideState.value.orEmpty()
    val sources = SessionSources.of(mode, live, outsideAll)
    val all = SessionSources.sessions(live, mode, source)
        .filter { query.isBlank() || it.title.contains(query.trim(), ignoreCase = true) }
    val scopes = app.connection.hello?.scopes.orEmpty().map { it.id to it.title }
    val factories = if (source != null) emptyList() else factoryState.value.orEmpty().filter { f ->
        query.isBlank() || f.name.contains(query.trim(), ignoreCase = true) || all.any { it.aboutFactoryId == f.id }
    }
    val outside = SessionSources.outside(outsideAll, source).filter { query.isBlank() || it.title.contains(query.trim(), ignoreCase = true) }
    val glance = if (filter == null && query.isBlank() && source == null) PhoneNav.glance(live, mode) else null
    val grouped = when {
        filter != null -> SessionGroups.filtered(all, filter, mode, scopes)
        mode == Mode.BUILD -> SessionGroups.build(all, scopes, factories, outside)
        else -> SessionGroups.plan(all)
    }
    val toggle: (SessionInfo) -> Unit = { s -> SessionArchive.toggle(app, scope, s.id, s.title, !s.archived, incognito = s.incognito) }
    val open: (SessionInfo) -> Unit = { s -> if (s.archived) bringBack = s else openSession(app, scope, nav, s) }

    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    ScrollToTopEffect { list.animateScrollToItem(0) }
    RefreshList(state.refreshing, { retry(); retryFactories(); retryOutside() }, state = list) {
        item(key = "head") {
            if (filter == null && mode == Mode.BUILD && quickWork) {
                ChipFlow(Modifier.padding(top = 4.dp)) {
                    OutlinedButton(onClick = { nav.go(Screen.NewTask()) }) { Text("New task") }
                }
            }
            if ((filter == null && fromMac.size > 8) || query.isNotBlank()) {
                SearchField(query, { query = it }, "Search sessions", Modifier.padding(top = 4.dp))
            }
            if (filter == null && sources.size > 1) {
                ChipFlow(Modifier.padding(top = 4.dp)) {
                    FilterChip(selected = source == null, onClick = { source = null }, label = { Text("All") })
                    sources.forEach { (id, title) -> FilterChip(selected = source == id, onClick = { source = id }, label = { Text(title) }) }
                }
            }
            LoadStatus(state, retry)
            if (state.value != null && grouped.isEmpty) {
                if (query.isNotBlank()) EmptyState("No session matches “$query”.")
                else if (filter != null) ListEmptyState(filter.empty)
                else EmptyState(
                    "No ${mode.title} sessions yet.",
                    detail = if (mode == Mode.PLAN) "Sessions started here, from Research, Ideas or anywhere else in Plan, show here."
                    else "A Build session writes the code; factories start them too.",
                )
            }
        }
        if (glance != null && !glance.isEmpty) {
            listOf("Needs you" to glance.needsYou, "Working" to glance.working, "Recent" to glance.recent).filter { it.second.isNotEmpty() }.forEach { (title, rows) ->
                item(key = "glance-$title") { SessionGroupHeader(title, "${rows.size}", if (title == "Needs you") rows.size else 0) }
                items(rows, key = { "glance-$title-" + it.id }) { s ->
                    Box(Modifier.listMotion(this)) { SessionRowView(s, 0, nav, onOpen = { open(s) }, onToggle = toggle) }
                }
            }
            item(key = "glance-end") { SectionTitle("All ${mode.title} sessions") }
        }
        if (grouped.factories.isNotEmpty()) {
            item(key = "factories") {
                SessionGroupHeader("Software factories", "${grouped.factories.size}", grouped.factories.sumOf { it.needsYou })
            }
            grouped.factories.forEach { fg ->
                item(key = "f-" + fg.factory.id) { FactoryRowView(fg.factory, nav) }
                items(fg.rows, key = { "fs-" + it.session.id }) { r ->
                    SessionRowView(r.session, r.indent, nav, onOpen = { open(r.session) }, onToggle = toggle)
                }
            }
        }
        grouped.groups.forEach { g ->
            item(key = "g-" + g.id) {
                SessionGroupHeader(g.title, g.countText, g.needsYou)
            }
            items(g.rows, key = { "s-" + it.session.id }) { r ->
                Box(Modifier.listMotion(this)) { SessionRowView(r.session, r.indent, nav, onOpen = { open(r.session) }, onToggle = toggle) }
            }
            items(g.outside, key = { "x-" + it.id }) { o -> OutsideSessionRow(o, 1, nav) }
        }
        if (grouped.older.isNotEmpty()) {
            item(key = "older") { FoldedHeader("Older · ${grouped.older.size}", showOlder, "older sessions") { showOlder = !showOlder } }
            if (showOlder) {
                items(grouped.older, key = { "o-" + it.id }) { s -> SessionRowView(s, 0, nav, onOpen = { open(s) }, onToggle = toggle) }
            }
        }
        if (grouped.ignored.isNotEmpty()) {
            item(key = "ignored") { FoldedHeader("Ignored · ${grouped.ignored.size}", showIgnored, "ignored sessions") { showIgnored = !showIgnored } }
            if (showIgnored) {
                items(grouped.ignored, key = { "xi-" + it.id }) { o -> OutsideSessionRow(o, 0, nav) }
            }
        }
        if (grouped.archived.isNotEmpty()) {
            item(key = "archived") { FoldedHeader("Archived · ${grouped.archived.size}", showArchived, "archived sessions") { showArchived = !showArchived } }
            if (showArchived) {
                items(grouped.archived, key = { "a-" + it.id }) { s -> SessionRowView(s, 0, nav, onOpen = { open(s) }, onToggle = toggle) }
            }
        }
    }
    bringBack?.let { s -> BringBackDialog(s, nav) { bringBack = null } }
}

/** A software factory in Build's session list: tap opens its board; its sessions follow, indented. */
@Composable
private fun FactoryRowView(f: Factory, nav: Nav) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(onClickLabel = "Open ${f.name}", role = Role.Button) { nav.go(Screen.FactoryBoard(f.id, f.name)) }
                .heightIn(min = 56.dp)
                .padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(sectionIcon("factories"), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 12.dp).size(20.dp))
            Column(Modifier.weight(1f)) {
                Text(f.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Text(factoryStatusTitle(f.status), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val needs = maxOf(f.lanes["needsYou"] ?: 0, f.questions.size)
            if (needs > 0) NeedsYouChip(if (needs == 1) "1 needs you" else "$needs need you")
            else if (f.status == "running") StatusChip("Running", Status.RUNNING, Modifier.padding(start = 8.dp))
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    }
}

/**
 * Bringing an archived session back, asked first. A linked conversation is only taken out of the archive (it lives
 * in its own place); a session the Mac deleted leaves the list with the Mac's words.
 */
@Composable
private fun BringBackDialog(s: SessionInfo, nav: Nav, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val scope = app.scope
    ConfirmDialog(
        "Bring “${s.title}” back?",
        if (s.isLink) "It comes out of the archive. ${RestoreOutcome.linkHome(s)}" else "It comes out of the archive and opens.",
        "Bring Back",
        onConfirm = {
            scope.launch {
                try {
                    when (val r = SessionArchive.restore(app, s)) {
                        is RestoreOutcome.Gone -> app.problem(r.message)
                        is RestoreOutcome.Restored -> if (s.isLink) {
                            val back = s.copy(archived = false)
                        } else {
                            nav.go(Screen.SessionChat(s.id, r.session?.title ?: s.title))
                        }
                    }
                    app.bumpRefresh()
                } catch (e: Exception) {
                    if (!SessionArchive.goneIf(s.id, e)) app.problem(e)
                }
            }
        },
        onDismiss = onDismiss,
        destructive = false,
    )
}

@Composable
private fun FoldedHeader(text: String, open: Boolean, what: String, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 8.dp)
            .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
            .clickable(onClickLabel = if (open) "Hide $what" else "Show $what", role = Role.Button, onClick = onToggle)
            .padding(top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        FoldChevron(open)
    }
    HorizontalDivider()
    if (open) Spacer(Modifier.height(8.dp))
}

/**
 * Opens a session's chat; a conversation that lives elsewhere on the Mac (a meeting's chat, a goal's coach, the Ask
 * window) opens the phone's screen for it, or the Mac.
 */
internal fun openSession(app: dk.langkilde.mindwheel.MindWheelApp, scope: kotlinx.coroutines.CoroutineScope, nav: Nav, s: SessionInfo) {
    if (!s.isLink) { nav.go(Screen.SessionChat(s.id, s.title, s.archived)); return }
    when (s.linkScreen) {
        "meeting" -> s.linkId?.let { nav.go(Screen.MeetingDetail(it, s.title)) }
        "goals" -> nav.go(NavSection("goals", "Goals").screen(Mode.PLAN))
        else -> scope.launch { app.runAndReport("app.show", jsonOf("screen" to s.linkScreen, "id" to s.linkId)) }
    }
}

/** What a session was started from, opened on the phone. */
private fun originScreen(origin: String?): Screen? {
    val parts = origin?.split('/')?.filter { it.isNotBlank() }.orEmpty()
    return when {
        parts.isEmpty() -> null
        parts[0] == "goals" -> NavSection("goals", "Goals").screen(Mode.PLAN)
        parts.size >= 3 -> Screen.Entry(origin!!)
        else -> null
    }
}

@Composable
private fun SessionGroupHeader(title: String, count: String, needs: Int) {
    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "$title · $count", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f),
        )
        if (needs > 0) NeedsYouChip(if (needs == 1) "1 needs you" else "$needs need you")
    }
}

@Composable
private fun NeedsYouChip(text: String, modifier: Modifier = Modifier) = StatusChip(text, Status.NEEDS_YOU, modifier)

/** A session in the list: tap opens it; long-press or swipe archives it (or brings it back). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SessionRowView(s: SessionInfo, indent: Int, nav: Nav, onOpen: () -> Unit, onToggle: (SessionInfo) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var dismissed by remember(s.id, s.updated) { mutableStateOf(false) }
    val swipe = rememberSwipeToDismissBoxState()
    LaunchedEffect(swipe.currentValue) {
        if (swipe.currentValue != SwipeToDismissBoxValue.Settled) {
            onToggle(s)
            swipe.snapTo(SwipeToDismissBoxValue.Settled)
        }
    }
    val action = when {
        s.archived -> "Unarchive"
        s.incognito -> "Delete"
        else -> "Archive"
    }
    SwipeToDismissBox(
        state = swipe,
        backgroundContent = {
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (swipe.dismissDirection == SwipeToDismissBoxValue.StartToEnd) Arrangement.Start else Arrangement.End) {
                    Icon(if (s.archived) MwIcons.Archive else MwIcons.Archive, contentDescription = null)
                    Text(action, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp))
                }
            }
        },
    ) {
        Surface {
            Box {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth()
                            .combinedClickable(onClick = onOpen, onLongClick = { menu = true }, onLongClickLabel = "Session options")
                            .heightIn(min = 56.dp)
                            .padding(start = (4 + indent * 20).dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (s.incognito) IncognitoMark(Modifier.padding(end = 6.dp).size(18.dp))
                                Text(s.title, style = MaterialTheme.typography.bodyLarge)
                            }
                            val subtitle = listOf(
                                if (s.needsYou || s.state in setOf("working", "idle")) "" else SessionGroups.stateTitle(s.state).takeIf { s.state.isNotBlank() }.orEmpty(),
                                s.factoryText?.let { "Factory: $it" }.orEmpty(),
                                SessionGroups.originTitle(s.origin).orEmpty(),
                                s.updatedText,
                                if (s.count > 0) "${s.count} messages" else "",
                            ).filter { it.isNotBlank() }.joinToString(" · ")
                            if (subtitle.isNotBlank()) {
                                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (s.needsYou && !dismissed) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.weight(1f).padding(top = 4.dp)) {
                                        NeedsYouChip(if (s.asksArchive) "Asks to be archived" else SessionGroups.stateTitle(s.state))
                                    }
                                    if (s.state != "blocked") DismissQuestionButton {
                                        dismissed = true
                                        scope.launch {
                                            runCatching { app.dismissQuestion(s.id) }.onFailure { dismissed = false; app.notSent(it) }
                                        }
                                    }
                                }
                                WaitingPreviewsButton(s, nav, Modifier.padding(top = 6.dp))
                                s.waitsFor?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2, modifier = Modifier.padding(top = 4.dp)) }
                            }
                            if (!s.needsYou && !s.busy) s.waitsForReply?.let {
                                Text("Waiting for your reply: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                            }
                            if (s.canBeArchived && !s.busy) CanBeArchivedChip(Modifier.padding(top = 4.dp))
                            SessionChips(s, Modifier.padding(top = 4.dp))
                        }
                        if (s.busy || s.state == "working") {
                            StatusChip("Working", Status.RUNNING, Modifier.padding(start = 8.dp))
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                }
                GlassDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Open") }, onClick = { menu = false; onOpen() })
                    DropdownMenuItem(text = { Text(action) }, onClick = { menu = false; onToggle(s) })
                    originScreen(s.origin)?.let { o ->
                        DropdownMenuItem(text = { Text("Open where it started") },
                            onClick = { menu = false; nav.go(o) })
                    }
                }
            }
        }
    }
}

/** A usage limit that stopped the session, and where a Build session's code is; nothing when neither applies. */
@Composable
private fun SessionChips(s: SessionInfo, modifier: Modifier = Modifier) {
    val limit = s.limitText()
    val landing = s.landing.takeIf { s.space == "build" }
    if (limit == null && landing == null) return
    ChipFlow(modifier) {
        limit?.let { StatusChip(it, Status.WAITING) }
        landing?.let { LandingChip(it) }
    }
}

/** Marks an incognito session, of which nothing is kept. */
@Composable
fun IncognitoMark(modifier: Modifier = Modifier) {
    Icon(MwIcons.EyeOff, contentDescription = "Incognito", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

/**
 * A session's conversation. One the Mac no longer has says so calmly instead (nothing to retry); an archived one says
 * so above its messages, with Bring Back.
 */
@Composable
fun SessionChatScreen(nav: Nav, id: String, title: String) {
    var sessionTitle by remember(id) { mutableStateOf(title) }
    val app = LocalApp.current
    val chats = app.liveChat.chats
    val chat = remember(id) { chats.acquire(id) }
    DisposableEffect(chat) { onDispose { chats.release(chat.id) } }
    val version by chat.version.collectAsState()
    val gone = SessionArchive.gone[id] == true || remember(chat, version) { chat.gone }
    LaunchedEffect(gone) { if (gone) SessionArchive.markGone(id) }
    if (gone) {
        GoneSession(sessionTitle) { nav.back() }
        return
    }
    KeepQuestion(nav, id)
    ChatPane(id, emptyText = "No messages yet.", onTitle = { sessionTitle = it }, openScreen = { nav.go(it) }) { s ->
        Column {
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (s?.incognito == true) IncognitoMark(Modifier.padding(end = 8.dp).size(20.dp))
                Text(sessionTitle, style = MaterialTheme.typography.titleMedium)
            }
            if (s != null && (SessionArchive.overrides[id] ?: s.archived)) ArchivedLine(s, Modifier.padding(bottom = 4.dp))
            if (s != null) {
                if (s.canBeArchived && !s.busy) CanBeArchivedChip(Modifier.padding(bottom = 4.dp))
                SessionChips(s, Modifier.padding(bottom = 4.dp))
                s.landing?.takeIf { s.space == "build" }?.detail?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp))
                }
                s.prOutcome?.takeIf { s.space == "build" }?.let { PROutcomeCard(s.id, it, Modifier.padding(bottom = 4.dp)) }
            }
        }
    }
}

/** A session the Mac no longer has: said once, calmly, with a way back. */
@Composable
private fun GoneSession(title: String, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize().scrollUnderBars().padding(vertical = 8.dp)) {
        EmptyState(
            "“$title” is gone", "Close", onClose,
            detail = "It was deleted on the Mac, so there is nothing more in it to read or answer.", icon = MwIcons.Archive,
        )
    }
}

/** An archived session, above its messages: quietly, with Bring Back. */
@Composable
private fun ArchivedLine(s: SessionInfo, modifier: Modifier = Modifier) {
    val app = LocalApp.current
    var busy by remember(s.id) { mutableStateOf(false) }
    Row(modifier.fillMaxWidth().glass(MaterialTheme.shapes.medium).padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(MwIcons.Archive, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Text("Archived", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).padding(start = 10.dp))
        TextButton(enabled = !busy, onClick = {
            busy = true
            app.scope.launch {
                try {
                    if (SessionArchive.restore(app, s) is RestoreOutcome.Restored) app.bumpRefresh()
                } catch (e: Exception) {
                    if (!SessionArchive.goneIf(s.id, e)) app.problem(e)
                } finally {
                    busy = false
                }
            }
        }) { Text(if (busy) "Bringing back…" else "Bring Back") }
    }
}

/**
 * Leaving a conversation started from Ask MindWheel asks whether to keep it: in Plan or in Build (the Mac's guess
 * first), or not at all. Dismissing the question stays in it. Incognito ones, and those on a Mac that can't file them,
 * are left without asking.
 */
@Composable
fun KeepQuestion(nav: Nav, id: String) {
    val app = LocalApp.current
    val chats = app.liveChat.chats
    val chat = remember(id) { chats.acquire(id) }
    DisposableEffect(chat) { onDispose { chats.release(chat.id) } }
    val version by chat.version.collectAsState()
    val guess = remember(chat, version) { chat.log.fileGuess }
    val session = remember(chat, version) { chat.log.session?.let(SessionInfo::parse) }
    val asks = guess != null && session?.ask == true && !session.incognito
    val asksNow by rememberUpdatedState(asks)
    var leaving by remember(id) { mutableStateOf<(() -> Unit)?>(null) }
    val guard = remember(id) { LeaveGuard { leave -> asksNow.also { if (it) leaving = leave } } }
    DisposableEffect(guard) {
        nav.guardLeaving(guard)
        onDispose { nav.release(guard) }
    }
    val leave = leaving ?: return
    val first = if (guess == Mode.BUILD.id) Mode.BUILD else Mode.PLAN
    val other = if (first == Mode.BUILD) Mode.PLAN else Mode.BUILD
    fun answer(space: Mode?) {
        leaving = null
        app.scope.launch {
            try {
                if (space == null) {
                    app.call("session.abandon", jsonOf("id" to id))
                    SessionArchive.markGone(id)
                } else {
                    app.call("session.file", jsonOf("id" to id, "space" to space.id))
                }
                app.bumpRefresh()
            } catch (e: Exception) {
                if (!SessionArchive.goneIf(id, e)) app.problem(e)
            }
        }
        leave()
    }
    AlertDialog(
        onDismissRequest = { leaving = null },
        title = { Text("Keep this conversation?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("You asked MindWheel this. Keep it with your ${first.title} sessions, or let it go.")
                Button(onClick = { answer(first) }, modifier = Modifier.fillMaxWidth()) { Text("Keep in ${first.title}") }
                OutlinedButton(onClick = { answer(other) }, modifier = Modifier.fillMaxWidth()) { Text("Keep in ${other.title}") }
                OutlinedButton(onClick = { answer(null) }, modifier = Modifier.fillMaxWidth()) { Text("Don't keep it") }
            }
        },
        confirmButton = { TextButton(onClick = { leaving = null }) { Text("Stay") } },
    )
}
