package app.pocketkoan.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pocketkoan.R
import app.pocketkoan.ui.Dates

/**
 * Everything about the current chat in one sheet: who it is, how much of the
 * context window it takes, which model and effort level answer next, and the
 * actions that change it. Tapping the title renames, the way messengers do it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatInfoSheet(
    title: String,
    projectName: String,
    createdAt: Long,
    messageCount: Int,
    /** What the provider reported for the whole chat; null when it reports nothing. */
    totalPromptTokens: Int?,
    totalCompletionTokens: Int?,
    estimatedTokens: Long,
    contextTokens: Long?,
    /** Budget the history may use before the oldest turns are dropped during a send. */
    historyLimitTokens: Long = 0L,
    /** Oldest turns the send budget would drop right now; 0 when everything fits. */
    droppedTurns: Int = 0,
    droppedTokens: Long = 0,
    /** Average output speed across this chat's answers, e.g. "38 tok/s"; null if unknown. */
    averageRate: String? = null,
    modelName: String?,
    effort: String?,
    effortOptions: List<String>,
    pinned: Boolean,
    /** The project has an AGENTS.md snapshot loaded for this chat. */
    rulesActive: Boolean = false,
    /** Opens the project-rules editor; the model can read AGENTS.md but never write it. */
    onEditRules: (() -> Unit)? = null,
    /** Opens the slash-commands editor (personal presets of this project). */
    onOpenCommands: (() -> Unit)? = null,
    memoryOn: Boolean,
    memoryGlobalOn: Boolean,
    memorySize: Int?,
    /** The switch is on but the project has no MEMORY.md yet. */
    memoryMissing: Boolean,
    onToggleMemory: (Boolean) -> Unit,
    onOpenMemory: () -> Unit,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onPickModel: () -> Unit,
    onSelectEffort: (String?) -> Unit,
    onTogglePin: () -> Unit,
    onExport: () -> Unit,
    onOpenFiles: () -> Unit,
    onDelete: () -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // SettingsStore is not Compose state, so a switch bound straight to it never redraws.
    var memoryOnState by remember(memoryOn) { mutableStateOf(memoryOn) }
    val share = ContextBudget.usedShare(
        usedTokens = estimatedTokens,
        contextTokens = contextTokens,
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // Scrolls: at 200 % font scale the effort chips and token rows pushed
                // the dates and message count off the bottom of the sheet.
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        onRename()
                        onDismiss()
                    }
                    .padding(vertical = 4.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (projectName.isBlank() || projectName == title) {
                        Dates.short(createdAt)
                    } else {
                        "$projectName · ${Dates.short(createdAt)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(
                    onClick = { onEditRules?.invoke() },
                    enabled = onEditRules != null,
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
                ) {
                    // The rules badge left the crowded selector row; the info sheet is
                    // where the user checks and edits what shapes this chat.
                    Text(
                        text = stringResource(
                            if (rulesActive) {
                                R.string.chat_info_rules_active
                            } else {
                                R.string.chat_info_rules_add
                            },
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (rulesActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                if (onOpenCommands != null) {
                    TextButton(
                        onClick = onOpenCommands,
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.commands_open),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                InfoAction(
                    modifier = Modifier.weight(1f),
                    label = stringResource(
                        if (pinned) R.string.sessions_unpin else R.string.sessions_pin,
                    ),
                    onClick = {
                        onTogglePin()
                        onDismiss()
                    },
                ) { tint ->
                    Icon(
                        painter = painterResource(R.drawable.ic_pin),
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(22.dp),
                    )
                }
                InfoAction(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.export_title),
                    onClick = {
                        onExport()
                        onDismiss()
                    },
                ) { tint ->
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(22.dp),
                    )
                }
                InfoAction(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.files_title),
                    onClick = {
                        onOpenFiles()
                        onDismiss()
                    },
                ) { tint ->
                    Icon(
                        painter = painterResource(R.drawable.ic_folder),
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(22.dp),
                    )
                }
                InfoAction(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.chat_info_delete),
                    tint = MaterialTheme.colorScheme.error,
                    onClick = {
                        onDelete()
                        onDismiss()
                    },
                ) { tint ->
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            ) {
                Column {
                    // Both are editable here: the chat itself keeps only the model chip.
                    InfoRow(
                        label = stringResource(R.string.chat_info_model),
                        value = modelName ?: stringResource(R.string.chat_info_none),
                        onClick = {
                            onPickModel()
                            onDismiss()
                        },
                    )
                    InfoDivider()
                    EffortRow(
                        current = effort,
                        options = effortOptions,
                        onSelect = onSelectEffort,
                    )
                    InfoDivider()
                    ContextRow(
                        used = estimatedTokens,
                        window = contextTokens,
                        share = share,
                        limitTokens = historyLimitTokens,
                        droppedTurns = droppedTurns,
                        droppedTokens = droppedTokens,
                    )
                    InfoDivider()
                    MemoryRow(
                        on = memoryOnState,
                        globalOn = memoryGlobalOn,
                        size = memorySize,
                        missing = memoryMissing,
                        onToggle = { on ->
                            memoryOnState = on
                            onToggleMemory(on)
                        },
                        onOpen = {
                            onOpenMemory()
                            onDismiss()
                        },
                    )
                    InfoDivider()
                    InfoRow(
                        label = stringResource(R.string.chat_info_messages),
                        value = messageCount.toString(),
                    )
                    if (totalPromptTokens != null && totalCompletionTokens != null &&
                        totalPromptTokens + totalCompletionTokens > 0
                    ) {
                        InfoDivider()
                        // Reported by the provider, not estimated: this is what the turn
                        // actually cost.
                        InfoRow(
                            label = stringResource(R.string.chat_info_tokens),
                            value = stringResource(
                                R.string.chat_info_tokens_value,
                                totalPromptTokens,
                                totalCompletionTokens,
                            ),
                        )
                    }
                    if (averageRate != null) {
                        InfoDivider()
                        InfoRow(
                            label = stringResource(R.string.chat_info_avg_speed),
                            value = averageRate,
                        )
                    }
                    InfoDivider()
                    InfoRow(
                        label = stringResource(R.string.chat_info_created),
                        value = Dates.short(createdAt),
                    )
                }
            }
        }
    }
}

