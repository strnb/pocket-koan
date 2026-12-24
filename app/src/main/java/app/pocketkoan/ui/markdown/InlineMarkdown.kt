package app.pocketkoan.ui.markdown

/**
 * Inline Markdown and LaTeX tokenizer. Pure Kotlin: no Android imports, so it is safe to
 * fuzz and test on the JVM. The parser never throws and runs in linear time for ordinary
 * input; failed delimiter searches are cached so pathological runs of `*`, `` ` `` or `[`
 * cannot make it quadratic.
 */
internal sealed interface InlineToken {
    data class Text(val text: String) : InlineToken
    data class Code(val text: String) : InlineToken
    data class Math(val tex: String, val closed: Boolean) : InlineToken
    data class Strong(val children: List<InlineToken>) : InlineToken
    data class Emphasis(val children: List<InlineToken>) : InlineToken
    data class Strike(val children: List<InlineToken>) : InlineToken
    data class Link(val text: String, val url: String) : InlineToken
}

/** Deeper delimiters are left as plain text instead of recursing further. */
private const val MAX_INLINE_DEPTH = 4

internal fun parseInline(text: String): List<InlineToken> {
    if (text.isEmpty()) return emptyList()
    return try {
        RangeParser(text, 0, text.length, 0).run()
    } catch (e: RuntimeException) {
        listOf(InlineToken.Text(text))
    } catch (e: StackOverflowError) {
        listOf(InlineToken.Text(text))
    }
}

/** Plain text of inline tokens: link labels, accessibility fallbacks and width hints. */
internal fun inlinePlainText(tokens: List<InlineToken>): String {
    val out = StringBuilder()
    appendPlain(tokens, out)
    return out.toString()
}

private fun appendPlain(tokens: List<InlineToken>, out: StringBuilder) {
    for (token in tokens) {
        when (token) {
            is InlineToken.Text -> out.append(token.text)
            is InlineToken.Code -> out.append(token.text)
            is InlineToken.Math -> out.append(token.tex)
            is InlineToken.Strong -> appendPlain(token.children, out)
            is InlineToken.Emphasis -> appendPlain(token.children, out)
            is InlineToken.Strike -> appendPlain(token.children, out)
            is InlineToken.Link -> out.append(token.text)
        }
    }
}

/**
 * End of a closed inline math span starting at [start], or -1. Shared by the block table
 * splitter (a pipe inside `$...$` is not a cell separator) and the emphasis scanner.
 */
internal fun inlineSpanEndAt(text: String, start: Int, end: Int = text.length): Int {
    if (start >= end) return -1
    return when (text[start]) {
        '`' -> {
            val run = runLength(text, start, '`', end)
            findCodeSpanEnd(text, start + run, end, run)
        }
        '$' -> {
            if (start + 1 < end && text[start + 1] == '$') {
                val close = findDoubleDollarOnLine(text, start + 2, end)
                if (close >= 0) close + 2 else -1
            } else {
                val close = findInlineDollarClose(text, start + 1, end)
                if (close >= 0) close + 1 else -1
            }
        }
        '\\' -> {
            if (start + 1 < end && (text[start + 1] == '(' || text[start + 1] == '[')) {
                delimitedMathEnd(text, start, end)
            } else {
                -1
            }
        }
        else -> -1
    }
}

/**
 * Closing `$` for single-dollar math whose content starts at [from], or -1.
 *
 * Ported currency heuristics: the opening `$` must be followed by a non-space
 * character, the closing `$` must be preceded by a non-space and must not be followed by a
 * digit (`$5 and $10` stays currency because the only candidate closing `$` is followed by
 * `10`). The opening `$` may be followed by a digit: `$2\pi r$` and `$2x + 1$` are real
 * formulas and used to be printed raw in tables and prose. One line only; `\$` is skipped.
 */
internal fun findInlineDollarClose(text: String, from: Int, end: Int = text.length): Int {
    if (from >= end) return -1
    val first = text[from]
    if (first.isWhitespace() || first == '$') return -1
    var p = from
    while (p < end) {
        val c = text[p]
        when {
            c == '\n' || c == '\r' -> return -1
            c == '\\' -> p += 2
            c == '$' && p + 1 < end && text[p + 1] == '$' -> p += 2
            c == '$' -> {
                if (text[p - 1].isWhitespace()) return -1
                if (p + 1 < end && text[p + 1].isDigit()) return -1
                return p
            }
            else -> p++
        }
    }
    return -1
}

