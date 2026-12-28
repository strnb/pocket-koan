package app.pocketkoan.ui.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pocketkoan.R
import app.pocketkoan.agent.InteractionMode
import app.pocketkoan.agent.QueuedTurn
import app.pocketkoan.data.db.MessageEntity
import app.pocketkoan.ui.MarkdownText
import java.io.File

@Composable
internal fun MessageBubble(
    message: MessageEntity,
    toolArgs: String?,
    /** Resolved once by the screen: a lookup per bubble was a query per message. */
    projectRoot: File?,
    onSaveFile: (File) -> Unit,
    onPreviewFile: (File, String) -> Unit,
    onCopy: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onRetry: (() -> Unit)? = null,
    /** Shares this message as plain text; null hides the action. */
    onShare: (() -> Unit)? = null,
) {
    val isUser = message.role == "user"
    val animations = app.pocketkoan.ui.LocalAnimationsEnabled.current
    var menuOpen by remember { mutableStateOf(false) }
    // A formula list is only offered for model answers that contain something; user
    // bubbles are plain text, so scanning them was wasted work on every keystroke.
    val hasFormulas = remember(message.content, isUser) {
        !isUser && extractFormulas(message.content).isNotEmpty()
    }
    var showFormulas by remember { mutableStateOf(false) }

    // New rows carry attachments as a list; old rows still have the notes inside `content`,
    // so the visible text goes through the parser and the notes are shown as chips.
    val stored = remember(message.attachmentsJson) {
        app.pocketkoan.files.StoredAttachments.decode(message.attachmentsJson)
    }
    val parsed = remember(message.content) {
        if (stored.isEmpty()) parseLegacyNotes(message.content) else ParsedContent(message.content, emptyList())
    }
    val visibleText = parsed.text
    val root = projectRoot
    var viewerIndex by remember { mutableStateOf<Int?>(null) }
    val imageFiles = remember(stored, root) {
        val base = root
        if (base == null) emptyList() else stored.filter { it.isImage }.map {
            java.io.File(base, it.path)
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Column(horizontalAlignment = if (isUser) Alignment.End else Alignment.Start) {
            if (isUser) {
                // A bubble on one side only: the answer reads as text, not as another card.
                Surface(
                    modifier = Modifier
                        .widthIn(max = 360.dp)
                        .then(if (animations) Modifier.animateContentSize() else Modifier)
                        .combinedClickable(
                            onClick = {},
                            onLongClick = { menuOpen = true },
                        ),
                    shape = RoundedCornerShape(18.dp, 18.dp, 6.dp, 18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    // A user's own words stay plain text: Markdown would collapse their
                    // line breaks and turn "$5 and $10" into a formula.
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                        if (visibleText.isNotBlank()) {
                            // Edited text crossfades into the new version. The first
                            // composition (opening a chat) is not an edit and does not animate.
                            if (animations) {
                                AnimatedContent(
                                    targetState = visibleText,
                                    transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
                                    label = "userMessageText",
                                ) { targetText ->
                                    UserMessageText(text = targetText, messageId = message.id, animations = true)
                                }
                            } else {
                                UserMessageText(text = visibleText, messageId = message.id, animations = false)
                            }
                        }
                        if (stored.isNotEmpty() && root != null) {
                            AttachmentRow(
                                attachments = stored,
                                projectRoot = root!!,
                                onOpen = { index -> viewerIndex = index },
                            )
                        }
                        // Messages from before 0.6 carry their attachments as text notes.
                        // The parser strips them from the visible text; without this the
                        // whole pre-update history looks as if it never had attachments.
                        if (stored.isEmpty() && parsed.notes.isNotEmpty()) {
                            LegacyAttachmentChips(parsed.notes)
                        }
                        MessageActionsMenu(
                            expanded = menuOpen,
                            onDismiss = { menuOpen = false },
                            onCopy = if (visibleText.isNotBlank()) onCopy else null,
                            onShare = onShare,
                            onEdit = onEdit,
                        )
                    }
                }
            } else {
                // Model answers are never collapsed: the whole derivation stays visible.
                // Only the user's own messages above may be shortened.
                Box {
                    // Long-press opens copy/share without adding another icon row.
                    MarkdownText(
                        markdown = visibleText,
                        modifier = Modifier
                            .widthIn(max = 360.dp)
                            .combinedClickable(
                                onClick = {},
                                onLongClick = { if (onShare != null) menuOpen = true },
                            ),
                        // No animateContentSize here: animating the answer's height made the
                        // text shake while a new answer appeared. Same cap as StreamingAnswer,
                        // so finishing a stream never changes the wrap width.
                    )
                    MessageActionsMenu(
                        expanded = menuOpen,
                        onDismiss = { menuOpen = false },
                        onCopy = if (visibleText.isNotBlank()) onCopy else null,
                        onShare = onShare,
                        onEdit = null,
                    )
                }
                AnswerMetaLine(message = message)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onCopy,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_copy),
                            contentDescription = stringResource(R.string.chat_copy),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (hasFormulas) {
                        val formulasLabel = stringResource(R.string.message_formulas)
                        TextButton(
                            onClick = { showFormulas = true },
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.semantics { contentDescription = formulasLabel },
                        ) {
                            Text("∑", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    if (onRetry != null) {
                        IconButton(
                            onClick = onRetry,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_refresh),
                                contentDescription = stringResource(R.string.chat_retry),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    viewerIndex?.let { index ->
        PhotoViewer(
            files = imageFiles,
            names = stored.filter { it.isImage }.map { it.name },
            initialIndex = index,
            onDismiss = { viewerIndex = null },
        )
    }

    if (showFormulas) {
        FormulaSheet(
            markdown = message.content,
            onDismiss = { showFormulas = false },
        )
    }
}

/**
 * One version of a user's plain-text bubble. Collapse state is remembered per text:
 * during the edit crossfade the old and the new text each keep their own expanded and
 * overflow flags, so a layout callback from the outgoing version cannot collapse the new one.
 */
/**
 * Long-press actions for one message. Copy and share are safe for any text; editing is
 * offered only where the caller allows it (the user's own bubbles).
 */
@Composable
private fun MessageActionsMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onCopy: (() -> Unit)?,
    onShare: (() -> Unit)?,
    onEdit: (() -> Unit)?,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (onCopy != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_copy)) },
                onClick = {
                    onDismiss()
                    onCopy()
                },
            )
        }
        if (onShare != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.common_share)) },
                onClick = {
                    onDismiss()
                    onShare()
                },
            )
        }
        if (onEdit != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_edit)) },
                onClick = {
                    onDismiss()
                    onEdit()
                },
            )
        }
    }
}