/** Used tokens against the whole window, with a bar so the share reads at a glance. */
@Composable
private fun ContextRow(
    used: Long,
    window: Long?,
    share: Float,
    limitTokens: Long = 0L,
    droppedTurns: Int = 0,
    droppedTokens: Long = 0L,
) {
    val total = window ?: ContextBudget.DEFAULT_CONTEXT_TOKENS
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.chat_info_context),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(16.dp))
            Text(
                text = stringResource(
                    R.string.chat_info_context_value,
                    ContextBudget.formatTokens(used),
                    ContextBudget.formatTokens(total),
                ),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.End,
                maxLines = 1,
            )
            Text(
                text = "  " + ContextBudget.formatPercent(share),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(7.dp))
        LinearProgressIndicator(
            progress = { share },
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp)),
            // Same threshold as the header ring, so the two never disagree on "high".
            color = if (ContextBudget.isHigh(share)) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.primary
            },
            trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
            drawStopIndicator = {},
        )
        // What the send budget will do with this history, not just how full the window is.
        if (droppedTurns > 0) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(
                    R.string.chat_info_context_dropped,
                    droppedTurns,
                    ContextBudget.formatTokens(droppedTokens),
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (limitTokens > 0L) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(
                    R.string.chat_info_context_fits,
                    ContextBudget.formatTokens(limitTokens),
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Effort levels as chips inside the sheet. A popup menu anchored in a modal sheet
 * fights the sheet's own gesture handling, so the choices are laid out inline.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EffortRow(
    current: String?,
    options: List<String>,
    onSelect: (String?) -> Unit,
) {
    val levels = listOf(null) + options
    if (levels.size == 1) {
        // A model with a single fixed level has nothing to choose; say so in the same
        // left-label/right-value shape as the rows around it. If the catalog has not
        // loaded yet, show the stored level rather than a misleading "Default".
        InfoRow(
            label = stringResource(R.string.chat_info_effort),
            value = current ?: stringResource(R.string.chat_info_effort_default),
        )
        return
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        Text(
            text = stringResource(R.string.chat_info_effort),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            levels.forEach { level ->
                val active = level == current
                Text(
                    text = level ?: stringResource(R.string.chat_info_effort_default),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (active) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (active) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                        )
                        .clickable { onSelect(level) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/** One icon with a small label under it, evenly spread across the actions row. */
@Composable
private fun InfoAction(
    label: String,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit,
    icon: @Composable (Color) -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        icon(tint)
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Label on the left, value right aligned so the numbers form a readable column. */
@Composable
private fun InfoRow(
    label: String,
    value: String,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = value,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onClick != null) {
            Text(
                text = " ›",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Memory has one switch here, next to what it costs: the notes are sent to the model
 * provider with every request, and a chat that does not need them can opt out.
 */
@Composable
private fun MemoryRow(
    on: Boolean,
    globalOn: Boolean,
    size: Int?,
    /** True when the switch is on but there is no MEMORY.md to read. */
    missing: Boolean,
    onToggle: (Boolean) -> Unit,
    onOpen: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onOpen)
                .padding(vertical = 7.dp),
        ) {
            Text(
                text = stringResource(R.string.memory_title),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = when {
                    !globalOn -> stringResource(R.string.memory_chat_global_off)
                    on -> stringResource(R.string.memory_chat_on)
                    else -> stringResource(R.string.memory_chat_off)
                } + if (size != null && globalOn && on) {
                    " · " + stringResource(R.string.memory_size, size)
                } else {
                    ""
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Switch(
            checked = on && globalOn,
            enabled = globalOn,
            onCheckedChange = onToggle,
        )
    }
}
@Composable
private fun InfoDivider() {
    HorizontalDivider(
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
    )
}
