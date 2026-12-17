package dk.langkilde.mindwheel.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardConfigTest {
    @Test
    fun theDefaultIsAskNeedsYouWorkingRecentAndFactories() {
        val d = DashboardConfig.parse("")
        assertEquals(listOf(DashboardCard.ASK, DashboardCard.NEEDS_YOU, DashboardCard.WORKING, DashboardCard.RECENT, DashboardCard.FACTORIES), d.shown)
        assertEquals("", d.encode())
        assertTrue(d.isDefault)
    }

    @Test
    fun togglingAndMovingSurviveBeingStored() {
        val c = DashboardConfig.DEFAULT.toggled(DashboardCard.TODAY, true).moved(DashboardCard.TODAY, 0).toggled(DashboardCard.RECENT, false)
        assertEquals(listOf(DashboardCard.TODAY, DashboardCard.ASK, DashboardCard.NEEDS_YOU, DashboardCard.WORKING, DashboardCard.FACTORIES), c.shown)
        assertEquals(c, DashboardConfig.parse(c.encode()))
        assertTrue(c.encode().startsWith("today,ask,needsYou,working,-recent"))
    }

    @Test
    fun unknownCardsGoAndNewOnesComeLastAsTheyAreByDefault() {
        val c = DashboardConfig.parse("factories,gone,-ask,factories")
        assertEquals(DashboardCard.FACTORIES, c.cards[0].first)
        assertEquals(DashboardCard.ASK to false, c.cards[1])
        assertEquals(DashboardCard.entries.size, c.cards.size)
        assertEquals(listOf(DashboardCard.FACTORIES, DashboardCard.NEEDS_YOU, DashboardCard.WORKING, DashboardCard.RECENT), c.shown)
    }
}
