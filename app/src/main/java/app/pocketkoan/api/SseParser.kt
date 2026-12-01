package app.pocketkoan.api

/**
 * Incremental Server-Sent Events parser. Feed lines as they arrive; a non-null
 * result is one complete event payload.
 */
class SseParser {
    private val data = StringBuilder()
    private var hasData = false

    fun feed(line: String): String? {
        if (line.isEmpty()) return flush()
        if (line.startsWith(":")) return null
        if (line.startsWith("data:")) {
            val value = line.removePrefix("data:").removePrefix(" ")
            if (hasData) data.append('\n')
            data.append(value)
            hasData = true
        }
        return null
    }

    fun flush(): String? {
        if (!hasData) return null
        val value = data.toString()
        data.setLength(0)
        hasData = false
        return value
    }
}
