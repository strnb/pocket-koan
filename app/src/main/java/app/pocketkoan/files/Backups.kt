package app.pocketkoan.files

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What an undo actually did, so the confirmation can name it instead of claiming that a
 * previous version was restored when the file was in fact a new creation being removed.
 */
enum class RestoreOutcome {
    /** A snapshot was put back (and the state before this undo was saved in turn). */
    RESTORED,

    /** The file was created by the agent and has just been deleted. */
    DELETED_CREATED,

    /** Nothing to undo, or the filesystem refused. */
    NOTHING,
}

/**
 * Snapshots of files a tool is about to overwrite or delete.
 *
 * Each snapshot lives in its own timestamped folder and keeps the file's relative path, so
 * `docs/report.md` and `notes/report.md` never collide. The relative path is also what makes
 * an undo deterministic: it is taken from the tool's `path` argument, which already passed
 * [app.pocketkoan.tools.PathGuard], never from text the model wrote in its output. Files the
 * agent created from scratch have no previous version; a zero-byte marker under `.created`
 * records them instead, so undo deletes the file rather than restoring an older copy.
 */
object Backups {

    const val DIR = ".koan/backup"

    /** Zero-byte markers for files the agent created live here, outside timestamped snapshots. */
    const val CREATED_DIR = ".created"

    /** A snapshot older than this is not offered for undo; the folder is not swept. */
    private const val MAX_UNDO_BYTES = 1L * 1024 * 1024

    /** Snapshots kept per file. Three is enough to undo a few edits in a row. */
    const val KEEP_PER_FILE = 3

    /** Snapshots older than this are deleted at startup; the file survives without them. */
    private const val MAX_AGE_DAYS = 30L

    /** Milliseconds included: two edits in one second must get different folders. */
    private val stamp = SimpleDateFormat("yyyy-MM-dd-HHmmss-SSS", Locale.ROOT)

    fun backupDir(root: File): File = File(root, DIR)

    /** Path of canonical [target] relative to canonical [base], or null when outside it. */
    private fun relativeInside(base: File, target: File): String? {
        val prefix = base.path + File.separator
        return if (target.path.startsWith(prefix)) target.path.removePrefix(prefix) else null
    }

    /** Canonical [relativePath] under [root], or null when it would escape the project. */
    private fun projectTarget(root: File, relativePath: String): File? = runCatching {
        val base = root.canonicalFile
        val target = File(base, relativePath).canonicalFile
        target.takeIf { relativeInside(base, it) != null }
    }.getOrNull()

    /** Canonical `.created` folder inside the backup folder, or null if it escapes it. */
    private fun createdBase(root: File): File? = runCatching {
        val backup = backupDir(root).canonicalFile
        val created = File(backup, CREATED_DIR).canonicalFile
        created.takeIf { relativeInside(backup, it) != null }
    }.getOrNull()

    /** Canonical marker path for [relativePath], contained in the `.created` folder. */
    private fun markerPath(root: File, relativePath: String): File? = runCatching {
        val base = createdBase(root) ?: return null
        val marker = File(base, relativePath).canonicalFile
        marker.takeIf { relativeInside(base, it) != null }
    }.getOrNull()

    private fun createdMarker(root: File, relativePath: String): File? =
        markerPath(root, relativePath)?.takeIf { it.isFile }

    /** Timestamped snapshot folders; the `.created` marker folder is not one of them. */
    private fun snapshotFolders(root: File): List<File> =
        backupDir(root).listFiles()
            ?.filter { it.isDirectory && it.name != CREATED_DIR }
            .orEmpty()

    /** Deletes the marker for [relativePath], if any, and its now-empty folders. */
    private fun clearCreatedMarker(root: File, relativePath: String) {
        runCatching {
            val base = createdBase(root) ?: return
            val marker = markerPath(root, relativePath)?.takeIf { it.isFile } ?: return
            if (!marker.delete()) return
            pruneEmptyDirs(marker.parentFile, base)
            // The marker folder itself is noise once the last marker is gone.
            if (base.listFiles()?.isEmpty() == true) base.delete()
        }
    }

    /** Deletes empty folders from [dir] up to [stop] (exclusive); stops at the first non-empty. */
    private fun pruneEmptyDirs(dir: File?, stop: File) {
        var current = dir ?: return
        while (current.path.startsWith(stop.path + File.separator)) {
            if (!current.delete()) return
            current = current.parentFile ?: return
        }
    }

    /**
     * Records that [file] did not exist before the agent created it, so undo deletes it.
     * The marker is a zero-byte file under `.koan/backup/.created`. Returns false for a
     * file outside [root] or when the marker could not be written.
     */
    fun markCreated(root: File, file: File): Boolean = runCatching {
        val base = root.canonicalFile
        val relative = relativeInside(base, file.canonicalFile) ?: return false
        val marker = markerPath(root, relative) ?: return false
        marker.parentFile?.mkdirs()
        marker.writeBytes(ByteArray(0))
        true
    }.getOrDefault(false)

    /** Last millisecond stamp handed out; snapshots must sort strictly newer than it. */
    private var lastFolderTime = 0L

