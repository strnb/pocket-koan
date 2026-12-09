package app.pocketkoan.files

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Turns the model's JSON into [DocBlock]s. Unknown block types are skipped instead of
 * failing the whole document: a partially useful file beats an error.
 */
object DocBlocks {

    const val MAX_BLOCKS = 400
    const val MAX_TEXT = 20_000

    fun parse(raw: JsonArray): List<DocBlock> {
        val blocks = raw.mapNotNull { element -> (element as? JsonObject)?.let(::parseBlock) }
        return blocks.take(MAX_BLOCKS)
    }

    private fun parseBlock(obj: JsonObject): DocBlock? = when (obj.string("type")) {
        "heading" -> DocBlock.Heading(
            level = (obj["level"]?.jsonPrimitive?.intOrNull ?: 1).coerceIn(1, 3),
            text = obj.text("text") ?: return null,
        )
        "paragraph" -> DocBlock.Paragraph(
            text = obj.text("text") ?: return null,
            bold = obj["bold"]?.jsonPrimitive?.booleanOrNull ?: false,
            italic = obj["italic"]?.jsonPrimitive?.booleanOrNull ?: false,
        )
        "bullets" -> {
            val items = (obj["items"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.take(MAX_TEXT) }
                ?: return null
            if (items.isEmpty()) null else DocBlock.Bullets(items)
        }
        "code" -> DocBlock.Code(obj.text("text") ?: return null)
        "table" -> {
            val headers = (obj["headers"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                .orEmpty()
            val rows = (obj["rows"] as? JsonArray)
                ?.map { row ->
                    (row as? JsonArray)
                        ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                        .orEmpty()
                }
                .orEmpty()
            if (headers.isEmpty() && rows.isEmpty()) null else DocBlock.Table(headers, rows)
        }
        "image" -> DocBlock.Image(
            path = obj.text("path") ?: return null,
            widthCm = (obj["width_cm"]?.jsonPrimitive?.doubleOrNull ?: 14.0).coerceIn(2.0, 17.0),
        )
        "page_break" -> DocBlock.PageBreak
        else -> null
    }

    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.take(MAX_TEXT)?.ifBlank { null }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.lowercase()
}
