package app.pocketkoan.ui.chat

import android.widget.TextView
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.pocketkoan.R
import io.noties.markwon.Markwon

private const val MAX_FORMULA_CHARS = 2_000
private const val MAX_FORMULAS = 50
private const val FORMULA_TEXT_SIZE = 17f
private const val SHEET_HEIGHT_FRACTION = 0.85f

/**
 * Every `$$...$$` in the text, in order, without the delimiters. Duplicates kept.
 *
 * Single-line and non-greedy. `$$` inside inline code spans and fenced blocks is
 * ignored, the same places Markwon treats as literal.
 */
fun extractFormulas(markdown: String): List<String> {
    val result = mutableListOf<String>()
    var fenceChar: Char? = null
    var fenceLen = 0
    for (line in markdown.lineSequence()) {
        if (result.size >= MAX_FORMULAS) break
        if (fenceChar != null) {
            if (closesFence(line, fenceChar, fenceLen)) {
                fenceChar = null
                fenceLen = 0
            }
            continue
        }
        val fence = fenceStart(line)
        if (fence != null) {
            fenceChar = fence.first
            fenceLen = fence.second
            continue
        }
        scanLine(line, result)
    }
    return result
}

private fun scanLine(line: String, out: MutableList<String>) {
    val n = line.length
    var i = 0
    while (i < n && out.size < MAX_FORMULAS) {
        val c = line[i]
        if (c == '`') {
            val run = runLength(line, i, '`')
            val end = inlineCodeEnd(line, i + run, run)
            if (end >= 0) {
                i = end
            } else {
                i += run
            }
            continue
        }
        if (c == '$' && i + 1 < n && line[i + 1] == '$') {
            val close = line.indexOf("$$", i + 2)
            if (close < 0) {
                i += 2
                continue
            }
            val formula = line.substring(i + 2, close).trim()
            if (formula.isNotEmpty()) out += formula.take(MAX_FORMULA_CHARS)
            i = close + 2
            continue
        }
        i++
    }
}

/** Opening fence kind and length, or null when the line is not a fence. */
private fun fenceStart(line: String): Pair<Char, Int>? {
    var i = 0
    while (i < line.length && (line[i] == ' ' || line[i] == '\t')) i++
    if (i >= line.length) return null
    val c = line[i]
    if (c != '`' && c != '~') return null
    val run = runLength(line, i, c)
    return if (run >= 3) c to run else null
}

private fun closesFence(line: String, fenceChar: Char, fenceLen: Int): Boolean {
    var i = 0
    while (i < line.length && (line[i] == ' ' || line[i] == '\t')) i++
    var run = 0
    while (i + run < line.length && line[i + run] == fenceChar) run++
    if (run < fenceLen) return false
    var rest = i + run
    while (rest < line.length && (line[rest] == ' ' || line[rest] == '\t')) rest++
    return rest == line.length
}

private fun runLength(text: String, from: Int, c: Char): Int {
    var run = 0
    while (from + run < text.length && text[from + run] == c) run++
    return run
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

/** Every formula in the answer, rendered by the chat's own LaTeX-enabled Markwon. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormulaSheet(
    markdown: String,
    markwon: Markwon,
    onDismiss: () -> Unit,
) {
    val formulas = remember(markdown) { extractFormulas(markdown) }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(SHEET_HEIGHT_FRACTION)
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.formulas_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(8.dp))
            if (formulas.isEmpty()) {
                Text(
                    text = stringResource(R.string.formula_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(formulas) { formula ->
                        Column {
                            AndroidView(
                                modifier = Modifier.fillMaxWidth(),
                                factory = { context ->
                                    TextView(context).apply {
                                        textSize = FORMULA_TEXT_SIZE
                                        setLineSpacing(0f, 1.2f)
                                    }
                                },
                                update = { view ->
                                    view.setTextColor(textColor)
                                    markwon.setMarkdown(view, "$$" + formula + "$$")
                                },
                            )
                            TextButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(formula))
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.formula_copied),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                },
                            ) {
                                Text(stringResource(R.string.formula_copy))
                            }
                        }
                    }
                }
            }
        }
    }
}
