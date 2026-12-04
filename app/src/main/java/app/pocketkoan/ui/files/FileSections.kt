package app.pocketkoan.ui.files

import app.pocketkoan.files.FileKinds

data class FileSection(
    val kind: Kind,
    val items: List<ProjectFileView>,
) {
    enum class Kind { DELIVERABLES, WORKING }
}

/** The minimum the sectioning needs, so it stays testable without android.graphics. */
data class ProjectFileView(
    val relativePath: String,
    val name: String,
    val size: Long,
)

object FileSections {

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
}
