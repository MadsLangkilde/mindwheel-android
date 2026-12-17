package dk.langkilde.mindwheel.ui

import dk.langkilde.mindwheel.remote.parseJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionGroupsTest {
    private fun s(
        id: String, space: String = "plan", role: String = "solo", kind: String? = null, kindTitle: String? = null,
        archived: Boolean = false, updated: Double = 0.0, state: String = "idle", scope: String? = null, lead: String? = null,
    ) = SessionInfo(id, id, space, role, state, false, updated, 0, scope, kind, kindTitle, archived, null, lead)

    @Test fun parsesTheNewFields() {
        val o = parseJsonObject(
            """{"id":"a","title":"T","space":"plan","role":"solo","state":"waiting","kind":"research","kindTitle":"Research",
               "archived":true,"origin":{"kind":"research","id":"billing/research/x","title":"Card fees"},"scope":"billing"}""",
        )!!
        val p = SessionInfo.parse(o)
        assertEquals("research", p.kind)
        assertEquals("Research", p.kindTitle)
        assertTrue(p.archived)
        assertEquals("Card fees", p.origin)
        assertEquals("billing", p.scope)
        assertFalse("archived never needs you", p.needsYou)
        assertEquals("Ideas", SessionInfo.parse(parseJsonObject("""{"id":"b","origin":"Ideas"}""")!!).origin)
        val old = SessionInfo.parse(parseJsonObject("""{"id":"c","title":"Old","space":"plan","role":"solo"}""")!!)
        assertFalse(old.archived)
        assertEquals(null, old.kind)
    }

    @Test fun aSessionSaysWhenALimitStoppedItAndWhereItsCodeIs() {
        val zone = java.time.ZoneId.of("Europe/Copenhagen")
        val now = java.time.LocalDateTime.parse("2026-12-01T12:00:00").atZone(zone).toInstant()
        val resumes = java.time.LocalDateTime.parse("2026-12-01T14:32:00").atZone(zone).toInstant().epochSecond
        val p = SessionInfo.parse(parseJsonObject(
            """{"id":"b","title":"Fix login","space":"build","limitStopped":true,"resumesAt":$resumes,
               "landing":{"state":"main","title":"In main","detail":"Merged into main.","main":"main","inMain":true}}""",
        )!!)
        assertTrue(p.limitStopped)
        assertEquals("Limit · carries on 14:32", p.limitText(now, zone))
        val landing = p.landing!!
        assertEquals("In main", landing.title)
        assertTrue(landing.inMain)
        assertEquals("Merged into main.", landing.detail)
        val plain = SessionInfo.parse(parseJsonObject("""{"id":"c","title":"T","space":"build"}""")!!)
        assertEquals(null, plain.limitText(now, zone))
        assertEquals(null, plain.landing)
        assertEquals("Limit · carries on by itself", plain.copy(limitStopped = true).limitText(now, zone))
    }

    @Test fun planGroupsByKindInTheMacsOrderWithArchivedApart() {
        val list = listOf(
            s("q1", kind = "questions", updated = 5.0),
            s("as", role = "assistant", kind = "assistant"),
            s("i1", kind = "ideas", updated = 1.0),
            s("i2", kind = "ideas", updated = 9.0),
            s("r1", kind = "research"),
            s("w1", kind = "workItems"),
            s("x1", kind = "brandNew", kindTitle = "Brand new"),
            s("old", kind = "ideas", archived = true),
            s("b1", space = "build"),
        )
        val g = SessionGroups.plan(list, nowSeconds = 10.0)
        assertEquals(listOf("assistant", "workItems", "research", "ideas", "questions", "brandNew"), g.groups.map { it.id })
        assertEquals(listOf("Assistant", "Work items", "Research", "Ideas", "Questions", "Brand new"), g.groups.map { it.title })
        assertEquals(listOf("i2", "i1"), g.groups.first { it.id == "ideas" }.rows.map { it.session.id })
        assertEquals(listOf("old"), g.archived.map { it.id })
        assertTrue(g.groups.flatMap { it.rows }.none { it.session.space == "build" })
    }

    @Test fun olderMacWithoutKindGroupsByRole() {
        val g = SessionGroups.plan(listOf(s("as", role = "assistant"), s("p1"), s("p2", role = "lead")))
        assertEquals(listOf("assistant", "questions"), g.groups.map { it.id })
        assertEquals(2, g.groups[1].rows.size)
        assertTrue(g.archived.isEmpty())
    }

    @Test fun kindTitleFromTheMacWins() {
        val g = SessionGroups.plan(listOf(s("e", kind = "entries", kindTitle = "About entries")))
        assertEquals("About entries", g.groups.single().title)
    }

    @Test fun needsYouCounts() {
        val g = SessionGroups.plan(listOf(s("a", kind = "ideas", state = "waiting"), s("b", kind = "ideas", state = "blocked"), s("c", kind = "ideas")))
        assertEquals(2, g.groups.single().needsYou)
    }

    @Test fun overridesMoveSessionsInAndOutOfTheArchive() {
        val list = listOf(s("a", kind = "ideas"), s("b", kind = "ideas", archived = true))
        val g = SessionGroups.plan(SessionGroups.withOverrides(list, mapOf("a" to true, "b" to false)))
        assertEquals(listOf("b"), g.groups.single().rows.map { it.session.id })
        assertEquals(listOf("a"), g.archived.map { it.id })
    }

    @Test fun buildGroupsByScopeInProjectOrderWithHelpersUnderLeads() {
        val list = listOf(
            s("w1", space = "build", scope = "web", updated = 3.0),
            s("b1", space = "build", scope = "billing", role = "lead", updated = 2.0),
            s("h1", space = "build", scope = "billing", role = "member", lead = "b1", updated = 9.0),
            s("z1", space = "build", scope = "zeta", updated = 1.0),
            s("n1", space = "build"),
            s("o1", space = "build", role = "overseer", scope = "billing"),
            s("a1", space = "build", scope = "billing", archived = true),
            s("p1", space = "plan", scope = "billing"),
        )
        val g = SessionGroups.build(list, listOf("billing" to "Billing", "web" to "Web shop"))
        assertEquals(listOf("Billing", "Web shop", "zeta", "No project"), g.groups.map { it.title })
        assertEquals(listOf(SessionRow(list[1]), SessionRow(list[2], 1)), g.groups[0].rows)
        assertEquals(listOf("a1"), g.archived.map { it.id })
    }

    @Test fun theOverviewSessionShowsOnTopOnlyWhileItNeedsYou() {
        val quiet = listOf(s("o1", space = "build", role = "overseer"), s("w1", space = "build", scope = "web"))
        assertEquals(listOf("Web"), SessionGroups.build(quiet, listOf("web" to "Web")).groups.map { it.title })
        val asking = listOf(s("o1", space = "build", role = "overseer", state = "waiting"), s("w1", space = "build", scope = "web"))
        val g = SessionGroups.build(asking, listOf("web" to "Web"))
        assertEquals(listOf("Overview", "Web"), g.groups.map { it.title })
        assertEquals(1, g.groups[0].needsYou)
    }

    @Test fun helperWhoseLeadIsGoneStaysOnTop() {
        val g = SessionGroups.build(listOf(s("h", space = "build", role = "member", lead = "gone", scope = "web")), listOf("web" to "Web"))
        assertEquals(listOf(SessionRow(g.groups.single().rows.single().session, 0)), g.groups.single().rows)
    }

    @Test fun planPutsQuietOldSessionsInOlder() {
        val now = 100.0 * 24 * 3600
        val day = 24 * 3600.0
        val list = listOf(
            s("new", kind = "ideas", updated = now - day),
            s("old", kind = "ideas", updated = now - 20 * day),
            s("oldWaiting", kind = "ideas", updated = now - 20 * day, state = "waiting"),
            s("oldWorking", kind = "research", updated = now - 30 * day, state = "working"),
            s("oldArchived", kind = "ideas", updated = now - 30 * day, archived = true),
        )
        val g = SessionGroups.plan(list, nowSeconds = now)
        assertEquals(listOf("research", "ideas"), g.groups.map { it.id })
        assertEquals(listOf("new", "oldWaiting"), g.groups[1].rows.map { it.session.id })
        assertEquals(listOf("old"), g.older.map { it.id })
        assertEquals(listOf("oldArchived"), g.archived.map { it.id })
    }

    @Test fun macsNeedsYouWinsAndArchivedNeverNeedsYou() {
        val waitingButNot = SessionInfo.parse(parseJsonObject("""{"id":"a","state":"waiting","needsYou":false}""")!!)
        assertFalse(waitingButNot.needsYou)
        val archived = SessionInfo.parse(parseJsonObject("""{"id":"b","state":"waiting","archived":true}""")!!)
        assertFalse(archived.needsYou)
        assertTrue(SessionInfo.parse(parseJsonObject("""{"id":"c","state":"idle","needsYou":true}""")!!).needsYou)
    }

    @Test fun aSessionNamesTheReplyItsQuestionWaitsOn() {
        assertEquals(4, SessionInfo.parse(parseJsonObject("""{"id":"a","busy":true,"asking":4}""")!!).asking)
        assertEquals(null, SessionInfo.parse(parseJsonObject("""{"id":"b"}""")!!).asking)
        assertEquals(null, SessionInfo.parse(parseJsonObject("""{"id":"c","asking":-1}""")!!).asking)
    }

    @Test fun linkedConversationsKnowWhereTheyLive() {
        val o = parseJsonObject("""{"id":"link:meeting:x","title":"Stand-up chat","space":"plan","role":"linked","kind":"meetings",
            "link":{"screen":"meeting","id":"billing/meetings/standup"}}""")!!
        val p = SessionInfo.parse(o)
        assertTrue(p.isLink)
        assertEquals("meeting", p.linkScreen)
        assertEquals("billing/meetings/standup", p.linkId)
        assertFalse(SessionInfo.parse(parseJsonObject("""{"id":"s1"}""")!!).isLink)
    }

    @Test fun backgroundSessionsCarryTheirClaudeCodeSession() {
        val p = SessionInfo.parse(parseJsonObject("""{"id":"m1","state":"blocked","lead":"l1",
            "background":{"id":"bg-42","name":"android-twin","attach":"claude --resume bg-42"}}""")!!)
        assertEquals(SessionBackground("bg-42", "android-twin", "claude --resume bg-42"), p.background)
        assertEquals("l1", p.lead)
        assertEquals(SessionBackground("", "", ""), SessionInfo.parse(parseJsonObject("""{"id":"m2","background":{}}""")!!).background)
        assertEquals(null, SessionInfo.parse(parseJsonObject("""{"id":"m3"}""")!!).background)
    }

    @Test fun backgroundPromptsSayWhatTheyWaitFor() {
        val p = SessionInfo.parse(parseJsonObject("""{"id":"m1","state":"blocked",
            "background":{"id":"bg-42","name":"android-twin","attach":"claude --resume bg-42",
            "prompt":{"title":"Allow Bash?","detail":"./gradlew assembleDebug","options":["Yes","Yes, and don't ask again","No"]}}}""")!!)
        assertEquals(BackgroundPrompt("Allow Bash?", "./gradlew assembleDebug", listOf("Yes", "Yes, and don't ask again", "No")),
            p.background?.prompt)
        val bare = SessionInfo.parse(parseJsonObject("""{"id":"m2","background":{"id":"bg","prompt":{"title":"Use the new MCP server?","options":["Use it","Not now"]}}}""")!!)
        assertEquals(BackgroundPrompt("Use the new MCP server?", "", listOf("Use it", "Not now")), bare.background?.prompt)
        assertEquals(null, SessionInfo.parse(parseJsonObject("""{"id":"m3","background":{"id":"bg"}}""")!!).background?.prompt)
        assertEquals(null, SessionInfo.parse(parseJsonObject("""{"id":"m4","background":{"id":"bg","prompt":{}}}""")!!).background?.prompt)
        val perm = SessionInfo.parse(parseJsonObject("""{"id":"m5","background":{"id":"bg","prompt":{"title":"Allow it to run a command?",
            "detail":"rm -rf build","options":["Allow","Don’t allow"],"permission":true}}}""")!!)
        assertEquals(BackgroundPrompt("Allow it to run a command?", "rm -rf build", listOf("Allow", "Don’t allow"), permission = true),
            perm.background?.prompt)
    }

    @Test fun trustAsksCarryFoldersAndWhy() {
        val p = SessionInfo.parse(parseJsonObject("""{"id":"t1","state":"waiting",
            "trustAsk":{"folders":["/Users/me/projects/app","/opt/work"],"why":"To start a background session"}}""")!!)
        val ask = p.trustAsk!!
        assertEquals(listOf("/Users/me/projects/app", "/opt/work"), ask.folders)
        assertEquals("Trust these folders in Claude Code?", ask.title)
        assertTrue(ask.caption.startsWith("To start a background session. Claude Code can then run sessions there"))
        val one = SessionInfo.parse(parseJsonObject("""{"id":"t2","trustAsk":{"folders":["/opt/work"]}}""")!!).trustAsk!!
        assertEquals("Trust this folder in Claude Code?", one.title)
        assertTrue(one.caption.startsWith("Claude Code can then"))
        assertEquals(null, SessionInfo.parse(parseJsonObject("""{"id":"t3","trustAsk":{"folders":[]}}""")!!).trustAsk)
        assertEquals(null, SessionInfo.parse(parseJsonObject("""{"id":"t4"}""")!!).trustAsk)
        assertEquals("~/projects/app", TrustAsk.tilde("/Users/me/projects/app"))
        assertEquals("/opt/work", TrustAsk.tilde("/opt/work"))
    }

    @Test fun originTitles() {
        assertEquals("From Research", SessionGroups.originTitle("acme/research/2026-11-20-auth"))
        assertEquals("From Follow-ups", SessionGroups.originTitle("billing/followups/vat"))
        assertEquals("From Goals", SessionGroups.originTitle("goals/run-a-marathon"))
        assertEquals(null, SessionGroups.originTitle(null))
        assertEquals(null, SessionGroups.originTitle("odd"))
    }

    @Test fun stateTitles() {
        assertEquals("Needs you", SessionGroups.stateTitle("waiting"))
        assertEquals("Needs permission", SessionGroups.stateTitle("blocked"))
        assertEquals("Not running", SessionGroups.stateTitle("stopped"))
    }

    @Test fun askedAndIncognitoSessionsSaySo() {
        val p = SessionInfo.parse(parseJsonObject(
            """{"id":"q","title":"How does login work?","space":"build","ask":true,"keeping":"incognito","kind":"questions","kindTitle":"Questions","queued":2}""",
        )!!)
        assertTrue(p.ask)
        assertTrue(p.incognito)
        assertEquals(2, p.queued)
        val old = SessionInfo.parse(parseJsonObject("""{"id":"o","space":"build"}""")!!)
        assertFalse(old.ask)
        assertFalse(old.incognito)
        assertEquals(0, old.queued)
    }

    @Test fun buildPutsQuestionsAfterTheScopesNeverAmongThem() {
        val list = listOf(
            s("w1", space = "build", scope = "web", updated = 3.0),
            s("q1", space = "build", scope = "web", updated = 9.0, kind = "questions", kindTitle = "Questions").copy(ask = true),
            s("b1", space = "build", scope = "billing", role = "lead", updated = 2.0),
            s("h1", space = "build", scope = "billing", role = "member", lead = "b1", updated = 8.0),
            s("q2", space = "build", updated = 1.0, state = "waiting").copy(ask = true, keeping = "incognito"),
            s("qa", space = "build", scope = "web", archived = true).copy(ask = true),
            s("pq", space = "plan", kind = "questions").copy(ask = true),
        )
        val g = SessionGroups.build(list, listOf("billing" to "Billing", "web" to "Web shop"))
        assertEquals(listOf("Billing", "Web shop", "Questions"), g.groups.map { it.title })
        assertEquals(listOf("b1", "h1"), g.groups[0].rows.map { it.session.id })
        assertEquals(listOf("w1"), g.groups[1].rows.map { it.session.id })
        assertEquals(listOf("q1", "q2"), g.groups.last().rows.map { it.session.id })
        assertEquals(SessionGroups.QUESTIONS, g.groups.last().id)
        assertEquals(1, g.groups.last().needsYou)
        assertEquals(listOf("qa"), g.archived.map { it.id })

        val onlyQuestions = SessionGroups.build(listOf(s("q", space = "build").copy(ask = true)), emptyList())
        assertEquals(listOf("Questions"), onlyQuestions.groups.map { it.title })
        val plan = SessionGroups.plan(listOf(s("pq", kind = "questions").copy(ask = true), s("pa", role = "assistant", kind = "assistant").copy(ask = true)))
        assertEquals("Plan keeps grouping by kind", listOf("assistant", "questions"), plan.groups.map { it.id })
    }

    @Test fun aSessionCanAskTheOverviewAndTheUserCanAnswer() {
        val p = SessionInfo.parse(parseJsonObject(
            """{"id":"a","title":"T","space":"build","state":"waiting","asks":{"question":"Merge now?","options":["Yes (Recommended)","Not yet",""]}}""",
        )!!)
        val asks = p.asks!!
        assertEquals("Merge now?", asks.question)
        assertEquals(listOf("Yes", "Not yet"), asks.options.map { it.label })
        assertTrue(asks.options[0].recommended)
        assertTrue(p.needsYou)
        assertEquals(null, SessionInfo.parse(parseJsonObject("""{"id":"b","asks":{"question":"","options":["x"]}}""")!!).asks)
        assertEquals(null, SessionInfo.parse(parseJsonObject("""{"id":"c"}""")!!).asks)
    }

    @Test fun aTileOpensExactlyTheSessionsItCounts() {
        fun b(id: String, state: String = "idle", busy: Boolean = false, scope: String? = "app", role: String = "solo",
              lead: String? = null, archived: Boolean = false, needs: Boolean? = null) =
            SessionInfo(id, id, "build", role, state, busy, 1.0, 0, scope, archived = archived, lead = lead, needsYouFlag = needs,
                aboutFactoryId = if (id == "fx") "f1" else null)
        val all = listOf(
            b("w1", state = "waiting"), b("w2", state = "blocked", scope = "web"), b("w3", needs = true, scope = null),
            b("ov", state = "waiting", role = "overseer"), b("ovw", state = "working", role = "overseer"),
            b("r1", state = "working"), b("r2", busy = true, scope = "web"), b("h1", state = "working", lead = "r1"),
            b("fx", state = "waiting"), b("gone", state = "waiting", archived = true), b("idle"),
            SessionInfo("plan", "plan", "plan", "solo", "waiting", false, 1.0, 0),
        )
        val scopes = listOf("web" to "Web", "app" to "App")
        for (filter in SessionFilter.entries) {
            val counted = filter.pick(all, Mode.BUILD).map { it.id }.toSet()
            val g = SessionGroups.filtered(all, filter, Mode.BUILD, scopes)
            val listed = g.groups.flatMap { it.rows }.map { it.session.id }
            assertEquals(filter.name, counted, listed.toSet())
            assertEquals(filter.name, listed.size, listed.toSet().size)
            assertTrue(g.archived.isEmpty() && g.older.isEmpty() && g.factories.isEmpty())
        }
        val needs = SessionGroups.filtered(all, SessionFilter.NEEDS_YOU, Mode.BUILD, scopes)
        assertEquals(listOf("Overview", "Web", "App", "No project"), needs.groups.map { it.title })
        assertEquals(setOf("w1", "fx"), needs.groups.first { it.title == "App" }.rows.map { it.session.id }.toSet())
        val working = SessionGroups.filtered(all, SessionFilter.WORKING, Mode.BUILD, scopes)
        assertEquals(listOf("ovw"), working.groups.first().rows.map { it.session.id })
        assertEquals(listOf(SessionRow(b("r1", state = "working"), 0), SessionRow(b("h1", state = "working", lead = "r1"), 1)),
            working.groups.first { it.title == "App" }.rows)
        assertTrue(SessionGroups.filtered(listOf(b("idle")), SessionFilter.WORKING, Mode.BUILD, scopes).isEmpty)
        assertEquals(listOf("plan"), SessionGroups.filtered(all, SessionFilter.NEEDS_YOU, Mode.PLAN, scopes).groups.flatMap { it.rows }.map { it.session.id })
        assertEquals(SessionFilter.WORKING, SessionFilter.of("working"))
        assertEquals(null, SessionFilter.of(null))
    }

    @Test fun doneSessionsCanBeArchivedWithoutWaiting() {
        val now = SessionInfo.parse(parseJsonObject("""{"id":"a","space":"build","state":"waiting","needsYou":false,"offersArchive":true}""")!!)
        assertTrue(now.canBeArchived)
        assertFalse(now.needsYou)
        val older = SessionInfo.parse(parseJsonObject("""{"id":"b","space":"build","state":"waiting","needsYou":true,"offersArchive":true}""")!!)
        assertFalse("an older Mac's needsYou stays Needs you", older.canBeArchived)
        assertTrue(older.needsYou)
        assertFalse(now.copy(archived = true).canBeArchived)
        assertFalse(SessionInfo.parse(parseJsonObject("""{"id":"c","needsYou":false}""")!!).canBeArchived)
        val g = SessionGroups.build(listOf(now.copy(scope = "web")), listOf("web" to "Web"))
        assertEquals(0, g.groups.single().needsYou)
        assertEquals(0, SessionFilter.NEEDS_YOU.pick(listOf(now), Mode.BUILD).size)
    }

    @Test fun parsesForeignFolderAndCarry() {
        val p = SessionInfo.parse(parseJsonObject("""{"id":"a","space":"build","foreignFolder":"/Users/me/other","carry":"together"}""")!!)
        assertEquals("/Users/me/other", p.foreignFolder)
        assertEquals("together", p.carry)
        val plain = SessionInfo.parse(parseJsonObject("""{"id":"b","foreignFolder":""}""")!!)
        assertEquals(null, plain.foreignFolder)
        assertEquals(null, plain.carry)
    }

    @Test fun outsideSessionsFollowTheirScopesOwnAndIgnoredOnesGoApart() {
        fun o(id: String, scope: String?, ignored: Boolean = false, updated: Double = 0.0) =
            dk.langkilde.mindwheel.remote.OutsideSession(id, id, "terminal", "Terminal", scope, "", updated, false, ignored)
        val list = listOf(s("b1", space = "build", scope = "web"))
        val outside = listOf(o("t1", "web"), o("t2", "billing"), o("t3", null), o("t4", "web", ignored = true), o("t5", "new"))
        val g = SessionGroups.build(list, listOf("billing" to "Billing", "web" to "Web shop"), outside = outside)
        assertEquals(listOf("Billing", "Web shop", "new", "No project"), g.groups.map { it.title })
        val web = g.groups.single { it.id == "web" }
        assertEquals(listOf("b1"), web.rows.map { it.session.id })
        assertEquals(listOf("t1"), web.outside.map { it.id })
        assertEquals("1 + 1 outside", web.countText)
        val billing = g.groups.single { it.id == "billing" }
        assertTrue(billing.rows.isEmpty())
        assertEquals("0 + 1 outside", billing.countText)
        assertEquals(listOf("t3"), g.groups.single { it.id == "-" }.outside.map { it.id })
        assertEquals(listOf("t4"), g.ignored.map { it.id })
        assertEquals("1", SessionGroups.build(list, listOf("web" to "Web")).groups.single().countText)
        val onlyIgnored = SessionGroups.build(emptyList(), emptyList(), outside = listOf(o("t4", "web", ignored = true)))
        assertFalse(onlyIgnored.isEmpty)
        assertTrue(onlyIgnored.groups.isEmpty())
    }
}
