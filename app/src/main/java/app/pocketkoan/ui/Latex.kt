package app.pocketkoan.ui

private val BLOCK_MATH = Regex("""\$\$[\s\S]+?\$\$""")
private val INLINE_MATH = Regex("""(?<!\$)\$(?!\$)(.+?)(?<!\$)\$(?!\$)""")
private val PLACEHOLDER = Regex("\u0001(\\d+)\u0001")

/**
 * Markwon's LaTeX plugin only understands `$$...$$`, while models and users write
 * inline math as `$...$`. This rewrites inline math to the double-dollar form and
 * leaves existing blocks untouched.
 */
fun normalizeInlineLatex(text: String): String {
    if (!text.contains('$')) return text

    val blocks = mutableListOf<String>()
    val protectedText = BLOCK_MATH.replace(text) { match ->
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
