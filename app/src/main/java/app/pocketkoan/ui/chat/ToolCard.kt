package app.pocketkoan.ui.chat

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pocketkoan.AppContainer
import app.pocketkoan.R
import app.pocketkoan.files.Backups
import app.pocketkoan.files.ChangeTarget
import app.pocketkoan.files.FileActions
import app.pocketkoan.files.FileKinds
import app.pocketkoan.tools.PathGuard
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ToolRunCard(
    calls: List<ToolCallRow>,
    projectId: String?,
    projectRoot: File?,
    container: AppContainer,
    onSaveFile: (File) -> Unit,
    onPreviewFile: (File, String) -> Unit,
) {
    if (calls.isEmpty()) return
    // Keyed on the first call, not the whole list: a tool joining the group mid-run must
    // not snap an open card shut.
    var expanded by remember(calls.first().id) { mutableStateOf(false) }
    val animations = app.pocketkoan.ui.LocalAnimationsEnabled.current
    val chevron by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (animations) tween(180) else snap(),
        label = "chevron",
    )
    val overall = overallStatus(calls)
    val statusTint by animateColorAsState(
        targetValue = statusColor(overall),
        animationSpec = if (animations) tween(180) else snap(),
        label = "toolStatus",
    )

    // One filesystem pass for the whole group instead of one per card: resolving a path
    // canonicalises it, and a turn can hold a dozen tool calls.
    var changeTargets by remember(calls.first().id) {
        mutableStateOf<Map<String, String>>(emptyMap())
    }
    var snapshotted by remember(calls.first().id) { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(calls.map { it.id }, projectRoot) {
        val root = projectRoot ?: return@LaunchedEffect
        changeTargets = withContext(Dispatchers.IO) {
            calls.associate { call ->
                call.id to (
                    ChangeTarget.relative(
                        toolName = call.name,
                        argsJson = call.args,
                        resolve = { PathGuard.resolve(root, it) },
                        base = root,
                    ) ?: ""
                    )
            }
        }
        snapshotted = withContext(Dispatchers.IO) { Backups.snapshottedPaths(root) }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (animations) Modifier.animateContentSize() else Modifier),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column {
            Row(
                // The whole header area is the target, not just the 21 dp text line:
                // the card's padding is clickable too.
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (calls.size == 1) {
                    Text(
                        text = calls.first().name,
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        // Weighted and ellipsized: at 200 % font scale the name and the
                        // status together were wider than the card and pushed the
                        // status off the right edge.
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(8.dp))
                } else {
                    Text(
                        text = stringResource(R.string.tools_steps, calls.size),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = if (calls.size == 1) {
                        firstLine(ToolArgs.display(calls.first().name, calls.first().args.orEmpty()))
                    } else {
                        summarize(calls)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (overall == ToolStatus.RUNNING) {
                    // A static "Running" label looked like a frozen card; a spinner shows
                    // that something is actually happening. With animations off the label
                    // alone reports the state; an endless spinner would be motion anyway.
                    if (animations) {
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.5.dp,
                            color = statusTint,
                        )
                        Spacer(Modifier.width(5.dp))
                    }
                }
                Text(
                    text = statusLabel(overall),
                    style = MaterialTheme.typography.labelSmall,
                    color = statusTint,
                    maxLines = 1,
                    softWrap = false,
                )
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(chevron),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = if (animations) fadeIn() + expandVertically() else EnterTransition.None,
                exit = if (animations) fadeOut() + shrinkVertically() else ExitTransition.None,
            ) {
                Column(Modifier.padding(horizontal = 12.dp).padding(bottom = 10.dp)) {
                    calls.forEachIndexed { index, call ->
                        if (index > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 8.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                            )
                        }
                        // For a single call the header already names the tool and its
                        // argument; repeating them inside looked like a duplicated line.
                        if (calls.size > 1) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = call.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontFamily = FontFamily.Monospace,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = statusLabel(call.status),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = statusColor(call.status),
                                )
                            }
                        }
                        // A finished write can be compared with its snapshot and undone;
                        // the snapshot is taken by the tool, before it touches the file.
                        val target = changeTargets[call.id]?.takeIf { it.isNotBlank() }
                        if (call.status == ToolStatus.DONE && target != null) {
                            FileChangeActions(
                                relativePath = target,
                                root = projectRoot!!,
                                canUndo = target in snapshotted,
                                modifier = Modifier.padding(top = 2.dp),
                                movesSource = call.name == "move_file",
                            )
                        }
                        val details = buildToolDetails(call)
                        if (details.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    // A long build log used to push the chat off screen:
                                    // cap the detail box and let it scroll inside.
                                    .heightIn(max = 240.dp),
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            ) {
                                Text(
                                    text = details,
                                    modifier = Modifier
                                        .verticalScroll(rememberScrollState())
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                        }
                    }
                }
            }

            // Files a tool wrote stay visible; the user needs them without expanding code.
            calls.filter { it.name in FILE_TOOLS && it.status == ToolStatus.DONE }
                .forEach { call ->
                    ToolFileCard(
                        toolName = call.name,
                        args = call.args,
                        projectId = projectId,
                        container = container,
                        onSaveFile = onSaveFile,
                        onPreviewFile = onPreviewFile,
                    )
                }

            // One number for the whole group: how many files the agent touched. The per-call
            // buttons above show the detail; this is the summary for a long turn.
            val changed = calls.count { it.name in ChangeTarget.TOOLS && it.status == ToolStatus.DONE }
            if (changed > 0) {
                Text(
                    text = stringResource(R.string.files_changed, changed),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 8.dp),
                )
            }
        }
    }
}

