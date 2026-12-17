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
        val requiresResolution: Boolean = false,
        val detectedSourceBadge: String = protocol.badge,
    ) : StreamUrlValidationResult

    data class Invalid(
        val reason: String,
        val httpsSuggestion: String? = null,
    ) : StreamUrlValidationResult
}

/**
 * Validates direct media stream URLs and public video web page links before resolution/playback.
 *
 * Security & honesty rules:
 * - Supports direct `https://` and `rtsp://` streams (HLS, DASH, RTSP, progressive MP4/MKV/WebM)
 *   as well as public, DRM-free video page links (Dailymotion, Internet Archive, Streamable,
 *   Vimeo, PeerTube, public YouTube watch links, and standard HTML5 `<video>` / OpenGraph pages).
 * - Blocks cleartext `http://` deliberately in alignment with `network_security_config.xml`
 *   (`cleartextTrafficPermitted="false"`), offering a 1-tap HTTPS upgrade suggestion.
 * - Rejects embedded URL credentials (`user:pass@host`) and strips sensitive query parameters
 *   before storing history or displaying URLs so secrets are never persisted or logged.
 * - Rejects DRM-only subscription platforms (Netflix, Prime Video, Disney+, Hulu, Max) upfront.
 */
class ValidateStreamUrlUseCase {

