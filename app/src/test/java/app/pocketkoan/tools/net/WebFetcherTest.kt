package app.pocketkoan.tools.net

import com.google.common.truth.Truth.assertThat
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

class WebFetcherTest {

    private lateinit var server: MockWebServer

    @Before
    fun startServer() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun stopServer() {
        server.close()
    }

    @Test
    fun fetchesHtmlAndExtractsTitleAndText() {
        server.enqueue(
            htmlResponse(
                """
                <html><head><title>Hello</title></head>
                <body><main><p>First paragraph.</p><p>Second paragraph.</p></main></body>
                </html>
                """.trimIndent(),
            ),
        )

        val outcome = runBlocking { fetcher().fetch(baseUrl) }

        assertThat(outcome.ok).isTrue()
        assertThat(outcome.error).isNull()
        assertThat(outcome.title).isEqualTo("Hello")
        assertThat(outcome.text).contains("First paragraph.")
        assertThat(outcome.text).contains("Second paragraph.")
        assertThat(outcome.contentType).isEqualTo("text/html")
        assertThat(outcome.finalUrl).isEqualTo(baseUrl)
        assertThat(outcome.bytes).isGreaterThan(0)
    }

    @Test
    fun followsRedirect() {
        server.enqueue(
            MockResponse.Builder()
                .code(302)
                .addHeader("Location", "/next")
                .build(),
        )
        server.enqueue(
            htmlResponse(
                "<html><head><title>Next</title></head><body><p>Arrived.</p></body></html>",
            ),
        )

        val outcome = runBlocking { fetcher().fetch(baseUrl) }

        assertThat(outcome.ok).isTrue()
        assertThat(outcome.finalUrl).isEqualTo(server.url("/next").toString())
        assertThat(outcome.title).isEqualTo("Next")
        assertThat(outcome.text).contains("Arrived.")
        assertThat(server.requestCount).isEqualTo(2)
    }

    @Test
    fun tooManyRedirectsFail() {
        repeat(6) { index ->
            server.enqueue(
                MockResponse.Builder()
                    .code(302)
                    .addHeader("Location", "/redirect-$index")
                    .build(),
            )
        }

        val outcome = runBlocking { fetcher(maxRedirects = 5).fetch(baseUrl) }

        assertThat(outcome.ok).isFalse()
        assertThat(outcome.error).isInstanceOf(FetchError.RedirectLimit::class.java)
        assertThat(server.requestCount).isAtLeast(6)
    }

