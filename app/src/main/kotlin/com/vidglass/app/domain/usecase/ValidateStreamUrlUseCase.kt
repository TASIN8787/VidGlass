package com.vidglass.app.domain.usecase

import com.vidglass.app.domain.model.StreamProtocol
import java.net.URI
import java.util.Locale

sealed interface StreamUrlValidationResult {
    data class Valid(
        val normalizedUrl: String,
        val safePersistUrl: String,
        val displayUrl: String,
        val suggestedTitle: String,
        val protocol: StreamProtocol,
        val containsRedactedSecrets: Boolean = false,
    ) : StreamUrlValidationResult

    data class Invalid(
        val reason: String,
        val httpsSuggestion: String? = null,
    ) : StreamUrlValidationResult
}

/**
 * Validates direct media stream URLs before passing them to Media3.
 *
 * Security & honesty rules:
 * - Supports direct `https://` and `rtsp://` media URLs (HLS, DASH, RTSP, progressive MP4/MKV/WebM).
 * - Blocks cleartext `http://` deliberately in alignment with `network_security_config.xml`
 *   (`cleartextTrafficPermitted="false"`), offering a 1-tap HTTPS upgrade suggestion instead of
 *   weakening global transport security.
 * - Rejects embedded URL credentials (`user:pass@host`) and strips sensitive query parameters
 *   before storing history or displaying URLs so secrets are never persisted or logged.
 * - Rejects known website pages (no scraping, no DRM bypass).
 */
class ValidateStreamUrlUseCase {

