package app.pocketkoan.ui.chat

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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.pocketkoan.R
import app.pocketkoan.ui.markdown.LatexBlock
import app.pocketkoan.ui.markdown.extractFormulasFromMarkdown

private const val SHEET_HEIGHT_FRACTION = 0.85f

/**
 * Every rendered formula in the answer, in document order, without delimiters.
 *
 * Uses the same tokenizer as the chat: `$...$`, `$$...$$`, `\(...\)` and `\[...\]` count,
 * code spans/blocks do not, currency like `$5` does not, and identical sources are listed
 * once. Results are capped at 50 formulas of at most 2,000 characters for the sheet.
 */
fun extractFormulas(markdown: String): List<String> = extractFormulasFromMarkdown(markdown)

/** Every formula in the answer, rendered by the same JLatexMath renderer as the chat. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormulaSheet(
    markdown: String,
    onDismiss: () -> Unit,
) {
    val formulas = remember(markdown) { extractFormulas(markdown) }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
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
                        Column(modifier = Modifier.fillMaxWidth()) {
                            // A failed formula shows its raw TeX with a note; the sheet
                            // adds one Copy button per formula either way.
                            LatexBlock(
                                tex = formula,
                                modifier = Modifier.fillMaxWidth(),
                                showCopy = false,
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
                                Text(stringResource(R.string.render_copy_formula))
                            }
                        }
                    }
                }
            }
        }
    }
}
