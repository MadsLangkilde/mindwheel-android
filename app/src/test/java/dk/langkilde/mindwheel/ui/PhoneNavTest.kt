package dk.langkilde.mindwheel.ui

import dk.langkilde.mindwheel.remote.OutsideSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneNavTest {
    private fun s(id: String, space: String = "plan", updated: Double, needs: Boolean = false, archived: Boolean = false, role: String = "solo") =
        SessionInfo(id, id, space, role, if (needs) "waiting" else "idle", false, updated, 0, archived = archived, needsYouFlag = needs)

    private val planSections = listOf(
        NavSection("home", "Home"), NavSection("today", "Today"), NavSection("reminders", "Reminders"),
        NavSection("sessions", "Sessions", needsYou = 2), NavSection("inbox", "Inbox"), NavSection("decisions", "Decisions"),
        NavSection("meetings", "Meetings"), NavSection("facts", "Facts"), NavSection("followups", "Follow-ups"),
        NavSection("pullRequests", "Pull requests"), NavSection("project", "Project"),
    )
    private val buildSections = AppStructure(listOf(ModeStructure(Mode.BUILD, "Build", listOf(
        NavSection("overview", "Overview", needsYou = 1), NavSection("factories", "Software Factories", needsYou = 3),
        NavSection("testing", "Testing"), NavSection("strategies", "Strategies"),
        NavSection("scope:a", "A", group = "Sessions", needsYou = 1), NavSection("scope:b", "B", group = "Sessions", needsYou = 2),
    )))).forPhone().sections(Mode.BUILD)

    private fun tabs(mode: Mode, sections: List<NavSection>, picks: List<String> = PhoneNav.DEFAULT_TABS.getValue(mode)) =
        PhoneNav.tabs(mode, PhoneNav.places(mode, sections), picks)

    @Test fun eachModeHasHomeThreeTabsAndMoreByDefault() {
        val plan = planSections + NavSection("backlog", "Backlog")
        assertEquals(listOf("home", "backlog", "knowledge", "meetings", "more"), tabs(Mode.PLAN, plan).ids)
        assertEquals(listOf("home", "factories", "work", "test", "more"), tabs(Mode.BUILD, buildSections).ids)
        assertEquals(Screen.Home("build"), tabs(Mode.BUILD, buildSections).tabs.first().screen)
        assertEquals(Screen.Test, tabs(Mode.BUILD, buildSections).tabs[3].screen)
        assertEquals(Screen.Backlog, tabs(Mode.PLAN, plan).tabs[1].screen)
        assertTrue(tabs(Mode.BUILD, buildSections).ids.all { it in PhoneNav.TAB_IDS })
    }

    @Test fun sessionsAreNeverATabButTheirMenuCarriesWhatWaits() {
        val plan = planSections + NavSection("backlog", "Backlog")
        assertFalse("sessions" in tabs(Mode.PLAN, plan, listOf("sessions", "today", "voice")).ids)
        assertFalse(PhoneNav.places(Mode.BUILD, buildSections).any { it.id == "sessions" })
        assertFalse(PhoneNav.more(Mode.PLAN, PhoneNav.places(Mode.PLAN, plan), tabs(Mode.PLAN, plan), plan).modePlaces.any { it.place.id == "sessions" })
        assertEquals(2, PhoneNav.sessionsBadge(Mode.PLAN, planSections))
        assertEquals(3, PhoneNav.sessionsBadge(Mode.BUILD, buildSections))
    }

    @Test fun theUsersPicksAreTheTabsInTheirOrderAndGoneOnesTakeTheDefaults() {
        assertEquals(listOf("home", "today", "voice", "knowledge", "more"), tabs(Mode.PLAN, planSections, listOf("today", "sessions", "voice")).ids)
        assertEquals(listOf("home", "knowledge", "more"), tabs(Mode.PLAN, planSections, listOf("gone")).ids)
        assertEquals(listOf("home", "test", "more"), tabs(Mode.BUILD, buildSections, listOf("test", "test")).ids)
        assertEquals(listOf("home", "more"), tabs(Mode.PLAN, planSections, listOf("home", "more")).ids)
    }

    @Test fun anyNumberOfTabsFromNoneToWhatFits() {
        assertEquals(listOf("home", "more"), tabs(Mode.BUILD, buildSections, emptyList()).ids)
        assertEquals(listOf("home", "work", "more"), tabs(Mode.BUILD, buildSections, listOf("work")).ids)
        val five = listOf("today", "knowledge", "meetings", "voice", "reminders")
        assertEquals(listOf("home") + five + "more", tabs(Mode.PLAN, planSections, five).ids)
        assertEquals(listOf("home", "today", "knowledge", "meetings", "more"),
            PhoneNav.tabs(Mode.PLAN, PhoneNav.places(Mode.PLAN, planSections), five, slots = 3).ids)
        assertEquals(listOf("home", "more"), PhoneNav.tabs(Mode.PLAN, PhoneNav.places(Mode.PLAN, planSections), five, slots = 0).ids)
        val more = PhoneNav.more(Mode.PLAN, PhoneNav.places(Mode.PLAN, planSections),
            PhoneNav.tabs(Mode.PLAN, PhoneNav.places(Mode.PLAN, planSections), five, slots = 3), planSections)
        assertTrue(more.modePlaces.any { it.place.id == "reminders" })
    }

    @Test fun whatFitsDependsOnTheWindowsWidth() {
        assertEquals(3, PhoneNav.freeSlots(350f))
        assertEquals(4, PhoneNav.freeSlots(411f))
        assertTrue(PhoneNav.freeSlots(300f) in 0..3)
        assertEquals(0, PhoneNav.freeSlots(100f))
        assertEquals(PhoneNav.MOST_FREE, PhoneNav.freeSlots(700f))
        assertTrue(PhoneNav.freeSlots(599f) <= PhoneNav.MOST_FREE)
    }

    @Test fun placesAreThePhonesOwnThenTheMacsSectionsTheyDontHold() {
        val plan = PhoneNav.places(Mode.PLAN, planSections).map { it.id }
        assertEquals(listOf("knowledge", "meetings", "voice", "today", "reminders", "pullRequests"), plan)
        val build = PhoneNav.places(Mode.BUILD, buildSections).map { it.id }
        assertEquals(listOf("factories", "work", "test", "voice", "strategies"), build)
    }

    @Test fun whatIsntATabIsListedInMoreInTheMacsOrderThenTheSharedPlaces() {
        val places = PhoneNav.places(Mode.PLAN, planSections)
        val t = PhoneNav.tabs(Mode.PLAN, places, listOf("voice", "today", "meetings"))
        val more = PhoneNav.more(Mode.PLAN, places, t, planSections)
        assertEquals(listOf("reminders", "knowledge", "pullRequests"), more.modePlaces.map { it.place.id })
        assertEquals("ask", more.shared.first().place.id)
        assertFalse(more.shared.any { it.place.id == "voice" })
        val withoutVoice = PhoneNav.tabs(Mode.PLAN, places, listOf("today", "knowledge", "meetings"))
        assertTrue(PhoneNav.more(Mode.PLAN, places, withoutVoice, planSections).shared.any { it.place.id == "voice" })
        assertFalse(PhoneNav.more(Mode.PLAN, places, t, planSections, instances = false).shared.any { it.place.id == "instances" })
        val buildPlaces = PhoneNav.places(Mode.BUILD, buildSections)
        val buildMore = PhoneNav.more(Mode.BUILD, buildPlaces, PhoneNav.tabs(Mode.BUILD, buildPlaces, PhoneNav.DEFAULT_TABS.getValue(Mode.BUILD)), buildSections)
        assertEquals(listOf("strategies"), buildMore.modePlaces.map { it.place.id })
    }

    @Test fun badgesCountOnlyWhatWaitsForYouAndGoOnTheTabThatHoldsIt() {
        val badges = planSections.associate { it.id to PhoneNav.badge(it, Mode.PLAN, inbox = 6) }
        assertEquals(2, badges["sessions"])
        assertEquals(6, badges["inbox"])
        assertEquals(0, badges["today"])
        assertEquals(0, PhoneNav.badge(planSections.first { it.id == "inbox" }, Mode.PLAN, inbox = null))

        val places = PhoneNav.places(Mode.PLAN, planSections).associateBy { it.id }
        assertEquals(6 + 3, PhoneNav.placeBadge(places.getValue("knowledge"), Mode.PLAN, planSections, inbox = 6, factsToApprove = 3))
        assertEquals(0, PhoneNav.placeBadge(places.getValue("today"), Mode.PLAN, planSections, inbox = 6))

        val build = PhoneNav.places(Mode.BUILD, buildSections).associateBy { it.id }
        assertEquals(3, PhoneNav.placeBadge(build.getValue("factories"), Mode.BUILD, buildSections))
        assertEquals(1, PhoneNav.placeBadge(build.getValue("work"), Mode.BUILD, buildSections))
        assertEquals(0, PhoneNav.placeBadge(build.getValue("test"), Mode.BUILD, buildSections))
        assertEquals(0, PhoneNav.badge(NavSection("overview", "Overview", needsYou = 1), Mode.PLAN))
    }

    @Test fun theOtherModesSegmentCountsEverythingThatWaitsThere() {
        assertEquals(7, PhoneNav.modeBadge(Mode.BUILD, buildSections))
        assertEquals(2 + 6 + 3, PhoneNav.modeBadge(Mode.PLAN, planSections, inbox = 6, factsToApprove = 3))
        assertEquals(7, PhoneNav.modeBadge(Mode.BUILD, buildSections, factsToApprove = 3))
        val places = PhoneNav.places(Mode.BUILD, buildSections)
        val t = PhoneNav.tabs(Mode.BUILD, places, PhoneNav.DEFAULT_TABS.getValue(Mode.BUILD))
        val onTabs = t.tabs.filter { it.id != PhoneNav.MORE }.sumOf { PhoneNav.placeBadge(it, Mode.BUILD, buildSections) }
        val menu = PhoneNav.sessionsBadge(Mode.BUILD, buildSections)
        assertEquals(PhoneNav.modeBadge(Mode.BUILD, buildSections), onTabs + menu + PhoneNav.more(Mode.BUILD, places, t, buildSections).badge)
    }

    @Test fun badgeTextStopsAt99() {
        assertEquals("1", PhoneNav.badgeText(1))
        assertEquals("99+", PhoneNav.badgeText(100))
    }

    @Test fun theGlanceIsNeedsYouThenWorkingThenRecentForTheMode() {
        val all = listOf(
            s("r1", updated = 50.0), s("w", updated = 10.0).copy(busy = true), s("n", updated = 1.0, needs = true),
            s("r2", updated = 40.0), s("r3", updated = 30.0), s("r4", updated = 20.0), s("gone", updated = 60.0, archived = true),
            s("b1", space = "build", updated = 70.0), s("bq", space = "build", updated = 80.0).copy(ask = true),
            s("ov", space = "build", updated = 90.0, role = "overseer"),
        )
        val g = PhoneNav.glance(all, Mode.PLAN)
        assertEquals(listOf("n"), g.needsYou.map { it.id })
        assertEquals(listOf("w"), g.working.map { it.id })
        assertEquals(listOf("r1", "r2", "r3"), g.recent.map { it.id })
        assertEquals(listOf("b1"), PhoneNav.glance(all, Mode.BUILD).recent.map { it.id })
    }

    @Test fun aNotificationLandsInTheRightModeAndTabThenMore() {
        val t = mapOf(Mode.PLAN to tabs(Mode.PLAN, planSections + NavSection("backlog", "Backlog")), Mode.BUILD to tabs(Mode.BUILD, buildSections))
        fun dest(s: Screen, current: Mode = Mode.PLAN) = PhoneNav.destination(s, current) { t.getValue(it) }
        assertEquals(Mode.BUILD to Screen.Factories, dest(Screen.FactoryBoard("f", "F")))
        assertEquals(Mode.BUILD to Screen.Test, dest(Screen.Test))
        assertEquals(Mode.PLAN to Screen.Meetings, dest(Screen.LiveMeeting, Mode.BUILD))
        assertEquals(Mode.BUILD to Screen.Home("build"), dest(Screen.SessionChat("s", "S"), Mode.BUILD))
        assertEquals(Mode.PLAN to Screen.More, dest(Screen.Voice))
        assertEquals(Mode.PLAN to Screen.More, dest(Screen.OtherMindWheels("mindwheel://x")))
        val withVoice = mapOf(Mode.PLAN to tabs(Mode.PLAN, planSections, listOf("voice")), Mode.BUILD to tabs(Mode.BUILD, buildSections))
        assertEquals(Mode.PLAN to Screen.Voice, PhoneNav.destination(Screen.Voice, Mode.PLAN) { withVoice.getValue(it) })
    }

    @Test fun tabChoicesSurviveBeingStored() {
        val c = TabChoice().with(Mode.PLAN, listOf("today", "sessions", "voice"))
        assertEquals("plan=today,sessions,voice", c.encode())
        assertEquals(c, TabChoice.parse(c.encode()))
        assertEquals(PhoneNav.DEFAULT_TABS.getValue(Mode.BUILD), c.of(Mode.BUILD))
        assertEquals("", c.with(Mode.PLAN, PhoneNav.DEFAULT_TABS.getValue(Mode.PLAN)).encode())
        assertEquals(listOf("a"), TabChoice.parse("plan=home,a,more;nonsense;build").of(Mode.PLAN))
        assertEquals(TabChoice(), TabChoice.parse(null))
    }

    @Test fun noTabsAndManyTabsAreKeptAsChosen() {
        val none = TabChoice().with(Mode.BUILD, emptyList())
        assertEquals("build=", none.encode())
        assertEquals(emptyList<String>(), TabChoice.parse(none.encode()).of(Mode.BUILD))
        assertEquals(PhoneNav.DEFAULT_TABS.getValue(Mode.PLAN), TabChoice.parse(none.encode()).of(Mode.PLAN))
        val many = TabChoice().with(Mode.PLAN, listOf("a", "b", "c", "d", "e", "home", "a"))
        assertEquals(listOf("a", "b", "c", "d", "e"), TabChoice.parse(many.encode()).of(Mode.PLAN))
        assertEquals(PhoneNav.MOST_FREE, TabChoice().with(Mode.PLAN, (1..10).map { "p$it" }).of(Mode.PLAN).size)
        assertEquals(TabChoice(), none.reset(Mode.BUILD))
    }

    @Test fun sessionSourcesSplitQuestionsInPlanAndOriginsInBuild() {
        val q = s("q", updated = 1.0).copy(kind = "questions")
        val a = s("a", updated = 2.0).copy(kind = "assistant")
        assertEquals(listOf("questions" to "Questions"), SessionSources.of(Mode.PLAN, listOf(q, a), emptyList()))
        assertEquals(listOf(q), SessionSources.sessions(listOf(q, a), Mode.PLAN, "questions"))
        val term = OutsideSession("t", "T", "terminal", "Terminal", null, "/", 1.0, false, false)
        val desk = OutsideSession("d", "D", "desktop", "Claude desktop", null, "/", 1.0, false, false)
        assertEquals(listOf("mindwheel", "terminal", "desktop"), SessionSources.of(Mode.BUILD, emptyList(), listOf(term, desk)).map { it.first })
        assertEquals(listOf(term), SessionSources.outside(listOf(term, desk), "terminal"))
        assertEquals(emptyList<SessionInfo>(), SessionSources.sessions(listOf(a), Mode.BUILD, "terminal"))
        assertEquals(emptyList<OutsideSession>(), SessionSources.outside(listOf(term), "mindwheel"))
    }
}
