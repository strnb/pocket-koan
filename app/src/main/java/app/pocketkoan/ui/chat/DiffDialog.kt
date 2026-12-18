package app.pocketkoan.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import android.widget.Toast
import app.pocketkoan.R
import app.pocketkoan.files.Backups
import app.pocketkoan.files.DiffLine
import app.pocketkoan.files.LineDiff
import app.pocketkoan.files.RestoreOutcome
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A diff longer than this is not a phone screen; the dialog says it is cut. */
private const val MAX_DIFF_BYTES = 1L * 1024 * 1024

/**
 * "Show changes" and "Undo" for one finished file-tool call.
 *
 * The caller resolves [relativePath] through `PathGuard` and decides [canUndo], so this
 * composable does no filesystem work while measuring. The path comes from the call's
 * arguments, never from the tool's output text: a model could print a path of its choosing,
 * and undo would then copy a file from outside the project.
 *
 * [movesSource] is true for `move_file`: its undo restores the source at its old path and
 * leaves the moved copy at the new one, so the wording must not promise a full restore.
 * Newly created files have no older version: their undo deletes them, and the confirmation
 * says that instead of claiming a previous version comes back.
 */
@Composable
fun FileChangeActions(
    relativePath: String,
    root: File,
    canUndo: Boolean,
    modifier: Modifier = Modifier,
    movesSource: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var diff by remember { mutableStateOf<List<DiffLine>?>(null) }
    var loading by remember { mutableStateOf(false) }
    var confirmUndo by remember { mutableStateOf(false) }
    var undoDeletesCreated by remember { mutableStateOf(false) }
    var undoAvailable by remember(canUndo) { mutableStateOf(canUndo) }
    // Notes inside the diff list were hard-coded English; use the app's own language.
    val notes = DiffNotes(
        created = stringResource(R.string.change_diff_created),
        tooLarge = stringResource(R.string.change_diff_too_large),
        unchanged = stringResource(R.string.change_diff_unchanged),
    )

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            enabled = !loading,
            onClick = {
                loading = true
                scope.launch {
                    val result = withContext(Dispatchers.IO) { loadDiff(root, relativePath, notes) }
                    diff = result
                    loading = false
                }
            },
        ) {
            Text(stringResource(R.string.change_show))
        }
        if (undoAvailable) {
            TextButton(
                onClick = {
                    // Learn whether this is a deletion before wording the question:
                    // a window is only shown, so the check is fast and off the main thread.
                    scope.launch {
                        undoDeletesCreated = withContext(Dispatchers.IO) {
                            !movesSource && Backups.undoDeletesCreated(root, relativePath)
                        }
                        confirmUndo = true
                    }
                },
            ) {
                Text(stringResource(R.string.change_undo))
            }
        }
    }

    diff?.let { lines ->
        DiffDialog(lines = lines, onDismiss = { diff = null })
    }

    if (confirmUndo) {
        val question = when {
            movesSource -> stringResource(R.string.change_undo_move_text, relativePath)
            undoDeletesCreated -> stringResource(R.string.change_undo_delete_text, relativePath)
            else -> stringResource(R.string.change_undo_text, relativePath)
        }
        AlertDialog(
            onDismissRequest = { confirmUndo = false },
            title = {
                Text(
                    stringResource(
                        if (undoDeletesCreated) {
                            R.string.change_undo_delete_title
                        } else {
                            R.string.change_undo_title
                        },
                    ),
                )
            },
            text = { Text(question) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmUndo = false
                        scope.launch {
                            val outcome = withContext(Dispatchers.IO) {
                                Backups.restoreOutcome(root, relativePath)
                            }
                            undoAvailable = withContext(Dispatchers.IO) {
                                Backups.canRestore(root, relativePath)
                            }
                            // The toast names what happened: restored, source only, or
                            // the created file deleted. "File restored" was a lie for the
                            // last two, which is what most write/copy calls actually do.
                            val message = when (outcome) {
                                RestoreOutcome.RESTORED -> if (movesSource) {
                                    R.string.change_undo_move_done
                                } else {
                                    R.string.change_undo_done
                                }
                                RestoreOutcome.DELETED_CREATED -> R.string.change_undo_deleted
                                RestoreOutcome.NOTHING -> R.string.change_undo_failed
                            }
                            Toast.makeText(context, context.getString(message), Toast.LENGTH_SHORT).show()
                        }
                    },
                ) { Text(stringResource(R.string.change_undo)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmUndo = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun DiffDialog(lines: List<DiffLine>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.change_title)) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                items(lines) { line ->
                    DiffRow(line)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) }
        },
    )
}

@Composable
private fun DiffRow(line: DiffLine) {
    val (marker, tint) = when (line.kind) {
        DiffLine.Kind.ADDED ->
            "+" to MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
        DiffLine.Kind.REMOVED ->
            "-" to MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
        DiffLine.Kind.NOTE ->
            "…" to MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        DiffLine.Kind.SAME -> " " to androidx.compose.ui.graphics.Color.Transparent
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(tint)
            .padding(horizontal = 4.dp, vertical = 1.dp),
    ) {
        Text(
            text = marker,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = if (line.kind == DiffLine.Kind.NOTE) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        )
        Spacer(Modifier.padding(horizontal = 3.dp))
        Text(
            text = line.text,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = if (line.kind == DiffLine.Kind.NOTE) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        )
    }
}

/** Localized notes, the only lines in a diff that are words rather than file content. */
internal data class DiffNotes(val created: String, val tooLarge: String, val unchanged: String)

/** Compares the newest snapshot with the file as it is now. */
internal fun loadDiff(root: File, relative: String, notes: DiffNotes): List<DiffLine> {
    val before = Backups.latest(root, relative)
        ?: return listOf(DiffLine(DiffLine.Kind.NOTE, notes.created))
    if (before.length() > MAX_DIFF_BYTES) {
        return listOf(DiffLine(DiffLine.Kind.NOTE, notes.tooLarge))
    }
    val target = File(root, relative)
    val after = if (target.isFile && target.length() <= MAX_DIFF_BYTES) {
        runCatching { target.readText() }.getOrDefault("")
    } else {
        ""
    }
    val lines = LineDiff.diff(runCatching { before.readText() }.getOrDefault(""), after)
    // A write with identical content is not an error, but an empty diff would look broken.
    return if (lines.all { it.kind == DiffLine.Kind.SAME }) {
        listOf(DiffLine(DiffLine.Kind.NOTE, notes.unchanged)) + lines
    } else {
        lines
    }
}
