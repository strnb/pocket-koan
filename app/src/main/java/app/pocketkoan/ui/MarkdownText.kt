package app.pocketkoan.ui

import android.content.Context
import android.widget.TextView
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import io.noties.markwon.Markwon
import io.noties.markwon.ext.latex.JLatexMathPlugin
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.inlineparser.MarkwonInlineParserPlugin

private const val BODY_TEXT_SIZE = 17f
private const val INLINE_MATH_SP = 17f
private const val BLOCK_MATH_SP = 21f

private val TABLE_ROW = Regex("""^\s*\|.*\|\s*$""")
private val TABLE_SEPARATOR = Regex("""^\s*\|?[\s:-]+\|[\s|:-]*$""")

/**
 * Builds the Markwon instance used by the chat. Kept out of composables so an
 * instrumentation test can verify the plugin set without Compose.
 *
 * JLatexMathPlugin sizes are pixels, not sp; passing sp directly makes formulas
 * look half-size on high-density screens. Set [includeLatex] to false while a
 * message streams so half-typed formulas are not parsed on every token.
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
            JLatexMathPlugin.create(INLINE_MATH_SP * density, BLOCK_MATH_SP * density) { latex ->
                latex.inlinesEnabled(true)
                latex.blocksEnabled(true)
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

/** Two pipe rows or a `|---|` separator line mean the message contains a table. */
private fun hasTable(markdown: String): Boolean {
    var rows = 0
    for (line in markdown.lineSequence()) {
        if (TABLE_SEPARATOR.matches(line)) return true
        if (TABLE_ROW.matches(line) && ++rows == 2) return true
    }
    return false
}

/**
 * Renders assistant Markdown with LaTeX ($...$ and $$...$$), code blocks and tables.
 * Uses a TextView, so selection and links work as users expect.
 *
 * A message with a table scrolls horizontally instead of clipping the right columns.
 * Pass [streaming] = true while the answer arrives: LaTeX is skipped then, so formulas
 * show as plain text until the final render.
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
    val table = remember(markdown) { hasTable(markdown) }
    val scrollState = rememberScrollState()
    AndroidView(
        modifier = if (table) modifier.horizontalScroll(scrollState) else modifier,
        factory = { context ->
            TextView(context).apply {
                setTextIsSelectable(true)
                setLineSpacing(0f, 1.25f)
                textSize = BODY_TEXT_SIZE
            }
        },
        update = { view ->
            view.setTextColor(textColor)
            // Keeps TableSpan column widths instead of clipping them; prose in the same
            // message then scrolls sideways too rather than wrapping.
            view.setHorizontallyScrolling(table)
            activeMarkwon.setMarkdown(view, normalizeInlineLatex(markdown))
            // Markwon installs LinkMovementMethod when links are present; links from model
            // output must not open arbitrary schemes.
            view.movementMethod = SafeLinkMovementMethod()
        },
    )
}
