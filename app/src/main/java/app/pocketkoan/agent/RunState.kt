package app.pocketkoan.agent

/** Tool call as the UI shows it: while running, then with its result. */
data class ToolRun(
    val id: String,
    val name: String,
    val arguments: String,
    val status: ToolStatus,
    val output: String = "",
    /** Epoch millis when the call started; 0 when not measured. */
    val startedAt: Long = 0L,
    /** How long the call took in millis; 0 until it finishes or when not measured. */
    val durationMs: Long = 0L,
) {
    enum class ToolStatus { RUNNING, DONE, FAILED }
}

/** Why a run stopped early, kept as data so the UI can localize it. */
sealed interface RunFailure {
    data class Api(val error: RunError) : RunFailure
    data class Local(val reason: LocalReason) : RunFailure
    data class Unexpected(val throwable: Throwable) : RunFailure
}

enum class LocalReason { NO_KEY, NO_MODEL, EMPTY_RESPONSE, TOOLS_OFF_IN_CHAT }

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
    /**
     * True once a run has ended in this process, successfully or not. The screen uses it
     * to tell "the app died mid-run" (no run here, last row is a question) from "this run
     * just finished and the answer is one frame away from the database".
     */
    val finished: Boolean = false,
    /** The user pressed Stop themselves, so the screen must not blame a crash. */
    val stoppedByUser: Boolean = false,
    /** Number of the model step currently running; 0 before the first one starts. */
    val step: Int = 0,
    /** Step budget of this run, 0 when unlimited; the "Шаг N из M" label uses it. */
    val stepLimit: Int = 0,
    /** Human name of the last tool that started, e.g. "Python"; null before any tool. */
    val stepLabel: String? = null,
    /** Newest meaningful progress line, e.g. the last line printed by Python. */
    val progressLine: String? = null,
    /** What the run is doing right now; drives the phase word in the status row. */
    val phase: RunPhase = RunPhase.THINKING,
    /** Epoch millis of the last event the run reported; heartbeat silence counts from here. */
    val lastEventAt: Long = 0L,
    /** When the current model step began (epoch millis); 0 before the first step. */
    val stepStartedAt: Long = 0L,
    /** When the first streamed text of the current step arrived; 0 until then. */
    val firstTokenAt: Long = 0L,
    /** Characters of text streamed in the current step; live speed is estimated from it. */
    val streamedChars: Int = 0,
    /** When the tool currently running started (epoch millis); 0 outside a tool. */
    val toolStartedAt: Long = 0L,
)
