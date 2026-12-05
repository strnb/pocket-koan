package app.pocketkoan.ui.screens

import android.widget.Toast
import androidx.core.content.ContextCompat
import android.os.Build
import android.content.pm.PackageManager
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import app.pocketkoan.AppContainer
import app.pocketkoan.R
import app.pocketkoan.agent.RunFailure
import app.pocketkoan.agent.ToolRun
import app.pocketkoan.api.ApiJson
import app.pocketkoan.api.WireToolCall
import app.pocketkoan.data.db.MessageEntity
import app.pocketkoan.files.Attachment
import app.pocketkoan.files.AttachmentStore
import app.pocketkoan.files.FileActions
import app.pocketkoan.files.FileKinds
import app.pocketkoan.files.ProjectFiles
import app.pocketkoan.tools.PathGuard
import app.pocketkoan.ui.MarkdownText
import app.pocketkoan.ui.chat.ChatViewModel
import app.pocketkoan.ui.chat.CreatedFileCard
import app.pocketkoan.ui.chat.FILE_TOOLS
import app.pocketkoan.ui.chat.ToolArgs
import app.pocketkoan.ui.chat.ToolGrouping
import app.pocketkoan.ui.chat.ToolItem
import app.pocketkoan.ui.chat.ToolStatus
import app.pocketkoan.ui.chat.WorkingRow
import app.pocketkoan.ui.chatFailureText
import app.pocketkoan.ui.components.ChatDrawerSheet
import app.pocketkoan.ui.components.DrawerSession
import app.pocketkoan.ui.components.HeaderIcon
import app.pocketkoan.ui.components.ScreenHeader
import app.pocketkoan.ui.files.FilePreviewDialog
import app.pocketkoan.ui.files.SaveOutcome
import app.pocketkoan.ui.files.rememberSaveToPhone
import app.pocketkoan.ui.photos.PhotoPickerScreen
import app.pocketkoan.ui.photos.PhotoPickerScreen
import app.pocketkoan.ui.photos.PhotoPickerScreen
import app.pocketkoan.ui.rememberMarkwon
import app.pocketkoan.ui.viewModelFactoryFor
import io.noties.markwon.Markwon
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer

@Composable
fun ChatScreen(
    container: AppContainer,
    sessionId: String,
    onBack: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenFiles: (String) -> Unit,
    onOpenChat: (String) -> Unit = {},
    onOpenSettings: () -> Unit = {},
) {
    val vm: ChatViewModel = viewModel(
        factory = remember(sessionId) {
            viewModelFactoryFor<ChatViewModel> { ChatViewModel(container, sessionId) }
        },
    )
    val messages by vm.messages.collectAsState(initial = emptyList())
    val run by vm.run.collectAsState()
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
    var projectName by remember { mutableStateOf("") }
    val drawerState = androidx.compose.material3.rememberDrawerState(
        androidx.compose.material3.DrawerValue.Closed,
    )
    var copied by remember { mutableStateOf(false) }
    var saveOutcome by remember { mutableStateOf<SaveOutcome?>(null) }
    var preview by remember { mutableStateOf<Pair<File, String>?>(null) }
    var attachments by remember { mutableStateOf<List<Attachment>>(emptyList()) }
    var attachmentError by remember { mutableStateOf<String?>(null) }
    var showPhotoPicker by remember { mutableStateOf(false) }
    val saveFile = rememberSaveToPhone(container) { saveOutcome = it }

    // Asked the first time the user sends something: at that moment the reason is clear,
    // and the request does not cover the onboarding screen.
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    fun askForNotificationsOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (container.settings.notificationAsked) return
        container.settings.notificationAsked = true
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // The picker changes the model on another destination; ON_RESUME brings it back.
    val lifecycleOwner = LocalLifecycleOwner.current
    var model by remember { mutableStateOf(container.settings.model) }
    var effort by remember { mutableStateOf(container.settings.reasoningEffort(model)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                model = container.settings.model
                effort = container.settings.reasoningEffort(model)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        val currentProject = projectId ?: return@rememberLauncherForActivityResult
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val root = container.projectDirById(currentProject)
            val added = mutableListOf<Attachment>()
            var failure: String? = null
            for (uri in uris) {
                val name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
                val size = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
                    }.getOrNull() ?: -1L
                }
                if (size > AttachmentStore.MAX_BYTES) {
                    failure = context.getString(R.string.attachment_too_big, name)
                    continue
                }
                runCatching { container.attachments.import(uri, root) }
                    .onSuccess { added += it }
                    .onFailure { failure = context.getString(R.string.attachment_failed, name) }
            }
            attachments = attachments + added
            attachmentError = failure
        }
    }

    LaunchedEffect(sessionId) {
        val session = container.sessions.get(sessionId)
        val project = session?.let { container.projects.get(it.projectId) }
        title = project?.name.orEmpty()
        projectId = project?.id
        projectName = project?.name.orEmpty()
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
    // history can still show the Python code after a restart. Built from ALL messages:
    // an assistant turn that only calls a tool has no text and is hidden from the list,
    // but its arguments are exactly what the file card needs.
    val toolArgs: Map<String, String> = remember(messages) {
        messages.asSequence()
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
    val liveTools = run.tools.filter { tool ->
        visible.none { it.role == "tool" && it.toolCallId == tool.id }
    }
    // Consecutive tool calls become one card: a run with six run_python steps should read
    // as "6 steps · run_python ×5, write_file", not as six nearly identical rows.
    val feed: List<FeedRow> = remember(visible, liveTools) {
        val rows = mutableListOf<FeedRow>()
        val pending = mutableListOf<ToolCallRow>()

        fun flush() {
            if (pending.isNotEmpty()) {
                rows += FeedRow.Tools(pending.toList())
                pending.clear()
            }
        }

        visible.forEach { message ->
            if (message.role == "tool") {
                pending += message.toToolCallRow(message.toolCallId?.let { toolArgs[it] })
            } else {
                flush()
                rows += FeedRow.Message(
                    message = message,
                    toolArgs = message.toolCallId?.let { toolArgs[it] },
                )
            }
        }
        liveTools.forEach { tool ->
            pending += ToolCallRow(
                id = tool.id,
                name = tool.name,
                args = tool.arguments,
                output = tool.output,
                status = when (tool.status) {
                    ToolRun.ToolStatus.RUNNING -> ToolStatus.RUNNING
                    ToolRun.ToolStatus.DONE -> ToolStatus.DONE
                    ToolRun.ToolStatus.FAILED -> ToolStatus.FAILED
                },
            )
        }
        flush()
        rows
    }
    val total = feed.size +
        (if (run.streaming.isNotEmpty()) 1 else 0) +
        (if (run.error != null) 1 else 0)

    LaunchedEffect(total, run.streaming.length) {
        if (total == 0) return@LaunchedEffect
        // Follow new output only when the reader is already at the end: a token stream
        // must not yank someone who scrolled up to re-read an earlier derivation.
        val info = listState.layoutInfo
        val lastVisible = info.visibleItemsInfo.lastOrNull()
        val nearEnd = lastVisible == null || lastVisible.index >= info.totalItemsCount - 2
        if (nearEnd) listState.scrollToItem(total - 1)
    }

    val currentProjectId = projectId
    val drawerSessions = remember(currentProjectId) {
        if (currentProjectId.isNullOrBlank()) {
            kotlinx.coroutines.flow.flowOf(emptyList())
        } else {
            container.sessions.observeAll(currentProjectId)
        }
    }
    val sessions by drawerSessions.collectAsState(initial = emptyList())
    // Previews are fetched once per session list change, not per row.
    var previews by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(sessions.map { it.id to it.updatedAt }) {
        previews = container.sessions.previews(sessions.map { it.id })
    }

    androidx.compose.material3.ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            ChatDrawerSheet(
                projectName = projectName.ifBlank { title },
                sessions = sessions.map {
                    DrawerSession(
                        id = it.id,
                        title = it.title.ifBlank { "New chat" },
                        updatedAt = it.updatedAt,
                        preview = previews[it.id].orEmpty(),
                    )
                },
                currentSessionId = sessionId,
                onSelect = { id ->
                    scope.launch { drawerState.close() }
                    if (id != sessionId) onOpenChat(id)
                },
                onNewChat = {
                    scope.launch {
                        drawerState.close()
                        val currentProject = projectId ?: return@launch
                        val created = container.sessions.create(currentProject)
                        onOpenChat(created.id)
                    }
                },
                onOpenFiles = {
                    scope.launch { drawerState.close() }
                    projectId?.let(onOpenFiles)
                },
                onOpenSettings = {
                    scope.launch { drawerState.close() }
                    onOpenSettings()
                },
            )
        },
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding(),
    ) {
        ScreenHeader(
            title = title.ifBlank { stringResource(R.string.app_name) },
            onBack = onBack,
            onMenu = { scope.launch { drawerState.open() } },
            actions = {
                HeaderIcon(
                    resource = R.drawable.ic_folder,
                    description = stringResource(R.string.chat_show_files),
                    onClick = { projectId?.let(onOpenFiles) },
                    enabled = projectId != null,
                )
            },
        )

        if (visible.isEmpty() && run.streaming.isEmpty() && liveTools.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = stringResource(R.string.chat_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                SuggestionChip(text = stringResource(R.string.chat_suggestion_docx)) { input = it }
            }
        } else {
            Box(modifier = Modifier.weight(1f)) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(feed, key = { row -> rowKey(row) }) { row ->
                        Box(Modifier.animateItem()) {
                            when (row) {
                                is FeedRow.Message -> MessageBubble(
                                    message = row.message,
                                    markwon = markwon,
                                    toolArgs = row.toolArgs,
                                    projectId = projectId,
                                    container = container,
                                    onSaveFile = saveFile,
                                    onPreviewFile = { file, path -> preview = file to path },
                                    onCopy = {
                                        clipboard.setText(AnnotatedString(row.message.content))
                                        copied = true
                                    },
                                )
                                is FeedRow.Tools -> ToolRunCard(
                                    calls = row.calls,
                                    projectId = projectId,
                                    container = container,
                                    onSaveFile = saveFile,
                                    onPreviewFile = { file, path -> preview = file to path },
                                )
                            }
                        }
                    }
                    if (run.streaming.isNotEmpty()) {
                        item(key = "streaming") {
                            AssistantBubble(run.streaming, markwon)
                        }
                    }
                    run.error?.let { error ->
                        item(key = "error") {
                            ErrorCard(error = error, running = run.running, onRetry = vm::retry)
                        }
                    }
                }

                val atEnd by remember {
                    derivedStateOf {
                        val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()
                        last == null || last.index >= listState.layoutInfo.totalItemsCount - 1
                    }
                }
                val fabVisible by animateFloatAsState(
                    targetValue = if (!atEnd && total > 0) 1f else 0f,
                    label = "jumpFab",
                )
                if (fabVisible > 0.01f) {
                    SmallFloatingActionButton(
                        onClick = { scope.launch { listState.scrollToItem(total - 1) } },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 12.dp, bottom = 12.dp)
                            .scale(fabVisible)
                            .alpha(fabVisible),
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

        AnimatedVisibility(
            visible = copied,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            LaunchedEffect(copied) {
                if (copied) {
                    delay(1_500)
                    copied = false
                }
            }
            Text(
                text = copiedLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        AnimatedVisibility(visible = saveOutcome != null) {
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
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )
            }
        }

        AnimatedVisibility(visible = run.running, enter = fadeIn(), exit = fadeOut()) {
            WorkingRow(startedAt = run.startedAt)
        }

        SelectorsRow(
            model = model,
            effort = effort,
            efforts = container.cachedModels()
                ?.firstOrNull { it.id == model }
                ?.reasoningEfforts
                .orEmpty(),
            onOpenModels = onOpenModels,
            onEffortChange = { level ->
                container.settings.setReasoningEffort(model, level)
                effort = level
            },
        )

        AnimatedVisibility(
            visible = attachments.isNotEmpty() || attachmentError != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column {
                attachmentError?.let { error ->
                    Text(
                        text = error,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                AttachmentsRow(
                    attachments = attachments,
                    onRemove = { target -> attachments = attachments - target },
                )
            }
        }

        Composer(
            value = input,
            onValueChange = { input = it },
            running = run.running,
            canSend = input.isNotBlank() || attachments.isNotEmpty(),
            canAttach = projectId != null,
            onPickPhoto = { showPhotoPicker = true },
            onAttach = { filePicker.launch(arrayOf("*/*")) },
            onSend = {
                val text = input
                val files = attachments
                input = ""
                attachments = emptyList()
                askForNotificationsOnce()
                vm.send(text, files)
            },
            onStop = vm::stop,
        )
    }
    }

    if (showPhotoPicker) {
        Dialog(
            onDismissRequest = { showPhotoPicker = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
            ) {
                PhotoPickerScreen(
                    container = container,
                    onBack = { showPhotoPicker = false },
                    onPicked = { picked ->
                        showPhotoPicker = false
                        val currentProject = projectId
                        if (currentProject != null && picked.isNotEmpty()) {
                            scope.launch {
                                val root = container.projectDirById(currentProject)
                                val added = withContext(Dispatchers.IO) {
                                    picked.mapNotNull { photo ->
                                        runCatching {
                                            container.attachments.import(
                                                android.net.Uri.parse(photo.uri),
                                                root,
                                            )
                                        }.getOrNull()
                                    }
                                }
                                attachments = attachments + added
                            }
                        }
                    },
                )
            }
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

/** Attachment chips with a remove button, above the input field. */
@Composable
private fun AttachmentsRow(attachments: List<Attachment>, onRemove: (Attachment) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        attachments.forEach { attachment ->
            val removeLabel = stringResource(R.string.attachment_remove, attachment.name)
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Row(
                    modifier = Modifier.padding(start = 8.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.widthIn(min = 64.dp, max = 160.dp),
                    ) {
                        Text(
                            text = attachment.name,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = ProjectFiles.formatSize(attachment.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = removeLabel,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .size(18.dp)
                            .clip(CircleShape)
                            .clickable { onRemove(attachment) },
                    )
                }
            }
        }
    }
}

/** Model chip and reasoning effort chip, like the selector row in the desktop client. */
@Composable
private fun SelectorsRow(
    model: String,
    effort: String?,
    efforts: List<String>,
    onOpenModels: () -> Unit,
    onEffortChange: (String?) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .wrapContentWidth(Alignment.Start),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SelectorChip(
            text = model.ifBlank { stringResource(R.string.settings_no_model) },
            onClick = onOpenModels,
        )
        if (efforts.isNotEmpty()) {
            var menu by remember { mutableStateOf(false) }
            Box {
                SelectorChip(
                    text = effort ?: stringResource(R.string.effort_default),
                    onClick = { menu = true },
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.effort_default)) },
                        onClick = {
                            menu = false
                            onEffortChange(null)
                        },
                    )
                    efforts.forEach { level ->
                        DropdownMenuItem(
                            text = { Text(level) },
                            onClick = {
                                menu = false
                                onEffortChange(level)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectorChip(text: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, label = "chipScale")

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .scale(scale)
            .clip(RoundedCornerShape(8.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 170.dp),
            )
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun ErrorCard(error: RunFailure, running: Boolean, onRetry: () -> Unit) {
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
            if (!running) {
                TextButton(
                    onClick = onRetry,
                    contentPadding = PaddingValues(horizontal = 0.dp),
                ) {
                    Text(stringResource(R.string.chat_retry))
                }
            }
        }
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
    val isUser = message.role == "user"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Column(horizontalAlignment = if (isUser) Alignment.End else Alignment.Start) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 360.dp)
                    .animateContentSize(),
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
 * One message from the Room history, reduced to what a card needs.
 */
private fun MessageEntity.toToolCallRow(args: String?): ToolCallRow {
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

@Composable
private fun ToolRunCard(
    calls: List<ToolCallRow>,
    projectId: String?,
    container: AppContainer,
    onSaveFile: (File) -> Unit,
    onPreviewFile: (File, String) -> Unit,
) {
    if (calls.isEmpty()) return
    var expanded by remember(calls.map { it.id }) { mutableStateOf(false) }
    val chevron by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
    val overall = overallStatus(calls)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (calls.size == 1) {
                    Text(
                        text = calls.first().name,
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = FontFamily.Monospace,
                    )
                    Spacer(Modifier.width(8.dp))
                } else {
                    Text(
                        text = stringResource(R.string.tools_steps, calls.size),
                        style = MaterialTheme.typography.titleSmall,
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
                Text(
                    text = statusLabel(overall),
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor(overall),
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
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Column {
                    calls.forEachIndexed { index, call ->
                        if (index > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 8.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                            )
                        }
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
                        val details = buildToolDetails(call)
                        if (details.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            ) {
                                Text(
                                    text = details,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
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
        }
    }
}

private data class ToolCallRow(
    val id: String,
    val name: String,
    val args: String?,
    val output: String?,
    val status: ToolStatus,
)

private sealed interface FeedRow {
    data class Message(val message: MessageEntity, val toolArgs: String?) : FeedRow
    data class Tools(val calls: List<ToolCallRow>) : FeedRow
}

private fun rowKey(row: FeedRow): String = when (row) {
    is FeedRow.Message -> "m-${row.message.id}"
    is FeedRow.Tools -> "g-${row.calls.first().id}"
}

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
private fun AssistantBubble(text: String, markwon: Markwon) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        Surface(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .animateContentSize(),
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

/** The input row: a growing field with an attach icon and a round send button inside it. */
@Composable
private fun Composer(
    value: String,
    onValueChange: (String) -> Unit,
    running: Boolean,
    canSend: Boolean,
    canAttach: Boolean,
    onPickPhoto: () -> Unit,
    onAttach: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    var attachMenu by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .navigationBarsPadding(),
        placeholder = { Text(stringResource(R.string.chat_input_hint)) },
        maxLines = 6,
        shape = RoundedCornerShape(22.dp),
        leadingIcon = {
            if (canAttach) {
                Box {
                    IconButton(onClick = { attachMenu = true }, enabled = !running) {
                        Icon(
                            painter = painterResource(R.drawable.ic_attach),
                            contentDescription = stringResource(R.string.chat_attach),
                            tint = if (running) {
                                MaterialTheme.colorScheme.outline
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    DropdownMenu(
                        expanded = attachMenu,
                        onDismissRequest = { attachMenu = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.attach_menu_photo)) },
                            onClick = {
                                attachMenu = false
                                onPickPhoto()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.attach_menu_file)) },
                            onClick = {
                                attachMenu = false
                                onAttach()
                            },
                        )
                    }
                }
            }
        },
        trailingIcon = {
            if (running) {
                StopButton(onClick = onStop)
            } else {
                SendButton(enabled = canSend, onClick = onSend)
            }
        },
    )
}

@Composable
private fun SendButton(enabled: Boolean, onClick: () -> Unit) {
    val sendLabel = stringResource(R.string.chat_send)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) 0.9f else 1f, label = "sendScale")
    val color by androidx.compose.animation.animateColorAsState(
        targetValue = if (enabled) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        label = "sendColor",
    )

    Surface(
        shape = CircleShape,
        color = color,
        modifier = Modifier
            .padding(end = 4.dp)
            .size(40.dp)
            .scale(scale)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClickLabel = sendLabel,
                onClick = onClick,
            ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(R.drawable.ic_koan_mark),
                contentDescription = sendLabel,
                tint = if (enabled) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun StopButton(onClick: () -> Unit) {
    val stopLabel = stringResource(R.string.chat_stop)
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .padding(end = 4.dp)
            .size(40.dp)
            .clip(CircleShape)
            .clickable(onClickLabel = stopLabel, onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.onSurface),
            )
        }
    }
}
