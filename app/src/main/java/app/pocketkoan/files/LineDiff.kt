package app.pocketkoan.files

/** One line of a before/after comparison. */
data class DiffLine(val kind: Kind, val text: String) {
    enum class Kind { SAME, ADDED, REMOVED, NOTE }
}

/**
 * A line diff for showing what a file tool changed, without a library.
 *
 * Common prefix and suffix lines are trimmed first, so a one-line edit in a long file costs
 * almost nothing. Only the middle is compared with the usual dynamic-programming table, and
 * that table is bounded: beyond the limit the middle is reported as a replaced block instead
 * of allocating tens of megabytes on a phone.
 */
object LineDiff {

    /** Each side of the middle table at most this many lines: 400 * 400 cells is cheap. */
    const val MAX_MIDDLE_LINES = 400

    /** Rows kept of the result; a full-file diff is unreadable on a phone anyway. */
    const val MAX_OUTPUT_LINES = 1_500

    /** Unchanged lines kept on each side of a change. */
    const val CONTEXT = 3

    fun diff(before: String, after: String): List<DiffLine> {
        val a = before.replace("\r\n", "\n").split('\n')
        val b = after.replace("\r\n", "\n").split('\n')

        var prefix = 0
        while (prefix < a.size && prefix < b.size && a[prefix] == b[prefix]) prefix++
        var suffix = 0
        while (
            suffix < a.size - prefix &&
            suffix < b.size - prefix &&
            a[a.size - 1 - suffix] == b[b.size - 1 - suffix]
        ) {
            suffix++
        }

        val result = ArrayList<DiffLine>(minOf(MAX_OUTPUT_LINES, a.size + b.size))
        for (index in 0 until prefix) result += DiffLine(DiffLine.Kind.SAME, a[index])

        val middleA = a.subList(prefix, a.size - suffix)
        val middleB = b.subList(prefix, b.size - suffix)

        if (middleA.size > MAX_MIDDLE_LINES || middleB.size > MAX_MIDDLE_LINES) {
            // Too large to align line by line; say exactly that instead of pretending.
            result += DiffLine(
                DiffLine.Kind.NOTE,
                "… ${middleA.size} lines removed, ${middleB.size} added: too large to align",
            )
            middleA.forEach { result += DiffLine(DiffLine.Kind.REMOVED, it) }
            middleB.forEach { result += DiffLine(DiffLine.Kind.ADDED, it) }
        } else {
            result += align(middleA, middleB)
        }

        for (index in a.size - suffix until a.size) {
            result += DiffLine(DiffLine.Kind.SAME, a[index])
        }

        // A long unchanged stretch is noise on a phone: keep three lines of context and
        // collapse the rest, the way `git diff -U3` does.
        return collapse(result)
    }

    /** Replaces a long run of unchanged lines with a single note. */
    private fun collapse(lines: List<DiffLine>): List<DiffLine> {
        val out = ArrayList<DiffLine>(lines.size)
        var index = 0
        while (index < lines.size) {
            if (lines[index].kind != DiffLine.Kind.SAME) {
                out += lines[index]
                index++
                continue
            }
            var end = index
            while (end < lines.size && lines[end].kind == DiffLine.Kind.SAME) end++
            val run = end - index
            val atStart = index == 0
            val atEnd = end == lines.size
            if (run > CONTEXT * 2 + 1) {
                // Keep context only next to a change: the file's first and last lines are
                // not what the user is looking at.
                if (atStart) {
                    out += DiffLine(DiffLine.Kind.NOTE, "… $run unchanged lines")
                    repeat(CONTEXT) { out += lines[end - CONTEXT + it] }
                } else if (atEnd) {
                    repeat(CONTEXT) { out += lines[index + it] }
                    out += DiffLine(DiffLine.Kind.NOTE, "… $run unchanged lines")
                } else {
                    repeat(CONTEXT) { out += lines[index + it] }
                    out += DiffLine(DiffLine.Kind.NOTE, "… ${run - CONTEXT * 2} unchanged lines")
                    repeat(CONTEXT) { out += lines[end - CONTEXT + it] }
                }
            } else {
                for (position in index until end) out += lines[position]
            }
            index = end
        }
        if (out.size > MAX_OUTPUT_LINES) {
            return out.take(MAX_OUTPUT_LINES) +
                DiffLine(DiffLine.Kind.NOTE, "… ${out.size - MAX_OUTPUT_LINES} more lines")
        }
        return out
    }

    /** Longest-common-subsequence alignment of two short line lists. */
    private fun align(a: List<String>, b: List<String>): List<DiffLine> {
        val n = a.size
        val m = b.size
        if (n == 0) return b.map { DiffLine(DiffLine.Kind.ADDED, it) }
        if (m == 0) return a.map { DiffLine(DiffLine.Kind.REMOVED, it) }

        // lengths[i][j] = LCS length of a[i..] and b[j..]
        val lengths = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                lengths[i][j] = if (a[i] == b[j]) {
                    lengths[i + 1][j + 1] + 1
                } else {
                    maxOf(lengths[i + 1][j], lengths[i][j + 1])
                }
            }
        }

        val out = ArrayList<DiffLine>(n + m)
        var i = 0
        var j = 0
        while (i < n && j < m) {
            when {
                a[i] == b[j] -> {
                    out += DiffLine(DiffLine.Kind.SAME, a[i])
                    i++
                    j++
                }
                lengths[i + 1][j] >= lengths[i][j + 1] -> {
                    out += DiffLine(DiffLine.Kind.REMOVED, a[i])
                    i++
                }
                else -> {
                    out += DiffLine(DiffLine.Kind.ADDED, b[j])
                    j++
                }
            }
        }
        while (i < n) {
            out += DiffLine(DiffLine.Kind.REMOVED, a[i])
            i++
        }
        while (j < m) {
            out += DiffLine(DiffLine.Kind.ADDED, b[j])
            j++
        }
        return out
    }
}
