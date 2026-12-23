package dk.langkilde.mindwheel.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import dk.langkilde.mindwheel.MindWheelApp
import dk.langkilde.mindwheel.remote.ClaudeSignIn
import dk.langkilde.mindwheel.remote.ClaudeSignIn.Phase

/**
 * "Claude needs you to sign in again": the one card for Claude's sign-in on the Mac, first on Home and in place of
 * Try Again under a session's error. Sign in starts it on the Mac and opens its page in a Custom Tab; once the user
 * signed in there, the page's answer comes back to the phone, goes to the Mac, and the app comes back showing how it
 * went. From a Mac without that ([ClaudeSignIn.oneTap]), or with Use a code instead, the page shows a code to copy
 * and paste here. Nothing shows while nothing waits for a sign-in.
 */
@Composable
fun ClaudeSignInCard(modifier: Modifier = Modifier) {
    val app = LocalApp.current
    val state by app.claudeSignIn.collectAsState()
    val s = state?.takeIf { it.shows } ?: return
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    fun open(page: MindWheelApp.SignInPage?) {
        page ?: return
        val opened = if (page.comesBack) openSignInTab(context, page.url) else openInBrowser(context, page.url)
        if (!opened) app.problem("No browser opened the sign-in page.")
    }
    LaunchedEffect(s.phase, s.url, s.browserUrl) { app.takeSignInPage()?.let(::open) }
    var code by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(s.running) { if (!s.running) code = "" }
    fun submit(text: String = code) {
        if (ClaudeSignIn.cleanCode(text) != null) app.sendClaudeSignInCode(text)
    }
    val byCode by app.signInByCode.collectAsState()
    val oneTap = s.oneTap && !byCode

    NeedsYouCard(title = cardTitle(s), text = cardText(s, oneTap), modifier = modifier, dismiss = null) {
        when (s.phase) {
            Phase.WAITING_FOR_CODE -> if (oneTap) {
                ChipFlow(Modifier.padding(top = 8.dp)) {
                    Button(onClick = { open(app.signInPage(s)) }) {
                        Text(if (s.startedFrom == "phone") "Open the sign-in page again" else "Sign in here")
                    }
                    OutlinedButton(onClick = { open(app.signInPage(s, codePage = true)) }) { Text("Use a code instead") }
                    TextButton(onClick = app::cancelClaudeSignIn) { Text("Cancel") }
                }
            } else {
                OutlinedTextField(
                    code, { code = it }, label = { Text("Code from the sign-in page") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                ChipFlow(Modifier.padding(top = 8.dp)) {
                    if (ClaudeSignIn.cleanCode(code) != null) {
                        Button(onClick = { submit() }) { Text("Sign in") }
                    } else {
                        Button(onClick = {
                            val pasted = clipboard.getText()?.text.orEmpty()
                            if (ClaudeSignIn.cleanCode(pasted) != null) {
                                code = pasted
                                submit(pasted)
                            } else {
                                app.problem("Copy the code from the sign-in page first, then paste it here.")
                            }
                        }) { Text("Paste code and sign in") }
                    }
                    if (s.url != null) OutlinedButton(onClick = { open(app.signInPage(s, codePage = true)) }) { Text("Open the page again") }
                    TextButton(onClick = app::cancelClaudeSignIn) { Text("Cancel") }
                }
            }
            Phase.STARTING, Phase.FINISHING, Phase.CHECKING -> Row(
                Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                if (s.phase == Phase.STARTING) TextButton(onClick = app::cancelClaudeSignIn) { Text("Cancel") }
            }
            else -> ChipFlow(Modifier.padding(top = 8.dp)) {
                Button(onClick = app::startClaudeSignIn) { Text(if (s.phase == Phase.FAILED) "Try again" else "Sign in") }
                TextButton(onClick = app::checkClaudeSignIn) { Text("I signed in another way") }
            }
        }
    }
}

private fun cardTitle(s: ClaudeSignIn): String = when {
    s.needed -> s.headline
    else -> "Signing Claude in on the ${s.machine}"
}

private fun cardText(s: ClaudeSignIn, oneTap: Boolean): String = when (s.phase) {
    Phase.STARTING -> "Starting the sign-in on the ${s.machine}…"
    Phase.WAITING_FOR_CODE -> when {
        oneTap && s.startedFrom == "phone" -> "Sign in on the page that opened. MindWheel comes back by itself when you're done."
        oneTap -> "A sign-in runs on the ${s.machine}. Finish it there, or sign in here."
        s.startedFrom == "phone" -> "Sign in on the page that opened in your browser, then copy the code it shows and paste it here."
        else -> "A sign-in runs on the ${s.machine}. Finish it there, or here: open the page, sign in, and paste the code it shows."
    }
    Phase.FINISHING -> "Finishing the sign-in on the ${s.machine}…"
    Phase.CHECKING -> "Asking the ${s.machine} whether Claude is signed in…"
    Phase.FAILED -> "Signing in didn't work: ${s.message ?: "the ${s.machine} didn't say why."}"
    Phase.SIGNED_OUT -> listOfNotNull("Claude isn't signed in on the ${s.machine}.", s.detail()).joinToString(" ")
    else -> s.detail() ?: "Sessions and factories on the ${s.machine} wait until Claude is signed in again."
}

/**
 * Opens [url] in a Custom Tab over the app (without the browser library: the extra that asks for one), where the
 * user's browser sign-ins work and Google's sign-in allows itself, unlike in a WebView. A browser without Custom Tabs
 * opens it as a page.
 */
private fun openSignInTab(context: Context, url: String): Boolean = runCatching {
    val intent = Intent(Intent.ACTION_VIEW, url.toUri())
    intent.putExtras(Bundle().apply { putBinder("android.support.customtabs.extra.SESSION", null) })
    context.startActivity(intent)
}.isSuccess

private fun openInBrowser(context: Context, url: String): Boolean =
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }.isSuccess

/** Under a session's error when its turn failed for the sign-in: the same card, a little apart from the bubble. */
@Composable
fun SessionSignInCard() {
    ClaudeSignInCard(Modifier.fillMaxWidth().padding(top = 2.dp))
}
