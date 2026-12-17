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
        assertEquals(listOf("home", "sessions", "knowledge", "meetings", "more"), tabs(Mode.PLAN, planSections).ids)
        assertEquals(listOf("home", "sessions", "factories", "work", "more"), tabs(Mode.BUILD, buildSections).ids)
        assertEquals(Screen.Home("build"), tabs(Mode.BUILD, buildSections).tabs.first().screen)
        assertEquals(Screen.Sessions("build"), tabs(Mode.BUILD, buildSections).tabs[1].screen)
        assertTrue(tabs(Mode.PLAN, planSections).ids.all { it in PhoneNav.TAB_IDS })
    }

    @Test fun theUsersPicksFillTheSlotsInTheirOrderAndGoneOnesTakeTheDefaults() {
        assertEquals(listOf("home", "today", "sessions", "voice", "more"), tabs(Mode.PLAN, planSections, listOf("today", "sessions", "voice")).ids)
        assertEquals(listOf("home", "sessions", "knowledge", "meetings", "more"), tabs(Mode.PLAN, planSections, listOf("gone")).ids)
        assertEquals(listOf("home", "test", "sessions", "factories", "more"), tabs(Mode.BUILD, buildSections, listOf("test", "test")).ids)
        assertEquals(listOf("home", "sessions", "knowledge", "meetings", "more"), tabs(Mode.PLAN, planSections, listOf("home", "more")).ids)
    }

    @Test fun placesAreThePhonesOwnThenTheMacsSectionsTheyDontHold() {
        val plan = PhoneNav.places(Mode.PLAN, planSections).map { it.id }
        assertEquals(listOf("sessions", "knowledge", "meetings", "voice", "today", "reminders", "pullRequests"), plan)
        val build = PhoneNav.places(Mode.BUILD, buildSections).map { it.id }
        assertEquals(listOf("sessions", "factories", "work", "test", "voice", "strategies"), build)
    }

    @Test fun whatIsntATabIsListedInMoreInTheMacsOrderThenTheSharedPlaces() {
        val places = PhoneNav.places(Mode.PLAN, planSections)
        val t = PhoneNav.tabs(Mode.PLAN, places, listOf("sessions", "today", "meetings"))
        val more = PhoneNav.more(Mode.PLAN, places, t, planSections)
        assertEquals(listOf("reminders", "knowledge", "pullRequests"), more.modePlaces.map { it.place.id })
        assertEquals("ask", more.shared.first().place.id)
        assertTrue(more.shared.any { it.place.id == "voice" })
        val withVoice = PhoneNav.tabs(Mode.PLAN, places, listOf("sessions", "voice", "meetings"))
        assertFalse(PhoneNav.more(Mode.PLAN, places, withVoice, planSections).shared.any { it.place.id == "voice" })
        assertFalse(PhoneNav.more(Mode.PLAN, places, t, planSections, instances = false).shared.any { it.place.id == "instances" })
        val buildPlaces = PhoneNav.places(Mode.BUILD, buildSections)
        val buildMore = PhoneNav.more(Mode.BUILD, buildPlaces, PhoneNav.tabs(Mode.BUILD, buildPlaces, PhoneNav.DEFAULT_TABS.getValue(Mode.BUILD)), buildSections)
        assertEquals(listOf("test", "strategies"), buildMore.modePlaces.map { it.place.id })
    }

    @Test fun badgesCountOnlyWhatWaitsForYouAndGoOnTheTabThatHoldsIt() {
        val badges = planSections.associate { it.id to PhoneNav.badge(it, Mode.PLAN, inbox = 6) }
        assertEquals(2, badges["sessions"])
        assertEquals(6, badges["inbox"])
        assertEquals(0, badges["today"])
        assertEquals(0, PhoneNav.badge(planSections.first { it.id == "inbox" }, Mode.PLAN, inbox = null))

        val places = PhoneNav.places(Mode.PLAN, planSections).associateBy { it.id }
        assertEquals(2, PhoneNav.placeBadge(places.getValue("sessions"), Mode.PLAN, planSections, inbox = 6))
        assertEquals(6 + 3, PhoneNav.placeBadge(places.getValue("knowledge"), Mode.PLAN, planSections, inbox = 6, factsToApprove = 3))
        assertEquals(0, PhoneNav.placeBadge(places.getValue("today"), Mode.PLAN, planSections, inbox = 6))

        val build = PhoneNav.places(Mode.BUILD, buildSections).associateBy { it.id }
        assertEquals(3, PhoneNav.placeBadge(build.getValue("sessions"), Mode.BUILD, buildSections))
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
        assertEquals(PhoneNav.modeBadge(Mode.BUILD, buildSections), onTabs + PhoneNav.more(Mode.BUILD, places, t, buildSections).badge)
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
        val t = mapOf(Mode.PLAN to tabs(Mode.PLAN, planSections), Mode.BUILD to tabs(Mode.BUILD, buildSections))
        fun dest(s: Screen, current: Mode = Mode.PLAN) = PhoneNav.destination(s, current) { t.getValue(it) }
        assertEquals(Mode.BUILD to Screen.Factories, dest(Screen.FactoryBoard("f", "F")))
        assertEquals(Mode.BUILD to Screen.Work, dest(Screen.Test))
        assertEquals(Mode.PLAN to Screen.Meetings, dest(Screen.LiveMeeting, Mode.BUILD))
        assertEquals(Mode.BUILD to Screen.Sessions("build"), dest(Screen.SessionChat("s", "S"), Mode.BUILD))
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
