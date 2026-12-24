package app.pocketkoan.ui.markdown

/**
 * Formula extraction for the "Formulas in this answer" sheet. Uses the same block and
 * inline tokenizers as the chat renderer, so a formula that is visible in chat is listed
 * and formulas inside code are not. Identical sources are listed once.
 */
private const val MAX_FORMULAS = 50
private const val MAX_FORMULA_CHARS = 2_000
private const val MAX_LIST_FORMULA_DEPTH = 8

internal fun extractFormulasFromMarkdown(markdown: String): List<String> {
    if (markdown.isEmpty()) return emptyList()
    val result = ArrayList<String>()
    val seen = HashSet<String>()
    try {
        collectBlockFormulas(parseMarkdownBlocks(markdown), result, seen, 0)
    } catch (e: RuntimeException) {
        // Extraction is best-effort for the sheet; the chat renderer is the source of truth.
    } catch (e: StackOverflowError) {
        // Same as above; never let weird nesting take down the bubble.
    }
    return result
}

private fun addFormula(tex: String, result: MutableList<String>, seen: MutableSet<String>): Boolean {
    if (result.size >= MAX_FORMULAS) return false
    val value = tex.trim()
    if (value.isEmpty()) return true
    val stored = if (value.length > MAX_FORMULA_CHARS) value.substring(0, MAX_FORMULA_CHARS) else value
    if (seen.add(stored)) result.add(stored)
    return result.size < MAX_FORMULAS
}

/** Returns false once the cap is reached, which stops the traversal early. */
private fun collectBlockFormulas(
    blocks: List<MdBlock>,
    result: MutableList<String>,
    seen: MutableSet<String>,
    depth: Int,
): Boolean {
    for (block in blocks) {
        if (result.size >= MAX_FORMULAS) return false
        when (block) {
            is MdBlock.Heading -> if (!collectInlineFormulas(block.text, result, seen)) return false
            is MdBlock.Paragraph -> if (!collectInlineFormulas(block.text, result, seen)) return false
            is MdBlock.CodeBlock -> Unit
            is MdBlock.MathBlock -> {
                if (block.closed && !addFormula(block.tex, result, seen)) return false
            }
            is MdBlock.ListBlock -> {
                for (item in block.items) {
                    if (result.size >= MAX_FORMULAS) return false
                    if (depth >= MAX_LIST_FORMULA_DEPTH) {
                        if (!collectInlineFormulas(item, result, seen)) return false
                    } else {
                        if (!collectBlockFormulas(parseMarkdownBlocks(item), result, seen, depth + 1)) return false
                    }
                }
            }
            is MdBlock.Quote -> if (!collectBlockFormulas(block.blocks, result, seen, depth)) return false
            is MdBlock.Table -> {
                for (cell in block.header) {
                    if (!collectInlineFormulas(cell, result, seen)) return false
                }
                for (row in block.rows) {
                    for (cell in row) {
                        if (!collectInlineFormulas(cell, result, seen)) return false
                    }
                }
            }
            MdBlock.Rule -> Unit
        }
    }
    return true
}

private fun collectInlineFormulas(text: String, result: MutableList<String>, seen: MutableSet<String>): Boolean {
    if (!text.contains('$') && !text.contains("\\(") && !text.contains("\\[")) return true
    return collectTokens(parseInline(text), result, seen, 0)
}

private fun collectTokens(
    tokens: List<InlineToken>,
    result: MutableList<String>,
    seen: MutableSet<String>,
    depth: Int,
): Boolean {
    if (depth > 8) return true
    for (token in tokens) {
        if (result.size >= MAX_FORMULAS) return false
        when (token) {
            is InlineToken.Math -> {
                if (token.closed && !addFormula(token.tex, result, seen)) return false
            }
            is InlineToken.Strong -> if (!collectTokens(token.children, result, seen, depth + 1)) return false
            is InlineToken.Emphasis -> if (!collectTokens(token.children, result, seen, depth + 1)) return false
            is InlineToken.Strike -> if (!collectTokens(token.children, result, seen, depth + 1)) return false
            is InlineToken.Text, is InlineToken.Code, is InlineToken.Link -> Unit
        }
    }
    return true
}
