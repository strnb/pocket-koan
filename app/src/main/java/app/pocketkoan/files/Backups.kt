package app.pocketkoan.files

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Snapshots of files a tool is about to overwrite or delete.
 *
 * Each snapshot lives in its own timestamped folder and keeps the file's relative path, so
 * `docs/report.md` and `notes/report.md` never collide. The relative path is also what makes
 * an undo deterministic: it is taken from the tool's `path` argument, which already passed
 * [app.pocketkoan.tools.PathGuard], never from text the model wrote in its output.
 */
object Backups {

    const val DIR = ".koan/backup"

    /** A snapshot older than this is not offered for undo; the folder is not swept. */
    private const val MAX_UNDO_BYTES = 1L * 1024 * 1024

    /** Snapshots kept per file. Three is enough to undo a few edits in a row. */
    const val KEEP_PER_FILE = 3

    /** Snapshots older than this are deleted at startup; the file survives without them. */
    private const val MAX_AGE_DAYS = 30L

    /** Milliseconds included: two edits in one second must get different folders. */
    private val stamp = SimpleDateFormat("yyyy-MM-dd-HHmmss-SSS", Locale.ROOT)

    fun backupDir(root: File): File = File(root, DIR)

    /** Copies [file] into a new timestamped snapshot folder. Returns the copy, if any. */
    fun snapshot(root: File, file: File): File? = runCatching {
        if (!file.isFile) return null
        val base = root.canonicalFile
        val target = file.canonicalFile
        val prefix = base.path + File.separator
        if (!target.path.startsWith(prefix)) return null
        val relative = target.path.removePrefix(prefix)

        val folder = File(backupDir(root), stamp.format(Date()))
        val copy = File(folder, relative)
        copy.parentFile?.mkdirs()
        file.copyTo(copy, overwrite = false)
        // Keep the folder bounded: an agent that rewrites one file every step would
        // otherwise leave a full copy per step for the life of the project.
        prune(root, relative)
        copy
    }.getOrNull()

    /**
     * The newest snapshot of a project-relative path, or null when the file was never
     * backed up. Walks the timestamp folders from newest to oldest and stops at the first
     * hit, so a long history is not read whole.
     */
    fun latest(root: File, relativePath: String): File? {
        val dir = backupDir(root)
        // A future caller may pass a path it did not take from PathGuard; keep the lookup
        // inside the backup folder even then.
        val base = runCatching { dir.canonicalFile }.getOrNull() ?: return null
        val folders = dir.listFiles()?.filter { it.isDirectory }.orEmpty()
        return folders
            .sortedByDescending { it.name }
            .mapNotNull { folder -> runCatching { File(folder, relativePath).canonicalFile }.getOrNull() }
            .filter { it.path.startsWith(base.path + File.separator) }
            .firstOrNull { it.isFile && it.length() <= MAX_UNDO_BYTES }
    }

    /**
     * Puts the newest snapshot back and snapshots the current state first, so an undo can
     * itself be undone. The caller resolves and validates [relativePath]; this function only
     * touches files under the project root.
     */
    fun restore(root: File, relativePath: String): Boolean = runCatching {
        val base = root.canonicalFile
        val target = File(base, relativePath).canonicalFile
        val prefix = base.path + File.separator
        if (!target.path.startsWith(prefix)) return false

        val snapshot = latest(root, relativePath) ?: return false
        if (target.isFile) snapshot(root, target)
        target.parentFile?.mkdirs()
        // Copy, not move: an undo that can be undone is worth a few kilobytes.
        snapshot.copyTo(target, overwrite = true)
        true
    }.getOrDefault(false)

    /** True when a readable snapshot exists, so the UI can hide a dead undo button. */
    fun canRestore(root: File, relativePath: String): Boolean = latest(root, relativePath) != null

    /**
     * Every project-relative path that has at least one snapshot. One directory listing for
     * a whole tool group, instead of one per card.
     */
    fun snapshottedPaths(root: File): Set<String> {
        val dir = backupDir(root)
        val folders = dir.listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.name }
            ?: return emptySet()
        val paths = LinkedHashSet<String>()
        for (folder in folders) {
            collectFiles(folder, folder, paths)
        }
        return paths
    }

    private fun collectFiles(base: File, dir: File, into: MutableSet<String>) {
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                collectFiles(base, child, into)
            } else {
                into += child.relativeTo(base).path
            }
        }
    }

    /**
     * Deletes snapshots past [KEEP_PER_FILE] for one file, and every folder older than
     * [MAX_AGE_DAYS]. Called after each snapshot so the folder cannot grow forever: without
     * this, an agent rewriting the same report twenty times leaves twenty full copies.
     */
    fun prune(root: File, relativePath: String? = null) {
        val dir = backupDir(root)
        val folders = dir.listFiles()?.filter { it.isDirectory } ?: return
        val cutoff = System.currentTimeMillis() - MAX_AGE_DAYS * 24 * 60 * 60 * 1000

        // Age first: a stale folder goes whatever it holds.
        val live = folders.filter { folder ->
            val stale = folder.lastModified() < cutoff
            if (stale) runCatching { folder.deleteRecursively() }
            !stale
        }
        if (relativePath == null) return

        // Then keep the newest copies of this one file; other files keep their own.
        live.sortedByDescending { it.name }
            .map { File(it, relativePath) }
            .filter { it.isFile }
            .drop(KEEP_PER_FILE)
            .forEach { old ->
                runCatching { old.delete() }
                // A folder left empty is noise the user can see in Files.
                runCatching {
                    val parent = old.parentFile
                    if (parent != null && parent.listFiles()?.isEmpty() == true) {
                        parent.deleteRecursively()
                    }
                }
            }
    }
}