/**
 * Small muted line under a finished answer: duration, real tokens per second and time to
 * the first token. Hidden entirely when the run reported neither timing nor tokens.
 */
@Composable
private fun AnswerMetaLine(message: MessageEntity) {
    val metrics = remember(message.durationMs, message.generationMs, message.completionTokens) {
        MessageMeta.metrics(message.durationMs, message.generationMs, message.completionTokens)
    } ?: return
    val parts = ArrayList<String>(3)
    if (metrics.durationSeconds > 0L || metrics.rate.isNotEmpty()) {
        parts += formatDuration(metrics.durationSeconds)
    }
    if (metrics.rate.isNotEmpty()) parts += metrics.rate
    if (metrics.durationSeconds > 0L && message.completionTokens > 0) {
        parts += stringResource(R.string.message_meta_tokens, message.completionTokens)
    }
    if (parts.isEmpty()) return
    Text(
        text = parts.joinToString(" · "),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 2.dp, top = 2.dp),
    )
}

@Composable
private fun UserMessageText(text: String, messageId: String, animations: Boolean) {
    var expandedText by remember(messageId, text) { mutableStateOf(false) }
    var textOverflowed by remember(messageId, text) { mutableStateOf(false) }
    Column {
        // Only the user's messages can be shortened; model answers are always shown in
        // full. The decision is made after layout, not by counting "\n": a wrapped
        // paragraph fills the screen just like a list of short lines.
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            maxLines = if (expandedText) Int.MAX_VALUE else USER_COLLAPSE_LINES,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { layout ->
                val overflowed = if (expandedText) {
                    layout.lineCount > USER_COLLAPSE_LINES
                } else {
                    layout.hasVisualOverflow
                }
                if (textOverflowed != overflowed) textOverflowed = overflowed
            },
        )
        if (textOverflowed) {
            if (animations) {
                AnimatedContent(
                    targetState = expandedText,
                    transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) },
                    label = "userMessageToggle",
                ) { expanded ->
                    ExpandCollapseButton(expanded = expanded, onClick = { expandedText = !expandedText })
                }
            } else {
                ExpandCollapseButton(expanded = expandedText, onClick = { expandedText = !expandedText })
            }
        }
    }
}

