package dk.langkilde.mindwheel.remote

import dk.langkilde.mindwheel.remote.PastedText.Segment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PastedTextTest {
    private val eight = (1..8).joinToString("\n") { "line $it" }

    @Test fun longIsEightLinesOrEightHundredCharacters() {
        assertTrue(PastedText.isLong(eight))
        assertFalse(PastedText.isLong((1..7).joinToString("\n") { "line $it" }))
        assertFalse(PastedText.isLong("\n\n\n\n\n\n\nshort\n\n\n\n"))
        assertTrue(PastedText.isLong("x".repeat(800)))
        assertFalse(PastedText.isLong("x".repeat(799)))
    }

    @Test fun linesAreCountedWithoutNewlinesAtTheEnds() {
        assertEquals(0, PastedText.lineCount("\n\n"))
        assertEquals(1, PastedText.lineCount("\none\n"))
        assertEquals(3, PastedText.lineCount("a\n\nb"))
        assertEquals("Pasted text · 1 line", PastedText.label("x".repeat(900)))
        assertEquals("Pasted text · 8 lines", PastedText.label("\n" + eight + "\n"))
    }

    @Test fun theTokenAndBlockHaveTheirExactFormat() {
        assertEquals("[Pasted text #1 · 8 lines]", PastedText.token(1, eight))
        assertEquals("[Pasted text #2 · 1 line]", PastedText.token(2, "x".repeat(800)))
        assertEquals("<pasted-text lines=\"2\">\na\nb\n</pasted-text>", PastedText.block("a\nb"))
        assertEquals(
            "Look at this:\n<pasted-text lines=\"2\">\na\nb\n</pasted-text>\nWhat breaks?",
            PastedText.message("Look at this: [Pasted text #1 · 2 lines] What breaks?", mapOf(1 to "a\nb")),
        )
    }

    @Test fun aPasteGoesInAsATokenWhereItWasPasted() {
        val (text, cursor, pasted) = PastedText.insertToken("Before  after", "Before $eight after", 1)!!
        assertEquals("Before [Pasted text #1 · 8 lines] after", text)
        assertEquals("Before [Pasted text #1 · 8 lines]".length, cursor)
        assertEquals(eight, pasted)
        // Where the cursor ends up settles a paste whose ends repeat the text around it.
        assertEquals("a[Pasted text #2 · 8 lines]a", PastedText.insertToken("aa", "a${eight}a", 2, cursor = 1 + eight.length)!!.first)
        assertEquals(" $eight", PastedText.insertToken("a ", "a $eight ", 1, cursor = 2 + eight.length)!!.third)
        assertNull(PastedText.insertToken("Hi", "Hi there", 1))
        assertNull(PastedText.insertToken("Hi there", "Hi", 1))
    }

    @Test fun theMessageRoundTrips() {
        val paste = "  indented\n\nfun main() {}\n"
        val sent = PastedText.message("Why does this fail?\n[Pasted text #1 · 3 lines]\nThanks", mapOf(1 to paste))
        assertEquals(
            listOf(Segment.Typed("Why does this fail?"), Segment.Pasted(paste, 3), Segment.Typed("Thanks")),
            PastedText.segments(sent),
        )
        assertEquals(listOf(Segment.Typed("plain\ntext")), PastedText.segments("plain\ntext"))
        assertFalse(PastedText.hasPastes("plain"))
        assertTrue(PastedText.hasPastes(sent))
    }

    @Test fun severalPastesKeepTheirPlaces() {
        val sent = PastedText.message("[Pasted text #1 · 8 lines] and [Pasted text #2 · 1 line]", mapOf(1 to eight, 2 to "x".repeat(800)))
        assertEquals(
            listOf(Segment.Pasted(eight, 8), Segment.Typed("and"), Segment.Pasted("x".repeat(800), 1)),
            PastedText.segments(sent),
        )
        assertTrue(sent.startsWith("<pasted-text lines=\"8\">\n"))
        assertTrue(sent.endsWith("\n</pasted-text>"))
    }

    @Test fun theClosingTagInsideAPasteIsEscaped() {
        val paste = "a\n</pasted-text>\nb"
        val sent = PastedText.message("[Pasted text #1 · 3 lines]", mapOf(1 to paste))
        assertEquals("<pasted-text lines=\"3\">\na\n<\\/pasted-text>\nb\n</pasted-text>", sent)
        assertEquals(listOf(Segment.Pasted(paste, 3)), PastedText.segments(sent))
    }

    @Test fun aDeletedTokenDropsItsPaste() {
        assertEquals("Just this", PastedText.message("Just this", mapOf(1 to eight)))
        // A backspace at the token's end takes the whole token.
        val old = "Hi [Pasted text #1 · 8 lines]"
        assertEquals("Hi " to 3, PastedText.keepTokensWhole(old, old.dropLast(1)))
        // Typing inside a token goes after it.
        assertEquals("Hi [Pasted text #1 · 8 lines]x" to old.length + 1, PastedText.keepTokensWhole(old, "Hi [Pastedx text #1 · 8 lines]"))
        // Edits elsewhere are left alone.
        assertNull(PastedText.keepTokensWhole(old, "Hello [Pasted text #1 · 8 lines]"))
        assertNull(PastedText.keepTokensWhole(old, ""))
        // A token without its paste is sent as typed.
        assertEquals("[Pasted text #3 · 8 lines]", PastedText.message("[Pasted text #3 · 8 lines]", mapOf(1 to eight)))
    }

    @Test fun spacesNextToATokenGoAndBlocksTurnBackIntoTokens() {
        val sent = PastedText.message("Why does [Pasted text #1 · 2 lines] fail?", mapOf(1 to "a\nb"))
        assertEquals("Why does\n<pasted-text lines=\"2\">\na\nb\n</pasted-text>\nfail?", sent)
        assertEquals(listOf(Segment.Typed("Why does"), Segment.Pasted("a\nb", 2), Segment.Typed("fail?")), PastedText.segments(sent))
        assertEquals("Why does\n[Pasted text #3 · 2 lines]\nfail?" to listOf("a\nb"), PastedText.tokenize(sent, firstNumber = 3))
        // Delete at a token's start takes it whole too.
        assertEquals("Hi " to 3, PastedText.keepTokensWhole("Hi [Pasted text #1 · 8 lines]", "Hi Pasted text #1 · 8 lines]"))
    }
}
