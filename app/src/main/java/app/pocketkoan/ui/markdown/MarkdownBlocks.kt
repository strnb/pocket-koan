package app.pocketkoan.ui.markdown

/**
 * Block-level Markdown parser for assistant answers. Pure Kotlin (no Android imports).
 *
 * It is deliberately forgiving: malformed or half-streamed input never throws, every
 * loop advances or stops, and unclosed fences / `$$` blocks become [MdBlock.CodeBlock] /
 * [MdBlock.MathBlock] with `closed = false` so the streaming preview and the final parse
 * keep the same block order and keys.
 */
internal enum class TableCellAlign { DEFAULT, LEFT, CENTER, RIGHT }

internal sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class CodeBlock(val language: String, val code: String, val closed: Boolean) : MdBlock
    data class MathBlock(val tex: String, val closed: Boolean) : MdBlock
    data class ListBlock(val ordered: Boolean, val start: Int, val items: List<String>) : MdBlock
    data class Quote(val blocks: List<MdBlock>) : MdBlock
    data class Table(
        val header: List<String>,
        val alignments: List<TableCellAlign>,
        val rows: List<List<String>>,
    ) : MdBlock
    data object Rule : MdBlock
}

private const val MAX_QUOTE_DEPTH = 6

internal fun parseMarkdownBlocks(markdown: String): List<MdBlock> {
    if (markdown.isEmpty()) return emptyList()
    return try {
        val normalized = markdown.replace("\r\n", "\n").replace('\r', '\n')
        parseLines(normalized.split('\n'), 0)
    } catch (e: RuntimeException) {
        listOf(MdBlock.Paragraph(markdown))
    } catch (e: StackOverflowError) {
        listOf(MdBlock.Paragraph(markdown))
    }
}

/**
 * Blocks for a partially streamed answer. Closed constructs parse exactly as in the final
 * text; an unclosed fence or `$$` block is already a block of the same kind and key, the
 * renderer only shows its raw text until `streaming` turns false.
 */
internal fun streamPreviewBlocks(markdown: String): List<MdBlock> = parseMarkdownBlocks(markdown)

private data class FenceSpec(val char: Char, val length: Int, val indentColumns: Int, val language: String)

private data class ListMarker(
    val ordered: Boolean,
    val start: Int,
    val indent: Int,
    val contentIndent: Int,
    val firstLineContent: String,
)

private data class MathParse(val block: MdBlock?, val consumed: Int, val trailing: String?)

private fun indentColumns(line: String): Int {
    var cols = 0
    var i = 0
    while (i < line.length) {
        when (line[i]) {
            ' ' -> {
                cols++
                i++
            }
            '\t' -> {
                cols += 4 - (cols % 4)
                i++
            }
            else -> break
        }
    }
    return cols
}

/** Removes up to [columns] columns of leading whitespace; never touches non-whitespace. */
private fun stripColumns(line: String, columns: Int): String {
    if (columns <= 0) return line
    var removed = 0
    var i = 0
    while (i < line.length && removed < columns) {
        when (line[i]) {
            ' ' -> {
                removed++
                i++
            }
            '\t' -> {
                removed += 4 - (removed % 4)
                i++
            }
            else -> break
        }
    }
    return line.substring(i)
}

private fun runLength(text: String, from: Int, c: Char): Int {
    var run = 0
    while (from + run < text.length && text[from + run] == c) run++
    return run
}

private fun fenceSpec(line: String): FenceSpec? {
    val indent = indentColumns(line)
    if (indent > 3) return null
    var i = 0
    while (i < line.length && (line[i] == ' ' || line[i] == '\t')) i++
    if (i >= line.length) return null
    val c = line[i]
    if (c != '`' && c != '~') return null
    val run = runLength(line, i, c)
    if (run < 3) return null
    val info = line.substring(i + run).trim()
    val language = info.substringBefore(' ').substringBefore('\t')
    return FenceSpec(c, run, indent, language)
}

