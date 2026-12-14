package dk.langkilde.mindwheel.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dk.langkilde.mindwheel.MindWheelApp
import dk.langkilde.mindwheel.remote.jsonOf

/** What a Mac from before dismissing is told instead; it settles the question all the same. */
const val DISMISS_WORDS = "(Dismissed: that question needs no answer any more. Don't ask it again; carry on.)"

/**
 * Dismisses what a session waits on the user for: its question, or its ask to be archived (then it stays open).
 * A Mac from before dismissing is told in words.
 */
suspend fun MindWheelApp.dismissQuestion(session: String) {
    if ("dismissQuestion" in (connection.hello?.features ?: emptySet())) call("session.dismissQuestion", jsonOf("id" to session))
    else call("session.send", jsonOf("id" to session, "text" to DISMISS_WORDS))
}

/** The cross that dismisses a question that waits: the session stops waiting for you. */
@Composable
fun DismissQuestionButton(enabled: Boolean = true, modifier: Modifier = Modifier, onDismiss: () -> Unit) {
    IconButton(enabled = enabled, onClick = onDismiss, modifier = modifier.semantics { contentDescription = "Dismiss question" }) {
        Icon(Icons.Default.Close, contentDescription = null)
    }
}
