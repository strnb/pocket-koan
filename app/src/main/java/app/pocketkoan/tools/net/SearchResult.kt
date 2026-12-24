package app.pocketkoan.tools.net

import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** One search hit. */
data class SearchResult(
    val title: String,
    val url: String,
    val snippet: String,
)

/** What a provider returned: hits, or the reason it could not answer. */
sealed interface ProviderResult {
    data class Success(val results: List<SearchResult>) : ProviderResult

    data class Failure(val reason: String) : ProviderResult
}

/** A keyless search backend. Implementations report failures as [ProviderResult.Failure]. */
interface SearchProvider {
    val name: String

    suspend fun search(query: String, limit: Int): ProviderResult
}

/** One provider's outcome in the fallback chain, kept so failures can be explained. */
data class SearchAttempt(
    val provider: String,
    val ok: Boolean,
    val results: Int = 0,
    val reason: String? = null,
)

/** What the model gets from a search: the provider that answered, plus the reason if none did. */
data class SearchOutcome(
    val ok: Boolean,
    val provider: String,
    val results: List<SearchResult>,
    val error: String? = null,
    val attempts: List<SearchAttempt> = emptyList(),
)

/** URL normalization, redirect unwrapping and deduplication shared by search providers. */
object SearchUrls {

    private val TRACKING_PARAMETERS = listOf(
        "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content", "utm_id",
        "gclid", "dclid", "fbclid", "msclkid", "yclid", "mc_cid", "mc_eid", "igshid",
    )

    /** Returns a canonical http/https URL, dropping fragments and tracking parameters. */
    fun normalize(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val parsed = trimmed.toHttpUrlOrNull() ?: return null
        val scheme = parsed.scheme.lowercase()
        if (scheme != "http" && scheme != "https") return null
        val builder = parsed.newBuilder().fragment(null)
        for (parameter in TRACKING_PARAMETERS) {
            if (parsed.queryParameter(parameter) != null) {
                builder.removeAllQueryParameters(parameter)
            }
        }
        return builder.build().toString()
    }

    /**
     * Resolves a search-result link. DuckDuckGo wraps targets in `/l/?uddg=...` and Bing
     * wraps some in `/ck/a?...&u=a1<base64url>`; both are unwrapped before validation.
     * Returns null for ads, non-http links and unparseable targets.
     */
    fun resolve(raw: String, baseUri: String = "https://duckduckgo.com/"): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val absolute = when {
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("/") -> baseUri.trimEnd('/') + trimmed
            else -> trimmed
        }
        val parsed = absolute.toHttpUrlOrNull() ?: return null
        val host = parsed.host.lowercase()
        if (host == "duckduckgo.com" || host.endsWith(".duckduckgo.com")) {
            if (parsed.encodedPath.startsWith("/y.js") ||
                parsed.queryParameter("ad_domain") != null
            ) {
                return null
            }
            val target = parsed.queryParameter("uddg")
            if (!target.isNullOrBlank()) return normalize(target)
            return normalize(parsed.toString())
        }
        if (host == "bing.com" || host.endsWith(".bing.com")) {
            if (parsed.encodedPath.startsWith("/ck/")) {
                val encoded = parsed.queryParameter("u") ?: return null
                val target = decodeBingTarget(encoded) ?: return null
                return normalize(target)
            }
        }
        return normalize(parsed.toString())
    }

    /** Validates and deduplicates results by normalized URL, keeping at most [limit]. */
    fun dedupe(results: List<SearchResult>, limit: Int): List<SearchResult> {
        if (limit <= 0) return emptyList()
        val seen = HashSet<String>(results.size)
        val out = ArrayList<SearchResult>(minOf(limit, results.size))
        for (result in results) {
            val url = normalize(result.url) ?: continue
            val title = result.title.trim()
            if (title.isEmpty()) continue
            if (!seen.add(url)) continue
            out += SearchResult(title = title, url = url, snippet = result.snippet.trim())
            if (out.size >= limit) break
        }
        return out
    }

    private fun decodeBingTarget(value: String): String? {
        val payload = if (value.startsWith("a1")) value.substring(2) else value
        if (payload.isEmpty()) return null
        val decoded = runCatching {
            val padding = "=".repeat((4 - payload.length % 4) % 4)
            String(java.util.Base64.getUrlDecoder().decode(payload + padding), Charsets.UTF_8)
        }.getOrNull() ?: return null
        return decoded.takeIf {
            it.startsWith("http://", ignoreCase = true) ||
                it.startsWith("https://", ignoreCase = true)
        }
    }
}

internal const val BROWSER_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

internal const val ACCEPT_LANGUAGE = "en-US,en;q=0.9,ru;q=0.8"

internal fun searchHttpFailure(code: Int): ProviderResult.Failure {
    val detail = when (code) {
        401, 403 -> " (access denied)"
        429 -> " (rate limited)"
        in 500..599 -> " (server error)"
        else -> ""
    }
    return ProviderResult.Failure("HTTP $code$detail")
}

internal fun searchExceptionFailure(error: Exception): ProviderResult.Failure {
    val detail = error.message?.takeIf { it.isNotBlank() }
    return when (error) {
        is SocketTimeoutException -> ProviderResult.Failure("timeout")
        is InterruptedIOException ->
            if (detail?.contains("timeout", ignoreCase = true) == true) {
                ProviderResult.Failure("timeout")
            } else {
                ProviderResult.Failure("network interrupted" + (detail?.let { ": $it" } ?: ""))
            }
        is UnknownHostException ->
            ProviderResult.Failure("DNS lookup failed (no internet or unknown host)")
        is java.io.IOException ->
            ProviderResult.Failure("network error" + (detail?.let { ": $it" } ?: ""))
        else -> ProviderResult.Failure("error" + (detail?.let { ": $it" } ?: ""))
    }
}
