package app.pocketkoan.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pocketkoan.R
import app.pocketkoan.data.Memory
import app.pocketkoan.data.MemoryDoc
import app.pocketkoan.data.MemoryNote
import app.pocketkoan.data.MemoryNotes
import app.pocketkoan.data.ProjectMemory
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shows what the project remembers and lets the user fix it without leaving the app.
 *
 * By default it lists the notes the agent (or the user) left in MEMORY.md: pin keeps a
 * note in the prompt even when the file outgrows the window, edit changes its text,
 * delete removes it. "Edit as text" still opens the whole file, because it is a normal
 * Markdown file: [ProjectMemory.read] returns only the tail that fits the prompt, so
 * saving that tail back would silently delete every older note.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemorySheet(
    root: File,
    onDismiss: () -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var memory by remember { mutableStateOf<Memory?>(null) }
    var full by remember { mutableStateOf<String?>(null) }
    var openedMtime by remember { mutableStateOf(0L) }
    var editing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var changed by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf<NoteDraft?>(null) }
    var deletingNote by remember { mutableStateOf<MemoryNote?>(null) }

    suspend fun load() {
        val loaded = withContext(Dispatchers.IO) {
            ProjectMemory.read(root, enabled = true) to ProjectMemory.readFull(root)
        }
        memory = loaded.first
        full = loaded.second
        openedMtime = withContext(Dispatchers.IO) { ProjectMemory.modifiedAt(root) }
    }

    LaunchedEffect(root) { load() }

    val doc = remember(full) { MemoryNotes.parse(full.orEmpty()) }
    val today = remember { LocalDate.now() }

    /**
     * Applies [transform] to the freshest file on disk under the same lock save_memory
     * uses, so a note the agent appended meanwhile is never overwritten by a stale copy.
     */
    fun persist(transform: (MemoryDoc) -> MemoryDoc) {
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                synchronized(ProjectMemory) {
                    val currentText = ProjectMemory.readFull(root).orEmpty()
                    val current = MemoryNotes.parse(currentText)
                    val next = transform(current)
                    if (next == current) {
                        true
                    } else {
                        val text = if (currentText.isBlank()) {
                            "# Project memory\n\n" + MemoryNotes.render(next).trimStart('\n')
                        } else {
                            MemoryNotes.render(next)
                        }
                        ProjectMemory.write(root, text, File(root, ".koan/backup"))
                    }
                }
            }
            when (outcome) {
                true -> {
                    saved = true
                    failed = false
                    changed = false
                    load()
                }
                else -> {
                    failed = true
                    saved = false
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.memory_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.memory_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))

            if (editing) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = {
                        draft = it
                        saved = false
                        failed = false
                        changed = false
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
            } else {
                if (full == null) {
                    val text = when {
                        memory is Memory.Empty -> stringResource(R.string.memory_empty)
                        else -> stringResource(R.string.memory_missing)
                    }
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(max = 440.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        // Free-form header / manual paragraphs stay visible above the notes.
                        val otherText = doc.lines
                            .filterIndexed { index, _ -> doc.notes.none { it.lineIndex == index } }
                            .joinToString("\n")
                            .trim()
                        if (otherText.isNotEmpty()) {
                            Text(
                                text = otherText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (doc.notes.isEmpty()) {
                            Text(
                                text = stringResource(R.string.memory_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        doc.notes.forEachIndexed { index, note ->
                            NoteRow(
                                note = note,
                                stale = MemoryNotes.isStale(note.date, note.pinned, today),
                                onTogglePin = { persist { MemoryNotes.togglePin(it, index) } },
                                onEdit = { editingNote = NoteDraft(index, note.text) },
                                onDelete = { deletingNote = note },
                            )
                        }
                    }
                }
                if ((memory as? Memory.Text)?.truncated == true) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.memory_truncated),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (saved) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.memory_saved),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (failed) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.memory_failed),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (changed) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.memory_changed),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Spacer(Modifier.height(10.dp))
            if (editing) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = {
                            scope.launch {
                                // Check and write under the same lock the save_memory tool
                                // uses, so neither a concurrent append nor a change since this
                                // sheet opened can be overwritten by a stale copy.
                                val outcome = withContext(Dispatchers.IO) {
                                    synchronized(ProjectMemory) {
                                        val mtime = ProjectMemory.modifiedAt(root)
                                        if (full != null && mtime != openedMtime) {
                                            null
                                        } else {
                                            ProjectMemory.write(
                                                root,
                                                draft,
                                                File(root, ".koan/backup"),
                                            )
                                        }
                                    }
                                }
                                when (outcome) {
                                    null -> changed = true
                                    true -> {
                                        editing = false
                                        saved = true
                                        // A retry after a failed save must not leave the red
                                        // line next to the green "Saved" one.
                                        failed = false
                                        changed = false
                                        load()
                                    }
                                    else -> failed = true
                                }
                            }
                        },
                    ) { Text(stringResource(R.string.sessions_save)) }
                    TextButton(onClick = { editing = false }) {
                        Text(stringResource(R.string.common_cancel))
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { editingNote = NoteDraft(index = -1, text = "") },
                    ) { Text(stringResource(R.string.memory_add_note)) }
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            draft = full?.takeIf { it.isNotBlank() } ?: ProjectMemory.template()
                            changed = false
                            failed = false
                            editing = true
                        },
                    ) {
                        Text(stringResource(R.string.memory_edit_as_text))
                    }
                }
            }
        }
    }

    val noteDraft = editingNote
    if (noteDraft != null) {
        var text by remember(noteDraft) { mutableStateOf(noteDraft.text) }
        AlertDialog(
            onDismissRequest = { editingNote = null },
            containerColor = MaterialTheme.colorScheme.background,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    stringResource(
                        if (noteDraft.index < 0) R.string.memory_add_note else R.string.memory_edit_note,
                    ),
                )
            },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { if (it.length <= 2000) text = it },
                    label = { Text(stringResource(R.string.memory_note_label)) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 240.dp),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = text.isNotBlank() && text.length <= 2000,
                    onClick = {
                        val value = text
                        val target = noteDraft
                        editingNote = null
                        persist { doc ->
                            runCatching {
                                if (target.index < 0) {
                                    MemoryNotes.addNote(doc, value, LocalDate.now().toString())
                                } else {
                                    MemoryNotes.updateNote(doc, target.index, value)
                                }
                            }.getOrDefault(doc)
                        }
                    },
                ) { Text(stringResource(R.string.sessions_save)) }
            },
            dismissButton = {
                TextButton(onClick = { editingNote = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    val pendingDelete = deletingNote
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { deletingNote = null },
            containerColor = MaterialTheme.colorScheme.background,
            shape = RoundedCornerShape(16.dp),
            title = { Text(stringResource(R.string.memory_delete_title)) },
            text = { Text(pendingDelete.text, maxLines = 4, overflow = TextOverflow.Ellipsis) },
            confirmButton = {
                TextButton(
                    onClick = {
                        deletingNote = null
                        persist { doc ->
                            val index = doc.notes.indexOfFirst {
                                it.date == pendingDelete.date && it.text == pendingDelete.text
                            }
                            if (index >= 0) MemoryNotes.deleteNote(doc, index) else doc
                        }
                    },
                ) { Text(stringResource(R.string.common_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deletingNote = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

private data class NoteDraft(val index: Int, val text: String)

@Composable
private fun NoteRow(
    note: MemoryNote,
    stale: Boolean,
    onTogglePin: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 6.dp, end = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = note.date,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (note.pinned) {
                    Text(
                        text = " · " + stringResource(R.string.memory_pinned),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (stale) {
                    Text(
                        text = " · " + stringResource(R.string.memory_stale),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = note.text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                IconButton(onClick = onTogglePin) {
                    Icon(
                        imageVector = Icons.Filled.Favorite,
                        contentDescription = stringResource(
                            if (note.pinned) R.string.memory_unpin else R.string.memory_pin,
                        ),
                        tint = if (note.pinned) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = stringResource(R.string.chat_edit),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = stringResource(R.string.common_delete),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
