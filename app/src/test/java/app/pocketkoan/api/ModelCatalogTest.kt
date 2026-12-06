package app.pocketkoan.api

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ModelCatalogTest {

    private val body = """
        {
          "object": "list",
          "data": [
            {
              "id": "kimi-k3",
              "name": "Kimi K3",
              "type": "chat",
              "limit": { "context": 256000, "output": 32000 },
              "capabilities": { "tools": { "supported": true } },
              "api": { "chat-completions": { "base_url": "https://opencode.ai/inference/go/openai/v1" } },
              "cost": { "text": { "input": { "price": 0.5 }, "output": { "price": 2 } } }
            },
            {
              "id": "claude-sonnet-5-5",
              "name": "Claude Sonnet 5.5",
              "type": "chat",
              "limit": { "context": 1000000 },
              "capabilities": { "tools": { "supported": true } },
              "api": { "messages": { "base_url": "https://opencode.ai/inference/go/anthropic/v1" } }
            },
            {
              "id": "free-model",
              "name": "Free Model",
              "type": "chat",
              "api": { "chat-completions": {} },
              "cost": { "text": { "input": { "price": 0 }, "output": { "price": 0 } } }
            },
            {
              "id": "text-embedding-3-small",
              "name": "Embedding Small",
              "type": "embedding"
            }
          ]
        }
    """.trimIndent()

    @Test
    fun parsesMetadataAndSkipsNonChatModels() {
        val models = ModelCatalog.parse(body)

        assertThat(models.map { it.id }).containsExactly("claude-sonnet-5-5", "free-model", "kimi-k3")
        val kimi = models.first { it.id == "kimi-k3" }
        assertThat(kimi.name).isEqualTo("Kimi K3")
        assertThat(kimi.contextTokens).isEqualTo(256_000)
        assertThat(kimi.contextLabel).isEqualTo("256K")
        assertThat(kimi.supportsTools).isTrue()
        assertThat(kimi.supportsChatCompletions).isTrue()
    }

    @Test
    fun routesModelsToTheProtocolTheGatewayNames() {
        val claude = ModelCatalog.parse(body).first { it.id == "claude-sonnet-5-5" }
        val kimi = ModelCatalog.parse(body).first { it.id == "kimi-k3" }

        // Messages now has an adapter, so the model is callable.
        assertThat(claude.supportsChatCompletions).isTrue()
        assertThat(claude.protocol).isEqualTo(PROTOCOL_MESSAGES)
        assertThat(claude.protocolBaseUrl)
            .isEqualTo("https://opencode.ai/inference/go/anthropic/v1")
        assertThat(claude.otherProtocolLabel).isNull()
        assertThat(claude.contextLabel).isEqualTo("1M")

        assertThat(kimi.protocol).isEqualTo(PROTOCOL_CHAT_COMPLETIONS)
        assertThat(kimi.protocolBaseUrl)
            .isEqualTo("https://opencode.ai/inference/go/openai/v1")
    }

    @Test
    fun prefersTheRecommendedProtocol() {
        val json = """
            [{"id":"dual","name":"Dual","type":"chat",
              "recommended_api":"responses",
              "api":{"chat-completions":{},"responses":{}}}]
        """.trimIndent()

        val model = ModelCatalog.parse(json).single()

        assertThat(model.protocol).isEqualTo(PROTOCOL_RESPONSES)
    }

    @Test
    fun hidesProtocolsWithoutAnAdapter() {
        val json = """
            [{"id":"weird","name":"Weird","type":"chat","api":{"some-future-api":{}}}]
        """.trimIndent()

        val model = ModelCatalog.parse(json).single()

        assertThat(model.supportsChatCompletions).isFalse()
        assertThat(model.otherProtocolLabel).isEqualTo("some-future-api")
    }

    @Test
    fun treatsMissingProtocolMetadataAsSupported() {
        val model = ModelInfo(id = "unknown", name = "Unknown")

        assertThat(model.supportsChatCompletions).isTrue()
        assertThat(model.otherProtocolLabel).isNull()
    }

    @Test
    fun detectsFreeModels() {
        val models = ModelCatalog.parse(body)

        assertThat(models.first { it.id == "free-model" }.isFree).isTrue()
        assertThat(models.first { it.id == "kimi-k3" }.isFree).isFalse()
    }

    @Test
    fun acceptsABareArrayAndModelsWrapper() {
        assertThat(ModelCatalog.parse("""[{"id":"a","name":"A"}]""")).hasSize(1)
        assertThat(ModelCatalog.parse("""{"models":[{"id":"b","name":"B"}]}""")).hasSize(1)
    }

    @Test
    fun returnsEmptyForBrokenJson() {
        assertThat(ModelCatalog.parse("<html>502</html>")).isEmpty()
        assertThat(ModelCatalog.parse("")).isEmpty()
    }

    @Test
    fun searchMatchesNameIdAndFamilyIgnoringSeparators() {
        val models = ModelCatalog.parse(body)
        val kimi = models.first { it.id == "kimi-k3" }

        assertThat(ModelCatalog.matches("kimi", kimi)).isTrue()
        assertThat(ModelCatalog.matches("kimi k3", kimi)).isTrue()
        assertThat(ModelCatalog.matches("kimik3", kimi)).isTrue()
        assertThat(ModelCatalog.matches("claude", kimi)).isFalse()
        assertThat(ModelCatalog.matches("", kimi)).isTrue()
    }

    @Test
    fun sectionsPutRecentFirstAndKeepUnsupportedApart() {
        val models = ModelCatalog.parse(body)
        // Force a model onto a protocol no adapter speaks, to keep the unsupported
        // section covered now that Messages and Responses are supported.
        val withUnsupported = models + ModelInfo(
            id = "future-model",
            name = "Future",
            protocols = setOf("some-future-api"),
        )

        val sections = ModelCatalog.sections(
            withUnsupported,
            recentIds = listOf("free-model"),
            query = "",
        )

        assertThat(sections.map { it.title }).containsExactly(
            "Recent",
            "All models",
            "Other APIs, not supported yet",
        ).inOrder()
        assertThat(sections[0].models.map { it.id }).containsExactly("free-model")
        assertThat(sections[1].models.map { it.id })
            .containsExactly("claude-sonnet-5-5", "kimi-k3")
        assertThat(sections[2].models.map { it.id }).containsExactly("future-model")
        assertThat(sections[2].selectable).isFalse()
    }

    @Test
    fun sectionsWithoutRecentUseASingleList() {
        val models = ModelCatalog.parse(body)

        val sections = ModelCatalog.sections(models, recentIds = emptyList(), query = "")

        assertThat(sections.first().title).isNull()
        assertThat(sections.first().models.map { it.id })
            .containsExactly("claude-sonnet-5-5", "free-model", "kimi-k3")
    }

    @Test
    fun favouritesComeFirstAndAreNotRepeated() {
        val models = ModelCatalog.parse(body)

        val sections = ModelCatalog.sections(
            models,
            recentIds = listOf("free-model", "kimi-k3"),
            query = "",
            favoriteIds = setOf("kimi-k3"),
        )

        assertThat(sections.map { it.title }).containsExactly(
            "Favourites",
            "Recent",
            "All models",
        ).inOrder()
        assertThat(sections[0].models.map { it.id }).containsExactly("kimi-k3")
        assertThat(sections[1].models.map { it.id }).containsExactly("free-model")
        assertThat(sections[2].models.map { it.id }).containsExactly("claude-sonnet-5-5")
    }

    @Test
    fun searchCollapsesEverySectionIntoResults() {
        val models = ModelCatalog.parse(body)

        val sections = ModelCatalog.sections(models, recentIds = listOf("kimi-k3"), query = "claude")

        assertThat(sections).hasSize(1)
        assertThat(sections.single().title).isNull()
        assertThat(sections.single().models.map { it.id }).containsExactly("claude-sonnet-5-5")
    }

    @Test
    fun ignoresRecentIdsThatAreNotInTheCatalog() {
        val models = ModelCatalog.parse(body)

        val sections = ModelCatalog.sections(models, recentIds = listOf("gone"), query = "")

        assertThat(sections.none { it.title == "Recent" }).isTrue()
    }

    @Test
    fun parsesReasoningEffortLevels() {
        val json = """
            [{"id":"deepseek-v4.1-flash","name":"DeepSeek","type":"chat",
              "capabilities":{"reasoning":{"supported":true,"effort":["low","high","max"]}},
              "api":{"chat-completions":{}}}]
        """.trimIndent()

        val model = ModelCatalog.parse(json).single()

        assertThat(model.reasoningEfforts).containsExactly("low", "high", "max").inOrder()
    }

    @Test
    fun modelsWithoutReasoningHaveNoEffortLevels() {
        val json = """[{"id":"plain","name":"Plain","type":"chat","api":{"chat-completions":{}}}]"""

        assertThat(ModelCatalog.parse(json).single().reasoningEfforts).isEmpty()
    }

    @Test
    fun readsImageSupportFromModalities() {
        val json = """
            [{"id":"vision","name":"Vision","type":"chat",
              "modalities":{"input":["text","image/png","image/jpeg"],"output":["text"]},
              "api":{"chat-completions":{}}},
             {"id":"textonly","name":"Text","type":"chat",
              "modalities":{"input":["text"],"output":["text"]},
              "api":{"chat-completions":{}}}]
        """.trimIndent()

        val models = ModelCatalog.parse(json)

        assertThat(models.first { it.id == "vision" }.supportsImages).isTrue()
        assertThat(models.first { it.id == "textonly" }.supportsImages).isFalse()
    }

    @Test
    fun deDuplicatesModelsById() {
        val models = ModelCatalog.parse(
            """[{"id":"x","name":"X"},{"id":"x","name":"X again"}]""",
        )

        assertThat(models).hasSize(1)
    }
}