private fun runLength(text: String, from: Int, c: Char, end: Int = text.length): Int {
    var run = 0
    while (from + run < end && text[from + run] == c) run++
    return run
}

/** Index after the closing backtick run of exactly [run] backticks, or -1. */
private fun findCodeSpanEnd(text: String, from: Int, end: Int, run: Int): Int {
    var p = from
    while (p < end) {
        if (text[p] == '`') {
            val len = runLength(text, p, '`', end)
            if (len == run) return p + len
            p += len
        } else {
            p++
        }
    }
    return -1
}

/** Closing `$$` on the same line, skipping backslash escapes, or -1. */
private fun findDoubleDollarOnLine(text: String, from: Int, end: Int): Int {
    var p = from
    while (p + 1 < end) {
        val c = text[p]
        when {
            c == '\n' || c == '\r' -> return -1
            c == '\\' -> p += 2
            c == '$' && text[p + 1] == '$' -> return p
            else -> p++
        }
    }
    return -1
}

/** Index after `\)` / `\]` closing a span opened at [start], or -1. */
private fun delimitedMathEnd(text: String, start: Int, end: Int): Int {
    val closeToken = if (text[start + 1] == '(') "\\)" else "\\]"
    val close = text.indexOf(closeToken, start + 2)
    return if (close >= 0 && close + 2 <= end) close + 2 else -1
}

private fun isAsciiPunctuation(c: Char): Boolean = c in "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~"

private fun isAsciiLetterOrDigit(c: Char): Boolean =
    (c in 'a'..'z') || (c in 'A'..'Z') || (c in '0'..'9')

private data class LinkParse(val token: InlineToken.Link, val next: Int)

