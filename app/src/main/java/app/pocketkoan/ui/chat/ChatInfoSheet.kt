package app.pocketkoan.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
    estimatedTokens: Long,
    contextTokens: Long?,
    modelName: String?,
    effort: String?,
    effortOptions: List<String>,
    pinned: Boolean,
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
                .padding(horizontal = 16.dp)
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
                    text = "$projectName · ${Dates.short(createdAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
                    )
                    InfoDivider()
                    InfoRow(
                        label = stringResource(R.string.chat_info_messages),
                        value = messageCount.toString(),
                    )
                    InfoDivider()
                    InfoRow(
                        label = stringResource(R.string.chat_info_created),
                        value = Dates.short(createdAt),
                    )
                    InfoDivider()
                    InfoRow(
                        label = stringResource(R.string.chat_info_media),
                        value = stringResource(R.string.files_title),
                    )
                }
            }
        }
    }
}

/** Used tokens against the whole window, with a bar so the share reads at a glance. */
@Composable
private fun ContextRow(used: Long, window: Long?, share: Float) {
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
            color = if (share > 0.85f) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.primary
            },
            trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
            drawStopIndicator = {},
        )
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
        if (levels.size == 1) {
            // A model with a single fixed level has nothing to choose; say so plainly.
            Text(
                text = stringResource(R.string.chat_info_effort_default),
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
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

@Composable
private fun InfoDivider() {
    HorizontalDivider(
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
    )
}
