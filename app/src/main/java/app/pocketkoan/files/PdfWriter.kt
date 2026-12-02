package app.pocketkoan.files

import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * A4 PDF writer on top of the platform [PdfDocument], so no PDF library ships in the APK.
 *
 * It reuses the same [DocBlock] model as the Word writer: one content model, two
 * renderers. Layout is deliberately simple — flowing text with pagination, bold headings,
 * bullet lists, tables with borders, images scaled to the text width.
 */
class PdfWriter(private val imageFile: (String) -> File?) {

    fun build(title: String, blocks: List<DocBlock>): ByteArray {
        val document = PdfDocument()
        try {
            return render(document, blocks)
        } finally {
            // A throwing block must not leave the native document open: that crashes.
            runCatching { document.close() }
        }
    }

    private fun render(document: PdfDocument, blocks: List<DocBlock>): ByteArray {
        var page = newPage(document, 1)
        var cursor = MARGIN_TOP

        fun breakPage() {
            document.finishPage(page.page)
            page = newPage(document, page.number + 1)
            cursor = MARGIN_TOP
        }

        blocks.forEach { block ->
            when (block) {
                is DocBlock.Heading -> {
                    val paint = paint(headingSize(block.level), bold = true)
                    val lines = wrap(block.text, paint, contentWidth())
                    if (cursor + lines.size * paint.lineHeight + 10f > pageBottom) breakPage()
                    lines.forEach { line ->
                        page.canvas.drawText(line, MARGIN_LEFT, cursor + paint.ascent(), paint)
                        cursor += paint.lineHeight
                    }
                    cursor += 10f
                }

                is DocBlock.Paragraph -> {
                    val paint = paint(BODY_SIZE, bold = block.bold, italic = block.italic)
                    val lines = wrap(block.text.ifEmpty { " " }, paint, contentWidth())
                    lines.forEach { line ->
                        if (cursor + paint.lineHeight > pageBottom) breakPage()
                        page.canvas.drawText(line, MARGIN_LEFT, cursor + paint.ascent(), paint)
                        cursor += paint.lineHeight
                    }
                    cursor += 6f
                }

                is DocBlock.Bullets -> block.items.forEach { item ->
                    val paint = paint(BODY_SIZE)
                    val lines = wrap("•  $item", paint, contentWidth() - BULLET_INDENT)
                    lines.forEachIndexed { index, line ->
                        if (cursor + paint.lineHeight > pageBottom) breakPage()
                        val offset = if (index == 0) 0f else BULLET_INDENT
                        page.canvas.drawText(
                            line,
                            MARGIN_LEFT + offset,
                            cursor + paint.ascent(),
                            paint,
                        )
                        cursor += paint.lineHeight
                    }
                    cursor += 2f
                }

                is DocBlock.Code -> {
                    val paint = paint(BODY_SIZE - 1f, mono = true)
                    val background = Paint().apply { color = CODE_BACKGROUND }
                    block.text.lines().forEach { line ->
                        if (cursor + paint.lineHeight > pageBottom) breakPage()
                        page.canvas.drawRect(
                            MARGIN_LEFT,
                            cursor,
                            pageWidth - MARGIN_RIGHT,
                            cursor + paint.lineHeight,
                            background,
                        )
                        page.canvas.drawText(
                            line.ifEmpty { " " },
                            MARGIN_LEFT + 6f,
                            cursor + paint.ascent(),
                            paint,
                        )
                        cursor += paint.lineHeight
                    }
                    cursor += 6f
                }

                is DocBlock.Table -> {
                    val drawn = drawTable(document, page, block, cursor)
                    page = drawn.page
                    cursor = drawn.cursor
                }

                is DocBlock.Image -> {
                    val drawn = drawImage(document, page, block, cursor)
                    page = drawn.page
                    cursor = drawn.cursor
                }

                DocBlock.PageBreak -> if (cursor > MARGIN_TOP) breakPage()
            }
        }

        document.finishPage(page.page)
        val bytes = ByteArrayOutputStream()
        document.writeTo(bytes)
        return bytes.toByteArray()
    }

    private fun drawTable(
        document: PdfDocument,
        startPage: Page,
        table: DocBlock.Table,
        startY: Float,
    ): Drawn {
        val columns = table.headers.size.coerceAtLeast(table.rows.maxOfOrNull { it.size } ?: 0)
        if (columns == 0) return Drawn(startPage, startY)

        val width = contentWidth() / columns
        var page = startPage
        var y = startY
        val border = Paint().apply {
            color = BORDER
            strokeWidth = 0.6f
            style = Paint.Style.STROKE
        }
        val cellPaint = paint(BODY_SIZE - 1f)
        val headerPaint = paint(BODY_SIZE - 1f, bold = true)
        val headerFill = Paint().apply { color = HEADER_BACKGROUND }

        fun drawRow(cells: List<String>, header: Boolean) {
            val padding = 5f
            val paints = if (header) headerPaint else cellPaint
            val wrapped = (0 until columns).map { index ->
                wrap(cells.getOrElse(index) { "" }.ifEmpty { " " }, paints, width - padding * 2)
            }
            val height = (wrapped.maxOfOrNull { it.size } ?: 1) * paints.lineHeight + padding * 2

            if (y + height > pageBottom) {
                document.finishPage(page.page)
                page = newPage(document, page.number + 1)
                y = MARGIN_TOP
            }
            val left = MARGIN_LEFT
            val right = MARGIN_LEFT + width * columns
            if (header) page.canvas.drawRect(left, y, right, y + height, headerFill)
            page.canvas.drawRect(left, y, right, y + height, border)
            wrapped.forEachIndexed { index, lines ->
                val columnLeft = left + width * index
                if (index > 0) {
                    page.canvas.drawLine(columnLeft, y, columnLeft, y + height, border)
                }
                var textY = y + padding
                lines.forEach { line ->
                    page.canvas.drawText(line, columnLeft + padding, textY + paints.ascent(), paints)
                    textY += paints.lineHeight
                }
            }
            y += height
        }

        if (table.headers.isNotEmpty()) drawRow(table.headers, header = true)
        table.rows.forEach { drawRow(it, header = false) }
        return Drawn(page, y + 8f)
    }