@Composable
private fun ExpandCollapseButton(expanded: Boolean, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
        modifier = Modifier.padding(bottom = 2.dp),
    ) {
        Text(
            text = stringResource(if (expanded) R.string.chat_collapse else R.string.chat_expand),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

// User messages longer than this many visual lines start collapsed, showing the opening.
// Model answers are never collapsed.
private const val USER_COLLAPSE_LINES = 12

internal sealed interface FeedRow {
    data class Message(val message: MessageEntity, val toolArgs: String?) : FeedRow
    data class Tools(val calls: List<ToolCallRow>, val groupId: String) : FeedRow

    /** Marks the point where the user switched the answering model. */
    data class ModelNotice(val model: String) : FeedRow

    /**
     * A user message directly followed by another user message: the earlier run died
     * (for example the process was killed) and a queued turn was answered after it, so
     * the missing answer is no longer at the end of the list. Named after the unanswered
     * message; rendered as a quiet note under it.
     */
    data class Orphan(val messageId: String) : FeedRow
}

internal fun rowKey(row: FeedRow, index: Int): String = when (row) {
    is FeedRow.Message -> "m-${row.message.id}"
    // Keyed on the owning message, not on a tool-call id: providers reuse ids like
    // "call_1" across turns, and two groups then collide and crash the list.
    is FeedRow.Tools -> "g-${row.groupId}"
    // Switching models back and forth repeats a model name, so an index keeps keys unique.
    is FeedRow.ModelNotice -> "n-$index-${row.model}"
    is FeedRow.Orphan -> "orphan-${row.messageId}"
}

/**
 * One message from the Room history, reduced to what a card needs.
 */
internal fun MessageEntity.toToolCallRow(args: String?): ToolCallRow {
    val text = content
    val stopped = text.startsWith("ERROR: the previous run stopped")
    val failed = text.startsWith("ERROR") && !stopped
    return ToolCallRow(
        id = toolCallId ?: id,
        name = toolName.orEmpty(),
        args = args,
        output = text,
        status = when {
            stopped -> ToolStatus.STOPPED
            failed -> ToolStatus.FAILED
            else -> ToolStatus.DONE
        },
    )
}

/** The stored question has no answer: the turn died with the process. Offer a retry. */
@Composable
internal fun InterruptedRow(onRetry: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.chat_run_interrupted),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onRetry) {
            Text(stringResource(R.string.chat_retry))
        }
    }
}

/**
 * A stored question that is no longer the last row (a queued turn was answered after it)
 * and got no assistant or tool row of its own. Unlike [InterruptedRow] it offers no Retry:
 * retrying the stored history would regenerate the newest answer, not this old question.
 */
@Composable
internal fun OrphanedRow() {
    Text(
        text = stringResource(R.string.chat_run_interrupted),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp),
    )
}

/** The user pressed Stop before any text arrived: neutral wording, not a crash report. */
@Composable
internal fun StoppedRow(onRetry: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.chat_run_stopped),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onRetry) {
            Text(stringResource(R.string.chat_retry))
        }
    }
}

/** A quiet line where the answering model changed. */@Composable
internal fun ModelNoticeRow(model: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
        )
        Text(
            text = stringResource(R.string.chat_model_changed, model),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
        )
    }
}

