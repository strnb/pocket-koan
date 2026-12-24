package app.pocketkoan.agent

import app.pocketkoan.api.ApiException
import app.pocketkoan.api.StreamEvent
import app.pocketkoan.api.WireFunction
import app.pocketkoan.api.WireMessage
import app.pocketkoan.api.WireToolCall
import app.pocketkoan.data.db.MessageEntity
import app.pocketkoan.api.ApiJson
import kotlinx.serialization.builtins.ListSerializer

sealed interface AgentEvent {
    data class Text(val delta: String) : AgentEvent
    data class Usage(val promptTokens: Int, val completionTokens: Int) : AgentEvent
    data class ToolStarted(val id: String, val name: String, val arguments: String) : AgentEvent
    data class ToolFinished(
        val id: String,
        val name: String,
        val ok: Boolean,
        val outputPreview: String,
    ) : AgentEvent
    data class Failed(val error: RunError) : AgentEvent
    /**
     * A new model step began; the notification shows its number before any tool runs.
     * [maxSteps] is the configured step budget, 0 when unlimited.
     */
    data class StepStarted(val step: Int, val maxSteps: Int = 0) : AgentEvent
    /**
     * Live progress for the tool [id]: its human name when it starts, then any output
     * the tool produces while it runs (currently Python's printed lines).
     */
    data class ToolProgress(val id: String, val line: String) : AgentEvent
    /** The model finished with no text and no tool call: an empty turn, not a success. */
    data object EmptyResponse : AgentEvent
    /** Chat has no tools, yet the model tried to call one and wrote no text around it. */
    data object ToolCallBlocked : AgentEvent
    data object Done : AgentEvent}

/** Short human tool name for the notification and the "Working" row. Unknown names pass through. */
internal fun toolDisplayName(name: String): String = when (name) {
    "run_python" -> "Python"
    "fetch_url", "web_search" -> "Network"
    "write_file", "edit_file", "read_file", "list_files", "search_files",
    "stat_file", "move_file", "copy_file", "delete_file" -> "Files"
    "create_docx", "create_pdf", "read_document" -> "Document"
    "view_image" -> "Image"
    else -> name
}

/**
 * Why a run stopped early. Kept as data, not a finished sentence, so the UI can
 * localize it and tests can assert on the reason.
 */
sealed interface RunError {
    data class Api(val exception: ApiException) : RunError
    data object StepLimit : RunError
}

internal fun MessageEntity.toWireMessage(): WireMessage? = when (role) {
    "user" -> WireMessage(
        role = "user",
        content = content,
        attachments = app.pocketkoan.files.StoredAttachments.decode(attachmentsJson),
    )
    "assistant" -> WireMessage(
        role = "assistant",
        content = content.ifBlank { null },
        toolCalls = toolCallsJson?.let {
            runCatching {
                ApiJson.decodeFromString(ListSerializer(WireToolCall.serializer()), it)
            }.getOrNull()
        },
    )
    "tool" -> WireMessage(role = "tool", content = content, toolCallId = toolCallId)
    else -> null
}

internal class ToolCallAccumulator {
    private data class Partial(
        var id: String? = null,
        var name: String? = null,
        val arguments: StringBuilder = StringBuilder(),
    )

    private val calls = mutableMapOf<Int, Partial>()

    fun add(delta: StreamEvent.ToolCallDelta) {
        val call = calls.getOrPut(delta.index) { Partial() }
        if (!delta.id.isNullOrBlank()) call.id = delta.id
        if (!delta.name.isNullOrBlank()) call.name = delta.name
        delta.arguments?.let { call.arguments.append(it) }
    }

    fun build(): List<WireToolCall> = calls.toSortedMap().mapNotNull { (index, partial) ->
        val name = partial.name ?: return@mapNotNull null
        WireToolCall(
            id = partial.id?.takeIf { it.isNotBlank() } ?: "call_$index",
            function = WireFunction(
                name = name,
                arguments = partial.arguments.toString().ifBlank { "{}" },
            ),
        )
    }
}
