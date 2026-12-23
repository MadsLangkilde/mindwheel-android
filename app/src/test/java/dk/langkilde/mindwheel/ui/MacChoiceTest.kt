package dk.langkilde.mindwheel.ui

import dk.langkilde.mindwheel.remote.ConnectionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class MacChoiceTest {
    private val zone = ZoneId.of("Europe/Copenhagen")
    private fun at(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
    private val studio = MacOption("aa", "Studio", at("2026-12-17T09:00"))
    private val laptop = MacOption("bb", "MacBook", at("2026-12-16T20:15"))
    private val mini = MacOption("cc", "Mini", null)

    @Test fun oneMacWithOneInstanceIsNeverAskedAbout() {
        assertFalse(MacChoice.asksAtLaunch(listOf(studio), remember = false, last = "aa", lastUnreachable = true))
        assertFalse(MacChoice.asksAtLaunch(emptyList(), remember = false, last = null, lastUnreachable = false))
    }

    @Test fun severalAreAskedAboutUnlessTheChoiceIsRememberedAndAnswers() {
        val two = listOf(studio, laptop)
        assertTrue(MacChoice.asksAtLaunch(two, remember = false, last = "aa", lastUnreachable = false))
        assertFalse(MacChoice.asksAtLaunch(two, remember = true, last = "aa", lastUnreachable = false))
        assertTrue(MacChoice.asksAtLaunch(two, remember = true, last = "aa", lastUnreachable = true))
        assertTrue(MacChoice.asksAtLaunch(two, remember = true, last = "gone", lastUnreachable = false))
    }

    @Test fun oneMacWithSeveralInstancesCountsAsSeveralChoices() {
        val many = studio.copy(instances = KnownInstances("main", listOf(KnownInstance("main", "Main"), KnownInstance("test", "Test"))))
        assertEquals(2, MacChoice.choices(listOf(many)))
        assertTrue(MacChoice.asksAtLaunch(listOf(many), remember = false, last = "aa", lastUnreachable = false))
        val one = studio.copy(instances = KnownInstances("main", listOf(KnownInstance("main", "Main"))))
        assertEquals(1, MacChoice.choices(listOf(one)))
    }

    @Test fun theLastUsedIsPreselectedAndListedFirst() {
        val all = listOf(mini, laptop, studio)
        assertEquals("bb", MacChoice.preselected(all, "bb"))
        assertEquals("aa", MacChoice.preselected(all, "gone"))
        assertEquals(listOf("Studio", "MacBook", "Mini"), MacChoice.ordered(all).map { it.name })
    }

    @Test fun lastUsedSaysWhenInPlainWords() {
        val now = at("2026-12-17T12:00")
        assertEquals("Last used today 09:00", MacChoice.lastUsedText(studio.lastUsed, now, zone))
        assertEquals("Last used yesterday 20:15", MacChoice.lastUsedText(laptop.lastUsed, now, zone))
        assertEquals("Last used 2 Dec", MacChoice.lastUsedText(at("2026-12-02T10:00"), now, zone))
        assertEquals("Last used 2 Dec 2025", MacChoice.lastUsedText(at("2025-12-02T10:00"), now, zone))
        assertEquals("Not used yet", MacChoice.lastUsedText(null, now, zone))
    }

    @Test fun theRememberedMacIsUnreachableOnlyUntilItHasConnected() {
        val closed = ConnectionState.MacClosed("Studio", canStart = true, declined = false)
        assertTrue(MacChoice.unreachable(closed, everConnected = false))
        assertFalse(MacChoice.unreachable(closed, everConnected = true))
        assertFalse(MacChoice.unreachable(ConnectionState.Connecting("Studio", null, 0, false), everConnected = false))
    }

    @Test fun knownInstancesRoundTrip() {
        val k = KnownInstances("test", listOf(KnownInstance("main", "Main"), KnownInstance("test", "Test")))
        assertEquals(k, KnownInstances.parse(k.encode()))
        assertEquals(null, KnownInstances.parse("not json"))
        val options = MacChoice.options(emptyList(), emptyMap(), emptyMap())
        assertTrue(options.isEmpty())
    }

    @Test fun aMindWheelSaysWhoseItIsAndOnWhichComputer() {
        assertEquals("Anna's · on Studio", MacChoice.whoLine("Build server", "Anna Berg", "Studio"))
        assertEquals("on Studio", MacChoice.whoLine("Anna's MindWheel", "Anna", "Studio"))
        assertEquals(null, MacChoice.whoLine("Studio", null, "Studio"))
        assertEquals("Mads'", MacChoice.whoLine("Studio", "Mads", "Studio"))
        assertEquals("Mads'", MacChoice.possessive("Mads Langkilde"))
        assertEquals("Anna's", MacChoice.possessive("Anna"))
        val mac = dk.langkilde.mindwheel.store.StoredPairing("Studio", listOf("h"), 7878, "aa".repeat(32), "t", title = "Build server", owner = "Anna")
        val o = MacChoice.options(listOf(mac), emptyMap(), emptyMap()).single()
        assertEquals("Build server", o.name)
        assertEquals("Anna's · on Studio", o.whoLine)
    }
}