/** The answer while it streams: same renderer and width as a stored answer, math as raw TeX. */
@Composable
internal fun StreamingAnswer(text: String) {
    // No local throttle: AgentRuns already batches emissions, and holding back text here
    // made the preview lag and jump when it caught up. MarkdownText keeps block identity.
    MarkdownText(
        markdown = text,
        // The same cap and fill as a stored answer, or the text visibly jumps narrower
        // when the stream ends and the real bubble appears.
        modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
        // Formulas show as raw TeX until the answer is complete, then swap in place.
        streaming = true,
    )
}

/**
 * Messages waiting for the current run to finish, each removable before it is sent.
 *
 * Every row keeps the mode it was queued under, because the user may flip Chat/Work after
 * pressing Send. Up to [MAX_QUEUED_VISIBLE] rows are shown so a long queue cannot squeeze
 * the conversation out of its own screen; the rest is one "+N more" line, and the user can
 * remove the shown ones to uncover the next.
 */
@Composable
internal fun QueuedRow(
    queued: List<QueuedTurn>,
    onRemove: (Int) -> Unit,
    animate: Boolean = true,
    /** Raises a waiting message one place; hidden when the scheduler order cannot change. */
    onMoveUp: ((Int) -> Unit)? = null,
    /** Seconds the oldest waiting message has waited; null hides the clock. */
    waitingSeconds: Long? = null,
) {
    if (!animate) {
        if (queued.isNotEmpty()) {
            QueuedContent(
                queued = queued,
                onRemove = onRemove,
                onMoveUp = onMoveUp,
                waitingSeconds = waitingSeconds,
                animate = false,
            )
        }
        return
    }
    // Keep the last non-empty list while the exit animation runs, so the rows shrink and
    // fade instead of collapsing to an empty column on the first frame.
    val lastShown = remember { mutableStateOf(queued) }
    if (queued.isNotEmpty()) lastShown.value = queued
    AnimatedVisibility(
        visible = queued.isNotEmpty(),
        enter = expandVertically(tween(180)) + fadeIn(tween(140)),
        exit = shrinkVertically(tween(140)) + fadeOut(tween(90)),
    ) {
        QueuedContent(queued = lastShown.value, onRemove = onRemove, onMoveUp = onMoveUp, waitingSeconds = waitingSeconds, animate = true)
    }
}

private const val MAX_QUEUED_VISIBLE = 2

@Composable
private fun QueuedContent(
    queued: List<QueuedTurn>,
    onRemove: (Int) -> Unit,
    animate: Boolean,
    onMoveUp: ((Int) -> Unit)? = null,
    waitingSeconds: Long? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .then(if (animate) Modifier.animateContentSize() else Modifier),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (queued.size > 1) {
                    stringResource(R.string.chat_queue_title_count, queued.size)
                } else {
                    stringResource(R.string.chat_queue_title)
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (waitingSeconds != null) {
                Text(
                    text = stringResource(R.string.chat_queue_waiting, formatDuration(waitingSeconds)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val shown = queued.take(MAX_QUEUED_VISIBLE)
        shown.forEachIndexed { index, turn ->
            key(turn.id) {
                QueuedChip(
                    turn = turn,
                    onRemove = onRemove,
                    onMoveUp = onMoveUp?.takeIf { index > 0 }?.let { { it(turn.id) } },
                )
            }
        }
        if (queued.size > shown.size) {
            Text(
                text = stringResource(R.string.queued_more, queued.size - shown.size),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}

@Composable
private fun QueuedChip(turn: QueuedTurn, onRemove: (Int) -> Unit, onMoveUp: (() -> Unit)? = null) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = queuedModeLabel(turn),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = turn.text.ifBlank { stringResource(R.string.chat_queue_attachment) },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (onMoveUp != null) {
                IconButton(
                    onClick = onMoveUp,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowUp,
                        contentDescription = stringResource(R.string.chat_queue_move_up),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            // Full 48 dp target: the 32 dp button was a tiny cross that was easy to miss
            // on a phone. The chip grows to the button's height, nothing else changes.
            IconButton(
                onClick = { onRemove(turn.id) },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.chat_queue_remove),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun queuedModeLabel(turn: QueuedTurn): String =
    if (turn.interaction == InteractionMode.CHAT) {
        stringResource(R.string.queued_mode_chat)
    } else {
        stringResource(R.string.queued_mode_work)
    }
