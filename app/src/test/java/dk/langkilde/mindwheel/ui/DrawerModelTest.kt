package dk.langkilde.mindwheel.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class DrawerModelTest {
    private fun s(id: String, space: String = "plan", updated: Double, needs: Boolean = false, archived: Boolean = false, role: String = "solo") =
        SessionInfo(id, id, space, role, if (needs) "waiting" else "idle", false, updated, 0, archived = archived, needsYouFlag = needs)

    @Test fun destinationsAreTheMacsSectionsWithoutSessionsAndProjectThenMore() {
        val sections = listOf(NavSection("home", "Home"), NavSection("sessions", "Sessions"), NavSection("project", "Project"),
            NavSection("research", "Research", group = "Planning"))
        assertEquals(listOf("home", "research", "more"), DrawerModel.destinations(sections).map { it.id })
        assertEquals(Screen.More, DrawerModel.destinations(emptyList()).last().screen(Mode.PLAN))
        val build = AppStructure.default().forPhone().sections(Mode.BUILD)
        assertEquals(listOf("overview", "factories", "testing", "more"), DrawerModel.destinations(build).map { it.id })
    }

    @Test fun meetingNotesFollowMeetingsOnlyWhenTheMacHasThem() {
        val sections = listOf(NavSection("home", "Home"), NavSection("meetings", "Meetings", group = "Planning"), NavSection("ideas", "Ideas", group = "Planning"))
        assertEquals(listOf("home", "meetings", "ideas", "more"), DrawerModel.destinations(sections).map { it.id })
        val withNotes = DrawerModel.destinations(sections, meetingNotes = true)
        assertEquals(listOf("home", "meetings", "meetingNotes", "ideas", "more"), withNotes.map { it.id })
        assertEquals("Planning", withNotes[2].group)
        assertEquals(Screen.MeetingNotes, withNotes[2].screen(Mode.PLAN))
        assertEquals(listOf("home", "more"), DrawerModel.destinations(listOf(NavSection("home", "Home")), meetingNotes = true).map { it.id })
        val listed = sections + NavSection("meetingNotes", "Notes")
        assertEquals(1, DrawerModel.destinations(listed, meetingNotes = true).count { it.id == "meetingNotes" })
    }

    @Test fun sessionsOfTheModeNeedingYouFirstThenTheMostRecent() {
        val all = listOf(
            s("p1", updated = 10.0), s("p2", updated = 30.0), s("old-needs", updated = 1.0, needs = true),
            s("arch", updated = 50.0, archived = true), s("b1", space = "build", updated = 40.0),
            s("b2", space = "build", updated = 5.0, needs = true), s("ov", space = "build", updated = 60.0, role = "overseer"),
            s("p3", updated = 20.0),
        )
        assertEquals(listOf("old-needs", "p2", "p3"), DrawerModel.sessions(all, Mode.PLAN, recent = 2).map { it.id })
        assertEquals(listOf("b2", "b1"), DrawerModel.sessions(all, Mode.BUILD).map { it.id })
        val asking = all.map { if (it.id == "ov") s("ov", space = "build", updated = 60.0, role = "overseer", needs = true) else it }
        assertEquals(listOf("ov", "b2", "b1"), DrawerModel.sessions(asking, Mode.BUILD).map { it.id })
    }

    @Test fun buildsQuestionsStayOutOfTheWorkUnlessTheyNeedYou() {
        val all = listOf(
            s("b1", space = "build", updated = 40.0),
            s("q1", space = "build", updated = 50.0).copy(ask = true),
            s("q2", space = "build", updated = 5.0, needs = true).copy(ask = true, keeping = "incognito"),
            s("pq", updated = 30.0).copy(ask = true),
        )
        assertEquals(listOf("q2", "b1"), DrawerModel.sessions(all, Mode.BUILD).map { it.id })
        assertEquals(listOf("pq"), DrawerModel.sessions(all, Mode.PLAN).map { it.id })
    }

    @Test fun badgesCountOnlyWhatWaitsForYouAndWhatTheScreenShows() {
        val plan = listOf(
            NavSection("today", "Today", count = 7), NavSection("reminders", "Reminders", count = 3, needsYou = 2),
            NavSection("sessions", "Sessions", count = 9, needsYou = 2), NavSection("inbox", "Inbox", count = 4, needsYou = 4),
            NavSection("facts", "Facts", count = 3, needsYou = 3), NavSection("research", "Research", count = 5),
        )
        val badges = plan.associate { it.id to DrawerModel.badge(it, Mode.PLAN, inbox = 6) }
        assertEquals(mapOf("today" to 0, "reminders" to 0, "sessions" to 2, "inbox" to 6, "facts" to 0, "research" to 0), badges)
        assertEquals(0, DrawerModel.badge(plan[3], Mode.PLAN, inbox = null))
        assertEquals(8, DrawerModel.modeBadge(plan, Mode.PLAN, inbox = 6))

        val build = AppStructure(listOf(ModeStructure(Mode.BUILD, "Build", listOf(
            NavSection("overview", "Overview", needsYou = 1), NavSection("factories", "Software Factories", count = 2, needsYou = 3),
            NavSection("testing", "Testing"),
            NavSection("scope:a", "A", group = "Sessions", count = 4, needsYou = 1), NavSection("scope:b", "B", group = "Sessions", count = 2, needsYou = 2),
        )))).forPhone().sections(Mode.BUILD)
        assertEquals(mapOf("overview" to 1, "factories" to 3, "testing" to 0, "sessions" to 3),
            build.associate { it.id to DrawerModel.badge(it, Mode.BUILD) })
        assertEquals(7, DrawerModel.modeBadge(build, Mode.BUILD))
        assertEquals(0, DrawerModel.badge(NavSection("overview", "Overview", needsYou = 1), Mode.PLAN))
    }

    @Test fun badgeTextStopsAt99() {
        assertEquals("1", DrawerModel.badgeText(1))
        assertEquals("99", DrawerModel.badgeText(99))
        assertEquals("99+", DrawerModel.badgeText(100))
    }

    @Test fun theFirstRowsOpenInTheirOwnModeAndMoreHoldsBothModesOnce() {
        assertEquals(listOf("home", "sessions", "factories", "testing"), DrawerModel.MAIN.map { it.id })
        assertEquals(DrawerPlace(Mode.PLAN, DrawerModel.MAIN[0], Screen.Home), DrawerModel.mainPlace(DrawerModel.MAIN[0], Mode.BUILD))
        assertEquals(Screen.Sessions("build"), DrawerModel.mainPlace(DrawerModel.MAIN[1], Mode.BUILD).screen)
        assertEquals(Mode.BUILD, DrawerModel.mainPlace(DrawerModel.MAIN[2], Mode.PLAN).mode)
        val structure = AppStructure(listOf(
            ModeStructure(Mode.PLAN, "Plan", listOf(NavSection("home", "Home"), NavSection("research", "Research"), NavSection("pullRequests", "Pull requests"))),
            ModeStructure(Mode.BUILD, "Build", listOf(NavSection("overview", "Overview"), NavSection("factories", "Factories"), NavSection("pullRequests", "Pull requests"))),
        ))
        val more = DrawerModel.more(structure)
        assertEquals(listOf("research", "pullRequests", "overview", "skills", "network", "more"), more.map { it.section.id })
        assertEquals(Mode.BUILD, more.first { it.section.id == "overview" }.mode)
        assertEquals("My Work", more.first { it.section.id == "overview" }.section.title)
        assertEquals("Everything else", more.last().section.title)
    }

    @Test fun theShortListIsNeedsYouThenWorkingThenRecentSixAtMost() {
        val all = listOf(
            s("r1", updated = 50.0), s("w", updated = 10.0).copy(busy = true), s("n", space = "build", updated = 1.0, needs = true),
            s("r2", updated = 40.0), s("r3", updated = 30.0), s("r4", updated = 20.0), s("r5", updated = 15.0), s("r6", updated = 5.0),
            s("gone", updated = 60.0, archived = true),
        )
        assertEquals(listOf("n", "w", "r1", "r2", "r3", "r4"), DrawerModel.shortList(all).map { it.id })
    }
}