    @Test
    fun rejectsNonTextContentType() {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "image/png")
                .body("PNG")
                .build(),
        )

        val outcome = runBlocking { fetcher().fetch(baseUrl) }

        assertThat(outcome.ok).isFalse()
        val error = outcome.error
        assertThat(error).isInstanceOf(FetchError.UnsupportedType::class.java)
        val unsupported = error as FetchError.UnsupportedType
        assertThat(unsupported.mime).isEqualTo("image/png")
        assertThat(unsupported.message).contains("attach")
    }

    @Test
    fun aPdfIsHandedBackAsBytesForExtraction() {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "application/pdf")
                .body("%PDF-1.4 test")
                .build(),
        )

        val outcome = runBlocking { fetcher().fetch(baseUrl) }

        assertThat(outcome.ok).isTrue()
        assertThat(outcome.contentType).isEqualTo("application/pdf")
        // A PDF link is a document: the caller extracts the text layer instead of the
        // fetcher rejecting it as non-text.
        assertThat(outcome.binary).isNotNull()
        assertThat(outcome.text).isEmpty()
    }

    @Test
    fun rejectsBodyOverTheCap() {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "text/plain; charset=utf-8")
                .chunkedBody("x".repeat(2048), 256)
                .build(),
        )

        val outcome = runBlocking { fetcher(maxBytes = 1024).fetch(baseUrl) }

        assertThat(outcome.ok).isFalse()
        assertThat(outcome.error).isInstanceOf(FetchError.TooLarge::class.java)
    }

    @Test
    fun mapsHttpErrorsToCodes() {
        val fetcher = fetcher()
        for (code in listOf(404, 403, 429, 500)) {
            server.enqueue(
                MockResponse.Builder()
                    .code(code)
                    .body("error")
                    .build(),
            )

            val outcome = runBlocking { fetcher.fetch("$baseUrl?code=$code") }

            assertThat(outcome.ok).isFalse()
            val error = outcome.error
            assertThat(error).isInstanceOf(FetchError.Http::class.java)
            val http = error as FetchError.Http
            assertThat(http.code).isEqualTo(code)
            assertThat(http.message).isNotEmpty()
        }
    }

    @Test
    fun delayedResponseTimesOut() {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "text/html")
                .headersDelay(2, TimeUnit.SECONDS)
                .body("<p>late</p>")
                .build(),
        )
        val client = OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .readTimeout(300, TimeUnit.MILLISECONDS)
            .callTimeout(5, TimeUnit.SECONDS)
            .build()

        val outcome = runBlocking { fetcher(client = client).fetch(baseUrl) }

        assertThat(outcome.ok).isFalse()
        assertThat(outcome.error).isInstanceOf(FetchError.Timeout::class.java)
    }

    @Test
    fun rejectsLoopbackLiteralBeforeNetwork() {
        val outcome = runBlocking {
            WebFetcher(OkHttpClient.Builder().proxy(Proxy.NO_PROXY).build())
                .fetch("https://127.0.0.1/")
        }

        assertThat(outcome.ok).isFalse()
        assertThat(outcome.error).isInstanceOf(FetchError.BlockedAddress::class.java)
    }

    @Test
    fun returnsJsonAsText() {
        val json = """{"ok":true,"items":[1,2],"title":"Привет"}"""
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "application/json; charset=utf-8")
                .body(json)
                .build(),
        )

        val outcome = runBlocking { fetcher().fetch(baseUrl) }

        assertThat(outcome.ok).isTrue()
        assertThat(outcome.contentType).isEqualTo("application/json")
        assertThat(outcome.title).isEmpty()
        assertThat(outcome.text).isEqualTo(json)
    }

    @Test
    fun returnsTextPlainAsText() {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "text/plain; charset=utf-8")
                .body("  plain text body  ")
                .build(),
        )

        val outcome = runBlocking { fetcher().fetch(baseUrl) }

        assertThat(outcome.ok).isTrue()
        assertThat(outcome.contentType).isEqualTo("text/plain")
        assertThat(outcome.text).isEqualTo("plain text body")
    }

    @Test
    fun truncatesLongTextAndFlagsIt() {
        server.enqueue(htmlResponse("<html><body><p>${"word ".repeat(500)}</p></body></html>"))

        val outcome = runBlocking { fetcher().fetch(baseUrl, maxChars = 100) }

        assertThat(outcome.ok).isTrue()
        assertThat(outcome.truncated).isTrue()
        assertThat(outcome.text).hasLength(100)
    }

    @Test
    fun reportsJavaScriptOnlyPagesAsUnreadable() {
        val scripts = "<script>" + "var x = 1;".repeat(600) + "</script>"
        server.enqueue(
            htmlResponse(
                "<html><head><title>App</title>$scripts</head>" +
                    "<body><div id=\"root\"></div></body></html>",
            ),
        )

        val outcome = runBlocking { fetcher().fetch(baseUrl) }

        assertThat(outcome.ok).isFalse()
        val error = outcome.error
        assertThat(error).isInstanceOf(FetchError.Unreadable::class.java)
        val unreadable = error as FetchError.Unreadable
        assertThat(unreadable.message).contains("JS-only")
        assertThat(unreadable.message).contains("cannot be read as text")
    }

    @Test
    fun reportsBotCheckPagesAsUnreadable() {
        server.enqueue(
            htmlResponse(
                "<html><head><title>Just a moment...</title></head>" +
                    "<body><div id=\"cf-challenge-running\">Checking your browser.</div></body></html>",
            ),
        )

        val outcome = runBlocking { fetcher().fetch(baseUrl) }

        assertThat(outcome.ok).isFalse()
        val error = outcome.error
        assertThat(error).isInstanceOf(FetchError.Unreadable::class.java)
        val unreadable = error as FetchError.Unreadable
        assertThat(unreadable.message).contains("bot check")
        assertThat(unreadable.message).contains("cannot be read as text")
    }

    private val baseUrl: String
        get() = server.url("/page").toString()

    /**
     * MockWebServer listens on a loopback address and a random port, both of which the strict
     * UrlGuard rejects. testMode is the explicit test seam; production leaves it false.
     */
    private fun fetcher(
        client: OkHttpClient = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).build(),
        maxBytes: Int = 2 * 1024 * 1024,
        maxRedirects: Int = 5,
    ): WebFetcher = WebFetcher(
        client = client,
        policy = AddressPolicy { true },
        maxBytes = maxBytes,
        maxRedirects = maxRedirects,
        allowedPort = server.port,
        testMode = true,
    )

    private fun htmlResponse(html: String): MockResponse =
        MockResponse.Builder()
            .code(200)
            .addHeader("Content-Type", "text/html; charset=utf-8")
            .body(html)
            .build()
}
