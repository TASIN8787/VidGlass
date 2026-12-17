package com.vidglass.app.playback.stream

import com.vidglass.app.core.util.DispatcherProvider
import com.vidglass.app.domain.model.StreamProtocol
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.BufferedInputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket

sealed interface StreamResolutionResult {
    data class Success(
        val playbackUrl: String,
        val resolvedTitle: String?,
        val resolvedProtocol: StreamProtocol,
        val playbackHeaders: Map<String, String> = emptyMap(),
    ) : StreamResolutionResult

    data class Failure(
        val userMessage: String,
    ) : StreamResolutionResult
}

/**
 * VLC-style public media link resolver for VidGlass.
 *
 * Security & honesty guarantees:
 * - Runs strictly off the main thread on [DispatcherProvider.io].
 * - Enforces HTTPS-only resolution (`cleartextTrafficPermitted="false"` — rejects HTTP downgrades).
 * - Never logs resolved stream URLs, query tokens, or cookies.
 * - Never bypasses DRM, paywalls, login walls, CAPTCHAs, or anti-bot challenges; surfaces an
 *   honest error message whenever a host requires authentication, bot verification, or DRM.
 */
class PublicStreamResolver(
    private val dispatchers: DispatcherProvider,
) {
    suspend fun resolve(rawUrl: String): StreamResolutionResult = withContext(dispatchers.io) {
        resolveInternal(rawUrl, allowIframeRecursion = true)
    }

    private fun resolveInternal(
        rawUrl: String,
        allowIframeRecursion: Boolean,
    ): StreamResolutionResult {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull()
            ?: return StreamResolutionResult.Failure("Malformed video link.")
        val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
        if (scheme == "rtsp") {
            return StreamResolutionResult.Success(
                playbackUrl = rawUrl.trim(),
                resolvedTitle = null,
                resolvedProtocol = StreamProtocol.Rtsp,
            )
        }
        if (scheme != "https") {
            return StreamResolutionResult.Failure("Only HTTPS and RTSP links are supported.")
        }

        val host = uri.host?.lowercase(Locale.US).orEmpty()

        // 1. Dailymotion (dailymotion.com/video/{id}, dai.ly/{id}, geo.dailymotion.com/player.html?video={id})
        extractDailymotionVideoId(uri)?.let { videoId ->
            return resolveDailymotion(videoId)
        }

        // 2. Internet Archive (archive.org/details/{identifier})
        extractArchiveIdentifier(uri)?.let { identifier ->
            return resolveInternetArchive(identifier)
        }

        // 3. Streamable (streamable.com/{shortcode})
        extractStreamableCode(uri)?.let { code ->
            return resolveStreamable(code)
        }

        // 4. Vimeo (vimeo.com/{id}, player.vimeo.com/video/{id})
        extractVimeoVideoId(uri)?.let { videoId ->
            return resolveVimeo(videoId, rawUrl.trim())
        }

        // 5. YouTube public watch / shorts / youtu.be (direct public streams only; no anti-bot/cipher bypass)
        extractYouTubeVideoId(uri)?.let { videoId ->
            return resolvePublicYouTube(videoId)
        }

        // 6. PeerTube instances (/w/{id} or /videos/watch/{id}) — falls through cleanly to HTML5 resolver
        extractPeerTubeVideoId(uri)?.let { peerTubeId ->
            val peerResult = resolvePeerTube(host, peerTubeId)
            if (peerResult is StreamResolutionResult.Success) {
                return peerResult
            }
        }

        // 7. Universal HTTPS probe & HTML5 / OpenGraph / JSON-LD / embedded stream extractor
        return resolveGenericWebOrDirect(rawUrl.trim(), allowIframeRecursion)
    }

    private fun resolveDailymotion(videoId: String): StreamResolutionResult {
        val metaUrl = "https://www.dailymotion.com/player/metadata/video/$videoId"
        val reqHeaders = mapOf(
            "User-Agent" to BROWSER_USER_AGENT,
            "Referer" to "https://www.dailymotion.com/",
            "Accept" to "application/json, */*",
        )
        val response = fetchHttpsText(metaUrl, reqHeaders)
            ?: return StreamResolutionResult.Failure("Could not reach Dailymotion. Check your internet connection.")

        if (response.statusCode !in 200..299) {
            return StreamResolutionResult.Failure(
                "Dailymotion returned HTTP ${response.statusCode}. The video may be private, deleted, or unavailable.",
            )
        }

        val parsed = parseDailymotionMetadataJson(response.body)
            ?: return StreamResolutionResult.Failure(
                "No playable public stream was found for this Dailymotion video (it may be geo-blocked, private, or removed).",
            )

        if (parsed.errorMessage != null) {
            return StreamResolutionResult.Failure(parsed.errorMessage)
        }

        val masterHeaders = buildMap {
            put("User-Agent", BROWSER_USER_AGENT)
            put("Referer", "https://www.dailymotion.com/")
            if (response.cookieHeader.isNotBlank()) {
                put("Cookie", response.cookieHeader)
            }
        }

        // Resolve the master manifest right here with the session cookie so ExoPlayer gets a
        // direct CDN HLS variant playlist (e.g., vod*.cf.dmcdn.net) that streams reliably without
        // cookie-bound redirect failures across HLS loaders.
        var finalUrl = parsed.playbackUrl!!
        var finalHeaders: Map<String, String> = masterHeaders
        if (parsed.protocol == StreamProtocol.Hls) {
            val masterResp = fetchHttpsTextHostFirst(finalUrl, masterHeaders)
                ?: fetchHttpsText(finalUrl, masterHeaders)
            val variantUrl = if (masterResp != null && masterResp.statusCode in 200..299) {
                selectBestHlsVariantUrl(masterResp.body, masterResp.finalUrl)
            } else {
                null
            }
            if (variantUrl != null) {
                finalUrl = variantUrl
                finalHeaders = mapOf(
                    "User-Agent" to BROWSER_USER_AGENT,
                    "Referer" to "https://www.dailymotion.com/",
                )
            }
        }

        return StreamResolutionResult.Success(
            playbackUrl = finalUrl,
            resolvedTitle = parsed.title,
            resolvedProtocol = parsed.protocol,
            playbackHeaders = finalHeaders,
        )
    }

    private fun resolveInternetArchive(identifier: String): StreamResolutionResult {
        val metaUrl = "https://archive.org/metadata/$identifier"
        val response = fetchHttpsText(
            metaUrl,
            mapOf("User-Agent" to BROWSER_USER_AGENT, "Accept" to "application/json"),
        ) ?: return StreamResolutionResult.Failure("Could not reach archive.org. Check your internet connection.")

        if (response.statusCode !in 200..299) {
            return StreamResolutionResult.Failure("Internet Archive returned HTTP ${response.statusCode}.")
        }

        return parseArchiveMetadataJson(identifier, response.body)
            ?: StreamResolutionResult.Failure("No direct MP4, WebM, or MKV video file was found in this Internet Archive item.")
    }

    private fun resolveStreamable(code: String): StreamResolutionResult {
        val apiUrl = "https://api.streamable.com/videos/$code"
        val response = fetchHttpsText(
            apiUrl,
            mapOf("User-Agent" to BROWSER_USER_AGENT, "Accept" to "application/json"),
        ) ?: return StreamResolutionResult.Failure("Could not reach Streamable. Check your internet connection.")

        if (response.statusCode !in 200..299) {
            return StreamResolutionResult.Failure("Streamable returned HTTP ${response.statusCode}. The clip may have expired.")
        }

        return parseStreamableJson(response.body)
            ?: StreamResolutionResult.Failure("No playable public MP4 stream was found for this Streamable clip.")
    }

    private fun resolveVimeo(videoId: String, originalUrl: String): StreamResolutionResult {
        val embedUrl = "https://player.vimeo.com/video/$videoId"
        val response = fetchHttpsText(
            embedUrl,
            mapOf(
                "User-Agent" to BROWSER_USER_AGENT,
                "Referer" to "https://vimeo.com/",
                "Accept" to "text/html,application/xhtml+xml,*/*",
            ),
        ) ?: return StreamResolutionResult.Failure("Could not reach Vimeo. Check your internet connection.")

        if (response.statusCode == 403 || response.statusCode == 401) {
            return StreamResolutionResult.Failure(
                "This Vimeo video is private, password-protected, or restricted from external players (HTTP ${response.statusCode}).",
            )
        }
        if (response.statusCode !in 200..299) {
            return StreamResolutionResult.Failure("Vimeo returned HTTP ${response.statusCode}.")
        }

        val parsed = parseVimeoPlayerHtmlOrJson(response.body)
        if (parsed != null) {
            val headers = buildMap {
                put("User-Agent", BROWSER_USER_AGENT)
                put("Referer", "https://player.vimeo.com/")
                if (response.cookieHeader.isNotBlank()) put("Cookie", response.cookieHeader)
            }
            return parsed.copy(playbackHeaders = headers)
        }

        return resolveGenericWebOrDirect(originalUrl, allowIframeRecursion = false)
    }

    private fun resolvePeerTube(host: String, videoId: String): StreamResolutionResult {
        val apiUrl = "https://$host/api/v1/videos/$videoId"
        val response = fetchHttpsText(
            apiUrl,
            mapOf("User-Agent" to BROWSER_USER_AGENT, "Accept" to "application/json"),
        ) ?: return StreamResolutionResult.Failure("Could not reach PeerTube instance.")

        if (response.statusCode !in 200..299) {
            return StreamResolutionResult.Failure("PeerTube API unavailable.")
        }
        return parsePeerTubeVideoJson(response.body)
            ?: StreamResolutionResult.Failure("No playable stream found in PeerTube metadata.")
    }

    private fun resolvePublicYouTube(videoId: String): StreamResolutionResult {
        val watchUrl = "https://www.youtube.com/watch?v=$videoId"
        val response = fetchHttpsText(
            watchUrl,
            mapOf(
                "User-Agent" to BROWSER_USER_AGENT,
                "Accept-Language" to "en-US,en;q=0.9",
                "Accept" to "text/html,application/xhtml+xml,*/*",
            ),
        ) ?: return StreamResolutionResult.Failure("Could not reach YouTube. Check your internet connection.")

        if (response.statusCode !in 200..299) {
            return StreamResolutionResult.Failure("YouTube returned HTTP ${response.statusCode}.")
        }

        val playerJson = extractYtInitialPlayerResponse(response.body)
            ?: return StreamResolutionResult.Failure(
                "YouTube did not expose a direct public playback manifest for this video. VidGlass does not bypass anti-bot checks, logins, or encrypted YouTube streams.",
            )

        return parseYouTubePlayerJson(playerJson, response.cookieHeader)
    }

    private fun resolveGenericWebOrDirect(
        targetUrl: String,
        allowIframeRecursion: Boolean,
    ): StreamResolutionResult {
        var connection: HttpURLConnection? = null
        try {
            val probed = openHttpsConnectionFollowingRedirects(
                startUrl = targetUrl,
                headers = mapOf(
                    "User-Agent" to BROWSER_USER_AGENT,
                    "Accept" to "text/html,application/xhtml+xml,video/*,application/vnd.apple.mpegurl,*/*;q=0.8",
                ),
            ) ?: return StreamResolutionResult.Failure(
                "Could not connect securely via HTTPS (network unreachable or redirected to insecure HTTP).",
            )
            connection = probed.connection

            val status = connection.responseCode
            if (status !in 200..299) {
                return StreamResolutionResult.Failure("Server returned HTTP $status for this link.")
            }

            val contentType = connection.contentType?.lowercase(Locale.US).orEmpty()
            val finalUrl = probed.finalUrl

            if (isDirectMediaContentType(contentType)) {
                val detectedProto = when {
                    contentType.contains("mpegurl") || finalUrl.contains(".m3u8", ignoreCase = true) -> StreamProtocol.Hls
                    contentType.contains("dash+xml") || finalUrl.contains(".mpd", ignoreCase = true) -> StreamProtocol.Dash
                    else -> StreamProtocol.Progressive
                }
                return StreamResolutionResult.Success(
                    playbackUrl = finalUrl,
                    resolvedTitle = null,
                    resolvedProtocol = detectedProto,
                    playbackHeaders = buildMap {
                        put("User-Agent", BROWSER_USER_AGENT)
                        if (probed.cookieHeader.isNotBlank()) put("Cookie", probed.cookieHeader)
                    },
                )
            }

            if (!contentType.contains("html") && !contentType.contains("xml") && !contentType.contains("json") && contentType.isNotBlank()) {
                return StreamResolutionResult.Failure(
                    "This link returned '$contentType', which is not a playable video stream or video webpage.",
                )
            }

            val html = readBoundedText(connection, MAX_HTML_BYTES)
            val pageTitle = extractHtmlTitle(html)

            val extracted = extractDirectStreamsFromHtml(html, baseUrl = finalUrl)
            if (extracted != null) {
                val headers = buildMap {
                    put("User-Agent", BROWSER_USER_AGENT)
                    put("Referer", finalUrl)
                    if (probed.cookieHeader.isNotBlank()) put("Cookie", probed.cookieHeader)
                }
                return StreamResolutionResult.Success(
                    playbackUrl = extracted.first,
                    resolvedTitle = pageTitle,
                    resolvedProtocol = extracted.second,
                    playbackHeaders = headers,
                )
            }

            if (allowIframeRecursion) {
                val iframeUrl = extractEmbedIframeUrl(html, baseUrl = finalUrl)
                if (iframeUrl != null && iframeUrl != finalUrl) {
                    val nested = resolveInternal(iframeUrl, allowIframeRecursion = false)
                    if (nested is StreamResolutionResult.Success) {
                        return nested.copy(resolvedTitle = nested.resolvedTitle ?: pageTitle)
                    }
                }
            }

            return StreamResolutionResult.Failure(
                "No direct public video stream was found on this webpage. The site may require sign-in, JavaScript DRM, or an unsupported player.",
            )
        } catch (t: Throwable) {
            return StreamResolutionResult.Failure(
                "Could not inspect this link (${t.javaClass.simpleName}). Check the URL and internet connection.",
            )
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private data class HttpsResponse(
        val statusCode: Int,
        val body: String,
        val finalUrl: String,
        val cookieHeader: String,
    )

    private data class ProbedConnection(
        val connection: HttpURLConnection,
        val finalUrl: String,
        val cookieHeader: String,
    )

    /**
     * Performs a strict-TLS HTTP/1.1 GET with RFC 9110 `Host` header placed FIRST (some CDNs such
     * as Dailymotion's `cdndirector` return HTTP 403 when `HttpsURLConnection` emits `Host` last).
     * Performs full certificate + hostname verification before transmitting any bytes.
     */
    private fun fetchHttpsTextHostFirst(
        urlString: String,
        headers: Map<String, String>,
        redirectsRemaining: Int = 3,
    ): HttpsResponse? {
        val uri = runCatching { URI(urlString) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
        val port = if (uri.port > 0) uri.port else 443
        val rawPath = uri.rawPath?.takeIf { it.isNotBlank() } ?: "/"
        val pathAndQuery = if (!uri.rawQuery.isNullOrBlank()) "$rawPath?${uri.rawQuery}" else rawPath

        var socket: SSLSocket? = null
        var redirectTarget: String? = null
        val response = try {
            val sf = HttpsURLConnection.getDefaultSSLSocketFactory()
            socket = (sf.createSocket() as SSLSocket)
            socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            socket.soTimeout = READ_TIMEOUT_MS
            val params = socket.sslParameters
            runCatching { SNIHostName(host) }.getOrNull()?.let { sni ->
                params.serverNames = listOf(sni)
            }
            params.endpointIdentificationAlgorithm = "HTTPS"
            socket.sslParameters = params
            socket.startHandshake()
            if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, socket.session)) {
                return null
            }

            val reqBuilder = StringBuilder()
                .append("GET ").append(pathAndQuery).append(" HTTP/1.1\r\n")
                .append("Host: ").append(host).append("\r\n")
            headers.forEach { (k, v) ->
                if (!k.equals("Host", ignoreCase = true) &&
                    !k.equals("Connection", ignoreCase = true) &&
                    !k.equals("Accept-Encoding", ignoreCase = true)
                ) {
                    reqBuilder.append(k).append(": ").append(v).append("\r\n")
                }
            }
            if (headers.keys.none { it.equals("Accept", ignoreCase = true) }) {
                reqBuilder.append("Accept: */*\r\n")
            }
            reqBuilder.append("Accept-Encoding: identity\r\n")
            reqBuilder.append("Connection: close\r\n\r\n")

            socket.outputStream.write(reqBuilder.toString().toByteArray(Charsets.UTF_8))
            socket.outputStream.flush()

            val input = BufferedInputStream(socket.inputStream)
            val statusLine = readAsciiLine(input) ?: return null
            val statusCode = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: return null

            var isChunked = false
            var locationHeader: String? = null
            while (true) {
                val hLine = readAsciiLine(input) ?: break
                if (hLine.isEmpty()) break
                if (hLine.startsWith("Transfer-Encoding:", ignoreCase = true) &&
                    hLine.contains("chunked", ignoreCase = true)
                ) {
                    isChunked = true
                } else if (hLine.startsWith("Location:", ignoreCase = true)) {
                    locationHeader = hLine.substringAfter(':').trim()
                }
            }

            if (statusCode in listOf(301, 302, 303, 307, 308) &&
                !locationHeader.isNullOrBlank() &&
                redirectsRemaining > 0
            ) {
                val next = runCatching { uri.resolve(locationHeader).toString() }.getOrNull()
                if (next != null && next.startsWith("https://", ignoreCase = true)) {
                    redirectTarget = next
                }
                null
            } else {
                val rawBody = if (isChunked) {
                    readChunkedBounded(input, MAX_HTML_BYTES)
                } else {
                    readFixedBounded(input, MAX_HTML_BYTES)
                }
                HttpsResponse(
                    statusCode = statusCode,
                    body = rawBody,
                    finalUrl = urlString,
                    cookieHeader = "",
                )
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { socket?.close() }
        }

        if (redirectTarget != null) {
            val nextHost = runCatching { URI(redirectTarget).host }.getOrNull()
            val forwardHeaders = if (nextHost != null && nextHost.equals(host, ignoreCase = true)) {
                headers
            } else {
                headers.filterKeys { !it.equals("Cookie", ignoreCase = true) }
            }
            return fetchHttpsTextHostFirst(redirectTarget, forwardHeaders, redirectsRemaining - 1)
        }
        return response
    }

    private fun readAsciiLine(input: BufferedInputStream): String? {
        val baos = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) {
                return if (baos.size() == 0) null else baos.toString(Charsets.UTF_8.name())
            }
            if (b == '\n'.code) break
            if (b != '\r'.code) baos.write(b)
        }
        return baos.toString(Charsets.UTF_8.name())
    }

    private fun readFixedBounded(input: BufferedInputStream, maxBytes: Int): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var remaining = maxBytes
        while (remaining > 0) {
            val n = input.read(buf, 0, minOf(buf.size, remaining))
            if (n <= 0) break
            out.write(buf, 0, n)
            remaining -= n
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun readChunkedBounded(input: BufferedInputStream, maxBytes: Int): String {
        val out = ByteArrayOutputStream()
        var remaining = maxBytes
        while (remaining > 0) {
            val sizeLine = readAsciiLine(input) ?: break
            val chunkSize = sizeLine.substringBefore(';').trim().toIntOrNull(16) ?: break
            if (chunkSize <= 0) break
            var toRead = chunkSize
            val buf = ByteArray(4 * 1024)
            while (toRead > 0) {
                val n = input.read(buf, 0, minOf(buf.size, toRead))
                if (n <= 0) break
                val keep = minOf(n, remaining)
                if (keep > 0) {
                    out.write(buf, 0, keep)
                    remaining -= keep
                }
                toRead -= n
            }
            readAsciiLine(input) // trailing CRLF after chunk
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun fetchHttpsText(
        urlString: String,
        headers: Map<String, String>,
    ): HttpsResponse? {
        var conn: HttpURLConnection? = null
        return try {
            val probed = openHttpsConnectionFollowingRedirects(urlString, headers) ?: return null
            conn = probed.connection
            val status = conn.responseCode
            val body = readBoundedText(conn, MAX_HTML_BYTES)
            HttpsResponse(
                statusCode = status,
                body = body,
                finalUrl = probed.finalUrl,
                cookieHeader = probed.cookieHeader,
            )
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun openHttpsConnectionFollowingRedirects(
        startUrl: String,
        headers: Map<String, String>,
    ): ProbedConnection? {
        var currentUrl = startUrl
        val cookieJar = linkedMapOf<String, String>()

        repeat(MAX_REDIRECTS) {
            val parsed = runCatching { URI(currentUrl) }.getOrNull() ?: return null
            if (!parsed.scheme.equals("https", ignoreCase = true)) return null

            val conn = (URL(currentUrl).openConnection() as? HttpsURLConnection) ?: return null
            conn.instanceFollowRedirects = false
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.requestMethod = "GET"
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            if (cookieJar.isNotEmpty()) {
                conn.setRequestProperty(
                    "Cookie",
                    cookieJar.entries.joinToString("; ") { "${it.key}=${it.value}" },
                )
            }

            val status = conn.responseCode
            collectResponseCookies(conn, cookieJar)

            if (status in setOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) return null
                val nextUri = runCatching { parsed.resolve(location).toString() }.getOrNull() ?: return null
                if (!nextUri.startsWith("https://", ignoreCase = true)) return null
                currentUrl = nextUri
            } else {
                val cookieStr = cookieJar.entries.joinToString("; ") { "${it.key}=${it.value}" }
                return ProbedConnection(conn, currentUrl, cookieStr)
            }
        }
        return null
    }

    private fun collectResponseCookies(conn: HttpURLConnection, jar: MutableMap<String, String>) {
        conn.headerFields?.forEach { (headerName, values) ->
            if (headerName.equals("Set-Cookie", ignoreCase = true)) {
                values.forEach { rawCookie ->
                    val nameValue = rawCookie.substringBefore(';').trim()
                    val eqIdx = nameValue.indexOf('=')
                    if (eqIdx > 0) {
                        val name = nameValue.substring(0, eqIdx).trim()
                        val value = nameValue.substring(eqIdx + 1).trim()
                        if (name.isNotEmpty()) {
                            jar[name] = value
                        }
                    }
                }
            }
        }
    }

    private fun readBoundedText(conn: HttpURLConnection, maxBytes: Int): String {
        val stream = runCatching {
            if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        }.getOrNull() ?: return ""
        return stream.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8 * 1024)
            var remaining = maxBytes
            while (remaining > 0) {
                val read = input.read(buf, 0, minOf(buf.size, remaining))
                if (read <= 0) break
                out.write(buf, 0, read)
                remaining -= read
            }
            out.toString(Charsets.UTF_8.name())
        }
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 10_000
        private const val MAX_REDIRECTS = 5
        private const val MAX_HTML_BYTES = 512 * 1024

        private val jsonParser = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        private fun parseJsonObject(raw: String): JsonObject? =
            runCatching { jsonParser.parseToJsonElement(raw).jsonObject }.getOrNull()

        private fun JsonObject.str(key: String): String? =
            runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull()?.takeIf { it.isNotBlank() }

        private fun JsonObject.obj(key: String): JsonObject? =
            runCatching { this[key]?.jsonObject }.getOrNull()

        private fun JsonObject.arr(key: String): JsonArray? =
            runCatching { this[key]?.jsonArray }.getOrNull()

        private fun JsonObject.intVal(key: String): Int? =
            runCatching { this[key]?.jsonPrimitive?.intOrNull }.getOrNull()

        internal data class DailymotionParsed(
            val playbackUrl: String?,
            val title: String?,
            val protocol: StreamProtocol,
            val errorMessage: String? = null,
        )

        internal fun extractDailymotionVideoId(uri: URI): String? {
            val host = uri.host?.lowercase(Locale.US).orEmpty()
            val path = uri.path.orEmpty()
            if (host == "dai.ly") {
                val id = path.trim('/').substringBefore('/').substringBefore('_')
                return id.takeIf { it.matches(Regex("[a-zA-Z0-9]{5,12}")) }
            }
            if (host == "dailymotion.com" || host.endsWith(".dailymotion.com")) {
                val pathMatch = Regex("/(?:embed/)?video/([a-zA-Z0-9]{5,12})").find(path)
                if (pathMatch != null) return pathMatch.groupValues[1]
                val queryVideo = extractQueryParam(uri.rawQuery, "video")
                if (queryVideo != null && queryVideo.matches(Regex("[a-zA-Z0-9]{5,12}"))) {
                    return queryVideo
                }
            }
            return null
        }

        internal fun parseDailymotionMetadataJson(rawJson: String): DailymotionParsed? {
            val root = parseJsonObject(rawJson) ?: return null
            val errorObj = root.obj("error")
            if (errorObj != null) {
                val errMsg = errorObj.str("raw_message")
                    ?: errorObj.str("message")
                    ?: errorObj.str("title")
                    ?: "Dailymotion reported this video is unavailable."
                return DailymotionParsed(null, null, StreamProtocol.Hls, errorMessage = errMsg)
            }

            val title = root.str("title")
            val qualities = root.obj("qualities") ?: return null

            val preferredKeys = listOf("auto", "1080", "720", "480", "380", "240")
            val allKeys = linkedSetOf<String>().apply {
                addAll(preferredKeys)
                addAll(qualities.keys)
            }

            var fallbackMp4: String? = null
            for (key in allKeys) {
                val arr = qualities.arr(key) ?: continue
                for (elem in arr) {
                    val item = runCatching { elem.jsonObject }.getOrNull() ?: continue
                    val type = item.str("type")?.lowercase(Locale.US).orEmpty()
                    val url = item.str("url")?.trim().orEmpty()
                    if (!url.startsWith("https://", ignoreCase = true)) continue
                    if (type.contains("mpegurl") || url.contains(".m3u8", ignoreCase = true)) {
                        return DailymotionParsed(url, title, StreamProtocol.Hls)
                    }
                    if (fallbackMp4 == null && (type.contains("mp4") || url.contains(".mp4", ignoreCase = true))) {
                        fallbackMp4 = url
                    }
                }
            }
            return fallbackMp4?.let { DailymotionParsed(it, title, StreamProtocol.Progressive) }
        }

        internal fun selectBestHlsVariantUrl(
            masterPlaylist: String,
            masterUrl: String,
        ): String? {
            if (!masterPlaylist.contains("#EXT-X-STREAM-INF", ignoreCase = true)) return null
            val baseUri = runCatching { URI(masterUrl) }.getOrNull()
            val lines = masterPlaylist.lines()
            var bestUrl: String? = null
            var bestBandwidth = -1L

            var i = 0
            while (i < lines.size) {
                val line = lines[i].trim()
                if (line.startsWith("#EXT-X-STREAM-INF:", ignoreCase = true)) {
                    val bw = Regex("""BANDWIDTH=(\d+)""", RegexOption.IGNORE_CASE)
                        .find(line)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                    var nextIdx = i + 1
                    while (nextIdx < lines.size && (lines[nextIdx].isBlank() || lines[nextIdx].trim().startsWith("#"))) {
                        nextIdx++
                    }
                    if (nextIdx < lines.size) {
                        val candidate = lines[nextIdx].trim()
                        val resolved = runCatching {
                            when {
                                candidate.startsWith("https://", ignoreCase = true) -> candidate
                                baseUri != null -> baseUri.resolve(candidate).toString()
                                else -> null
                            }
                        }.getOrNull()
                        if (resolved != null && resolved.startsWith("https://", ignoreCase = true) && bw >= bestBandwidth) {
                            bestBandwidth = bw
                            bestUrl = resolved
                        }
                    }
                    i = nextIdx + 1
                } else {
                    i++
                }
            }
            return bestUrl
        }

        internal fun extractArchiveIdentifier(uri: URI): String? {
            val host = uri.host?.lowercase(Locale.US).orEmpty()
            if (host != "archive.org" && !host.endsWith(".archive.org")) return null
            val match = Regex("^/(?:details|embed)/([^/?#]+)").find(uri.path.orEmpty()) ?: return null
            return match.groupValues[1].takeIf { it.isNotBlank() }
        }

        internal fun parseArchiveMetadataJson(
            identifier: String,
            rawJson: String,
        ): StreamResolutionResult.Success? {
            val root = parseJsonObject(rawJson) ?: return null
            val title = root.obj("metadata")?.str("title") ?: identifier
            val files = root.arr("files") ?: return null

            var bestName: String? = null
            var bestScore = -1
            for (elem in files) {
                val f = runCatching { elem.jsonObject }.getOrNull() ?: continue
                val name = f.str("name")?.trim() ?: continue
                val lower = name.lowercase(Locale.US)
                val extScore = when {
                    lower.endsWith(".mp4") -> 30
                    lower.endsWith(".webm") -> 20
                    lower.endsWith(".mkv") -> 15
                    else -> continue
                }
                val sizeScore = if ((f.str("size")?.toLongOrNull() ?: 0L) > 1_000_000L) 10 else 0
                val origBonus = if (f.str("source").equals("original", ignoreCase = true)) 5 else 0
                val total = extScore + sizeScore + origBonus
                if (total > bestScore) {
                    bestScore = total
                    bestName = name
                }
            }

            val chosen = bestName ?: return null
            val encodedPath = chosen.split('/').joinToString("/") { seg ->
                URLEncoder.encode(seg, "UTF-8").replace("+", "%20")
            }
            return StreamResolutionResult.Success(
                playbackUrl = "https://archive.org/download/$identifier/$encodedPath",
                resolvedTitle = title,
                resolvedProtocol = StreamProtocol.Progressive,
            )
        }

        internal fun extractStreamableCode(uri: URI): String? {
            val host = uri.host?.lowercase(Locale.US).orEmpty()
            if (host != "streamable.com" && !host.endsWith(".streamable.com")) return null
            val match = Regex("^/(?:e/|o/)?([a-zA-Z0-9]{4,12})/?$").find(uri.path.orEmpty()) ?: return null
            return match.groupValues[1]
        }

        internal fun parseStreamableJson(rawJson: String): StreamResolutionResult.Success? {
            val root = parseJsonObject(rawJson) ?: return null
            val title = root.str("title")
            val files = root.obj("files") ?: return null
            for (key in listOf("mp4", "mp4-mobile")) {
                val rawUrl = files.obj(key)?.str("url")?.trim().orEmpty()
                val normalized = when {
                    rawUrl.startsWith("https://", ignoreCase = true) -> rawUrl
                    rawUrl.startsWith("//") -> "https:$rawUrl"
                    else -> ""
                }
                if (normalized.isNotBlank()) {
                    return StreamResolutionResult.Success(
                        playbackUrl = normalized,
                        resolvedTitle = title,
                        resolvedProtocol = StreamProtocol.Progressive,
                    )
                }
            }
            return null
        }

        internal fun extractVimeoVideoId(uri: URI): String? {
            val host = uri.host?.lowercase(Locale.US).orEmpty()
            if (host != "vimeo.com" && !host.endsWith(".vimeo.com")) return null
            val match = Regex("/(?:video/|channels/[^/]+/|groups/[^/]+/videos/)?(\\d{6,12})").find(uri.path.orEmpty())
                ?: return null
            return match.groupValues[1]
        }

        internal fun parseVimeoPlayerHtmlOrJson(content: String): StreamResolutionResult.Success? {
            val jsonCandidate = if (content.trimStart().startsWith("{")) {
                content
            } else {
                extractBalancedJsonAfterMarker(content, "window.playerConfig = ")
                    ?: extractBalancedJsonAfterMarker(content, "var config = ")
            } ?: return null

            val root = parseJsonObject(jsonCandidate) ?: return null
            val title = root.obj("video")?.str("title")
            val files = root.obj("request")?.obj("files") ?: return null

            val hls = files.obj("hls")
            val defaultCdn = hls?.str("default_cdn")
            val cdns = hls?.obj("cdns")
            if (cdns != null) {
                val ordered = listOfNotNull(defaultCdn) + cdns.keys
                for (cdn in ordered) {
                    val url = cdns.obj(cdn)?.str("url")?.trim().orEmpty()
                    if (url.startsWith("https://", ignoreCase = true)) {
                        return StreamResolutionResult.Success(
                            playbackUrl = url,
                            resolvedTitle = title,
                            resolvedProtocol = StreamProtocol.Hls,
                        )
                    }
                }
            }

            val progressive = files.arr("progressive")
            if (progressive != null) {
                var bestUrl: String? = null
                var bestHeight = -1
                for (elem in progressive) {
                    val item = runCatching { elem.jsonObject }.getOrNull() ?: continue
                    val url = item.str("url")?.trim().orEmpty()
                    val h = item.intVal("height") ?: 0
                    if (url.startsWith("https://", ignoreCase = true) && h >= bestHeight) {
                        bestHeight = h
                        bestUrl = url
                    }
                }
                if (bestUrl != null) {
                    return StreamResolutionResult.Success(
                        playbackUrl = bestUrl,
                        resolvedTitle = title,
                        resolvedProtocol = StreamProtocol.Progressive,
                    )
                }
            }
            return null
        }

        internal fun extractPeerTubeVideoId(uri: URI): String? {
            val match = Regex("^/(?:w|videos/watch|videos/embed)/([a-zA-Z0-9_-]{8,36})").find(uri.path.orEmpty())
                ?: return null
            return match.groupValues[1]
        }

        internal fun parsePeerTubeVideoJson(rawJson: String): StreamResolutionResult.Success? {
            val root = parseJsonObject(rawJson) ?: return null
            val title = root.str("name")

            root.arr("streamingPlaylists")?.forEach { elem ->
                val pl = runCatching { elem.jsonObject }.getOrNull() ?: return@forEach
                val url = pl.str("playlistUrl")?.trim().orEmpty()
                if (url.startsWith("https://", ignoreCase = true)) {
                    return StreamResolutionResult.Success(
                        playbackUrl = url,
                        resolvedTitle = title,
                        resolvedProtocol = StreamProtocol.Hls,
                    )
                }
            }

            val files = root.arr("files")
            if (files != null) {
                var bestUrl: String? = null
                var bestRes = -1
                for (elem in files) {
                    val f = runCatching { elem.jsonObject }.getOrNull() ?: continue
                    val url = f.str("fileUrl")?.trim().orEmpty()
                    val res = f.obj("resolution")?.intVal("id") ?: 0
                    if (url.startsWith("https://", ignoreCase = true) && res >= bestRes) {
                        bestRes = res
                        bestUrl = url
                    }
                }
                if (bestUrl != null) {
                    return StreamResolutionResult.Success(
                        playbackUrl = bestUrl,
                        resolvedTitle = title,
                        resolvedProtocol = StreamProtocol.Progressive,
                    )
                }
            }
            return null
        }

        internal fun extractYouTubeVideoId(uri: URI): String? {
            val host = uri.host?.lowercase(Locale.US).orEmpty()
            val path = uri.path.orEmpty()
            if (host == "youtu.be") {
                val id = path.trim('/').substringBefore('/')
                return id.takeIf { it.matches(Regex("[a-zA-Z0-9_-]{11}")) }
            }
            if (host == "youtube.com" || host.endsWith(".youtube.com")) {
                val v = extractQueryParam(uri.rawQuery, "v")
                if (v != null && v.matches(Regex("[a-zA-Z0-9_-]{11}"))) return v
                val pathMatch = Regex("^/(?:shorts|embed|live)/([a-zA-Z0-9_-]{11})").find(path)
                if (pathMatch != null) return pathMatch.groupValues[1]
            }
            return null
        }

        internal fun extractYtInitialPlayerResponse(html: String): String? =
            extractBalancedJsonAfterMarker(html, "ytInitialPlayerResponse = ")
                ?: extractBalancedJsonAfterMarker(html, "var ytInitialPlayerResponse = ")

        internal fun parseYouTubePlayerJson(
            rawJson: String,
            cookieHeader: String = "",
        ): StreamResolutionResult {
            val root = parseJsonObject(rawJson)
                ?: return StreamResolutionResult.Failure("Could not parse public YouTube player metadata.")

            val playability = root.obj("playabilityStatus")
            val status = playability?.str("status").orEmpty()
            if (status.isNotBlank() && !status.equals("OK", ignoreCase = true)) {
                val reason = playability?.str("reason") ?: "YouTube restricted playback ($status)."
                return StreamResolutionResult.Failure(
                    "$reason VidGlass plays direct public streams and does not bypass YouTube sign-in, anti-bot verification, or DRM.",
                )
            }

            val title = root.obj("videoDetails")?.str("title")
            val streaming = root.obj("streamingData")
                ?: return StreamResolutionResult.Failure(
                    "YouTube did not provide direct unencrypted stream URLs for this video.",
                )

            val headers = buildMap {
                put("User-Agent", BROWSER_USER_AGENT)
                put("Referer", "https://www.youtube.com/")
                if (cookieHeader.isNotBlank()) put("Cookie", cookieHeader)
            }

            val hls = streaming.str("hlsManifestUrl")?.trim().orEmpty()
            if (hls.startsWith("https://", ignoreCase = true)) {
                return StreamResolutionResult.Success(
                    playbackUrl = hls,
                    resolvedTitle = title,
                    resolvedProtocol = StreamProtocol.Hls,
                    playbackHeaders = headers,
                )
            }

            val formats = streaming.arr("formats")
            if (formats != null) {
                var bestUrl: String? = null
                var bestHeight = -1
                for (elem in formats) {
                    val fmt = runCatching { elem.jsonObject }.getOrNull() ?: continue
                    val directUrl = fmt.str("url")?.trim().orEmpty()
                    val height = fmt.intVal("height") ?: 0
                    if (directUrl.startsWith("https://", ignoreCase = true) && height >= bestHeight) {
                        bestHeight = height
                        bestUrl = directUrl
                    }
                }
                if (bestUrl != null) {
                    return StreamResolutionResult.Success(
                        playbackUrl = bestUrl,
                        resolvedTitle = title,
                        resolvedProtocol = StreamProtocol.Progressive,
                        playbackHeaders = headers,
                    )
                }
            }

            return StreamResolutionResult.Failure(
                "This YouTube video uses encrypted/ciphered streams rather than a direct public media URL. VidGlass does not bypass YouTube cipher or anti-bot protections.",
            )
        }

        internal fun extractDirectStreamsFromHtml(
            html: String,
            baseUrl: String,
        ): Pair<String, StreamProtocol>? {
            val baseUri = runCatching { URI(baseUrl) }.getOrNull()

            fun normalizeCandidate(raw: String): Pair<String, StreamProtocol>? {
                val cleaned = raw
                    .replace("&amp;", "&")
                    .replace("\\/", "/")
                    .replace("\\u0026", "&")
                    .trim()
                if (cleaned.isBlank()) return null
                val resolved = runCatching {
                    when {
                        cleaned.startsWith("https://", ignoreCase = true) -> cleaned
                        cleaned.startsWith("//") -> "https:$cleaned"
                        cleaned.startsWith("http://", ignoreCase = true) -> return null
                        baseUri != null -> baseUri.resolve(cleaned).toString()
                        else -> return null
                    }
                }.getOrNull() ?: return null
                if (!resolved.startsWith("https://", ignoreCase = true)) return null
                val lower = resolved.lowercase(Locale.US)
                val proto = when {
                    lower.contains(".m3u8") -> StreamProtocol.Hls
                    lower.contains(".mpd") -> StreamProtocol.Dash
                    lower.contains(".mp4") || lower.contains(".webm") || lower.contains(".mkv") || lower.contains(".mov") ->
                        StreamProtocol.Progressive
                    else -> return null
                }
                return resolved to proto
            }

            val mediaTagRegex = Regex(
                """<(?:video|source)\b[^>]*\bsrc\s*=\s*["']([^"']+)["']""",
                setOf(RegexOption.IGNORE_CASE),
            )
            mediaTagRegex.findAll(html).forEach { m ->
                normalizeCandidate(m.groupValues[1])?.let { return it }
            }

            val metaVideoRegex = Regex(
                """<meta\b[^>]*\b(?:property|name)\s*=\s*["'](?:og:video:secure_url|og:video:url|og:video|twitter:player:stream)["'][^>]*\bcontent\s*=\s*["']([^"']+)["']""",
                setOf(RegexOption.IGNORE_CASE),
            )
            metaVideoRegex.findAll(html).forEach { m ->
                normalizeCandidate(m.groupValues[1])?.let { return it }
            }
            val metaVideoRevRegex = Regex(
                """<meta\b[^>]*\bcontent\s*=\s*["']([^"']+)["'][^>]*\b(?:property|name)\s*=\s*["'](?:og:video:secure_url|og:video:url|og:video|twitter:player:stream)["']""",
                setOf(RegexOption.IGNORE_CASE),
            )
            metaVideoRevRegex.findAll(html).forEach { m ->
                normalizeCandidate(m.groupValues[1])?.let { return it }
            }

            val jsonLdRegex = Regex(""""contentUrl"\s*:\s*"(https?:[^"]+)"""")
            jsonLdRegex.findAll(html).forEach { m ->
                normalizeCandidate(m.groupValues[1])?.let { return it }
            }

            val embeddedUrlRegex = Regex(
                """https:\\?/\\?/[^\s"'<>\\]+?\.(?:m3u8|mpd|mp4|webm|mkv)(?:\?[^\s"'<>\\]*)?""",
                setOf(RegexOption.IGNORE_CASE),
            )
            var fallbackProgressive: Pair<String, StreamProtocol>? = null
            embeddedUrlRegex.findAll(html).forEach { m ->
                val pair = normalizeCandidate(m.value) ?: return@forEach
                if (pair.second == StreamProtocol.Hls || pair.second == StreamProtocol.Dash) {
                    return pair
                }
                if (fallbackProgressive == null) {
                    fallbackProgressive = pair
                }
            }
            return fallbackProgressive
        }

        internal fun extractEmbedIframeUrl(html: String, baseUrl: String): String? {
            val baseUri = runCatching { URI(baseUrl) }.getOrNull()
            val iframeRegex = Regex(
                """<iframe\b[^>]*\bsrc\s*=\s*["']([^"']+)["']""",
                setOf(RegexOption.IGNORE_CASE),
            )
            iframeRegex.findAll(html).forEach { m ->
                val raw = m.groupValues[1].replace("&amp;", "&").trim()
                val resolved = runCatching {
                    when {
                        raw.startsWith("https://", ignoreCase = true) -> raw
                        raw.startsWith("//") -> "https:$raw"
                        baseUri != null -> baseUri.resolve(raw).toString()
                        else -> null
                    }
                }.getOrNull() ?: return@forEach
                val host = runCatching { URI(resolved).host?.lowercase(Locale.US) }.getOrNull().orEmpty()
                if (
                    host.endsWith("dailymotion.com") ||
                    host.endsWith("vimeo.com") ||
                    host.endsWith("streamable.com") ||
                    host.endsWith("archive.org")
                ) {
                    return resolved
                }
            }
            return null
        }

        internal fun extractHtmlTitle(html: String): String? {
            val ogTitle = Regex(
                """<meta\b[^>]*\bproperty\s*=\s*["']og:title["'][^>]*\bcontent\s*=\s*["']([^"']+)["']""",
                setOf(RegexOption.IGNORE_CASE),
            ).find(html)?.groupValues?.getOrNull(1)
            val titleTag = Regex(
                """<title[^>]*>([^<]+)</title>""",
                setOf(RegexOption.IGNORE_CASE),
            ).find(html)?.groupValues?.getOrNull(1)
            return (ogTitle ?: titleTag)
                ?.replace("&amp;", "&")
                ?.replace("&quot;", "\"")
                ?.replace("&#39;", "'")
                ?.replace("&#x27;", "'")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?.take(80)
        }

        private fun isDirectMediaContentType(contentType: String): Boolean =
            contentType.startsWith("video/") ||
                contentType.startsWith("audio/") ||
                contentType.contains("mpegurl") ||
                contentType.contains("dash+xml") ||
                contentType.contains("application/octet-stream")

        private fun extractQueryParam(rawQuery: String?, key: String): String? {
            if (rawQuery.isNullOrBlank()) return null
            return rawQuery.split('&')
                .firstOrNull { it.substringBefore('=').equals(key, ignoreCase = true) }
                ?.substringAfter('=', "")
                ?.takeIf { it.isNotBlank() }
        }

        private fun extractBalancedJsonAfterMarker(text: String, marker: String): String? {
            val idx = text.indexOf(marker)
            if (idx < 0) return null
            val start = text.indexOf('{', idx + marker.length)
            if (start < 0) return null
            var depth = 0
            var inString = false
            var escaped = false
            for (i in start until text.length) {
                val ch = text[i]
                if (inString) {
                    if (escaped) {
                        escaped = false
                    } else if (ch == '\\') {
                        escaped = true
                    } else if (ch == '"') {
                        inString = false
                    }
                } else {
                    when (ch) {
                        '"' -> inString = true
                        '{' -> depth++
                        '}' -> {
                            depth--
                            if (depth == 0) {
                                return text.substring(start, i + 1)
                            }
                        }
                    }
                }
            }
            return null
        }
    }
}
