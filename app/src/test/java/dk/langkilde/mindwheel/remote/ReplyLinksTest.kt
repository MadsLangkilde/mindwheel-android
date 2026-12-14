package dk.langkilde.mindwheel.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyLinksTest {
    @Test fun markdownLinksImagesAndBareUrlsAreFoundInOrderOnce() {
        val reply = """
            Here are the button graphics:

            ![Rounded](https://cdn.example.com/buttons/rounded.png)
            The [flat one](https://example.com/flat) is a page, and so is <https://claude.ai/public/artifacts/abc-123>.
            See https://example.com/demo.mp4, or (https://www.figma.com/design/KEY123/Button-Options?node-id=1-2).
            Again: [Rounded again](https://cdn.example.com/buttons/rounded.png)
        """.trimIndent()
        val links = ReplyLinks.of(reply).links
        assertEquals(
            listOf(
                ReplyLink("https://cdn.example.com/buttons/rounded.png", "Rounded", LinkKind.IMAGE),
                ReplyLink("https://example.com/flat", "flat one", LinkKind.PAGE),
                ReplyLink("https://claude.ai/public/artifacts/abc-123", "claude.ai", LinkKind.PAGE),
                ReplyLink("https://example.com/demo.mp4", "demo.mp4", LinkKind.VIDEO),
                ReplyLink("https://www.figma.com/design/KEY123/Button-Options?node-id=1-2", "Button Options", LinkKind.PAGE),
            ),
            links,
        )
    }

    @Test fun aBareUrlTakesTheLabelBeforeIt() {
        val reply = """
            1. **Rounded**: https://example.com/a.png
            - Flat — https://example.com/b.webp
            - `Outline` https://example.com/c.gif
            Look at https://example.com/d.jpg.
        """.trimIndent()
        assertEquals(
            listOf("Rounded", "Flat", "Outline", "d.jpg"),
            ReplyLinks.of(reply).links.map { it.title },
        )
    }

    @Test fun urlsLoseThePunctuationAroundThem() {
        assertEquals("https://example.com/a", ReplyLinks.cleanUrl("https://example.com/a)."))
        assertEquals("https://en.wikipedia.org/wiki/Foo_(bar)", ReplyLinks.cleanUrl("https://en.wikipedia.org/wiki/Foo_(bar)"))
        assertEquals("https://example.com/x", ReplyLinks.cleanUrl("https://example.com/x**"))
        assertEquals(listOf("https://example.com/q?a=1"), ReplyLinks.of("(see https://example.com/q?a=1)").links.map { it.url })
    }

    @Test fun kindsComeFromTheExtensionMarkdownImagesAndPictureHosts() {
        assertEquals(LinkKind.IMAGE, ReplyLinks.kind("https://x.dev/a/B.JPEG?size=2"))
        assertEquals(LinkKind.IMAGE, ReplyLinks.kind("https://x.dev/logo.svg#frag"))
        assertEquals(LinkKind.VIDEO, ReplyLinks.kind("https://x.dev/clip.webm"))
        assertEquals(LinkKind.PAGE, ReplyLinks.kind("https://x.dev/page"))
        assertEquals(LinkKind.IMAGE, ReplyLinks.kind("https://x.dev/render?id=4", image = true))
        assertEquals(LinkKind.VIDEO, ReplyLinks.kind("https://x.dev/clip.mp4", image = true))
        assertEquals(LinkKind.IMAGE, ReplyLinks.kind("https://i.imgur.com/AbCd"))
        assertEquals(LinkKind.IMAGE, ReplyLinks.kind("https://github.com/user-attachments/assets/0b1c-22"))
        assertEquals(LinkKind.PAGE, ReplyLinks.kind("https://github.com/acme/app/pull/3"))
        assertEquals(LinkKind.IMAGE, ReplyLinks.of("![](https://x.dev/render?id=4)").links.single().kind)
    }

    @Test fun titlesFallBackToTheFileOrTheSite() {
        assertEquals("rounded button.png", ReplyLinks.fallbackTitle("https://x.dev/img/rounded%20button.png"))
        assertEquals("x.dev", ReplyLinks.fallbackTitle("https://www.x.dev/some/page"))
        assertEquals("x.dev", ReplyLinks.fallbackTitle("https://x.dev"))
        assertEquals("Button Options", ReplyLinks.fallbackTitle("https://www.figma.com/file/K/Button-Options"))
    }

    @Test fun macFilesAreListedButOnlyThoseWorthPreviewing() {
        val reply = """
            I saved them:
            - Rounded: /Users/me/project/out/rounded.png
            - `~/Desktop/flat button.html`
            - file:///tmp/glow.svg.
            The code is in /Users/me/project/src/Button.kt and [the mock](/Users/me/mock.html).
            ```
            /Users/me/project/out/outline.webp
            ```
            ```kotlin
            val path = "/Users/me/ignored.png"
            ```
        """.trimIndent()
        val files = ReplyLinks.of(reply).files
        assertEquals(
            listOf(
                MacFile("/Users/me/project/out/rounded.png", "rounded.png", "Rounded"),
                MacFile("~/Desktop/flat button.html", "flat button.html"),
                MacFile("/tmp/glow.svg", "glow.svg"),
                MacFile("/Users/me/mock.html", "mock.html", "the mock"),
                MacFile("/Users/me/project/out/outline.webp", "outline.webp"),
            ),
            files,
        )
        assertTrue(ReplyLinks.of(reply).links.isEmpty())
    }

    @Test fun aPreviewsBlockGivesLinksAndFilesWithTheirTitles() {
        val reply = "```previews\nGlow | https://x.dev/glow.png\nPlain | /Users/me/plain.txt\n- /Users/me/b.html\n```"
        val set = ReplyLinks.of(reply)
        assertEquals(listOf(ReplyLink("https://x.dev/glow.png", "Glow", LinkKind.IMAGE)), set.links)
        assertEquals(listOf(MacFile("/Users/me/plain.txt", "plain.txt", "Plain"), MacFile("/Users/me/b.html", "b.html")), set.files)
    }

    @Test fun choicesBlocksAndCodeAreNotLinks() {
        val reply = "```choices\nhttps://x.dev/a.png\nOther\n```\n```swift\nlet u = URL(string: \"https://x.dev/b.png\")\n```"
        assertTrue(ReplyLinks.of(reply).isEmpty)
    }

    @Test fun slidesFindTheOptionTheyShow() {
        val options = listOf(ChoiceOption("Rounded corners", true), ChoiceOption("Flat", false), ChoiceOption("Red", false))
        assertEquals("Rounded corners", ReplyLinks.optionFor("Rounded", "https://x.dev/1.png", options)?.label)
        assertEquals("Flat", ReplyLinks.optionFor("x.dev", "https://x.dev/buttons/FLAT.png", options)?.label)
        assertEquals("Flat", ReplyLinks.optionFor("The flat button", null, options)?.label)
        assertNull("whole words only", ReplyLinks.optionFor("Redesign", "https://x.dev/redesign", options))
        assertNull(ReplyLinks.optionFor("Glossy", "https://x.dev/glossy.png", options))
        val close = listOf(ChoiceOption("Blue", false), ChoiceOption("Blue outline", false))
        assertEquals("the option it is beats one it contains", "Blue outline", ReplyLinks.optionFor("blue-outline", null, close)?.label)
        assertEquals("Flat", ReplyLinks.optionFor(MacFile("/Users/me/flat.png", "flat.png"), options)?.label)
    }

    @Test fun theOptionsAreTheTrailingChoicesOrElseTheLastOnes() {
        val trailing = "Pick:\n```choices\nA\nB\n```"
        assertEquals(listOf("A", "B"), ReplyLinks.choicesOf(trailing)?.options?.map { it.label })
        val earlier = "```choices\nA\nB\n```\n\n# Then more\n- a list"
        assertEquals(listOf("A", "B"), ReplyLinks.choicesOf(earlier)?.options?.map { it.label })
        assertNull(ReplyLinks.choicesOf("No options here."))
    }
}
