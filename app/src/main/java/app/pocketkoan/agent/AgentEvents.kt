package app.pocketkoan.agent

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
    data class Failed(val message: String) : AgentEvent
    data object Done : AgentEvent
}

internal fun MessageEntity.toWireMessage(): WireMessage? = when (role) {
    "user" -> WireMessage(role = "user", content = content)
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
