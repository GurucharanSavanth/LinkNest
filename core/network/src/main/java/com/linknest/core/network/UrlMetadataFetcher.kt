package com.linknest.core.network

import com.linknest.core.common.coroutine.IoDispatcher
import com.linknest.core.model.IconSource
import com.linknest.core.network.model.MetadataResult
import com.linknest.core.network.model.NormalizedUrl
import java.net.URI
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

class UrlMetadataFetcher @Inject constructor(
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    suspend fun fetch(normalizedUrl: NormalizedUrl): MetadataResult = withContext(ioDispatcher) {
        try {
            val scheme = URI(normalizedUrl.normalizedUrl).scheme?.lowercase().orEmpty()
            if (scheme != "http" && scheme != "https") {
                return@withContext generatedMetadata(normalizedUrl)
            }

            // SSRF guard: reject private/loopback/link-local targets BEFORE any network call,
            // and follow redirects manually so each hop is re-validated (Jsoup auto-redirect
            // would fetch a private host before we could check it).
            // The tags we need are near the start, so a page over the limit is cut, not rejected.
            val response = PublicWebClient.fetch(
                normalizedUrl.normalizedUrl,
                MAX_BODY_BYTES,
                truncate = true,
                timeoutMillis = TIMEOUT_MILLIS,
            )
            if (response.code !in 200..299) return@withContext generatedMetadata(normalizedUrl)
            // Null lets jsoup look for a byte order mark or meta tag, and then assume UTF-8.
            val charset = response.contentType?.toMediaTypeOrNull()?.charset()?.name()
            val document = Jsoup.parse(response.bytes.inputStream(), charset, response.url)
            metadataFrom(document, response.url, normalizedUrl)
        } catch (cancellationException: CancellationException) {
            throw cancellationException
        } catch (_: Throwable) {
            generatedMetadata(normalizedUrl)
        }
    }

    internal fun metadataFrom(
        document: Document,
        finalUrl: String,
        normalizedUrl: NormalizedUrl,
    ): MetadataResult {
        val iconLink = findPreferredRelIcon(document)
        val fallbackFavicon = runCatching { URI(finalUrl).resolve("/favicon.ico").toString() }.getOrNull()

        return MetadataResult(
            title = document.ogTitleOrPageTitle(defaultTitle = normalizedUrl.domain),
            canonicalUrl = document.select("link[rel=canonical]").firstOrNull()?.webLink("href"),
            finalUrl = finalUrl,
            // The saved address decides the domain; a shortener may redirect anywhere.
            domain = normalizedUrl.domain,
            ogImageUrl = document
                .select("meta[property=og:image],meta[property='og:image:url'],meta[name=twitter:image]")
                .firstOrNull()
                ?.webLink("content"),
            faviconUrl = iconLink?.url ?: fallbackFavicon,
            // The social preview image is a wide banner, so it never outranks the site's own icon.
            chosenIconSource = iconLink?.source
                ?: if (fallbackFavicon.isNullOrBlank()) IconSource.GENERATED else IconSource.FAVICON_FALLBACK,
        )
    }

    private fun generatedMetadata(normalizedUrl: NormalizedUrl): MetadataResult = MetadataResult(
        title = normalizedUrl.domain,
        canonicalUrl = null,
        finalUrl = normalizedUrl.normalizedUrl,
        domain = normalizedUrl.domain,
        ogImageUrl = null,
        faviconUrl = null,
        chosenIconSource = IconSource.GENERATED,
    )

    private fun Document.ogTitleOrPageTitle(defaultTitle: String): String =
        select("meta[property=og:title],meta[name=twitter:title]")
            .firstOrNull()
            ?.attr("content")
            ?.trim()
            .orEmpty()
            .ifBlank { title().trim() }
            .ifBlank { defaultTitle }
            .take(MAX_TITLE_LENGTH)

    /** Links from the page are stored with the bookmark, so keep only web links of a sane length. */
    private fun Element.webLink(attribute: String): String? = absUrl(attribute)
        .takeIf { it.startsWith("http", ignoreCase = true) && it.length <= MAX_LINK_LENGTH }

    private fun findPreferredRelIcon(document: Document): IconLink? {
        val candidates = document.select("link[rel]")
            .mapNotNull(::toIconLink)

        return candidates.firstOrNull { it.source == IconSource.APPLE_TOUCH_ICON }
            ?: candidates.firstOrNull()
    }

    private fun toIconLink(element: Element): IconLink? {
        val rel = element.attr("rel").lowercase()
        // mask-icon is a one-colour SVG shape, and the app has no SVG decoder.
        if ("icon" !in rel || "mask-icon" in rel) return null
        val href = element.webLink("href") ?: return null
        if (element.attr("type").contains("svg", ignoreCase = true) ||
            href.substringBefore('?').endsWith(".svg", ignoreCase = true)
        ) {
            return null
        }
        return IconLink(href, if ("apple-touch-icon" in rel) IconSource.APPLE_TOUCH_ICON else IconSource.REL_ICON)
    }

    private data class IconLink(
        val url: String,
        val source: IconSource,
    )

    private companion object {
        const val TIMEOUT_MILLIS = 8_000L
        const val MAX_BODY_BYTES = 2 * 1024 * 1024
        const val MAX_TITLE_LENGTH = 300
        const val MAX_LINK_LENGTH = 8192
    }
}
