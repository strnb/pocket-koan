package app.pocketkoan.ui.screens

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import app.pocketkoan.AppContainer
import app.pocketkoan.api.WireToolCall
import app.pocketkoan.api.ApiJson
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import app.pocketkoan.ui.files.rememberSaveToPhone
import app.pocketkoan.ui.files.SaveOutcome
import app.pocketkoan.ui.chat.FILE_TOOLS
import app.pocketkoan.ui.chat.CreatedFileCard
import app.pocketkoan.ui.files.FilePreviewDialog
import app.pocketkoan.tools.PathGuard
import app.pocketkoan.files.FileActions
import app.pocketkoan.files.FileKinds
import androidx.compose.ui.platform.LocalContext
import app.pocketkoan.R
import app.pocketkoan.data.db.MessageEntity
import app.pocketkoan.ui.chat.ChatViewModel
import app.pocketkoan.ui.chat.ToolArgs
import app.pocketkoan.ui.chatFailureText
import app.pocketkoan.ui.MarkdownText
import app.pocketkoan.ui.rememberMarkwon
import app.pocketkoan.ui.viewModelFactoryFor
import io.noties.markwon.Markwon
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(
    container: AppContainer,
    sessionId: String,
    onBack: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenFiles: (String) -> Unit,
) {
    val vm: ChatViewModel = viewModel(
        factory = remember(sessionId) {
            viewModelFactoryFor<ChatViewModel> { ChatViewModel(container, sessionId) }
        },
    )
    val messages by vm.messages.collectAsState(initial = emptyList())
    val ui = vm.ui
    val markwon = rememberMarkwon()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val noViewerLabel = stringResource(R.string.files_no_viewer)
    val clipboard = LocalClipboardManager.current
    val copiedLabel = stringResource(R.string.chat_copied)
    var input by rememberSaveable { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var projectId by remember { mutableStateOf<String?>(null) }
    var copied by remember { mutableStateOf(false) }
    var saveOutcome by remember { mutableStateOf<SaveOutcome?>(null) }
    var preview by remember { mutableStateOf<Pair<File, String>?>(null) }
    val saveFile = rememberSaveToPhone(container) { saveOutcome = it }

    // The picker changes the model on another destination; ON_RESUME brings it back.
    val lifecycleOwner = LocalLifecycleOwner.current
    var model by remember { mutableStateOf(container.settings.model) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) model = container.settings.model
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(sessionId) {
        val session = container.sessions.get(sessionId)
        val project = session?.let { container.projects.get(it.projectId) }
        title = project?.name.orEmpty()
        projectId = project?.id
    }

    val visible = messages.filter { message ->
        when (message.role) {
            "user" -> true
            "assistant" -> message.content.isNotBlank()
            "tool" -> true
            else -> false
        }
    }
    // Tool arguments live in the assistant message that requested them, so the
    // history can still show the Python code after a restart.
    val toolArgs: Map<String, String> = remember(visible) {
        visible.asSequence()
            .filter { it.role == "assistant" && !it.toolCallsJson.isNullOrBlank() }
            .flatMap { message ->
                runCatching {
                    ApiJson.decodeFromString(
                        ListSerializer(WireToolCall.serializer()),
                        message.toolCallsJson.orEmpty(),
                    )
                }.getOrDefault(emptyList()).asSequence()
            }
            .associate { it.id to it.function.arguments }
    }
    // A live card is only for a tool that has no persisted row yet.
    val liveTools = ui.tools.filter { tool ->
        visible.none { it.role == "tool" && it.toolCallId == tool.id }
    }
    val total = visible.size +
        (if (ui.streaming.isNotEmpty()) 1 else 0) +
        liveTools.size +
        (if (ui.error != null) 1 else 0)

    LaunchedEffect(total, ui.streaming.length) {
        if (total == 0) return@LaunchedEffect
        // Follow new output only when the reader is already at the end: a token stream
        // must not yank someone who scrolled up to re-read an earlier derivation.
        val info = listState.layoutInfo
        val lastVisible = info.visibleItemsInfo.lastOrNull()
        val nearEnd = lastVisible == null || lastVisible.index >= info.totalItemsCount - 2
        if (nearEnd) listState.scrollToItem(total - 1)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.settings_back),
                )
            }
            Text(
                text = title.ifBlank { stringResource(R.string.app_name) },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (model.isNotBlank()) {
                TextButton(onClick = onOpenModels) {
                    Text(
                        text = model,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 132.dp),
                    )
                }
            }
            IconButton(
                onClick = { projectId?.let(onOpenFiles) },
                enabled = projectId != null,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_folder),
                    contentDescription = stringResource(R.string.chat_show_files),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (visible.isEmpty() && ui.streaming.isEmpty() && liveTools.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = stringResource(R.string.chat_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(20.dp))
                SuggestionChip(
                    text = stringResource(R.string.chat_suggestion_ode),
                ) { input = it }
                SuggestionChip(
                    text = stringResource(R.string.chat_suggestion_crypto),
                ) { input = it }
                SuggestionChip(
                    text = stringResource(R.string.chat_suggestion_docx),
                ) { input = it }
            }
        } else {
            Box(modifier = Modifier.weight(1f)) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(visible, key = { it.id }) { message ->
                        MessageBubble(
                            message = message,
                            markwon = markwon,
                            toolArgs = message.toolCallId?.let { toolArgs[it] },
                            projectId = projectId,
                            container = container,
                            onSaveFile = saveFile,
                            onPreviewFile = { file, path -> preview = file to path },
                            onCopy = {
                                clipboard.setText(AnnotatedString(message.content))
                                copied = true
                            },
                        )
                    }
                    if (ui.streaming.isNotEmpty()) {
                        item(key = "streaming") {
                            AssistantBubble(ui.streaming, markwon)
                        }
                    }
                    items(liveTools, key = { "tool-${it.id}" }) { tool ->
                        ToolCard(
                            tool = tool,
                            projectId = projectId,
                            container = container,
                            onSaveFile = saveFile,
                            onPreviewFile = { file, path -> preview = file to path },
                        )
                    }
                    ui.error?.let { error ->
                        item(key = "error") {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                ),
                            ) {
                                Column(Modifier.padding(12.dp)) {
                                    Text(
                                        text = stringResource(R.string.chat_error),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = chatFailureText(error),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                    if (!ui.running) {
                                        TextButton(
                                            onClick = vm::retry,
                                            contentPadding = PaddingValues(horizontal = 0.dp),
                                        ) {
                                            Text(stringResource(R.string.chat_retry))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                val atEnd by remember {
                    derivedStateOf {
                        val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()
                        last == null || last.index >= listState.layoutInfo.totalItemsCount - 1
                    }
                }
                if (!atEnd && total > 0) {
                    SmallFloatingActionButton(
                        onClick = { scope.launch { listState.scrollToItem(total - 1) } },
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 12.dp, bottom = 12.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.chat_jump_to_end),
                        )
                    }
                }
            }
        }

        if (copied) {
            LaunchedEffect(Unit) {
                delay(1_500)
                copied = false
            }
            Text(
                text = copiedLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        if (ui.running) {
            Text(
                text = stringResource(R.string.chat_thinking),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        Composer(
            value = input,
            onValueChange = { input = it },
            running = ui.running,
            canSend = input.isNotBlank(),
            onSend = {
                val text = input
                input = ""
                scope.launch { vm.send(text) }
            },
            onStop = vm::stop,
        )

        saveOutcome?.let { result ->
            val message = when (result) {
                is SaveOutcome.Saved -> if (result.fellBackToDownloads) {
                    stringResource(R.string.files_saved_fallback, result.location)
                } else {
                    stringResource(R.string.files_saved, result.name, result.location)
                }
                is SaveOutcome.Failed -> stringResource(R.string.files_save_failed, result.reason)
            }
            Text(
                text = message,
                style = MaterialTheme.typography.labelSmall,
                color = if (result is SaveOutcome.Failed) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
            )
        }
    }

    preview?.let { (file, path) ->
        FilePreviewDialog(
            file = file,
            displayPath = path,
            onDismiss = { preview = null },
            onOpen = {
                if (!FileActions.open(context, file)) {
                    Toast.makeText(context, noViewerLabel, Toast.LENGTH_LONG).show()
                }
            },
            onShare = { FileActions.share(context, file) },
            onSave = { saveFile(file) },
        )
    }
}

@Composable
private fun MessageBubble(
    message: MessageEntity,
    markwon: Markwon,
    toolArgs: String?,
    projectId: String?,
    container: AppContainer,
    onSaveFile: (File) -> Unit,
    onPreviewFile: (File, String) -> Unit,
    onCopy: () -> Unit,
) {
    if (message.role == "tool") {
        ToolHistoryCard(message, toolArgs, projectId, container, onSaveFile, onPreviewFile)
        return
    }
    val isUser = message.role == "user"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Column(horizontalAlignment = if (isUser) Alignment.End else Alignment.Start) {
            Surface(
                modifier = Modifier.widthIn(max = 340.dp),
                shape = RoundedCornerShape(14.dp),
                color = if (isUser) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    MaterialTheme.colorScheme.surface
                },
            ) {
                MarkdownText(
                    markdown = message.content,
                    markwon = markwon,
                    modifier = Modifier.padding(12.dp),
                )
            }
            if (!isUser) {
                TextButton(
                    onClick = onCopy,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                    Text(
                        text = stringResource(R.string.chat_copy),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * Renders the Open / Share / Save row for a file the tool just wrote. Hidden when the
 * path cannot be resolved inside the project.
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
    val root = remember(projectId) { container.projectDirById(projectId) }

    val file = remember(root, relative) {
        runCatching { PathGuard.resolve(root, relative) }.getOrNull()
    } ?: return
    if (!file.isFile) return

    Spacer(Modifier.height(8.dp))
    val noViewer = stringResource(R.string.files_no_viewer)
    CreatedFileCard(
        file = file,
        displayPath = relative,
        onPreview = { onPreviewFile(file, relative) },
        onOpen = {
            if (!FileActions.open(context, file)) {
                Toast.makeText(context, noViewer, Toast.LENGTH_LONG).show()
            }
        },
        onShare = { FileActions.share(context, file) },
        onSave = { onSaveFile(file) },
    )
}

@Composable
private fun ToolHistoryCard(
    message: MessageEntity,
    args: String?,
    projectId: String?,
    container: AppContainer,
    onSaveFile: (File) -> Unit,
    onPreviewFile: (File, String) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(12.dp)) {
            val stopped = message.content.startsWith("ERROR: the previous run stopped")
            val failed = message.content.startsWith("ERROR") && !stopped
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = message.toolName.orEmpty(),
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    text = stringResource(
                        when {
                            stopped -> R.string.tool_stopped
                            failed -> R.string.tool_failed
                            else -> R.string.tool_done
                        },
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        stopped -> MaterialTheme.colorScheme.onSurfaceVariant
                        failed -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.primary
                    },
                )
            }
            if (!args.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                CodeBlock(code = ToolArgs.display(message.toolName.orEmpty(), args), running = false)
            }
            if (message.content.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = message.content.take(600),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!failed && message.toolName in FILE_TOOLS) {
                ToolFileCard(
                    toolName = message.toolName.orEmpty(),
                    args = args,
                    projectId = projectId,
                    container = container,
                    onSaveFile = onSaveFile,
                    onPreviewFile = onPreviewFile,
                )
            }
        }
    }
}

@Composable
private fun AssistantBubble(text: String, markwon: Markwon) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        Surface(
            modifier = Modifier.widthIn(max = 340.dp),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            MarkdownText(
                markdown = text,
                markwon = markwon,
                modifier = Modifier.padding(12.dp),
            )
        }
    }
}

@Composable
private fun SuggestionChip(text: String, onClick: (String) -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable { onClick(text) },
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun CodeBlock(code: String, running: Boolean) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    ) {
        Text(
            text = code,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface,
            // While the tool runs, show the whole call; afterwards keep it short.
            maxLines = if (running) 14 else 8,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ToolCard(
    tool: ChatViewModel.ToolUi,
    projectId: String?,
    container: AppContainer,
    onSaveFile: (File) -> Unit,
    onPreviewFile: (File, String) -> Unit,
) {
    val status = when (tool.status) {
        ChatViewModel.ToolStatus.RUNNING -> stringResource(R.string.tool_running)
        ChatViewModel.ToolStatus.DONE -> stringResource(R.string.tool_done)
        ChatViewModel.ToolStatus.FAILED -> stringResource(R.string.tool_failed)
    }
    val statusColor = when (tool.status) {
        ChatViewModel.ToolStatus.RUNNING -> MaterialTheme.colorScheme.onSurfaceVariant
        ChatViewModel.ToolStatus.DONE -> MaterialTheme.colorScheme.primary
        ChatViewModel.ToolStatus.FAILED -> MaterialTheme.colorScheme.error
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = tool.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    text = status,
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                )
            }
            if (tool.arguments.isNotBlank() && tool.arguments != "{}") {
                Spacer(Modifier.height(6.dp))
                CodeBlock(
                    code = ToolArgs.display(tool.name, tool.arguments),
                    running = tool.status == ChatViewModel.ToolStatus.RUNNING,
                )
            }
            if (tool.output.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = tool.output.take(600),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (tool.status == ChatViewModel.ToolStatus.DONE && tool.name in FILE_TOOLS) {
                ToolFileCard(
                    toolName = tool.name,
                    args = tool.arguments,
                    projectId = projectId,
                    container = container,
                    onSaveFile = onSaveFile,
                    onPreviewFile = onPreviewFile,
                )
            }
        }
    }
}

@Composable
private fun Composer(
    value: String,
    onValueChange: (String) -> Unit,
    running: Boolean,
    canSend: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f),
            placeholder = { Text(stringResource(R.string.chat_input_hint)) },
            maxLines = 6,
        )
        Spacer(Modifier.padding(horizontal = 4.dp))
        if (running) {
            OutlinedButton(onClick = onStop) {
                Text(stringResource(R.string.chat_stop))
            }
        } else {
            Button(onClick = onSend, enabled = canSend) {
                Text(stringResource(R.string.chat_send))
            }
        }
    }
}
