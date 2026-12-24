package app.pocketkoan.ui.markdown

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pocketkoan.R
import org.scilab.forge.jlatexmath.TeXConstants
import org.scilab.forge.jlatexmath.TeXFormula
import ru.noties.jlatexmath.JLatexMathAndroid
import ru.noties.jlatexmath.awt.AndroidGraphics2D
import ru.noties.jlatexmath.awt.Color as JlmColor

/** Display math is a little larger than body text, as in printed formulas. */
private const val BLOCK_MATH_SP = 21f

internal data class LatexKey(
    val tex: String,
    val sizePx: Float,
    val colorArgb: Int,
    val style: Int,
)

internal sealed interface LatexRenderResult {
    data class Rendered(val image: ImageBitmap, val widthPx: Int, val heightPx: Int) : LatexRenderResult
    data object Failed : LatexRenderResult
}

private val latexCache = LatexLruCache<LatexKey, LatexRenderResult>(
    maxEntries = LATEX_CACHE_ENTRIES,
    maxWeight = MAX_LATEX_CACHE_PIXELS,
    weightOf = { result ->
        when (result) {
            is LatexRenderResult.Rendered -> result.widthPx.toLong() * result.heightPx.toLong()
            LatexRenderResult.Failed -> 1L
        }
    },
)

/**
 * Renders TeX with JLatexMath into a bitmap. The cache key includes the sanitized source,
 * pixel size (density and font scale), colour and TeX style, so a theme or font-scale
 * change always produces a fresh bitmap and never a stale or missing formula.
 *
 * Every failure mode (bad TeX, hostile input, absurd dimensions, missing JLatexMath init)
 * is a [LatexRenderResult.Failed]; callers show the raw TeX instead.
 */
internal object LatexRenderer {
    fun render(
        context: Context,
        tex: String,
        sizePx: Float,
        colorArgb: Int,
        style: Int,
    ): LatexRenderResult {
        val clean = sanitizeLatexSource(tex)
        if (!sizePx.isFinite() || sizePx < 1f || !isLatexSourceRenderable(clean)) {
            return LatexRenderResult.Failed
        }
        val key = LatexKey(clean, sizePx, colorArgb, style)
        latexCache.get(key)?.let { return it }
        val result = try {
            // The library ships a ContentProvider that does this; calling it explicitly keeps
            // formulas working even if that provider is stripped or disabled by the device.
            JLatexMathAndroid.init(context.applicationContext)
            val formula = TeXFormula(clean)
            val icon = formula.createTeXIcon(style, sizePx)
            icon.setForeground(JlmColor(colorArgb))
            val width = icon.iconWidth
            val height = icon.iconHeight
            if (!isLatexBitmapSizeAllowed(width, height)) {
                LatexRenderResult.Failed
            } else {
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                val graphics = AndroidGraphics2D()
                graphics.setCanvas(canvas)
                icon.paintIcon(null, graphics, 0, 0)
                LatexRenderResult.Rendered(bitmap.asImageBitmap(), width, height)
            }
        } catch (t: Throwable) {
            // JLatexMath throws ParseException, IllegalArgument/Runtime exceptions and even
            // StackOverflowError on broken TeX; all of them mean "show the source".
            LatexRenderResult.Failed
        }
        latexCache.put(key, result)
        return result
    }
}

/** Control characters other than newline/tab are shown as a replacement glyph. */
internal fun sanitizeForDisplay(text: String): String {
    var needsWork = false
    for (ch in text) {
        val code = ch.code
        if ((code < 0x20 && ch != '\n' && ch != '\t') || code == 0x7F) {
            needsWork = true
            break
        }
    }
    if (!needsWork) return text
    val out = StringBuilder(text.length)
    for (ch in text) {
        val code = ch.code
        val bad = (code < 0x20 && ch != '\n' && ch != '\t') || code == 0x7F
        out.append(if (bad) '\uFFFD' else ch)
    }
    return out.toString()
}

internal fun rawMathText(tex: String, closed: Boolean): String =
    if (closed) "\$$tex\$" else "\$\$$tex"

/** Draws a cached formula bitmap produced by [LatexRenderer] inside an inline placeholder. */
@Composable
internal fun FormulaImage(image: ImageBitmap, modifier: Modifier = Modifier) {
    Image(bitmap = image, contentDescription = null, modifier = modifier)
}

/**
 * Raw TeX for formulas while streaming or for an unclosed `$$` block. Never rendered by
 * JLatexMath, so half-typed input cannot break the preview.
 */
@Composable
internal fun RawMathBlock(tex: String, modifier: Modifier = Modifier) {
    val display = sanitizeForDisplay(tex).ifBlank { "$$" }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    ) {
        Text(
            text = display,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}

/**
 * Display formula: centered when it fits, horizontally scrollable when wider than the
 * available width. On failure shows the raw TeX with a localized note, never an empty gap.
 */
@Composable
internal fun LatexBlock(
    tex: String,
    modifier: Modifier = Modifier,
    showCopy: Boolean = true,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val color = MaterialTheme.colorScheme.onSurface
    val colorArgb = color.toArgb()
    val sizePx = with(density) { BLOCK_MATH_SP.sp.toPx() }
    val result = remember(context, tex, sizePx, colorArgb) {
        LatexRenderer.render(context, tex, sizePx, colorArgb, TeXConstants.STYLE_DISPLAY)
    }
    when (result) {
        is LatexRenderResult.Rendered -> {
            BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
                val viewportPx = constraints.maxWidth
                val leadingPadPx = if (viewportPx == Constraints.Infinity) {
                    0
                } else {
                    maxOf(0, (viewportPx - result.widthPx) / 2)
                }
                val leadingPad = with(density) { leadingPadPx.toDp() }
                val scroll = rememberScrollState()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(scroll),
                ) {
                    Image(
                        bitmap = result.image,
                        contentDescription = sanitizeForDisplay(tex),
                        modifier = Modifier.padding(start = leadingPad, top = 8.dp, bottom = 8.dp),
                    )
                }
            }
        }
        LatexRenderResult.Failed -> LatexFallback(tex = tex, modifier = modifier, showCopy = showCopy)
    }
}

@Composable
private fun LatexFallback(tex: String, modifier: Modifier = Modifier, showCopy: Boolean) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Text(
                text = stringResource(R.string.render_formula_failed),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = sanitizeForDisplay(tex),
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (showCopy) {
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(tex))
                        Toast.makeText(context, context.getString(R.string.formula_copied), Toast.LENGTH_SHORT).show()
                    },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text(
                        text = stringResource(R.string.render_copy_formula),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}
