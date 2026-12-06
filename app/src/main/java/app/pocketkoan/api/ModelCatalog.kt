package app.pocketkoan.api

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

const val PROTOCOL_CHAT_COMPLETIONS = "chat-completions"
const val PROTOCOL_RESPONSES = "responses"
const val PROTOCOL_MESSAGES = "messages"
const val PROTOCOL_GENERATE_CONTENT = "generate-content"

/** Protocols the chat layer has an adapter for. */
val SUPPORTED_PROTOCOLS: Set<String> = setOf(
    PROTOCOL_CHAT_COMPLETIONS,
    PROTOCOL_RESPONSES,
    PROTOCOL_MESSAGES,
    PROTOCOL_GENERATE_CONTENT,
)

/** Order of preference when a model lists several protocols and names none. */
private val PREFERENCE = listOf(
    PROTOCOL_CHAT_COMPLETIONS,
    PROTOCOL_RESPONSES,
    PROTOCOL_MESSAGES,
    PROTOCOL_GENERATE_CONTENT,
)

/**
 * One model from `/v1/models`. Only the fields the picker and the chat need are
 * kept; the rest of the models.dev entry is ignored on purpose.
 */
data class ModelInfo(
    val id: String,
    val name: String,
    val contextTokens: Long? = null,
    val supportsTools: Boolean = true,
    val protocols: Set<String> = emptySet(),
    /** Gateway base URLs per protocol, e.g. "messages" to the Anthropic proxy root. */
    val protocolBaseUrls: Map<String, String> = emptyMap(),
    /** The protocol the gateway recommends for this model. */
    val recommendedProtocol: String? = null,
    val isFree: Boolean = false,
    val family: String? = null,
    /** Effort levels the model accepts, e.g. low/high/max. Empty means no choice. */
    val reasoningEfforts: List<String> = emptyList(),
    /** True when the model accepts images and PDFs as input. */
    val supportsImages: Boolean = false,
) {
    /**
     * An empty protocol set means models.dev metadata was unavailable, so we try
     * the request instead of hiding the model. Any protocol we have an adapter for
     * counts; the rest stay visible but not selectable.
     */
    val supportsChatCompletions: Boolean
        get() = protocols.isEmpty() || protocols.any { it in SUPPORTED_PROTOCOLS }

    /** Protocol to speak, preferring the gateway's own recommendation. */
    val protocol: String
        get() = recommendedProtocol
            ?.takeIf { it in protocols || protocols.isEmpty() }
            ?: PREFERENCE.firstOrNull { it in protocols }
            ?: PROTOCOL_CHAT_COMPLETIONS

    /** Base URL for the chosen protocol, or null to fall back to the provider preset. */
    val protocolBaseUrl: String?
        get() = protocolBaseUrls[protocol]

    /** Human name of the other protocol, for the "not supported yet" hint. */
    /**
     * What a model would need when we cannot speak to it. Null means the model is
     * reachable, either through a supported protocol or because metadata is absent.
     */
    val otherProtocolLabel: String?
        get() = when {
            supportsChatCompletions -> null
            PROTOCOL_MESSAGES in protocols -> "Anthropic Messages"
            PROTOCOL_RESPONSES in protocols -> "OpenAI Responses"
            PROTOCOL_GENERATE_CONTENT in protocols -> "Gemini"
            PROTOCOL_CHAT_COMPLETIONS in protocols -> "Chat Completions"
            else -> protocols.firstOrNull()
        }

    /** "1M", "256K" or "512" for the context window, or null when unknown. */
    val contextLabel: String?
        get() = contextTokens?.let { tokens ->
            when {
                tokens >= 1_000_000 -> "${tokens / 1_000_000}M"
                tokens >= 1_000 -> "${tokens / 1_000}K"
                else -> tokens.toString()
            }
        }
}

/** One block of the picker: Recent, All models, or the models on other protocols. */
data class ModelSection(
    val title: String?,
    val models: List<ModelInfo>,
    val selectable: Boolean = true,
)

/** Pure parsing and filtering so the picker logic is unit-testable without Android. */
object ModelCatalog {

    /** Serialized form for the on-device cache. */
    @Serializable
    private data class CachedModel(
        val id: String,
        val name: String,
        val contextTokens: Long? = null,
        val supportsTools: Boolean = true,
        val protocols: List<String> = emptyList(),
        val protocolBaseUrls: Map<String, String> = emptyMap(),
        val recommendedProtocol: String? = null,
        val isFree: Boolean = false,
        val family: String? = null,
        val reasoningEfforts: List<String> = emptyList(),
        val supportsImages: Boolean = false,
    )

    fun encode(models: List<ModelInfo>): String = ApiJson.encodeToString(
        ListSerializer(CachedModel.serializer()),
        models.map {
            CachedModel(
                id = it.id,
                name = it.name,
                contextTokens = it.contextTokens,
                supportsTools = it.supportsTools,
                protocols = it.protocols.toList(),
                protocolBaseUrls = it.protocolBaseUrls,
                recommendedProtocol = it.recommendedProtocol,
                isFree = it.isFree,
                family = it.family,
                reasoningEfforts = it.reasoningEfforts,
                supportsImages = it.supportsImages,
            )
        },
    )

