package dk.langkilde.mindwheel

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import dk.langkilde.mindwheel.remote.SignInCallback
import dk.langkilde.mindwheel.ui.MindWheelRoot
import dk.langkilde.mindwheel.ui.MindWheelTheme
import dk.langkilde.mindwheel.ui.ProvideApp
import dk.langkilde.mindwheel.ui.Screen

class MainActivity : ComponentActivity() {
    /** A screen a notification asked for; it opens on top of where the user is, so back returns there. */
    private val open = mutableStateOf<Screen?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) open.value = screenFor(intent)
        val app = application as MindWheelApp
        setContent {
            ProvideApp(app) {
                val settings by app.settings.collectAsState()
                MindWheelTheme(wallpaperColours = settings.wallpaperColours) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        MindWheelRoot(open = open.value, onOpened = { open.value = null })
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        screenFor(intent)?.let { open.value = it }
    }

    override fun onStart() {
        super.onStart()
        (application as MindWheelApp).appShown()
    }

    override fun onStop() {
        super.onStop()
        (application as MindWheelApp).appHidden()
    }

    companion object {
        const val EXTRA_OPEN = "dk.langkilde.mindwheel.OPEN"
        const val OPEN_VOICE = "voice"
        const val OPEN_MEETING = "meeting"
        const val OPEN_LIVE = "live"
        const val EXTRA_SESSION = "dk.langkilde.mindwheel.SESSION"

        fun screenFor(intent: Intent?): Screen? = if (intent?.data?.scheme == "mindwheel") {
            if (intent.data?.host == SignInCallback.RETURN_HOST) null else Screen.OtherMindWheels(intent.data.toString())
        } else when (intent?.getStringExtra(EXTRA_OPEN)) {
            OPEN_VOICE -> Screen.Voice
            OPEN_MEETING -> Screen.LiveMeeting
            OPEN_LIVE -> intent.getStringExtra(EXTRA_SESSION)?.let { Screen.SessionChat(it, "Session") }
            else -> null
        }
    }
}
