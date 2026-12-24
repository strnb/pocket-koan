package app.pocketkoan.ui.markdown

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import app.pocketkoan.R
import app.pocketkoan.ui.SafeLinkMovementMethod
import org.scilab.forge.jlatexmath.TeXConstants

private val BLOCK_SPACING = 8.dp
private const val MAX_LIST_RENDER_DEPTH = 6
private const val MAX_INLINE_MATH_PER_BLOCK = 128
private const val TABLE_CELL_TEXT_SP = 15f
private const val TABLE_CELL_LINE_SP = 22f
private const val CODE_TEXT_SP = 14f
private const val CODE_LINE_SP = 20f

/**
 * Whole-answer Markdown renderer. Each block lives in its own keyed composition slot;
 * while streaming, finished prefix blocks parse to equal values and their remembered work
 * (inline tokens, formula bitmaps) is reused, only the growing tail changes.
 */
@Composable
internal fun MarkdownBlocksView(
    blocks: List<MdBlock>,
    streaming: Boolean,
    modifier: Modifier = Modifier,
) {
    val contentColor = MaterialTheme.colorScheme.onSurface
    SelectionContainer(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(BLOCK_SPACING),
        ) {
            blocks.forEachIndexed { index, block ->
                // Index is the stable slot: appending text never renumbers finished blocks.
                key("md-block-$index") {
                    MarkdownBlockView(
                        block = block,
                        streaming = streaming,
                        depth = 0,
                        contentColor = contentColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun MarkdownBlockView(
    block: MdBlock,
    streaming: Boolean,
    depth: Int,
    contentColor: Color,
) {
    when (block) {
        is MdBlock.Heading -> InlineMarkdown(
            text = block.text,
            style = headingStyle(block.level),
            streaming = streaming,
            color = contentColor,
        )
        is MdBlock.Paragraph -> InlineMarkdown(
            text = block.text,
            style = bodyStyle(),
            streaming = streaming,
            color = contentColor,
        )
        is MdBlock.CodeBlock -> CodeBlockView(block)
        is MdBlock.MathBlock -> {
            if (streaming || !block.closed) {
                RawMathBlock(tex = block.tex)
            } else {
                LatexBlock(tex = block.tex)
            }
        }
        is MdBlock.ListBlock -> ListBlockView(block, streaming, depth, contentColor)
        is MdBlock.Quote -> QuoteBlock(block, streaming, depth)
        is MdBlock.Table -> TableBlockView(block, streaming, contentColor)
        MdBlock.Rule -> HorizontalDivider(
            modifier = Modifier.padding(vertical = 2.dp),
            color = MaterialTheme.colorScheme.outlineVariant,
        )
    }
}

@Composable
private fun bodyStyle(): TextStyle =
    MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 26.sp)

@Composable
private fun headingStyle(level: Int): TextStyle {
    val base = MaterialTheme.typography
    return when (level) {
        1 -> base.headlineSmall.copy(fontSize = 22.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold)
        2 -> base.titleLarge.copy(fontSize = 20.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold)
        3 -> base.titleMedium.copy(fontSize = 18.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold)
        else -> base.titleSmall.copy(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun QuoteBlock(block: MdBlock.Quote, streaming: Boolean, depth: Int) {
    val accent = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(color = accent, topLeft = Offset.Zero, size = Size(3.dp.toPx(), size.height))
            }
            .padding(start = 12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            block.blocks.forEachIndexed { index, child ->
                key("quote-$index") {
                    MarkdownBlockView(child, streaming, depth + 1, muted)
                }
            }
        }
    }
}

@Composable
private fun ListBlockView(
    block: MdBlock.ListBlock,
    streaming: Boolean,
    depth: Int,
    contentColor: Color,
) {
    val body = bodyStyle()
    val markerColor = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        block.items.forEachIndexed { index, item ->
            key("list-$index") {
                Row(modifier = Modifier.fillMaxWidth()) {
                    val marker = if (block.ordered) "${block.start.toLong() + index}." else "•"
                    Text(
                        text = marker,
                        style = body.copy(fontWeight = FontWeight.Medium),
                        color = markerColor,
                        modifier = Modifier
                            .widthIn(min = 22.dp)
                            .padding(end = 6.dp),
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        ListItemContent(
                            item = item,
                            streaming = streaming,
                            depth = depth,
                            contentColor = contentColor,
                            style = body,
                        )
                    }
                }
            }
        }
    }
}

/**
 * A list item is stored as its (dedented) Markdown source; nested list lines are parsed
 * again here so they get proper hanging indents and bullets. Past the depth budget the
 * remaining text is rendered literally, which also stops hostile nesting from recursing.
 */
@Composable
private fun ListItemContent(
    item: String,
    streaming: Boolean,
    depth: Int,
    contentColor: Color,
    style: TextStyle,
) {
    if (depth >= MAX_LIST_RENDER_DEPTH) {
        InlineMarkdown(text = item, style = style, streaming = streaming, color = contentColor)
        return
    }
    val blocks = remember(item) { parseMarkdownBlocks(item) }
    if (blocks.size == 1 && blocks[0] is MdBlock.Paragraph) {
        InlineMarkdown(
            text = (blocks[0] as MdBlock.Paragraph).text,
            style = style,
            streaming = streaming,
            color = contentColor,
        )
    } else if (blocks.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            blocks.forEachIndexed { index, child ->
                key("li-$depth-$index") {
                    MarkdownBlockView(child, streaming, depth + 1, contentColor)
                }
            }
        }
    }
}

@Composable
private fun CodeBlockView(block: MdBlock.CodeBlock) {
    val scroll = rememberScrollState()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val language = block.language.trim().take(24)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (language.isNotEmpty()) {
                    Text(
                        text = sanitizeForDisplay(language),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                TextButton(
                    onClick = {
                        // Always the exact source, never the styled-on-screen copy.
                        clipboard.setText(AnnotatedString(block.code))
                        Toast.makeText(context, context.getString(R.string.render_code_copied), Toast.LENGTH_SHORT).show()
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                    Text(
                        text = stringResource(R.string.render_copy_code),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(scroll),
            ) {
                Text(
                    text = sanitizeForDisplay(block.code),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = CODE_TEXT_SP.sp,
                        lineHeight = CODE_LINE_SP.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    softWrap = false,
                    modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                )
            }
        }
    }
}

/**
 * GFM table drawn with Compose layout: header bold on surfaceVariant, per-column widths in
 * dp derived from content length and font scale (clamped, so long cells wrap inside the
 * column), the whole grid scrolls sideways, and copy yields Markdown reconstructed from
 * the parsed cells.
 */
@Composable
private fun TableBlockView(block: MdBlock.Table, streaming: Boolean, contentColor: Color) {
    val columns = maxOf(
        block.header.size,
        block.alignments.size,
        block.rows.maxOfOrNull { it.size } ?: 0,
    )
    if (columns == 0) return
    val scroll = rememberScrollState()
    val clipboard = LocalClipboardManager.current
    val fontScale = LocalDensity.current.fontScale.coerceIn(1f, 3f)
    val widths = remember(block, fontScale) { computeTableColumnWidths(block, columns, fontScale) }
    val totalWidth = widths.fold(0.dp) { acc, width -> acc + width }
    val cellStyle = MaterialTheme.typography.bodyLarge.copy(
        fontSize = TABLE_CELL_TEXT_SP.sp,
        lineHeight = TABLE_CELL_LINE_SP.sp,
    )
    val headerStyle = cellStyle.copy(fontWeight = FontWeight.SemiBold)
    val markdown = remember(block) { tableToMarkdown(block) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scroll),
        ) {
            Column(modifier = Modifier.width(totalWidth)) {
                Row(
                    modifier = Modifier
                        .width(totalWidth)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)),
                ) {
                    for (c in 0 until columns) {
                        TableCell(
                            text = block.header.getOrNull(c).orEmpty(),
                            width = widths[c],
                            align = block.alignments.getOrNull(c) ?: TableCellAlign.DEFAULT,
                            style = headerStyle,
                            streaming = streaming,
                            contentColor = contentColor,
                        )
                    }
                }
                for (row in block.rows) {
                    HorizontalDivider(
                        modifier = Modifier.width(totalWidth),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    )
                    Row(modifier = Modifier.width(totalWidth)) {
                        for (c in 0 until columns) {
                            TableCell(
                                text = row.getOrNull(c).orEmpty(),
                                width = widths[c],
                                align = block.alignments.getOrNull(c) ?: TableCellAlign.DEFAULT,
                                style = cellStyle,
                                streaming = streaming,
                                contentColor = contentColor,
                            )
                        }
                    }
                }
            }
        }
        // Below the table, never over its last column.
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            TextButton(
                onClick = { clipboard.setText(AnnotatedString(markdown)) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            ) {
                Text(
                    text = stringResource(R.string.table_copy),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TableCell(
    text: String,
    width: Dp,
    align: TableCellAlign,
    style: TextStyle,
    streaming: Boolean,
    contentColor: Color,
) {
    val textAlign = when (align) {
        TableCellAlign.CENTER -> TextAlign.Center
        TableCellAlign.RIGHT -> TextAlign.End
        TableCellAlign.LEFT, TableCellAlign.DEFAULT -> TextAlign.Start
    }
    Box(
        modifier = Modifier
            .width(width)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        InlineMarkdown(
            text = text,
            style = style,
            streaming = streaming,
            color = contentColor,
            textAlign = textAlign,
        )
    }
}

/**
 * Estimated width of a cell's visible text in dp at 1.0×. Cyrillic and CJK glyphs are wider
 * than Latin at the same size: counting every character as 8.2 dp wrapped "Периметр" onto a
 * second line inside its own column.
 */
private fun cellDisplayWidth(cell: String): Float {
    if (cell.isEmpty()) return 0f
    var width = 0f
    for (ch in inlinePlainText(parseInline(cell))) {
        width += when {
            ch.code >= 0x2E80 -> 15f
            ch in '\u0400'..'\u04FF' -> 9.6f
            ch.isUpperCase() -> 9.2f
            ch == ' ' -> 4.5f
            else -> 8.6f
        }
    }
    return width
}

private fun computeTableColumnWidths(table: MdBlock.Table, columns: Int, fontScale: Float): List<Dp> =
    List(columns) { column ->
        var maxWidth = cellDisplayWidth(table.header.getOrNull(column).orEmpty())
        for (row in table.rows) {
            val width = cellDisplayWidth(row.getOrNull(column).orEmpty())
            if (width > maxWidth) maxWidth = width
        }
        // +28 dp covers horizontal cell padding and borders; the cap keeps wide prose
        // cells readable beside their neighbours.
        val baseDp = (maxWidth.coerceIn(30f, 640f) + 28f).coerceIn(80f, 240f)
        (baseDp * fontScale).dp
    }

private data class InlineMathItem(
    val id: String,
    val image: androidx.compose.ui.graphics.ImageBitmap,
    val widthPx: Int,
    val heightPx: Int,
)

private class InlineModel(
    val text: AnnotatedString,
    val math: List<InlineMathItem>,
)

/**
 * One run of inline Markdown as selectable Compose text. Real inline formulas become
 * inline placeholders rendered by JLatexMath; while streaming (or for a failed formula)
 * the raw TeX is shown in muted monospace instead, so the line is never empty.
 */
@Composable
private fun InlineMarkdown(
    text: String,
    style: TextStyle,
    streaming: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    textAlign: TextAlign? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val uriHandler = LocalUriHandler.current
    val linkColor = MaterialTheme.colorScheme.primary
    val codeBackground = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    val rawMathColor = MaterialTheme.colorScheme.onSurfaceVariant
    val fontSize = if (style.fontSize.isSpecified) style.fontSize else 17.sp
    val mathSizePx = with(density) { fontSize.toPx() }
    val colorArgb = color.toArgb()
    val linkColorArgb = linkColor.toArgb()
    val codeBgArgb = codeBackground.toArgb()
    val rawMathArgb = rawMathColor.toArgb()
    val model = remember(
        text, streaming, colorArgb, linkColorArgb, codeBgArgb, rawMathArgb,
        mathSizePx, uriHandler, context,
    ) {
        val listener = LinkInteractionListener { link ->
            val url = (link as? LinkAnnotation.Url)?.url
            if (url != null && isSafeLink(url)) {
                runCatching { uriHandler.openUri(url) }
            }
        }
        val linkStyles = TextLinkStyles(
            style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline),
        )
        InlineModelCompiler(
            streaming = streaming,
            colorArgb = colorArgb,
            textColor = color,
            linkColor = linkColor,
            codeBackground = codeBackground,
            rawMathColor = rawMathColor,
            mathSizePx = mathSizePx,
            context = context,
            listener = listener,
            linkStyles = linkStyles,
            uriHandler = uriHandler,
        ).compile(parseInline(text))
    }
    val inlineContent: Map<String, InlineTextContent> = if (model.math.isEmpty()) {
        emptyMap()
    } else {
        model.math.associate { item ->
            item.id to InlineTextContent(
                placeholder = Placeholder(
                    width = with(density) { item.widthPx.toSp() },
                    height = with(density) { item.heightPx.toSp() },
                    // Compose has no "baseline minus depth" alignment; bottom of the text
                    // line matches the formula baseline closely (TeX descent vs font descent).
                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextBottom,
                ),
            ) {
                FormulaImage(image = item.image, modifier = Modifier.fillMaxSize())
            }
        }
    }
    val resolvedStyle = style.copy(color = color).let { base ->
        if (textAlign != null) base.copy(textAlign = textAlign) else base
    }
    BasicText(
        text = model.text,
        modifier = modifier.fillMaxWidth(),
        style = resolvedStyle,
        inlineContent = inlineContent,
    )
}

private fun isSafeLink(url: String): Boolean =
    SafeLinkMovementMethod.isSafeUrl(url) && url.none { it.isWhitespace() || it.isISOControl() }

private class InlineModelCompiler(
    private val streaming: Boolean,
    private val colorArgb: Int,
    private val textColor: Color,
    private val linkColor: Color,
    private val codeBackground: Color,
    private val rawMathColor: Color,
    private val mathSizePx: Float,
    private val context: android.content.Context,
    private val listener: LinkInteractionListener,
    private val linkStyles: TextLinkStyles,
    private val uriHandler: UriHandler,
) {
    private val builder = AnnotatedString.Builder()
    private val math = ArrayList<InlineMathItem>()

    fun compile(tokens: List<InlineToken>): InlineModel {
        appendTokens(tokens)
        return InlineModel(builder.toAnnotatedString(), math)
    }

    private fun appendTokens(tokens: List<InlineToken>) {
        for (token in tokens) {
            when (token) {
                is InlineToken.Text -> builder.append(sanitizeForDisplay(token.text))
                is InlineToken.Code -> builder.withStyle(
                    SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground, color = textColor),
                ) {
                    append(sanitizeForDisplay(token.text))
                }
                is InlineToken.Math -> appendMath(token)
                is InlineToken.Strong -> builder.withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    appendTokens(token.children)
                }
                is InlineToken.Emphasis -> builder.withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    appendTokens(token.children)
                }
                is InlineToken.Strike -> builder.withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                    appendTokens(token.children)
                }
                is InlineToken.Link -> appendLink(token)
            }
        }
    }

    private fun appendMath(token: InlineToken.Math) {
        if (streaming || !token.closed) {
            val raw = rawMathText(token.tex, token.closed)
            builder.withStyle(SpanStyle(fontFamily = FontFamily.Monospace, color = rawMathColor)) {
                append(sanitizeForDisplay(raw))
            }
            return
        }
        val rendered = LatexRenderer.render(
            context = context,
            tex = token.tex,
            sizePx = mathSizePx,
            colorArgb = colorArgb,
            style = TeXConstants.STYLE_TEXT,
        ) as? LatexRenderResult.Rendered
        if (rendered != null && rendered.widthPx > 0 && rendered.heightPx > 0 &&
            math.size < MAX_INLINE_MATH_PER_BLOCK
        ) {
            val id = "pkmath-${math.size}"
            val alternate = rawMathText(token.tex, closed = true)
            builder.appendInlineContent(id, alternateText = sanitizeForDisplay(alternate))
            math.add(InlineMathItem(id, rendered.image, rendered.widthPx, rendered.heightPx))
        } else {
            // Never blank: unsupported or oversized TeX falls back to monospace source.
            builder.withStyle(SpanStyle(fontFamily = FontFamily.Monospace, color = rawMathColor)) {
                append(sanitizeForDisplay(token.tex))
            }
        }
    }

    private fun appendLink(token: InlineToken.Link) {
        val url = token.url.trim()
        val display = sanitizeForDisplay(token.text)
        if (isSafeLink(url)) {
            builder.withLink(LinkAnnotation.Url(url, linkStyles, listener)) {
                withStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)) {
                    append(display)
                }
            }
        } else {
            // Unsafe schemes (intent:, javascript:, file:, ...) stay plain, non-clickable text.
            builder.append(display)
        }
    }
}
