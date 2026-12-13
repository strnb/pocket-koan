package app.pocketkoan.ui

import android.content.Context
import android.widget.TextView
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.pocketkoan.R
import io.noties.markwon.Markwon
import io.noties.markwon.ext.latex.JLatexMathPlugin
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.inlineparser.MarkwonInlineParserPlugin

private const val BODY_TEXT_SIZE = 17f
private const val INLINE_MATH_SP = 17f
private const val BLOCK_MATH_SP = 21f

private val DELIMITER_CELL = Regex("""^\s*:?-{1,}:?\s*$""")
private const val MIN_TABLE_COLUMNS = 1
private const val MAX_TABLE_COLUMNS = 12
private const val COLUMN_WIDTH_DP = 150

/**
 * The message split into plain prose and tables.
 *
 * A table is rendered in its own scrolling box, so a wide matrix never drags the
 * surrounding paragraphs sideways with it. [columns] is taken from the delimiter row.
 */
internal sealed interface MarkdownSegment {
    data class Prose(val text: String) : MarkdownSegment
    data class Table(val text: String, val columns: Int) : MarkdownSegment
}

/**
 * Splits Markdown at table boundaries. A table starts at a line with an unescaped pipe
 * followed by a delimiter row (`---`, `:---:`, ...) and grows over contiguous rows with
 * an unescaped pipe. The leading pipe is optional (GFM), and fenced code blocks are
 * never inspected: a pipe table shown as an example stays inside its code block.
 */
internal fun splitTableSegments(markdown: String): List<MarkdownSegment> {
    val lines = markdown.lines()
    val inTable = BooleanArray(lines.size)
    val columnsAt = IntArray(lines.size)
    var fenceChar: Char? = null
    var fenceLen = 0
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        if (fenceChar != null) {
            if (closesFence(line, fenceChar, fenceLen)) {
                fenceChar = null
                fenceLen = 0
            }
            i++
            continue
        }
        val fence = fenceStart(line)
        if (fence != null) {
            fenceChar = fence.first
            fenceLen = fence.second
            i++
            continue
        }

        val columns = delimiterColumns(line)
        if (columns != null && i > 0 && hasUnescapedPipe(line) && !inTable[i - 1] &&
            !isDelimiterLine(lines[i - 1]) && hasUnescapedPipe(lines[i - 1])
        ) {
            val clamped = columns.coerceIn(MIN_TABLE_COLUMNS, MAX_TABLE_COLUMNS)
            inTable[i - 1] = true
            inTable[i] = true
            columnsAt[i - 1] = clamped
            var end = i + 1
            while (end < lines.size && !inTable[end] && hasUnescapedPipe(lines[end]) &&
                !isDelimiterLine(lines[end]) && fenceStart(lines[end]) == null
            ) {
                inTable[end] = true
                end++
            }
            i = end
            continue
        }
        i++
    }
    if (inTable.none { it }) return listOf(MarkdownSegment.Prose(markdown))

    val segments = mutableListOf<MarkdownSegment>()
    var start = 0
    while (start < lines.size) {
        if (inTable[start]) {
            val tableStart = start
            while (start < lines.size && inTable[start]) start++
            segments += MarkdownSegment.Table(
                text = lines.subList(tableStart, start).joinToString("\n"),
                columns = columnsAt[tableStart].coerceIn(MIN_TABLE_COLUMNS, MAX_TABLE_COLUMNS),
            )
        } else {
            val proseStart = start
            while (start < lines.size && !inTable[start]) start++
            val text = lines.subList(proseStart, start).joinToString("\n")
            // Blank lines stay in the prose, so paragraphs around a table never glue together.
            if (text.isNotBlank()) segments += MarkdownSegment.Prose(text)
        }
    }
    return segments
}

