package app.pocketkoan.agent

import app.pocketkoan.api.WireMessage

/**
 * What the model actually receives from the stored chat history.
 *
 * Work runs see the whole record, including tool calls and their results: they need it to
 * continue a multi-step task and to repair interrupted tool pairs. A chat sees only the
 * plain conversation. Tool rows, tool-call metadata and tool-only assistant steps are
 * stripped from the request (never from the database): providers reject tool messages that
 * come without tool definitions, and old calls would invite the model to keep calling tools
 * it does not have in Chat mode.
 */
internal object ChatHistory {

    fun forRequest(
        messages: List<WireMessage>,
        interaction: InteractionMode,
    ): List<WireMessage> {
        if (interaction != InteractionMode.CHAT) return messages
        return messages.mapNotNull { message ->
            when (message.role) {
                "tool" -> null
                "assistant" -> {
                    val text = message.content?.takeIf { it.isNotBlank() }
                    if (text == null) {
                        null
                    } else {
                        message.copy(content = text, toolCalls = null)
                    }
                }
                else -> message
            }
        }
    }
}
