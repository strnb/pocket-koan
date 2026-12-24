package app.pocketkoan.agent

/**
 * Whether a chat can use tools at all.
 *
 * [CHAT] is an ordinary conversation: the model is offered no tools and any tool call it
 * returns anyway is ignored. [WORK] runs the agent with the tools its [ToolAccess]
 * allows; the old Plan/Build split is gone, so Work is always the full agent.
 */
enum class InteractionMode {
    CHAT,
    WORK,
    ;

    val storageValue: String
        get() = if (this == CHAT) "chat" else "work"

    companion object {
        fun from(value: String?): InteractionMode =
            if (value == CHAT.storageValue) CHAT else WORK
    }
}