private fun isFenceClose(line: String, c: Char, length: Int): Boolean {
    var i = 0
    while (i < line.length && (line[i] == ' ' || line[i] == '\t')) i++
    val run = runLength(line, i, c)
    if (run < length) return false
    var rest = i + run
    while (rest < line.length && (line[rest] == ' ' || line[rest] == '\t')) rest++
    return rest == line.length
}

private fun isThematicBreak(line: String): Boolean {
    val trimmed = line.trim(' ', '\t')
    if (trimmed.length < 3) return false
    val c = trimmed[0]
    if (c != '*' && c != '-' && c != '_') return false
    var count = 0
    for (ch in trimmed) {
        if (ch == c) count++ else if (ch != ' ' && ch != '\t') return false
    }
    return count >= 3
}

private fun parseHeading(line: String): MdBlock.Heading? {
    var i = 0
    val n = line.length
    while (i < n && (line[i] == ' ' || line[i] == '\t')) i++
    var level = 0
    while (i + level < n && line[i + level] == '#') level++
    if (level !in 1..6) return null
    val after = i + level
    if (after < n && line[after] != ' ' && line[after] != '\t') return null
    var text = line.substring(after).trim()
    if (text.isNotEmpty()) {
        var end = text.length
        while (end > 0 && text[end - 1] == '#') end--
        if (end < text.length && (end == 0 || text[end - 1] == ' ' || text[end - 1] == '\t')) {
            text = text.substring(0, end).trimEnd()
        }
    }
    return MdBlock.Heading(level, text)
}

private fun stripQuotePrefix(line: String): String? {
    if (indentColumns(line) > 3) return null
    var i = 0
    while (i < line.length && (line[i] == ' ' || line[i] == '\t')) i++
    if (i >= line.length || line[i] != '>') return null
    i++
    if (i < line.length && (line[i] == ' ' || line[i] == '\t')) i++
    return line.substring(i)
}

private fun isMathOpener(line: String): Boolean {
    if (indentColumns(line) > 3) return false
    val trimmed = line.trimStart(' ', '\t')
    return trimmed.startsWith("$$") || trimmed.startsWith("\\[")
}

/** First unescaped `$$` in [text] at or after [from], or -1. */
private fun findDoubleDollar(text: String, from: Int): Int {
    var p = from
    while (p < text.length) {
        val c = text[p]
        if (c == '\\') {
            p += 2
            continue
        }
        if (c == '$' && p + 1 < text.length && text[p + 1] == '$') return p
        p++
    }
    return -1
}

private fun parseMathBlock(q: ArrayDeque<String>): MathParse {
    val line = q[0]
    val trimmedStartIndex = line.length - line.trimStart(' ', '\t').length
    if (line.startsWith("$$", trimmedStartIndex)) {
        val open = line.indexOf("$$", trimmedStartIndex)
        val rest = line.substring(open + 2)
        val close = findDoubleDollar(rest, 0)
        if (close >= 0) {
            val inner = rest.substring(0, close).trim()
            val trailing = rest.substring(close + 2).ifBlank { null }
            if (inner.isEmpty()) {
                // `$$$$` or `$$ $$`: not a formula; keep the line visible as text.
                return MathParse(MdBlock.Paragraph(line.trim()), 1, null)
            }
            return MathParse(MdBlock.MathBlock(inner, closed = true), 1, trailing)
        }
        val buf = ArrayList<String>()
        buf.add(rest)
        var j = 1
        while (j < q.size) {
            val current = q[j]
            val idx = findDoubleDollar(current, 0)
            if (idx >= 0) {
                buf.add(current.substring(0, idx))
                val tex = buf.joinToString("\n").trim()
                val trailing = current.substring(idx + 2).ifBlank { null }
                val block = if (tex.isEmpty()) null else MdBlock.MathBlock(tex, closed = true)
                return MathParse(block, j + 1, trailing)
            }
            buf.add(current)
            j++
        }
        val tex = buf.joinToString("\n").trim()
        // Unclosed: the renderer shows this TeX raw (and prints the delimiters if blank).
        return MathParse(MdBlock.MathBlock(tex, closed = false), q.size, null)
    }
    // `\[ ... \]`
    val open = line.indexOf("\\[", trimmedStartIndex)
    val rest = line.substring(open + 2)
    val close = rest.indexOf("\\]")
    if (close >= 0) {
        val inner = rest.substring(0, close).trim()
        val trailing = rest.substring(close + 2).ifBlank { null }
        if (inner.isEmpty()) {
            return MathParse(MdBlock.Paragraph(line.trim()), 1, null)
        }
        return MathParse(MdBlock.MathBlock(inner, closed = true), 1, trailing)
    }
    val buf = ArrayList<String>()
    buf.add(rest)
    var j = 1
    while (j < q.size) {
        val current = q[j]
        val idx = current.indexOf("\\]")
        if (idx >= 0) {
            buf.add(current.substring(0, idx))
            val tex = buf.joinToString("\n").trim()
            val trailing = current.substring(idx + 2).ifBlank { null }
            val block = if (tex.isEmpty()) null else MdBlock.MathBlock(tex, closed = true)
            return MathParse(block, j + 1, trailing)
        }
        buf.add(current)
        j++
    }
    val tex = buf.joinToString("\n").trim()
    return MathParse(MdBlock.MathBlock(tex, closed = false), q.size, null)
}

