package app.pocketkoan.api.protocol

import app.pocketkoan.api.ChatRequest
import app.pocketkoan.api.StreamEvent

/**
 * Translates the app's normalized Chat Completions request into one vendor protocol
 * and its stream events back into [StreamEvent].
 *
 * Create one instance per request: the Responses and Gemini protocols accumulate
 * tool-call state between chunks.
 */
interface ProtocolAdapter {

    /** Full URL to POST the request to. */
    fun url(baseUrl: String, model: String): String

    /** Extra headers beyond `Authorization` and `Content-Type`. */
    fun headers(): Map<String, String> = emptyMap()

    /** JSON request body. */
    fun body(request: ChatRequest): String

    /** Zero or more normalized events for one SSE `data` payload. */
    fun parse(data: String): List<StreamEvent>
}
