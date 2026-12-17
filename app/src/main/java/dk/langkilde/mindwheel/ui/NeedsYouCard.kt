package dk.langkilde.mindwheel.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.remote.ChatPreviews

/** How a needs-you card can be put away by hand. */
enum class CardDismiss(val label: String) {
    /** The question goes: the session or factory stops waiting for an answer. */
    DISMISS("Dismiss"),
    /** It stays where it is, hidden on the phone until it changes. */
    NOT_NOW("Not now"),
}

/**
 * What waits for the user, the same everywhere (Home, a session, a factory's card): a title, the question folded to a
 * few lines with Show more, its links tappable, and when it has something to look at, Review options with the
 * options' titles at the top. Always a cross to put it away ([dismiss]), with a spinner while that goes. [content]
 * holds the answers (option buttons, a text box) under the question.
 */
@Composable
fun NeedsYouCard(
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    previews: ChatPreviews? = null,
    onPreviews: (ChatPreviews) -> Unit = {},
    onLink: ((String) -> Unit)? = null,
    dismiss: CardDismiss? = CardDismiss.DISMISS,
    dismissing: Boolean = false,
    onDismiss: () -> Unit = {},
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val x = extras
    val shape = MaterialTheme.shapes.large
    val body: @Composable () -> Unit = {
        Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 12.dp).animateContentSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(top = 6.dp).semantics { heading() })
                if (dismiss != null) {
                    if (dismissing) CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), strokeWidth = 2.dp)
                    else IconButton(onClick = onDismiss, modifier = Modifier.semantics { contentDescription = dismiss.label }) {
                        Icon(Icons.Default.Close, contentDescription = null)
                    }
                } else Text("", Modifier.padding(vertical = 12.dp))
            }
            Column(Modifier.padding(end = 12.dp)) {
                previews?.let { p -> PreviewsStrip(p) { onPreviews(p) } }
                if (text.isNotBlank()) FoldedQuestion(text, previews, onPreviews, onLink)
                content()
                if (dismiss == CardDismiss.NOT_NOW) {
                    TextButton(onClick = onDismiss, enabled = !dismissing) { Text("Not now") }
                }
            }
        }
    }
    if (onClick != null) {
        Surface(onClick = onClick, color = x.needsYou.container, contentColor = x.needsYou.content, shape = shape, modifier = modifier.fillMaxWidth()) { body() }
    } else {
        Surface(color = x.needsYou.container, contentColor = x.needsYou.content, shape = shape, modifier = modifier.fillMaxWidth()) { body() }
    }
}

/** Review options, prominent, with each option's title as a chip that opens the viewer too. */
@Composable
private fun PreviewsStrip(p: ChatPreviews, onOpen: () -> Unit) {
    Column(Modifier.padding(top = 6.dp)) {
        ReviewOptionsButton(p, Modifier.fillMaxWidth(), onOpen)
        if (p.titles.isNotEmpty()) {
            ChipFlow(Modifier.padding(top = 4.dp)) {
                p.titles.forEach { t ->
                    AssistChip(
                        onClick = onOpen, label = { Text(t, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
                    )
                }
            }
        }
    }
}

/** The question, folded to four lines until Show more; a link to a picture or page among the previews opens them. */
@Composable
private fun FoldedQuestion(text: String, previews: ChatPreviews?, onPreviews: (ChatPreviews) -> Unit, onLink: ((String) -> Unit)?) {
    var open by rememberSaveable(text) { mutableStateOf(false) }
    var overflows by rememberSaveable(text) { mutableStateOf(false) }
    val linkColor = MaterialTheme.colorScheme.primary
    val tap: ((String) -> Unit)? = if (onLink == null && previews == null) null else { url ->
        if (previews != null && NeedsYou.opensPreviews(url)) onPreviews(previews) else onLink?.invoke(url)
    }
    Text(
        markdownish(text, tap, linkColor), style = MaterialTheme.typography.bodyMedium,
        maxLines = if (open) Int.MAX_VALUE else NeedsYou.FOLDED_LINES, overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!open) overflows = it.hasVisualOverflow },
        modifier = Modifier.padding(top = 6.dp),
    )
    if (overflows || open) {
        TextButton(onClick = { open = !open }) { Text(if (open) "Show less" else "Show more") }
    }
}

/** The rules needs-you cards share, without UI. */
object NeedsYou {
    const val FOLDED_LINES = 4

    private val PREVIEWABLE = setOf("png", "jpg", "jpeg", "gif", "webp", "svg", "html", "htm", "pdf")

    /** A link to a picture or a web page made for the question: the preview viewer shows it with the options. */
    fun opensPreviews(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#')
        val ext = path.substringAfterLast('.', "").lowercase()
        return ext in PREVIEWABLE && (!url.startsWith("http") || "localhost" in url || url.startsWith("file:"))
    }

    /** What a Not now was about: hidden while the card still says this. */
    fun fingerprint(vararg parts: Any?): String = parts.joinToString("\u0001") { it?.toString().orEmpty() }
}