private fun parseListMarker(line: String): ListMarker? {
    val n = line.length
    var pos = 0
    while (pos < n && (line[pos] == ' ' || line[pos] == '\t')) pos++
    if (pos >= n) return null
    val indent = indentColumns(line)
    val c = line[pos]
    if (c == '-' || c == '*' || c == '+') {
        val after = pos + 1
        if (after < n && line[after] != ' ' && line[after] != '\t') return null
        var w = after
        while (w < n && (line[w] == ' ' || line[w] == '\t')) w++
        val ws = w - after
        val contentIndent = indent + 1 + (if (ws > 0) ws.coerceAtMost(4) else 1)
        return ListMarker(false, 1, indent, contentIndent, line.substring(w))
    }
    if (c in '0'..'9') {
        var p = pos
        var digits = 0
        var value = 0
        while (p < n && line[p] in '0'..'9' && digits < 9) {
            value = value * 10 + (line[p] - '0')
            digits++
            p++
        }
        if (digits == 0 || p >= n) return null
        if (line[p] in '0'..'9') return null
        val delim = line[p]
        if (delim != '.' && delim != ')') return null
        val after = p + 1
        if (after < n && line[after] != ' ' && line[after] != '\t') return null
        var w = after
        while (w < n && (line[w] == ' ' || line[w] == '\t')) w++
        val ws = w - after
        val markerLength = digits + 1
        val contentIndent = indent + markerLength + (if (ws > 0) ws.coerceAtMost(4) else 1)
        return ListMarker(true, value, indent, contentIndent, line.substring(w))
    }
    return null
}

private fun hasStructuralPipe(line: String): Boolean {
    var i = 0
    val n = line.length
    while (i < n) {
        val spanEnd = inlineSpanEndAt(line, i)
        if (spanEnd > i) {
            i = spanEnd
            continue
        }
        val c = line[i]
        if (c == '\\' && i + 1 < n) {
            i += 2
            continue
        }
        if (c == '|') return true
        i++
    }
    return false
}

/**
 * Splits a table row on structural pipes. Pipes inside inline code, inline/display math
 * and `\|` escapes stay in the cell. Boundary pipes are optional.
 */
