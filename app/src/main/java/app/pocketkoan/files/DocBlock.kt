package app.pocketkoan.files

import java.io.File

/** One element of a document the model asks the app to build. */
sealed interface DocBlock {
    data class Heading(val level: Int, val text: String) : DocBlock
    data class Paragraph(
        val text: String,
        val bold: Boolean = false,
        val italic: Boolean = false,
    ) : DocBlock
    data class Bullets(val items: List<String>) : DocBlock
    data class Code(val text: String) : DocBlock
    data class Table(
        val headers: List<String>,
        val rows: List<List<String>>,
    ) : DocBlock
    data class Image(
        val path: String,
        val widthCm: Double = 14.0,
    ) : DocBlock
    data object PageBreak : DocBlock
}

/** Pixel size read from an image header, used to keep the aspect ratio. */
data class ImageSize(val width: Int, val height: Int) {
    val safeHeight: Int get() = if (height <= 0) width else height
}

/** Reads PNG and JPEG dimensions without decoding the whole image. */
object ImageHeaders {

    fun read(file: File): ImageSize? = runCatching {
        val bytes = file.inputStream().use { it.readNBytes(65_536) }
        when {
            bytes.size > 24 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() -> {
                val width = readInt(bytes, 16)
                val height = readInt(bytes, 20)
                ImageSize(width, height)
            }
            bytes.size > 4 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> readJpeg(bytes)
            else -> null
        }
    }.getOrNull()

    private fun readJpeg(bytes: ByteArray): ImageSize? {
        var index = 2
        while (index + 8 < bytes.size) {
            if (bytes[index] != 0xFF.toByte()) {
                index++
                continue
            }
            val marker = bytes[index + 1].toInt() and 0xFF
            val length = ((bytes[index + 2].toInt() and 0xFF) shl 8) or
                (bytes[index + 3].toInt() and 0xFF)
            // SOF0..SOF15 except DHT, JPG, DAC carry the frame size.
            if (marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC) {
                val height = ((bytes[index + 5].toInt() and 0xFF) shl 8) or
                    (bytes[index + 6].toInt() and 0xFF)
                val width = ((bytes[index + 7].toInt() and 0xFF) shl 8) or
                    (bytes[index + 8].toInt() and 0xFF)
                return ImageSize(width, height)
            }
            if (length < 2) return null
            index += 2 + length
        }
        return null
    }

    private fun readInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)
}
