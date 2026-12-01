package app.pocketkoan.api

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * An HTTP failure from the model provider. [serverDetail] is the provider's own
 * message, already parsed and length-capped; it is untrusted text and must be
 * rendered as data, never executed or used to build a URL.
 */
class ApiException(
    val statusCode: Int,
    val serverDetail: String? = null,
) : Exception("HTTP $statusCode")

enum class ApiErrorKind { AUTH, FORBIDDEN, NOT_FOUND, RATE_LIMIT, SERVER, NETWORK, UNKNOWN }

fun ApiException.kind(): ApiErrorKind = when (statusCode) {
    401 -> ApiErrorKind.AUTH
    403 -> ApiErrorKind.FORBIDDEN
    404 -> ApiErrorKind.NOT_FOUND
    429 -> ApiErrorKind.RATE_LIMIT
    in 500..599 -> ApiErrorKind.SERVER
    else -> ApiErrorKind.UNKNOWN
}

/**
 * Pulls `error.message` (OpenAI-compatible) or `message` out of a provider error
 * body. Falls back to null so callers can show a localized message only.
 */
fun parseServerDetail(body: String): String? {
    if (body.isBlank()) return null
    val root = runCatching { ApiJson.parseToJsonElement(body) }.getOrNull() as? JsonObject
        ?: return null
    val nested = root["error"] as? JsonObject
    val message = (nested?.get("message") ?: root["message"]) as? JsonPrimitive
    val type = nested?.get("type") as? JsonPrimitive
    val text = message?.contentOrNull ?: type?.contentOrNull ?: return null
    return text.take(200).ifBlank { null }
}