private fun splitTableRow(line: String): List<String> {
    val cells = ArrayList<String>()
    val current = StringBuilder()
    var i = 0
    val n = line.length
    while (i < n) {
        val spanEnd = inlineSpanEndAt(line, i)
        if (spanEnd > i) {
            current.append(line, i, spanEnd)
            i = spanEnd
            continue
        }
        val c = line[i]
        when {
            c == '\\' && i + 1 < n -> {
                val next = line[i + 1]
                if (next == '|') {
                    current.append('|')
                } else {
                    current.append(c).append(next)
                }
                i += 2
            }
            c == '`' -> {
                val run = runLength(line, i, '`')
                current.append(line, i, i + run)
                i += run
            }
            c == '|' -> {
                cells.add(current.toString())
                current.setLength(0)
                i++
            }
            else -> {
                current.append(c)
                i++
            }
        }
    }
    cells.add(current.toString())
    var from = 0
    var to = cells.size
    if (from < to && cells[from].isBlank()) from++
    if (to > from && cells[to - 1].isBlank()) to--
    val result = ArrayList<String>(to - from)
    for (k in from until to) result.add(cells[k].trim())
    return result
}

private fun isDelimiterCell(cell: String): Boolean {
    if (cell.isEmpty()) return false
    var start = 0
    var end = cell.length
    if (cell[start] == ':') start++
    if (end > start && cell[end - 1] == ':') end--
    if (end <= start) return false
    for (k in start until end) if (cell[k] != '-') return false
    return true
}

private fun alignmentOf(cell: String): TableCellAlign {
    val left = cell.startsWith(":")
    val right = cell.endsWith(":")
    return when {
        left && right -> TableCellAlign.CENTER
        left -> TableCellAlign.LEFT
        right -> TableCellAlign.RIGHT
        else -> TableCellAlign.DEFAULT
    }
}

private fun isTableStart(q: ArrayDeque<String>, offset: Int): Boolean {
    if (offset + 1 >= q.size) return false
    val header = q[offset]
    val delimiter = q[offset + 1]
    if (header.isBlank() || delimiter.isBlank()) return false
    if (indentColumns(header) > 3 || indentColumns(delimiter) > 3) return false
    if (!hasStructuralPipe(header) || !hasStructuralPipe(delimiter)) return false
    val cells = splitTableRow(delimiter)
    if (cells.isEmpty()) return false
    return cells.all { isDelimiterCell(it) }
}

private fun tableBodyStops(q: ArrayDeque<String>, index: Int): Boolean {
    val line = q[index]
    if (line.isBlank()) return true
    val indent = indentColumns(line)
    if (indent >= 4) return true
    if (fenceSpec(line) != null) return true
    if (isMathOpener(line)) return true
    if (isThematicBreak(line)) return true
    if (parseHeading(line) != null) return true
    if (stripQuotePrefix(line) != null) return true
    if (parseListMarker(line) != null) return true
    return false
}

private data class TableParse(val block: MdBlock.Table, val consumed: Int)

private fun parseTable(q: ArrayDeque<String>): TableParse {
    val delimiterCells = splitTableRow(q[1])
    val columns = delimiterCells.size
    val alignments = delimiterCells.map { alignmentOf(it) }
    val headerRaw = splitTableRow(q[0])
    val header = List(columns) { index -> headerRaw.getOrNull(index).orEmpty() }
    val rows = ArrayList<List<String>>()
    var j = 2
    while (j < q.size) {
        if (tableBodyStops(q, j)) break
        val line = q[j]
        if (!hasStructuralPipe(line)) break
        val raw = splitTableRow(line)
        rows.add(List(columns) { index -> raw.getOrNull(index).orEmpty() })
        j++
    }
    return TableParse(MdBlock.Table(header, alignments, rows), j)
}

private data class ListParse(val block: MdBlock.ListBlock, val consumed: Int)

