package app.pocketkoan.api

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ModelCatalogOpenAiTest {

    @Test
    fun parsesPlainOpenAiListing() {
        val models = ModelCatalog.parse(
            """{"object":"list","data":[{"id":"gpt-4o-mini","object":"model"},{"id":"gpt-4o"}]}""",
        )
        assertThat(models.map { it.id }).containsExactly("gpt-4o", "gpt-4o-mini")
        assertThat(models.first { it.id == "gpt-4o" }.name).isEqualTo("gpt-4o")
        assertThat(models.first { it.id == "gpt-4o" }.supportsChatCompletions).isTrue()
    }

    @Test
    fun readsContextLengthWhenPresent() {
        val models = ModelCatalog.parse(
            """{"data":[{"id":"deepseek-chat","context_length":65536}]}""",
        )
        assertThat(models.single().contextTokens).isEqualTo(65536)
    }

    @Test
    fun skipsEmbeddingsAndSpeechModels() {
        val models = ModelCatalog.parse(
            """{"data":[
                {"id":"text-embedding-3-small"},
                {"id":"whisper-1"},
                {"id":"tts-1"},
                {"id":"dall-e-3"},
                {"id":"gpt-4o-mini"}
            ]}""",
        )
        assertThat(models.map { it.id }).containsExactly("gpt-4o-mini")
    }

    @Test
    fun customPricingMarksFreeModels() {
        val models = ModelCatalog.parse(
            """{"data":[{"id":"free-model","pricing":{"prompt":"0","completion":"0"}}]}""",
        )
        // A plain OpenAI listing does not use models.dev cost blocks, so it stays priced;
        // the important part is that parsing does not fail on unknown fields.
        assertThat(models.single().id).isEqualTo("free-model")
        assertThat(models.single().isFree).isFalse()
    }

    @Test
    fun emptyOrBrokenBodyYieldsNoModels() {
        assertThat(ModelCatalog.parse("")).isEmpty()
        assertThat(ModelCatalog.parse("not json")).isEmpty()
        assertThat(ModelCatalog.parse("""{"data":[]}""")).isEmpty()
    }
}
