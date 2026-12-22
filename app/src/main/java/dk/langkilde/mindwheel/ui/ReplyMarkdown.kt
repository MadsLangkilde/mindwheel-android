package dk.langkilde.mindwheel.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dk.langkilde.mindwheel.remote.MarkdownListItem
import dk.langkilde.mindwheel.remote.MarkdownRun
import dk.langkilde.mindwheel.remote.MarkdownRuns
import dk.langkilde.mindwheel.remote.PlainCopy
import kotlinx.coroutines.delay

/**
 * A reply's Markdown text as [markdownish] draws it, with its lists, tables and code blocks drawn apart, each with a
 * button beside it that copies it as simple text ([PlainCopy]).
 */
@Composable
fun ReplyMarkdown(
    markdown: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyMedium,
    onLink: ((String) -> Unit)? = null, linkColor: Color = Color.Unspecified,
) {
    val runs = remember(markdown) { MarkdownRuns.split(markdown) }
    val only = runs.singleOrNull() as? MarkdownRun.Prose
    if (only != null || runs.isEmpty()) {
        SelectionContainer(modifier) { Text(markdownish(only?.markdown ?: markdown, onLink, linkColor), style = style) }
        return
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        runs.forEach { run ->
            when (run) {
                is MarkdownRun.Prose -> SelectionContainer { Text(markdownish(run.markdown, onLink, linkColor), style = style) }
                is MarkdownRun.Items -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    SelectionContainer(Modifier.weight(1f)) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            run.items.forEach { ListItemRow(it, style, onLink, linkColor) }
                        }
                    }
                    CopyTextButton(PlainCopy.items(run.items), "list")
                }
                is MarkdownRun.Table -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    MarkdownTable(run.header, run.rows, style, onLink, linkColor, Modifier.weight(1f))
                    CopyTextButton(PlainCopy.table(run.header, run.rows), "table")
                }
                is MarkdownRun.Code -> CodeBlock(run.language, run.code)
            }
        }
    }
}

@Composable
private fun ListItemRow(item: MarkdownListItem, style: TextStyle, onLink: ((String) -> Unit)?, linkColor: Color) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.padding(start = (minOf(item.indent, 4) * 16).dp), verticalAlignment = Alignment.Top) {
        val checked = item.checked
        if (checked != null) {
            Icon(
                if (checked) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                contentDescription = if (checked) "Done" else "Not done",
                tint = if (checked) cs.primary else LocalContentColor.current.copy(alpha = 0.7f),
                modifier = Modifier.padding(top = 2.dp, end = 6.dp).size(16.dp),
            )
        }
        if (item.marker.isNotEmpty()) {
            Text(
                item.marker, style = style, color = LocalContentColor.current.copy(alpha = 0.7f),
                modifier = Modifier.widthIn(min = if (item.marker.length > 1) 18.dp else 10.dp).padding(end = 6.dp),
            )
        }
        Text(markdownish(item.text, onLink, linkColor), style = style, modifier = Modifier.weight(1f))
    }
}

/**
 * A Markdown table in a box of its own. Wide enough for every column, it is a grid whose cells wrap inside their
 * column; narrower, each row is a card of "Header: value" lines. Either way no text runs past its border.
 */
@Composable
private fun MarkdownTable(
    header: List<String>, rows: List<List<String>>, style: TextStyle, onLink: ((String) -> Unit)?, linkColor: Color,
    modifier: Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val columns = maxOf(header.size, rows.maxOfOrNull { it.size } ?: 0).coerceAtLeast(1)
    Surface(color = cs.surfaceContainerHighest, shape = RoundedCornerShape(10.dp), modifier = modifier) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val grid = maxWidth >= MIN_COLUMN * columns || rows.isEmpty()
            SelectionContainer {
                if (grid) {
                    Column(Modifier.fillMaxWidth()) {
                        TableRow(header, columns, style.copy(fontWeight = FontWeight.SemiBold), onLink, linkColor,
                            Modifier.background(cs.onSurface.copy(alpha = 0.05f)))
                        rows.forEach { r ->
                            HorizontalDivider(color = cs.outlineVariant)
                            TableRow(r, columns, style, onLink, linkColor)
                        }
                    }
                } else {
                    Column(Modifier.fillMaxWidth()) {
                        rows.forEachIndexed { i, r ->
                            if (i > 0) HorizontalDivider(color = cs.outlineVariant)
                            Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                (0 until columns).forEach { c ->
                                    val value = r.getOrNull(c).orEmpty()
                                    val name = header.getOrNull(c).orEmpty()
                                    if (value.isNotBlank()) {
                                        Text(buildAnnotatedString {
                                            if (name.isNotBlank()) {
                                                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(markdownish(name)) }
                                                append(": ")
                                            }
                                            append(markdownish(value, onLink, linkColor))
                                        }, style = style, modifier = Modifier.fillMaxWidth())
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val MIN_COLUMN = 88.dp

@Composable
private fun TableRow(
    cells: List<String>, columns: Int, style: TextStyle, onLink: ((String) -> Unit)?, linkColor: Color,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        (0 until columns).forEach { c ->
            Text(
                markdownish(cells.getOrNull(c).orEmpty(), onLink, linkColor), style = style,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
    }
}

/** A code block as written, in monospace that wraps inside its box, with a button that copies it. */
@Composable
private fun CodeBlock(language: String, code: String) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainerHighest, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(language.ifBlank { "code" }, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f))
                CopyTextButton(code, "code", plain = false)
            }
            HorizontalDivider(color = cs.outlineVariant)
            SelectionContainer {
                Text(
                    code, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                )
            }
        }
    }
}

/** Copies [text]; the icon turns to a check for a moment to say it did. */
@Composable
fun CopyTextButton(text: String, what: String, modifier: Modifier = Modifier, plain: Boolean = true) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }
    val label = if (plain) "Copy the $what as simple text" else "Copy the $what"
    Box(
        modifier.size(36.dp).clip(CircleShape)
            .clickable(onClickLabel = label) {
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(what, text))
                copied = true
            }
            .semantics { contentDescription = if (copied) "Copied" else label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (copied) MwIcons.Check else MwIcons.Copy, contentDescription = null,
            tint = if (copied) cs.primary else LocalContentColor.current.copy(alpha = 0.7f), modifier = Modifier.size(18.dp),
        )
    }
}
