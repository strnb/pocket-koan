package app.pocketkoan.ui.screens

import android.widget.Toast
import androidx.core.content.ContextCompat
import android.os.Build
import android.content.pm.PackageManager
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import app.pocketkoan.ui.chat.VoiceError
import app.pocketkoan.ui.chat.rememberVoiceInput
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.snapshotFlow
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
import app.pocketkoan.agent.AgentMode
import app.pocketkoan.agent.RunFailure
import app.pocketkoan.agent.ToolRun
import app.pocketkoan.api.ApiJson
import app.pocketkoan.api.WireToolCall
import app.pocketkoan.data.Memory
import app.pocketkoan.data.ProjectMemory
import app.pocketkoan.data.db.MessageEntity
import app.pocketkoan.files.Attachment
import app.pocketkoan.files.AttachmentStore
import app.pocketkoan.files.FileActions
import app.pocketkoan.files.FileKinds
import app.pocketkoan.files.ProjectFiles
import app.pocketkoan.tools.PathGuard
import app.pocketkoan.ui.MarkdownText
import app.pocketkoan.ui.chat.ChatInfoSheet
import app.pocketkoan.ui.chat.MemorySheet
import app.pocketkoan.ui.chat.SkillsSheet
import app.pocketkoan.ui.chat.ImageThumb
import app.pocketkoan.ui.chat.ChatViewModel
import app.pocketkoan.ui.chat.ContextBudget
import app.pocketkoan.ui.chat.CreatedFileCard
import app.pocketkoan.ui.chat.FILE_TOOLS
import app.pocketkoan.ui.chat.ToolArgs
import app.pocketkoan.ui.chat.ToolGrouping
import app.pocketkoan.ui.chat.ToolItem
import app.pocketkoan.ui.chat.ToolStatus
import app.pocketkoan.ui.chat.WorkingRow
import app.pocketkoan.ui.chatFailureText
import app.pocketkoan.ui.components.AttachmentMenu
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
    /** A search hit: scroll this message into view once the feed is laid out. */
    scrollToMessageId: String? = null,
) {
    val vm: ChatViewModel = viewModel(
        factory = remember(sessionId) {
            viewModelFactoryFor<ChatViewModel> { ChatViewModel(container, sessionId) }
        },
    )
    val messages by vm.messages.collectAsState(initial = emptyList())
    val run by vm.run.collectAsState()
    val queued by vm.queued.collectAsState()
    val markwon = rememberMarkwon()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val noViewerLabel = stringResource(R.string.files_no_viewer)
    val clipboard = LocalClipboardManager.current
    val copiedLabel = stringResource(R.string.chat_copied)
    var input by rememberSaveable { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var chatTitle by remember { mutableStateOf("") }
    var projectId by remember { mutableStateOf<String?>(null) }
    var projectName by remember { mutableStateOf("") }
    val drawerState = androidx.compose.material3.rememberDrawerState(
        androidx.compose.material3.DrawerValue.Closed,
    )
    var copied by remember { mutableStateOf(false) }
    var saveOutcome by remember { mutableStateOf<SaveOutcome?>(null) }
    var preview by remember { mutableStateOf<Pair<File, String>?>(null) }
    // Held by the ViewModel so a rotation does not drop staged files.
    val attachments = vm.attachments
    var attachmentError by remember { mutableStateOf<String?>(null) }
    var showInfo by remember { mutableStateOf(false) }
    var showPhotoPicker by remember { mutableStateOf(false) }
    var pinned by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }
    var showSkills by remember { mutableStateOf(false) }
    var showMemory by remember { mutableStateOf(false) }
    // Recomputed when the sheet closes or the chat changes, so the badge is honest.
    var memoryReload by remember { mutableStateOf(0) }
    var memoryRoot by remember(projectId) { mutableStateOf<File?>(null) }
    LaunchedEffect(projectId, memoryReload) {
        memoryRoot = projectId?.let { container.projectDirById(it) }
    }
    val memoryEnabled = container.settings.isMemoryOn(sessionId)
    // Loaded off the composition thread: reading a file during composition is a StrictMode
    // disk read on the main thread.
    var memoryState by remember { mutableStateOf<Memory>(Memory.Missing) }
    LaunchedEffect(memoryRoot, memoryEnabled, memoryReload) {
        memoryState = withContext(Dispatchers.IO) {
            val root = memoryRoot
            if (root == null) Memory.Missing else ProjectMemory.read(root, memoryEnabled)
        }
    }
    // Disk work belongs off the composition thread: reading every skill file here was a
    // StrictMode read on the first frame.
    var skills by remember { mutableStateOf<List<app.pocketkoan.data.Skill>>(emptyList()) }
    val uiScope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        skills = withContext(Dispatchers.IO) { container.skills.list() }
    }
    var editingId by remember { mutableStateOf<String?>(null) }
    var editingText by remember { mutableStateOf("") }
    // Only the newest answer offers "retry"; older ones would confuse the history.
    val lastAssistantId = messages.lastOrNull { it.role == "assistant" }?.id
    var cameraTarget by remember { mutableStateOf<app.pocketkoan.files.CameraTarget?>(null) }
    // The system camera can recreate the activity; the path survives, so the photo is not
    // dropped and the temp file is not leaked.
    var cameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    var mode by remember { mutableStateOf(container.settings.agentMode) }
    // Read once per chat: the rules file is a snapshot, not something that changes mid-run.
    var projectRules by remember(projectId) { mutableStateOf<String?>(null) }
    var ocrText by remember { mutableStateOf<String?>(null) }

    val cameraStore = remember { app.pocketkoan.files.CameraStore(context) }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { saved ->
        val target = cameraTarget ?: cameraPath?.let(cameraStore::restore)
        cameraTarget = null
        cameraPath = null
        val currentProject = projectId
        if (!saved || target == null || currentProject == null) {
            target?.let(cameraStore::discard)
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val root = container.projectDirById(currentProject)
            val added = withContext(Dispatchers.IO) {
                runCatching { container.attachments.import(target.uri, root) }.getOrNull()
            }
            cameraStore.discard(target)
            if (added != null) vm.addAttachment(added)
        }
    }
    val transfer = app.pocketkoan.ui.files.rememberSessionTransfer(container) { }
    val saveFile = rememberSaveToPhone(container) { saveOutcome = it }

    // The notification permission is asked in Settings, next to the background-runs
    // switch: asking it over the chat interrupted a send for something the user had not
    // opted into yet.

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
            vm.addAttachments(added)
            attachmentError = failure
        }
    }

    LaunchedEffect(sessionId) {
        val session = container.sessions.get(sessionId)
        val project = session?.let { container.projects.get(it.projectId) }
        title = project?.name.orEmpty()
        projectId = project?.id
        projectName = project?.name.orEmpty()
        pinned = session?.pinnedAt != 0L
        chatTitle = session?.title.orEmpty()
        // Reading the rules file touches disk, so it happens off the composition.
        projectRules = withContext(Dispatchers.IO) {
            project?.let { container.projectRules.read(container.projectDir(it)) }
        }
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
                // A divider appears where the answering model changed, so an older answer
                // is never mistaken for the work of the model now selected. The last
                // assistant message is the reference: a user turn always sits between two
                // answers, so looking at the previous row would never find it.
                if (message.role == "assistant") {
                    val previousModel = rows
                        .lastOrNull { it is FeedRow.Message && it.message.role == "assistant" }
                        ?.let { (it as FeedRow.Message).message.model }
                    if (
                        previousModel != null &&
                        message.model != null &&
                        previousModel != message.model
                    ) {
                        rows += FeedRow.ModelNotice(message.model)
                    }
                }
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
    // Every trailing row counts: the working row sits after the last message, and leaving
    // it out of the total meant the auto-scroll stopped one row short, so the status line
    // was rendered below the viewport and looked like it had vanished.
    //
    // A question with no answer only means a crash if no run has ended here: a run that
    // just finished keeps `running` false for a frame or two before Room emits the answer,
    // and a user-pressed Stop is not a crash either.
    val interrupted = !run.running &&
        !run.finished &&
        !run.stoppedByUser &&
        run.streaming.isEmpty() &&
        run.error == null &&
        messages.lastOrNull()?.role == "user"
    // A deliberate stop before or after some text is not a crash. It stays until the next
    // run starts, so it is honest on reopen too.
    val stopped = run.stoppedByUser && !run.running && run.error == null
    val total = feed.size +
        (if (run.streaming.isNotEmpty()) 1 else 0) +
        (if (run.running) 1 else 0) +
        (if (run.error != null) 1 else 0) +
        (if (interrupted) 1 else 0) +
        (if (stopped) 1 else 0)

    // A searched message is the destination once: after the jump the chat behaves
    // normally again. Keying the follow effect on the raw parameter left it switched off
    // for the whole visit, so a new answer was never followed.
    var pendingScroll by remember(scrollToMessageId) {
        mutableStateOf(scrollToMessageId)
    }
    LaunchedEffect(pendingScroll, feed.size) {
        val target = pendingScroll ?: return@LaunchedEffect
        val index = feed.indexOfFirst { row ->
            row is FeedRow.Message && row.message.id == target
        }
        if (index >= 0) {
            listState.scrollToItem(index)
            pendingScroll = null
        }
    }

    // Follow the tail until the reader deliberately scrolls back into history; then stop
    // pulling them down on every new token.
    var followTail by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .collect { scrolling ->
                if (scrolling) {
                    val info = listState.layoutInfo
                    val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
                    followTail = last >= info.totalItemsCount - 2
                }
            }
    }

    LaunchedEffect(total, run.running, run.streaming.length) {
        // Wait until the searched message has been located; then follow as usual.
        if (pendingScroll != null) return@LaunchedEffect
        if (total == 0) return@LaunchedEffect
        // A new chat or a fresh open starts at the answer, not somewhere in the middle.
        if (followTail) listState.scrollToItem(total - 1)
    }

    // Sending is an explicit "take me to the answer": even a reader who scrolled up to an
    // old message must see their own question and the working row, not stay behind.
    val lastUserId = messages.lastOrNull { it.role == "user" }?.id
    var seenUserId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(lastUserId, total) {
        if (lastUserId == null) return@LaunchedEffect
        if (seenUserId == lastUserId) return@LaunchedEffect
        val wasKnown = seenUserId != null
        seenUserId = lastUserId
        if (wasKnown && total > 0) listState.scrollToItem(total - 1)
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
        gesturesEnabled = true,
        drawerContent = {
            ChatDrawerSheet(
                projectName = projectName.ifBlank { title },
                sessions = sessions.map {
                    DrawerSession(
                        id = it.id,
                        title = it.title.ifBlank { "New chat" },
                        updatedAt = it.updatedAt,
                        preview = previews[it.id].orEmpty(),
                        pinned = it.pinnedAt != 0L,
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
                isOpen = drawerState.isOpen,
                onDeleteSelected = { ids ->
                    scope.launch {
                        ids.forEach { id -> container.sessions.delete(id); container.settings.forgetChat(id) }
                        if (sessionId in ids) {
                            drawerState.close()
                            onBack()
                        }
                    }
                },
                onPinSelected = { ids ->
                    scope.launch {
                        // Mixed selection pins everything: unpinning is the rarer intent.
                        val allPinned = sessions.filter { it.id in ids }.all { it.pinnedAt != 0L }
                        ids.forEach { id -> container.sessions.setPinned(id, !allPinned) }
                    }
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
            // Tapping the title opens the info sheet: model, context, actions.
            onTitleClick = { showInfo = true },
            actions = {
                HeaderIcon(
                    resource = R.drawable.ic_folder,
                    description = stringResource(R.string.chat_show_files),
                    onClick = { projectId?.let(onOpenFiles) },
                    enabled = projectId != null,
                )
            },
        )

        if (visible.isEmpty() && run.streaming.isEmpty() && liveTools.isEmpty() &&
            run.error == null && !run.running
        ) {
            // An empty chat stays empty: no sample prompts, no invitation text.
            Spacer(modifier = Modifier.weight(1f))
        } else {
            Box(modifier = Modifier.weight(1f)) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = 8.dp,
                        // Room for the jump-to-end button: it floats over the last row, and
                        // a file card's action row was sitting underneath it.
                        bottom = 56.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(feed, key = { index, row -> rowKey(row, index) }) { _, row ->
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
                                    onEdit = if (row.message.role == "user") {
                                        {
                                            editingId = row.message.id
                                            editingText = row.message.content
                                        }
                                    } else {
                                        null
                                    },
                                    onRetry = if (
                                        row.message.role == "assistant" &&
                                        row.message.id == lastAssistantId &&
                                        !run.running
                                    ) {
                                        { vm.retryLastAnswer() }
                                    } else {
                                        null
                                    },
                                )
                                is FeedRow.Tools -> ToolRunCard(
                                    calls = row.calls,
                                    projectId = projectId,
                                    container = container,
                                    onSaveFile = saveFile,
                                    onPreviewFile = { file, path -> preview = file to path },
                                )
                                is FeedRow.ModelNotice -> ModelNoticeRow(row.model)
                            }
                        }
                    }
                    if (run.streaming.isNotEmpty()) {
                        item(key = "streaming") {
                            StreamingAnswer(run.streaming, markwon)
                        }
                    }
                    // The status row lives inside the list, so it can never be pushed off
                    // screen by the composer, the keyboard or a queue of attachments.
                    if (run.running) {
                        item(key = "working") {
                            WorkingRow(
                                startedAt = run.startedAt,
                                stepLabel = run.stepLabel,
                                progressLine = run.progressLine,
                            )
                        }
                    }
                    run.error?.let { error ->
                        item(key = "error") {
                            ErrorCard(error = error, running = run.running, onRetry = vm::retry)
                        }
                    }
                    // A stored question with no answer and no live run means the process
                    // died mid-turn. Saying so is better than a chat that just stops.
                    if (interrupted) {
                        item(key = "interrupted") {
                            InterruptedRow(onRetry = vm::retry)
                        }
                    }
                    if (stopped) {
                        item(key = "stopped") {
                            StoppedRow(onRetry = vm::retry)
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
                // The line is a passing confirmation, not a permanent fixture between the
                // chat and composer: it would keep shrinking the list otherwise.
                LaunchedEffect(result) {
                    kotlinx.coroutines.delay(3_500)
                    saveOutcome = null
                }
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

        AnimatedVisibility(
            visible = run.running,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            // A thin line under the header keeps progress visible when the user scrolls
            // up to re-read an earlier derivation. Indeterminate: a determinate bar pinned
            // at 1f looked like a finished job for the whole run.
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
        }

        SelectorsRow(
            model = model,
            mode = mode,
            rulesActive = !projectRules.isNullOrBlank(),
            memoryLoaded = memoryState is Memory.Text,
            onOpenMemory = { showMemory = true },
            onModeChange = {
                mode = it
                container.settings.agentMode = it
            },
            onOpenModels = onOpenModels,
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
                    projectId = projectId,
                    container = container,
                    onRemove = { target -> vm.removeAttachment(target) },
                )
            }
        }

        QueuedRow(
            queued = queued,
            onRemove = vm::removeQueued,
        )

        // A new chat in a project that already remembers something: one tap fills the
        // field, the user still decides whether to send it.
        if (messages.isEmpty() && memoryState is Memory.Text) {
            val hint = stringResource(R.string.chat_continue_hint)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
            ) {
                TextButton(onClick = { input = hint }) {
                    Text(hint, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        Composer(
            value = input,
            onValueChange = { input = it },
            running = run.running,
            canSend = input.isNotBlank() || attachments.isNotEmpty(),
            canAttach = projectId != null,
            onPickPhoto = { showPhotoPicker = true },
            onCamera = {
                val target = cameraStore.newTarget()
                if (target != null) {
                    cameraTarget = target
                    cameraPath = target.file.absolutePath
                    cameraLauncher.launch(target.uri)
                }
            },
            onAttach = { filePicker.launch(arrayOf("*/*")) },
            onDictate = { dictated ->
                input = if (input.isBlank()) dictated else "$input $dictated"
            },
            onSkills = {
                uiScope.launch {
                    skills = withContext(Dispatchers.IO) { container.skills.list() }
                    showSkills = true
                }
            },
            onSend = {
                val text = input
                val files = attachments
                // Clear only when the run really started or was queued: a missing key or
                // model must not eat the paragraph the user just typed.
                // A one-off failure banner must not sit above the composer forever.
                if (vm.send(text, files, mode, projectRules)) {
                    input = ""
                    vm.clearAttachments()
                    attachmentError = null
                }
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
                    onRecognize = { photo ->
                        scope.launch {
                            val text = app.pocketkoan.files.Ocr.recognize(
                                context,
                                android.net.Uri.parse(photo.uri),
                            )
                            showPhotoPicker = false
                            if (text.isNullOrBlank()) {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.ocr_empty),
                                    Toast.LENGTH_LONG,
                                ).show()
                            } else {
                                ocrText = text
                            }
                        }
                    },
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
                                vm.addAttachments(added)
                            }
                        }
                    },
                )
            }
        }
    }

    if (showInfo) {
        ChatInfoSheet(            // The sheet is about this chat: the project name belongs in the subtitle, not
            // in both the title and the subtitle.
            title = chatTitle.ifBlank { title }.ifBlank { stringResource(R.string.app_name) },
            projectName = projectName,
            createdAt = messages.firstOrNull()?.createdAt ?: System.currentTimeMillis(),
            messageCount = messages.size,
            estimatedTokens = ContextBudget.estimateTokens(
                messages.sumOf { it.content.length },
            ),
            contextTokens = container.contextTokensFor(model),
            modelName = model.ifBlank { null },
            pinned = pinned,
            effort = effort,
            effortOptions = container.cachedModels()
                ?.firstOrNull { it.id == model }
                ?.reasoningEfforts
                .orEmpty(),
            memoryOn = container.settings.isMemoryOn(sessionId),
            memoryGlobalOn = container.settings.memoryAcrossChats,
            memorySize = (memoryState as? Memory.Text)?.body?.length,
            memoryMissing = memoryState is Memory.Missing,
            onToggleMemory = { on -> container.settings.setMemoryInChat(sessionId, on) },
            onOpenMemory = { showMemory = true },
            onDismiss = { showInfo = false },
            onRename = {
                showInfo = false
                showRename = true
            },
            onPickModel = onOpenModels,
            onSelectEffort = { level ->
                container.settings.setReasoningEffort(model, level)
                effort = level
            },
            onTogglePin = {
                showInfo = false
                scope.launch {
                    container.sessions.setPinned(sessionId, !pinned)
                    pinned = !pinned
                }
            },
            onExport = {
                showInfo = false
                showExport = true
            },
            onOpenFiles = {
                showInfo = false
                projectId?.let(onOpenFiles)
            },
            onDelete = {
                showInfo = false
                scope.launch {
                    container.sessions.delete(sessionId)
                                container.settings.forgetChat(sessionId)
                    onBack()
                }
            },
        )
    }

    ocrText?.let { text ->
        var edited by remember(text) { mutableStateOf(text) }
        AlertDialog(
            onDismissRequest = { ocrText = null },
            containerColor = MaterialTheme.colorScheme.background,
            tonalElevation = 0.dp,
            shape = RoundedCornerShape(16.dp),
            title = { Text(stringResource(R.string.ocr_title)) },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.ocr_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = edited,
                        onValueChange = { edited = it },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 10,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val addition = edited.trim()
                        ocrText = null
                        if (addition.isNotEmpty()) {
                            input = if (input.isBlank()) addition else "$input $addition"
                        }
                    },
                ) {
                    Text(stringResource(R.string.ocr_insert))
                }
            },
            dismissButton = {
                TextButton(onClick = { ocrText = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    if (showRename) {
        var name by remember { mutableStateOf(chatTitle) }
        AlertDialog(
            onDismissRequest = { showRename = false },
            containerColor = MaterialTheme.colorScheme.background,
            tonalElevation = 0.dp,
            shape = RoundedCornerShape(16.dp),
            title = { Text(stringResource(R.string.sessions_rename)) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.sessions_title_label)) },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = name.trim()
                        showRename = false
                        if (target.isNotEmpty()) {
                            scope.launch {
                                container.sessions.rename(sessionId, target)
                                chatTitle = target
                                title = target
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.sessions_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRename = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    editingId?.let { id ->
        AlertDialog(
            onDismissRequest = { editingId = null },
            containerColor = MaterialTheme.colorScheme.background,
            tonalElevation = 0.dp,
            shape = RoundedCornerShape(16.dp),
            title = { Text(stringResource(R.string.chat_edit_title)) },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.chat_edit_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = editingText,
                        onValueChange = { editingText = it },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 8,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val text = editingText.trim()
                        editingId = null
                        if (text.isNotEmpty()) vm.editUserMessage(id, text)
                    },
                ) {
                    Text(stringResource(R.string.chat_edit_send))
                }
            },
            dismissButton = {
                TextButton(onClick = { editingId = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    if (showMemory) {
        val root = memoryRoot
        if (root != null) {
            MemorySheet(root = root, onDismiss = {
                showMemory = false
                memoryReload++
            })
        } else {
            showMemory = false
        }
    }

    if (showSkills) {
        SkillsSheet(
            skills = skills,
            onPick = { skill ->
                input = if (input.isBlank()) skill.body else input + "\n\n" + skill.body
            },
            onDelete = { skill ->
                uiScope.launch {
                    withContext(Dispatchers.IO) { container.skills.delete(skill.id) }
                    skills = withContext(Dispatchers.IO) { container.skills.list() }
                }
            },
            onAdd = { name, body ->
                uiScope.launch {
                    withContext(Dispatchers.IO) { container.skills.save(name, body) }
                    skills = withContext(Dispatchers.IO) { container.skills.list() }
                }
            },
            onDismiss = { showSkills = false },
        )
    }

    if (showExport) {
        // A dialog, not a menu anchored to nothing: the sheet closes first, so a dropdown
        // would have no place to point at and would land in a screen corner.
        AlertDialog(
            onDismissRequest = { showExport = false },
            title = { Text(stringResource(R.string.export_title)) },
            text = {
                Column {
                    TextButton(
                        onClick = {
                            showExport = false
                            transfer.export(sessionId, title.ifBlank { "chat" })
                        },
                    ) { Text(stringResource(R.string.export_json)) }
                    TextButton(
                        onClick = {
                            showExport = false
                            transfer.exportMarkdown(sessionId, title.ifBlank { "chat" })
                        },
                    ) { Text(stringResource(R.string.export_markdown)) }
                    TextButton(
                        onClick = {
                            showExport = false
                            transfer.exportPdf(sessionId, title.ifBlank { "chat" })
                        },
                    ) { Text(stringResource(R.string.export_pdf)) }
                }
            },
            confirmButton = {
                TextButton(onClick = { showExport = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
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
private fun AttachmentsRow(
    attachments: List<Attachment>,
    projectId: String?,
    container: AppContainer,
    onRemove: (Attachment) -> Unit,
) {
    var root by remember(projectId) { mutableStateOf<java.io.File?>(null) }
    LaunchedEffect(projectId) {
        root = projectId?.let { container.projectDirById(it) }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        attachments.forEach { attachment ->
            val removeLabel = stringResource(R.string.attachment_remove, attachment.name)
            val base = root
            // An image chip shows the picture itself, so the user sees what will be sent.
            val preview = if (attachment.isImage && base != null) {
                runCatching { PathGuard.resolve(base, attachment.relativePath) }.getOrNull()
            } else {
                null
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Row(
                    modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (preview != null) {
                        ImageThumb(
                            file = preview,
                            size = 34.dp,
                            modifier = Modifier.padding(end = 6.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.widthIn(min = 48.dp, max = 160.dp),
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
                        // A 48 dp target around an 18 dp glyph: the icon is small, the tap
                        // area is not.
                        modifier = Modifier
                            .padding(start = 2.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable { onRemove(attachment) }
                            .padding(8.dp),
                    )
                }
            }
        }
    }
}

/** The model chip and the plan/build switch, the only selectors left in the chat. */
@Composable
private fun SelectorsRow(
    model: String,
    mode: AgentMode,
    rulesActive: Boolean,
    memoryLoaded: Boolean,
    onOpenMemory: () -> Unit,
    onModeChange: (AgentMode) -> Unit,
    onOpenModels: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SelectorChip(
            text = model.ifBlank { stringResource(R.string.settings_no_model) },
            onClick = onOpenModels,
        )
        ModeChip(mode = mode, onModeChange = onModeChange)
        if (memoryLoaded) {
            // A quiet marker that this answer already had the project's notes in view.
            // Tapping it opens the file, which is how the user edits it on a phone.
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.clickable(onClick = onOpenMemory),
            ) {
                Text(
                    text = stringResource(R.string.memory_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        if (rulesActive) {
            Text(
                text = stringResource(R.string.chat_rules_active),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                // Without a weight the label is measured at full width and clipped off
                // the screen edge when the model chip is long.
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

/** Plan or build: two small labels, the active one in the accent colour. */
@Composable
private fun ModeChip(mode: AgentMode, onModeChange: (AgentMode) -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        AgentMode.entries.forEach { option ->
            val active = option == mode
            val background by animateColorAsState(
                targetValue = if (active) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    Color.Transparent
                },
                label = "modeChip",
            )
            Text(
                text = stringResource(
                    if (option == AgentMode.PLAN) R.string.mode_plan else R.string.mode_build,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = if (active) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(background)
                    .clickable { onModeChange(option) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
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
    onEdit: (() -> Unit)? = null,
    onRetry: (() -> Unit)? = null,
) {
    val isUser = message.role == "user"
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
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            } else {
                MarkdownText(
                    markdown = message.content,
                    markwon = markwon,
                    modifier = Modifier
                        .widthIn(max = 360.dp)
                        .animateContentSize(),
                )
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
    // Keyed on the first call, not the whole list: a tool joining the group mid-run must
    // not snap an open card shut.
    var expanded by remember(calls.first().id) { mutableStateOf(false) }
    val chevron by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
    val overall = overallStatus(calls)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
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
                if (overall == ToolStatus.RUNNING) {
                    // A static "Running" label looked like a frozen card; a spinner shows
                    // that something is actually happening.
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        strokeWidth = 1.5.dp,
                        color = statusColor(overall),
                    )
                    Spacer(Modifier.width(5.dp))
                }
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

    /** Marks the point where the user switched the answering model. */
    data class ModelNotice(val model: String) : FeedRow
}

private fun rowKey(row: FeedRow, index: Int): String = when (row) {
    is FeedRow.Message -> "m-${row.message.id}"
    is FeedRow.Tools -> "g-${row.calls.first().id}"
    // Switching models back and forth repeats a model name, so an index keeps keys unique.
    is FeedRow.ModelNotice -> "n-$index-${row.model}"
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



/** The stored question has no answer: the turn died with the process. Offer a retry. */
@Composable
private fun InterruptedRow(onRetry: () -> Unit) {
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
private fun StoppedRow(onRetry: () -> Unit) {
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
private fun ModelNoticeRow(model: String) {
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
private fun StreamingAnswer(text: String, markwon: io.noties.markwon.Markwon) {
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
private fun QueuedRow(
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

/** The input row: a growing field with an attach icon and a round send button inside it. */
@Composable
private fun Composer(
    value: String,
    onValueChange: (String) -> Unit,
    running: Boolean,
    canSend: Boolean,
    canAttach: Boolean,
    onPickPhoto: () -> Unit,
    onCamera: () -> Unit,
    onAttach: () -> Unit,
    onDictate: (String) -> Unit,
    onSkills: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    var attachMenu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val microphone = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            Toast.makeText(
                context,
                context.getString(R.string.voice_permission),
                Toast.LENGTH_LONG,
            ).show()
        }
    }
    fun hasMicrophone(): Boolean = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO,
    ) == PackageManager.PERMISSION_GRANTED

    val voice = rememberVoiceInput(
        onResult = onDictate,
        onError = { error ->
            Toast.makeText(
                context,
                context.getString(
                    when (error) {
                        VoiceError.MissingPermission -> R.string.voice_permission
                        VoiceError.NotRecognised -> R.string.voice_unavailable
                    },
                ),
                Toast.LENGTH_LONG,
            ).show()
        },
    )
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .navigationBarsPadding()
            .animateContentSize(),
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
                    AttachmentMenu(
                        expanded = attachMenu,
                        onDismiss = { attachMenu = false },
                        onPhoto = onPickPhoto,
                        onCamera = onCamera,
                        onFile = onAttach,
                        onSkills = onSkills,
                    )
                }
            }
        },
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (voice.available.value) {
                    // A listening microphone pulses, so the user knows the phone is recording.
                    val pulse by animateFloatAsState(
                        targetValue = if (voice.listening.value) 1.18f else 1f,
                        animationSpec = if (voice.listening.value) {
                            infiniteRepeatable(
                                tween(620),
                                repeatMode = RepeatMode.Reverse,
                            )
                        } else {
                            tween(160)
                        },
                        label = "micPulse",
                    )
                    IconButton(
                        onClick = {
                            when {
                                voice.listening.value -> voice.stop()
                                hasMicrophone() -> voice.start()
                                else -> microphone.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_mic),
                            contentDescription = stringResource(R.string.voice_input),
                            tint = if (voice.listening.value) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.scale(pulse),
                        )
                    }
                }
                // While a run is active the send button stays available for the queue:
                // the stop button is separate, so typing during an answer still works.
                AnimatedVisibility(visible = canSend, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                    SendButton(enabled = true, onClick = onSend)
                }
                if (running) {
                    StopButton(onClick = onStop)
                } else if (!canSend) {
                    SendButton(enabled = false, onClick = onSend)
                }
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
        // 40 dp with a 12 dp radius: a rounded square, not a circle, and small enough to
        // leave a visible gap inside the 56 dp field instead of touching its outline.
        shape = RoundedCornerShape(12.dp),
        color = color,
        modifier = Modifier
            .padding(end = 4.dp)
            .size(40.dp)
            .scale(scale)
            .clip(RoundedCornerShape(12.dp))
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
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .padding(end = 4.dp)
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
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
