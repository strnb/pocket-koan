package app.pocketkoan.tools.net

import java.net.InetAddress
import java.net.URI

/** Result of checking a link before any network call. */
sealed interface GuardResult {
    data class Allowed(val uri: URI, val upgradedToHttps: Boolean) : GuardResult
    data class Rejected(val reason: Reason) : GuardResult

    enum class Reason { NOT_HTTPS, HAS_USERINFO, BAD_PORT, BLOCKED_HOST, MALFORMED }
}

/**
 * The only gate between the model and the network.
 *
 * Everything is denied by default: one scheme, one port, no credentials, no private
 * addresses. The check runs twice per request — on the URL the model wrote and on every
 * redirect target — because a public link can bounce to `127.0.0.1`.
 *
 * The address check is also installed as the OkHttp `Dns`, so the bytes that reach the
 * socket are the bytes that were checked.
 */
object UrlGuard {

    private val IPV4_LITERAL = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

    private val BLOCKED_SUFFIXES = listOf(".localhost", ".local", ".internal", ".home.arpa", ".lan")

    fun check(rawUrl: String): GuardResult = check(rawUrl, allowPort = null)

    /** Test seam: [allowPort] lets MockWebServer's random port through. Production passes null. */
    internal fun check(rawUrl: String, allowPort: Int?): GuardResult {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return GuardResult.Rejected(GuardResult.Reason.MALFORMED)

        val parsed = runCatching { URI(trimmed) }.getOrNull()
            ?: return GuardResult.Rejected(GuardResult.Reason.MALFORMED)

        val scheme = parsed.scheme?.lowercase()
        val upgraded = when (scheme) {
            "https" -> false
            "http" -> true
            // file:, content:, intent:, javascript: and everything else.
            else -> return GuardResult.Rejected(GuardResult.Reason.NOT_HTTPS)
        }

        // Empty userinfo ("https://@host/") is still a URL with credentials syntax.
        if (parsed.userInfo != null) {
            return GuardResult.Rejected(GuardResult.Reason.HAS_USERINFO)
        }
        // Port 443 always; another port only when the caller explicitly allows it, which
        // exists so tests can reach a local mock server without weakening the product.
        if (parsed.port != -1 && parsed.port != HTTPS_PORT && parsed.port != allowPort) {
            return GuardResult.Rejected(GuardResult.Reason.BAD_PORT)
        }

        val host = parsed.host?.lowercase()?.removeSuffix(".")
        if (host.isNullOrBlank()) return GuardResult.Rejected(GuardResult.Reason.MALFORMED)
        if (isBlockedHost(host)) return GuardResult.Rejected(GuardResult.Reason.BLOCKED_HOST)

        val target = if (upgraded) {
            // Keep the raw path/query/fragment exactly as written instead of re-encoding
            // decoded components through the URI constructor.
            runCatching { URI("https" + parsed.toString().substring(parsed.scheme!!.length)) }
                .getOrNull() ?: return GuardResult.Rejected(GuardResult.Reason.MALFORMED)
        } else {
            parsed
        }

        return GuardResult.Allowed(target, upgraded)
    }

    /** Names that never belong to the public internet, checked before any DNS lookup. */
    fun isBlockedHost(host: String): Boolean {
        val name = host.lowercase().trim().removeSuffix(".")
        if (name.isEmpty()) return true
        if (name == "localhost") return true
        if (BLOCKED_SUFFIXES.any { name.endsWith(it) }) return true

        // Literal addresses are checked here; names are checked when the Dns resolves them.
        val literal = literalAddressOf(name) ?: return false
        return !isPublicAddress(literal)
    }

    /**
     * False for loopback, link-local, site-local, CGNAT, multicast, reserved and
     * IPv4-mapped equivalents. Written by hand because `isSiteLocalAddress` misses CGNAT
     * (100.64/10) and 192.0.0.0/24.
     */
    fun isPublicAddress(address: InetAddress): Boolean {
        val bytes = address.address
        return when (bytes.size) {
            4 -> isPublicIpv4(bytes)
            16 -> if (isIpv4Mapped(bytes)) {
                isPublicIpv4(bytes.copyOfRange(12, 16))
            } else {
                isPublicIpv6(bytes)
            }
            else -> false
        }
    }

    /** Returns the address if the host is an IP literal, otherwise null. Never resolves. */
    fun literalAddressOf(host: String): InetAddress? {
        val name = host.removePrefix("[").removeSuffix("]")
        val isIpv4 = IPV4_LITERAL.matches(name)
        val isIpv6 = name.contains(':')
        if (!isIpv4 && !isIpv6) return null
        return runCatching { InetAddress.getByName(name) }.getOrNull()
    }

    private fun isPublicIpv4(bytes: ByteArray): Boolean {
        val a = bytes[0].u()
        val b = bytes[1].u()
        val c = bytes[2].u()
        return when {
            a == 0 -> false                                   // 0.0.0.0/8
            a == 10 -> false                                  // 10/8
            a == 100 && b in 64..127 -> false                 // 100.64/10 CGNAT
            a == 127 -> false                                 // loopback
            a == 169 && b == 254 -> false                     // link-local
            a == 172 && b in 16..31 -> false                  // 172.16/12
            a == 192 && b == 0 && c == 0 -> false             // 192.0.0.0/24
            a == 192 && b == 168 -> false                     // 192.168/16
            a == 198 && (b == 18 || b == 19) -> false         // 198.18/15
            a in 224..239 -> false                            // multicast
            a >= 240 -> false                                 // reserved
            else -> true
        }
    }

    private fun isPublicIpv6(bytes: ByteArray): Boolean {
        val first = bytes[0].u()
        val second = bytes[1].u()
        if (bytes.all { it.toInt() == 0 }) return false        // ::
        val loopback = bytes.dropLast(1).all { it.toInt() == 0 } && bytes.last().toInt() == 1
        if (loopback) return false                            // ::1
        if ((first and 0xFE) == 0xFC) return false            // fc00::/7
        if (first == 0xFE && (second and 0xC0) == 0x80) return false // fe80::/10
        if (first == 0xFF) return false                       // ff00::/8
        // Forms that carry an IPv4 address in the last four bytes: v4-compatible ::a.b.c.d,
        // 6to4 2002:V4::/16 and NAT64 64:ff9b::/96. A stack that translates them reaches
        // whatever the embedded v4 points at, so the embedded address decides.
        val v4Compatible = (0..11).all { bytes[it].toInt() == 0 }
        val sixToFour = first == 0x20 && second == 0x02
        val nat64 = first == 0x00 && second == 0x64 &&
            (2..3).all { bytes[it].toInt() == 0xFF } &&
            bytes[4].u() == 0x9B && (5..11).all { bytes[it].toInt() == 0 }
        if (v4Compatible || sixToFour || nat64) {
            return isPublicIpv4(bytes.copyOfRange(12, 16))
        }
        return true
    }

    private fun isIpv4Mapped(bytes: ByteArray): Boolean =
        (0..9).all { bytes[it].toInt() == 0 } &&
            bytes[10].u() == 0xFF &&
            bytes[11].u() == 0xFF

    private fun Byte.u(): Int = toInt() and 0xFF

    private const val HTTPS_PORT = 443
}
