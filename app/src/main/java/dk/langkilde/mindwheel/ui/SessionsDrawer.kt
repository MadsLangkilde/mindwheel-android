package dk.langkilde.mindwheel.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * The sessions of the mode the user is in, from the left, over whatever screen is open: what needs them, what works,
 * the latest, then all of them as the Sessions screen lists them. A new session from its header; opening one closes it.
 * Its list is made the first time it opens and kept, so it opens at once after that.
 */
@Composable
fun SessionsDrawer(
    navigator: Navigator,
    phone: PhoneContext,
    structure: AppStructure,
    kb: List<String>,
    wallpaper: Boolean,
    open: Boolean,
    onClose: () -> Unit,
) {
    val mode = navigator.state.mode
    val close by rememberUpdatedState(onClose)
    val nav = remember(navigator) {
        object : Nav(navigator) {
            override fun go(s: Screen) {
                close()
                navigator.go(s)
            }
        }
    }
    var made by remember { mutableStateOf(false) }
    if (open) made = true
    ModeTheme(mode, wallpaper) {
        ModalDrawerSheet(
            Modifier.fillMaxWidth(0.88f).widthIn(max = 380.dp),
            windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Bottom + WindowInsetsSides.Start),
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Sessions", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                    Text(mode.title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = { nav.go(Screen.NewSession(mode.id, ask = false)) }) {
                    Icon(MwIcons.NewSession, contentDescription = "New ${mode.title} session")
                }
                IconButton(onClick = onClose) { Icon(MwIcons.Close, contentDescription = "Close sessions") }
            }
            if (made) {
                val ctx = NavContext(mode, structure.sections(mode), kb, WidthClass.COMPACT)
                CompositionLocalProvider(
                    LocalNavContext provides ctx,
                    LocalPhone provides phone.copy(mode = mode),
                    LocalChrome provides null,
                    LocalBarClaim provides null,
                ) {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp)) { SessionsScreen(nav, mode) }
                }
            }
        }
    }
}