/** Opening fence kind and length, or null when the line is not a fence. */
private fun fenceStart(line: String): Pair<Char, Int>? {
    var i = 0
    while (i < line.length && (line[i] == ' ' || line[i] == '\t')) i++
    if (i >= line.length) return null
    val c = line[i]
    if (c != '`' && c != '~') return null
    var run = 0
    while (i + run < line.length && line[i + run] == c) run++
    return if (run >= 3) c to run else null
}

private fun closesFence(line: String, fenceChar: Char, fenceLen: Int): Boolean {
    var i = 0
    while (i < line.length && (line[i] == ' ' || line[i] == '\t')) i++
    var run = 0
    while (i + run < line.length && line[i + run] == fenceChar) run++
    if (run < fenceLen) return false
    var rest = i + run
    while (rest < line.length && (line[rest] == ' ' || line[rest] == '\t')) rest++
    return rest == line.length
}

/** Number of columns in a delimiter row, or null when the line is not one. */
private fun delimiterColumns(line: String): Int? {
    val trimmed = line.trim()
    if (trimmed.isEmpty()) return null
    var cells = splitCells(trimmed)
    if (cells.first().isBlank()) cells = cells.drop(1)
    if (cells.isNotEmpty() && cells.last().isBlank()) cells = cells.dropLast(1)
    if (cells.isEmpty()) return null
    if (cells.any { !DELIMITER_CELL.matches(it) }) return null
    return cells.size
}

private fun isDelimiterLine(line: String): Boolean = delimiterColumns(line) != null

private fun hasUnescapedPipe(line: String): Boolean {
    var i = 0
    while (i < line.length) {
        when (line[i]) {
            '\\' -> i += 2
            '|' -> return true
            else -> i++
        }
    }
    return false
}

/** Splits a row on unescaped pipes; `\|` stays inside the cell. */
private fun splitCells(line: String): List<String> {
    val cells = mutableListOf<String>()
    val current = StringBuilder()
    var i = 0
    while (i < line.length) {
        val c = line[i]
        when {
            c == '\\' && i + 1 < line.length && line[i + 1] == '|' -> {
                current.append('|')
                i += 2
            }
            c == '|' -> {
                cells += current.toString()
                current.setLength(0)
                i++
            }
            else -> {
                current.append(c)
                i++
            }
        }
    }
    cells += current.toString()
    return cells
}

/**
 * Builds the Markwon instance used by the chat. Kept out of composables so an
 * instrumentation test can verify the plugin set without Compose.
 *
 * JLatexMathPlugin sizes are pixels, not sp; passing sp directly makes formulas look
 * half-size on high-density screens. Block math is disabled: a block-level span creates
 * its own line box and sits about half a line below the surrounding text, which is the
 * misalignment users notice. Inline rendering keeps every formula on the text baseline.
 */
fun createMarkwon(
    context: Context,
    textColor: Int,
    includeLatex: Boolean = true,
): Markwon {
    val builder = Markwon.builder(context)
        .usePlugin(MarkwonInlineParserPlugin.create())
        .usePlugin(TablePlugin.create(context))
    if (includeLatex) {
        val density = context.resources.displayMetrics.scaledDensity
        builder.usePlugin(
            JLatexMathPlugin.create(INLINE_MATH_SP * density) { latex ->
                latex.inlinesEnabled(true)
                latex.blocksEnabled(false)
                latex.theme().textColor(textColor)
            },
        )
    }
    return builder.build()
}

/**
 * One instance per screen; building it per message is wasteful.
 * Pass [includeLatex] = false to get the streaming instance.
 */
@Composable
fun rememberMarkwon(includeLatex: Boolean = true): Markwon {
    val context = LocalContext.current
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    return remember(context, textColor, includeLatex) {
        createMarkwon(context, textColor, includeLatex)
    }
}

/**
 * Renders assistant Markdown with LaTeX ($...$ and $$...$$), code blocks and tables.
 * Uses a TextView, so selection and links work as users expect.
 *
 * Prose wraps to the screen. Only table segments scroll horizontally, each in its own
 * box. Pass [streaming] = true while the answer arrives: LaTeX is skipped then, so
 * formulas show as plain text until the final render.
 */
