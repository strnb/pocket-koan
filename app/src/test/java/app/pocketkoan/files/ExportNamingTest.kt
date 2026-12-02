package app.pocketkoan.files

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ExportNamingTest {

    @Test
    fun keepsOrdinaryNames() {
        assertThat(ExportStore.sanitizeName("report.docx")).isEqualTo("report.docx")
        assertThat(ExportStore.sanitizeName("Отчёт 2026.pdf")).isEqualTo("Отчёт 2026.pdf")
    }

    @Test
    fun replacesPathSeparatorsAndNeverStartsWithADot() {
        // Leading dots are trimmed as well, so a dot-file cannot be created by accident.
        assertThat(ExportStore.sanitizeName("../../etc/passwd")).isEqualTo("_.._etc_passwd")
        assertThat(ExportStore.sanitizeName("a\\b\\c.txt")).isEqualTo("a_b_c.txt")
        assertThat(ExportStore.sanitizeName("../../etc/passwd")).doesNotContain("/")
        assertThat(ExportStore.sanitizeName("..\\..\\x")).doesNotContain("\\")
    }

    @Test
    fun stripsControlCharactersAndReservedSymbols() {
        assertThat(ExportStore.sanitizeName("bad\u0000name\u0007.txt")).isEqualTo("badname.txt")
        assertThat(ExportStore.sanitizeName("a:b*c?d\"e<f>g|h.txt")).isEqualTo("a_b_c_d_e_f_g_h.txt")
    }

    @Test
    fun trimsTrailingDotsAndSpaces() {
        assertThat(ExportStore.sanitizeName("name.txt... ")).isEqualTo("name.txt")
    }

    @Test
    fun fallsBackWhenNothingIsLeft() {
        assertThat(ExportStore.sanitizeName("   ")).startsWith("file-")
        assertThat(ExportStore.sanitizeName("...")).startsWith("file-")
    }

    @Test
    fun capsTheLength() {
        assertThat(ExportStore.sanitizeName("x".repeat(400)).length).isEqualTo(120)
    }
}
