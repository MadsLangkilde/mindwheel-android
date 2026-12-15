package dk.langkilde.mindwheel.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.remote.RetryOffer

/** Under a session's last error: Try Again. */
@Composable
fun RetryLine(offer: RetryOffer, retrying: Boolean, onRetry: () -> Unit) {
    OutlinedButton(onClick = onRetry, enabled = !retrying, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
        if (retrying) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
        else Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
        Text("Try again", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp))
    }
}
