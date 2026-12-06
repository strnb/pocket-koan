package app.pocketkoan.api

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ModelCacheTest {

    private val models = listOf(
        ModelInfo("kimi-k3", "Kimi K3", 256_000, supportsTools = true, protocols = setOf("chat-completions")),
        ModelInfo("free", "Free", 32_000, isFree = true, protocols = setOf("chat-completions")),
        ModelInfo(
            id = "claude",
            name = "Claude",
            contextTokens = 1_000_000,
            protocols = setOf("messages"),
            protocolBaseUrls = mapOf("messages" to "https://opencode.ai/inference/go/anthropic/v1"),
            recommendedProtocol = "messages",
        ),
        ModelInfo("future", "Future", protocols = setOf("some-future-api")),
    )

    @Test
    fun survivesARoundTrip() {
        val decoded = ModelCatalog.decode(ModelCatalog.encode(models))

        assertThat(decoded).isEqualTo(models)
        // Protocols and their base URLs must survive, otherwise routing breaks after
        // a restart: the chat would post Messages models to the Chat Completions URL.
        assertThat(decoded[2].supportsChatCompletions).isTrue()
        assertThat(decoded[2].protocol).isEqualTo("messages")
        assertThat(decoded[2].protocolBaseUrl)
            .isEqualTo("https://opencode.ai/inference/go/anthropic/v1")
        assertThat(decoded[3].supportsChatCompletions).isFalse()
        assertThat(decoded[1].isFree).isTrue()
    }

    @Test
    fun brokenCacheIsIgnoredInsteadOfCrashing() {
        assertThat(ModelCatalog.decode("{not json")).isEmpty()
        assertThat(ModelCatalog.decode("")).isEmpty()
    }
}