internal data class ToolCallRow(
    val id: String,
    val name: String,
    val args: String?,
    val output: String?,
    val status: ToolStatus,
)

private fun firstLine(text: String): String =
    text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()

/** "run_python ×3, write_file" for the collapsed header. */
private fun summarize(calls: List<ToolCallRow>): String =
    ToolGrouping.summarize(calls.map { ToolItem(it.id, it.name, it.status) })

private fun overallStatus(calls: List<ToolCallRow>): ToolStatus =
    ToolGrouping.overallStatus(calls.map { ToolItem(it.id, it.name, it.status) })

@Composable
private fun statusLabel(status: ToolStatus): String = stringResource(
    when (status) {
        ToolStatus.RUNNING -> R.string.tool_running
        ToolStatus.DONE -> R.string.tool_done
        ToolStatus.FAILED -> R.string.tool_failed
        ToolStatus.STOPPED -> R.string.tool_stopped
    },
)

@Composable
private fun statusColor(status: ToolStatus): Color = when (status) {
    ToolStatus.RUNNING -> MaterialTheme.colorScheme.onSurfaceVariant
    ToolStatus.DONE -> MaterialTheme.colorScheme.primary
    ToolStatus.FAILED -> MaterialTheme.colorScheme.error
    ToolStatus.STOPPED -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun buildToolDetails(call: ToolCallRow): String = buildString {
    if (!call.args.isNullOrBlank() && call.args != "{}") {
        append(ToolArgs.display(call.name, call.args))
    }
    val output = call.output.orEmpty()
    if (output.isNotBlank()) {
        if (isNotEmpty()) append("\n\n")
        append(output.take(1_500))
    }
}

/**
 * Renders the Open / Share / Save card for a file the tool wrote. The card is always
 * visible once the tool finishes, so the result can be checked without leaving the chat.
 */
@Composable
private fun ToolFileCard(
    toolName: String,
    args: String?,
    projectId: String?,
    container: AppContainer,
    onSaveFile: (File) -> Unit,
    onPreviewFile: (File, String) -> Unit,
) {
    val context = LocalContext.current
    if (projectId == null || args.isNullOrBlank()) return
    if (toolName !in FILE_TOOLS) return
    val relative = ToolArgs.path(args) ?: return
    // A paragraph written to a scratch .json does not deserve a card; a deliverable does.
    if (!FileKinds.isDeliverable(relative)) return
    // The folder comes from the database, so it is loaded once and remembered.
    var root by remember(projectId) { mutableStateOf<java.io.File?>(null) }
    LaunchedEffect(projectId) { root = container.projectDirById(projectId) }

    val file = remember(root, relative) {
        val base = root ?: return@remember null
        runCatching { PathGuard.resolve(base, relative) }.getOrNull()
    } ?: return
    if (!file.isFile) return

    Spacer(Modifier.height(8.dp))
    val noViewer = stringResource(R.string.files_no_viewer)
    CreatedFileCard(
        file = file,
        displayPath = relative,
                onOpen = {
            if (!FileActions.open(context, file)) {
                Toast.makeText(context, noViewer, Toast.LENGTH_LONG).show()
            }
        },
        onShare = { FileActions.share(context, file) },
        onSave = { onSaveFile(file) },
    )
}
