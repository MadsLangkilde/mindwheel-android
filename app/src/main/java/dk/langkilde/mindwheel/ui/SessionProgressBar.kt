package dk.langkilde.mindwheel.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.remote.SessionProgress

/**
 * Where the session is in its work, in one quiet line at the top of the session: a dot per step, the step it is on,
 * and what it does now and next. A tap shows every step, another hides them. It changes in place and never adds to
 * the conversation.
 */
@Composable
fun SessionProgressBar(progress: SessionProgress, working: Boolean, key: String) {
    val cs = MaterialTheme.colorScheme
    var open by rememberSaveable(key) { mutableStateOf(false) }
    val detail = progress.detail(working)
    Column(Modifier.fillMaxWidth().background(cs.primary.copy(alpha = 0.05f))) {
        Column(
            Modifier.fillMaxWidth()
                .clickable(onClickLabel = if (open) "Hide the steps" else "Show every step") { open = !open }
                .animateContentSize(tween(220))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                StepDots(progress, Modifier.padding(top = 7.dp, end = 8.dp))
                Text(progress.headline, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f))
                Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null,
                    tint = cs.onSurfaceVariant.copy(alpha = 0.7f), modifier = Modifier.padding(start = 4.dp).size(20.dp))
            }
            if (detail.isNotEmpty()) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            if (open) StepList(progress, Modifier.padding(top = 4.dp))
        }
        HorizontalDivider()
    }
}

@Composable
private fun StepDots(progress: SessionProgress, modifier: Modifier = Modifier) {
    Row(modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        progress.steps.indices.forEach { i ->
            val state = progress.stateOf(i)
            val width by animateDpAsState(if (state == SessionProgress.Step.CURRENT) 14.dp else 6.dp, tween(250), label = "dot")
            val color by animateColorAsState(stepColor(state), tween(250), label = "dot")
            Box(Modifier.width(width).height(6.dp).background(color, RoundedCornerShape(3.dp)))
        }
    }
}

@Composable
private fun stepColor(state: SessionProgress.Step): Color {
    val cs = MaterialTheme.colorScheme
    return when (state) {
        SessionProgress.Step.DONE -> cs.primary.copy(alpha = 0.55f)
        SessionProgress.Step.CURRENT -> cs.primary
        SessionProgress.Step.LATER -> cs.onSurfaceVariant.copy(alpha = 0.25f)
    }
}

@Composable
private fun StepList(progress: SessionProgress, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        progress.steps.forEachIndexed { i, step ->
            val state = progress.stateOf(i)
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    when (state) {
                        SessionProgress.Step.DONE -> Icons.Default.CheckCircle
                        SessionProgress.Step.CURRENT -> Icons.Default.RadioButtonChecked
                        SessionProgress.Step.LATER -> Icons.Default.RadioButtonUnchecked
                    },
                    contentDescription = when (state) {
                        SessionProgress.Step.DONE -> "Done"
                        SessionProgress.Step.CURRENT -> "Current step"
                        SessionProgress.Step.LATER -> "Still to come"
                    },
                    tint = if (state == SessionProgress.Step.LATER) cs.onSurfaceVariant else cs.primary,
                    modifier = Modifier.padding(top = 2.dp, end = 8.dp).size(16.dp),
                )
                Text(
                    step, style = MaterialTheme.typography.bodyMedium,
                    color = if (state == SessionProgress.Step.CURRENT) cs.onSurface else cs.onSurfaceVariant,
                    fontWeight = if (state == SessionProgress.Step.CURRENT) FontWeight.Medium else null,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
