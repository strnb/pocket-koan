package app.pocketkoan.agent

/**
 * How much the agent may do to the phone.
 *
 * The app's sandbox already limits what any tool can reach; this setting limits what the
 * model is *offered*, so a read-only chat cannot rewrite a project by accident.
 */
enum class ToolAccess {
    /** Browse only: list, read, stat, search, image info. No writes, no Python. */
    READ_ONLY,

    /** Default. Everything that changes files in the project, but no destructive moves. */
    PROJECT,

    /** Adds deleting and moving files. The only level that can lose data. */
    FULL,
    ;

    val storageValue: String
        get() = when (this) {
            READ_ONLY -> "read"
            PROJECT -> "project"
            FULL -> "full"
        }

    companion object {
        fun from(value: String?): ToolAccess = when (value) {
            "read" -> READ_ONLY
            "full" -> FULL
            else -> PROJECT
        }
    }
}

/** Tools that never change anything. */
val READ_ONLY_TOOLS = setOf(
    "list_files",
    "read_file",
    "stat_file",
    "search_files",
    "view_image",
    "read_document",
)

/** Tools that change the project folder. */
val WRITE_TOOLS = setOf(
    "write_file",
    "edit_file",
    "create_docx",
    "create_pdf",
    "run_python",
    "copy_file",
)

/** Tools that can destroy data; only [ToolAccess.FULL] offers them. */
val DESTRUCTIVE_TOOLS = setOf("delete_file", "move_file")

/**
 * The tool names allowed at one access level. Network tools are filtered separately, so
 * an access level never silently turns the network on.
 */
fun allowedTools(access: ToolAccess): Set<String> = when (access) {
    ToolAccess.READ_ONLY -> READ_ONLY_TOOLS
    ToolAccess.PROJECT -> READ_ONLY_TOOLS + WRITE_TOOLS
    ToolAccess.FULL -> READ_ONLY_TOOLS + WRITE_TOOLS + DESTRUCTIVE_TOOLS
}

/**
 * Plan mode gets read-only tools only. It used to include `run_python`, but Python runs
 * in the app process with the project folder as its working directory: it could write
 * and delete files no matter what `ToolAccess` allowed, so a "plan" could quietly edit
 * the project. A plan that needs an exact computed number says so and leaves the
 * calculation to Build.
 */
val PLAN_TOOLS: Set<String> = READ_ONLY_TOOLS

/**
 * The single rule for whether a tool may be offered and executed.
 *
 * It is used twice on purpose: once to build the tool list sent to the model, and once
 * again when a call comes back. A model can name a tool it was never offered, so trusting
 * the list alone is not enough.
 *
 * Access levels describe the phone: files, Python, deletion. The network has its own
 * switch, so `fetch_url` and `web_search` are allowed whenever it is on, at any level —
 * they neither read nor write the device.
 *
 * [InteractionMode.CHAT] has no tools at all: not reads, not Python, not the network. The
 * check comes first so that no access level or network switch can leak a tool into a chat.
 */
fun isToolPermitted(
    name: String,
    access: ToolAccess,
    mode: AgentMode,
    networkEnabled: Boolean,
    interaction: InteractionMode = InteractionMode.WORK,
): Boolean {
    if (interaction == InteractionMode.CHAT) return false
    if (name in NETWORK_TOOLS) return networkEnabled
    if (mode == AgentMode.PLAN && name !in PLAN_TOOLS) return false
    return name in allowedTools(access)
}

/** Tools that reach the network. Filtered by their own switch, not by access level. */
val NETWORK_TOOLS: Set<String> = setOf("fetch_url", "web_search")
