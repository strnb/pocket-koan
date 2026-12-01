package app.pocketkoan.api

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ModelCacheTest {

    private val models = listOf(
        ModelInfo("kimi-k3", "Kimi K3", 256_000, supportsTools = true, protocols = setOf("chat-completions")),
        ModelInfo("free", "Free", 32_000, isFree = true, protocols = setOf("chat-completions")),
        ModelInfo("claude", "Claude", 1_000_000, protocols = setOf("messages")),
    )

    @Test
    fun survivesARoundTrip() {
        val decoded = ModelCatalog.decode(ModelCatalog.encode(models))

        assertThat(decoded).isEqualTo(models)
        assertThat(decoded[2].supportsChatCompletions).isFalse()
        assertThat(decoded[1].isFree).isTrue()
    }

    @Test
    fun brokenCacheIsIgnoredInsteadOfCrashing() {
        assertThat(ModelCatalog.decode("{not json")).isEmpty()
        assertThat(ModelCatalog.decode("")).isEmpty()
    }
}
