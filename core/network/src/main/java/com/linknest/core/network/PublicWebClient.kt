package com.linknest.core.network

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

data class PublicWebResponse(val url: String, val code: Int, val contentType: String?, val bytes: ByteArray)

object PublicWebClient {
    // Validate the exact addresses handed to the socket; a second DNS lookup cannot bypass the guard.
    private val client = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .dns(object : Dns {
            override fun lookup(hostname: String): List<java.net.InetAddress> = try {
                Dns.SYSTEM.lookup(hostname).onEach(UrlSecurityPolicy::requirePublicAddress)
            } catch (failure: IllegalArgumentException) {
                throw java.net.UnknownHostException("Destination is not public.").apply { initCause(failure) }
            }
        })
        .followRedirects(false).followSslRedirects(false)
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS)
        .build()

    /**
     * Follows up to five redirects by hand so that every hop passes the public-target guard.
     * [timeoutMillis] is one deadline for all hops, headers and body together. A body longer than
     * [maxBytes] fails, or is cut off there when [truncate] is true.
     */
    suspend fun fetch(
        url: String,
        maxBytes: Int,
        method: String = "GET",
        truncate: Boolean = false,
        timeoutMillis: Long = 12_000L,
    ): PublicWebResponse = withContext(Dispatchers.IO) {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
        var current = url
        repeat(6) {
            // network_security_config blocks cleartext, so the https version is the only one that can load.
            if (current.startsWith("http:", ignoreCase = true)) current = "https:" + current.substring(5)
            UrlSecurityPolicy.requirePublicWebTarget(current)
            val request = Request.Builder().url(current).method(method, null)
                .header("User-Agent", "LinkNest/0.1").build()
            val response = suspendCancellableCoroutine<Response> { continuation ->
                val call = client.newCall(request)
                call.timeout().timeout((deadline - System.nanoTime()).coerceAtLeast(1), TimeUnit.NANOSECONDS)
                continuation.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (continuation.isActive) continuation.resumeWithException(e)
                    }
                    override fun onResponse(call: Call, response: Response) {
                        continuation.resume(response) { _, value, _ -> value.close() }
                    }
                })
            }
            response.use { value ->
                if (value.code in 300..399) {
                    current = value.header("Location")?.let { value.request.url.resolve(it)?.toUri()?.toString() }
                        ?: error("Redirect destination is missing.")
                } else {
                    val bytes = value.body.byteStream().use { it.readUpTo(maxBytes, truncate) }
                    return@withContext PublicWebResponse(value.request.url.toString(), value.code, value.header("Content-Type"), bytes)
                }
            }
        }
        error("Too many redirects.")
    }
}

/** Reads at most [maxBytes]; zero reads nothing. A longer stream fails unless [truncate] is true. */
internal suspend fun InputStream.readUpTo(maxBytes: Int, truncate: Boolean): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (maxBytes > 0) {
        currentCoroutineContext().ensureActive()
        val room = maxBytes - output.size()
        // One byte more than fits tells a body of exactly maxBytes from a longer one.
        val count = read(buffer, 0, minOf(buffer.size, room + 1))
        if (count < 0) break
        if (count > room) {
            require(truncate) { "Response exceeds size limit." }
            output.write(buffer, 0, room)
            break
        }
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}
