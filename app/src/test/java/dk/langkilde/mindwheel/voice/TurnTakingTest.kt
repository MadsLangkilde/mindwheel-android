package dk.langkilde.mindwheel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class TurnTakingTest {
    @Test fun theTurnEndsAPauseAfterTheLastWords() {
        var t = 0L
        val timer = TurnTimer({ 2_500L }, { t })
        assertEquals(2_500L, timer.remaining())
        timer.words()
        t = 1_240L
        assertEquals("the recogniser's own wait counts", 1_300L, timer.remaining())
        t = 9_000L
        assertEquals(TurnTimer.MIN_MS, timer.remaining())
        timer.words()
        assertEquals(2_500L, timer.remaining())
    }

    @Test fun aLongerPauseIsWaitedFor() {
        var t = 0L
        val fx = object : LiveEffects {
            var timer: Long? = null
            val sent = mutableListOf<String>()
            override fun startListening() = Unit
            override fun stopListening() = Unit
            override fun speak(text: String, utteranceId: String) = Unit
            override fun stopSpeaking() = Unit
            override fun startBargeInWatch(strict: Boolean) = Unit
            override fun stopBargeInWatch() = Unit
            override fun send(text: String) { sent += text }
            override fun stopSession() = Unit
            override fun startSendTimer(ms: Long) { timer = ms }
            override fun cancelSendTimer() { timer = null }
            override fun startConfirmTimer(ms: Long) = Unit
            override fun cancelConfirmTimer() = Unit
            override fun note(text: String) = Unit
        }
        val m = LiveChatMachine(fx, pauseMs = { 4_000L }, now = { t })
        m.start()
        m.partial("so I want")
        t = 1_500L
        m.heard("so I want")
        assertEquals(2_500L, fx.timer)
        assertEquals(4_000L, m.turnEndsAt)
        assertEquals(0L, m.lastWordsAt)
        m.pauseOver()
        assertEquals(listOf("so I want"), fx.sent)
    }

    @Test fun oneLanguageIsPickedNeverGuessed() {
        val danish = listOf(Locale.forLanguageTag("da"), Locale.ENGLISH)
        assertEquals("da-DK", VoiceLocale.pick("auto", "auto", danish).toLanguageTag())
        assertEquals("the Mac's own language wins", "en-US", VoiceLocale.pick("en-US", "da-DK", danish).toLanguageTag())
        assertEquals("then the phone's choice", "de-DE", VoiceLocale.pick("auto", "de-DE", danish).toLanguageTag())
        assertEquals("one the recogniser has", "en-GB",
            VoiceLocale.pick(null, null, listOf(Locale.forLanguageTag("xx"), Locale.UK), supported = setOf("en-GB")).toLanguageTag())
        assertEquals(listOf("da-DK", "en-US"), VoiceLocale.candidates("auto", "auto", danish).map { it.toLanguageTag() })
        assertEquals("da-DK", VoiceLocale.withRegion(Locale.forLanguageTag("da")).toLanguageTag())
        assertEquals("Dansk", VoiceLocale.title("da-DK"))
    }

    @Test fun thePhonesOwnVoiceComingBackIsNotTheUser() {
        assertTrue(EchoFilter.isEcho("with two sentences", listOf("With two sentences.")))
        assertFalse(EchoFilter.isEcho("wait use the other branch", listOf("With two sentences.")))
        assertTrue(EchoFilter.isEcho("", listOf("Anything.")))
        assertFalse(EchoFilter.isEcho("stop", emptyList()))
    }
}
