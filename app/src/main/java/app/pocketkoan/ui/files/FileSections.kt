package app.pocketkoan.ui.files

import app.pocketkoan.files.FileGrouping
import app.pocketkoan.files.FileKind
import app.pocketkoan.files.FileKinds

data class FileSection(
    val kind: Kind,
    val items: List<ProjectFileView>,
    /** Set for [Kind.TYPE] sections, so the header can name the file kind. */
    val fileKind: FileKind? = null,
) {
    enum class Kind { DELIVERABLES, WORKING, TYPE, ALL }
}

/** The minimum the sectioning needs, so it stays testable without android.graphics. */
data class ProjectFileView(
    val relativePath: String,
    val name: String,
    val size: Long,
)

object FileSections {

    /** Kinds that can hold a deliverable extension, in [FileKind] order. */
    private val deliverableKinds = listOf(
        FileKind.DOCUMENT,
        FileKind.PDF,
        FileKind.IMAGE,
        FileKind.ARCHIVE,
        FileKind.MARKDOWN,
    )

    /**
     * Deliverables first, then working files; both keep the incoming order.
     *
     * "Deliverable" is decided by [FileKinds], the same list that decides which files get a
     * card in the chat. One list, so the two screens cannot disagree.
     */
    fun split(files: List<ProjectFileView>): List<FileSection> {
        val (deliverables, working) = files.partition { FileKinds.isDeliverable(it.name) }
        return buildList {
            if (deliverables.isNotEmpty()) {
                add(FileSection(FileSection.Kind.DELIVERABLES, deliverables))
            }
            if (working.isNotEmpty()) {
                add(FileSection(FileSection.Kind.WORKING, working))
            }
        }
    }

    /**
     * Sections follow the user's grouping choice. [FileGrouping.SECTIONS] keeps the
     * deliverable/working split, [FileGrouping.TYPE] groups by [FileKind], and
     * [FileGrouping.NONE] returns one unnamed list.
     */
    fun group(files: List<ProjectFileView>, grouping: FileGrouping): List<FileSection> =
        when (grouping) {
            FileGrouping.SECTIONS -> split(files)
            FileGrouping.TYPE -> byType(files)
            FileGrouping.NONE ->
                if (files.isEmpty()) emptyList()
                else listOf(FileSection(FileSection.Kind.ALL, files))
        }

    /** Deliverable kinds first, then the rest alphabetically; empty groups are dropped. */
    private fun byType(files: List<ProjectFileView>): List<FileSection> {
        val grouped = files.groupBy { FileKinds.of(it.name) }
        val rest = FileKind.entries
            .filterNot { it in deliverableKinds }
            .sortedBy { it.name }
        return (deliverableKinds + rest).mapNotNull { kind ->
            val items = grouped[kind].orEmpty()
            if (items.isEmpty()) null else FileSection(FileSection.Kind.TYPE, items, kind)
        }
    }
}
