package dk.langkilde.mindwheel.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.WebView

/**
 * Pinch zoom in every web view the app shows (link slides, videos, pictures it can't decode, the Mac's previews),
 * also on pages that forbid it: their viewport is rewritten to allow it, and the view keeps its gestures from the
 * slideshow around it.
 */
object WebZoom {
    const val VIEWPORT = "width=device-width, initial-scale=1, minimum-scale=0.25, maximum-scale=10, user-scalable=yes"

    /** A viewport `content` that stops pinch zoom: `user-scalable=no`, or a `maximum-scale` of 1 or less. */
    const val BLOCKING = "user-scalable\\s*=\\s*(no|0)|maximum-scale\\s*=\\s*(0*(\\.\\d+)?|1(\\.0*)?)\\s*(,|;|$)"

    fun blocksZoom(viewport: String): Boolean = Regex(BLOCKING, RegexOption.IGNORE_CASE).containsMatchIn(viewport)

    /**
     * Rewrites every viewport that [blocksZoom] to [VIEWPORT], now and whenever the page changes it again, and lets
     * the page itself be pinched (`touch-action` on the document).
     */
    val SCRIPT = """
        (function () {
          var allow = '$VIEWPORT';
          var blocking = new RegExp('${BLOCKING.replace("\\", "\\\\")}', 'i');
          function fix() {
            var metas = document.querySelectorAll('meta[name="viewport"]');
            for (var i = 0; i < metas.length; i++) {
              if (blocking.test(metas[i].getAttribute('content') || '')) metas[i].setAttribute('content', allow);
            }
            if (document.documentElement) document.documentElement.style.setProperty('touch-action', 'auto', 'important');
            if (document.body) document.body.style.setProperty('touch-action', 'auto', 'important');
          }
          fix();
          if (!window.__mindwheelZoom && window.MutationObserver && document.documentElement) {
            window.__mindwheelZoom = true;
            new MutationObserver(fix).observe(document.documentElement, { subtree: true, childList: true, attributes: true, attributeFilter: ['content'] });
          }
        })();
    """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled")
    fun configure(web: WebView) {
        // Sized to its content (the default in Compose), a WebView gives pages no height: `height: 100%` is 0.
        web.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
        }
    }

    /** Call when a page has loaded (and when it first shows) so it can be zoomed. */
    fun allow(web: WebView) = web.evaluateJavascript(SCRIPT, null)
}

/**
 * A web view that keeps its touches: once a finger is down on it, nothing around it (the slideshow's swipe, a
 * scrolling list) takes the gesture, so pinches and pans reach the page.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class ZoomWebView(context: Context) : WebView(context) {
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN || event.pointerCount > 1) parent?.requestDisallowInterceptTouchEvent(true)
        return super.dispatchTouchEvent(event)
    }
}
