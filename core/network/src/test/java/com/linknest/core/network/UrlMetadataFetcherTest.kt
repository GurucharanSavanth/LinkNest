package com.linknest.core.network

import com.linknest.core.model.IconSource
import com.linknest.core.network.model.MetadataResult
import com.linknest.core.network.model.NormalizedUrl
import kotlinx.coroutines.Dispatchers
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UrlMetadataFetcherTest {
    private val url = "https://example.com/page"

    private fun metadata(head: String, finalUrl: String = url): MetadataResult = UrlMetadataFetcher(Dispatchers.Unconfined).metadataFrom(
        Jsoup.parse("<html><head>$head</head></html>", finalUrl),
        finalUrl,
        NormalizedUrl(rawInput = url, normalizedUrl = url, host = "example.com", domain = "example.com"),
    )

    @Test
    fun siteIcon_winsOverPreviewImageAndSvg() {
        val result = metadata(
            """
            <meta property="og:image" content="/banner.png">
            <link rel="icon" type="image/svg+xml" href="/icon.svg">
            <link rel="apple-touch-icon" href="/touch.png">
            """,
        )

        assertEquals("https://example.com/touch.png", result.faviconUrl)
        assertEquals(IconSource.APPLE_TOUCH_ICON, result.chosenIconSource)
        assertEquals("https://example.com/banner.png", result.ogImageUrl)
    }

    @Test
    fun undecodableIcons_fallBackToFavicon() {
        val result = metadata(
            """
            <link rel="icon" href="/icon.SVG?v=2">
            <link rel="mask-icon" href="/mask.png">
            <link rel="icon" href="data:image/png;base64,AAAA">
            """,
        )

        assertEquals("https://example.com/favicon.ico", result.faviconUrl)
        assertEquals(IconSource.FAVICON_FALLBACK, result.chosenIconSource)
    }

    @Test
    fun untitledRedirectTarget_keepsTheSavedDomainAsPlaceholder() {
        val result = metadata(head = "", finalUrl = "https://files.example.net/a.pdf")

        assertEquals("example.com", result.title)
        assertEquals("example.com", result.domain)
    }

    @Test
    fun oversizedPageText_isBounded() {
        val result = metadata(
            """
            <title>${"t".repeat(5_000)}</title>
            <link rel="canonical" href="https://example.com/${"c".repeat(9_000)}">
            """,
        )

        assertEquals(300, result.title.length)
        assertNull(result.canonicalUrl)
    }
}
