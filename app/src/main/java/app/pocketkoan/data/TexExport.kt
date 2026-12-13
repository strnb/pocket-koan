package app.pocketkoan.data

/**
 * Renders a Markdown transcript as a standalone LaTeX article.
 *
 * The app never compiles the result; the user does. Ordinary text is escaped, inline and
 * display formulas pass through as LaTeX, and primitives that read files or start
 * processes are stripped so a pasted transcript cannot do either when it is compiled.
 */
object TexExport {

    /** Commands that reach outside the document; removed even from literal user text. */
    private val DANGEROUS = Regex("""\\(?:input|include|write18|immediate|openout)\b""")

    private val HEADING = Regex("""^(#{1,3})\s+(.+)$""")
    private val BULLET = Regex("""^[-*+]\s+(.*)$""")

    fun render(title: String, markdown: String): String {
        val body = StringBuilder(markdown.length + 256)
        writeBody(markdown, body)
        return buildString(body.length + 512) {
            append("\\documentclass[11pt]{article}\n")
            append("\\usepackage[utf8]{inputenc}\n")
            append("\\usepackage{amsmath,amssymb}\n")
            append("\\usepackage{hyperref}\n")
            append("\\usepackage{geometry}\n")
            append("\\geometry{margin=2.5cm}\n")
            // The transcript opens with its title as a section, so the title given here
            // only sets the PDF metadata instead of printing a second copy.
            append("\\hypersetup{pdftitle={").append(escape(strip(title))).append("}}\n")
            append("\\begin{document}\n\n")
            append(body)
            append("\\end{document}\n")
        }
    }

    /** Line-oriented Markdown: headings, lists, fences, display math, paragraphs. */
    private fun writeBody(markdown: String, out: StringBuilder) {
        val lines = markdown.lines()
        var index = 0
        var listOpen = false

        fun closeList() {
            if (listOpen) {
                out.append("\\end{itemize}\n\n")
                listOpen = false
            }
        }

        while (index < lines.size) {
            val text = lines[index].trim()
            index++
            when {
                text.startsWith("```") -> {
                    closeList()
                    val code = StringBuilder()
                    while (index < lines.size && !lines[index].trim().startsWith("```")) {
                        code.append(lines[index]).append('\n')
                        index++
                    }
                    if (index < lines.size) index++
                    // A code line must not be able to close the environment early.
                    out.append("\\begin{verbatim}\n")
                        .append(code.toString().replace("\\end{verbatim}", "\\end {verbatim}"))
                        .append("\\end{verbatim}\n\n")
                }
                text.isEmpty() -> closeList()
                text.startsWith("$$") && !text.substring(2).contains("$$") -> {
                    var close = index
                    while (close < lines.size && !lines[close].contains("$$")) close++
                    if (close >= lines.size) {
                        // No closing $$: it was literal text, not a formula.
                        closeList()
                        out.append(inline(strip(text))).append("\n\n")
                    } else {
                        closeList()
                        val math = StringBuilder(text.substring(2))
                        while (index < close) {
                            math.append(' ').append(lines[index].trim())
                            index++
                        }
                        math.append(' ').append(lines[close].substringBefore("$$"))
                        index = close + 1
                        out.append("\\[\n").append(strip(math.toString().trim())).append("\n\\]\n\n")
                    }
                }
                HEADING.matches(text) -> {
                    closeList()
                    val match = HEADING.matchEntire(text)!!
                    val command = when (match.groupValues[1].length) {
                        1 -> "section"
                        2 -> "subsection"
                        else -> "subsubsection"
                    }
                    out.append('\\').append(command).append('{')
                        .append(inline(strip(match.groupValues[2]))).append("}\n\n")
                }
                BULLET.matches(text) -> {
                    if (!listOpen) {
                        out.append("\\begin{itemize}\n")
                        listOpen = true
                    }
                    val item = BULLET.matchEntire(text)!!.groupValues[1]
                    out.append("\\item ").append(inline(strip(item))).append('\n')
                }
                else -> {
                    closeList()
                    out.append(inline(strip(text))).append("\n\n")
                }
            }
        }
        closeList()
    }

    /** Converts inline Markdown; everything that is not markup is escaped. */
    private fun inline(text: String): String {
        if (text.isEmpty()) return text
        val out = StringBuilder(text.length + 16)
        var index = 0
        while (index < text.length) {
            when {
                text.startsWith("$$", index) && text.indexOf("$$", index + 2) > index + 1 -> {
                    val end = text.indexOf("$$", index + 2)
                    out.append("\\[ ").append(strip(text.substring(index + 2, end).trim()))
                        .append(" \\]")
                    index = end + 2
                }
                text[index] == '$' && !text.startsWith("$$", index) &&
                    text.indexOf('$', index + 1) > index -> {
                    val end = text.indexOf('$', index + 1)
                    out.append("\\( ").append(strip(text.substring(index + 1, end).trim()))
                        .append(" \\)")
                    index = end + 1
                }
                text[index] == '`' && text.indexOf('`', index + 1) > index -> {
                    val end = text.indexOf('`', index + 1)
                    out.append("\\texttt{")
                        .append(escape(strip(text.substring(index + 1, end))))
                        .append('}')
                    index = end + 1
                }
                text.startsWith("**", index) && text.indexOf("**", index + 2) > index + 1 -> {
                    val end = text.indexOf("**", index + 2)
                    out.append("\\textbf{")
                        .append(inline(strip(text.substring(index + 2, end))))
                        .append('}')
                    index = end + 2
                }
                text[index] == '*' && text.indexOf('*', index + 1) > index + 1 -> {
                    val end = text.indexOf('*', index + 1)
                    out.append("\\emph{")
                        .append(inline(strip(text.substring(index + 1, end))))
                        .append('}')
                    index = end + 1
                }
                else -> {
                    out.appendEscaped(text[index])
                    index++
                }
            }
        }
        return out.toString()
    }

    private fun strip(text: String): String = DANGEROUS.replace(text, "")

    private fun escape(text: String): String {
        val out = StringBuilder(text.length + 16)
        text.forEach { out.appendEscaped(it) }
        return out.toString()
    }

    private fun StringBuilder.appendEscaped(char: Char) {
        when (char) {
            '\\' -> append("\\textbackslash{}")
            '{' -> append("\\{")
            '}' -> append("\\}")
            '$' -> append("\\$")
            '&' -> append("\\&")
            '#' -> append("\\#")
            '^' -> append("\\textasciicircum{}")
            '_' -> append("\\_")
            '~' -> append("\\textasciitilde{}")
            '%' -> append("\\%")
            else -> append(char)
        }
    }
}
