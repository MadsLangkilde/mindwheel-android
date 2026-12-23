package dk.langkilde.mindwheel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveTranscriptTest {
    @Test
    fun playbackFollowsWhatWasQueuedOneAfterAnother() {
        var now = 1_000L
        val p = PlaybackClock { now }
        assertEquals(0, p.playedMs())
        p.queued(48_000)
        now += 400
        p.queued(48_000)
        assertEquals(2_000, p.queuedMs)
        assertEquals(400, p.playedMs())
        assertTrue(p.playing())
        now += 2_000
        assertEquals(2_000, p.playedMs())
        assertFalse(p.playing())
        // A gap: what comes later starts when it comes.
        now += 5_000
        p.queued(4_800)
        now += 50
        assertEquals(2_050, p.playedMs())
        p.cleared()
        assertEquals(p.queuedMs, p.playedMs())
        assertFalse(p.playing())
    }

    @Test
    fun aReplyAppearsAsFarAsItsAudioHasPlayedWholeWordsAtATime() {
        val text = "I found the bug in the login flow"
        assertEquals("", SpokenReveal.visible(text, 0, 1_000))
        assertEquals("I found the bug in", SpokenReveal.visible(text, 500, 1_000))
        assertEquals(text, SpokenReveal.visible(text, 1_000, 1_000))
        assertEquals("still coming: never past what was heard", "I found the bug in", SpokenReveal.visible(text, 600, 1_200, done = false))
        assertEquals(text, SpokenReveal.visible(text, 0, 0, done = true))
        assertEquals("I", SpokenReveal.toWordEnd(text, 1))
        assertEquals("I found", SpokenReveal.toWordEnd(text, 3))
        assertEquals("I found", SpokenReveal.byTime(text, 0, 14.5, rangeEnd = 7))
        assertEquals("I found the", SpokenReveal.byTime(text, 700, 14.5))
    }

    @Test
    fun theTranscriptShowsOnlyWhatWasSaidOutLoud() {
        val bubbles = listOf(
            Bubble("user", "fix the login bug", at = 1),
            Bubble("status", "Connected", at = 2),
            Bubble("assistant", "Let me look into that.", at = 3),
            Bubble("error", "Something failed", at = 4),
            Bubble("assistant", "I found it", final = false, at = 5),
        )
        val lines = LiveTranscript.of(bubbles, partial = "and add a", heard = { if (it.at == 5L) "I found" else it.text })
        assertEquals(listOf("fix the login bug", "Let me look into that.", "I found", "and add a"), lines.map { it.text })
        assertEquals(listOf(true, false, false, true), lines.map { it.user })
        assertTrue(lines.last().live)
        val nothingHeardYet = LiveTranscript.of(listOf(Bubble("assistant", "Hello", final = false, at = 1)), "", heard = { "" })
        assertTrue(nothingHeardYet.isEmpty())
    }

    @Test
    fun thePhonesOwnLinesJoinWhileTheSameSideTalks() {
        var lines = LiveTranscript.add(emptyList(), user = true, "fix the bug", 1)
        lines = LiveTranscript.add(lines, user = false, "Okay, one moment.", 2)
        lines = LiveTranscript.add(lines, user = false, "Found it.", 3)
        lines = LiveTranscript.add(lines, user = false, "  ", 4)
        assertEquals(listOf("fix the bug", "Okay, one moment. Found it."), lines.map { it.text })
        repeat(20) { lines = LiveTranscript.add(lines, user = it % 2 == 0, "line $it", 10L + it) }
        assertEquals(LiveTranscript.KEEP, lines.size)
    }

    @Test
    fun theOverlayRevealsTheSentenceThePhoneSays() {
        val ui = LiveUi(active = true, phase = LivePhase.SPEAKING, ready = true, speaking = "I found the bug.", speakingSince = 1_000,
            lines = listOf(LiveLine(true, "find the bug", key = 1)))
        val o = LiveOverlay.of(ui, VoiceConfig.ON_PHONE, now = 1_000 + 500)
        assertEquals(LiveOverlay.State.SPEAKING, o.state)
        assertEquals(listOf("find the bug", "I found"), o.lines.map { it.text })
        assertEquals("Talk any time to interrupt.", o.hint)
        val ranged = LiveOverlay.of(ui.copy(spokenTo = 11), VoiceConfig.ON_PHONE, now = 1_000)
        assertEquals("I found the", ranged.lines.last().text)
        val talking = LiveOverlay.of(ui.copy(phase = LivePhase.LISTENING, partial = "and add"), VoiceConfig.ON_PHONE)
        assertEquals("and add", talking.lines.last().text)
        assertTrue(talking.lines.last().user)
    }

    @Test
    fun theOverlayListensWhileTheVoiceApiHearsTheUser() {
        val o = LiveOverlay.of(VoiceUi(active = true, phase = "Speaking", userSpeaking = true))
        assertEquals(LiveOverlay.State.LISTENING, o.state)
        assertEquals("I'm listening.", o.hint)
        val playing = LiveOverlay.of(VoiceUi(active = true, phase = "Listening"), playing = true)
        assertEquals(LiveOverlay.State.SPEAKING, playing.state)
    }

    @Test
    fun whatThePhoneSaysWhileItWorksIsInTheFirstPerson() {
        for (phrases in Acknowledgements.WAITING.values) for (p in phrases) {
            assertFalse(p, p.contains("it's done") || p.contains("når den er"))
        }
    }
}
