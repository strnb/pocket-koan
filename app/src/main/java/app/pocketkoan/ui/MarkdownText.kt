package app.pocketkoan.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import app.pocketkoan.ui.markdown.MarkdownBlocksView
import app.pocketkoan.ui.markdown.parseMarkdownBlocks

/**
 * Renders assistant Markdown: headings, paragraphs, lists, quotes, rules, fenced and
 * indented code, GFM tables, inline and display LaTeX.
 *
 * Prose wraps to the available width, code and wide tables scroll sideways inside their
 * own blocks. [streaming] = true keeps the same blocks and layout as the final answer;
 * only math is shown as raw TeX until the answer completes.
 */
@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    streaming: Boolean = false,
) {
    val blocks = remember(markdown) {
        try {
            parseMarkdownBlocks(markdown)
        } catch (e: RuntimeException) {
            null
        } catch (e: StackOverflowError) {
            null
        }
    }
    if (blocks == null) {
        // Belt and braces: the parser already guards itself, but broken input must never
        // take down the chat. Plain, selectable text is the last-resort rendering.
        Text(
            text = markdown,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 17.sp,
                lineHeight = 26.sp,
                color = MaterialTheme.colorScheme.onSurface,
            ),
            modifier = modifier,
        )
        return
    }
    MarkdownBlocksView(
        blocks = blocks,
        streaming = streaming,
        modifier = modifier.fillMaxWidth(),
    )
}
