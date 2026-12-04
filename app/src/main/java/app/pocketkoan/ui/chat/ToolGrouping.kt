package app.pocketkoan.ui.chat

/** Outcome of one tool call. */
enum class ToolStatus { RUNNING, DONE, FAILED, STOPPED }

/** One tool call as the chat feed shows it. */
data class ToolItem(
    val id: String,
    val name: String,
    val status: ToolStatus,
)

object ToolGrouping {

    /**
     * Splits an ordered list into runs of consecutive items, each run rendered as one row.
     * A non-empty list shorter than [minSize] becomes one group per item, so the caller can
     * render each as a plain card.
     */
    fun group(items: List<ToolItem>, minSize: Int = 2): List<List<ToolItem>> {
        if (items.isEmpty()) return emptyList()
        val threshold = minSize.coerceAtLeast(1)
        return if (items.size >= threshold) listOf(items) else items.map { listOf(it) }
    }

    /** "run_python ×3, write_file" — names in first-seen order, repeated ones collapsed. */
    fun summarize(items: List<ToolItem>): String {
        val counts = linkedMapOf<String, Int>()
        for (item in items) {
            val name = item.name.ifBlank { "tool" }
            counts[name] = (counts[name] ?: 0) + 1
        }
        return counts.entries.joinToString(", ") { (name, count) ->
            if (count == 1) name else "$name ×$count"
        }
    }

    /** Header label: "4 tools" / "1 tool". Plural-safe for English. */
    fun countLabel(items: List<ToolItem>): String =
        "${items.size} ${if (items.size == 1) "tool" else "tools"}"

    /**
     * One status for the whole run: RUNNING if any runs, else FAILED if any failed,
     * else STOPPED if all stopped, else DONE.
     */
    fun overallStatus(items: List<ToolItem>): ToolStatus = when {
        items.any { it.status == ToolStatus.RUNNING } -> ToolStatus.RUNNING
        items.any { it.status == ToolStatus.FAILED } -> ToolStatus.FAILED
        items.isNotEmpty() && items.all { it.status == ToolStatus.STOPPED } -> ToolStatus.STOPPED
        else -> ToolStatus.DONE
    }
}
