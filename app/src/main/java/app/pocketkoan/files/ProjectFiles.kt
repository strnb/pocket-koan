package app.pocketkoan.files

import java.io.File
import java.util.Locale

data class ProjectFile(
    val relativePath: String,
    val file: File,
    val size: Long,
    val modifiedAt: Long,
)

/**
 * Lists files a user can see in a project. The model's scratch area (`.koan`) is
 * hidden so internal run folders never show up as artifacts.
 */
object ProjectFiles {

    private const val INTERNAL_DIR = ".koan"
    private const val MAX_FILES = 500

    fun list(root: File): List<ProjectFile> {
        if (!root.exists()) return emptyList()
        val base = runCatching { root.canonicalFile }.getOrElse { root }
        val result = ArrayList<ProjectFile>()

        fun walk(directory: File) {
            if (result.size >= MAX_FILES) return
            val children = directory.listFiles() ?: return
            for (child in children) {
                if (result.size >= MAX_FILES) return
                if (child.name == INTERNAL_DIR) continue
                if (child.isDirectory) {
                    walk(child)
                } else {
                    result += ProjectFile(
                        relativePath = child.relativeTo(base).invariantSeparatorsPath,
                        file = child,
                        size = child.length(),
                        modifiedAt = child.lastModified(),
                    )
                }
            }
        }

        walk(base)
        return result.sortedByDescending { it.modifiedAt }
    }

    fun formatSize(bytes: Long): String = when {
        // Locale-independent: a file size is a technical value, not prose.
        bytes >= 1024L * 1024 * 1024 ->
            String.format(Locale.ROOT, "%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        bytes >= 1024 * 1024 -> String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024 -> "${bytes / 1024} KB"
        else -> "$bytes B"
    }
}