    operator fun invoke(rawInput: String): StreamUrlValidationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return StreamUrlValidationResult.Invalid("Paste a direct video or stream URL to play.")
        }
        if (trimmed.any { it.isWhitespace() }) {
            return StreamUrlValidationResult.Invalid("URL cannot contain spaces. Check the pasted link.")
        }

        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return StreamUrlValidationResult.Invalid("Malformed URL. Enter a valid https:// or rtsp:// direct stream link.")

        val scheme = uri.scheme?.lowercase(Locale.US)
            ?: return StreamUrlValidationResult.Invalid("Missing protocol scheme. Start with https:// or rtsp://.")

        when (scheme) {
            "https", "rtsp" -> Unit
            "http" -> {
                val upgraded = if (trimmed.startsWith("http://", ignoreCase = true) && trimmed.length > 7) {
                    "https://" + trimmed.substring(7)
                } else {
                    null
                }
                return StreamUrlValidationResult.Invalid(
                    reason = "Cleartext HTTP is blocked by VidGlass's HTTPS-by-default security policy. Use an HTTPS link instead.",
                    httpsSuggestion = upgraded,
                )
            }
            "ftp", "ftps" -> return StreamUrlValidationResult.Invalid(
                "FTP links are not supported. Use a direct HTTPS, HLS (.m3u8), DASH (.mpd), or RTSP stream URL.",
            )
            else -> return StreamUrlValidationResult.Invalid(
                "Unsupported scheme '$scheme://'. Only direct https:// and rtsp:// streams are supported.",
            )
        }

        if (!uri.rawUserInfo.isNullOrBlank()) {
            return StreamUrlValidationResult.Invalid(
                "URLs with embedded username/password credentials are blocked so secrets are never exposed in logs or history.",
            )
        }

        val host = uri.host?.lowercase(Locale.US)
        if (host.isNullOrBlank()) {
            return StreamUrlValidationResult.Invalid("URL is missing a valid server host name.")
        }

        if (KNOWN_WEB_PAGE_HOSTS.any { host == it || host.endsWith(".$it") } && !hasDirectMediaExtension(uri.path)) {
            return StreamUrlValidationResult.Invalid(
                "This looks like a website page rather than a direct media stream. VidGlass plays direct video/HLS/DASH/RTSP links and does not scrape web pages or bypass DRM.",
            )
        }

        val path = uri.rawPath.orEmpty()
        val lowerPath = path.lowercase(Locale.US)
        val protocol = when {
            scheme == "rtsp" -> StreamProtocol.Rtsp
            lowerPath.endsWith(".m3u8") || lowerPath.contains(".m3u8") -> StreamProtocol.Hls
            lowerPath.endsWith(".mpd") || lowerPath.contains(".mpd") -> StreamProtocol.Dash
            else -> StreamProtocol.Progressive
        }

        val containsSecrets = hasSensitiveQueryParams(uri.rawQuery)
        val safePersistUrl = sanitizeForPersistence(trimmed)
        val sanitizedDisplay = buildSafeDisplayUrl(scheme, host, uri.port, uri.path.orEmpty(), !uri.rawQuery.isNullOrBlank())
        val suggestedTitle = extractTitle(host, uri.path.orEmpty(), protocol)

        return StreamUrlValidationResult.Valid(
            normalizedUrl = trimmed,
            safePersistUrl = safePersistUrl,
            displayUrl = sanitizedDisplay,
            suggestedTitle = suggestedTitle,
            protocol = protocol,
            containsRedactedSecrets = containsSecrets,
        )
    }

    private fun hasDirectMediaExtension(path: String?): Boolean {
        val lower = path?.lowercase(Locale.US).orEmpty()
        return DIRECT_EXTENSIONS.any { lower.endsWith(it) }
    }

    private fun extractTitle(host: String, path: String, protocol: StreamProtocol): String {
        val segment = path.substringAfterLast('/').trim()
        if (segment.isNotBlank() && segment.length <= 48) {
            return segment
        }
        return "${protocol.badge} Stream ($host)"
    }

    companion object {
        private val DIRECT_EXTENSIONS = listOf(".mp4", ".mkv", ".webm", ".m3u8", ".mpd", ".mov", ".ts")
        private val KNOWN_WEB_PAGE_HOSTS = listOf(
            "youtube.com",
            "youtu.be",
            "netflix.com",
            "primevideo.com",
            "disneyplus.com",
            "vimeo.com",
            "tiktok.com",
            "instagram.com",
            "twitch.tv",
            "dailymotion.com",
        )
        private val SENSITIVE_QUERY_KEYS = setOf(
            "token",
            "access_token",
            "id_token",
            "auth",
            "authorization",
            "sig",
            "signature",
            "key",
            "api_key",
            "apikey",
            "secret",
            "password",
            "passwd",
            "pwd",
            "jwt",
            "session",
            "sessionid",
            "cookie",
            "credential",
            "credentials",
            "policy",
            "x-amz-signature",
            "x-amz-security-token",
            "x-amz-credential",
            "x-goog-signature",
            "hdnts",
            "hdnea",
        )

        fun hasSensitiveQueryParams(rawQuery: String?): Boolean {
            if (rawQuery.isNullOrBlank()) return false
            return rawQuery.split('&').any { pair ->
                val key = pair.substringBefore('=').trim().lowercase(Locale.US)
                key in SENSITIVE_QUERY_KEYS ||
                    key.contains("token") ||
                    key.contains("secret") ||
                    key.contains("sig") ||
                    key.contains("auth") ||
                    key.contains("key") ||
                    key.contains("pass")
            }
        }

        /**
         * Strips embedded userInfo and any sensitive query parameters before saving to Room so
         * signed tokens/secrets are never persisted in plaintext.
         */
        fun sanitizeForPersistence(rawUrl: String): String {
            val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return rawUrl.trim()
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return rawUrl.trim()
            val host = uri.host?.lowercase(Locale.US) ?: return rawUrl.trim()
            val portPart = if (uri.port > 0) ":${uri.port}" else ""
            val pathPart = uri.rawPath.orEmpty()

            val safeQueryParams = uri.rawQuery
                ?.split('&')
                ?.filter { pair ->
                    val key = pair.substringBefore('=').trim().lowercase(Locale.US)
                    key.isNotEmpty() &&
                        key !in SENSITIVE_QUERY_KEYS &&
                        !key.contains("token") &&
                        !key.contains("secret") &&
                        !key.contains("sig") &&
                        !key.contains("auth") &&
                        !key.contains("key") &&
                        !key.contains("pass")
                }
                ?.takeIf { it.isNotEmpty() }
                ?.joinToString("&")

            return buildString {
                append(scheme).append("://").append(host).append(portPart).append(pathPart)
                if (!safeQueryParams.isNullOrBlank()) {
                    append('?').append(safeQueryParams)
                }
            }
        }

        fun sanitizeForDisplay(rawUrl: String): String {
            val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return rawUrl.trim()
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return rawUrl.trim()
            val host = uri.host?.lowercase(Locale.US) ?: return rawUrl.trim()
            return buildSafeDisplayUrl(scheme, host, uri.port, uri.path.orEmpty(), !uri.rawQuery.isNullOrBlank())
        }

        private fun buildSafeDisplayUrl(
            scheme: String,
            host: String,
            port: Int,
            path: String,
            hasQuery: Boolean,
        ): String {
            val portSegment = if (port > 0) ":$port" else ""
            val querySuffix = if (hasQuery) "?..." else ""
            val cleanPath = if (path.isBlank()) "" else path
            return "$scheme://$host$portSegment$cleanPath$querySuffix"
        }
    }
}
