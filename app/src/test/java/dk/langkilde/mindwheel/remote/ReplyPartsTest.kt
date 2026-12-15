package dk.langkilde.mindwheel.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyPartsTest {
    private val asking = """
        **Which way?**

        One line of context.

        ```choices
        Start a new session for it (Recommended)
        - Give it to the Android lead
        2. Just talk it through
        ```
    """.trimIndent()

    @Test fun choicesBecomeOptionsWithTheRecommendedOneMarked() {
        val parts = ReplyParts.parse(asking)
        assertEquals(2, parts.size)
        assertTrue((parts[0] as ReplyPart.Text).markdown.contains("Which way?"))
        val c = parts[1] as ReplyPart.Choices
        assertFalse(c.multi)
        assertEquals(
            listOf(
                ChoiceOption("Start a new session for it", true),
                ChoiceOption("Give it to the Android lead", false),
                ChoiceOption("Just talk it through", false),
            ),
            c.options,
        )
    }

    @Test fun multiAndStrategyBlocks() {
        val multi = ReplyParts.trailing("Pick some:\n```choices multi\n- [ ] A\n- [ ] B\n```")!!
        assertTrue(multi.multi)
        assertEquals(listOf("A", "B"), multi.options.map { it.label })
        assertEquals("A, B", ReplyParts.answer(multi, multi.options))
        val st = ReplyParts.trailing("Why tdd.\n```strategy\ntdd (Recommended)\ncrew\n```")!!
        assertTrue(st.strategies)
        assertEquals("Use the “tdd” strategy (tdd).", ReplyParts.answer(st, listOf(st.options[0])))
        assertEquals("No strategy.", ReplyParts.answer(st, listOf(ChoiceOption("No strategy", false))))
    }

    @Test fun otherCodeBlocksStayTextAndEmptyChoicesAreDropped() {
        val parts = ReplyParts.parse("Run this:\n```sh\nls\n```\n```choices\n\n```\nDone.")
        assertEquals(1, parts.size)
        assertTrue((parts[0] as ReplyPart.Text).markdown.contains("```sh"))
    }

    @Test fun onlyAReplyThatEndsWithOptionsAsks() {
        assertTrue(ReplyParts.trailing(asking) != null)
        assertTrue(ReplyParts.trailing("$asking\n\nOr tell me something else.") != null)
        assertNull(ReplyParts.trailing("$asking\n\n## Next\nMore."))
        assertNull(ReplyParts.trailing("$asking\n\n- a list after"))
        assertNull(ReplyParts.trailing("No options here?"))
    }

    @Test fun onlyTheLatestReplyIsActiveAndOnlyWhileTheSessionWaits() {
        val items = listOf(
            ChatItem("assistant", asking),
            ChatItem("user", "Just talk it through"),
            ChatItem("assistant", asking),
            ChatItem("tool", "Read\tx.kt"),
            ChatItem("status", "Stopped."),
        )
        assertEquals(2, ReplyParts.activeIndex(items, busy = false))
        assertNull(ReplyParts.activeIndex(items, busy = true))
        assertNull(ReplyParts.activeIndex(items, busy = false, leftBehind = true))
        assertEquals(2, ReplyParts.waitingIndex(items, busy = false))
        assertNull(ReplyParts.waitingIndex(items, busy = true))
        assertNull(ReplyParts.activeIndex(items + ChatItem("user", "Hi", pending = true), busy = false))
        assertNull(ReplyParts.activeIndex(items + ChatItem("error", "Failed"), busy = false))
        assertNull(ReplyParts.activeIndex(listOf(ChatItem("assistant", "No question.")), busy = false))
    }

    @Test fun aPreviewsBlockIsForTheMacAndNeverShowsAsText() {
        val text = "Which look?\n\n```previews\nOption A | /abs/a.png\nOption B | /abs/b.html\n```\n```choices\nOption A (Recommended)\nOption B\n```"
        val parts = ReplyParts.parse(text)
        assertEquals(2, parts.size)
        assertEquals("Which look?", (parts[0] as ReplyPart.Text).markdown)
        assertFalse(parts.any { it is ReplyPart.Text && it.markdown.contains("/abs/") })
        assertEquals(listOf("Option A", "Option B"), ReplyParts.trailing(text)!!.options.map { it.label })
        val alone = ReplyParts.parse("```previews\nA | /a.png\n```")
        assertTrue(alone.isEmpty())
    }

    @Test fun choicesStayActiveOnlyWhileTheReplyIsTheLastRealItem() {
        val reply = ChatItem("assistant", "Pick:\n```choices\nA\nB\n```")
        assertEquals(1, ReplyParts.activeIndex(listOf(ChatItem("user", "hi"), reply, ChatItem("tool", "Read\tx"), ChatItem("status", "note")), busy = false))
        assertNull(ReplyParts.activeIndex(listOf(reply, ChatItem("error", "failed")), busy = false))
        assertNull(ReplyParts.activeIndex(listOf(reply), busy = true))
        assertNull(ReplyParts.activeIndex(listOf(reply, ChatItem("user", "B", pending = true)), busy = false))
    }

    @Test fun aMacThatNamesTheAskingReplyGetsButtonsOnItEvenWhenClaudeWentOnAndWorks() {
        val question = ChatItem("assistant", "Pick:\n```choices\nA\nB\n```")
        val items = listOf(
            ChatItem("user", "Plan it"), question, ChatItem("tool", "Agent\thelper"),
            ChatItem("assistant", "The helper reported back; still looking."), ChatItem("tool", "Read\tx"),
        )
        val asking = Asking.of(follows = true, at = 1)
        assertEquals(1, ReplyParts.activeIndex(items, busy = false, asking = asking))
        assertEquals(1, ReplyParts.activeIndex(items, busy = true, asking = asking))
        assertEquals(1, ReplyParts.waitingIndex(items, busy = true, asking = asking))
        assertNull(ReplyParts.activeIndex(items, busy = true, leftBehind = true, asking = asking))
        assertNull(ReplyParts.activeIndex(items + ChatItem("user", "A", pending = true), busy = true, asking = asking))
        assertNull(ReplyParts.activeIndex(items + ChatItem("error", "stopped"), busy = false, asking = asking))
        assertNull(ReplyParts.activeIndex(items, busy = false, asking = Asking.of(true, 3)))
        assertEquals(3, ReplyParts.waitingIndex(items, busy = false, asking = Asking.of(true, 3)))
        assertNull(ReplyParts.waitingIndex(items, busy = false, asking = Asking.of(true, 0)))
        assertNull(ReplyParts.waitingIndex(items, busy = false, asking = Asking.of(true, 9)))
    }

    @Test fun aMacWithTheFeatureButNoAskingHasNothingToAnswer() {
        val items = listOf(ChatItem("user", "hi"), ChatItem("assistant", "Pick:\n```choices\nA\nB\n```", previews = ChatPreviews("pv", listOf("A"))))
        val none = Asking.of(follows = true, at = null)
        assertNull(ReplyParts.activeIndex(items, busy = false, asking = none))
        assertNull(ReplyParts.waitingIndex(items, busy = false, asking = none))
        assertNull(ReplyParts.waitingPreviews(items, asking = none))
    }

    @Test fun anOlderMacKeepsTheLastReplyRule() {
        val question = ChatItem("assistant", "Pick:\n```choices\nA\nB\n```")
        val wentOn = listOf(question, ChatItem("assistant", "More, by itself."))
        assertEquals(Asking.LAST, Asking.of(follows = false, at = 0))
        assertNull(ReplyParts.activeIndex(wentOn, busy = false, asking = Asking.of(false, 0)))
        assertEquals(0, ReplyParts.activeIndex(listOf(question), busy = false, asking = Asking.of(false, null)))
        assertNull(ReplyParts.activeIndex(listOf(question), busy = true, asking = Asking.of(false, 0)))
    }

    @Test fun theTailReachesBackToTheAskingReplyAndItsPreviewsAreFound() {
        assertEquals(18, ReplyParts.tailSince(30))
        assertEquals(18, ReplyParts.tailSince(30, asking = 25))
        assertEquals(4, ReplyParts.tailSince(30, asking = 4))
        assertEquals(0, ReplyParts.tailSince(5, asking = 2))
        val pv = ChatPreviews("pv", listOf("A", "B"))
        val tail = listOf(ChatItem("assistant", "Which?\n```choices\nA\nB\n```", previews = pv), ChatItem("assistant", "Still working on it."))
        assertEquals(pv, ReplyParts.waitingPreviews(tail, asking = Asking.of(true, 0)))
        assertNull(ReplyParts.waitingPreviews(tail))
    }

    @Test fun aReplyWithPreviewsShowsTheSlideshowWithOrWithoutChoices() {
        val pv = ChatPreviews("pv1", listOf("A", "B"))
        val choosing = ChatItem("assistant", "Which?\n```previews\nA | /a.png\nB | /b.png\n```\n```choices\nA\nB\n```", previews = pv)
        val showing = ChatItem("assistant", "Here is the new button.\n```previews\nButton | /b.png\n```", previews = pv)
        val plainText = ChatItem("assistant", "No block in the text, but the Mac attached some.", previews = pv)
        assertEquals(ReplyPreviews.Slideshow(pv), ReplyParts.previewsOf(choosing))
        assertEquals(ReplyPreviews.Slideshow(pv), ReplyParts.previewsOf(showing))
        assertEquals(ReplyPreviews.Slideshow(pv), ReplyParts.previewsOf(plainText))
    }

    @Test fun aPreviewsBlockWithoutTheMacsPreviewsSaysTheMacNeedsUpdating() {
        val old = ChatItem("assistant", "Which look?\n\n```previews\nOption A | /abs/a.png\n- /abs/b.html\n```\n```choices\nOption A\nOption B\n```")
        assertEquals(
            ReplyPreviews.Links(emptyList(), listOf(MacFile("/abs/a.png", "a.png", "Option A"), MacFile("/abs/b.html", "b.html")), macTooOld = true),
            ReplyParts.previewsOf(old),
        )
        val single = ChatItem("assistant", "```preview\nIcon | /x/icon.svg\n```")
        assertEquals(ReplyPreviews.Links(emptyList(), listOf(MacFile("/x/icon.svg", "icon.svg", "Icon")), macTooOld = true), ReplyParts.previewsOf(single))
    }

    @Test fun withoutTheMacsPreviewsTheLinksOfAReplyAreShownByThePhone() {
        val reply = ChatItem("assistant", "Two looks:\n- **Flat**: https://example.com/flat.png\n- Glossy — /Users/me/glossy.png\n```choices\nFlat\nGlossy\n```")
        assertEquals(
            ReplyPreviews.Links(
                listOf(ReplyLink("https://example.com/flat.png", "Flat", LinkKind.IMAGE)),
                listOf(MacFile("/Users/me/glossy.png", "glossy.png", "Glossy")),
                macTooOld = false,
            ),
            ReplyParts.previewsOf(reply),
        )
        val pv = ChatPreviews("pv1", listOf("Flat"))
        assertEquals(ReplyPreviews.Slideshow(pv), ReplyParts.previewsOf(reply.copy(previews = pv)))
    }

    @Test fun nothingShowsForRepliesWithoutPreviewsOrForOtherRoles() {
        assertNull(ReplyParts.previewsOf(ChatItem("assistant", "Pick:\n```choices\nA\nB\n```")))
        assertNull(ReplyParts.previewsOf(ChatItem("assistant", "```previews\n\n```")))
        assertNull(ReplyParts.previewsOf(ChatItem("assistant", "```kotlin\nval previews = 1\n```")))
        assertNull(ReplyParts.previewsOf(ChatItem("user", "```previews\nA | /a.png\n```")))
        assertNull(ReplyParts.previewsOf(ChatItem("error", "x", previews = ChatPreviews("pv", listOf("A")))))
    }

    @Test fun aDismissedQuestionKeepsItsWordsAndOptions() {
        val out = ReplyParts.condensed("Which style?\n\n```choices\nRounded (Recommended)\nSquare\n```")
        assertTrue(out.startsWith("Which style?"))
        assertTrue("• Rounded" in out && "• Square" in out && "```" !in out)
    }

    @Test fun aCaptureBlockBecomesThePagesToShare() {
        val parts = ReplyParts.parse("Open these where you are signed in.\n\n```capture\nhttps://example.sharepoint.com/a\n- <https://example.com/b>\nnot a url\nhttps://example.sharepoint.com/a\n```")
        assertEquals(2, parts.size)
        assertEquals(ReplyPart.Capture(listOf("https://example.sharepoint.com/a", "https://example.com/b")), parts[1])
        assertFalse(parts.any { it is ReplyPart.Text && it.markdown.contains("capture") })
        assertEquals(listOf<ReplyPart>(ReplyPart.Text("Nothing.")), ReplyParts.parse("Nothing.\n```capture\n\n```"))
    }

    @Test fun previewsMadeFromLinkedFilesShowForTheWaitingReplyWithoutABlockInItsText() {
        val linked = ChatPreviews("p1", listOf("a.png", "b.html"))
        val asking = ChatItem("assistant", "Which one? [A](/abs/a.png) or /abs/b.html", previews = linked)
        assertNull(ReplyParts.previewBlocks(asking.text))
        assertEquals(ReplyPreviews.Slideshow(linked), ReplyParts.previewsOf(asking))

        val items = listOf(ChatItem("user", "Show me"), asking, ChatItem("tool", "Read\tx.kt"), ChatItem("status", "Waiting."))
        assertEquals(linked, ReplyParts.waitingPreviews(items))
        assertNull(ReplyParts.waitingPreviews(items, busy = true))
        assertNull(ReplyParts.waitingPreviews(items + ChatItem("user", "B")))
        assertNull(ReplyParts.waitingPreviews(listOf(ChatItem("assistant", "Which one?"))))
        assertNull(ReplyParts.waitingPreviews(emptyList()))
    }

    @Test fun theTailOfATranscriptStartsAFewItemsFromTheEnd() {
        assertEquals(0, ReplyParts.tailSince(0))
        assertEquals(0, ReplyParts.tailSince(5))
        assertEquals(28, ReplyParts.tailSince(40))
        assertEquals(37, ReplyParts.tailSince(40, tail = 3))
    }

    @Test fun metersBecomeBars() {
        val parts = ReplyParts.parse("Your usage:\n\n```meters\nSession | 27% | resets 8pm\nWeek | 98%\nTokens | 32.5k / 1m\nNo amount | soon\n```\nDone.")
        assertEquals(3, parts.size)
        val meters = (parts[1] as ReplyPart.Meters).meters
        assertEquals(listOf("Session", "Week", "Tokens"), meters.map { it.label })
        assertEquals(0.27, meters[0].fraction, 1e-9)
        assertEquals("resets 8pm", meters[0].detail)
        assertNull(meters[1].detail)
        assertEquals(0.0325, meters[2].fraction, 1e-9)
        assertEquals(1.0, Meter.fraction("140%")!!, 1e-9)
    }

    @Test fun aLeadingCommandIsFoundButNotAPath() {
        assertEquals("/usage" to "", SlashCommand.leading("/usage"))
        assertEquals("/mindwheel:calendar" to " now", SlashCommand.leading("/mindwheel:calendar now"))
        assertNull(SlashCommand.leading("/Users/me/file.txt is broken"))
        assertNull(SlashCommand.leading("hello /usage"))
    }
}
