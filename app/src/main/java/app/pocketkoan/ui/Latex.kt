package app.pocketkoan.ui

private val BLOCK_MATH = Regex("""\$\$[\s\S]+?\$\$""")
private val INLINE_MATH = Regex("""(?<!\$)\$(?!\$)(.+?)(?<!\$)\$(?!\$)""")
private val PLACEHOLDER = Regex("\u0001(\\d+)\u0001")
private val TABLE_ROW = Regex("""(?m)^[ \t]*\|.*$""")

/**
 * Markwon's LaTeX plugin only understands `$$...$$`, while models and users write
 * inline math as `$...$`. This rewrites inline math to the double-dollar form and
 * leaves existing blocks untouched.
 *
 * Pipes inside math on a table row are escaped first: Markwon splits cells on every
 * `|`, so `$\ln|y| = x^2 + C$` would otherwise break the whole table.
 */
fun normalizeInlineLatex(text: String): String {
    if (!text.contains('$')) return text

    val prepared = TABLE_ROW.replace(text) { row -> escapeMathPipes(row.value) }

    val blocks = mutableListOf<String>()
    val protectedText = BLOCK_MATH.replace(prepared) { match ->
        blocks += match.value
        "\u0001${blocks.lastIndex}\u0001"
    }
    val normalized = INLINE_MATH.replace(protectedText) { match ->
        "\$\$" + match.groupValues[1] + "\$\$"
    }
    return PLACEHOLDER.replace(normalized) { match ->
        blocks[match.groupValues[1].toInt()]
    }
}

/** Prefixes `|` with a backslash while inside `$...$`, ignoring already escaped ones. */
private fun escapeMathPipes(line: String): String {
    if (!line.contains('|')) return line
    val out = StringBuilder(line.length + 8)
    var inMath = false
    line.forEachIndexed { index, ch ->
        val escaped = index > 0 && line[index - 1] == '\\'
        when {
            ch == '$' && !escaped -> {
                inMath = !inMath
                out.append(ch)
            }
            ch == '|' && inMath && !escaped -> out.append("\\|")
            else -> out.append(ch)
        }
    }
    return out.toString()
}
