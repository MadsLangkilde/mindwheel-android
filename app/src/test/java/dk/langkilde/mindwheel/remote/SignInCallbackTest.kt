package dk.langkilde.mindwheel.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class SignInCallbackTest {
    private val page = "https://claude.com/cai/oauth/authorize?code=true&client_id=client&response_type=code" +
        "&redirect_uri=http%3A%2F%2Flocalhost%3A57330%2Fcallback&scope=user%3Ainference&code_challenge=ch&state=st4te"

    @Test fun readsTheOneTapSignInFromTheMac() {
        val s = ClaudeSignIn.parse(
            parseJsonObject("""{"needed": true, "phase": "waitingForCode", "url": "https://claude.ai/oauth/authorize?abc", "browserUrl": "$page", "callbackPort": 57330}""")!!,
        )
        assertEquals(page, s.browserUrl)
        assertEquals(57330, s.callbackPort)
        assertEquals("st4te", s.state)
        assertTrue(s.oneTap)
        val older = ClaudeSignIn.parse(parseJsonObject("""{"needed": true, "phase": "waitingForCode", "url": "https://claude.ai/oauth/authorize?abc"}""")!!)
        assertFalse(older.oneTap)
        assertFalse(ClaudeSignIn.parse(parseJsonObject("""{"phase": "waitingForCode", "browserUrl": "$page", "callbackPort": 0}""")!!).oneTap)
        assertNull(ClaudeSignIn.parse(parseJsonObject("""{"browserUrl": "http://localhost/x", "callbackPort": 1}""")!!).browserUrl)
    }

    @Test fun takesOnlyThisSignInsAnswer() {
        assertEquals("code=abc&state=st4te", SignInCallback.query("GET /callback?code=abc&state=st4te HTTP/1.1", "st4te"))
        assertEquals("error=access_denied&state=st4te", SignInCallback.query("GET /callback?error=access_denied&state=st4te HTTP/1.1", "st4te"))
        assertEquals("code=a%2Bb&state=st4te", SignInCallback.query("GET /callback?code=a%2Bb&state=st4te#x HTTP/1.1", "st4te"))
        assertNull(SignInCallback.query("GET /callback?code=abc&state=other HTTP/1.1", "st4te"))
        assertNull(SignInCallback.query("GET /callback?state=st4te HTTP/1.1", "st4te"))
        assertNull(SignInCallback.query("GET /favicon.ico HTTP/1.1", "st4te"))
        assertNull(SignInCallback.query("POST /callback?code=abc&state=st4te HTTP/1.1", "st4te"))
        assertNull(SignInCallback.query("GET /callback HTTP/1.1", "st4te"))
        assertNull(SignInCallback.query("", "st4te"))
        assertEquals("a b", SignInCallback.param("x=1&state=a%20b", "state"))
    }

    @Test fun sendsTheTabBackToTheApp() {
        val answer = String(SignInCallback.redirect(), Charsets.UTF_8)
        assertTrue(answer.startsWith("HTTP/1.1 302 Found\r\n"))
        assertTrue(answer.contains("\r\nLocation: mindwheel://signin\r\n"))
        val body = answer.substringAfter("\r\n\r\n")
        assertTrue(answer.contains("Content-Length: ${body.toByteArray(Charsets.UTF_8).size}\r\n"))
    }

    private fun freePort(): Int = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }

    private fun get(port: Int, target: String): String = Socket(InetAddress.getLoopbackAddress(), port).use { s ->
        s.soTimeout = 5_000
        s.getOutputStream().write("GET $target HTTP/1.1\r\nHost: localhost:$port\r\nAccept: text/html\r\n\r\n".toByteArray())
        s.getOutputStream().flush()
        s.getInputStream().readBytes().toString(Charsets.UTF_8)
    }

    @Test fun listensOnceForTheAnswerAndStops() {
        val port = freePort()
        val heard = AtomicReference<String>()
        val latch = CountDownLatch(1)
        val server = SignInCallbackServer(port, "st4te", onAnswer = { heard.set(it); latch.countDown() })
        assertTrue(server.start())
        try {
            assertTrue(get(port, "/favicon.ico").startsWith("HTTP/1.1 404"))
            assertTrue(get(port, "/callback?code=abc&state=old").startsWith("HTTP/1.1 404"))
            assertTrue(server.isListening)
            val answer = get(port, "/callback?code=abc&state=st4te")
            assertTrue(answer.startsWith("HTTP/1.1 302"))
            assertTrue(answer.contains("Location: mindwheel://signin"))
            assertTrue(latch.await(5, TimeUnit.SECONDS))
            assertEquals("code=abc&state=st4te", heard.get())
            Thread.sleep(50)
            assertFalse(server.isListening)
            assertTrue(runCatching { get(port, "/callback?code=abc&state=st4te") }.exceptionOrNull() is ConnectException)
        } finally {
            server.stop()
        }
    }

    @Test fun aTakenPortLeavesTheCode() {
        ServerSocket(0, 1, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))).use { taken ->
            val server = SignInCallbackServer(taken.localPort, "st4te", onAnswer = {})
            assertFalse(server.start())
            assertFalse(server.isListening)
        }
    }

    @Test fun stopsListeningAfterAWhile() {
        val server = SignInCallbackServer(freePort(), "st4te", onAnswer = {}, timeoutMs = 100)
        assertTrue(server.start())
        Thread.sleep(400)
        assertFalse(server.isListening)
    }
}
