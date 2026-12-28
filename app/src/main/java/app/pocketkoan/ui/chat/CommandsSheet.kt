package app.pocketkoan.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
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
import app.pocketkoan.tools.SlashCommand
import app.pocketkoan.tools.SlashCommandRules
import kotlinx.coroutines.launch

/**
 * Editor for the project's slash commands: `/name args` in the composer becomes the
 * command's template with the arguments filled in. Commands are personal presets of this
 * device (kept in `.koan/commands.json`), the model never sees them as tools.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommandsSheet(
    commands: List<SlashCommand>,
    onSaveList: suspend (List<SlashCommand>) -> Boolean,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var list by remember(commands) { mutableStateOf(commands) }
    var editing by remember { mutableStateOf<EditTarget?>(null) }
    var failed by remember { mutableStateOf(false) }

    fun persist(next: List<SlashCommand>) {
        scope.launch {
            failed = !onSaveList(next)
            if (!failed) list = next
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(stringResource(R.string.commands_title), style = MaterialTheme.typography.titleLarge)
            Text(
                text = stringResource(R.string.commands_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (failed) {
                Text(
                    text = stringResource(R.string.commands_save_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = { editing = EditTarget(index = -1, command = SlashCommand("", "", "")) },
                enabled = list.size < SlashCommandRules.MAX_COMMANDS,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.commands_add))
            }
            Spacer(Modifier.height(12.dp))
            if (list.isEmpty()) {
                Text(
                    text = stringResource(R.string.commands_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(list, key = { _, item -> item.name }) { index, command ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { editing = EditTarget(index, command) },
                                ) {
                                    Text(
                                        text = "/" + command.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (command.description.isNotBlank()) {
                                        Text(
                                            text = command.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(
                                        text = command.template,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(onClick = {
                                    persist(list.filterIndexed { i, _ -> i != index })
                                }) {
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
            }
        }
    }

    val target = editing
    if (target != null) {
        var name by remember(target) { mutableStateOf(target.command.name) }
        var description by remember(target) { mutableStateOf(target.command.description) }
        var template by remember(target) { mutableStateOf(target.command.template) }
        val existing = list.map { it.name }.filter { it != target.command.name }.toSet()
        val candidate = SlashCommand(
            name = SlashCommandRules.normalizeName(name),
            description = description.trim(),
            template = template.trim(),
        )
        val validation = SlashCommandRules.validate(candidate, existing)
        AlertDialog(
            onDismissRequest = { editing = null },
            containerColor = MaterialTheme.colorScheme.background,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    stringResource(
                        if (target.index < 0) R.string.commands_add else R.string.commands_edit,
                    ),
                )
            },
            text = {
                Column {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.commands_name)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = description,
                        onValueChange = { if (it.length <= SlashCommandRules.MAX_DESCRIPTION) description = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.commands_description)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = template,
                        onValueChange = { if (it.length <= SlashCommandRules.MAX_TEMPLATE) template = it },
                        label = { Text(stringResource(R.string.commands_template)) },
                        supportingText = {
                            Text(
                                if (validation.ok) {
                                    stringResource(R.string.commands_template_hint)
                                } else {
                                    validation.error.orEmpty()
                                },
                            )
                        },
                        isError = !validation.ok && (name.isNotBlank() || template.isNotBlank()),
                        modifier = Modifier.fillMaxWidth().height(180.dp).widthIn(min = 240.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = validation.ok,
                    onClick = {
                        val next = list.toMutableList()
                        if (target.index < 0) next += candidate else next[target.index] = candidate
                        editing = null
                        persist(next)
                    },
                ) {
                    Text(stringResource(R.string.sessions_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { editing = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

/** index = -1 means a new command. */
private data class EditTarget(val index: Int, val command: SlashCommand)
