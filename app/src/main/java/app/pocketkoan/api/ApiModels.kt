package app.pocketkoan.api

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

val ApiJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
    isLenient = true
}

/** Base URL of the OpenCode subscription gateway. Kept for docs and release notes. */
const val API_BASE_URL = ProviderPreset.OPENCODE_BASE_URL

const val APP_USER_AGENT = "pocket-koan/0.1"

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class ChatRequest(
    val model: String,
    val messages: List<WireMessage>,
    val stream: Boolean = true,
    @SerialName("stream_options") val streamOptions: StreamOptions = StreamOptions(),
    /**
     * Omitted when empty: Chat mode sends no tools, and several OpenAI-compatible servers
     * reject a request that carries an empty `tools` array.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val tools: List<WireTool> = emptyList(),
    /** null means "let the model use its default"; OpenAI-compatible field. */
    @SerialName("reasoning_effort") val reasoningEffort: String? = null,
    /** Required by Anthropic's compatibility layer; omitted elsewhere when null. */
    @SerialName("max_tokens") val maxTokens: Int? = null,
)

@Serializable
data class StreamOptions(
    @SerialName("include_usage") val includeUsage: Boolean = true,
)

@Serializable(with = WireMessageSerializer::class)
data class WireMessage(
    val role: String,
    val content: String? = null,
    @SerialName("tool_calls") val toolCalls: List<WireToolCall>? = null,
    @SerialName("tool_call_id") val toolCallId: String? = null,
    /**
     * Data URLs (`data:image/jpeg;base64,...`) sent as `image_url` parts. Providers that
     * accept images use the array form of `content`; everything else keeps a plain string.
     */
    val images: List<String> = emptyList(),
    /**
     * Files the user attached to this message. Not sent as is: the wire body is built from
     * them per model, so a model without vision gets the text note instead of pixels.
     */
    @Transient
    val attachments: List<app.pocketkoan.files.StoredAttachment> = emptyList(),
)

@Serializable
data class WireToolCall(
    val id: String,
    val type: String = "function",
    val function: WireFunction,
)

@Serializable
data class WireFunction(
    val name: String,
    val arguments: String,
)

@Serializable
data class WireTool(
    val type: String = "function",
    val function: WireToolSpec,
)

@Serializable
data class WireToolSpec(
    val name: String,
    val description: String,
    val parameters: kotlinx.serialization.json.JsonObject,
)

@Serializable
data class UsageReport(
    val rolling: UsageMeter? = null,
    val weekly: UsageMeter? = null,
    val monthly: UsageMeter? = null,
)

@Serializable
data class UsageMeter(
    val status: String = "ok",
    val percent: Int = 0,
    val resetsAt: String? = null,
)

sealed interface StreamEvent {
    data class TextDelta(val text: String) : StreamEvent
    data class ToolCallDelta(
        val index: Int,
        val id: String?,
        val name: String?,
        val arguments: String?,
    ) : StreamEvent
    data class Completed(
        val promptTokens: Int,
        val completionTokens: Int,
        val finishReason: String?,
    ) : StreamEvent
    data class Failed(val error: ApiException, val retryable: Boolean) : StreamEvent
    data object Done : StreamEvent
}
