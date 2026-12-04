package app.pocketkoan.tools.net

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class WikipediaSearchTest {

    private val json = """
        {
          "batchcomplete": "",
          "query": {
            "search": [
              {
                "title": "Дифференциальное уравнение",
                "snippet": "<span class=\"searchmatch\">уравнение</span>, связывающее функцию"
              },
              {
                "title": "Уравнение теплопроводности",
                "snippet": "параболическое <b>уравнение</b>"
              }
            ]
          }
        }
    """.trimIndent()

    @Test
    fun parsesTitlesUrlsAndSnippets() {
        val results = WikipediaSearch().parse(json, "ru", limit = 10)

        assertThat(results).hasSize(2)
        val first = results[0]
        assertThat(first.title).isEqualTo("Дифференциальное уравнение")
        assertThat(first.url)
            .isEqualTo("https://ru.wikipedia.org/wiki/%D0%94%D0%B8%D1%84%D1%84" +
                "%D0%B5%D1%80%D0%B5%D0%BD%D1%86%D0%B8%D0%B0%D0%BB%D1%8C%D0%BD" +
                "%D0%BE%D0%B5_%D1%83%D1%80%D0%B0%D0%B2%D0%BD%D0%B5%D0%BD%D0%B8%D0%B5")
        assertThat(first.snippet).isEqualTo("уравнение, связывающее функцию")
        assertThat(first.snippet).doesNotContain("<span")
        assertThat(results[1].url).contains("_")
    }

    @Test
    fun picksTheLanguageFromTheScript() {
        val provider = WikipediaSearch()

        assertThat(provider.languageFor("дифференциальное уравнение")).isEqualTo("ru")
        assertThat(provider.languageFor("kotlin coroutines")).isEqualTo("en")
        assertThat(provider.languageFor("2^256 mod 1000000007")).isEqualTo("en")
    }

    @Test
    fun respectsTheLimit() {
        assertThat(WikipediaSearch().parse(json, "ru", limit = 1)).hasSize(1)
    }

    @Test
    fun brokenJsonYieldsNothing() {
        assertThat(WikipediaSearch().parse("{not json", "ru", 10)).isEmpty()
        assertThat(WikipediaSearch().parse("""{"query":{}}""", "ru", 10)).isEmpty()
        assertThat(WikipediaSearch().parse("", "ru", 10)).isEmpty()
    }

    @Test
    fun reportsItsNameForTheChain() {
        assertThat(WikipediaSearch().name).isEqualTo("wikipedia")
    }
}