private fun parseList(q: ArrayDeque<String>, first: ListMarker): ListParse {
    val ordered = first.ordered
    val startNumber = if (ordered) first.start else 1
    val items = ArrayList<String>()
    val current = ArrayList<String>()
    current.add(first.firstLineContent.trimEnd())
    var contentIndent = first.contentIndent
    var i = 1
    while (i < q.size) {
        val line = q[i]
        if (line.isBlank()) {
            var k = i + 1
            while (k < q.size && q[k].isBlank()) k++
            if (k >= q.size) break
            val next = q[k]
            val nextIndent = indentColumns(next)
            val nextMarker = parseListMarker(next)
            if (nextMarker != null && nextIndent < contentIndent) {
                if (nextMarker.ordered == ordered) {
                    items.add(current.joinToString("\n").trim())
                    current.clear()
                    current.add(nextMarker.firstLineContent.trimEnd())
                    contentIndent = nextMarker.contentIndent
                    i = k + 1
                    continue
                }
                break
            }
            if (nextIndent >= contentIndent) {
                for (t in i until k) current.add("")
                i = k
                continue
            }
            break
        }
        val marker = parseListMarker(line)
        val lineIndent = indentColumns(line)
        if (marker != null) {
            if (lineIndent >= contentIndent) {
                // Nested list line: keep it in the item, dedented to the item's column.
                current.add(stripColumns(line, contentIndent))
                i++
                continue
            }
            if (marker.ordered == ordered) {
                items.add(current.joinToString("\n").trim())
                current.clear()
                current.add(marker.firstLineContent.trimEnd())
                contentIndent = marker.contentIndent
                i++
                continue
            }
            break
        }
        if (lineIndent >= contentIndent) {
            current.add(stripColumns(line, contentIndent))
            i++
            continue
        }
        if (isBlockStartAt(q, i)) break
        // Lazy continuation line: belongs to the current item.
        current.add(line.trim())
        i++
    }
    items.add(current.joinToString("\n").trim())
    return ListParse(MdBlock.ListBlock(ordered, startNumber, items), i)
}

private fun isBlockStartAt(q: ArrayDeque<String>, index: Int): Boolean {
    val line = q[index]
    if (line.isBlank()) return true
    val indent = indentColumns(line)
    if (indent >= 4) return true
    if (fenceSpec(line) != null) return true
    if (isMathOpener(line)) return true
    if (isThematicBreak(line)) return true
    if (parseHeading(line) != null) return true
    if (stripQuotePrefix(line) != null) return true
    if (parseListMarker(line) != null) return true
    if (isTableStart(q, index)) return true
    return false
}

