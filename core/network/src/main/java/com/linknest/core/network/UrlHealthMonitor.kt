package com.linknest.core.network

import com.linknest.core.common.coroutine.IoDispatcher
import com.linknest.core.model.HealthStatus
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.URI
import java.net.UnknownHostException
import javax.inject.Inject
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

class UrlHealthMonitor @Inject constructor(
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    suspend fun probe(url: String): HealthStatus = withContext(ioDispatcher) {
        try {
            require(URI(url).scheme?.lowercase() == "https") { "Only secure HTTPS health checks are allowed." }
            // Health checks run on a schedule over user-supplied URLs. PublicWebClient applies the
            // same SSRF guard to this URL and to every redirect before opening a connection.
            var response = PublicWebClient.fetch(url, 0, method = "HEAD")
            if (response.code == 405 || response.code == 501) {
                response = PublicWebClient.fetch(url, 0)
            }
            when (response.code) {
                in 200..299 -> if (samePage(url, response.url)) HealthStatus.OK else HealthStatus.REDIRECTED
                401, 407 -> HealthStatus.LOGIN_REQUIRED
                403, 451 -> HealthStatus.BLOCKED
                408 -> HealthStatus.TIMEOUT
                // Rate limiting says nothing about the page, so leave it to the next check.
                429 -> HealthStatus.UNKNOWN
                in 400..599 -> HealthStatus.DEAD
                else -> HealthStatus.UNKNOWN
            }
        } catch (cancellationException: CancellationException) {
            throw cancellationException
        } catch (throwable: Throwable) {
            when (throwable) {
                // Covers SocketTimeoutException and OkHttp's whole-call deadline.
                is InterruptedIOException -> HealthStatus.TIMEOUT
                is UnknownHostException -> HealthStatus.DNS_FAILED
                is SSLException -> HealthStatus.SSL_ISSUE
                is ConnectException -> HealthStatus.DEAD
                else -> HealthStatus.UNKNOWN
            }
        }
    }
}

/** True when a redirect changed nothing but a leading "www.", a trailing slash or the fragment. */
internal fun samePage(original: String, destination: String): Boolean {
    fun pageOf(url: String) = url.toHttpUrlOrNull()
        ?.let { Triple(it.host.removePrefix("www."), it.encodedPath.trimEnd('/'), it.encodedQuery) }
    val page = pageOf(original)
    return page != null && page == pageOf(destination)
}
