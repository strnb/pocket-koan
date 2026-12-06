package app.pocketkoan.data

/**
 * Builds the MATCH expression for the FTS index.
 *
 * FTS treats punctuation and uppercase words like `AND`, `OR` and `NEAR` as syntax, so
 * input is split into plain lowercase letters and digits first. FTS4 only honours a
 * prefix marker on an unquoted term — `"eigenvalue"*` matches nothing, `eigenvalue*`
 * matches `eigenvalues`, `eigenvalue` and `eigenvalued` — so the terms go in bare.
 *
 * Returns null when nothing usable is left, so callers can fall back to a substring
 * search instead of a query that matches everything.
 */
fun ftsExpression(input: String): String? {
    val terms = ftsTerms(input)
    if (terms.isEmpty()) return null
    return terms.joinToString(" ") { "$it*" }
}

/** The words an FTS query can actually use, in the order the user typed them. */
fun ftsTerms(input: String): List<String> = input
    .lowercase()
    .split(NOT_WORD)
    .filter { it.length >= 2 }
    .distinct()
    .take(MAX_TERMS)

/** Letters of any alphabet and digits; everything else separates terms. */
private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")

private val EMPHASIS = Regex("\\*\\*|__|`|```")
private val MATH = Regex("\\$\\$?[\\s\\S]*?\\$\\$?|\\$\\$?")
private val MATH_COMMAND = Regex("\\\\[a-zA-Z]+")

/**
 * Reads a message as plain text for a list row or a search snippet: math and emphasis
 * markers become noise once the row cannot render them, so they are removed rather
 * than shown as `$$…$$` and `**…**`.
 */
fun plainSnippet(text: String): String = text
    .replace("```", " ")
    .replace(MATH, " ")
    .replace(EMPHASIS, "")
    .replace(MATH_COMMAND, "")
    // Removing a formula can leave a bare full stop or a space before a comma.
    .replace(Regex("\\s+([.,;:!?])"), "$1")
    .replace(Regex("([.,;:!?])\\1+"), "$1")
    // "SymPy:." reads as a typo; the colon already ends that clause.
    .replace(Regex("([:;,])[.]"), "$1")
    .replace(Regex("\\s+"), " ")
    .replace(Regex("^[\\s.,;:!?]+"), "")
    .trim()


/**
 * A hard ceiling: each extra term widens the index scan, and a long phrase is not a
 * better search — it is a slower one.
 *
 * shortcut: no stemming beyond prefix matching, so Russian case endings inside a word
 * (not at its end) are not found; upgrade to FTS5 with a stemmer if this proves too
 * narrow.
 */
private const val MAX_TERMS = 8
