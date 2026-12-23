package dk.langkilde.mindwheel.remote

import kotlinx.serialization.json.JsonObject
import java.net.URI
import java.net.URLDecoder

/**
 * Claude Code's sign-in on the Mac (`claude.signIn.get`, `claude.signIn.changed`; Macs with the `claudeSignIn`
 * feature): whether sessions fail because its login ran out or was refused ([needed]), and a sign-in run from here.
 * The Mac starts `claude auth login`. With [browserUrl] the phone listens on [callbackPort] and opens that page in a
 * Custom Tab: once the user signed in, the page comes back to the phone with its answer, which goes to the Mac
 * ([SignInCallback]). Otherwise the phone opens [url] in the browser and the user pastes the code it shows. Once it
 * worked, the sessions that failed carry on by themselves.
 */
data class ClaudeSignIn(
    val needed: Boolean,
    val phase: Phase,
    /** "Claude needs you to sign in again", or "Claude refused MindWheel's sign-in". */
    val headline: String,
    /** Claude Code's error, in a line. */
    val reason: String?,
    val sessions: List<Waiting>,
    /** The page that ends on a code to paste. */
    val url: String?,
    /** The page that ends on `http://localhost:`[callbackPort]`/callback`: signing in there needs no code. */
    val browserUrl: String? = null,
    val callbackPort: Int? = null,
    val account: String?,
    /** Why it didn't work, while [phase] is [Phase.FAILED]. */
    val message: String?,
    /** `phone`, or `Mac`/`PC`: where the sign-in that runs was started. */
    val startedFrom: String?,
    /** What the Mac calls itself in a sentence: "Mac", "PC". */
    val machine: String,
) {
    enum class Phase(val id: String) {
        IDLE("idle"), CHECKING("checking"), SIGNED_IN("signedIn"), SIGNED_OUT("signedOut"), STARTING("starting"),
        WAITING_FOR_CODE("waitingForCode"), FINISHING("finishing"), DONE("done"), FAILED("failed");

        companion object {
            fun of(id: String?): Phase = entries.firstOrNull { it.id == id } ?: IDLE
        }
    }

    /** A session that failed for it and carries on once signed in. */
    data class Waiting(val id: String, val title: String, val factory: String?)

    /** `claude auth login` runs on the Mac. */
    val running: Boolean get() = phase == Phase.STARTING || phase == Phase.WAITING_FOR_CODE || phase == Phase.FINISHING

    /** The `state` the browser page's answer must carry. */
    val state: String? get() = browserUrl?.let { SignInCallback.param(it.substringAfter('?', ""), "state") }?.takeIf { it.isNotEmpty() }

    /** Signing in here takes one button: the page's answer comes back to this phone. */
    val oneTap: Boolean get() = callbackPort != null && state != null

    /** The card shows: sessions wait for a sign-in, or one runs or just failed. */
    val shows: Boolean get() = needed || running || (phase == Phase.FAILED && message != null)

    /** Under the headline: which sessions wait for it, else Claude Code's reason. */
    fun detail(): String? {
        if (sessions.isEmpty()) return reason
        val names = sessions.take(3).joinToString(", ") { it.title } + if (sessions.size > 3) " and ${sessions.size - 3} more" else ""
        val n = sessions.size
        return "${if (n == 1) "1 session waits" else "$n sessions wait"} for it and carr${if (n == 1) "ies" else "y"} on once you have: $names."
    }

    /** The snackbar once it worked. */
    fun doneLine(): String = "Claude is signed in again${account?.let { " as $it" }.orEmpty()}." +
        if (sessions.isEmpty()) "" else " The sessions that waited carry on."

    companion object {
        fun parse(o: JsonObject): ClaudeSignIn = ClaudeSignIn(
            needed = o.bool("needed") == true,
            phase = Phase.of(o.string("phase")),
            headline = o.string("headline")?.takeIf { it.isNotBlank() } ?: "Claude needs you to sign in again",
            reason = o.string("reason")?.takeIf { it.isNotBlank() },
            sessions = o.objects("sessions").mapNotNull { s ->
                val id = s.string("id") ?: return@mapNotNull null
                Waiting(id, s.string("title").orEmpty().ifBlank { "Session" }, s.string("factory")?.takeIf { it.isNotBlank() })
            },
            url = o.string("url")?.takeIf { it.startsWith("https://") },
            browserUrl = o.string("browserUrl")?.takeIf { it.startsWith("https://") },
            callbackPort = o.int("callbackPort")?.takeIf { it in 1..65535 },
            account = o.string("account")?.takeIf { it.isNotBlank() },
            message = o.string("message")?.takeIf { it.isNotBlank() },
            startedFrom = o.string("startedFrom")?.takeIf { it.isNotBlank() },
            machine = o.string("machine")?.takeIf { it.isNotBlank() } ?: "Mac",
        )

        /**
         * The code as pasted, as the Mac takes it: spaces and line breaks dropped; the sign-in page's own address
         * (`…/callback?code=…&state=…`) becomes `code#state`. Null when there is none.
         */
        fun cleanCode(pasted: String): String? {
            val t = pasted.filterNot { it.isWhitespace() }
            if (t.isEmpty()) return null
            if (t.startsWith("http")) {
                val query = runCatching { URI(t).rawQuery }.getOrNull().orEmpty()
                val params = query.split("&").mapNotNull { p ->
                    val (k, v) = p.split("=", limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
                    k to URLDecoder.decode(v, "UTF-8")
                }.toMap()
                val code = params["code"]?.takeIf { it.isNotEmpty() }
                if (code != null) return params["state"]?.takeIf { it.isNotEmpty() }?.let { "$code#$it" } ?: code
            }
            return t
        }
    }
}
