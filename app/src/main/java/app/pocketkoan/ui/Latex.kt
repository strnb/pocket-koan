package app.pocketkoan.ui

/**
 * Markwon's LaTeX plugin only understands `$$...$$`, while models and users write
 * inline math as `$...$`. This rewrites inline math to the double-dollar form,
 * converts `\(...\)`/`\[...\]`, and escapes stray dollars so the plugin never sees
 * a bare `$`. Code spans and fenced blocks are copied byte-for-byte.
 *
 * Pipes inside math on a table row are escaped: Markwon splits cells on every `|`,
 * so `$\ln|y| = x^2 + C$` would otherwise break the whole table.
 */
fun normalizeInlineLatex(text: String): String {
    if (!text.contains('$') && !text.contains("\\(") && !text.contains("\\[")) return text

    val out = StringBuilder(text.length + 16)
    val n = text.length
    var i = 0
    while (i < n) {
        val c = text[i]

        // A fenced block is literal Markdown: never rewrite tables, dollars or pipes inside.
        if ((c == '`' || c == '~') && onlyIndentBefore(text, i)) {
            val run = runLength(text, i, c)
            if (run >= 3) {
                val end = fencedBlockEnd(text, i, c, run)
                out.append(text, i, end)
                i = end
                continue
            }
        }

        // Inline code spans are literal too.
        if (c == '`') {
            val run = runLength(text, i, '`')
            val end = inlineCodeEnd(text, i + run, run)
            if (end >= 0) {
                out.append(text, i, end)
                i = end
                continue
            }
        }

        if (c == '\\' && i + 1 < n) {
            val next = text[i + 1]
            if (next == '$' && !isEscaped(text, i)) {
                // Already escaped for CommonMark; keep it as is.
                out.append("\\$")
                i += 2
                continue
            }
            if (next == '(' || next == '[') {
                val closeToken = if (next == '(') "\\)" else "\\]"
                val close = text.indexOf(closeToken, i + 2)
                if (close >= 0) {
                    out.append("$$")
                    appendMath(out, text, i + 2, close)
                    out.append("$$")
                    i = close + 2
                } else {
                    out.append('\\').append(next)
                    i += 2
                }
                continue
            }
        }

        if (c == '$') {
            if (i + 1 < n && text[i + 1] == '$') {
                // An existing block: copy it untouched.
                val close = text.indexOf("$$", i + 2)
                if (close < 0) {
                    out.append("$$")
                    i += 2
                } else {
                    out.append("$$")
                    appendMath(out, text, i + 2, close)
                    out.append("$$")
                    i = close + 2
                }
                continue
            }
            val close = findInlineClose(text, i + 1)
            if (close >= 0) {
                out.append("$$")
                appendMath(out, text, i + 1, close)
                out.append("$$")
                i = close + 1
            } else {
                // A lone dollar, typically currency. CommonMark renders `\$` as `$`.
                out.append("\\$")
                i++
            }
            continue
        }

        out.append(c)
        i++
    }
    return out.toString()
}

/** True when only spaces/tabs separate [index] from the start of its line. */
private fun onlyIndentBefore(text: String, index: Int): Boolean {
    var i = index - 1
    while (i >= 0) {
        when (text[i]) {
            '\n' -> return true
            ' ', '\t' -> i--
            else -> return false
        }
    }
    return true
}

private fun runLength(text: String, from: Int, c: Char): Int {
    var run = 0
    while (from + run < text.length && text[from + run] == c) run++
    return run
}

/** End of the fenced code block opening at [open], including the closing fence line. */
private fun fencedBlockEnd(text: String, open: Int, fenceChar: Char, fenceLen: Int): Int {
    var lineEnd = text.indexOf('\n', open)
    if (lineEnd < 0) return text.length
    var lineStart = lineEnd + 1
    while (lineStart < text.length) {
        val end = text.indexOf('\n', lineStart).let { if (it < 0) text.length else it }
        var p = lineStart
        while (p < end && (text[p] == ' ' || text[p] == '\t')) p++
        var run = 0
        while (p + run < end && text[p + run] == fenceChar) run++
        if (run >= fenceLen) {
            var rest = p + run
            while (rest < end && (text[rest] == ' ' || text[rest] == '\t')) rest++
            if (rest == end) return end
        }
        if (end == text.length) return text.length
        lineStart = end + 1
    }
    return text.length
}

/** End (exclusive) of the inline code span whose backtick run is [run], or -1. */
private fun inlineCodeEnd(text: String, from: Int, run: Int): Int {
    var p = from
    while (p < text.length) {
        if (text[p] == '`') {
            val len = runLength(text, p, '`')
            if (len == run) return p + len
            p += len
        } else {
            p++
        }
    }
    return -1
}

/**
 * Position of the closing `$` for an inline formula starting at [from], or -1.
 * The opening must be followed by a non-space, non-digit character; a closing
 * followed by a digit is a price (`$5 ... $10`), not math. One line only.
 */
private fun findInlineClose(text: String, from: Int): Int {
    val n = text.length
    if (from >= n) return -1
    val first = text[from]
    if (first.isWhitespace() || first.isDigit()) return -1
    var p = from
    while (p < n) {
        when {
            text[p] == '\n' -> return -1
            text[p] == '\\' -> p += 2
            text[p] == '$' && p + 1 < n && text[p + 1] == '$' -> p += 2
            text[p] == '$' -> {
                if (text[p - 1].isWhitespace()) return -1
                if (p + 1 < n && text[p + 1].isDigit()) return -1
                return p
            }
            else -> p++
        }
    }
    return -1
}

/** Copies a math span, escaping `|` on table rows so Markwon does not split the cell. */
private fun appendMath(out: StringBuilder, text: String, from: Int, to: Int) {
    var i = from
    while (i < to) {
        val c = text[i]
        if (c == '|' && !isEscaped(text, i) && onTableRow(text, i)) {
            out.append("\\|")
        } else {
            out.append(c)
        }
        i++
    }
}

private fun isEscaped(text: String, index: Int): Boolean {
    var count = 0
    var i = index - 1
    while (i >= 0 && text[i] == '\\') {
        count++
        i--
    }
    return count % 2 == 1
}

/** True when the line containing [index] starts (after spaces/tabs) with `|`. */
private fun onTableRow(text: String, index: Int): Boolean {
    var lineStart = index
    while (lineStart > 0 && text[lineStart - 1] != '\n') lineStart--
    var first = lineStart
    while (first < index && (text[first] == ' ' || text[first] == '\t')) first++
    return first < index && text[first] == '|'
}
