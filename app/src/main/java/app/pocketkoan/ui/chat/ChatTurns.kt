package app.pocketkoan.ui.chat

import app.pocketkoan.data.db.MessageEntity

/**
 * Which stored questions still have no final model answer.
 *
 * A turn is answered only by an assistant message with text and no pending tool calls:
 * a tool result or a mid-turn narration before another tool call does not finish it.
 * Used by the chat feed to explain a crashed run even when its last stored row is a
 * `tool` result, and to mark older unanswered questions after a queued turn was answered.
 */
object ChatTurns {

    fun isFinalAnswer(message: MessageEntity): Boolean =
        message.role == "assistant" &&
            message.toolCallsJson.isNullOrBlank() &&
            message.content.isNotBlank()

    /** Ids of user messages that have no final answer before the next user message or the end. */
    fun unansweredUserIds(messages: List<MessageEntity>): Set<String> {
        val result = LinkedHashSet<String>()
        var pendingUser: String? = null
        for (message in messages) {
            when (message.role) {
                "user" -> {
                    pendingUser?.let { result += it }
                    pendingUser = message.id
                }
                "assistant" -> if (isFinalAnswer(message)) pendingUser = null
                // Tool results never close a turn; only the model's final text does.
            }
        }
        pendingUser?.let { result += it }
        return result
    }

    /** True when the newest stored question is still waiting for a final answer. */
    fun lastTurnUnanswered(messages: List<MessageEntity>): Boolean {
        val lastUser = messages.lastOrNull { it.role == "user" } ?: return false
        return lastUser.id in unansweredUserIds(messages)
    }
}
