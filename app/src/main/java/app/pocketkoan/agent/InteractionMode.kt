package app.pocketkoan.agent

/**
 * Whether a chat can use tools at all.
 *
 * [CHAT] is an ordinary conversation: the model is offered no tools and any tool call it
 * returns anyway is ignored. [WORK] runs the agent with the tools its [ToolAccess] and
 * [AgentMode] allow. Kept separate from [AgentMode]: Plan and Build still choose how the
 * agent works, while this chooses whether it works with tools or simply answers.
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