private class RangeParser(
    private val text: String,
    private val start: Int,
    private val end: Int,
    private val depth: Int,
) {
    private val out = ArrayList<InlineToken>()
    private val pendingText = StringBuilder()
    private val noCloser = HashMap<String, Int>()
    private val noCodeCloser = HashMap<Int, Int>()
    private var linkDeadUntil = -1

    fun run(): List<InlineToken> {
        // Past the nesting budget everything is literal text; this also bounds recursion.
        if (depth >= MAX_INLINE_DEPTH) return listOf(InlineToken.Text(text.substring(start, end)))
        var i = start
        while (i < end) {
            i = when (text[i]) {
                '\\' -> handleBackslash(i)
                '`' -> handleBacktick(i)
                '$' -> handleDollar(i)
                '!' -> {
                    if (i + 1 < end && text[i + 1] == '[') {
                        val link = tryParseLink(i + 1)
                        if (link != null) {
                            addToken(link.token)
                            link.next
                        } else {
                            addChar('!')
                            i + 1
                        }
                    } else {
                        addChar('!')
                        i + 1
                    }
                }
                '[' -> handleOpenBracket(i)
                '*', '_' -> handleEmphasis(i, text[i])
                '~' -> handleStrike(i)
                else -> {
                    addChar(text[i])
                    i + 1
                }
            }
        }
        flushText()
        return out
    }

    private fun flushText() {
        if (pendingText.isNotEmpty()) {
            out.add(InlineToken.Text(pendingText.toString()))
            pendingText.setLength(0)
        }
    }

    private fun addChar(c: Char) {
        pendingText.append(c)
    }

    private fun addRun(c: Char, count: Int) {
        repeat(count) { pendingText.append(c) }
    }

    private fun addText(s: String) {
        pendingText.append(s)
    }

    private fun addToken(token: InlineToken) {
        flushText()
        out.add(token)
    }

    private fun child(from: Int, to: Int): List<InlineToken> =
        RangeParser(text, from, to, depth + 1).run()

    private fun handleBackslash(i: Int): Int {
        if (i + 1 >= end) {
            addChar('\\')
            return i + 1
        }
        val next = text[i + 1]
        when (next) {
            '(', '[' -> {
                val closeToken = if (next == '(') "\\)" else "\\]"
                val close = text.indexOf(closeToken, i + 2)
                if (close >= 0 && close + 2 <= end) {
                    val inner = text.substring(i + 2, close).trim()
                    if (inner.isNotEmpty()) {
                        addToken(InlineToken.Math(inner, closed = true))
                        return close + 2
                    }
                }
                // Unclosed delimiter stays visible as typed.
                addChar('\\')
                addChar(next)
                return i + 2
            }
            ')', ']' -> {
                addChar('\\')
                addChar(next)
                return i + 2
            }
            '$' -> {
                addChar('$')
                return i + 2
            }
            else -> {
                if (isAsciiPunctuation(next)) {
                    addChar(next)
                    return i + 2
                }
                addChar('\\')
                return i + 1
            }
        }
    }

    private fun handleBacktick(i: Int): Int {
        val run = runLength(text, i, '`', end)
        val failedAt = noCodeCloser[run]
        if (failedAt != null && i + run >= failedAt) {
            addRun('`', run)
            return i + run
        }
        val closeEnd = findCodeSpanEnd(text, i + run, end, run)
        if (closeEnd < 0) {
            val prev = noCodeCloser[run]
            if (prev == null || i + run < prev) noCodeCloser[run] = i + run
            addRun('`', run)
            return i + run
        }
        var content = text.substring(i + run, closeEnd - run)
        if (content.indexOf('\n') >= 0 || content.indexOf('\r') >= 0) {
            content = buildString(content.length) {
                for (c in content) append(if (c == '\n' || c == '\r') ' ' else c)
            }
        }
        if (content.length >= 2 && content.first() == ' ' && content.last() == ' ' &&
            content.any { it != ' ' }
        ) {
            content = content.substring(1, content.length - 1)
        }
        addToken(InlineToken.Code(content))
        return closeEnd
    }

    private fun handleDollar(i: Int): Int {
        if (i + 1 < end && text[i + 1] == '$') {
            val close = findDoubleDollarOnLine(text, i + 2, end)
            if (close >= 0) {
                val inner = text.substring(i + 2, close).trim()
                if (inner.isNotEmpty()) {
                    addToken(InlineToken.Math(inner, closed = true))
                } else {
                    addText(text.substring(i, close + 2))
                }
                return close + 2
            }
            var lineEnd = i + 2
            while (lineEnd < end && text[lineEnd] != '\n' && text[lineEnd] != '\r') lineEnd++
            val raw = text.substring(i + 2, lineEnd).trim()
            if (raw.isNotEmpty()) {
                // Unclosed `$$` is kept as a raw math token for the streaming preview.
                addToken(InlineToken.Math(raw, closed = false))
                return lineEnd
            }
            addText("$$")
            return i + 2
        }
        val close = findInlineDollarClose(text, i + 1, end)
        if (close >= 0) {
            val inner = text.substring(i + 1, close)
            if (inner.isNotEmpty()) {
                addToken(InlineToken.Math(inner, closed = true))
                return close + 1
            }
        }
        addChar('$')
        return i + 1
    }

    private fun handleOpenBracket(i: Int): Int {
        if (i < linkDeadUntil) {
            addChar('[')
            return i + 1
        }
        val link = tryParseLink(i)
        if (link == null) {
            addChar('[')
            return i + 1
        }
        addToken(link.token)
        return link.next
    }

    private fun tryParseLink(open: Int): LinkParse? {
        var p = open + 1
        var close = -1
        while (p < end) {
            val c = text[p]
            if (c == '\\' && p + 1 < end) {
                p += 2
                continue
            }
            if (c == ']') {
                close = p
                break
            }
            p++
        }
        if (close < 0) {
            // No closing bracket anywhere after this opener: no later opener can succeed either.
            linkDeadUntil = maxOf(linkDeadUntil, end)
            return null
        }
        if (close + 1 >= end || text[close + 1] != '(') {
            linkDeadUntil = maxOf(linkDeadUntil, close)
            return null
        }
        var q = close + 2
        while (q < end && (text[q] == ' ' || text[q] == '\t')) q++
        if (q >= end) {
            linkDeadUntil = maxOf(linkDeadUntil, close)
            return null
        }
        val url: String
        val afterUrl: Int
        if (text[q] == '<') {
            val urlStart = q + 1
            var r = urlStart
            while (r < end && text[r] != '>' && text[r] != '\n' && text[r] != '\r') r++
            if (r >= end || text[r] != '>') {
                linkDeadUntil = maxOf(linkDeadUntil, close)
                return null
            }
            url = text.substring(urlStart, r).trim()
            var t = r + 1
            while (t < end && text[t] != ')' && text[t] != '\n' && text[t] != '\r') t++
            if (t >= end || text[t] != ')') {
                linkDeadUntil = maxOf(linkDeadUntil, close)
                return null
            }
            afterUrl = t
        } else {
            val urlStart = q
            var r = urlStart
            var parens = 0
            var firstWhitespace = -1
            var done = -1
            while (r < end) {
                val c = text[r]
                if (c == '\\' && r + 1 < end) {
                    r += 2
                    continue
                }
                if (c == '\n' || c == '\r') break
                if (c == '(') {
                    parens++
                    r++
                    continue
                }
                if (c == ')') {
                    if (parens == 0) {
                        done = r
                        break
                    }
                    parens--
                    r++
                    continue
                }
                if (firstWhitespace < 0 && (c == ' ' || c == '\t')) firstWhitespace = r
                r++
            }
            if (done < 0) {
                linkDeadUntil = maxOf(linkDeadUntil, close)
                return null
            }
            url = (if (firstWhitespace >= 0) text.substring(urlStart, firstWhitespace) else text.substring(urlStart, done)).trim()
            afterUrl = done
        }
        if (url.isEmpty() || url.any { it.isISOControl() }) {
            linkDeadUntil = maxOf(linkDeadUntil, close)
            return null
        }
        if (close <= open + 1) {
            linkDeadUntil = maxOf(linkDeadUntil, close)
            return null
        }
        val children = child(open + 1, close)
        val label = inlinePlainText(children)
        if (label.isBlank()) {
            linkDeadUntil = maxOf(linkDeadUntil, close)
            return null
        }
        return LinkParse(InlineToken.Link(label, url), afterUrl + 1)
    }

    private fun handleEmphasis(i: Int, ch: Char): Int {
        val run = runLength(text, i, ch, end)
        if (ch == '_' && i > start && isAsciiLetterOrDigit(text[i - 1])) {
            addRun(ch, run)
            return i + run
        }
        val after = i + run
        if (after >= end || text[after].isWhitespace()) {
            addRun(ch, run)
            return i + run
        }
        if (run >= 3) {
            val closer = findCloserCached("$ch:3", after, ch, 3, exact = false)
            if (closer >= 0) {
                val children = child(after, closer)
                addToken(InlineToken.Strong(listOf(InlineToken.Emphasis(children))))
                return closer + 3
            }
            // Leave the rest of the run to be reconsidered as strong/emphasis.
            addChar(ch)
            return i + 1
        }
        if (run == 2) {
            val closer = findCloserCached("$ch:2", after, ch, 2, exact = false)
            if (closer >= 0) {
                addToken(InlineToken.Strong(child(after, closer)))
                return closer + 2
            }
            addChar(ch)
            return i + 1
        }
        val closer = findCloserCached("$ch:1", after, ch, 1, exact = true)
        if (closer >= 0) {
            addToken(InlineToken.Emphasis(child(after, closer)))
            return closer + 1
        }
        addRun(ch, run)
        return i + run
    }

    private fun handleStrike(i: Int): Int {
        val run = runLength(text, i, '~', end)
        if (run != 2) {
            addRun('~', run)
            return i + run
        }
        val after = i + 2
        if (after >= end || text[after].isWhitespace()) {
            addRun('~', run)
            return i + run
        }
        val closer = findCloserCached("~:2", after, '~', 2, exact = false)
        if (closer >= 0) {
            addToken(InlineToken.Strike(child(after, closer)))
            return closer + 2
        }
        addRun('~', run)
        return i + run
    }

    private fun findCloserCached(key: String, from: Int, ch: Char, minRun: Int, exact: Boolean): Int {
        val failedAt = noCloser[key]
        if (failedAt != null && from >= failedAt) return -1
        val closer = findClosingDelimiter(from, ch, minRun, exact)
        if (closer < 0) {
            val prev = noCloser[key]
            if (prev == null || from < prev) noCloser[key] = from
        }
        return closer
    }

    private fun findClosingDelimiter(from: Int, ch: Char, minRun: Int, exact: Boolean): Int {
        var p = from
        while (p < end) {
            val c = text[p]
            // Delimiters inside code or math spans never close emphasis.
            val spanEnd = inlineSpanEndAt(text, p, end)
            if (spanEnd > p) {
                p = spanEnd
                continue
            }
            if (c == '\\') {
                // Escaped delimiters (`\*`) are never closers.
                p += 2
                continue
            }
            if (c == ch) {
                val run = runLength(text, p, ch, end)
                val lengthOk = if (exact) run == minRun else run >= minRun
                val prevOk = p > from && !text[p - 1].isWhitespace()
                val underscoreOk = ch != '_' || p + run >= end || !isAsciiLetterOrDigit(text[p + run])
                if (lengthOk && prevOk && underscoreOk) return p
                p += run
                continue
            }
            p++
        }
        return -1
    }
}
