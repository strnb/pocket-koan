package app.pocketkoan.files

import java.io.File

/** Maps a file extension to the MIME type Android needs for sharing and MediaStore. */
object MimeTypes {

    private val byExtension = mapOf(
        "md" to "text/markdown",
        "txt" to "text/plain",
        "json" to "application/json",
        "csv" to "text/csv",
        "html" to "text/html",
        "pdf" to "application/pdf",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "svg" to "image/svg+xml",
        "zip" to "application/zip",
        "kt" to "text/x-kotlin",
        "py" to "text/x-python",
    )

    fun of(fileName: String): String =
        byExtension[fileName.substringAfterLast('.', "").lowercase()] ?: "application/octet-stream"

    fun of(file: File): String = of(file.name)
}
