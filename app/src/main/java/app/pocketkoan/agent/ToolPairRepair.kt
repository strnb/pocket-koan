package app.pocketkoan.agent

import app.pocketkoan.api.WireMessage

/**
 * OpenAI-compatible APIs reject a request where an assistant `tool_calls` entry is
 * not followed by a matching `tool` message. A run stopped in the middle of a tool
 * call leaves exactly that in Room, so history is repaired before it is sent.
 */
internal object ToolPairRepair {

    private const val INTERRUPTED = "ERROR: the previous run stopped before this tool finished"

    fun repair(messages: List<WireMessage>): List<WireMessage> {
        val result = ArrayList<WireMessage>(messages.size)
        var index = 0

        while (index < messages.size) {
            val message = messages[index]

            if (message.role != "assistant" || message.toolCalls.isNullOrEmpty()) {
                // A tool result without a preceding call is rejected as well.
                if (message.role != "tool") result += message
                index++
                continue
            }

            result += message
            val answers = HashMap<String, WireMessage>()
            var lookahead = index + 1
            while (lookahead < messages.size && messages[lookahead].role == "tool") {
                val answer = messages[lookahead]
                answer.toolCallId?.let { id -> answers.putIfAbsent(id, answer) }
                lookahead++
            }

            for (call in message.toolCalls) {
                result += answers[call.id] ?: WireMessage(
                    role = "tool",
                    content = INTERRUPTED,
                    toolCallId = call.id,
                )
            }
            index = lookahead
        }

        return result
    }
}