    /**
     * New, empty timestamped folder for a snapshot. Two snapshots taken in the same
     * millisecond (a fast restore, or two files written together) used to pick the same
     * name; the second `copyTo(overwrite = false)` then failed and the snapshot was lost.
     * The stamp is bumped by a millisecond for each new folder and never reuses a time
     * slot whose old folder was already pruned: a folder with an earlier name than the
     * three kept copies was immediately deleted by the prune right after its snapshot.
     */
    private fun newSnapshotFolder(root: File): File {
        val backups = backupDir(root)
        backups.mkdirs()
        synchronized(stamp) {
            var time = maxOf(System.currentTimeMillis(), lastFolderTime + 1)
            while (true) {
                val folder = File(backups, stamp.format(Date(time)))
                if (!folder.exists()) {
                    lastFolderTime = time
                    folder.mkdirs()
                    return folder
                }
                time += 1
            }
        }
    }

    /** Copies [file] into a new timestamped snapshot folder. Returns the copy, if any. */
    fun snapshot(root: File, file: File): File? = runCatching {
        // Too large to keep a copy: no snapshot is taken at all, so no Undo button is
        // offered for a file that could not be restored.
        if (!file.isFile || file.length() > MAX_UNDO_BYTES) return null
        val base = root.canonicalFile
        val relative = relativeInside(base, file.canonicalFile) ?: return null

        val folder = newSnapshotFolder(root)
        val copy = File(folder, relative)
        copy.parentFile?.mkdirs()
        file.copyTo(copy, overwrite = false)
        // Keep the folder bounded: an agent that rewrites one file every step would
        // otherwise leave a full copy per step for the life of the project.
        prune(root, relative)
        // A real snapshot supersedes "created by the agent": undo restores, not deletes.
        clearCreatedMarker(root, relative)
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
        return snapshotFolders(root)
            .sortedByDescending { it.name }
            .mapNotNull { folder -> runCatching { File(folder, relativePath).canonicalFile }.getOrNull() }
            .filter { it.path.startsWith(base.path + File.separator) }
            .firstOrNull { it.isFile && it.length() <= MAX_UNDO_BYTES }
    }

    /**
     * Puts the newest snapshot back and snapshots the current state first, so an undo can
     * itself be undone. Without a snapshot, a created marker (see [markCreated]) deletes
     * the file the agent created instead. The caller resolves and validates [relativePath];
     * this function only touches files under the project root and its backup folder.
     */
    fun restore(root: File, relativePath: String): Boolean =
        restoreOutcome(root, relativePath) != RestoreOutcome.NOTHING

    /** Like [restore], but says whether a snapshot was restored or a new file was removed. */
    fun restoreOutcome(root: File, relativePath: String): RestoreOutcome = runCatching {
        val base = root.canonicalFile
        val target = projectTarget(root, relativePath) ?: return RestoreOutcome.NOTHING

        val saved = latest(root, relativePath)
        if (saved != null) {
            // A real snapshot always wins over a created marker.
            if (target.isFile) snapshot(root, target)
            target.parentFile?.mkdirs()
            // Copy, not move: an undo that can be undone is worth a few kilobytes.
            saved.copyTo(target, overwrite = true)
            clearCreatedMarker(root, relativePath)
            return RestoreOutcome.RESTORED
        }

        // No snapshot: the agent created this file, so undo removes it.
        if (createdMarker(root, relativePath) == null) return RestoreOutcome.NOTHING
        if (!target.isFile) {
            // The created file is already gone; drop the stale marker.
            clearCreatedMarker(root, relativePath)
            return RestoreOutcome.NOTHING
        }
        if (!target.delete()) return RestoreOutcome.NOTHING
        clearCreatedMarker(root, relativePath)
        pruneEmptyDirs(target.parentFile, base)
        return RestoreOutcome.DELETED_CREATED
    }.getOrDefault(RestoreOutcome.NOTHING)

    /**
     * True when undo will delete the file rather than bring an older version back: it was
     * created by the agent and has no earlier snapshot. Used to word the confirmation.
     */
    fun undoDeletesCreated(root: File, relativePath: String): Boolean =
        latest(root, relativePath) == null &&
            createdMarker(root, relativePath) != null &&
            projectTarget(root, relativePath)?.isFile == true

    /** True when undo can act: a readable snapshot exists, or a created file is still there. */
    fun canRestore(root: File, relativePath: String): Boolean {
        if (latest(root, relativePath) != null) return true
        if (createdMarker(root, relativePath) == null) return false
        return projectTarget(root, relativePath)?.isFile == true
    }

    /**
     * Every project-relative path that has a snapshot or was created by the agent. One
     * directory listing for a whole tool group, instead of one per card.
     */
    fun snapshottedPaths(root: File): Set<String> {
        val paths = LinkedHashSet<String>()
        for (folder in snapshotFolders(root).sortedByDescending { it.name }) {
            collectFiles(folder, folder, paths)
        }
        val created = createdBase(root)
        if (created != null && created.isDirectory) collectFiles(created, created, paths)
        return paths
    }

    private fun collectFiles(base: File, dir: File, into: MutableSet<String>) {
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                collectFiles(base, child, into)
            } else if (child.length() <= MAX_UNDO_BYTES) {
                // Same limit as latest(): a file whose snapshot is too large to offer
                // must not light up an Undo button that can only fail.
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
        // Only timestamped snapshot folders are pruned; created markers are not snapshots.
        val folders = snapshotFolders(root)
        if (folders.isEmpty()) return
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
