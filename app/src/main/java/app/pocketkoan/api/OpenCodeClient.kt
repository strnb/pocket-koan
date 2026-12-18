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
import kotlinx.coroutines.withTimeout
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
 * Client for an OpenAI-compatible chat API. By default it talks to the OpenCode
 * inference gateway used by subscription plans; a [ProviderConfig] supplier lets the
 * same code talk to any other endpoint without touching the call sites.
 */
class OpenCodeClient(
    private val http: OkHttpClient = defaultClient(),
    private val provider: () -> ProviderConfig = { ProviderConfig() },
) {
    /**
     * Streaming calls by chat. Cancelling a coroutine does not unblock a socket read, so
     * Stop would leave "Working…" up until the read timeout. The call itself must be
     * cancelled from another thread, which is what [cancel] does.
     */
    private val activeCalls = java.util.concurrent.ConcurrentHashMap<String, okhttp3.Call>()

    fun cancel(sessionId: String) {
        activeCalls.remove(sessionId)?.cancel()
    }
    suspend fun listModels(apiKey: String): List<ModelInfo> = withContext(Dispatchers.IO) {
        // A stalled catalog endpoint must not spin for the client's 10-minute call timeout:
        // this call runs on the onboarding screen and in the model picker.
        val body = withTimeout(METADATA_TIMEOUT_MS) {
            execute(
                Request.Builder()
                    .url(provider().modelsUrl)
                    .header("Authorization", "Bearer $apiKey")
                    .header("User-Agent", APP_USER_AGENT)
                    .get()
                    .build(),
            )
        }
        ModelCatalog.parse(body)
    }

    suspend fun usage(apiKey: String): UsageReport? = withContext(Dispatchers.IO) {
        val url = provider().usageUrl ?: return@withContext null
        val body = runCatching {
            withTimeout(METADATA_TIMEOUT_MS) {
                execute(
                    Request.Builder()
                        .url(url)
                        .header("Authorization", "Bearer $apiKey")
                        .header("User-Agent", APP_USER_AGENT)
                        .get()
                        .build(),
                )
            }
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
        modelInfo: ModelInfo? = null,
    ): Flow<StreamEvent> = flow {
        val protocol = modelInfo?.protocol ?: PROTOCOL_CHAT_COMPLETIONS
        val base = modelInfo?.protocolBaseUrl
        // The gateway exposes one base URL per protocol; when the catalog names it,
        // speak that protocol on that URL. Otherwise use the provider preset.
        val adapter = when (protocol) {
            PROTOCOL_MESSAGES -> app.pocketkoan.api.protocol.AnthropicMessagesAdapter()
            PROTOCOL_RESPONSES -> app.pocketkoan.api.protocol.OpenAiResponsesAdapter()
            PROTOCOL_GENERATE_CONTENT -> app.pocketkoan.api.protocol.GeminiAdapter()
            else -> null
        }
        if (adapter != null && base != null) {
            streamWithAdapter(adapter, base, apiKey, sessionId, request)
            return@flow
        }

        // Anthropic's OpenAI-compatible layer expects max_tokens; the field stays
        // absent for providers that do not need it.
        val outbound = if (
            provider().preset == ProviderPreset.ANTHROPIC &&
            request.maxTokens == null
        ) {
            request.copy(maxTokens = ANTHROPIC_DEFAULT_MAX_TOKENS)
        } else {
            request
        }
        val payload = ApiJson.encodeToString(ChatRequest.serializer(), outbound)
        val httpRequest = Request.Builder()
            .url(provider().chatUrl)
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")
            .header("User-Agent", APP_USER_AGENT)
            .header("x-opencode-session", sessionId)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = http.newCall(httpRequest)
        activeCalls[sessionId] = call
        // Cancelling the coroutine also cancels the call; whichever happens first wins.
        val registered = currentCoroutineContext()[Job]
        registered?.invokeOnCompletion { call.cancel() }

        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val body = runCatching { response.readCapped(ERROR_BODY_LIMIT) }.getOrDefault("")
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
                var sseBytes = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = runCatching { readSseLine(source) }.getOrElse { error ->
                        emit(StreamEvent.Failed(ApiException(502, error.message ?: "bad stream"), false))
                        return@use
                    } ?: break
                    sseBytes += line.length + 1
                    if (sseBytes > MAX_SSE_BYTES) {
                        emit(StreamEvent.Failed(ApiException(502, "stream is too large"), false))
                        return@use
                    }
                    val event = runCatching { parser.feed(line) }.getOrElse { error ->
                        emit(StreamEvent.Failed(ApiException(502, error.message ?: "bad stream"), false))
                        return@use
                    } ?: continue
                    if (event == "[DONE]") break
                    // A malformed chunk must not kill the run: skip it, like the adapter path.
                    val parsed = runCatching { parseChunk(event) }.getOrNull() ?: continue
                    emit(parsed)
                }
                // Servers that close after the last `data:` line without the usual blank
                // separator left the final event (finish reason, usage or last words) in
                // the parser. Flush it so a cut answer is not stored as a complete one.
                parser.flush()?.takeIf { it != "[DONE]" }?.let { tail ->
                    runCatching { parseChunk(tail) }.getOrNull()?.let { emit(it) }
                }
            }
        } finally {
            activeCalls.remove(sessionId, call)
        }
    }.flowOn(Dispatchers.IO)

    /** Same streaming loop, but request bodies and events go through [adapter]. */
    private suspend fun kotlinx.coroutines.flow.FlowCollector<StreamEvent>.streamWithAdapter(
        adapter: app.pocketkoan.api.protocol.ProtocolAdapter,
        base: String,
        apiKey: String,
        sessionId: String,
        request: ChatRequest,
    ) {
        val builder = Request.Builder()
            .url(adapter.url(base, request.model))
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")
            .header("User-Agent", APP_USER_AGENT)
            .header("x-opencode-session", sessionId)
        adapter.headers().forEach { (name, value) -> builder.header(name, value) }
        val httpRequest = builder
            .post(adapter.body(request).toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = http.newCall(httpRequest)
        activeCalls[sessionId] = call
        currentCoroutineContext()[Job]?.invokeOnCompletion { call.cancel() }

        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val body = runCatching { response.readCapped(ERROR_BODY_LIMIT) }.getOrDefault("")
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
                var sseBytes = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = runCatching { readSseLine(source) }.getOrElse { error ->
                        emit(StreamEvent.Failed(ApiException(502, error.message ?: "bad stream"), false))
                        return@use
                    } ?: break
                    sseBytes += line.length + 1
                    if (sseBytes > MAX_SSE_BYTES) {
                        emit(StreamEvent.Failed(ApiException(502, "stream is too large"), false))
                        return@use
                    }
                    val event = runCatching { parser.feed(line) }.getOrElse { error ->
                        emit(StreamEvent.Failed(ApiException(502, error.message ?: "bad stream"), false))
                        return@use
                    } ?: continue
                    if (event == "[DONE]") break
                    // A malformed chunk must not kill the run silently: surface it as a
                    // protocol failure the user can see and retry.
                    val parsed = runCatching { adapter.parse(event) }.getOrElse { error ->
                        emit(
                            StreamEvent.Failed(
                                error = ApiException(
                                    502,
                                    "protocol error: ${error.message ?: "bad chunk"}",
                                ),
                                retryable = false,
                            ),
                        )
                        continue
                    }
                    parsed.forEach { emit(it) }
                }
                // Same for the adapter path: deliver what the parser still holds when the
                // stream ended without a trailing blank line.
                parser.flush()?.takeIf { it != "[DONE]" }?.let { tail ->
                    runCatching { adapter.parse(tail) }.getOrNull()?.forEach { emit(it) }
                }
            }
        } finally {
            activeCalls.remove(sessionId, call)
        }
    }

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
        val usage = root["usage"] as? JsonObject
        // With include_usage the provider sends the counts in a final chunk that has an
        // empty choices array, so a finish_reason-only check loses them every time.
        if (finishReason != null || usage != null) {
            return StreamEvent.Completed(
                promptTokens = usage?.get("prompt_tokens")?.jsonPrimitive?.contentOrNull
                    ?.toIntOrNull() ?: 0,
                completionTokens = usage?.get("completion_tokens")?.jsonPrimitive?.contentOrNull
                    ?.toIntOrNull() ?: 0,
                finishReason = finishReason ?: "",
            )
        }
        return null
    }

    private fun execute(request: Request): String {
        http.newCall(request).execute().use { response ->
            // A broken gateway can answer with gigabytes; the catalog is the only large
            // body this method legitimately reads, so 4 MB is generous and still bounded.
            val body = response.readCapped(
                if (response.isSuccessful) MAX_METADATA_BYTES else ERROR_BODY_LIMIT,
            )
            if (!response.isSuccessful) {
                throw ApiException(response.code, parseServerDetail(body))
            }
            return body
        }
    }

    /**
     * One SSE line, bounded. A provider that never sends a newline would otherwise grow
     * okio's buffer until the process dies; `readUtf8LineStrict` throws once the limit is
     * crossed, and a clean end of stream returns null.
     */
    private fun readSseLine(source: okio.BufferedSource): String? = try {
        source.readUtf8LineStrict(MAX_SSE_LINE)
    } catch (eof: java.io.EOFException) {
        if (eof.message?.contains("limit is") == true) {
            throw IllegalStateException("SSE line is too long")
        }
        // A server that closes right after the last chunk may omit the final newline.
        // readUtf8LineStrict refuses to return it; readUtf8Line takes what is left.
        if (source.exhausted()) null else source.readUtf8Line()
    }

    private fun okhttp3.Response.readCapped(limit: Int): String {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        body.byteStream().use { stream ->
            while (out.size() < limit) {
                val read = stream.read(buffer, 0, minOf(buffer.size, limit - out.size()))
                if (read <= 0) break
                out.write(buffer, 0, read)
            }
        }
        return out.toString("UTF-8")
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private const val ANTHROPIC_DEFAULT_MAX_TOKENS = 8192

        /** A single SSE line, and the whole answer, must fit in memory on a phone. */
        private const val MAX_SSE_LINE = 1L * 1024 * 1024
        private const val MAX_SSE_BYTES = 8L * 1024 * 1024

        private const val MAX_METADATA_BYTES = 4 * 1024 * 1024
        private const val ERROR_BODY_LIMIT = 64 * 1024

        /** Catalog and usage are quick calls; the streaming client has no read timeout. */
        private const val METADATA_TIMEOUT_MS = 30_000L

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.MINUTES)
            // A redirect is followed below the interceptors, so a 307 to a loopback address
            // would carry the bearer token and the whole conversation there, and a downgrade
            // to http would send it in clear text. Neither is worth the convenience.
            .followRedirects(false)
            .followSslRedirects(false)
            // The chat body is a plain string, so OkHttp could re-send it after a connection
            // reset and the provider would bill the turn twice. Fail and let the user retry.
            .retryOnConnectionFailure(false)
            // The network security config allows cleartext so a local model server works.
            // This is the second lock: a plain-http request may only leave the app for a
            // loopback or private address, never for a public host carrying a bearer token.
            .addInterceptor { chain ->
                val url = chain.request().url
                if (url.isHttps || isLocalHost(url.host)) {
                    chain.proceed(chain.request())
                } else {
                    throw java.io.IOException(
                        "refusing plain http to a public host: ${url.host}",
                    )
                }
            }
            .build()

        /** Loopback and private IPv4 ranges plus mDNS names. */
        private fun isLocalHost(host: String): Boolean {
            val name = host.lowercase()
            if (name == "localhost" || name.endsWith(".local")) return true
            val parts = name.split('.')
            if (parts.size != 4) return false
            val octets = parts.map { it.toIntOrNull() ?: return false }
            if (octets.any { it !in 0..255 }) return false
            return when {
                octets[0] == 127 -> true
                octets[0] == 10 -> true
                octets[0] == 192 && octets[1] == 168 -> true
                octets[0] == 172 && octets[1] in 16..31 -> true
                else -> false
            }
        }
    }
}