private fun parseLines(input: List<String>, quoteDepth: Int): List<MdBlock> {
    val q = ArrayDeque<String>(input.size)
    q.addAll(input)
    val out = ArrayList<MdBlock>()
    fun drop(count: Int) {
        repeat(count) { if (q.isNotEmpty()) q.removeFirst() }
    }
    while (q.isNotEmpty()) {
        val line = q[0]
        if (line.isBlank()) {
            q.removeFirst()
            continue
        }
        val indent = indentColumns(line)
        // 1. Fenced code block.
        val fence = if (indent <= 3) fenceSpec(line) else null
        if (fence != null) {
            var j = 1
            while (j < q.size && !isFenceClose(q[j], fence.char, fence.length)) j++
            val closed = j < q.size
            val content = ArrayList<String>(maxOf(0, j - 1))
            for (k in 1 until j) content.add(stripColumns(q[k], fence.indentColumns))
            out.add(MdBlock.CodeBlock(fence.language, content.joinToString("\n"), closed))
            drop(if (closed) j + 1 else j)
            continue
        }
        // 2. Indented code block (four columns).
        if (indent >= 4) {
            var j = 0
            while (j < q.size && (q[j].isBlank() || indentColumns(q[j]) >= 4)) j++
            var end = j
            while (end > 0 && q[end - 1].isBlank()) end--
            val code = (0 until end).joinToString("\n") { stripColumns(q[it], 4) }
            out.add(MdBlock.CodeBlock("", code, closed = true))
            drop(j)
            continue
        }
        // 3. Display math: $$ ... $$ or \[ ... \].
        if (isMathOpener(line)) {
            val parsed = parseMathBlock(q)
            drop(parsed.consumed)
            parsed.block?.let { out.add(it) }
            parsed.trailing?.let { q.addFirst(it) }
            continue
        }
        // 4. Thematic break.
        if (isThematicBreak(line)) {
            out.add(MdBlock.Rule)
            q.removeFirst()
            continue
        }
        // 5. ATX heading.
        val heading = parseHeading(line)
        if (heading != null) {
            out.add(heading)
            q.removeFirst()
            continue
        }
        // 6. Blockquote.
        val firstQuoted = stripQuotePrefix(line)
        if (firstQuoted != null) {
            val inner = ArrayList<String>()
            var j = 0
            while (j < q.size) {
                val stripped = stripQuotePrefix(q[j]) ?: break
                inner.add(stripped)
                j++
            }
            drop(j)
            if (quoteDepth >= MAX_QUOTE_DEPTH) {
                val text = inner.joinToString("\n").trim()
                if (text.isNotEmpty()) out.add(MdBlock.Quote(listOf(MdBlock.Paragraph(text))))
            } else {
                val blocks = parseLines(inner, quoteDepth + 1)
                if (blocks.isNotEmpty()) out.add(MdBlock.Quote(blocks))
            }
            continue
        }
        // 7. GFM pipe table.
        if (isTableStart(q, 0)) {
            val table = parseTable(q)
            out.add(table.block)
            drop(table.consumed)
            continue
        }
        // 8. List.
        val marker = parseListMarker(line)
        if (marker != null) {
            val list = parseList(q, marker)
            out.add(list.block)
            drop(list.consumed)
            continue
        }
        // 9. Paragraph: runs until a blank line or another block starts.
        val paraLines = ArrayList<String>()
        var j = 0
        while (j < q.size) {
            val current = q[j]
            if (current.isBlank()) break
            if (j > 0 && isBlockStartAt(q, j)) break
            paraLines.add(current.trimEnd())
            j++
        }
        if (j == 0) {
            // Defensive progress guarantee: never loop without consuming a line.
            paraLines.add(line.trim())
            j = 1
        }
        val text = paraLines.joinToString("\n").trim()
        if (text.isNotEmpty()) out.add(MdBlock.Paragraph(text))
        drop(j)
    }
    return out
}

/**
 * Serializes a parsed table back to GFM for the copy button. Pipes inside plain cells are
 * escaped; pipes inside code/math spans are already protected by the cell splitter.
 */
internal fun tableToMarkdown(table: MdBlock.Table): String {
    val columns = maxOf(
        table.header.size,
        table.alignments.size,
        table.rows.maxOfOrNull { it.size } ?: 0,
    )
    if (columns <= 0) return ""
    fun row(cells: List<String>): String = buildString {
        append("| ")
        for (c in 0 until columns) {
            if (c > 0) append(" | ")
            append(escapePipeForCell(cells.getOrNull(c).orEmpty()))
        }
        append(" |")
    }
    val delimiter = buildString {
        append("| ")
        for (c in 0 until columns) {
            if (c > 0) append(" | ")
            append(
                when (table.alignments.getOrNull(c) ?: TableCellAlign.DEFAULT) {
                    TableCellAlign.DEFAULT -> "---"
                    TableCellAlign.LEFT -> ":---"
                    TableCellAlign.CENTER -> ":---:"
                    TableCellAlign.RIGHT -> "---:"
                },
            )
        }
        append(" |")
    }
    return buildString {
        append(row(table.header))
        append('\n')
        append(delimiter)
        for (r in table.rows) {
            append('\n')
            append(row(r))
        }
    }
}

private fun escapePipeForCell(cell: String): String {
    val out = StringBuilder(cell.length + 4)
    var i = 0
    val n = cell.length
    while (i < n) {
        val spanEnd = inlineSpanEndAt(cell, i)
        if (spanEnd > i) {
            out.append(cell, i, spanEnd)
            i = spanEnd
            continue
        }
        val c = cell[i]
        when {
            c == '\\' && i + 1 < n -> {
                out.append(c).append(cell[i + 1])
                i += 2
            }
            c == '|' -> {
                out.append("\\|")
                i++
            }
            else -> {
                out.append(c)
                i++
            }
        }
    }
    return out.toString()
}
