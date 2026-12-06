package app.pocketkoan.api

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ProviderConfigTest {

    @Test
    fun subscriptionPlansShareTheGatewayAndTheKey() {
        val go = ProviderConfig(ProviderPreset.OPENCODE_GO)
        assertThat(go.chatUrl)
            .isEqualTo("https://opencode.ai/inference/go/openai/v1/chat/completions")
        assertThat(go.modelsUrl).isEqualTo("https://opencode.ai/inference/go/v1/models")
        assertThat(go.usageUrl).isEqualTo("https://opencode.ai/inference/go/v1/usage")

        listOf(
            ProviderPreset.OPENCODE_GO,
            ProviderPreset.OPENCODE_PLUS,
            ProviderPreset.OPENCODE_TEAMS,
        ).forEach { preset ->
            assertThat(preset.keySlot).isEqualTo("opencode")
            assertThat(preset.baseUrl).isEqualTo(ProviderPreset.OPENCODE_BASE_URL)
            assertThat(preset.isSubscription).isTrue()
        }
    }

    @Test
    fun zenIsSeparateAndHasNoUsageEndpoint() {
        val zen = ProviderConfig(ProviderPreset.OPENCODE_ZEN)
        assertThat(zen.chatUrl).isEqualTo("https://opencode.ai/zen/v1/chat/completions")
        assertThat(zen.modelsUrl).isEqualTo("https://opencode.ai/zen/v1/models")
        assertThat(zen.usageUrl).isNull()
        assertThat(ProviderPreset.OPENCODE_ZEN.keySlot).isEqualTo("zen")
    }

    @Test
    fun directProvidersUseTheirOpenAiCompatibleRoot() {
        val expected = mapOf(
            ProviderPreset.OPENAI to "https://api.openai.com/v1",
            ProviderPreset.ANTHROPIC to "https://api.anthropic.com/v1",
            ProviderPreset.XAI to "https://api.x.ai/v1",
            ProviderPreset.OPENROUTER to "https://openrouter.ai/api/v1",
            ProviderPreset.DEEPSEEK to "https://api.deepseek.com/v1",
            ProviderPreset.GROQ to "https://api.groq.com/openai/v1",
        )
        expected.forEach { (preset, base) ->
            val config = ProviderConfig(preset)
            assertThat(config.chatUrl).isEqualTo("$base/chat/completions")
            assertThat(config.modelsUrl).isEqualTo("$base/models")
            assertThat(config.usageUrl).isNull()
            assertThat(preset.group).isEqualTo(ProviderGroup.DIRECT)
        }
    }

    @Test
    fun everyPresetHasItsOwnKeySlotExceptTheSharedPlans() {
        val slots = ProviderPreset.entries
            .filterNot { it.group == ProviderGroup.OPENCODE && it != ProviderPreset.OPENCODE_ZEN }
            .map { it.keySlot }
        assertThat(slots).containsNoDuplicates()
        assertThat(ProviderPreset.OPENCODE_GO.keySlot)
            .isEqualTo(ProviderPreset.OPENCODE_TEAMS.keySlot)
    }

    @Test
    fun customProviderUsesTheSavedBase() {
        val config = ProviderConfig(ProviderPreset.CUSTOM, "https://api.deepseek.com/v1")
        assertThat(config.chatUrl).isEqualTo("https://api.deepseek.com/v1/chat/completions")
        assertThat(config.modelsUrl).isEqualTo("https://api.deepseek.com/v1/models")
        assertThat(config.usageUrl).isNull()
        assertThat(config.isCustom).isTrue()
    }

    @Test
    fun addsV1WhenOnlyAHostIsGiven() {
        assertThat(ProviderConfig.normalizeBaseUrl("api.openai.com"))
            .isEqualTo("https://api.openai.com/v1")
        assertThat(ProviderConfig.normalizeBaseUrl("https://openrouter.ai"))
            .isEqualTo("https://openrouter.ai/v1")
    }

    @Test
    fun keepsAnExplicitPath() {
        assertThat(ProviderConfig.normalizeBaseUrl("https://openrouter.ai/api/v1"))
            .isEqualTo("https://openrouter.ai/api/v1")
        assertThat(ProviderConfig.normalizeBaseUrl("http://192.168.1.10:11434/v1/"))
            .isEqualTo("http://192.168.1.10:11434/v1")
    }

    @Test
    fun cutsAPastedEndpointBackToItsBase() {
        assertThat(ProviderConfig.normalizeBaseUrl("https://api.openai.com/v1/chat/completions"))
            .isEqualTo("https://api.openai.com/v1")
        assertThat(ProviderConfig.normalizeBaseUrl("https://api.openai.com/v1/models"))
            .isEqualTo("https://api.openai.com/v1")
    }

    @Test
    fun allowsHttpForLocalServers() {
        assertThat(ProviderConfig.normalizeBaseUrl("http://10.0.2.2:1234/v1"))
            .isEqualTo("http://10.0.2.2:1234/v1")
    }

    @Test
    fun rejectsWhatCannotBeABaseUrl() {
        assertThat(ProviderConfig.normalizeBaseUrl("")).isNull()
        assertThat(ProviderConfig.normalizeBaseUrl("   ")).isNull()
        assertThat(ProviderConfig.normalizeBaseUrl("ftp://example.com")).isNull()
        assertThat(ProviderConfig.normalizeBaseUrl("https://user:pass@example.com")).isNull()
        assertThat(ProviderConfig.normalizeBaseUrl("https://example.com/v1?x=1")).isNull()
        assertThat(ProviderConfig.normalizeBaseUrl("not a url")).isNull()
    }

    @Test
    fun readsStoredPresetsAndFallsBackToGo() {
        assertThat(ProviderPreset.from("zen")).isEqualTo(ProviderPreset.OPENCODE_ZEN)
        assertThat(ProviderPreset.from("anthropic")).isEqualTo(ProviderPreset.ANTHROPIC)
        assertThat(ProviderPreset.from(null)).isEqualTo(ProviderPreset.OPENCODE_GO)
        assertThat(ProviderPreset.from("garbage")).isEqualTo(ProviderPreset.OPENCODE_GO)
    }

    @Test
    fun migratesTheOldTwoProviderSetting() {
        assertThat(ProviderPreset.fromLegacy("custom")).isEqualTo(ProviderPreset.CUSTOM)
        assertThat(ProviderPreset.fromLegacy("opencode")).isEqualTo(ProviderPreset.OPENCODE_GO)
        assertThat(ProviderPreset.fromLegacy(null)).isEqualTo(ProviderPreset.OPENCODE_GO)
    }
}
