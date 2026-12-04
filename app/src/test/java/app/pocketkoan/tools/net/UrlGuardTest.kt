package app.pocketkoan.tools.net

import com.google.common.truth.Truth.assertThat
import java.net.InetAddress
import org.junit.Test

class UrlGuardTest {

    @Test
    fun acceptsHttpsAndKeepsPathQueryFragment() {
        val result = UrlGuard.check("https://example.com/a/b?q=1#frag")

        assertThat(result).isInstanceOf(GuardResult.Allowed::class.java)
        val allowed = result as GuardResult.Allowed
        assertThat(allowed.uri.scheme).isEqualTo("https")
        assertThat(allowed.uri.path).isEqualTo("/a/b")
        assertThat(allowed.uri.query).isEqualTo("q=1")
        assertThat(allowed.uri.fragment).isEqualTo("frag")
        assertThat(allowed.upgradedToHttps).isFalse()
    }

    @Test
    fun upgradesHttpToHttps() {
        val result = UrlGuard.check("http://example.com/a/b?q=1#frag")

        assertThat(result).isInstanceOf(GuardResult.Allowed::class.java)
        val allowed = result as GuardResult.Allowed
        assertThat(allowed.uri.toString()).isEqualTo("https://example.com/a/b?q=1#frag")
        assertThat(allowed.upgradedToHttps).isTrue()
    }

    @Test
    fun rejectsNonHttpSchemes() {
        val urls = listOf(
            "ftp://example.com/file",
            "file:///etc/passwd",
            "content://media/external/1",
            "javascript:alert(1)",
        )
        urls.forEach { assertRejected(it, GuardResult.Reason.NOT_HTTPS) }
    }

    @Test
    fun rejectsUserinfoEvenWhenEmpty() {
        assertRejected(
            "https://user:pass@example.com/",
            GuardResult.Reason.HAS_USERINFO,
        )
        assertRejected(
            "https://example.com@evil.example/",
            GuardResult.Reason.HAS_USERINFO,
        )
        assertRejected(
            "https://@example.com/",
            GuardResult.Reason.HAS_USERINFO,
        )
    }

    @Test
    fun rejectsNonStandardPort() {
        assertRejected("https://example.com:8080/", GuardResult.Reason.BAD_PORT)
        assertRejected("https://example.com:80/", GuardResult.Reason.BAD_PORT)
        assertRejected("http://example.com:8443/", GuardResult.Reason.BAD_PORT)
    }

    @Test
    fun rejectsLocalHostNames() {
        val urls = listOf(
            "https://localhost/",
            "https://a.localhost/",
            "https://printer.local/",
            "https://x.internal/",
            "https://y.home.arpa/",
            "https://z.lan/",
        )
        urls.forEach { assertRejected(it, GuardResult.Reason.BLOCKED_HOST) }
    }

    @Test
    fun rejectsPrivateIpLiterals() {
        val urls = listOf(
            "https://127.0.0.1/",
            "https://10.0.0.1/",
            "https://172.16.0.1/",
            "https://192.168.1.1/",
            "https://169.254.1.1/",
            "https://0.0.0.0/",
            "https://100.64.0.1/",
            "https://198.18.0.1/",
            "https://240.0.0.1/",
            "https://[::1]/",
            "https://[fc00::1]/",
            "https://[fe80::1]/",
            "https://[::ffff:127.0.0.1]/",
        )
        urls.forEach { assertRejected(it, GuardResult.Reason.BLOCKED_HOST) }
    }

    @Test
    fun acceptsPublicIpLiterals() {
        val urls = listOf(
            "https://8.8.8.8/",
            "https://1.1.1.1/",
            "https://[2606:4700::1111]/",
        )
        urls.forEach { url ->
            assertThat(UrlGuard.check(url)).isInstanceOf(GuardResult.Allowed::class.java)
        }
    }

    @Test
    fun rejectsMalformedUrls() {
        val urls = listOf(
            "",
            "not a url",
            "https://exa mple.com/",
            "https://",
        )
        urls.forEach { assertRejected(it, GuardResult.Reason.MALFORMED) }
    }

    @Test
    fun blockedHostCoversNamesAndLiteralAddresses() {
        val blocked = listOf(
            "localhost",
            "LOCALHOST.",
            "a.localhost",
            "printer.local",
            "x.internal",
            "y.home.arpa",
            "z.lan",
            "127.0.0.1",
            "127.0.0.1.",
            "10.0.0.1",
            "192.168.1.1",
            "::1",
            "[::1]",
        )
        blocked.forEach { assertThat(UrlGuard.isBlockedHost(it)).isTrue() }

        val allowed = listOf("example.com", "8.8.8.8", "2606:4700::1111")
        allowed.forEach { assertThat(UrlGuard.isBlockedHost(it)).isFalse() }
    }

    @Test
    fun classifiesPrivateAddresses() {
        val addresses = listOf(
            "127.0.0.1",
            "10.0.0.1",
            "172.16.0.1",
            "192.168.1.1",
            "169.254.1.1",
            "0.0.0.0",
            "100.64.0.1",
            "192.0.0.1",
            "198.18.0.1",
            "198.19.0.1",
            "224.0.0.1",
            "240.0.0.1",
            "255.255.255.255",
            "::1",
            "fc00::1",
            "fe80::1",
            "ff02::1",
            "::ffff:127.0.0.1",
        )
        addresses.forEach { raw ->
            assertThat(UrlGuard.isPublicAddress(InetAddress.getByName(raw))).isFalse()
        }
    }

    @Test
    fun unwrapsIpv4MappedIpv6Bytes() {
        val mapped = InetAddress.getByAddress(
            ByteArray(16).also {
                it[10] = 0xFF.toByte()
                it[11] = 0xFF.toByte()
                it[12] = 127
                it[15] = 1
            },
        )
        assertThat(UrlGuard.isPublicAddress(mapped)).isFalse()
    }

    @Test
    fun classifiesPublicAddresses() {
        val addresses = listOf("8.8.8.8", "1.1.1.1", "2606:4700::1111")
        addresses.forEach { raw ->
            assertThat(UrlGuard.isPublicAddress(InetAddress.getByName(raw))).isTrue()
        }
    }

    private fun assertRejected(url: String, reason: GuardResult.Reason) {
        val result = UrlGuard.check(url)
        assertThat(result).isInstanceOf(GuardResult.Rejected::class.java)
        assertThat((result as GuardResult.Rejected).reason).isEqualTo(reason)
    }
}
