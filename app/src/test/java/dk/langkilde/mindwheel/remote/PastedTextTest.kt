package dk.langkilde.mindwheel.remote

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

    @Test fun theMessageIsTheTypedTextThenEachPaste() {
        assertEquals("Look at this\n\nfirst\n  second\n\nthird", PastedText.message("  Look at this \n", listOf("\nfirst\n  second\n", "third\n")))
        assertEquals("only pasted", PastedText.message("  ", listOf("\nonly pasted\n")))
        assertEquals("typed", PastedText.message("typed", listOf("\n\n")))
    }

    @Test fun theDisplayNamesEachPasteOnALine() {
        assertEquals("Look\n📋 Pasted text · 8 lines\n📋 Pasted text · 1 line", PastedText.display(" Look ", listOf(eight, "x".repeat(800))))
        assertEquals("📋 Pasted text · 8 lines", PastedText.display("", listOf(eight)))
    }

    @Test fun aLongInsertIsTakenOutAndTheOldTextKept() {
        assertEquals("Hi there" to eight, PastedText.takeLongInsert("Hi there", "Hi " + eight + "there"))
        assertEquals("" to eight, PastedText.takeLongInsert("", eight))
        assertEquals("ab" to eight, PastedText.takeLongInsert("ab", "ab$eight"))
    }

    @Test fun shortInsertsReplacementsAndDeletionsStay() {
        assertNull(PastedText.takeLongInsert("Hi", "Hi there"))
        assertNull(PastedText.takeLongInsert("Hi there", "Hi"))
        assertNull(PastedText.takeLongInsert("Hi there", eight))
        assertNull(PastedText.takeLongInsert("same", "same"))
    }
}
