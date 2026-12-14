package dk.langkilde.mindwheel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Above a session's messages, for one started incognito (`keeping: incognito`): a quiet line saying so. Every other
 * session is saved where it belongs by itself, so there is nothing to choose.
 */
@Composable
fun IncognitoLine(keeping: String?) {
    if (keeping != "incognito") return
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))) {
        Text(
            "Incognito: not saved, nothing from it goes into the knowledge base, and it's gone when MindWheel closes on the Mac.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
        HorizontalDivider()
    }
}