    fun decode(json: String): List<ModelInfo> = runCatching {
        ApiJson.decodeFromString(ListSerializer(CachedModel.serializer()), json).map {
            ModelInfo(
                id = it.id,
                name = it.name,
                contextTokens = it.contextTokens,
                supportsTools = it.supportsTools,
                protocols = it.protocols.toSet(),
                protocolBaseUrls = it.protocolBaseUrls,
                recommendedProtocol = it.recommendedProtocol,
                isFree = it.isFree,
                family = it.family,
                reasoningEfforts = it.reasoningEfforts,
                supportsImages = it.supportsImages,
            )
        }
    }.getOrDefault(emptyList())

    fun parse(body: String): List<ModelInfo> {
        val root = runCatching { ApiJson.parseToJsonElement(body) }.getOrNull() ?: return emptyList()
        val array: JsonArray = when (root) {
            is JsonArray -> root
            is JsonObject -> (root["data"] as? JsonArray)
                ?: (root["models"] as? JsonArray)
                ?: JsonArray(emptyList())
            else -> JsonArray(emptyList())
        }
        return array.mapNotNull { element ->
            (element as? JsonObject)?.let(::parseModel)
        }
            .distinctBy { it.id }
            .sortedBy { it.name.lowercase() }
    }

    fun matches(query: String, model: ModelInfo): Boolean {
        val search = normalize(query)
        if (search.isEmpty()) return true
        val compactSearch = search.replace(" ", "")
        return listOf(model.name, model.id, model.family.orEmpty()).any { value ->
            val normalized = normalize(value)
            normalized.contains(search) || normalized.replace(" ", "").contains(compactSearch)
        }
    }

    fun sections(
        models: List<ModelInfo>,
        recentIds: List<String>,
        query: String,
        favoriteIds: Set<String> = emptySet(),
    ): List<ModelSection> {
        if (query.isNotBlank()) {
            return listOf(ModelSection(null, models.filter { matches(query, it) }))
        }

        val supported = models.filter { it.supportsChatCompletions }
        val unsupported = models.filter { !it.supportsChatCompletions }
        val favorites = supported.filter { it.id in favoriteIds }
        val rest = supported.filter { it.id !in favoriteIds }
        val recent = recentIds
            .filter { it !in favoriteIds }
            .mapNotNull { id -> rest.firstOrNull { it.id == id } }

        return buildList {
            if (favorites.isNotEmpty()) {
                add(ModelSection("Favourites", favorites))
            }
            if (recent.isNotEmpty()) {
                add(ModelSection("Recent", recent))
            }
            val others = rest.filter { model -> recent.none { it.id == model.id } }
            if (others.isNotEmpty()) {
                add(
                    ModelSection(
                        if (favorites.isEmpty() && recent.isEmpty()) null else "All models",
                        others,
                    ),
                )
            }
            if (unsupported.isNotEmpty()) {
                add(ModelSection("Other APIs, not supported yet", unsupported, selectable = false))
            }
        }
    }

    /** Same normalization as OpenCode: letters and digits only, with a compact fallback. */
    internal fun normalize(value: String): String = value
        .lowercase()
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")

    private fun parseModel(obj: JsonObject): ModelInfo? {
        val id = obj.string("id") ?: obj.string("model") ?: return null
        val type = obj.string("type")
        // Embedding, image and decision models cannot serve a chat completion.
        if (type != null && type != "chat") return null

        val limit = obj["limit"] as? JsonObject
        val capabilities = obj["capabilities"] as? JsonObject
        val tools = capabilities?.get("tools") as? JsonObject
        val reasoning = capabilities?.get("reasoning") as? JsonObject
        val api = obj["api"] as? JsonObject
        val inputTypes = (obj["modalities"] as? JsonObject)
            ?.get("input") as? JsonArray
        // Plain OpenAI-compatible listings carry no metadata, so obvious non-chat
        // endpoints are filtered by id; otherwise the picker offers "text-embedding-3".
        if (api == null && isNotChatModel(id)) return null

        return ModelInfo(
            id = id,
            name = obj.string("name") ?: obj.string("display_name") ?: id,
            contextTokens = limit?.get("context")?.jsonPrimitive?.longOrNull
                ?: obj["context_length"]?.jsonPrimitive?.longOrNull
                ?: obj["context_window"]?.jsonPrimitive?.longOrNull,
            supportsTools = tools?.get("supported")?.jsonPrimitive?.booleanOrNull ?: true,
            protocols = api?.keys ?: emptySet(),
            protocolBaseUrls = api?.mapNotNull { (name, value) ->
                val base = (value as? JsonObject)
                    ?.get("base_url")?.jsonPrimitive?.contentOrNull
                if (base == null) null else name to base
            }?.toMap().orEmpty(),
            recommendedProtocol = obj.string("recommended_api"),
            isFree = isFree(obj["cost"] as? JsonObject),
            family = obj.string("family"),
            reasoningEfforts = (reasoning?.get("effort") as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                .orEmpty(),
            supportsImages = inputTypes
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                ?.any { it.startsWith("image") }
                ?: false,
        )
    }

    private fun isFree(cost: JsonObject?): Boolean {
        val text = cost?.get("text") as? JsonObject ?: return false
        val input = (text["input"] as? JsonObject)?.get("price")?.jsonPrimitive?.doubleOrNull
        val output = (text["output"] as? JsonObject)?.get("price")?.jsonPrimitive?.doubleOrNull
        return input == 0.0 && output == 0.0
    }

    private val NON_CHAT_ID = Regex(
        "embed|whisper|transcribe|tts|speech|dall-e|image|moderation|rerank|bge-|clip",
        RegexOption.IGNORE_CASE,
    )

    private fun isNotChatModel(id: String): Boolean = NON_CHAT_ID.containsMatchIn(id)

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
}
