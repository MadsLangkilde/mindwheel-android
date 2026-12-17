package dk.langkilde.mindwheel.ui

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos

/**
 * Tap to first content, in the log (`adb logcat -s MWLoad`): a move marks the screen it goes to, and the screen says
 * when its content first drew. Only the first draw after each move counts.
 */
object LoadTimer {
    private const val TAG = "MWLoad"
    @Volatile private var markedAt = 0L
    @Volatile private var markedScreen: String? = null

    fun mark(screen: Screen) {
        markedAt = SystemClock.uptimeMillis()
        markedScreen = screen::class.simpleName
    }

    fun shown(place: String) {
        val at = markedAt
        if (at == 0L) return
        markedAt = 0L
        Log.i(TAG, "$place ${SystemClock.uptimeMillis() - at} ms (after a move to ${markedScreen})")
    }
}

/** Logs [place]'s tap-to-first-content once [hasContent] is true, on the frame that shows it. */
@Composable
fun FirstContent(place: String, hasContent: Boolean) {
    LaunchedEffect(hasContent) {
        if (hasContent) {
            withFrameNanos { }
            LoadTimer.shown(place)
        }
    }
}
