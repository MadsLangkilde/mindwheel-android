package dk.langkilde.mindwheel.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class PlainCopyTest {
    @Test
    fun aListKeepsItsMarkersWithoutTheMarks() {
        val md = """
            **Change from Error to Warning**

            1. **Door** must be `open`
            2. See [the guide](https://x.dk/g) and [https://y.dk](https://y.dk)
               - a _nested_ point
            - [x] done
            - [ ] not yet
        """.trimIndent()
        assertEquals(
            """
            Change from Error to Warning

            1. Door must be open
            2. See the guide (https://x.dk/g) and https://y.dk
              - a nested point
            [x] done
            [ ] not yet
            """.trimIndent(),
            PlainCopy.of(md),
        )
    }

    @Test
    fun aTableBecomesTabSeparatedRows() {
        val md = "| Code | Text |\n|---|---|\n| 12 | **Not enough** paper |"
        assertEquals("Code\tText\n12\tNot enough paper", PlainCopy.of(md))
        val table = MarkdownRuns.split(md).single() as MarkdownRun.Table
        assertEquals(listOf("Code", "Text"), table.header)
        assertEquals(listOf(listOf("12", "**Not enough** paper")), table.rows)
    }

    @Test
    fun codeStaysAsWritten() {
        assertEquals("a **b**", PlainCopy.of("```text\na **b**\n```"))
        assertEquals(listOf(MarkdownRun.Code("kotlin", "val x = 1")), MarkdownRuns.split("```kotlin\nval x = 1"))
    }

    @Test
    fun wordsWithUnderscoresAndStarsStay() {
        assertEquals("snake_case_name and 2*3*4", PlainCopy.inline("snake_case_name and 2*3*4"))
        assertEquals("bold, bold, gone, italic, italic", PlainCopy.inline("**bold**, __bold__, ~~gone~~, *italic*, _italic_"))
    }

    @Test
    fun eachRunOfItemsIsOneListBetweenItsProse() {
        val md = "Intro\n\n- a\n  continued\n\n- b\n  1) one\n\nAfter\n\n| A |\n|---|\n| x |\n\n* c"
        val runs = MarkdownRuns.split(md)
        assertEquals(
            listOf(
                MarkdownRun.Prose("Intro"),
                MarkdownRun.Items(listOf(
                    MarkdownListItem(0, "•", null, "a continued"),
                    MarkdownListItem(0, "•", null, "b"),
                    MarkdownListItem(1, "1.", null, "one"),
                )),
                MarkdownRun.Prose("After"),
                MarkdownRun.Table(listOf("A"), listOf(listOf("x"))),
                MarkdownRun.Items(listOf(MarkdownListItem(0, "•", null, "c"))),
            ),
            runs,
        )
        assertEquals("- a continued\n- b\n  1. one", PlainCopy.of(runs[1]))
    }

    @Test
    fun headingsQuotesAndRulesLoseTheirMarks() {
        assertEquals("Title\n\nquoted line\nmore\n\nText", PlainCopy.of("## Title\n> quoted *line*\n> more\n---\nText"))
    }
}
