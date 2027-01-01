package com.linknest.core.network

import com.linknest.core.network.model.NormalizedUrl
import java.net.URI
import java.net.URISyntaxException
import javax.inject.Inject

/**
 * Ways to reach a router, home server, camera or desktop, current and legacy. They are stored and handed to
 * an app that speaks them; LinkNest itself never connects to such an address.
 */
val DEVICE_SCHEMES: Set<String> = setOf(
    "ftp", "ftps", "ftpes", "sftp", "scp", "tftp", "gopher", // files
    "smb", "cifs", "nfs", "afp", "dav", "davs", "webdav", "webdavs", // network drives
    "ssh", "telnet", "rlogin", // consoles
    "vnc", "rdp", "spice", // remote desktops
    "rtsp", "rtsps", "rtmp", "rtmps", "mms", // cameras and streams
    "mqtt", "mqtts", "ws", "wss", // home automation
)

class UrlNormalizer @Inject constructor() {
    fun normalize(rawUrl: String): Result<NormalizedUrl> = runCatching {
        // Browsers keep these characters raw; java.net.URI rejects them.
        val candidate = rawUrl.trim().replace(RAW_CHARACTERS) { "%%%02X".format(it.value[0].code) }
        require(candidate.isNotBlank()) { "URL is required." }
        require(candidate.length <= MAX_URL_LENGTH) { "URL exceeds the supported length." }
        require(!PASSWORD_WITHOUT_SCHEME.containsMatchIn(candidate)) { "Passwords in links are not supported." }

        val hasScheme = SCHEME_PATTERN.containsMatchIn(candidate)
        val withScheme = if (hasScheme) candidate else "https://$candidate"

        val parsed = URI(withScheme)
        val originalScheme = parsed.scheme?.lowercase() ?: error("Missing URL scheme.")

        require(originalScheme !in BLOCKED_SCHEMES) { "This URL scheme is unsafe." }

        if (originalScheme == "http" || originalScheme == "https") {
            normalizeWebUrl(rawUrl, parsed, prefersHttp = originalScheme == "http" || !hasScheme)
        } else {
            normalizeExternalScheme(rawUrl, candidate, parsed, originalScheme)
        }
    }.recoverCatching { cause ->
        if (cause !is URISyntaxException) throw cause
        throw IllegalArgumentException("This is not a valid web address. Check it for spaces or extra text.", cause)
    }

    private fun normalizeWebUrl(
        rawUrl: String,
        parsed: URI,
        prefersHttp: Boolean,
    ): NormalizedUrl {
        require(parsed.userInfo.isNullOrBlank() && parsed.rawAuthority?.contains('@') != true) {
            "Credentials in URLs are not supported."
        }

        val host = parsed.host?.trim()
            ?: parsed.rawAuthority?.substringBefore('@')?.substringBefore(':')?.trim()
            ?: rawUrl

        val (asciiHost, isInternationalizedHost) = UrlSecurityPolicy.normalizeHostLenient(host)

        // Routers and home servers rarely offer HTTPS, so an address that is not public keeps HTTP. It is
        // only stored and opened in a browser; LinkNest itself never contacts such a host.
        val isPublicHost = runCatching { UrlSecurityPolicy.normalizeHost(asciiHost) }.isSuccess
        val scheme = if (prefersHttp && !isPublicHost) "http" else "https"

        val path = parsed.rawPath?.ifBlank { "/" } ?: "/"
        // java.net.URI reports neither host nor port for a non-ASCII host.
        val port = if (parsed.host != null) {
            parsed.port
        } else {
            parsed.rawAuthority?.substringAfterLast(':', "")?.toIntOrNull() ?: -1
        }
        val normalizedPort = port
            .takeUnless { (it == 443 && scheme == "https") || (it == 80 && parsed.scheme.equals("http", ignoreCase = true)) }
            ?: -1
        val authority = URI(scheme, null, asciiHost, normalizedPort, null, null, null).toString()
        // Preserve escaped delimiters and signed query values verbatim.
        val normalized = buildString {
            append(authority)
            append(path)
            parsed.rawQuery?.let { append('?'); append(it) }
            parsed.rawFragment?.let { append('#'); append(it) }
        }

        return NormalizedUrl(
            rawInput = rawUrl,
            normalizedUrl = normalized,
            host = asciiHost,
            domain = asciiHost.removePrefix("www."),
            wasInsecureSchemeUpgraded = scheme == "https" && parsed.scheme.equals("http", ignoreCase = true),
            isInternationalizedHost = isInternationalizedHost,
        )
    }

    private fun normalizeExternalScheme(
        rawUrl: String,
        candidate: String,
        parsed: URI,
        originalScheme: String,
    ): NormalizedUrl {
        if (originalScheme in DEVICE_SCHEMES) {
            require(!parsed.rawAuthority.isNullOrBlank()) { "Add the device address, for example $originalScheme://192.168.1.10/." }
            // ssh://admin@router is fine; a password would end up readable in the database and in backups.
            require(':' !in parsed.rawAuthority.substringBeforeLast('@', missingDelimiterValue = "")) {
                "Passwords in links are not supported. Use $originalScheme://user@host instead."
            }
        }
        val host = parsed.host?.trim().orEmpty()
        val normalizedHost = host.ifBlank { originalScheme }
        return NormalizedUrl(
            rawInput = rawUrl,
            // Android matches schemes in lower case only.
            normalizedUrl = originalScheme + candidate.substring(originalScheme.length),
            host = normalizedHost,
            domain = normalizedHost.removePrefix("www."),
            hasUnsupportedScheme = true,
        )
    }

    private companion object {
        // "nas:5000" and "example.com:8443/admin" are a host with a port, while "tel:911" is a scheme.
        val SCHEME_PATTERN = Regex(
            "^(?!(?!(?:tel|sms|smsto|callto|fax|sip):)[^/?#:]+:\\d{1,5}(?:[/?#]|$))[a-zA-Z][a-zA-Z\\d+.-]*:",
            RegexOption.IGNORE_CASE,
        )
        // "admin:secret@192.168.1.1" would pass as a scheme; the named ones really are written like that.
        val PASSWORD_WITHOUT_SCHEME = Regex(
            "^(?!(?:mailto|sips?|xmpp|im|callto|skype|facetime(?:-audio)?|acct):)[^/?#:@]+:[^/?#@]+@[^/?#@]",
            RegexOption.IGNORE_CASE,
        )
        val RAW_CHARACTERS = Regex("[\"\\\\^`{|}]")
        val BLOCKED_SCHEMES = setOf("file", "javascript", "data", "content")
        const val MAX_URL_LENGTH = 8192
    }
}
