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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pocketkoan.R
import app.pocketkoan.data.Memory
import app.pocketkoan.data.ProjectMemory
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shows what the project remembers and lets the user fix it without leaving the app.
 * A file on a computer is not an option on a phone, so editing here is the only way to
 * bring existing notes in.
 *
 * The editor always works on the whole file. [ProjectMemory.read] returns only the tail
 * that fits the prompt; saving that tail back would silently delete every older note.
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

    suspend fun load() {
        val loaded = withContext(Dispatchers.IO) {
            ProjectMemory.read(root, enabled = true) to ProjectMemory.readFull(root)
        }
        memory = loaded.first
        full = loaded.second
        openedMtime = withContext(Dispatchers.IO) { ProjectMemory.modifiedAt(root) }
    }

    LaunchedEffect(root) { load() }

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
                val text = when {
                    !full.isNullOrBlank() -> full.orEmpty()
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
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (editing) {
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
                } else {
                    TextButton(
                        onClick = {
                            draft = full?.takeIf { it.isNotBlank() } ?: ProjectMemory.template()
                            changed = false
                            editing = true
                        },
                    ) {
                        Text(
                            stringResource(
                                if (memory is Memory.Missing) R.string.memory_create else R.string.memory_edit,
                            ),
                        )
                    }
                }
            }
        }
    }
}
