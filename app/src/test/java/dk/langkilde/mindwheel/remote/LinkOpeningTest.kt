package dk.langkilde.mindwheel.remote

import dk.langkilde.mindwheel.store.AppSettings
import dk.langkilde.mindwheel.ui.WebZoom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkOpeningTest {
    @Test fun whereLinksOpenIsRememberedAndAskIsTheDefault() {
        assertEquals(OpenLinks.ASK, OpenLinks.of(null))
        assertEquals(OpenLinks.ASK, OpenLinks.of("nonsense"))
        assertEquals(OpenLinks.BROWSER, OpenLinks.of("browser"))
        assertEquals("ask", AppSettings().openLinks)
        val saved = AppSettings(openLinks = OpenLinks.APP.id)
        assertEquals(saved, AppSettings.fromJson(saved.toJson()))
        assertEquals("ask", AppSettings.fromJson(null).openLinks)
    }

    @Test fun theBrowserIsCalledByItsNameUnlessThePhoneWouldAsk() {
        assertEquals("Chrome", OpenLinks.browserName("Chrome", "com.android.chrome"))
        assertEquals("Browser", OpenLinks.browserName("Open with", "android"))
        assertEquals("Browser", OpenLinks.browserName(null, null))
        assertEquals("Browser", OpenLinks.browserName("  ", "org.mozilla.firefox"))
    }

    @Test fun picturesAreToldByTheirBytesNotTheTypeTheSiteClaims() {
        fun bytes(vararg b: Int) = ByteArray(32) { if (it < b.size) b[it].toByte() else 0 }
        assertEquals(Sniffed.PNG, Sniffed.of(bytes(0x89, 'P'.code, 'N'.code, 'G'.code), "text/plain"))
        assertEquals(Sniffed.JPEG, Sniffed.of(bytes(0xFF, 0xD8, 0xFF, 0xE0), "application/octet-stream"))
        assertEquals(Sniffed.GIF, Sniffed.of("GIF89a....".toByteArray()))
        assertEquals(Sniffed.WEBP, Sniffed.of("RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".toByteArray()))
        assertEquals(Sniffed.SVG, Sniffed.of("<?xml version=\"1.0\"?>\n<svg xmlns=\"http://www.w3.org/2000/svg\"/>".toByteArray(), "text/plain"))
        assertEquals(Sniffed.SVG, Sniffed.of("﻿  <svg viewBox=\"0 0 1 1\"></svg>".toByteArray()))
        assertEquals(Sniffed.HTML, Sniffed.of("<!DOCTYPE html><html><head><title>x</title></head></html>".toByteArray(), "image/png"))
        assertEquals(Sniffed.HTML, Sniffed.of("\n<html lang=en><body><svg></svg></body></html>".toByteArray()))
        assertEquals(Sniffed.UNKNOWN, Sniffed.of("just text".toByteArray()))
        assertTrue(Sniffed.WEBP.isRaster)
        assertFalse(Sniffed.SVG.isRaster)
    }

    @Test fun pictureLinksToPagesAboutAFileGoToTheFile() {
        assertEquals(
            "https://raw.githubusercontent.com/acme/app/main/art/button%20a.png",
            ReplyLinks.directUrl("https://github.com/acme/app/blob/main/art/button%20a.png"),
        )
        assertEquals("https://www.dropbox.com/s/k/b.png?raw=1", ReplyLinks.directUrl("https://www.dropbox.com/s/k/b.png?dl=0"))
        assertEquals("https://drive.google.com/uc?export=view&id=ID9", ReplyLinks.directUrl("https://drive.google.com/file/d/ID9/view?usp=sharing"))
        assertEquals("https://github.com/acme/app/pull/3", ReplyLinks.directUrl("https://github.com/acme/app/pull/3"))
        assertEquals("https://x.dev/a.png", ReplyLinks.directUrl("https://x.dev/a.png"))
    }

    @Test fun viewportsThatForbidZoomAreSpotted() {
        assertTrue(WebZoom.blocksZoom("width=device-width, initial-scale=1, user-scalable=no"))
        assertTrue(WebZoom.blocksZoom("width=device-width,maximum-scale=1"))
        assertTrue(WebZoom.blocksZoom("width=device-width, maximum-scale=1.0, initial-scale=1"))
        assertTrue(WebZoom.blocksZoom("maximum-scale=0.5"))
        assertTrue(WebZoom.blocksZoom("user-scalable=0"))
        assertFalse(WebZoom.blocksZoom("width=device-width, initial-scale=1"))
        assertFalse(WebZoom.blocksZoom("width=device-width, maximum-scale=10, user-scalable=yes"))
        assertFalse(WebZoom.blocksZoom(WebZoom.VIEWPORT))
        assertTrue("the page script carries the same rule", WebZoom.SCRIPT.contains("user-scalable\\\\s*=\\\\s*(no|0)"))
    }
}
