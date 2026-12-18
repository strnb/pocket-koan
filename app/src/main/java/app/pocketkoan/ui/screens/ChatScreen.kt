package app.pocketkoan.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import app.pocketkoan.agent.InteractionMode
import app.pocketkoan.agent.RunFailure
import app.pocketkoan.agent.ToolRun
import app.pocketkoan.api.ApiJson
import app.pocketkoan.api.WireToolCall
import app.pocketkoan.data.Memory
import app.pocketkoan.data.ProjectMemory
import app.pocketkoan.files.Attachment
import app.pocketkoan.files.AttachmentStore
import app.pocketkoan.files.FileActions
import app.pocketkoan.ui.chat.AttachmentsRow
import app.pocketkoan.ui.chat.ChatInfoSheet
import app.pocketkoan.ui.chat.ChatSearchSheet
import app.pocketkoan.ui.chat.ChatViewModel
import app.pocketkoan.ui.chat.Composer
import app.pocketkoan.ui.chat.ContextBudget
import app.pocketkoan.ui.chat.FeedRow
import app.pocketkoan.ui.chat.InterruptedRow
import app.pocketkoan.ui.chat.MemorySheet
import app.pocketkoan.ui.chat.MessageBubble
import app.pocketkoan.ui.chat.ModeDock
import app.pocketkoan.ui.chat.ModelNoticeRow
import app.pocketkoan.ui.chat.OrphanedRow
import app.pocketkoan.ui.chat.QueuedRow
import app.pocketkoan.ui.chat.SkillsSheet
import app.pocketkoan.ui.chat.StoppedRow
import app.pocketkoan.ui.chat.StreamingAnswer
import app.pocketkoan.ui.chat.ToolCallRow
import app.pocketkoan.ui.chat.ToolRunCard
import app.pocketkoan.ui.chat.ToolStatus
import app.pocketkoan.ui.chat.WorkingRow
import app.pocketkoan.ui.chat.rowKey
import app.pocketkoan.ui.chat.toToolCallRow
import app.pocketkoan.ui.chatFailureText
import app.pocketkoan.ui.components.ChatDrawerSheet
import app.pocketkoan.ui.components.DrawerSession
import app.pocketkoan.ui.components.HeaderIcon
import app.pocketkoan.ui.components.ScreenHeader
import app.pocketkoan.ui.files.FilePreviewDialog
import app.pocketkoan.ui.files.SaveOutcome
import app.pocketkoan.ui.files.rememberSaveToPhone
import app.pocketkoan.ui.photos.PhotoPickerScreen
import app.pocketkoan.ui.rememberMarkwon
import app.pocketkoan.ui.animationsEnabled
import app.pocketkoan.ui.viewModelFactoryFor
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
    // The draft lives in the ViewModel and in Room, so it survives leaving the chat and a
    // process death. rememberSaveable alone lost the attachments entirely.
    val input = vm.draftText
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
    var showSearch by remember { mutableStateOf(false) }
    // Recomputed when the sheet closes or the chat changes, so the badge is honest.
    var memoryReload by remember { mutableStateOf(0) }
    var projectRoot by remember(projectId) { mutableStateOf<File?>(null) }
    LaunchedEffect(projectId, memoryReload) {
        projectRoot = projectId?.let { container.projectDirById(it) }
    }
    val memoryEnabled = container.settings.isMemoryOn(sessionId)
    // Loaded off the composition thread: reading a file during composition is a StrictMode
    // disk read on the main thread.
    var memoryState by remember { mutableStateOf<Memory>(Memory.Missing) }
    LaunchedEffect(projectRoot, memoryEnabled, memoryReload) {
        memoryState = withContext(Dispatchers.IO) {
            val root = projectRoot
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
    var interaction by remember { mutableStateOf(container.settings.interactionMode) }
    // Provided by MainActivity from the saved setting, so flipping "extra animations"
    // applies to the chat immediately and system animator scale is read live.
    val animationsAllowed = app.pocketkoan.ui.LocalAnimationsEnabled.current
    // Read once per chat: the rules file is a snapshot, not something that changes mid-run.
    var projectRules by remember(projectId) { mutableStateOf<String?>(null) }
    var ocrText by remember { mutableStateOf<String?>(null) }
    var visionChoice by remember { mutableStateOf<app.pocketkoan.ui.chat.VisionChoice?>(null) }
    // A capture waiting for the crop screen; null when the editor is not open.
    var editingShot by remember { mutableStateOf<File?>(null) }

    val cameraStore = remember { app.pocketkoan.files.CameraStore(context) }
    /** Copies a capture (or an edited copy) into the project and stages it. */
    fun importCapture(target: app.pocketkoan.files.CameraTarget, projectIdForImport: String) {
        scope.launch {
            val root = container.projectDirById(projectIdForImport)
            val added = withContext(Dispatchers.IO) {
                runCatching { container.attachments.import(target.uri, root) }.getOrNull()
            }
            // The original is kept only when the user asked for it; otherwise the temp copy
            // goes as soon as it is imported.
            if (!container.settings.keepCameraOriginal) cameraStore.discard(target)
            if (added == null) {
                Toast.makeText(
                    context,
                    context.getString(R.string.camera_failed),
                    Toast.LENGTH_LONG,
                ).show()
            } else if (!vm.addAttachment(added)) {
                Toast.makeText(
                    context,
                    context.getString(R.string.attachment_limit_reached, 1),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { saved ->
        val target = cameraTarget ?: cameraPath?.let(cameraStore::restore)
        cameraTarget = null
        cameraPath = null
        val currentProject = projectId
        if (!saved || target == null || currentProject == null) {
            // A cancelled shot is not a failure; the temp file must still go, or it sits in
            // the cache forever.
            target?.let(cameraStore::discard)
            return@rememberLauncherForActivityResult
        }
        if (container.settings.openEditorAfterCamera) {
            // Crop, rotate and mirror before it becomes an attachment. Cancelling here asks
            // whether to keep the shot or drop it.
            editingShot = target.file
        } else {
            importCapture(target, currentProject)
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
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    model = container.settings.model
                    effort = container.settings.reasoningEffort(model)
                }
                // Leaving the screen is the last reliable moment to write the draft; the
                // disk write used to happen in onCleared with runBlocking on the main thread.
                Lifecycle.Event.ON_STOP -> vm.flushDraft()
                else -> Unit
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
            val refused = vm.addAttachments(added)
            attachmentError = if (refused > 0) {
                context.getString(R.string.attachment_limit_reached, refused)
            } else {
                failure
            }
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
    val unanswered = remember(visible) { app.pocketkoan.ui.chat.ChatTurns.unansweredUserIds(visible) }
    // Consecutive tool calls become one card: a run with six run_python steps should read
    // as "6 steps · run_python ×5, write_file", not as six nearly identical rows.
    val feed: List<FeedRow> = remember(visible, liveTools, unanswered) {
        val rows = mutableListOf<FeedRow>()
        val pending = mutableListOf<ToolCallRow>()

        // The group is identified by the message that owns its first call. Tool-call ids are
        // not unique across turns: an OpenAI-compatible provider numbers them per request.
        var groupOwner = ""
        fun flush() {
            if (pending.isNotEmpty()) {
                rows += FeedRow.Tools(pending.toList(), groupOwner)
                pending.clear()
            }
        }

        // A turn is answered only by a final assistant message: one with text and no
        // pending tool calls. [ChatTurns] tracks this per user message, so a crash after
        // a tool row (history ending in `user, tool`) is still recognised as unanswered,
        // and an earlier turn whose queued successor was answered after a crash gets a
        // quiet note. The newest unanswered turn is left to the trailing InterruptedRow,
        // which knows whether a run is live, stopped or ended.
        var previousUserId: String? = null
        visible.forEach { message ->
            if (message.role == "tool") {
                if (pending.isEmpty()) groupOwner = message.id
                pending += message.toToolCallRow(message.toolCallId?.let { toolArgs[it] })
            } else {
                flush()
                if (message.role == "user") {
                    // The previous user turn ended here without a final answer.
                    previousUserId?.takeIf { it in unanswered }?.let { rows += FeedRow.Orphan(it) }
                    previousUserId = message.id
                }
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
    // A stored question with no final answer is interrupted only when the last thing in
    // the chat is that unanswered turn. A trailing tool row counts: the run died after
    // the tool returned but before the model's final text was stored.
    val lastTurnUnanswered = remember(visible, unanswered) {
        visible.lastOrNull { it.role == "user" }?.id in unanswered
    }
    val interrupted = !run.running &&
        !run.finished &&
        !run.stoppedByUser &&
        run.streaming.isEmpty() &&
        run.error == null &&
        lastTurnUnanswered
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
        // Scroll to what the list actually holds: `total` is computed before the new rows
        // are laid out, and scrolling past the end throws.
        if (followTail) listState.scrollToEnd()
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
        if (wasKnown) listState.scrollToEnd()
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
                    resource = R.drawable.ic_search,
                    description = stringResource(R.string.chat_search_title),
                    onClick = { showSearch = true },
                )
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
                        Box(if (animationsAllowed) Modifier.animateItem() else Modifier) {
                            when (row) {
                                is FeedRow.Message -> MessageBubble(
                                    message = row.message,
                                    markwon = markwon,
                                    toolArgs = row.toolArgs,
                                    projectRoot = projectRoot,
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
                                        { vm.retryLastAnswer(mode, projectRules, interaction) }
                                    } else {
                                        null
                                    },
                                )
                                is FeedRow.Tools -> ToolRunCard(
                                    calls = row.calls,
                                    projectId = projectId,
                                    projectRoot = projectRoot,
                                    container = container,
                                    onSaveFile = saveFile,
                                    onPreviewFile = { file, path -> preview = file to path },
                                )
                                is FeedRow.ModelNotice -> ModelNoticeRow(row.model)
                                is FeedRow.Orphan -> OrphanedRow()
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
                            ErrorCard(error = error, running = run.running, onRetry = { vm.retry(mode, projectRules, interaction) })
                        }
                    }
                    // A stored question with no answer and no live run means the process
                    // died mid-turn. Saying so is better than a chat that just stops.
                    if (interrupted) {
                        item(key = "interrupted") {
                            InterruptedRow(onRetry = { vm.retry(mode, projectRules, interaction) })
                        }
                    }
                    if (stopped) {
                        item(key = "stopped") {
                            StoppedRow(onRetry = { vm.retry(mode, projectRules, interaction) })
                        }
                    }
                }

                val atEnd by remember {
                    derivedStateOf {
                        val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()
                        last == null || last.index >= listState.layoutInfo.totalItemsCount - 1
                    }
                }
                // Only while an answer is streaming: then "jump to the live text" is worth a
                // floating button. When idle it just covered a file card's action row.
                val liveTail = run.running || run.streaming.isNotEmpty()
                val fabVisible by animateFloatAsState(
                    targetValue = if (liveTail && !atEnd && total > 0) 1f else 0f,
                    animationSpec = if (animationsAllowed) tween(160) else snap(),
                    label = "jumpFab",
                )
                if (fabVisible > 0.01f) {
                    SmallFloatingActionButton(
                        onClick = { scope.launch { listState.scrollToEnd() } },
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
            enter = if (animationsAllowed) fadeIn() + expandVertically() else EnterTransition.None,
            exit = if (animationsAllowed) fadeOut() + shrinkVertically() else ExitTransition.None,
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

        AnimatedVisibility(
            visible = saveOutcome != null,
            enter = if (animationsAllowed) fadeIn() + expandVertically() else EnterTransition.None,
            exit = if (animationsAllowed) fadeOut() + shrinkVertically() else ExitTransition.None,
        ) {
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
            enter = if (animationsAllowed) fadeIn() else EnterTransition.None,
            exit = if (animationsAllowed) fadeOut() else ExitTransition.None,
        ) {
            // A thin line under the header keeps progress visible when the user scrolls
            // up to re-read an earlier derivation. Indeterminate: a determinate bar pinned
            // at 1f looked like a finished job for the whole run. With motion turned off
            // it is a static accent line: an indefinite slide would still be motion.
            if (animationsAllowed) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            } else {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
        }

        SelectorsRow(
            model = model,
            interaction = interaction,
            agentMode = mode,
            onInteractionChange = {
                interaction = it
                container.settings.interactionMode = it
            },
            onAgentModeChange = {
                mode = it
                container.settings.agentMode = it
            },
            onOpenModels = onOpenModels,
            animate = animationsAllowed,
        )

        AnimatedVisibility(
            visible = attachments.isNotEmpty() || attachmentError != null,
            enter = if (animationsAllowed) fadeIn() + expandVertically() else EnterTransition.None,
            exit = if (animationsAllowed) fadeOut() + shrinkVertically() else ExitTransition.None,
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
                    onMove = vm::moveAttachment,
                )
            }
        }

        QueuedRow(
            queued = queued,
            onRemove = vm::removeQueued,
            animate = animationsAllowed,
        )

        Composer(
            value = input,
            onValueChange = vm::updateDraft,
            running = run.running,
            // Until the stored draft arrives the composer is read-only: typing on top of
            // a still-loading draft used to win and overwrite the saved text, so the
            // first characters after reopening a chat could silently destroy a draft.
            enabled = vm.draftLoaded,
            canSend = vm.draftLoaded && (input.isNotBlank() || attachments.isNotEmpty()),
            canAttach = vm.draftLoaded && projectId != null,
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
                vm.updateDraft(if (input.isBlank()) dictated else "$input $dictated")
            },
            onSkills = {
                uiScope.launch {
                    skills = withContext(Dispatchers.IO) { container.skills.list() }
                    showSkills = true
                }
            },
            onSend = {
                // The vision dialog decides here: a model known to have no vision asks
                // first, an unknown model offers to try, and a known-vision model just sends.
                val hasImages = attachments.any { it.isImage }
                val info = container.cachedModels()?.firstOrNull { it.id == model }
                when {
                    !hasImages || info?.supportsImages == true -> {
                        if (vm.send(mode = mode, rules = projectRules, interaction = interaction)) attachmentError = null
                    }
                    info == null -> visionChoice = app.pocketkoan.ui.chat.VisionChoice.Unknown
                    else -> visionChoice = app.pocketkoan.ui.chat.VisionChoice.Unsupported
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
                                val refused = vm.addAttachments(added)
                                if (refused > 0) {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.attachment_limit_reached, refused),
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }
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
            rulesActive = !projectRules.isNullOrBlank(),
            effort = effort,
            effortOptions = container.cachedModels()
                ?.firstOrNull { it.id == model }
                ?.reasoningEfforts
                .orEmpty(),
            memoryOn = container.settings.isMemoryOn(sessionId),
            memoryGlobalOn = container.settings.memoryAcrossChats,
            memorySize = (memoryState as? Memory.Text)?.body?.length,
            totalPromptTokens = messages.filter { it.role == "assistant" }
                .sumOf { it.promptTokens }
                .takeIf { it > 0 },
            totalCompletionTokens = messages.filter { it.role == "assistant" }
                .sumOf { it.completionTokens }
                .takeIf { it > 0 },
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

    editingShot?.let { shot ->
        app.pocketkoan.ui.photos.PhotoEditorScreen(
            source = shot,
            freshCapture = true,
            onResult = { result ->
                editingShot = null
                val project = projectId ?: return@PhotoEditorScreen
                when (result) {
                    is app.pocketkoan.ui.photos.PhotoEditorResult.Edited -> {
                        // The editor wrote a fresh, metadata-free copy; import that copy
                        // and delete it afterwards, whatever the "keep original" switch says
                        // (that switch is about the camera shot, not this temp file).
                        val edited = cameraStore.restore(result.file.absolutePath)
                        if (edited != null) {
                            importCapture(edited, project)
                            // The import copies the bytes; the temp edited file is no longer
                            // needed once the copy is done, and importCapture runs async, so
                            // schedule the delete after it.
                            scope.launch {
                                kotlinx.coroutines.delay(5_000)
                                result.file.delete()
                            }
                        }
                    }
                    app.pocketkoan.ui.photos.PhotoEditorResult.Original -> {
                        cameraStore.restore(shot.absolutePath)?.let { importCapture(it, project) }
                    }
                    app.pocketkoan.ui.photos.PhotoEditorResult.Deleted -> {
                        cameraStore.restore(shot.absolutePath)?.let(cameraStore::discard)
                    }
                }
            },
        )
    }

    visionChoice?.let { choice ->
        app.pocketkoan.ui.chat.VisionDialog(
            choice = choice,
            onSwitchModel = {
                visionChoice = null
                onOpenModels()
            },
            onRecognize = {
                val images = attachments.filter { it.isImage }
                visionChoice = null
                if (images.isNotEmpty() && projectId != null) {
                    scope.launch {
                        // Recognise every chosen photo, put the text in the draft and keep
                        // the files: an OCR failure must not lose the user's photos.
                        val parts = withContext(Dispatchers.IO) {
                            images.mapNotNull { attachment ->
                                val file = java.io.File(
                                    projectRoot,
                                    attachment.relativePath,
                                )
                                runCatching {
                                    app.pocketkoan.files.Ocr.recognize(
                                        context,
                                        android.net.Uri.fromFile(file),
                                    )
                                }.getOrNull()?.takeIf { it.isNotBlank() }
                            }
                        }
                        if (parts.isEmpty()) {
                            Toast.makeText(
                                context,
                                context.getString(R.string.ocr_empty),
                                Toast.LENGTH_LONG,
                            ).show()
                        } else {
                            val joined = parts.joinToString("\n\n")
                            vm.updateDraft(if (input.isBlank()) joined else "$input\n\n$joined")
                            Toast.makeText(
                                context,
                                context.getString(R.string.vision_ocr_added),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                }
            },
            onTryAnyway = if (choice == app.pocketkoan.ui.chat.VisionChoice.Unknown) {
                {
                    visionChoice = null
                    if (vm.send(mode = mode, rules = projectRules, forceVision = true, interaction = interaction)) attachmentError = null
                }
            } else {
                null
            },
            onCancel = { visionChoice = null },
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
                            vm.updateDraft(if (input.isBlank()) addition else "$input $addition")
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
                        if (text.isNotEmpty()) vm.editUserMessage(id, text, mode, projectRules, interaction)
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

    if (showSearch) {
        ChatSearchSheet(
            sessionId = sessionId,
            search = container.search,
            onOpenMessage = { messageId ->
                showSearch = false
                pendingScroll = messageId
            },
            onDismiss = { showSearch = false },
        )
    }

    if (showMemory) {
        val root = projectRoot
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
                vm.updateDraft(if (input.isBlank()) skill.body else input + "\n\n" + skill.body)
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
                    TextButton(
                        onClick = {
                            showExport = false
                            transfer.exportTex(sessionId, title.ifBlank { "chat" })
                        },
                    ) { Text(stringResource(R.string.export_tex)) }
                    TextButton(
                        onClick = {
                            showExport = false
                            transfer.exportDocx(sessionId, title.ifBlank { "chat" })
                        },
                    ) { Text(stringResource(R.string.export_docx)) }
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

/**
 * Scrolls to the last row that exists right now.
 *
 * `total` in the screen counts rows that are about to be composed; using it directly threw
 * `Index should be non-negative and less than itemCount` whenever a new row appeared.
 */
private suspend fun androidx.compose.foundation.lazy.LazyListState.scrollToEnd() {
    val last = layoutInfo.totalItemsCount - 1
    if (last >= 0) scrollToItem(last)
}

/** The model chip and the mode dock: the only selectors left in the chat. */
@Composable
private fun SelectorsRow(
    model: String,
    interaction: InteractionMode,
    agentMode: AgentMode,
    onInteractionChange: (InteractionMode) -> Unit,
    onAgentModeChange: (AgentMode) -> Unit,
    onOpenModels: () -> Unit,
    animate: Boolean,
) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        // Four pills plus a model chip do not fit one line on a 360 dp phone in Russian,
        // nor at large font scales. Stack the chip and a full-width dock there rather than
        // letting the last pills run off the right edge.
        val stacked = fontScale > 1.3f || maxWidth < 372.dp
        if (stacked) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SelectorChip(
                    text = model.ifBlank { stringResource(R.string.settings_no_model) },
                    onClick = onOpenModels,
                )
                ModeDock(
                    interaction = interaction,
                    agentMode = agentMode,
                    onInteractionChange = onInteractionChange,
                    onAgentModeChange = onAgentModeChange,
                    animate = animate,
                    modifier = Modifier.fillMaxWidth(),
                    fillWidth = true,
                )
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // The left slot takes the leftover width and the model chip stays at its
                // start: the mode dock is anchored to the right edge and keeps its place
                // when the secondary Plan/Build capsule appears, instead of the whole row
                // jumping left.
                Box(modifier = Modifier.weight(1f)) {
                    SelectorChip(
                        text = model.ifBlank { stringResource(R.string.settings_no_model) },
                        onClick = onOpenModels,
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                }
                ModeDock(
                    interaction = interaction,
                    agentMode = agentMode,
                    onInteractionChange = onInteractionChange,
                    onAgentModeChange = onAgentModeChange,
                    animate = animate,
                )
            }
        }
    }
}

@Composable
private fun SelectorChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val animations = app.pocketkoan.ui.LocalAnimationsEnabled.current
    val scale by animateFloatAsState(
        targetValue = if (animations && pressed) 0.96f else 1f,
        animationSpec = if (animations) tween(140) else snap(),
        label = "chipScale",
    )

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
            .scale(scale)
            .clip(RoundedCornerShape(8.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.heightIn(min = 40.dp).padding(start = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                // Weighted so the chevron always keeps its 16 dp inside a squeezed chip.
                modifier = Modifier
                    .weight(1f, fill = false)
                    .widthIn(max = 170.dp),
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
