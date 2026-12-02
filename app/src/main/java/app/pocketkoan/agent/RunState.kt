package app.pocketkoan.agent

/** Tool call as the UI shows it: while running, then with its result. */
data class ToolRun(
    val id: String,
    val name: String,
    val arguments: String,
    val status: ToolStatus,
    val output: String = "",
) {
    enum class ToolStatus { RUNNING, DONE, FAILED }
}

/** Why a run stopped early, kept as data so the UI can localize it. */
sealed interface RunFailure {
    data class Api(val error: RunError) : RunFailure
    data class Local(val reason: LocalReason) : RunFailure
    data class Unexpected(val throwable: Throwable) : RunFailure
}

enum class LocalReason { NO_KEY, NO_MODEL }

/**
 * Live state of one chat run. It lives in the app container, not in a ViewModel, so
 * leaving the chat screen does not cancel the request.
 */
data class RunState(
    val running: Boolean = false,
    val streaming: String = "",
    val tools: List<ToolRun> = emptyList(),
    val error: RunFailure? = null,
    /** Epoch millis when the user pressed send; the header timer counts from here. */
    val startedAt: Long = 0L,
)
