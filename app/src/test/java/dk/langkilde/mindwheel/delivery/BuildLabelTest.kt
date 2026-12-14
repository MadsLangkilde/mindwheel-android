package dk.langkilde.mindwheel.delivery

import dk.langkilde.mindwheel.remote.jsonOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class BuildLabelTest {
    private val zone = ZoneId.of("Europe/Copenhagen")
    private fun seconds(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().epochSecond.toDouble()
    private val now = LocalDateTime.parse("2026-12-01T16:00:00").atZone(zone).toInstant()
    private fun label(number: Int?, created: String?) = BuildLabel.of(number, created?.let(::seconds), now, zone)

    @Test fun aBuildIsNamedByItsNumberAndWhenItWasMade() {
        assertEquals("Build 12 · today 14:32", label(12, "2026-12-01T14:32:00"))
        assertEquals("Build 11 · 30 Nov 09:05", label(11, "2026-11-30T09:05:00"))
        assertEquals("Build 3 · 1 Dec 2025 14:32", label(3, "2025-12-01T14:32:00"))
        assertEquals("today 14:32", label(null, "2026-12-01T14:32:00"))
        assertEquals("Build 4", label(4, null))
        assertNull(label(null, null))
    }

    @Test fun theNumberComesFromTheMacAndStaysWhenTheEventLeavesItOut() {
        val d = Delivery.parse(jsonOf("id" to "d1", "kind" to "apk", "target" to "android", "title" to "App", "number" to 7, "created" to 1.0))!!
        assertEquals(7, d.number)
        assertNull(Delivery.parse(jsonOf("id" to "d2", "kind" to "apk"))!!.number)
    }

    @Test fun anApkShowsItsVersionNameAndCode() {
        val d = Delivery.parse(jsonOf("id" to "d1", "kind" to "apk", "title" to "App", "versionName" to "1.4.0", "versionCode" to "52"))!!
        assertEquals("Version 1.4.0 · code 52", d.versionLabel)
        assertEquals("code 52", BuildLabel.version(null, "52"))
        assertNull(Delivery.parse(jsonOf("id" to "d2", "kind" to "apk"))!!.versionLabel)
        assertNull(Delivery.parse(jsonOf("id" to "d3", "kind" to "preview", "versionName" to "1.0", "versionCode" to "1"))!!.versionLabel)
    }
}
