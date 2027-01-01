package com.linknest.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlNormalizerTest {
    private val normalizer = UrlNormalizer()

    @Test
    fun encodedComponents_preserveReservedDelimitersAndSignature() {
        val url = "https://example.com/a%2Fb?q=a%26b%3Dc%25&signature=abc%2Bdef#part%2Fone"
        assertEquals(url, normalizer.normalize(url).getOrThrow().normalizedUrl)
    }

    @Test fun credentialsAreRejectedAndExplicitHttpsPortIsPreserved() {
        assertTrue(normalizer.normalize("https://user:password@example.com/").isFailure)
        assertEquals("https://example.com:80/", normalizer.normalize("https://example.com:80/").getOrThrow().normalizedUrl)
    }

    @Test
    fun missingScheme_defaultsToHttps() {
        val result = normalizer.normalize("example.com/path?q=1").getOrThrow()

        assertEquals("https://example.com/path?q=1", result.normalizedUrl)
        assertFalse(result.hasUnsupportedScheme)
    }

    @Test
    fun http_isUpgradedToHttpsForSafeFetching() {
        val result = normalizer.normalize("http://example.com").getOrThrow()

        assertEquals("https://example.com/", result.normalizedUrl)
        assertTrue(result.wasInsecureSchemeUpgraded)
    }

    @Test
    fun customScheme_isStorableButMarkedUnsupportedForAutomation() {
        val result = normalizer.normalize("obsidian://open?vault=Links").getOrThrow()

        assertEquals("obsidian://open?vault=Links", result.normalizedUrl)
        assertEquals("open", result.host)
        assertTrue(result.hasUnsupportedScheme)
    }

    @Test
    fun unicodeDomain_isPunycodeNormalized() {
        val result = normalizer.normalize("https://bücher.example").getOrThrow()

        assertEquals("xn--bcher-kva.example", result.host)
        assertTrue(result.isInternationalizedHost)
        assertEquals(
            "https://xn--bcher-kva.example:8443/",
            normalizer.normalize("https://bücher.example:8443").getOrThrow().normalizedUrl,
        )
    }

    @Test
    fun charactersBrowsersKeepRaw_areEncoded() {
        assertEquals(
            "https://fonts.googleapis.com/css?family=Roboto%7COpen+Sans",
            normalizer.normalize("https://fonts.googleapis.com/css?family=Roboto|Open+Sans").getOrThrow().normalizedUrl,
        )
    }

    @Test
    fun hostWithPort_isNotReadAsAScheme() {
        assertEquals("https://example.com:8443/admin", normalizer.normalize("example.com:8443/admin").getOrThrow().normalizedUrl)
        for (external in listOf("spotify:track:12", "mailto:me@example.com", "com.app.x:/cb", "obsidian://open?vault=Links")) {
            assertTrue("Scheme lost: $external", normalizer.normalize(external).getOrThrow().hasUnsupportedScheme)
        }
    }

    @Test
    fun deviceProtocols_currentAndLegacy_areStoredAsTyped() {
        for (scheme in DEVICE_SCHEMES) {
            val url = "$scheme://admin@192.168.1.10:2222/share"
            val result = normalizer.normalize(url).getOrThrow()
            assertEquals(url, result.normalizedUrl)
            assertEquals("192.168.1.10", result.domain)
        }
        for (rejected in listOf("ftp://admin:secret@192.168.1.10/", "ftp://me@mail.com:secret@192.168.1.10/", "admin:secret@192.168.1.1", "ssh:", "smb:///share")) {
            assertTrue("Accepted: $rejected", normalizer.normalize(rejected).isFailure)
        }
        assertEquals("smb://nas/Share", normalizer.normalize("SMB://nas/Share").getOrThrow().normalizedUrl)
        assertTrue(normalizer.normalize("tel:911").getOrThrow().hasUnsupportedScheme)
    }

    @Test
    fun webUrlWithoutHost_isRejected() {
        for (url in listOf("http:/example.com", "https:example.com", "https://", "http:///x", "two words.com")) {
            val message = normalizer.normalize(url).exceptionOrNull()?.message.orEmpty()
            assertTrue("$url: $message", message.startsWith("This is not a valid web address."))
        }
    }

    @Test
    fun privateNetworkTarget_keepsHttp() {
        val cases = mapOf(
            "http://192.168.1.10" to "http://192.168.1.10/",
            "http://192.168.1.10:80/admin" to "http://192.168.1.10/admin",
            "http://homeassistant.local:8123/lovelace" to "http://homeassistant.local:8123/lovelace",
            "192.168.1.10:8123" to "http://192.168.1.10:8123/",
            "localhost:3000" to "http://localhost:3000/",
            "nas:5000" to "http://nas:5000/",
            "router" to "http://router/",
            "http://nas.lan:5000" to "http://nas.lan:5000/",
            "http://pi.hole/admin" to "http://pi.hole/admin",
            "fritz.box" to "http://fritz.box/",
            "https://192.168.1.10:8443" to "https://192.168.1.10:8443/",
        )
        for ((input, expected) in cases) {
            val result = normalizer.normalize(input).getOrThrow()
            assertEquals(expected, result.normalizedUrl)
            assertFalse(result.wasInsecureSchemeUpgraded)
        }
    }

    @Test
    fun unsafeSchemes_areRejectedByProductionNormalizer() {
        for (url in listOf("javascript:alert(1)", "data:text/plain,hello", "file:///private/test", "content://provider/record", "JaVaScRiPt:alert(1)")) {
            assertTrue("Unsafe URL accepted: $url", normalizer.normalize(url).isFailure)
        }
    }
}
