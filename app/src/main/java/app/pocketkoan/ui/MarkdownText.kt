package app.pocketkoan.ui

import android.content.Context
import android.widget.TextView
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.noties.markwon.Markwon
import io.noties.markwon.ext.latex.JLatexMathPlugin
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.inlineparser.MarkwonInlineParserPlugin

private const val BODY_TEXT_SIZE = 17f
private const val INLINE_MATH_SP = 17f
private const val BLOCK_MATH_SP = 21f

private val TABLE_SEPARATOR = Regex("""^\s*\|?[\s:-]+\|[\s|:-]*$""")
private val PIPE_LINE = Regex("""^\s*\|.*$""")

/**
 * The message split into plain prose and tables.
 *
 * A table is rendered in its own scrolling box, so a wide matrix never drags the
 * surrounding paragraphs sideways with it.
 */
internal sealed interface MarkdownSegment {
    data class Prose(val text: String) : MarkdownSegment
    data class Table(val text: String) : MarkdownSegment
}

/**
 * Splits Markdown at table boundaries. A table starts at a `|---|` separator line and
 * grows backwards and forwards over contiguous pipe lines; everything else stays prose.
 * A lone line with a pipe is prose: without a separator it is not a Markdown table.
 */
internal fun splitTableSegments(markdown: String): List<MarkdownSegment> {
    val lines = markdown.lines()
    val table = BooleanArray(lines.size)
    lines.forEachIndexed { index, line ->
        if (!TABLE_SEPARATOR.matches(line)) return@forEachIndexed
        var start = index
        while (start > 0 && PIPE_LINE.matches(lines[start - 1])) start--
        var end = index
        while (end + 1 < lines.size && PIPE_LINE.matches(lines[end + 1])) end++
        for (i in start..end) table[i] = true
    }
    if (table.none { it }) return listOf(MarkdownSegment.Prose(markdown))

    val segments = mutableListOf<MarkdownSegment>()
    var i = 0
    while (i < lines.size) {
        if (table[i]) {
            val start = i
            while (i < lines.size && table[i]) i++
            segments += MarkdownSegment.Table(lines.subList(start, i).joinToString("\n"))
        } else {
            val start = i
            while (i < lines.size && !table[i]) i++
            val text = lines.subList(start, i).joinToString("\n")
            if (text.isNotBlank()) segments += MarkdownSegment.Prose(text)
        }
    }
    return segments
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
    if (segments.size <= 1 && segments.firstOrNull() is MarkdownSegment.Prose) {
        ProseText(segments.first().let { it as MarkdownSegment.Prose }.text, activeMarkwon, textColor, modifier)
        return
    }
    Column(modifier = modifier.fillMaxWidth()) {
        segments.forEach { segment ->
            when (segment) {
                is MarkdownSegment.Prose ->
                    ProseText(segment.text, activeMarkwon, textColor, Modifier)
                is MarkdownSegment.Table ->
                    TableText(segment.text, activeMarkwon, textColor, Modifier)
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
            markwon.setMarkdown(view, normalizeInlineLatex(markdown))
            view.movementMethod = SafeLinkMovementMethod()
        },
    )
}

/** A table in its own horizontally scrolling box; nothing else moves with it. */
@Composable
private fun TableText(
    markdown: String,
    markwon: Markwon,
    textColor: Int,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    // Markwon splits the measured width evenly between columns, so on a phone a six-column
    // table wraps every word. A minimum width per column makes the table wider than the
    // screen, which is what the horizontal scroll is for.
    val columns = remember(markdown) {
        markdown.lineSequence()
            .firstOrNull { it.trimStart().startsWith("|") }
            ?.trim()?.trim('|')?.count { it == '|' }?.plus(1)
            ?: 1
    }
    val tableWidth = remember(columns) {
        (columns.coerceIn(1, 8) * 150).dp
    }
    androidx.compose.foundation.layout.Box(
        modifier = modifier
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
                markwon.setMarkdown(view, markdown)
                view.movementMethod = SafeLinkMovementMethod()
            },
        )
    }
}
