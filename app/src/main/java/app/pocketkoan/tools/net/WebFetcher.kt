package app.pocketkoan.tools.net

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Awaits an OkHttp call without occupying a thread; cancelling the coroutine cancels the
 * call. The caller owns the returned response and must close it.
 */
internal suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation {
        runCatching { cancel() }
    }
    val callback = object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            if (continuation.isActive) {
                continuation.resume(response)
            } else {
                // The coroutine was cancelled while the response was in flight.
                runCatching { response.close() }
            }
        }
    }
    try {
        enqueue(callback)
    } catch (e: Throwable) {
        if (continuation.isActive) continuation.resumeWithException(e)
    }
}

/** Address policy, separate from the fetcher so tests can allow a local mock server. */
fun interface AddressPolicy {
    fun allow(address: InetAddress): Boolean
}

data class FetchOutcome(
    val ok: Boolean,
    val requestedUrl: String,
    val finalUrl: String,
    val title: String,
    val contentType: String,
    val bytes: Int,
    val truncated: Boolean,
    val upgradedToHttps: Boolean,
    val text: String,
    val error: FetchError? = null,
    /** Raw bytes for a binary document (a PDF); [text] is empty until it is extracted. */
    val binary: ByteArray? = null,
) {
    companion object {
        fun failure(url: String, error: FetchError): FetchOutcome = FetchOutcome(
            ok = false,
            requestedUrl = url,
            finalUrl = url,
            title = "",
            contentType = "",
            bytes = 0,
            truncated = false,
            upgradedToHttps = false,
            text = "",
            error = error,
        )
    }
}

sealed class FetchError(val message: String) {
    class InvalidUrl(message: String) : FetchError(message)
    class BlockedAddress(message: String) : FetchError(message)
    class Http(val code: Int, message: String) : FetchError(message)
    class UnsupportedType(val mime: String, message: String) : FetchError(message)
    class TooLarge(message: String) : FetchError(message)
    class Timeout(message: String) : FetchError(message)
    class NoNetwork(message: String) : FetchError(message)
    class RedirectLimit(message: String) : FetchError(message)

    /** The response arrived, but it is a bot check / captcha or a JS-only shell. */
    class Unreadable(message: String) : FetchError(message)
}

/**
 * Reads one public page. Never throws (except coroutine cancellation): every failure becomes
 * a [FetchOutcome] with an error the model can explain to the user.
 */
