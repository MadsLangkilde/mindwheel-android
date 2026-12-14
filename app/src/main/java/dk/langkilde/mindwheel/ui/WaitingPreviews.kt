package dk.langkilde.mindwheel.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.delivery.PreviewWebViewClient
import dk.langkilde.mindwheel.remote.Asking
import dk.langkilde.mindwheel.remote.ChatItem
import dk.langkilde.mindwheel.remote.ChatPreviews
import dk.langkilde.mindwheel.remote.ReplyParts
import dk.langkilde.mindwheel.remote.jsonOf
import dk.langkilde.mindwheel.remote.objects

/** The Mac's slideshow of a question's options, in the preview web view. */
fun previewScreen(p: ChatPreviews): Screen = Screen.Web("Options", PreviewWebViewClient.url(p.id), preview = true)

/** "Review options" for a waiting question that carries previews, where the question shows outside its transcript. */
@Composable
fun ReviewOptionsButton(previews: ChatPreviews, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val n = previews.titles.size
    FilledTonalButton(onClick = onOpen, modifier = modifier) {
        Icon(Icons.Default.Slideshow, contentDescription = null, modifier = Modifier.padding(end = 6.dp).size(18.dp))
        Text(if (n > 1) "Review $n options" else "Review options")
    }
}

/**
 * The [ReviewOptionsButton] of the question session [s] waits on, read from the end of its transcript, back to the
 * reply it names as `asking` (`sessions.list` doesn't carry previews); nothing when it has none.
 */
@Composable
fun WaitingPreviewsButton(s: SessionInfo, nav: Nav, modifier: Modifier = Modifier) {
    if (!s.needsYou || s.asksArchive || s.state == "blocked" || s.questionLeftBehind || s.isLink) return
    val app = LocalApp.current
    val follows = app.connection.hello?.followsAsking == true
    val (state, _) = rememberLoad(s.id, s.count, s.updated, follows) {
        val since = ReplyParts.tailSince(s.count, asking = s.asking.takeIf { follows })
        val r = app.call("session.get", jsonOf("id" to s.id, "since" to since))
        ReplyParts.waitingPreviews(r.objects("items").map(ChatItem::parse), asking = Asking.of(follows, s.asking?.minus(since)))
    }
    val previews = state.value ?: return
    ReviewOptionsButton(previews, modifier) { nav.go(previewScreen(previews)) }
}
