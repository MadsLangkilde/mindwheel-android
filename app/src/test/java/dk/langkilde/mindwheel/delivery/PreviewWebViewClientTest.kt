package dk.langkilde.mindwheel.delivery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PreviewWebViewClientTest {
    @Test fun anyRelativePathOfAPreviewGoesToTheMac() {
        assertEquals("pv1" to "index.html", PreviewWebViewClient.split(PreviewWebViewClient.url("pv1")))
        assertEquals("pv1" to "index.html", PreviewWebViewClient.split("https://preview.mindwheel/pv1/"))
        assertEquals("pv1" to "slides/Option A.png", PreviewWebViewClient.split("https://preview.mindwheel/pv1/slides/Option%20A.png"))
        assertEquals("pv1" to "a/b/c/fonts/x.woff2", PreviewWebViewClient.split("https://preview.mindwheel/pv1/a/b/c/fonts/x.woff2"))
        assertEquals("pv1" to "try?method=GET&path=/x", PreviewWebViewClient.split("https://preview.mindwheel/pv1/try?method=GET&path=/x"))
        assertNull(PreviewWebViewClient.split("https://example.com/pv1/index.html"))
    }

    @Test fun theMacsTypeIsUsedAndTheExtensionFillsIn() {
        assertEquals("image/png", PreviewWebViewClient.mimeOf("image/png", "a.bin"))
        assertEquals("text/html", PreviewWebViewClient.mimeOf("text/html; charset=utf-8", "index.html"))
        val byExtension = mapOf(
            "a.png" to "image/png", "a.jpg" to "image/jpeg", "a.JPEG" to "image/jpeg", "a.gif" to "image/gif",
            "a.webp" to "image/webp", "a.svg" to "image/svg+xml", "index.html" to "text/html", "s.css" to "text/css",
            "app.js" to "text/javascript", "d.json" to "application/json", "f.woff" to "font/woff", "f.woff2" to "font/woff2",
        )
        byExtension.forEach { (path, mime) ->
            assertEquals(path, mime, PreviewWebViewClient.mimeOf(null, path))
            assertEquals(path, mime, PreviewWebViewClient.mimeOf("application/octet-stream", "slides/$path?v=2"))
        }
        assertEquals("application/octet-stream", PreviewWebViewClient.mimeOf(null, "blob"))
    }
}
