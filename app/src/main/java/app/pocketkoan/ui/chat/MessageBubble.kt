package app.pocketkoan.ui.chat

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import app.pocketkoan.data.db.MessageEntity
import app.pocketkoan.ui.MarkdownText
import io.noties.markwon.Markwon
import java.io.File

@Composable
internal fun MessageBubble(
    message: MessageEntity,
    markwon: Markwon,
    toolArgs: String?,
    /** Resolved once by the screen: a lookup per bubble was a query per message. */
    projectRoot: File?,
    onSaveFile: (File) -> Unit,
    onPreviewFile: (File, String) -> Unit,
    onCopy: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onRetry: (() -> Unit)? = null,
) {
    val isUser = message.role == "user"
    // A formula list is only offered when there is something in it.
    val hasFormulas = remember(message.content) { extractFormulas(message.content).isNotEmpty() }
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
                        .animateContentSize()
                        .combinedClickable(
                            onClick = {},
                            onLongClick = { onEdit?.invoke() },
                        ),
                    shape = RoundedCornerShape(18.dp, 18.dp, 6.dp, 18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    // A user's own words stay plain text: Markdown would collapse their
                    // line breaks and turn "$5 and $10" into a formula.
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                        if (visibleText.isNotBlank()) {
                            Text(
                                text = visibleText,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            )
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
                    }
                }
            } else {
                // A long derivation is worth collapsing: 40 lines push the rest of the
                // conversation off the screen.
                val collapsible = message.content.lines().size > COLLAPSE_THRESHOLD
                var expandedAnswer by remember(message.id) { mutableStateOf(false) }
                MarkdownText(
                    markdown = if (collapsible && !expandedAnswer) {
                        visibleText.lines().take(COLLAPSE_PREVIEW).joinToString("\n")
                    } else {
                        visibleText
                    },
                    markwon = markwon,
                    modifier = Modifier
                        .widthIn(max = 360.dp)
                        .animateContentSize(),
                )
                if (collapsible) {
                    TextButton(
                        onClick = { expandedAnswer = !expandedAnswer },
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                    ) {
                        Text(
                            stringResource(
                                if (expandedAnswer) R.string.chat_collapse else R.string.chat_expand,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onCopy,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_copy),
                            contentDescription = stringResource(R.string.chat_copy),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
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
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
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
            markwon = markwon,
            onDismiss = { showFormulas = false },
        )
    }
}

// Answers longer than this many lines start collapsed, showing only the opening.
private const val COLLAPSE_THRESHOLD = 24
private const val COLLAPSE_PREVIEW = 12

internal sealed interface FeedRow {
    data class Message(val message: MessageEntity, val toolArgs: String?) : FeedRow
    data class Tools(val calls: List<ToolCallRow>, val groupId: String) : FeedRow

    /** Marks the point where the user switched the answering model. */
    data class ModelNotice(val model: String) : FeedRow
}

internal fun rowKey(row: FeedRow, index: Int): String = when (row) {
    is FeedRow.Message -> "m-${row.message.id}"
    // Keyed on the owning message, not on a tool-call id: providers reuse ids like
    // "call_1" across turns, and two groups then collide and crash the list.
    is FeedRow.Tools -> "g-${row.groupId}"
    // Switching models back and forth repeats a model name, so an index keeps keys unique.
    is FeedRow.ModelNotice -> "n-$index-${row.model}"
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

/** The answer while it streams: plain text, no card, no size animation. */
@Composable
internal fun StreamingAnswer(text: String, markwon: io.noties.markwon.Markwon) {
    // Re-parsing Markdown on every token is what made formulas flicker. The text is
    // throttled to a few frames per second; the final text replaces it on completion.
    var shown by remember { mutableStateOf(text) }
    LaunchedEffect(text) {
        if (text.length - shown.length > 24 || !text.startsWith(shown)) {
            shown = text
        }
    }
    MarkdownText(
        markdown = shown,
        markwon = markwon,
        // The same cap as a stored answer, or the text visibly jumps narrower when the
        // stream ends and the real bubble appears.
        modifier = Modifier.widthIn(max = 360.dp),
        // Formulas render once the answer is complete; parsing them on every token is what
        // made the block jump.
        streaming = true,
    )
}

/** Messages waiting for the current run to finish, each removable before it is sent. */
@Composable
internal fun QueuedRow(
    queued: List<app.pocketkoan.agent.QueuedTurn>,
    onRemove: (Int) -> Unit,
) {
    if (queued.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Text(
            text = stringResource(R.string.chat_queue_title),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        queued.forEach { turn ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(start = 10.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = turn.text.ifBlank { stringResource(R.string.chat_queue_attachment) },
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                IconButton(
                    onClick = { onRemove(turn.id) },
                    modifier = Modifier.size(28.dp),
                ) {
                    Text(
                        text = "✕",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
