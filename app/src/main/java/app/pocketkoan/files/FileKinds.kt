package app.pocketkoan.files

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.pocketkoan.R

/** What kind of file this is, for the icon and tint in the list and in chat. */
enum class FileKind(@DrawableRes val icon: Int) {
    DOCUMENT(R.drawable.ic_file_document),
    PDF(R.drawable.ic_file_pdf),
    CODE(R.drawable.ic_file_code),
    IMAGE(R.drawable.ic_file_image),
    ARCHIVE(R.drawable.ic_file_archive),
    MARKDOWN(R.drawable.ic_file_document),
    OTHER(R.drawable.ic_file_generic),
}

object FileKinds {

    private val document = setOf(
        "docx", "doc", "odt", "rtf", "txt", "csv", "tsv",
        "json", "xml", "yaml", "yml", "log",
    )
    private val markdown = setOf("md", "markdown")
    private val code = setOf("kt", "java", "py", "js", "ts", "sh", "sql", "c", "cpp", "rs", "go")
    private val image = setOf("png", "jpg", "jpeg", "webp", "gif", "svg")
    private val archive = setOf("zip", "tar", "gz", "7z")

    /**
     * Extensions worth a card in the chat. Writing a scratch `.json` or `.txt` on the way
     * to an answer should not fill the conversation with file cards.
     */
    private val deliverable = setOf(
        "docx", "doc", "odt", "pdf", "md", "txt", "csv", "xlsx", "xls", "pptx",
        "png", "jpg", "jpeg", "svg", "html", "zip",
    )

    fun of(fileName: String): FileKind = when (extension(fileName)) {
        in document -> FileKind.DOCUMENT
        in markdown -> FileKind.MARKDOWN
        "pdf" -> FileKind.PDF
        in code -> FileKind.CODE
        in image -> FileKind.IMAGE
        in archive -> FileKind.ARCHIVE
        else -> FileKind.OTHER
    }

    fun isDeliverable(fileName: String): Boolean = extension(fileName) in deliverable

    fun extension(fileName: String): String =
        fileName.substringAfterLast('.', "").lowercase()

    /** Muted tints that stay readable on the dark surface. */
    @Composable
    fun tint(kind: FileKind): Color = when (kind) {
        FileKind.DOCUMENT -> MaterialTheme.colorScheme.primary
        FileKind.PDF -> Color(0xFFE08585)
        FileKind.CODE -> Color(0xFF9DBF9D)
        FileKind.IMAGE -> Color(0xFF8FB8C9)
        FileKind.ARCHIVE -> Color(0xFFB9A6D1)
        FileKind.MARKDOWN -> Color(0xFF9DBF9D)
        FileKind.OTHER -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

/** Icon for a file name, sized to sit next to a title. */
@Composable
fun FileIcon(fileName: String, size: Int = 22) {
    val kind = FileKinds.of(fileName)
    Icon(
        painter = painterResource(kind.icon),
        contentDescription = null,
        tint = FileKinds.tint(kind),
        modifier = Modifier.size(size.dp),
    )
}
