package app.pocketkoan.files

import java.text.Collator
import java.util.Locale

enum class FileSortField(val storageValue: String) {
    NAME("name"),
    DATE("date"),
    SIZE("size"),
    TYPE("type"),
    ;

    companion object {
        fun from(value: String?): FileSortField =
            entries.firstOrNull { it.storageValue == value } ?: DATE
    }
}

enum class FileGrouping(val storageValue: String) {
    SECTIONS("sections"),
    TYPE("type"),
    NONE("none"),
    ;

    companion object {
        fun from(value: String?): FileGrouping =
            entries.firstOrNull { it.storageValue == value } ?: SECTIONS
    }
}

/**
 * Orders files for the Files screen. Pure and locale-aware: the caller passes the list and
 * gets a new one, so sorting never happens during composition.
 *
 * Zero or negative sizes and dates mean "unknown" and go last in both directions: an
 * unreadable file should not push real results off the top. Ties break by relative path, so
 * the order is stable across recompositions.
 */
fun sortFiles(
    files: List<ProjectFile>,
    field: FileSortField,
    ascending: Boolean,
): List<ProjectFile> {
    if (files.size < 2) return files
    val collator = Collator.getInstance(Locale.getDefault()).apply {
        // Case should not split "apple" from "Apple" into different runs; accents and ё
        // stay meaningful, so secondary strength rather than primary.
        strength = Collator.SECONDARY
    }
    val byPath = Comparator<ProjectFile> { a, b ->
        collator.compare(a.relativePath, b.relativePath)
    }
    fun unknownValue(file: ProjectFile): Boolean = when (field) {
        FileSortField.DATE -> file.modifiedAt <= 0
        FileSortField.SIZE -> file.size <= 0
        FileSortField.NAME, FileSortField.TYPE -> false
    }
    val base: Comparator<ProjectFile> = when (field) {
        FileSortField.NAME -> Comparator<ProjectFile> { a, b ->
            collator.compare(a.file.name, b.file.name)
        }
        // Unknown values compare as equal, so the group at the bottom falls back to path
        // order in both directions instead of reversing by a meaningless 0 or -1.
        FileSortField.DATE -> Comparator<ProjectFile> { a, b ->
            if (unknownValue(a) || unknownValue(b)) 0
            else a.modifiedAt.compareTo(b.modifiedAt)
        }
        FileSortField.SIZE -> Comparator<ProjectFile> { a, b ->
            if (unknownValue(a) || unknownValue(b)) 0
            else a.size.compareTo(b.size)
        }
        FileSortField.TYPE -> Comparator<ProjectFile> { a, b ->
            val kindOrder = FileKinds.of(a.file.name).ordinal
                .compareTo(FileKinds.of(b.file.name).ordinal)
            if (kindOrder != 0) kindOrder else collator.compare(a.file.name, b.file.name)
        }
    }
    val primary = if (ascending) base else base.reversed()
    val comparator = compareBy<ProjectFile> { if (unknownValue(it)) 1 else 0 }
        .then(primary)
        .then(byPath)
    return files.sortedWith(comparator)
}
