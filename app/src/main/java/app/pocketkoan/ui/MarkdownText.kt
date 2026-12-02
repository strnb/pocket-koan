package app.pocketkoan.ui

import android.content.Context
import android.widget.TextView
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

/**
 * Builds the Markwon instance used by the chat. Kept out of composables so an
 * instrumentation test can verify the plugin set without Compose.
 *
 * JLatexMathPlugin sizes are pixels, not sp; passing sp directly makes formulas
 * look half-size on high-density screens.
 */
fun createMarkwon(context: Context, textColor: Int): Markwon {
    val density = context.resources.displayMetrics.scaledDensity
    val inlineMathPx = INLINE_MATH_SP * density
    val blockMathPx = BLOCK_MATH_SP * density

    return Markwon.builder(context)
        .usePlugin(MarkwonInlineParserPlugin.create())
        .usePlugin(TablePlugin.create(context))
        .usePlugin(
            JLatexMathPlugin.create(inlineMathPx, blockMathPx) { builder ->
                builder.inlinesEnabled(true)
                builder.blocksEnabled(true)
                builder.theme().textColor(textColor)
            },
        )
        .build()
}

/** One instance per screen; building it per message is wasteful. */
@Composable
fun rememberMarkwon(): Markwon {
    val context = LocalContext.current
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    return remember(context, textColor) { createMarkwon(context, textColor) }
}

/**
 * Renders assistant Markdown with LaTeX ($...$ and $$...$$), code blocks and tables.
 * Uses a TextView, so selection and links work as users expect.
 */
@Composable
fun MarkdownText(
    markdown: String,
    markwon: Markwon,
    modifier: Modifier = Modifier,
) {
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    AndroidView(
        modifier = modifier,
        factory = { context ->
            TextView(context).apply {
                setTextIsSelectable(true)
                setLineSpacing(0f, 1.25f)
                textSize = BODY_TEXT_SIZE
            }
        },
        update = { view ->
            view.setTextColor(textColor)
            markwon.setMarkdown(view, normalizeInlineLatex(markdown))
            // Markwon installs LinkMovementMethod when links are present; links from model
            // output must not open arbitrary schemes.
            view.movementMethod = SafeLinkMovementMethod()
        },
    )
}
