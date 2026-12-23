package dk.langkilde.mindwheel.remote

import dk.langkilde.mindwheel.ui.Factory
import dk.langkilde.mindwheel.ui.SessionInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FactoryBoardTest {
    private val board = FactoryBoard.parse(parseJsonObject(
        """
        {"factory": {"id": "f1", "name": "Pixel", "status": "running", "lanes": {"working": 1, "needsYou": 1, "review": 1, "done": 0}},
         "summary": "Running: 1 of 3 places in use, 1 waits for you, 1 in review.",
         "rules": {"openPRs": true, "completePRs": true, "maxParallel": 3, "delivers": "Opens a pull request and completes it once it's approved."},
         "main": {"branch": "main", "inMain": [], "waiting": [5, 14], "branchOnly": [], "text": "Nothing this factory made is in main yet."},
         "checked": 1764400000,
         "lanes": [
           {"id": "done", "title": "Done", "caption": "Finished: merged, or closed", "count": 0, "cards": [], "empty": "Nothing yet."},
           {"id": "upNext", "title": "Up next", "caption": "What it takes next", "count": 22, "more": 2,
            "cards": [{"workItem": 20, "title": "Next one", "kind": "next", "lane": "upNext", "unassigned": true, "strategy": "Pair"}]},
           {"id": "needsYou", "title": "Needs you", "caption": "Waiting for your answer or OK", "count": 1,
            "cards": [{"workItem": 7, "title": "Glide", "kind": "task", "lane": "needsYou", "session": "s7", "active": true,
                       "waits": {"kind": "question", "question": "q1", "text": "Which easing?", "options": ["Ease out", "Linear"]}}]},
           {"id": "review", "title": "In review", "caption": "Pull request open", "count": 1,
            "cards": [{"workItem": 14, "title": "Chest", "kind": "task", "lane": "review", "active": false, "outcome": "Resolved",
                       "landing": {"state": "pullRequest", "title": "PR #17 open", "detail": "Pull request #17 waits to be merged.",
                                   "main": "main", "inMain": false, "branch": "feature/14-chest",
                                   "pr": {"number": 17, "url": "https://github.com/o/r/pull/17", "state": "open", "base": "main"}}},
                      {"title": "no number: skipped"}]},
           {"id": "working", "title": "Working", "caption": "Sessions building", "count": 1,
            "cards": [{"workItem": 9, "title": "Smooth", "kind": "task", "lane": "working", "busy": true, "bug": true,
                       "landing": {"state": "pullRequest", "title": "PR #16 open", "detail": "x", "main": "main",
                                   "pr": {"number": 16, "state": "open", "base": "feature/1-buttons"}, "after": {"number": 5, "branch": "feature/1-buttons"}}}]}
         ]}
        """.trimIndent(),
    )!!)

    @Test
    fun lanesComeInTheMacsOrderWithTheirCards() {
        assertEquals(FactoryBoard.LANES, board.lanes.map { it.id })
        assertEquals("Pixel", board.name)
        assertEquals(1, board.needsYou)
        assertEquals(2, board.lane("upNext")!!.more)
        assertEquals(listOf(14), board.lane("review")!!.cards.map { it.workItem })
        assertEquals("Opens a pull request and completes it once it's approved.", board.delivers)
        assertEquals(listOf(5, 14), board.main.waiting)
    }

    @Test
    fun aCardSaysWhyItNeedsYouAndWhereItsCodeIs() {
        val q = board.card(7)!!.waits!!
        assertEquals("question", q.kind)
        assertEquals("q1", q.question)
        assertEquals(listOf("Ease out", "Linear"), q.options)
        assertEquals("The factory asks you", q.title)

        val chest = board.card(14)!!
        assertFalse(chest.active)
        val l = chest.landing!!
        assertFalse(l.inMain)
        assertTrue(l.testOwnVersion)
        assertEquals(17, l.prNumber)
        assertEquals("https://github.com/o/r/pull/17", l.prUrl)
        assertEquals("feature/14-chest", l.branch)
        assertEquals(5, board.card(9)!!.landing!!.after)
        assertNull(board.card(9)!!.landing!!.prUrl)

        val next = board.card(20)!!
        assertFalse(next.isTask)
        assertTrue(next.unassigned)
        assertNull(next.landing)
    }

    @Test
    fun theFactoryListAndSessionsSayWhereANeedComesFrom() {
        val f = Factory.parse(parseJsonObject(
            """{"id": "f1", "name": "Pixel", "status": "running", "lanes": {"working": 2, "needsYou": 1}, "mainText": "In main: #3."}""",
        )!!)
        assertEquals(mapOf("working" to 2, "needsYou" to 1), f.lanes)
        assertEquals("In main: #3.", f.mainText)

        val s = SessionInfo.parse(parseJsonObject(
            """{"id": "s7", "title": "#7 Glide", "space": "build", "state": "waiting", "needsYou": true,
               "waitsFor": "Asks: Which easing?", "factory": {"id": "f1", "name": "Pixel", "workItem": 7}}""",
        )!!)
        assertEquals("Asks: Which easing?", s.waitsFor)
        assertEquals("Pixel · #7", s.factoryText)
        assertNull(SessionInfo.parse(parseJsonObject("""{"id": "s1", "title": "Plain"}""")!!).factoryText)
    }

    @Test fun upNextCardsSayWhetherTheUserQueuedThem() {
        val b = FactoryBoard.parse(parseJsonObject(
            """{"factory": {"id": "f1"}, "lanes": [{"id": "upNext", "cards": [
                 {"workItem": 3, "title": "Queued", "kind": "next", "lane": "upNext", "queued": true},
                 {"workItem": 4, "title": "Picked by the rules", "kind": "next", "lane": "upNext"}]},
               {"id": "working", "cards": [{"workItem": 5, "title": "Taken", "kind": "task", "lane": "working"}]}]}""",
        )!!)
        assertTrue(b.card(3)!!.queued)
        assertFalse(b.card(4)!!.queued)
        assertTrue(b.card(3)!!.inUpNext)
        assertTrue(b.card(4)!!.inUpNext)
        assertFalse(b.card(5)!!.inUpNext)
        assertFalse(board.card(7)!!.queued)
    }

    @Test fun upNextCardsSayWhenTheFactoryStartsThemNext() {
        val b = FactoryBoard.parse(parseJsonObject(
            """{"factory": {"id": "f1"}, "lanes": [{"id": "upNext", "cards": [
                 {"workItem": 8, "title": "Next", "kind": "next", "lane": "upNext", "starting": true},
                 {"workItem": 9, "title": "After it", "kind": "next", "lane": "upNext", "starting": false},
                 {"workItem": 10, "title": "From an older Mac", "kind": "next", "lane": "upNext"}]}]}""",
        )!!)
        assertTrue(b.card(8)!!.starting)
        assertFalse(b.card(9)!!.starting)
        assertFalse(b.card(10)!!.starting)
    }

    private val reviewBoard = FactoryBoard.parse(parseJsonObject(
        """{"factory": {"id": "f1"}, "lanes": [{"id": "needsYou", "cards": [
             {"workItem": 31, "title": "Review me", "kind": "task", "lane": "needsYou", "active": false,
              "waits": {"kind": "review", "text": "Pull request !42 waits for your review.", "options": ["Approve", "Ask for changes"],
                        "pr": {"number": 42, "url": "https://github.com/o/r/pull/42", "title": "Add the chest"}}},
             {"workItem": 32, "title": "Pick a look", "kind": "task", "lane": "needsYou", "session": "s32",
              "waits": {"kind": "session", "text": "Which look?", "options": ["A", "B"],
                        "previews": {"id": "d9", "titles": ["A", "B"]}}},
             {"workItem": 33, "title": "No PR", "kind": "task", "lane": "needsYou", "waits": {"kind": "review", "text": "", "pr": {"url": ""}}}]},
           {"id": "done", "cards": [{"workItem": 34, "title": "Landed", "kind": "task", "lane": "done", "active": false,
              "outcome": "Merged into main", "now": "Merged into main"}]}]}""",
    )!!)

    @Test fun aReviewWaitCarriesItsPullRequest() {
        val w = reviewBoard.card(31)!!.waits!!
        assertTrue(w.isReview)
        assertEquals("It waits for your review", w.title)
        assertEquals("Pull request !42 waits for your review.", w.line)
        assertEquals(FactoryBoard.ReviewPR(42, "https://github.com/o/r/pull/42", "Add the chest"), w.pr)
        assertNull(w.previews)

        val bare = reviewBoard.card(33)!!.waits!!
        assertTrue(bare.isReview)
        assertNull(bare.pr)
        assertEquals("It waits for your review", bare.line)
    }

    @Test fun aSessionWaitCarriesThePreviewsOfItsQuestion() {
        val w = reviewBoard.card(32)!!.waits!!
        assertFalse(w.isReview)
        assertEquals(ChatPreviews("d9", listOf("A", "B")), w.previews)
        assertEquals("Asks: Which look?", w.line)
        assertNull(board.card(7)!!.waits!!.previews)
        assertEquals("Merged into main", reviewBoard.card(34)!!.outcome)
        assertEquals("Merged into main", reviewBoard.card(34)!!.now)
    }

    @Test
    fun aSessionWaitThatAsksAboutTheBoardCarriesItsWorkItemCard() {
        val b = FactoryBoard.parse(parseJsonObject(
            """
            {"factory": {"id": "f1", "name": "Pixel", "status": "running"},
             "lanes": [{"id": "needsYou", "title": "Needs you", "count": 2, "cards": [
               {"workItem": 7, "title": "Glide", "kind": "task", "lane": "needsYou", "session": "s7",
                "waits": {"kind": "session", "text": "A pull request was made for #7 “Glide” (Bug, In Progress in Azure DevOps, in the Active column). Move it on the board?",
                          "options": ["Move to In PR (stays In Progress)", "Leave it"],
                          "trackerAsk": {"workItem": 7, "title": "Glide", "type": "Bug", "event": "pr", "current": "In Progress",
                                         "states": [{"name": "In Progress", "category": "InProgress"}, {"name": "Resolved", "category": "Resolved"}],
                                         "column": "Active", "columns": [{"name": "Active", "state": "In Progress"}, {"name": "In PR", "state": "In Progress"}],
                                         "suggestedColumn": "In PR", "tracker": "Azure DevOps", "remember": [{"title": "Every time for Bugs in Shop"}],
                                         "options": ["Move to In PR (stays In Progress)", "Leave it"]}}},
               {"workItem": 8, "title": "Plain", "kind": "task", "lane": "needsYou", "session": "s8",
                "waits": {"kind": "session", "text": "Which one?", "options": []}}]}]}
            """.trimIndent(),
        )!!)
        val w = b.card(7)!!.waits!!
        val ask = w.trackerAsk!!
        assertEquals(7, ask.workItem)
        assertEquals("Move to In PR (stays In Progress)", ask.primaryTitle)
        assertEquals("In PR", TrackerAsk.primary("s7", ask, null)!!.string("column"))
        assertEquals(listOf("Move to In PR (stays In Progress)", "Leave it"), w.options)
        assertTrue(w.line.startsWith("Move #7 on the board?"))
        assertNull(b.card(8)!!.waits!!.trackerAsk)
        assertEquals("Asks: Which one?", b.card(8)!!.waits!!.line)
    }
}
