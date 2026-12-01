package app.pocketkoan.api

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Client for the OpenCode inference gateway used by subscription plans.
 * Pay-as-you-go credits are out of scope for now; see docs/api-notes.md.
 */
class OpenCodeClient(
    private val http: OkHttpClient = defaultClient(),
) {
    suspend fun listModels(apiKey: String): List<ModelInfo> = withContext(Dispatchers.IO) {
        val body = execute(
            Request.Builder()
                .url("$API_BASE_URL/v1/models")
                .header("Authorization", "Bearer $apiKey")
                .header("User-Agent", APP_USER_AGENT)
                .get()
                .build(),
        )
        val root = runCatching { ApiJson.parseToJsonElement(body) }.getOrNull()
            ?: return@withContext emptyList()
        val array: JsonArray = when (root) {
            is JsonArray -> root
            is JsonObject -> (root["data"] as? JsonArray)
                ?: (root["models"] as? JsonArray)
                ?: JsonArray(emptyList())
            else -> JsonArray(emptyList())
        }
        array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull
                ?: obj["model"]?.jsonPrimitive?.contentOrNull
                ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull
                ?: obj["display_name"]?.jsonPrimitive?.contentOrNull
                ?: id
            ModelInfo(id = id, name = name)
        }
    }

    suspend fun usage(apiKey: String): UsageReport? = withContext(Dispatchers.IO) {
        val body = runCatching {
            execute(
                Request.Builder()
                    .url("$API_BASE_URL/v1/usage")
                    .header("Authorization", "Bearer $apiKey")
                    .header("User-Agent", APP_USER_AGENT)
                    .get()
                    .build(),
            )
        }.getOrNull() ?: return@withContext null
        val root = runCatching { ApiJson.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return@withContext null
        val usage = root["usage"] as? JsonObject ?: return@withContext null
        fun meter(name: String): UsageMeter? {
            val obj = usage[name] as? JsonObject ?: return null
            return UsageMeter(
                status = obj["status"]?.jsonPrimitive?.contentOrNull ?: "ok",
                percent = obj["percent"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                resetsAt = obj["resetsAt"]?.jsonPrimitive?.contentOrNull,
            )
        }
        UsageReport(rolling = meter("rolling"), weekly = meter("weekly"), monthly = meter("monthly"))
    }

    fun streamChat(
        apiKey: String,
        sessionId: String,
        request: ChatRequest,
    ): Flow<StreamEvent> = flow {
        val payload = ApiJson.encodeToString(ChatRequest.serializer(), request)
        val httpRequest = Request.Builder()
            .url("$API_BASE_URL/openai/v1/chat/completions")
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")
            .header("User-Agent", APP_USER_AGENT)
            .header("x-opencode-session", sessionId)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = http.newCall(httpRequest)
        currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }

        call.execute().use { response ->
            if (!response.isSuccessful) {
                val body = runCatching { response.body.string() }.getOrDefault("")
                emit(
                    StreamEvent.Failed(
                        error = ApiException(response.code, parseServerDetail(body)),
                        retryable = response.code >= 500,
                    ),
                )
                return@use
            }
            val source = response.body.source()
            val parser = SseParser()
            while (true) {
                currentCoroutineContext().ensureActive()
                val line = source.readUtf8Line() ?: break
                val event = parser.feed(line) ?: continue
                if (event == "[DONE]") break
                val parsed = parseChunk(event) ?: continue
                emit(parsed)
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun parseChunk(raw: String): StreamEvent? {
        val root = runCatching { ApiJson.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        val choice = (root["choices"] as? JsonArray)?.firstOrNull()?.jsonObject
        val delta = choice?.get("delta") as? JsonObject
        val text = delta?.get("content")?.jsonPrimitive?.contentOrNull
        if (!text.isNullOrEmpty()) return StreamEvent.TextDelta(text)

        val toolCalls = delta?.get("tool_calls") as? JsonArray
        val toolCall = toolCalls?.firstOrNull()?.jsonObject
        if (toolCall != null) {
            val function = toolCall["function"] as? JsonObject
            return StreamEvent.ToolCallDelta(
                index = toolCall["index"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                id = toolCall["id"]?.jsonPrimitive?.contentOrNull,
                name = function?.get("name")?.jsonPrimitive?.contentOrNull,
                arguments = function?.get("arguments")?.jsonPrimitive?.contentOrNull,
            )
        }

        val finishReason = choice?.get("finish_reason")?.jsonPrimitive?.contentOrNull
        if (finishReason != null) {
            val usage = root["usage"] as? JsonObject
            return StreamEvent.Completed(
                promptTokens = usage?.get("prompt_tokens")?.jsonPrimitive?.contentOrNull
                    ?.toIntOrNull() ?: 0,
                completionTokens = usage?.get("completion_tokens")?.jsonPrimitive?.contentOrNull
                    ?.toIntOrNull() ?: 0,
                finishReason = finishReason,
            )
        }
        return null
    }

    private fun execute(request: Request): String {
        http.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (!response.isSuccessful) {
                throw ApiException(response.code, parseServerDetail(body))
            }
            return body
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.MINUTES)
            .build()
    }
}