    private fun drawImage(
        document: PdfDocument,
        startPage: Page,
        block: DocBlock.Image,
        startY: Float,
    ): Drawn {
        val file = imageFile(block.path) ?: return Drawn(startPage, startY)
        if (!file.exists() || file.length() > MAX_IMAGE_BYTES) return Drawn(startPage, startY)
        val bitmap = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
            ?: return Drawn(startPage, startY)

        val widthPt = block.widthCm.coerceIn(2.0, 17.0).toFloat() * PT_PER_CM
        val maxHeight = pageBottom - MARGIN_TOP
        val scale = minOf(
            widthPt / bitmap.width,
            maxHeight / bitmap.height,
            contentWidth() / bitmap.width,
        )
        val drawWidth = bitmap.width * scale
        val drawHeight = bitmap.height * scale

        var page = startPage
        var y = startY
        if (y + drawHeight > pageBottom) {
            document.finishPage(page.page)
            page = newPage(document, page.number + 1)
            y = MARGIN_TOP
        }
        val left = MARGIN_LEFT + (contentWidth() - drawWidth) / 2f
        page.canvas.drawBitmap(
            bitmap,
            null,
            RectF(left, y, left + drawWidth, y + drawHeight),
            null,
        )
        bitmap.recycle()
        return Drawn(page, y + drawHeight + 8f)
    }

    /** Greedy word wrap; words longer than the line are hard-split so nothing overflows. */
    internal fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
        if (text.isBlank()) return listOf(" ")
        val lines = mutableListOf<String>()
        var current = StringBuilder()

        fun flush() {
            if (current.isNotEmpty()) {
                lines += current.toString()
                current = StringBuilder()
            }
        }

        text.split('\n').forEachIndexed { index, paragraph ->
            if (index > 0) flush()
            // Word documents use non-breaking spaces; treat them as normal breaks.
            val words = paragraph.replace('\u00A0', ' ').split(' ')
            words.forEach { word ->
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(candidate) <= maxWidth) {
                    current = StringBuilder(candidate)
                    return@forEach
                }
                flush()
                if (paint.measureText(word) <= maxWidth) {
                    current = StringBuilder(word)
                } else {
                    // A single unbreakable token: split by characters.
                    var rest = word
                    while (rest.isNotEmpty()) {
                        val fit = paint.breakText(rest, true, maxWidth, null).coerceAtLeast(1)
                        lines += rest.take(fit)
                        rest = rest.drop(fit)
                    }
                }
            }
            flush()
        }
        return lines.ifEmpty { listOf(" ") }
    }

    private fun paint(
        size: Float,
        bold: Boolean = false,
        italic: Boolean = false,
        mono: Boolean = false,
    ): Paint = Paint().apply {
        isAntiAlias = true
        textSize = size
        color = Color.BLACK
        typeface = Typeface.create(
            if (mono) "monospace" else "sans-serif",
            when {
                bold && italic -> Typeface.BOLD_ITALIC
                bold -> Typeface.BOLD
                italic -> Typeface.ITALIC
                else -> Typeface.NORMAL
            },
        )
    }

    /** Distance between baselines, including the built-in line spacing. */
    private val Paint.lineHeight: Float get() = textSize * LINE_SPACING

    private fun headingSize(level: Int): Float = when (level.coerceIn(1, 3)) {
        1 -> 20f
        2 -> 16f
        else -> 13.5f
    }

    private fun contentWidth(): Float = pageWidth - MARGIN_LEFT - MARGIN_RIGHT

    private val pageBottom: Float get() = PAGE_HEIGHT - MARGIN_BOTTOM
    private val pageWidth: Float get() = PAGE_WIDTH

    private fun newPage(document: PdfDocument, number: Int): Page {
        val info = PdfDocument.PageInfo.Builder(
            PAGE_WIDTH.toInt(),
            PAGE_HEIGHT.toInt(),
            number,
        ).create()
        return Page(document.startPage(info), number)
    }

    private class Page(val page: PdfDocument.Page, val number: Int) {
        val canvas: Canvas get() = page.canvas
    }

    private data class Drawn(val page: Page, val cursor: Float)

    companion object {
        // A4 in PostScript points: 210 x 297 mm.
        private const val PAGE_WIDTH = 595f
        private const val PAGE_HEIGHT = 842f
        private const val MARGIN_LEFT = 56f
        private const val MARGIN_RIGHT = 56f
        private const val MARGIN_TOP = 56f
        private const val MARGIN_BOTTOM = 56f
        private const val BODY_SIZE = 11f
        private const val LINE_SPACING = 1.45f
        private const val BULLET_INDENT = 12f
        private const val PT_PER_CM = 28.35f
        private const val MAX_IMAGE_BYTES = 20L * 1024 * 1024
        private const val CODE_BACKGROUND = 0xFFF4F4F5.toInt()
        private const val HEADER_BACKGROUND = 0xFFF4F4F5.toInt()
        private const val BORDER = 0xFFD4D4D8.toInt()
    }
}
