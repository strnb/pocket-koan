package app.pocketkoan.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pocketkoan.AppContainer
import app.pocketkoan.agent.InteractionMode
import app.pocketkoan.agent.RunState
import app.pocketkoan.data.db.MessageEntity
import app.pocketkoan.files.Attachment
import app.pocketkoan.files.AttachmentPolicy
import app.pocketkoan.files.StoredAttachment
import app.pocketkoan.files.StoredAttachments
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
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

    private var draftJob: Job? = null

    /** The user changed the composer before the stored draft finished loading. */
    private var draftTouched = false

    /** Local changes not yet handed to the repository's app-wide writer. */
    private var draftDirty = false

    /** Draft-store generation this screen knows about; older saves are dropped. */
    private var draftEpoch = container.drafts.epoch()

    init {
        // A restored queue may have waited for a key or model; opening the chat retries it.
        if (queued.value.isNotEmpty()) container.runs.resumeQueued(sessionId)
        // Subscribe before the first read so a clear-all that lands mid-load is seen.
        viewModelScope.launch {
            container.drafts.clearedAll.collect { onAllDraftsCleared() }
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
        // The user can turn draft saving off; the text still survives rotation in memory,
        // but nothing new is written and existing drafts are left as they were.
        if (!container.settings.draftAutoSave) return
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
        mode: app.pocketkoan.agent.AgentMode = app.pocketkoan.agent.AgentMode.BUILD,
        rules: String? = null,
        forceVision: Boolean = false,
        interaction: InteractionMode = InteractionMode.WORK,
    ): Boolean {
        val text = draftText
        val files = attachments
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
            mode = mode,
            rules = rules,
            forceVision = forceVision,
            // The stored draft is removed once the question row is committed, not here: a
            // crash in between used to lose both the message and the draft.
            onStored = { clearSentDraft() },
            // A queued turn is just as sent once its queue entry is durably on disk.
            onQueued = { clearSentDraft() },
            interaction = interaction,
            sentAt = sentAt,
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

    /** Retry follows the mode currently shown on the screen; without one, the last run's. */
    fun retry(
        mode: app.pocketkoan.agent.AgentMode? = null,
        rules: String? = null,
        interaction: InteractionMode? = null,
    ) = container.runs.retry(sessionId, choiceOrNull(mode, rules, interaction))

    private fun choiceOrNull(
        mode: app.pocketkoan.agent.AgentMode?,
        rules: String?,
        interaction: InteractionMode?,
    ): app.pocketkoan.agent.TurnChoice? =
        if (mode != null && interaction != null) {
            app.pocketkoan.agent.TurnChoice(mode, rules, interaction)
        } else {
            null
        }

    fun stop() = container.runs.stop(sessionId)

    /**
     * Regenerates the last answer: the previous reply is dropped, the question stays.
     * Sending the same text again would duplicate the question in history.
     */
    fun retryLastAnswer(
        mode: app.pocketkoan.agent.AgentMode? = null,
        rules: String? = null,
        interaction: InteractionMode? = null,
    ) {
        // Dropping rows while a turn is live would delete the step it already wrote and
        // leave the answer describing a history the model never saw.
        if (run.value.running) return
        viewModelScope.launch {
            if (container.sessions.dropLastAnswer(sessionId)) {
                container.runs.retry(sessionId, choiceOrNull(mode, rules, interaction))
            }
        }
    }

    /** Edits a user message and everything after it is discarded before the new run. */
    fun editUserMessage(
        messageId: String,
        text: String,
        mode: app.pocketkoan.agent.AgentMode? = null,
        rules: String? = null,
        interaction: InteractionMode? = null,
    ) {
        if (run.value.running) return
        val choice = choiceOrNull(mode, rules, interaction)
        viewModelScope.launch {
            container.sessions.updateContent(messageId, text)
            container.sessions.deleteAfter(sessionId, messageId)
            container.runs.retry(sessionId, choice)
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
