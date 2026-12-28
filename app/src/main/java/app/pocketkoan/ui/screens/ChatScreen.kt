package app.pocketkoan.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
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
import androidx.compose.foundation.lazy.LazyListState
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import app.pocketkoan.ui.chat.ContextRing
import app.pocketkoan.ui.chat.FeedRow
import app.pocketkoan.ui.chat.InterruptedRow
import app.pocketkoan.ui.chat.MemorySheet
import app.pocketkoan.ui.chat.MessageBubble
import app.pocketkoan.ui.chat.MessageMeta
import app.pocketkoan.ui.chat.ModeDock
import app.pocketkoan.ui.chat.ModelNoticeRow
import app.pocketkoan.ui.chat.OrphanedRow
import app.pocketkoan.ui.chat.QueueInfo
import app.pocketkoan.ui.chat.ScrollFollow
import app.pocketkoan.ui.chat.modeDockMaxWidth
import app.pocketkoan.ui.chat.QueuedRow
import app.pocketkoan.agent.RunTelemetry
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
import app.pocketkoan.ui.animationsEnabled
import app.pocketkoan.ui.viewModelFactoryFor
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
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
    var showCommands by remember { mutableStateOf(false) }
    var showMemory by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    // AGENTS.md editor, opened from the chat info sheet: the model can only read the rules.
    var showRulesEditor by remember { mutableStateOf(false) }
    var rulesDraft by remember { mutableStateOf("") }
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
    // Set when an edit is confirmed while an answer is still running: the dialog asks
    // whether to stop the run (which clears the queue) before the edit is applied.
    var confirmStopEdit by remember { mutableStateOf<Pair<String, String>?>(null) }
    // Only the newest answer offers "retry"; older ones would confuse the history.
    val lastAssistantId = messages.lastOrNull { it.role == "assistant" }?.id
    var cameraTarget by remember { mutableStateOf<app.pocketkoan.files.CameraTarget?>(null) }
    // The system camera can recreate the activity; the path survives, so the photo is not
    // dropped and the temp file is not leaked.
    var cameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    var interaction by remember { mutableStateOf(container.settings.interactionMode) }
    // Provided by MainActivity from the saved setting, so flipping "extra animations"
    // applies to the chat immediately and system animator scale is read live.
    val animationsAllowed = app.pocketkoan.ui.LocalAnimationsEnabled.current
    // Read once per chat: the rules file is a snapshot, not something that changes mid-run.
    var projectRules by remember(projectId) { mutableStateOf<String?>(null) }
    var ocrText by remember { mutableStateOf<String?>(null) }
    var visionChoice by remember { mutableStateOf<app.pocketkoan.ui.chat.VisionChoice?>(null) }
    // A capture waiting for the crop screen, as a path: rememberSaveable keeps the editor
    // open across a rotation instead of dropping the shot when the activity is recreated.
    var editingShotPath by rememberSaveable { mutableStateOf<String?>(null) }

    val cameraStore = remember { app.pocketkoan.files.CameraStore(context) }
    // Imports run inside the ViewModel (see vm.importCapture): rotation right after
    // "Apply" or a late project load no longer loses the shot. The screen only reports
    // failures from vm.captureError below.
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { saved ->
        val target = cameraTarget ?: cameraPath?.let(cameraStore::restore)
        cameraTarget = null
        cameraPath = null
        // Only a cancelled/failed shot discards here. A valid capture is imported by the
        // ViewModel, which resolves the project from the session itself: the screen's
        // projectId may still be null right after an activity recreation.
        if (!saved || target == null) {
            target?.let(cameraStore::discard)
            return@rememberLauncherForActivityResult
        }
        // Crop, rotate and mirror before it becomes an attachment. Cancelling here asks
        // whether to keep the shot or drop it.
        editingShotPath = target.file.absolutePath
    }

    // Import failures used to be swallowed; show them next to the composer and as a toast.
    LaunchedEffect(vm.captureError) {
        val error = vm.captureError ?: return@LaunchedEffect
        val message = when (error) {
            ChatViewModel.CaptureError.IMPORT_FAILED -> context.getString(R.string.camera_failed)
            ChatViewModel.CaptureError.LIMIT_REACHED ->
                context.getString(R.string.attachment_limit_reached, 1)
        }
        attachmentError = message
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        vm.consumeCaptureError()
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

    // Optimistic edit: the user's bubble shows the new text the instant the edit dialog
    // closes, before Room emits the rewritten row. The model's new run reads the same
    // committed text from the database.
    val pendingEdit = vm.pendingEdit
    val visible = remember(messages, pendingEdit) {
        messages.filter { message ->
            when (message.role) {
                "user" -> true
                "assistant" -> message.content.isNotBlank()
                "tool" -> true
                else -> false
            }
        }.map { message ->
            if (pendingEdit != null && message.id == pendingEdit.first) {
                message.copy(content = pendingEdit.second)
            } else {
                message
            }
        }
    }
    // A question that arrives while the chat is open pops in; history shown on open and
    // on scroll does not animate. Only the newest fresh user row is flagged.
    val knownUserIds = remember { mutableSetOf<String>() }
    var appearedUserId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(visible) {
        val userIds = visible.filter { it.role == "user" }.map { it.id }
        if (knownUserIds.isNotEmpty()) {
            userIds.lastOrNull { it !in knownUserIds }?.let { appearedUserId = it }
        }
        knownUserIds += userIds
    }
    // Edit failures used to be invisible; a toast tells the user the text was not saved.
    LaunchedEffect(vm.editError) {
        if (vm.editError) {
            Toast.makeText(
                context,
                context.getString(R.string.chat_edit_failed),
                Toast.LENGTH_LONG,
            ).show()
            vm.consumeEditError()
        }
    }
    // Retry / edit-resend refused because another chat is still answering.
    LaunchedEffect(vm.retryBlocked) {
        if (vm.retryBlocked) {
            Toast.makeText(
                context,
                context.getString(R.string.chat_retry_busy),
                Toast.LENGTH_SHORT,
            ).show()
            vm.consumeRetryBlocked()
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
    // Follow the tail until the reader deliberately scrolls back into history; then stop
    // pulling them down on every new token. Declared before the jump effect below: jumping
    // to a found message or opening the chat at one is a deliberate move away from the tail.
    var followTail by remember { mutableStateOf(true) }
    LaunchedEffect(pendingScroll, feed.size) {
        val target = pendingScroll ?: return@LaunchedEffect
        val index = feed.indexOfFirst { row ->
            row is FeedRow.Message && row.message.id == target
        }
        if (index >= 0) {
            // Do not chase the stream while the reader is looking at the found message.
            followTail = false
            listState.scrollToItem(index)
        } else if (messages.isNotEmpty()) {
            // The found message is older than the loaded window (or no longer shown): say
            // so and clear the destination. Leaving it set used to switch auto-follow off
            // for the rest of the visit.
            Toast.makeText(
                context,
                context.getString(R.string.search_message_not_loaded),
                Toast.LENGTH_SHORT,
            ).show()
        }
        pendingScroll = null
    }

    // A finger on the list takes it over at once: following stops on the first drag, before
    // the next streamed chunk could pull the list back under the reader. Only real drags
    // do this; our own scrolls to the end (auto-follow, the send jump, the button below)
    // are programmatic, emit no DragInteraction, and therefore never switch following off.
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                followTail = ScrollFollow.next(
                    following = followTail,
                    scrolling = true,
                    atBottom = false,
                    userSentNow = false,
                )
            }
        }
    }

    // Following comes back only when the list comes to rest at the real end of the content:
    // the reader scrolled back down, a fling landed at the bottom, or one of our own
    // scroll-to-end calls finished. Resting anywhere else (mid-answer, older history, an
    // overscroll bounce) leaves following off. The judgment waits one frame for the final
    // layout, and uses real positions: one tall answer is a single item, so its index being
    // visible says nothing about its end being visible.
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .collect { scrolling ->
                if (scrolling) return@collect
                withFrameNanos { }
                val info = listState.layoutInfo
                val last = info.visibleItemsInfo.lastOrNull()
                if (ScrollFollow.isAtEnd(
                        lastVisibleIndex = last?.index,
                        totalItems = info.totalItemsCount,
                        lastVisibleEndOffset = last?.let { it.offset + it.size } ?: 0,
                        viewportEndOffset = info.viewportEndOffset,
                    )
                ) {
                    followTail = ScrollFollow.next(
                        following = followTail,
                        scrolling = false,
                        atBottom = true,
                        userSentNow = false,
                    )
                }
            }
    }

    LaunchedEffect(total, run.running, run.streaming.length) {
        // Wait until the searched message has been located; then follow as usual.
        if (pendingScroll != null) return@LaunchedEffect
        if (total == 0) return@LaunchedEffect
        // A new chat or a fresh open starts at the answer, not somewhere in the middle.
        // Follow only while the reader is at the tail: followTail is switched off by a drag
        // (see above). Our own scrolls are programmatic and serialized by the list's scroll
        // mutex, so a chunk that arrives mid-scroll queues one more adjustment instead of
        // being skipped or cancelling the previous one.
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
        if (wasKnown) {
            followTail = ScrollFollow.next(
                following = followTail,
                scrolling = false,
                atBottom = false,
                userSentNow = true,
            )
            listState.scrollToEnd()
        }
    }

    // The next request against the model window: fixed prompt (system prompt, rules,
    // memory, tool schemas) plus the whole stored history. Computed off the main thread
    // once per change; the header badge and the info sheet read the same numbers.
    val contextUsage by produceState(
        initialValue = ContextBudget.usage(emptyList(), container.contextTokensFor(model)),
        messages, model, projectRules, memoryState, interaction,
        container.settings.networkToolsEnabled, container.settings.pythonEnabled,
        container.settings.toolAccess,
    ) {
        val window = container.contextTokensFor(model)
        value = withContext(Dispatchers.Default) {
            val settings = container.settings
            val work = interaction == app.pocketkoan.agent.InteractionMode.WORK
            val memoryText = memoryState as? Memory.Text
            val prompt = app.pocketkoan.agent.buildSystemPrompt(
                now = java.time.ZonedDateTime.now(),
                networkTools = work && settings.networkToolsEnabled,
                rules = projectRules,
                memory = memoryText?.body,
                memoryTruncated = memoryText?.truncated == true,
                interaction = interaction,
                memoryEnabled = memoryEnabled,
                pythonEnabled = work && settings.pythonEnabled,
            )
            val toolsJson = if (!work) {
                ""
            } else {
                val access = settings.toolAccess
                val network = settings.networkToolsEnabled
                val pythonOn = settings.pythonEnabled && access != app.pocketkoan.agent.ToolAccess.READ_ONLY
                app.pocketkoan.tools.buildToolSchemas(
                    web = app.pocketkoan.tools.WebTools(),
                    python = pythonOn,
                )
                    .filter {
                        app.pocketkoan.agent.isToolPermitted(
                            it.function.name, access, network, interaction, pythonOn,
                        )
                    }
                    .joinToString("|") { it.function.parameters.toString() }
            }
            ContextBudget.usage(
                messages = messages,
                contextTokens = window,
                overheadTokens = ContextBudget.overheadTokens(prompt, toolsJson),
            )
        }
    }
    val averageRate = remember(messages) {
        MessageMeta.averageRate(
            messages
                .filter { it.role == "assistant" && it.toolCallsJson.isNullOrBlank() }
                .map { it.generationMs to it.completionTokens },
        )?.let { RunTelemetry.formatRate(it) }?.takeIf { it.isNotEmpty() }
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
                        // Stop any run of the deleted chats before their rows go away.
                ids.forEach { id -> container.runs.stop(id) }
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
                // Round context-load gauge: a ring that fills as the next request grows to
                // the model window. Shown from the start (the fixed prompt alone is already
                // a few percent); a tap opens the same numbers in detail in the info sheet.
                ContextRing(
                    share = contextUsage.share,
                    onClick = { showInfo = true },
                )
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
                                is FeedRow.Message -> AppearOnce(
                                    enabled = animationsAllowed &&
                                        row.message.role == "user" &&
                                        row.message.id == appearedUserId,
                                    onShown = {
                                        if (appearedUserId == row.message.id) appearedUserId = null
                                    },
                                ) {
                                    MessageBubble(
                                        message = row.message,
                                                            toolArgs = row.toolArgs,
                                        projectRoot = projectRoot,
                                        onSaveFile = saveFile,
                                        onPreviewFile = { file, path -> preview = file to path },
                                        onCopy = {
                                            clipboard.setText(AnnotatedString(row.message.content))
                                            copied = true
                                        },
                                        onShare = if (row.message.content.isNotBlank()) {
                                            { shareMessageText(context, row.message.content) }
                                        } else {
                                            null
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
                                            { vm.retryLastAnswer(rules = projectRules, interaction = interaction) }
                                        } else {
                                            null
                                        },
                                    )
                                }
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
                            StreamingAnswer(run.streaming)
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
                                phase = run.phase,
                                stepStartedAt = run.stepStartedAt,
                                firstTokenAt = run.firstTokenAt,
                                streamedChars = run.streamedChars,
                                lastEventAt = run.lastEventAt,
                                toolStartedAt = run.toolStartedAt,
                            )
                        }
                    }
                    run.error?.let { error ->
                        item(key = "error") {
                            ErrorCard(error = error, running = run.running, onRetry = { vm.retry(rules = projectRules, interaction = interaction) })
                        }
                    }
                    // A stored question with no answer and no live run means the process
                    // died mid-turn. Saying so is better than a chat that just stops.
                    if (interrupted) {
                        item(key = "interrupted") {
                            InterruptedRow(onRetry = { vm.retry(rules = projectRules, interaction = interaction) })
                        }
                    }
                    if (stopped) {
                        item(key = "stopped") {
                            StoppedRow(onRetry = { vm.retry(rules = projectRules, interaction = interaction) })
                        }
                    }
                }

                val atEnd by remember {
                    derivedStateOf {
                        val info = listState.layoutInfo
                        val last = info.visibleItemsInfo.lastOrNull()
                        last == null || ScrollFollow.isAtEnd(
                            lastVisibleIndex = last.index,
                            totalItems = info.totalItemsCount,
                            lastVisibleEndOffset = last.offset + last.size,
                            viewportEndOffset = info.viewportEndOffset,
                        )
                    }
                }
                // Shown whenever the real end of the list is out of view: while an answer
                // streams (then it leads to the live text) and also in idle history, where
                // the same button brings the reader back to the newest message.
                val showJump by remember {
                    derivedStateOf {
                        ScrollFollow.showJumpButton(
                            totalItems = listState.layoutInfo.totalItemsCount,
                            atEnd = atEnd,
                        )
                    }
                }
                val fabVisible by animateFloatAsState(
                    targetValue = if (showJump) 1f else 0f,
                    // A little overshoot on the way in makes the button feel pressed out of
                    // the list rather than fading in; alpha stays a plain short tween.
                    animationSpec = if (animationsAllowed) {
                        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
                    } else {
                        snap()
                    },
                    label = "jumpFab",
                )
                val fabAlpha by animateFloatAsState(
                    targetValue = if (showJump) 1f else 0f,
                    animationSpec = if (animationsAllowed) tween(180) else snap(),
                    label = "jumpFabAlpha",
                )
                if (fabVisible > 0.01f || fabAlpha > 0.01f) {
                    // While an answer is arriving below the reader's position, the button takes
                    // the accent colour and its arrow gently bobs: there is new material to see.
                    val hasNewBelow = !followTail && (run.streaming.isNotEmpty() || run.running) && !atEnd
                    val jumpLabel = stringResource(
                        if (hasNewBelow) R.string.chat_new_below else R.string.chat_jump_to_end,
                    )
                    val container by animateColorAsState(
                        targetValue = if (hasNewBelow) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        animationSpec = if (animationsAllowed) tween(300) else snap(),
                        label = "jumpFabColor",
                    )
                    val content by animateColorAsState(
                        targetValue = if (hasNewBelow) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        animationSpec = if (animationsAllowed) tween(300) else snap(),
                        label = "jumpFabContent",
                    )
                    // Only the accent state bobs; with motions turned off the arrow is still.
                    val bob = if (animationsAllowed) {
                        val transition = rememberInfiniteTransition(label = "jumpBob")
                        transition.animateFloat(
                            initialValue = 0f,
                            targetValue = 1f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(durationMillis = 650),
                                repeatMode = RepeatMode.Reverse,
                            ),
                            label = "jumpBobValue",
                        ).value
                    } else {
                        0f
                    }
                    val bounce = if (hasNewBelow) bob else 0f
                    SmallFloatingActionButton(
                        onClick = {
                            // Follow the real end, not the start of the last (possibly very
                            // tall) answer. The scroll starts from the reader's position and
                            // slides to the bottom; the follow rule is updated by the scroll
                            // listener once the list actually rests at the end.
                            scope.launch {
                                if (animationsAllowed) {
                                    listState.animateScrollToEnd()
                                } else {
                                    followTail = ScrollFollow.next(
                                        following = followTail,
                                        scrolling = false,
                                        atBottom = true,
                                        userSentNow = true,
                                    )
                                    listState.scrollToEnd()
                                }
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 12.dp, bottom = 12.dp)
                            .graphicsLayer {
                                scaleX = fabVisible
                                scaleY = fabVisible
                                alpha = fabAlpha.coerceIn(0f, 1f)
                            }
                            .semantics { contentDescription = jumpLabel },
                        containerColor = container,
                        contentColor = content,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.graphicsLayer {
                                translationY = bounce * 3.dp.toPx()
                            },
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
            onInteractionChange = {
                interaction = it
                container.settings.interactionMode = it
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

        // A shared clock only while something waits in the queue: one tick per second is
        // all the "waiting 0:14" label needs, and nothing ticks when the queue is empty.
        var queueNow by remember { androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(queued.isNotEmpty()) {
            while (queued.isNotEmpty()) {
                queueNow = System.currentTimeMillis()
                delay(1_000L)
            }
        }
        val queueWait = if (queued.isNotEmpty()) QueueInfo.waitSeconds(queued, queueNow) else null
        QueuedRow(
            queued = queued,
            onRemove = vm::removeQueued,
            onMoveUp = vm::moveQueuedUp,
            waitingSeconds = queueWait,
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
            // Also wait for the project's slash commands: sending before they are read
            // would pass a literal "/name args" to the model instead of the expanded prompt.
            canSend = vm.draftLoaded && vm.commandsLoaded &&
                (input.isNotBlank() || attachments.isNotEmpty()),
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
                        if (vm.send(rules = projectRules, interaction = interaction)) attachmentError = null
                    }
                    info == null -> visionChoice = app.pocketkoan.ui.chat.VisionChoice.Unknown
                    else -> visionChoice = app.pocketkoan.ui.chat.VisionChoice.Unsupported
                }
            },
            onStop = vm::stop,
            commands = vm.commands,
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
            estimatedTokens = contextUsage.usedTokens,
            contextTokens = container.contextTokensFor(model),
            historyLimitTokens = contextUsage.limitTokens,
            droppedTurns = contextUsage.droppedTurns,
            droppedTokens = contextUsage.droppedTokens,
            averageRate = averageRate,
            modelName = model.ifBlank { null },
            pinned = pinned,
            rulesActive = !projectRules.isNullOrBlank(),
            onEditRules = {
                // Load the whole file when opening, not the trimmed prompt snapshot.
                scope.launch {
                    val pid = projectId
                    rulesDraft = withContext(Dispatchers.IO) {
                        val dir = pid?.let { container.projectDirById(it) }
                        val file = dir?.let { File(it, app.pocketkoan.data.ProjectRules.FILE_NAME) }
                        if (file?.isFile == true) {
                            runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
                        } else {
                            ""
                        }
                    }
                    showInfo = false
                    showRulesEditor = true
                }
            },
            onOpenCommands = {
                showInfo = false
                showCommands = true
            },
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
                // A deleted chat must not keep spending tokens: stop its run and queue first.
                container.runs.stop(sessionId)
                scope.launch {
                    container.sessions.delete(sessionId)
                    container.settings.forgetChat(sessionId)
                    onBack()
                }
            },
        )
    }

        val editingShotFile = editingShotPath?.let(::File)
        if (editingShotFile != null && editingShotFile.exists()) {
            app.pocketkoan.ui.photos.PhotoEditorScreen(
                source = editingShotFile,
                freshCapture = true,
                onResult = { result ->
                    editingShotPath = null
                    when (result) {
                        is app.pocketkoan.ui.photos.PhotoEditorResult.Edited -> {
                            // The editor wrote a fresh, metadata-free copy in cache/camera.
                            // The ViewModel attaches it first, then handles the original:
                            // with "keep original shot" on, the original is attached next to
                            // the edited copy; nothing is deleted until the import succeeded.
                            vm.importEditedCapture(original = editingShotFile, edited = result.file)
                        }
                        app.pocketkoan.ui.photos.PhotoEditorResult.Original -> {
                            vm.importCapture(editingShotFile)
                        }
                        app.pocketkoan.ui.photos.PhotoEditorResult.Deleted -> {
                            runCatching { editingShotFile.delete() }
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
                    if (vm.send(rules = projectRules, forceVision = true, interaction = interaction)) attachmentError = null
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
                        if (text.isEmpty()) return@TextButton
                        val original = visible.firstOrNull { it.id == id }?.content.orEmpty()
                        if (text == original) {
                            // Nothing changed: keep the answer, just close the dialog.
                            editingId = null
                        } else if (run.running) {
                            // An answer is live: ask before stopping it (Stop also clears the
                            // queue) and never silently ignore the edit.
                            editingId = null
                            confirmStopEdit = id to text
                        } else {
                            editingId = null
                            vm.editUserMessage(
                                id,
                                text,
                                rules = projectRules,
                                interaction = interaction,
                            )
                        }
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

    confirmStopEdit?.let { (id, text) ->
        AlertDialog(
            onDismissRequest = { confirmStopEdit = null },
            containerColor = MaterialTheme.colorScheme.background,
            tonalElevation = 0.dp,
            shape = RoundedCornerShape(16.dp),
            title = { Text(stringResource(R.string.chat_edit_stop_title)) },
            text = { Text(stringResource(R.string.chat_edit_stop_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmStopEdit = null
                        vm.stopAndEditUserMessage(
                            id,
                            text,
                            rules = projectRules,
                            interaction = interaction,
                        )
                    },
                ) {
                    Text(stringResource(R.string.chat_edit_stop_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmStopEdit = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    if (showRulesEditor) {
        // The rules are the user's own file: the agent may read AGENTS.md but never write
        // it. This dialog is the one place the text changes; an empty text deletes it.
        AlertDialog(
            onDismissRequest = { showRulesEditor = false },
            containerColor = MaterialTheme.colorScheme.background,
            tonalElevation = 0.dp,
            shape = RoundedCornerShape(16.dp),
            title = { Text(stringResource(R.string.rules_editor_title)) },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.rules_editor_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    OutlinedTextField(
                        value = rulesDraft,
                        onValueChange = { rulesDraft = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 140.dp, max = 280.dp),
                        placeholder = { Text(stringResource(R.string.rules_editor_placeholder)) },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val text = rulesDraft
                        showRulesEditor = false
                        val pid = projectId
                        if (pid != null) {
                            scope.launch {
                                val saved = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val dir = container.projectDirById(pid)
                                        container.projectRules.write(dir, text)
                                        container.projectRules.read(dir)
                                    }.getOrNull()
                                }
                                if (saved != null || text.isBlank()) projectRules = saved
                            }
                        }
                    },
                ) { Text(stringResource(R.string.rules_editor_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showRulesEditor = false }) {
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

    if (showCommands) {
        app.pocketkoan.ui.chat.CommandsSheet(
            commands = vm.commands,
            onSaveList = { next -> vm.saveCommands(next) },
            onDismiss = { showCommands = false },
        )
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
 * Shares one message as plain text through the system chooser. Nothing leaves the app
 * until the user picks a target; a text too large for a transaction is reported instead
 * of crashing.
 */
internal fun shareMessageText(context: android.content.Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
        .onFailure { Toast.makeText(context, R.string.chat_share_failed, Toast.LENGTH_SHORT).show() }
}

/**
 * Scrolls to the last row that exists right now.
 *
 * `total` in the screen counts rows that are about to be composed; using it directly threw
 * `Index should be non-negative and less than itemCount` whenever a new row appeared.
 */
/**
 * Pixels still to scroll from the current layout to the true bottom of the list: the
 * distance from the bottom edge of the last item to the end of the viewport. 0 when the
 * last item is not on screen (caller has to bring it in first) or already fully visible.
 */
private fun LazyListState.remainingToEnd(): Int {
    val info = layoutInfo
    val tail = info.visibleItemsInfo.lastOrNull() ?: return 0
    if (tail.index != info.totalItemsCount - 1) return 0
    return ScrollFollow.distancePastTail(tail.offset, tail.size, info.viewportEndOffset)
}

/**
 * Scrolls to the real bottom of the chat, immediately.
 *
 * The last row can be one very tall item — a whole streamed or stored answer is a single
 * list item. `scrollToItem(last)` puts that item's TOP at the top of the viewport, which
 * lands on the beginning of the answer next to the user's question instead of its end.
 * So: make sure the last item is on screen (only if it is not), then scroll exactly the
 * rest of its height so its bottom edge sits at the end of the viewport.
 *
 * Runs under [NonCancellable]: the callers are effects keyed on the streaming length, and
 * a new chunk cancelling the previous effect between the two steps would leave the list
 * resting at the top of the answer. Reaching the bottom is always safe to finish.
 */
internal suspend fun LazyListState.scrollToEnd() {
    val last = layoutInfo.totalItemsCount - 1
    if (last < 0) return
    withContext(NonCancellable) {
        if (layoutInfo.visibleItemsInfo.none { it.index == last }) {
            scrollToItem(last)
        }
        var guard = 0
        while (guard++ < MAX_TAIL_SCROLL_STEPS) {
            val remaining = remainingToEnd()
            if (remaining <= 0) break
            if (scrollBy(remaining.toFloat()) <= 0f) break
        }
    }
}

/**
 * Animated version for the jump-to-bottom button: slides from where the reader is to the
 * true end. When the tail is already visible (the reader is inside a long answer) it
 * animates straight down by the remaining distance; from older history it first brings
 * the last item into view, then finishes at its bottom edge.
 */
internal suspend fun LazyListState.animateScrollToEnd() {
    val last = layoutInfo.totalItemsCount - 1
    if (last < 0) return
    if (layoutInfo.visibleItemsInfo.none { it.index == last }) {
        animateScrollToItem(last)
    }
    var guard = 0
    while (guard++ < MAX_TAIL_SCROLL_STEPS) {
        val remaining = remainingToEnd()
        if (remaining <= 0) break
        if (animateScrollBy(remaining.toFloat()) <= 0f) break
    }
}

/** Safety bound for the scroll-to-end loops; one pass is the normal case. */
private const val MAX_TAIL_SCROLL_STEPS = 4

/**
 * The model chip and the mode capsule: the only selectors left in the chat.
 *
 * Always one row: the model chip on the left takes what is left and ellipsizes, the
 * Chat | Work capsule stays on the right. The capsule is compact and never stretched
 * across the row; if a very large font makes it too wide, it wraps right-aligned onto a
 * second line while the chip keeps its column on the left.
 */
@Composable
private fun SelectorsRow(
    model: String,
    interaction: InteractionMode,
    onInteractionChange: (InteractionMode) -> Unit,
    onOpenModels: () -> Unit,
    animate: Boolean,
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            // No bottom padding: the mode row sits right above the field. The 48 dp
            // touch areas still include the strip under the visible pills, which is
            // what keeps the gap below them to a few dp instead of a floating row.
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 0.dp),
    ) {
        // maxWidth excludes the 12 dp side paddings: 336 dp on a 360 dp phone, 387 dp on
        // a 411 dp phone. The dock may use all but the chip's guaranteed width.
        val dockMaxWidth = modeDockMaxWidth(maxWidth.value).dp
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(modifier = Modifier.weight(1f)) {
                SelectorChip(
                    text = model.ifBlank { stringResource(R.string.settings_no_model) },
                    onClick = onOpenModels,
                    modifier = Modifier.align(Alignment.CenterStart),
                )
            }
            ModeDock(
                interaction = interaction,
                onInteractionChange = onInteractionChange,
                animate = animate,
                modifier = Modifier.widthIn(max = dockMaxWidth),
            )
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

/**
 * Plays a short pop-in for a freshly sent user message: fade, a small rise and a scale
 * from 0.92. Only the new bubble is wrapped, so history and scrolling stay still. Motion
 * respects [app.pocketkoan.ui.LocalAnimationsEnabled] via the caller's `enabled` flag.
 * [onShown] fires once the pop finished, so the caller can drop the "fresh" flag: without
 * it a lazy item scrolled out and back in replayed the animation.
 */
@Composable
private fun AppearOnce(enabled: Boolean, onShown: () -> Unit = {}, content: @Composable () -> Unit) {
    if (!enabled) {
        content()
        return
    }
    val state = remember { MutableTransitionState(false).apply { targetState = true } }
    LaunchedEffect(state.isIdle) {
        if (state.isIdle) onShown()
    }
    AnimatedVisibility(
        visibleState = state,
        enter = fadeIn(tween(220)) +
            slideInVertically(tween(260)) { it / 3 } +
            scaleIn(initialScale = 0.92f, animationSpec = tween(220)),
    ) {
        content()
    }
}