    operator fun invoke(rawInput: String): StreamUrlValidationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return StreamUrlValidationResult.Invalid("Paste a video link or stream URL to play.")
        }
        if (trimmed.any { it.isWhitespace() }) {
            return StreamUrlValidationResult.Invalid("URL cannot contain spaces. Check the pasted link.")
        }

        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return StreamUrlValidationResult.Invalid("Malformed URL. Enter a valid https:// or rtsp:// video link.")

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
                "FTP links are not supported. Use a direct HTTPS, HLS (.m3u8), DASH (.mpd), RTSP, or public video page link.",
            )
            else -> return StreamUrlValidationResult.Invalid(
                "Unsupported scheme '$scheme://'. Only https:// and rtsp:// video links are supported.",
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

        if (DRM_SUBSCRIPTION_HOSTS.any { host == it || host.endsWith(".$it") } && !hasDirectMediaExtension(uri.path)) {
            return StreamUrlValidationResult.Invalid(
                "This subscription platform uses DRM-encrypted playback that third-party video players cannot legally play or bypass.",
            )
        }

        val path = uri.rawPath.orEmpty()
        val lowerPath = path.lowercase(Locale.US)
        val isDirectExtension = hasDirectMediaExtension(path)
        val knownWebPlatform = detectWebVideoPlatform(host)

        val protocol: StreamProtocol
        val requiresResolution: Boolean
        val detectedBadge: String

        when {
            scheme == "rtsp" -> {
                protocol = StreamProtocol.Rtsp
                requiresResolution = false
                detectedBadge = StreamProtocol.Rtsp.badge
            }
            lowerPath.endsWith(".m3u8") || lowerPath.contains(".m3u8") -> {
                protocol = StreamProtocol.Hls
                requiresResolution = false
                detectedBadge = StreamProtocol.Hls.badge
            }
            lowerPath.endsWith(".mpd") || lowerPath.contains(".mpd") -> {
                protocol = StreamProtocol.Dash
                requiresResolution = false
                detectedBadge = StreamProtocol.Dash.badge
            }
            isDirectExtension -> {
                protocol = StreamProtocol.Progressive
                requiresResolution = false
                detectedBadge = StreamProtocol.Progressive.badge
            }
            knownWebPlatform != null -> {
                protocol = StreamProtocol.WebPage
                requiresResolution = true
                detectedBadge = knownWebPlatform
            }
            else -> {
                // Extension-less HTTPS link: could be either a direct CDN stream or an HTML5 video page.
                // Let PublicStreamResolver inspect Content-Type / public page metadata off the main thread.
                protocol = StreamProtocol.WebPage
                requiresResolution = true
                detectedBadge = "AUTO"
            }
        }

        val containsSecrets = hasSensitiveQueryParams(uri.rawQuery)
        val safePersistUrl = sanitizeForPersistence(trimmed)
        val sanitizedDisplay = buildSafeDisplayUrl(scheme, host, uri.port, uri.path.orEmpty(), !uri.rawQuery.isNullOrBlank())
        val suggestedTitle = extractTitle(host, uri.path.orEmpty(), protocol, knownWebPlatform)

        return StreamUrlValidationResult.Valid(
            normalizedUrl = trimmed,
            safePersistUrl = safePersistUrl,
            displayUrl = sanitizedDisplay,
            suggestedTitle = suggestedTitle,
            protocol = protocol,
            containsRedactedSecrets = containsSecrets,
            requiresResolution = requiresResolution,
            detectedSourceBadge = detectedBadge,
        )
    }

    private fun hasDirectMediaExtension(path: String?): Boolean {
        val lower = path?.lowercase(Locale.US).orEmpty()
        return DIRECT_EXTENSIONS.any { lower.endsWith(it) }
    }

    private fun detectWebVideoPlatform(host: String): String? = when {
        host == "dailymotion.com" || host.endsWith(".dailymotion.com") || host == "dai.ly" -> "DAILYMOTION"
        host == "vimeo.com" || host.endsWith(".vimeo.com") -> "VIMEO"
        host == "archive.org" || host.endsWith(".archive.org") -> "ARCHIVE.ORG"
        host == "streamable.com" || host.endsWith(".streamable.com") -> "STREAMABLE"
        host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtu.be" -> "YOUTUBE"
        else -> null
    }

    private fun extractTitle(
        host: String,
        path: String,
        protocol: StreamProtocol,
        platformBadge: String?,
    ): String {
        val segment = path.trimEnd('/').substringAfterLast('/').trim()
        if (platformBadge != null) {
            return if (segment.isNotBlank() && segment.length <= 36) {
                "$platformBadge • $segment"
            } else {
                "$platformBadge Video"
            }
        }
        if (segment.isNotBlank() && segment.length <= 48) {
            return segment
        }
        return "${protocol.badge} Stream ($host)"
    }

    companion object {
        private val DIRECT_EXTENSIONS = listOf(".mp4", ".mkv", ".webm", ".m3u8", ".mpd", ".mov", ".ts", ".m4v", ".3gp")
        private val DRM_SUBSCRIPTION_HOSTS = listOf(
            "netflix.com",
            "primevideo.com",
            "disneyplus.com",
            "hulu.com",
            "max.com",
            "hbomax.com",
            "peacocktv.com",
            "paramountplus.com",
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
            "sec",
            "password",
            "passwd",
            "pwd",
            "jwt",
            "session",
            "sessionid",
            "cookie",
            "credential",
            "x-amz-signature",
            "x-amz-security-token",
            "x-goog-signature",
            "hdnts",
            "hdnea",
            "policy",
        )

        fun hasSensitiveQueryParams(rawQuery: String?): Boolean {
            if (rawQuery.isNullOrBlank()) return false
            return rawQuery.split('&').any { pair ->
                val key = pair.substringBefore('=').lowercase(Locale.US)
                key in SENSITIVE_QUERY_KEYS ||
                    key.contains("token") ||
                    key.contains("secret") ||
                    key.contains("signature") ||
                    key.contains("auth")
            }
        }

        /**
         * Returns a URL safe for SQLite persistence and navigation routes: strips embedded userInfo
         * and removes sensitive query parameters while preserving benign parameters (like video IDs).
         */
        fun sanitizeForPersistence(rawUrl: String): String {
            val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return rawUrl.trim()
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return rawUrl.trim()
            val host = uri.host?.lowercase(Locale.US) ?: return rawUrl.trim()
            val portPart = if (uri.port != -1) ":${uri.port}" else ""
            val pathPart = uri.rawPath.orEmpty()
            val safeQuery = uri.rawQuery
                ?.split('&')
                ?.filter { pair ->
                    if (pair.isBlank()) return@filter false
                    val key = pair.substringBefore('=').lowercase(Locale.US)
                    key !in SENSITIVE_QUERY_KEYS &&
                        !key.contains("token") &&
                        !key.contains("secret") &&
                        !key.contains("signature") &&
                        !key.contains("auth")
                }
                ?.joinToString("&")
                ?.takeIf { it.isNotBlank() }

            return buildString {
                append(scheme).append("://").append(host).append(portPart).append(pathPart)
                if (safeQuery != null) {
                    append('?').append(safeQuery)
                }
            }
        }

        /**
         * Returns a compact, secret-free display URL (`scheme://host/path` + `?...` if query existed).
         */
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
            val portPart = if (port != -1) ":$port" else ""
            val base = "$scheme://$host$portPart$path"
            return if (hasQuery) "$base?..." else base
        }
    }
}