class WebFetcher(
    client: OkHttpClient = defaultClient(),
    private val policy: AddressPolicy = AddressPolicy { UrlGuard.isPublicAddress(it) },
    private val maxBytes: Int = 2 * 1024 * 1024,
    private val maxRedirects: Int = 5,
) {
    private var allowedPort: Int? = null
    private var testMode: Boolean = false

    /**
     * Test seam. MockWebServer listens on plain http at a loopback address on a random port,
     * all of which the production guard rejects. This constructor is internal, so the
     * relaxed path is not part of the app-facing API.
     */
    internal constructor(
        client: OkHttpClient,
        policy: AddressPolicy,
        maxBytes: Int = 2 * 1024 * 1024,
        maxRedirects: Int = 5,
        allowedPort: Int?,
        testMode: Boolean,
    ) : this(client, policy, maxBytes, maxRedirects) {
        this.allowedPort = allowedPort
        this.testMode = testMode
    }

    private fun check(rawUrl: String): GuardResult {
        val result = UrlGuard.check(rawUrl, allowedPort)
        if (!testMode) return result
        return when {
            result is GuardResult.Allowed && result.upgradedToHttps ->
                GuardResult.Allowed(URI(rawUrl), upgradedToHttps = true)
            result is GuardResult.Rejected &&
                result.reason == GuardResult.Reason.BLOCKED_HOST ->
                runCatching { URI(rawUrl) }.getOrNull()
                    ?.let { GuardResult.Allowed(it, upgradedToHttps = false) }
                    ?: result
            else -> result
        }
    }

    private val http: OkHttpClient = client.newBuilder()
        .followRedirects(false)
        .cookieJar(CookieJar.NO_COOKIES)
        .dns(
            Dns { hostname ->
                val resolved = Dns.SYSTEM.lookup(hostname)
                val allowed = resolved.filter(policy::allow)
                // Failing here is the point: the socket only ever sees checked addresses.
                if (allowed.isEmpty()) throw UnknownHostException(hostname)
                allowed
            },
        )
        .build()

    suspend fun fetch(rawUrl: String, maxChars: Int = DEFAULT_CHARS): FetchOutcome =
        withContext(Dispatchers.IO) {
            try {
                fetchBlocking(rawUrl, maxChars)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (timeout: SocketTimeoutException) {
                FetchOutcome.failure(rawUrl, FetchError.Timeout("the site did not respond in time"))
            } catch (timeout: InterruptedIOException) {
                FetchOutcome.failure(rawUrl, FetchError.Timeout("the site did not respond in time"))
            } catch (dns: UnknownHostException) {
                FetchOutcome.failure(
                    rawUrl,
                    FetchError.NoNetwork("this address could not be resolved"),
                )
            } catch (connect: ConnectException) {
                FetchOutcome.failure(rawUrl, FetchError.NoNetwork("cannot connect"))
            } catch (other: IOException) {
                FetchOutcome.failure(
                    rawUrl,
                    FetchError.NoNetwork(other.message ?: "network error"),
                )
            } catch (other: Exception) {
                FetchOutcome.failure(
                    rawUrl,
                    FetchError.NoNetwork(other.message ?: "network error"),
                )
            }
        }

    private suspend fun fetchBlocking(rawUrl: String, maxChars: Int): FetchOutcome {
        val checked = when (val guard = check(rawUrl)) {
            is GuardResult.Allowed -> guard
            is GuardResult.Rejected -> return FetchOutcome.failure(
                rawUrl,
                rejectionError(guard.reason),
            )
        }

        var current = checked.uri.toString().toHttpUrlOrNull()
            ?: return FetchOutcome.failure(rawUrl, FetchError.InvalidUrl("this is not a valid URL"))
        var upgraded = checked.upgradedToHttps
        var redirects = 0

        while (true) {
            // OkHttp adds Accept-Encoding: gzip itself and transparently decodes it, so the
            // bytes checked below are the decompressed response body.
            val request = Request.Builder()
                .url(current)
                .header("User-Agent", BROWSER_USER_AGENT)
                .header("Accept", ACCEPT)
                .header("Accept-Language", ACCEPT_LANGUAGE)
                .get()
                .build()

            val response = http.newCall(request).awaitResponse()
            try {
                val code = response.code

                if (code in REDIRECT_CODES) {
                    if (redirects >= maxRedirects) {
                        return failed(
                            rawUrl,
                            FetchError.RedirectLimit("too many redirects"),
                            current,
                            upgraded,
                        )
                    }

                    val location = response.header("Location")
                        ?: return failed(
                            rawUrl,
                            FetchError.Http(code, "HTTP $code redirect without a location"),
                            current,
                            upgraded,
                        )

                    val next = runCatching { current.resolve(location) }.getOrNull()
                        ?: return failed(
                            rawUrl,
                            FetchError.InvalidUrl("bad redirect target"),
                            current,
                            upgraded,
                        )

                    when (val guard = check(next.toString())) {
                        is GuardResult.Allowed -> {
                            current = guard.uri.toString().toHttpUrlOrNull()
                                ?: return failed(
                                    rawUrl,
                                    FetchError.InvalidUrl("bad redirect target"),
                                    current,
                                    upgraded,
                                )
                            upgraded = upgraded || guard.upgradedToHttps
                            redirects++
                            continue
                        }
                        is GuardResult.Rejected -> return failed(
                            rawUrl,
                            rejectionError(guard.reason),
                            current,
                            upgraded,
                        )
                    }
                }

                if (!response.isSuccessful) {
                    return failed(
                        rawUrl,
                        FetchError.Http(code, httpSentence(code)),
                        current,
                        upgraded,
                        mimeOf(response),
                    )
                }

                val mime = mimeOf(response)
                if (mime == PDF_TYPE) {
                    // A PDF link is a document, not a page: hand the bytes back so the
                    // caller can extract its text layer instead of rejecting the link.
                    val declared = response.body.contentLength()
                    if (declared > MAX_PDF_BYTES) return tooLarge(rawUrl, current, upgraded, mime)
                    val bytes = readCapped(response.body.byteStream(), MAX_PDF_BYTES)
                        ?: return tooLarge(rawUrl, current, upgraded, mime)
                    return FetchOutcome(
                        ok = true,
                        requestedUrl = rawUrl,
                        finalUrl = current.toString(),
                        title = current.encodedPath.substringAfterLast('/').ifBlank { "document.pdf" },
                        contentType = mime,
                        bytes = bytes.size,
                        truncated = false,
                        upgradedToHttps = upgraded,
                        text = "",
                        binary = bytes,
                    )
                }
                if (!isReadableType(mime)) {
                    return failed(
                        rawUrl,
                        FetchError.UnsupportedType(
                            mime.ifBlank { "unknown" },
                            "this link is ${mime.ifBlank { "a binary file" }}, not readable text; " +
                                "ask the user to attach the file instead",
                        ),
                        current,
                        upgraded,
                        mime,
                    )
                }

                val declared = response.body.contentLength()
                if (declared > maxBytes) {
                    return tooLarge(rawUrl, current, upgraded, mime)
                }

                val bytes = readCapped(response.body.byteStream())
                    ?: return tooLarge(rawUrl, current, upgraded, mime)

                val charset = response.body.contentType()?.charset()
                val page = if (mime in HTML_TYPES) {
                    HtmlText.extractBytes(bytes, charset, current.toString(), maxChars)
                } else {
                    HtmlText.extractRaw(bytes, charset, maxChars)
                }

                val blocked = page.blocked
                if (blocked != null) {
                    val message = when (blocked) {
                        PageBlock.BOT_CHECK -> "page is a bot check / captcha; cannot be read as text"
                        PageBlock.JAVASCRIPT_ONLY -> "page is JS-only; cannot be read as text"
                    }
                    return FetchOutcome(
                        ok = false,
                        requestedUrl = rawUrl,
                        finalUrl = current.toString(),
                        title = page.title,
                        contentType = mime,
                        bytes = bytes.size,
                        truncated = false,
                        upgradedToHttps = upgraded,
                        text = "",
                        error = FetchError.Unreadable(message),
                    )
                }

                return FetchOutcome(
                    ok = true,
                    requestedUrl = rawUrl,
                    finalUrl = current.toString(),
                    title = page.title,
                    contentType = mime,
                    bytes = bytes.size,
                    truncated = page.truncated,
                    upgradedToHttps = upgraded,
                    text = page.text,
                )
            } finally {
                response.close()
            }
        }
    }

    private fun tooLarge(
        rawUrl: String,
        finalUrl: HttpUrl,
        upgraded: Boolean,
        mime: String,
    ): FetchOutcome = failed(
        rawUrl,
        FetchError.TooLarge("the page is larger than the $maxBytes byte limit"),
        finalUrl,
        upgraded,
        mime,
    )

    private fun failed(
        rawUrl: String,
        error: FetchError,
        finalUrl: HttpUrl? = null,
        upgraded: Boolean = false,
        contentType: String = "",
    ): FetchOutcome = FetchOutcome(
        ok = false,
        requestedUrl = rawUrl,
        finalUrl = finalUrl?.toString() ?: rawUrl,
        title = "",
        contentType = contentType,
        bytes = 0,
        truncated = false,
        upgradedToHttps = upgraded,
        error = error,
        text = "",
    )

    /** Reads at most [cap] bytes; null means the body crossed the limit. */
    private fun readCapped(stream: InputStream, cap: Int = maxBytes): ByteArray? {
        val limit = if (cap >= Int.MAX_VALUE) Int.MAX_VALUE else cap + 1
        val out = ByteArrayOutputStream(limit.coerceIn(0, 8 * 1024))
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (total < limit) {
            val read = stream.read(buffer, 0, minOf(buffer.size, limit - total))
            if (read < 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return if (total > cap) null else out.toByteArray()
    }

    private fun mimeOf(response: Response): String =
        response.body.contentType()?.let { "${it.type}/${it.subtype}".lowercase() }.orEmpty()

    private fun isReadableType(mime: String): Boolean =
        mime in ALLOWED_TYPES ||
            (mime.startsWith("application/") && mime.endsWith("+json")) ||
            mime == "text/json" ||
            mime == "application/rss+xml" ||
            mime == "application/atom+xml"

    private fun rejectionError(reason: GuardResult.Reason): FetchError = when (reason) {
        GuardResult.Reason.BLOCKED_HOST ->
            FetchError.BlockedAddress("local or private address")
        GuardResult.Reason.NOT_HTTPS ->
            FetchError.InvalidUrl("only https links are supported")
        GuardResult.Reason.HAS_USERINFO ->
            FetchError.InvalidUrl("links with a username or password are not allowed")
        GuardResult.Reason.BAD_PORT ->
            FetchError.InvalidUrl("only the default https port is supported")
        GuardResult.Reason.MALFORMED ->
            FetchError.InvalidUrl("this is not a valid URL")
    }

    companion object {
        const val DEFAULT_CHARS = 12_000
        const val MAX_CHARS = 32_000

        private const val ACCEPT =
            "text/html,application/xhtml+xml,application/xml;q=0.9," +
                "application/json;q=0.8,text/plain;q=0.8,*/*;q=0.1"

        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

        private const val PDF_TYPE = "application/pdf"

        private val HTML_TYPES = setOf("text/html", "application/xhtml+xml")

        private val ALLOWED_TYPES = HTML_TYPES + setOf(
            "text/plain",
            "text/markdown",
            "application/json",
            "application/xml",
            "text/xml",
            "text/csv",
        )

        /** PDFBox is fed untrusted bytes here, so a document from a link stays small. */
        private const val MAX_PDF_BYTES = 16 * 1024 * 1024

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()

        fun httpSentence(code: Int): String = when (code) {
            401 -> "the site requires a login"
            403 -> "the site refused access and blocks automated requests"
            404 -> "the page was not found"
            408 -> "the site timed out waiting for the request"
            429 -> "rate limited by the site; try again later"
            in 500..599 -> "the site is unavailable (server error)"
            else -> "the request was rejected"
        }
    }
}
