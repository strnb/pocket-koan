package app.pocketkoan.ui.files

import app.pocketkoan.ui.files.FileSection.Kind
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FileSectionsTest {

    private fun file(name: String) = ProjectFileView(
        relativePath = "project/$name",
        name = name,
        size = 1L,
    )

    @Test
    fun emptyInputHasNoSections() {
        assertThat(FileSections.split(emptyList())).isEmpty()
    }

    @Test
    fun allDeliverablesGiveOneDeliverablesSection() {
        val sections = FileSections.split(listOf(file("GOST.docx"), file("notes.md")))

        assertThat(sections).hasSize(1)
        assertThat(sections.single().kind).isEqualTo(Kind.DELIVERABLES)
    }

    @Test
    fun allWorkingGivesOneWorkingSection() {
        val sections = FileSections.split(listOf(file("outline.json"), file("calc.py")))

        assertThat(sections).hasSize(1)
        assertThat(sections.single().kind).isEqualTo(Kind.WORKING)
    }

    @Test
    fun mixedKeepsIncomingOrderAndPutsDeliverablesFirst() {
        val files = listOf(
            file("outline.json"),
            file("report.docx"),
            file("calc.py"),
            file("plot.png"),
            file("notes.txt"),
        )

        val sections = FileSections.split(files)

        assertThat(sections.map { it.kind })
            .containsExactly(Kind.DELIVERABLES, Kind.WORKING)
            .inOrder()
        assertThat(sections[0].items.map { it.name })
            .containsExactly("report.docx", "plot.png", "notes.txt")
            .inOrder()
        assertThat(sections[1].items.map { it.name })
            .containsExactly("outline.json", "calc.py")
            .inOrder()
    }

    @Test
    fun uppercaseExtensionIsDeliverable() {
        assertThat(app.pocketkoan.files.FileKinds.isDeliverable("report.DOCX")).isTrue()
        assertThat(app.pocketkoan.files.FileKinds.isDeliverable("photo.JpEg")).isTrue()
    }

    @Test
    fun nameWithoutExtensionIsWorking() {
        assertThat(app.pocketkoan.files.FileKinds.isDeliverable("noextension")).isFalse()
        assertThat(app.pocketkoan.files.FileKinds.isDeliverable("readme")).isFalse()
        assertThat(app.pocketkoan.files.FileKinds.isDeliverable("README.md")).isTrue()
    }

    @Test
    fun lastExtensionWinsForTarGz() {
        assertThat(app.pocketkoan.files.FileKinds.isDeliverable("archive.tar.gz")).isFalse()
    }

    @Test
    fun emptySectionsAreNeverReturned() {
        val onlyDeliverables = FileSections.split(listOf(file("GOST.docx")))
        val onlyWorking = FileSections.split(listOf(file("calc.py")))

        assertThat(onlyDeliverables).hasSize(1)
        assertThat(onlyWorking).hasSize(1)
        assertThat(onlyDeliverables.single().kind).isEqualTo(Kind.DELIVERABLES)
        assertThat(onlyWorking.single().kind).isEqualTo(Kind.WORKING)
    }

    @Test
    fun splitKeepsEveryItemExactlyOnce() {
        val files = listOf(
            file("GOST.docx"),
            file("outline.json"),
            file("noextension"),
            file("calc.py"),
            file("score.csv"),
        )

        val splitItems = FileSections.split(files).flatMap { it.items }

        assertThat(splitItems.toSet()).hasSize(files.size)
        assertThat(splitItems).containsExactlyElementsIn(files)
    }
}
