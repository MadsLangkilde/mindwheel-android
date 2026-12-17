package dk.langkilde.mindwheel.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.ui.graphics.vector.ImageVector
import dk.langkilde.mindwheel.remote.ChatItem

/** How the chat marks its messages: which carry a time, how wide the user's own get, and where outside ones came from. */
object MessageTimes {
    /** The user's bubbles never span more of the chat than this, so the replies on the left stand apart. */
    const val MINE_WIDTH = 0.78f

    /** Messages carry their time; the steps, the app's notes and the phone's own lines don't. */
    fun shows(item: ChatItem): Boolean = item.at != null && !item.local && item.role != "tool" && item.role != "status"

    fun outsideIcon(name: String): ImageVector {
        val n = name.lowercase()
        return if ("terminal" in n || "iterm" in n || "warp" in n || "command line" in n) Icons.Default.Terminal else Icons.Default.DesktopWindows
    }
}
