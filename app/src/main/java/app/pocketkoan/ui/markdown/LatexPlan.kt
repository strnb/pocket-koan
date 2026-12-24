package app.pocketkoan.ui.markdown

/**
 * Pure guards and an LRU cache for formula rendering. Kept free of Android imports so the
 * limits and eviction behaviour can be unit-tested on the JVM.
 */
internal const val MAX_LATEX_SOURCE_CHARS = 4096
internal const val MAX_LATEX_BRACE_DEPTH = 48
internal const val MAX_LATEX_DIMENSION_PX = 8192
internal const val MAX_LATEX_PIXELS = 2_000_000L
internal const val LATEX_CACHE_ENTRIES = 48
/** Formula bitmaps are ARGB_8888 (4 bytes/px): 6M px is about 24 MB of cache in the worst case. */
internal const val MAX_LATEX_CACHE_PIXELS = 6_000_000L

/** Drops control characters TeX cannot use; newlines/tabs become outer whitespace. */
internal fun sanitizeLatexSource(tex: String): String {
    val out = StringBuilder(tex.length)
    for (ch in tex) {
        when {
            ch == '\n' || ch == '\r' || ch == '\t' -> out.append(' ')
            ch.code < 0x20 || ch.code == 0x7F -> Unit
            else -> out.append(ch)
        }
    }
    return out.toString().trim()
}

/**
 * JLatexMath is not hardened against hostile input: huge sources, very deep groups or
 * gigantic icons can hang or allocate without bound. Such formulas fall back to raw TeX.
 */
internal fun isLatexSourceRenderable(tex: String): Boolean {
    if (tex.isBlank() || tex.length > MAX_LATEX_SOURCE_CHARS) return false
    var depth = 0
    for (ch in tex) {
        when (ch) {
            '{' -> {
                depth++
                if (depth > MAX_LATEX_BRACE_DEPTH) return false
            }
            '}' -> if (depth > 0) depth--
            else -> if (ch.code < 0x20 && ch != '\n' && ch != '\t' && ch != '\r') return false
        }
    }
    return true
}

internal fun isLatexBitmapSizeAllowed(width: Int, height: Int): Boolean =
    width > 0 && height > 0 &&
        width <= MAX_LATEX_DIMENSION_PX && height <= MAX_LATEX_DIMENSION_PX &&
        width.toLong() * height.toLong() <= MAX_LATEX_PIXELS

/**
 * Small synchronized access-ordered LRU cache bounded both by entry count and by the
 * total weight of its values (formula bitmaps weigh their pixel count).
 */
internal class LatexLruCache<K : Any, V : Any>(
    private val maxEntries: Int,
    private val maxWeight: Long = Long.MAX_VALUE,
    private val weightOf: (V) -> Long = { 1L },
) {
    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
        require(maxWeight > 0L) { "maxWeight must be positive" }
    }

    private val map = LinkedHashMap<K, V>(16, 0.75f, true)
    private var totalWeight = 0L

    @Synchronized
    fun get(key: K): V? = map[key]

    @Synchronized
    fun put(key: K, value: V) {
        val previous = map.put(key, value)
        if (previous != null) totalWeight -= weightOf(previous)
        totalWeight += weightOf(value)
        // Evict in access order until both bounds hold; a single oversized value is
        // dropped rather than kept alone over budget.
        val iterator = map.entries.iterator()
        while (iterator.hasNext() && (map.size > maxEntries || totalWeight > maxWeight)) {
            val entry = iterator.next()
            totalWeight -= weightOf(entry.value)
            iterator.remove()
        }
    }

    @Synchronized
    fun clear() {
        map.clear()
        totalWeight = 0L
    }

    @Synchronized
    fun size(): Int = map.size
}
