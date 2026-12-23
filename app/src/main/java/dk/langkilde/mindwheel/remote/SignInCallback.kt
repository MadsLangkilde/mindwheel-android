package dk.langkilde.mindwheel.remote

import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URLDecoder
import kotlin.concurrent.thread

/**
 * The sign-in page's answer, caught on this phone ([ClaudeSignIn.oneTap]). Claude's sign-in page ends on
 * `http://localhost:<port>/callback`, `claude auth login`'s own listener on the Mac; while the phone shows that page
 * it listens on the same port itself ([SignInCallbackServer]). The answer (`code` and `state`) goes to the Mac as
 * `claude.signIn.callback`, and the tab is sent on to [RETURN], which closes it and brings the app back.
 */
object SignInCallback {
    const val RETURN = "mindwheel://signin"
    const val RETURN_HOST = "signin"

    /** The query of a `GET /callback?…` request line, when it is the page's answer for [state]; null otherwise. */
    fun query(requestLine: String, state: String): String? {
        val parts = requestLine.trim().split(' ')
        if (parts.size < 2 || parts[0] != "GET" || state.isEmpty()) return null
        val target = parts[1]
        if (target.substringBefore('?') != "/callback" || '?' !in target) return null
        val q = target.substringAfter('?').substringBefore('#')
        if (param(q, "state") != state) return null
        if (param(q, "code").isNullOrEmpty() && param(q, "error").isNullOrEmpty()) return null
        return q
    }

    /** One parameter of a query, decoded; null when it isn't there. */
    fun param(query: String, name: String): String? = query.split('&').firstNotNullOfOrNull { p ->
        if (p.substringBefore('=') != name) null else runCatching { URLDecoder.decode(p.substringAfter('=', ""), "UTF-8") }.getOrNull()
    }

    /** The answer to the tab: on to the app, with a link for a browser that doesn't go by itself. */
    fun redirect(location: String = RETURN): ByteArray {
        val body = "<!doctype html><meta charset=utf-8><title>MindWheel</title><p>Signed in. <a href=\"$location\">Back to MindWheel</a></p>"
            .toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 302 Found\r\nLocation: $location\r\nContent-Type: text/html; charset=utf-8\r\n" +
            "Content-Length: ${body.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
        return head.toByteArray(Charsets.US_ASCII) + body
    }

    fun notFound(): ByteArray = "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII)

    /** The request's head, up to the empty line that ends it: its first line, or null. */
    fun readRequestLine(c: Socket): String? = runCatching {
        val input = c.getInputStream()
        val head = ByteArrayOutputStream()
        var tail = 0
        while (head.size() < 16_384) {
            val b = input.read()
            if (b < 0) break
            head.write(b)
            tail = (tail shl 8) or b
            if (tail == 0x0D0A0D0A) break
        }
        head.toString(Charsets.US_ASCII.name()).substringBefore("\r\n").substringBefore('\n')
    }.getOrNull()?.takeIf { it.isNotBlank() }
}

/**
 * Listens on `localhost:`[port] for the sign-in page's answer, once: the first `GET /callback` with [state] is
 * answered with [SignInCallback.redirect], handed to [onAnswer], and ends it. Anything else gets a 404 while it goes on
 * listening, until [stop] or [timeoutMs].
 */
class SignInCallbackServer(
    val port: Int,
    val state: String,
    private val onAnswer: (String) -> Unit,
    private val timeoutMs: Long = 10 * 60_000L,
) {
    @Volatile private var sockets: List<ServerSocket> = emptyList()
    private var answered = false

    val isListening: Boolean get() = sockets.any { !it.isClosed }

    /** False when the port can't be taken on 127.0.0.1. */
    fun start(): Boolean {
        if (isListening) return true
        val v4 = bind(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))) ?: return false
        val v6 = runCatching { InetAddress.getByName("::1") }.getOrNull()?.let(::bind)
        sockets = listOfNotNull(v4, v6)
        val until = System.currentTimeMillis() + timeoutMs
        for (s in sockets) thread(name = "mindwheel-signin", isDaemon = true) { serve(s, until) }
        return true
    }

    fun stop() {
        sockets.forEach { runCatching { it.close() } }
    }

    private fun bind(address: InetAddress): ServerSocket? {
        val s = ServerSocket()
        return try {
            s.reuseAddress = true
            s.bind(InetSocketAddress(address, port), 8)
            s
        } catch (_: Exception) {
            runCatching { s.close() }
            null
        }
    }

    private fun serve(s: ServerSocket, until: Long) {
        while (!s.isClosed) {
            val left = until - System.currentTimeMillis()
            if (left <= 0) break
            s.soTimeout = left.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val c = try {
                s.accept()
            } catch (_: SocketTimeoutException) {
                break
            } catch (_: Exception) {
                break
            }
            thread(isDaemon = true) { handle(c) }
        }
        stop()
    }

    private fun handle(c: Socket) {
        c.use {
            c.soTimeout = 10_000
            val query = SignInCallback.readRequestLine(c)?.let { SignInCallback.query(it, state) }
            val out = c.getOutputStream()
            if (query == null) {
                runCatching { out.write(SignInCallback.notFound()); out.flush() }
                return
            }
            val first = synchronized(this) { (!answered).also { answered = true } }
            runCatching { out.write(SignInCallback.redirect()); out.flush() }
            if (!first) return
            stop()
            onAnswer(query)
        }
    }
}
