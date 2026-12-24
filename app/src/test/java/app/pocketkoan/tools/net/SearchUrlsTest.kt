package app.pocketkoan.tools.net

import com.google.common.truth.Truth.assertThat
import java.util.Base64
import org.junit.Test

class SearchUrlsTest {

    @Test
    fun normalizeDropsFragmentTrackingAndDefaultPort() {
        assertThat(
            SearchUrls.normalize(" HTTPS://Example.COM:443/path?utm_source=x&a=1&fbclid=y#frag "),
        ).isEqualTo("https://example.com/path?a=1")
        assertThat(SearchUrls.normalize("http://example.com")).isEqualTo("http://example.com/")
    }

    @Test
    fun normalizeRejectsNonHttpSchemesAndMalformedUrls() {
        val invalid = listOf(
            "javascript:alert(1)",
            "ftp://example.com/file",
            "file:///etc/passwd",
            "not a url",
            "",
            "https://",
        )
        invalid.forEach { assertThat(SearchUrls.normalize(it)).isNull() }
    }

    @Test
    fun resolveUnwrapsDuckDuckGoRedirect() {
        val raw = "//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fpath%3Fa%3D1%26b%3D2&rut=abc"

        assertThat(SearchUrls.resolve(raw)).isEqualTo("https://example.com/path?a=1&b=2")
    }

    @Test
    fun resolveRejectsDuckDuckGoAds() {
        assertThat(SearchUrls.resolve("https://duckduckgo.com/y.js?ad_domain=shop.example&u3=abc"))
            .isNull()
        assertThat(
            SearchUrls.resolve(
                "https://duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2F&ad_domain=shop.example",
            ),
        ).isNull()
    }

    @Test
    fun resolveUnwrapsBingClickRedirect() {
        val target = "https://example.com/target?x=1"
        val encoded = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(target.toByteArray(Charsets.UTF_8))

        assertThat(SearchUrls.resolve("https://www.bing.com/ck/a?!&&p=abc&u=a1$encoded&ntb=1"))
            .isEqualTo(target)
    }

    @Test
    fun resolveRejectsBingClickRedirectWithNonHttpTarget() {
        val encoded = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("javascript:alert(1)".toByteArray(Charsets.UTF_8))

        assertThat(SearchUrls.resolve("https://www.bing.com/ck/a?u=a1$encoded")).isNull()
    }

    @Test
    fun dedupeKeepsValidUniqueResultsInOrder() {
        val results = listOf(
            SearchResult("A", "https://example.com/a?utm_source=x#f", "s1"),
            SearchResult("B", "https://example.com/a", "s2"),
            SearchResult("C", "https://example.org/c", "s3"),
            SearchResult("Bad", "javascript:alert(1)", "s4"),
        )

        val deduped = SearchUrls.dedupe(results, limit = 10)

        assertThat(deduped.map { it.title }).containsExactly("A", "C").inOrder()
        assertThat(deduped[0].url).isEqualTo("https://example.com/a")
    }
}