@Composable
fun MarkdownText(
    markdown: String,
    markwon: Markwon,
    modifier: Modifier = Modifier,
    streaming: Boolean = false,
) {
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val activeMarkwon = if (streaming) rememberMarkwon(includeLatex = false) else markwon
    val segments = remember(markdown) { splitTableSegments(markdown) }
    // While streaming there is no LaTeX plugin, so rewriting `$x$` to `$$x$$` would show
    // the dollars instead of hiding them. Normalize only when a formula can be rendered.
    val normalize = !streaming
    if (segments.size <= 1 && segments.firstOrNull() is MarkdownSegment.Prose) {
        ProseText(
            markdown = (segments.first() as MarkdownSegment.Prose).text,
            markwon = activeMarkwon,
            textColor = textColor,
            normalize = normalize,
            modifier = modifier,
        )
        return
    }
    Column(modifier = modifier.fillMaxWidth()) {
        segments.forEach { segment ->
            when (segment) {
                is MarkdownSegment.Prose ->
                    ProseText(segment.text, activeMarkwon, textColor, normalize, Modifier)
                is MarkdownSegment.Table ->
                    TableText(segment.text, segment.columns, activeMarkwon, textColor, Modifier)
            }
        }
    }
}

/** Wrapping text: the normal case for a message. */
@Composable
private fun ProseText(
    markdown: String,
    markwon: Markwon,
    textColor: Int,
    normalize: Boolean,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        modifier = modifier.fillMaxWidth(),
        factory = { context ->
            TextView(context).apply {
                setTextIsSelectable(true)
                setLineSpacing(0f, 1.25f)
                textSize = BODY_TEXT_SIZE
            }
        },
        update = { view ->
            view.setTextColor(textColor)
            view.setHorizontallyScrolling(false)
            markwon.setMarkdown(view, if (normalize) normalizeInlineLatex(markdown) else markdown)
            view.movementMethod = SafeLinkMovementMethod()
        },
    )
}

/** A table in its own horizontally scrolling box; nothing else moves with it. */
@Composable
private fun TableText(
    markdown: String,
    columns: Int,
    markwon: Markwon,
    textColor: Int,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    // Markwon splits the measured width evenly between columns, so on a phone a six-column
    // table wraps every word. A minimum width per column makes the table wider than the
    // screen, which is what the horizontal scroll is for. fontScale is deliberately not
    // applied: the fixed width keeps the column layout stable at every text size.
    val tableWidth = (columns.coerceIn(MIN_TABLE_COLUMNS, MAX_TABLE_COLUMNS) * COLUMN_WIDTH_DP).dp
    // The copy button sits below the table, not on top of it: as an overlay it covered the
    // header of the last column, and the table is the thing the user came to read.
    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scroll),
        ) {
            AndroidView(
                modifier = Modifier
                    // A fixed width wider than the screen: Markwon divides exactly this width
                    // between the columns, so cells stop wrapping. The box scrolls sideways.
                    .width(tableWidth)
                    .heightIn(min = 1.dp),
                factory = { context ->
                    TextView(context).apply {
                        setTextIsSelectable(true)
                        setLineSpacing(0f, 1.2f)
                        textSize = BODY_TEXT_SIZE
                    }
                },
                update = { view ->
                    view.setTextColor(textColor)
                    view.setHorizontallyScrolling(true)
                    markwon.setMarkdown(view, normalizeInlineLatex(markdown))
                    view.movementMethod = SafeLinkMovementMethod()
                },
            )
        }
        IconButton(
            onClick = {
                clipboard.setText(AnnotatedString(markdown))
                Toast.makeText(context, context.getString(R.string.table_copy), Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier
                .align(Alignment.End)
                .size(32.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_copy),
                contentDescription = stringResource(R.string.table_copy),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(15.dp),
            )
        }
    }
}
