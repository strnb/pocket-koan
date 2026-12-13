package app.pocketkoan.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pocketkoan.AppContainer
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
    private var draftFlush: Job? = null

    init {
        viewModelScope.launch {
            container.drafts.get(sessionId)?.let { draft ->
                draftText = draft.text
                attachments = draft.attachments
            }
            draftLoaded = true
        }
    }

    /** Called on every keystroke; the write is debounced. */
    fun updateDraft(text: String) {
        draftText = text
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
            saveDraftNow()
        }
        return refused
    }

    fun removeAttachment(attachment: Attachment) {
        attachments = attachments - attachment
        saveDraftNow()
    }

    fun moveAttachment(from: Int, to: Int) {
        if (from !in attachments.indices || to !in attachments.indices) return
        val next = attachments.toMutableList()
        val item = next.removeAt(from)
        next.add(to, item)
        attachments = next
        saveDraftNow()
    }

    fun clearAttachments() {
        attachments = emptyList()
        saveDraftNow()
    }

    /** Writes the draft now; used on `onStop` and before navigation. */
    fun flushDraft() {
        saveDraftNow()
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
        draftFlush?.cancel()
        draftFlush = viewModelScope.launch { persistDraft() }
    }

    private suspend fun persistDraft() {
        if (!draftLoaded) return
        // The user can turn draft saving off; the text still survives rotation in memory,
        // but nothing new is written and existing drafts are left as they were.
        if (!container.settings.draftAutoSave) return
        runCatching {
            container.drafts.save(
                sessionId = sessionId,
                text = draftText,
                attachments = stored(),
            )
        }
    }

    private fun stored(): List<StoredAttachment> {
        val existing = StoredAttachments.fromAttachments(attachments)
        // Order is the list order, always: UI, Room and the request must agree.
        return existing.mapIndexed { index, item -> item.copy(order = index) }
    }

    /**
     * Sends the draft. The draft is cleared only after the message and its attachments are
     * stored durably by [app.pocketkoan.agent.AgentRuns]; a failed start keeps it.
     */
    fun send(
        mode: app.pocketkoan.agent.AgentMode = app.pocketkoan.agent.AgentMode.BUILD,
        rules: String? = null,
        forceVision: Boolean = false,
    ): Boolean {
        val text = draftText
        val files = attachments
        val started = container.runs.send(
            sessionId = sessionId,
            text = text,
            attachments = files,
            mode = mode,
            rules = rules,
            forceVision = forceVision,
            // The stored draft is removed once the question row is committed, not here: a
            // crash in between used to lose both the message and the draft.
            onStored = { viewModelScope.launch { container.drafts.clear(sessionId) } },
        )
        if (started) {
            // The screen clears at once; the disk copy survives until the insert lands.
            draftText = ""
            attachments = emptyList()
            draftJob?.cancel()
        }
        return started
    }

    fun retry() = container.runs.retry(sessionId)

    fun stop() = container.runs.stop(sessionId)

    /**
     * Regenerates the last answer: the previous reply is dropped, the question stays.
     * Sending the same text again would duplicate the question in history.
     */
    fun retryLastAnswer() {
        // Dropping rows while a turn is live would delete the step it already wrote and
        // leave the answer describing a history the model never saw.
        if (run.value.running) return
        viewModelScope.launch {
            if (container.sessions.dropLastAnswer(sessionId)) {
                container.runs.retry(sessionId)
            }
        }
    }

    /** Edits a user message and everything after it is discarded before the new run. */
    fun editUserMessage(messageId: String, text: String) {
        if (run.value.running) return
        viewModelScope.launch {
            container.sessions.updateContent(messageId, text)
            container.sessions.deleteAfter(sessionId, messageId)
            container.runs.retry(sessionId)
        }
    }

    override fun onCleared() {
        // The draft is written on ON_STOP and on every edit, so there is nothing to force
        // here. `runBlocking` on the main thread was a visible freeze when leaving the chat.
        draftJob?.cancel()
        super.onCleared()
    }

    private companion object {
        const val DRAFT_DEBOUNCE_MS = 400L
    }
}
