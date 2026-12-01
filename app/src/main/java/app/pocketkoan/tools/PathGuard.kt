package app.pocketkoan.tools

import java.io.File

/**
 * Resolves a model-supplied path inside the project root. Rejects absolute paths,
 * traversal outside the root, and symlinks pointing out of it.
 */
object PathGuard {
    fun resolve(root: File, path: String): File {
        require(path.isNotBlank()) { "path is empty" }
        require(!path.contains('\u0000')) { "path contains NUL" }
        require(!File(path).isAbsolute) { "absolute paths are not allowed" }

        val base = root.canonicalFile
        val target = File(base, path).canonicalFile
        val prefix = base.path + File.separator
        require(target.path == base.path || target.path.startsWith(prefix)) {
            "path escapes the project"
        }
        return target
    }
}
