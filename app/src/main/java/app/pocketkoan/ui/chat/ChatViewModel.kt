package app.pocketkoan.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pocketkoan.AppContainer
import app.pocketkoan.agent.InteractionMode
import app.pocketkoan.agent.LocalReason
import app.pocketkoan.agent.RunFailure
import app.pocketkoan.agent.RunState
import app.pocketkoan.data.CommandStore
import app.pocketkoan.data.db.MessageEntity
import app.pocketkoan.tools.SlashCommand
import app.pocketkoan.tools.SlashCommandRules
import app.pocketkoan.files.Attachment
import app.pocketkoan.files.AttachmentPolicy
import app.pocketkoan.files.StoredAttachment
import app.pocketkoan.files.StoredAttachments
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Thin view over an app-wide run. The request itself lives in [AppContainer.runs], so
 * leaving this screen no longer cancels it.
 */
class ChatViewModel(
    private val container: AppContainer,
    private val sessionId: String,
) : ViewModel() {

    val run: StateFlow<RunState> = container.runs.state(sessionId)

    /** Messages typed during a run; they go out when the current turn finishes. */
    val queued: StateFlow<List<app.pocketkoan.agent.QueuedTurn>> =
        container.runs.queued(sessionId)

    fun removeQueued(id: Int) = container.runs.removeQueued(sessionId, id)

    /** Moves a waiting message one place earlier in the shared queue. */
    fun moveQueuedUp(id: Int) = container.runs.moveQueuedUp(sessionId, id)

    /**
     * Slash commands of this chat's project (`.koan/commands.json`). Personal presets:
     * they are expanded on Send and never shown to the model as tools.
     */
    var commands by mutableStateOf<List<SlashCommand>>(emptyList())
        private set

    /**
     * True after the first load attempt. Send waits for this moment: expanding `/name`
     * before the file is read would send the literal `/name args` to the model.
     */
    var commandsLoaded by mutableStateOf(false)
        private set

    private var commandStore: CommandStore? = null

    private suspend fun commandStore(): CommandStore? {
        commandStore?.let { return it }
        val projectId = runCatching { container.sessions.get(sessionId)?.projectId }.getOrNull()
            ?: return null
        val store = runCatching { CommandStore(container.projectDirById(projectId)) }.getOrNull()
            ?: return null
        commandStore = store
        return store
    }

    fun reloadCommands() {
        viewModelScope.launch {
            val store = commandStore()
            if (store != null) {
                commands = withContext(Dispatchers.IO) { store.load() }
            }
            // Even when the project could not be read, typing must not stay blocked: the
            // text goes out literally and the next open retries the load.
            commandsLoaded = true
        }
    }

    /** Saves the edited list; false when the file could not be written. */
    suspend fun saveCommands(list: List<SlashCommand>): Boolean {
        val store = commandStore() ?: return false
        val saved = withContext(Dispatchers.IO) { store.save(list) }
        if (saved) commands = withContext(Dispatchers.IO) { store.load() }
        return saved
    }

    val messages: Flow<List<MessageEntity>> = container.sessions.observeMessages(sessionId)

    /**
     * The unfinished message of this chat, text and attachments.
     *
     * It lives in Room, not in the composable and not only in this ViewModel: a draft must
     * survive leaving the chat and process death, and the attachments are files.
     */
    var draftText by mutableStateOf("")
        private set

    var attachments by mutableStateOf<List<Attachment>>(emptyList())
        private set

    /** True until the stored draft has been read, so the field does not flash empty. */
    var draftLoaded by mutableStateOf(false)
        private set

    /**
     * Optimistic text of a message being edited: the bubble shows it at once, before and
     * while Room emits the updated row. Cleared by the messages collector below as soon as
     * the stored row matches (or the row is gone).
     */
    var pendingEdit by mutableStateOf<Pair<String, String>?>(null)
        private set

    /** Set when saving an edit failed so the screen can show one toast. The user's old
     * message and the answers after it are untouched in that case.
     */
    var editError by mutableStateOf(false)
        private set

    fun consumeEditError() {
        editError = false
    }

    /**
     * Set when Retry, Edit-resend or Regenerate could not start because another chat is
     * still answering. The screen shows one short toast; nothing is lost.
     */
    var retryBlocked by mutableStateOf(false)
        private set

    fun consumeRetryBlocked() {
        retryBlocked = false
    }

    /** The vision choice of the last send, reused when retrying a turn that never started. */
    private var lastSendForceVision = false

    /** Why the last camera/editor capture did not become an attachment; null when fine. */
    var captureError by mutableStateOf<CaptureError?>(null)
        private set

    fun consumeCaptureError() {
        captureError = null
    }

    enum class CaptureError { IMPORT_FAILED, LIMIT_REACHED }

    private var draftJob: Job? = null

    /** The user changed the composer before the stored draft finished loading. */
    private var draftTouched = false

    /** Local changes not yet handed to the repository's app-wide writer. */
    private var draftDirty = false

    /** Draft-store generation this screen knows about; older saves are dropped. */
    private var draftEpoch = container.drafts.epoch()

    init {
        reloadCommands()
        // A restored queue may have waited for a key or model; opening the chat retries it.
        if (queued.value.isNotEmpty()) container.runs.resumeQueued(sessionId)
        // Subscribe before the first read so a clear-all that lands mid-load is seen.
        viewModelScope.launch {
            container.drafts.clearedAll.collect { onAllDraftsCleared() }
        }
        // Drops the optimistic edit overlay once the stored message carries the new text.
        viewModelScope.launch {
            container.sessions.observeMessages(sessionId).collect { list ->
                val pending = pendingEdit ?: return@collect
                val (id, newText) = pending
                val row = list.firstOrNull { it.id == id }
                if (row == null || row.content == newText) pendingEdit = null
            }
        }
        viewModelScope.launch {
            val epochAtStart = draftEpoch
            var storedDraft = runCatching { container.drafts.get(sessionId) }.getOrNull()
            // Process died after the question was committed but before the draft row was
            // deleted: the copy matches the last sent message and is not newer than it.
            // Drop it instead of resurrecting an already-sent message in the composer.
            if (storedDraft != null && alreadySent(storedDraft)) {
                container.drafts.clearIfNotNewerThan(sessionId, storedDraft.updatedAt)
                storedDraft = null
            }
            if (draftEpoch == epochAtStart && !draftTouched) {
                if (storedDraft != null) {
                    draftText = storedDraft.text
                    attachments = storedDraft.attachments
                }
            }
            draftLoaded = true
            if (draftTouched) {
                // The user already started typing while Room was loading: that text wins
                // and is saved now, not replaced by the older stored draft.
                draftJob?.cancel()
                draftJob = null
                persistDraft()
            }
        }
    }

    /** True when the stored draft is an older copy of the chat's last committed user message. */
    private suspend fun alreadySent(draft: app.pocketkoan.data.Draft): Boolean {
        if (draft.updatedAt <= 0L) return false
        val last = container.sessions.recentHistory(sessionId)
            .lastOrNull { it.role == "user" } ?: return false
        if (last.createdAt < draft.updatedAt) return false
        if (last.content != draft.text) return false
        val sentFiles = StoredAttachments.decode(last.attachmentsJson).map { it.path to it.name }
        val draftFiles = StoredAttachments.fromAttachments(draft.attachments).map { it.path to it.name }
        return sentFiles == draftFiles
    }

    /** Called on every keystroke; the write is debounced. */
    fun updateDraft(text: String) {
        draftText = text
        draftTouched = true
        draftDirty = true
        scheduleDraftSave()
    }

    /**
     * Adds one attachment, or refuses when the message is full.
     *
     * `AttachmentPolicy.MAX_ATTACHMENTS` existed but nothing read it, so the file picker
     * could add past the limit and inflate the request. Returns false when it was refused.
     */
    fun addAttachment(attachment: Attachment): Boolean {
        if (AttachmentPolicy.attachmentLimitReached(attachments.size)) return false
        attachments = attachments + attachment
        markDraftChanged()
        saveDraftNow()
        return true
    }

    /**
     * Imports a camera capture into the chat's project and stages it as an attachment.
     *
     * Runs on [viewModelScope], so rotating or leaving the screen right after the shot no
     * longer cancels the copy; the project comes from the session, not from screen state
     * that is still null after a recreation. The temp source is deleted only after the
     * file was imported AND accepted into the draft: a failed import or a full draft used
     * to delete the only copy of the photo.
     */
    fun importCapture(file: java.io.File) {
        viewModelScope.launch {
            val error = importAndStage(file)
            if (error != null) {
                captureError = error
                return@launch
            }
            deleteQuietly(file)
        }
    }

    /**
     * Applies the photo editor's "Apply": the edited copy is attached first; only after
     * that succeeds is the original capture removed. On failure nothing is deleted, so
     * the user's photo is never lost.
     */
    fun importEditedCapture(original: java.io.File, edited: java.io.File) {
        viewModelScope.launch {
            val editedError = importAndStage(edited)
            if (editedError != null) {
                captureError = editedError
                return@launch
            }
            deleteQuietly(edited)
            deleteQuietly(original)
        }
    }

    /** Copies [file] into uploads and adds it to the draft; null on success. */
    private suspend fun importAndStage(file: java.io.File): CaptureError? {
        val projectId = runCatching { container.sessions.get(sessionId)?.projectId }.getOrNull()
            ?: return CaptureError.IMPORT_FAILED
        val root = container.projectDirById(projectId)
        val added = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                container.attachments.importFile(file, root, displayName = file.name)
            }.getOrNull()
        } ?: return CaptureError.IMPORT_FAILED
        if (!addAttachment(added)) {
            // Roll the upload copy back so a refused staging does not leave orphans.
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { java.io.File(root, added.relativePath).delete() }
            }
            return CaptureError.LIMIT_REACHED
        }
        return null
    }

    private suspend fun deleteQuietly(file: java.io.File) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { file.delete() }
        }
    }

    /** Adds what fits and returns how many were refused. */
    fun addAttachments(list: List<Attachment>): Int {
        val room = (AttachmentPolicy.MAX_ATTACHMENTS - attachments.size).coerceAtLeast(0)
        val accepted = list.take(room)
        val refused = list.size - accepted.size
        if (accepted.isNotEmpty()) {
            attachments = attachments + accepted
            markDraftChanged()
            saveDraftNow()
        }
        return refused
    }

    fun removeAttachment(attachment: Attachment) {
        attachments = attachments - attachment
        markDraftChanged()
        saveDraftNow()
    }

    fun moveAttachment(from: Int, to: Int) {
        if (from !in attachments.indices || to !in attachments.indices) return
        val next = attachments.toMutableList()
        val item = next.removeAt(from)
        next.add(to, item)
        attachments = next
        markDraftChanged()
        saveDraftNow()
    }

    fun clearAttachments() {
        attachments = emptyList()
        markDraftChanged()
        saveDraftNow()
    }

    /** Writes the draft now; used on `onStop` and before navigation. */
    fun flushDraft() {
        saveDraftNow()
    }

    private fun markDraftChanged() {
        draftTouched = true
        draftDirty = true
    }

    private fun scheduleDraftSave() {
        draftJob?.cancel()
        draftJob = viewModelScope.launch {
            delay(DRAFT_DEBOUNCE_MS)
            persistDraft()
        }
    }

    private fun saveDraftNow() {
        draftJob?.cancel()
        draftJob = null
        persistDraft()
    }

    /**
     * Hands the current snapshot to [app.pocketkoan.data.DraftRepository]'s app-wide
     * writer. Nothing here waits for the disk or dies with `viewModelScope`.
     */
    private fun persistDraft() {
        // Before the stored draft is read only a touched composer may be written; saving an
        // untouched empty state would delete the draft that is still loading.
        if (!draftLoaded && !draftTouched) return
        if (!draftDirty) return
        draftDirty = false
        container.drafts.submit(
            sessionId = sessionId,
            text = draftText,
            attachments = stored(),
            epoch = draftEpoch,
        )
    }

    private fun stored(): List<StoredAttachment> {
        val existing = StoredAttachments.fromAttachments(attachments)
        // Order is the list order, always: UI, Room and the request must agree.
        return existing.mapIndexed { index, item -> item.copy(order = index) }
    }

    /** "Clear all drafts" in Settings: drop the composer and forget pending saves. */
    private fun onAllDraftsCleared() {
        draftEpoch = container.drafts.epoch()
        draftJob?.cancel()
        draftJob = null
        draftText = ""
        attachments = emptyList()
        draftTouched = false
        draftDirty = false
    }

    /**
     * Sends the draft. The draft is cleared only after the message and its attachments are
     * stored durably by [app.pocketkoan.agent.AgentRuns]; a failed start keeps it. A turn
     * that has to wait in the queue is cleared once the queue file has it on disk.
     */
    fun send(
        rules: String? = null,
        forceVision: Boolean = false,
        interaction: InteractionMode = InteractionMode.WORK,
        stepLimit: Int = container.settings.agentStepLimit,
    ): Boolean {
        // `/name args` becomes the command's full prompt before the message is stored, so
        // the model only ever sees ordinary user text. Unknown commands pass unchanged.
        val text = SlashCommandRules.apply(draftText, commands)
        val files = attachments
        lastSendForceVision = forceVision
        // Anything submitted after this point is input typed after pressing Send and must
        // survive the cleanup of the draft that is being sent now.
        val sentTicket = container.drafts.ticket()
        val sentAt = System.currentTimeMillis()
        val clearSentDraft = {
            container.drafts.clearIfNotSavedSince(sessionId, sentTicket)
        }
        val started = container.runs.send(
            sessionId = sessionId,
            text = text,
            attachments = files,
            rules = rules,
            forceVision = forceVision,
            // The stored draft is removed once the question row is committed, not here: a
            // crash in between used to lose both the message and the draft.
            onStored = { clearSentDraft() },
            // A queued turn is just as sent once its queue entry is durably on disk.
            onQueued = { clearSentDraft() },
            interaction = interaction,
            sentAt = sentAt,
            stepLimit = stepLimit,
        )
        if (started) {
            // The screen clears at once; the disk copy survives until the durable callback.
            draftText = ""
            attachments = emptyList()
            draftJob?.cancel()
            draftJob = null
            draftTouched = false
            draftDirty = false
        }
        return started
    }

    /**
     * Retry of the last attempt. Two very different situations share the button:
     * - the run started but failed later: the question is already stored, so re-run the
     *   history with the chosen mode, rules and step limit;
     * - the run never started because the key or model was missing: nothing was stored
     *   (the composer kept the draft). Re-running the history then would answer an older
     *   question, so the kept draft is sent again instead. With an empty composer a queued
     *   turn waiting on credentials is simply retried.
     */
    fun retry(
        rules: String? = null,
        interaction: InteractionMode? = null,
        stepLimit: Int? = null,
    ): Boolean {
        val neverStarted = isRetryOfUnstartedRun(run.value.error)
        if (neverStarted) {
            if (draftText.isNotBlank() || attachments.isNotEmpty()) {
                return send(
                    rules = rules,
                    forceVision = lastSendForceVision,
                    interaction = interaction ?: container.settings.interactionMode,
                    stepLimit = stepLimit ?: container.settings.agentStepLimit,
                )
            }
            container.runs.resumeQueued(sessionId)
            return false
        }
        val started = container.runs.retry(sessionId, choiceOrNull(rules, interaction, stepLimit))
        if (!started) retryBlocked = true
        return started
    }

    private fun choiceOrNull(
        rules: String?,
        interaction: InteractionMode?,
        stepLimit: Int?,
    ): app.pocketkoan.agent.TurnChoice? =
        if (interaction != null) {
            app.pocketkoan.agent.TurnChoice(
                rules = rules,
                interaction = interaction,
                stepLimit = stepLimit ?: container.settings.agentStepLimit,
            )
        } else {
            null
        }

    fun stop() = container.runs.stop(sessionId)

    /**
     * Regenerates the last answer: the previous reply is dropped, the question stays.
     * Sending the same text again would duplicate the question in history.
     */
    fun retryLastAnswer(
        rules: String? = null,
        interaction: InteractionMode? = null,
        stepLimit: Int? = null,
    ) {
        // Dropping rows while a turn is live would delete the step it already wrote and
        // leave the answer describing a history the model never saw.
        if (run.value.running) return
        viewModelScope.launch {
            if (container.sessions.dropLastAnswer(sessionId)) {
                if (!container.runs.retry(sessionId, choiceOrNull(rules, interaction, stepLimit))) {
                    retryBlocked = true
                }
            }
        }
    }

    /**
     * Edits a user message and drops everything after it, then re-runs the chat so the
     * model receives the new instruction. The bubble shows the new text at once.
     *
     * Does nothing while a run is active: the screen must first ask whether to stop the
     * run and call [stopAndEditUserMessage]. That silent `return` was why an edit during
     * a long answer looked like the dialog simply ignored the user.
     */
    fun editUserMessage(
        messageId: String,
        text: String,
        rules: String? = null,
        interaction: InteractionMode? = null,
        stepLimit: Int? = null,
    ) {
        val replacement = text.trim()
        if (replacement.isEmpty()) return
        if (run.value.running) return
        applyEdit(messageId, replacement, rules, interaction, stepLimit)
    }

    /**
     * Stops the current answer (clearing the queue, as Stop always does), waits for the
     * run to unwind and then applies the edit and starts the new run.
     */
    fun stopAndEditUserMessage(
        messageId: String,
        text: String,
        rules: String? = null,
        interaction: InteractionMode? = null,
        stepLimit: Int? = null,
    ) {
        val replacement = text.trim()
        if (replacement.isEmpty()) return
        container.runs.stop(sessionId)
        viewModelScope.launch {
            if (run.value.running) run.first { !it.running }
            applyEdit(messageId, replacement, rules, interaction, stepLimit)
        }
    }

    private fun applyEdit(
        messageId: String,
        replacement: String,
        rules: String?,
        interaction: InteractionMode?,
        stepLimit: Int?,
    ) {
        viewModelScope.launch {
            pendingEdit = messageId to replacement
            val saved = runCatching {
                container.sessions.editUserMessage(sessionId, messageId, replacement)
            }.getOrDefault(false)
            if (!saved) {
                pendingEdit = null
                editError = true
                return@launch
            }
            val choice = app.pocketkoan.agent.TurnChoice(
                rules = rules,
                interaction = interaction ?: container.settings.interactionMode,
                stepLimit = stepLimit ?: container.settings.agentStepLimit,
            )
            // The transaction is committed, so AgentLoop reads the history with the new
            // text and without the old answer.
            if (!container.runs.retry(sessionId, choice)) retryBlocked = true
        }
    }

    override fun onCleared() {
        // Hand the last snapshot to the app-wide writer before this scope dies: the disk
        // write no longer depends on viewModelScope, and nothing blocks the main thread.
        draftJob?.cancel()
        draftJob = null
        persistDraft()
        super.onCleared()
    }

    private companion object {
        const val DRAFT_DEBOUNCE_MS = 400L
    }
}

/**
 * True when the last attempt never started (no key or no model) and stored nothing:
 * Retry must resend the kept draft instead of re-running older history.
 */
internal fun isRetryOfUnstartedRun(failure: RunFailure?): Boolean {
    val local = failure as? RunFailure.Local ?: return false
    return local.reason == LocalReason.NO_KEY || local.reason == LocalReason.NO_MODEL
}
