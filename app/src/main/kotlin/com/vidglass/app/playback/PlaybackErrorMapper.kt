package com.vidglass.app.playback

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

/**
 * Maps Media3 [PlaybackException] codes and network causes into concise, honest, actionable error
 * messages without ever exposing URL credentials or query tokens.
 */
@OptIn(UnstableApi::class)
object PlaybackErrorMapper {

    fun mapException(error: PlaybackException): String = mapCauseAndCode(
        errorCode = error.errorCode,
        cause = error.cause,
        rawMessage = error.cause?.message ?: error.message,
    )

    fun mapCauseAndCode(
        errorCode: Int,
        cause: Throwable?,
        rawMessage: String? = null,
    ): String {
        val rootCause = findRelevantCause(cause)
        return when (rootCause) {
            is HttpDataSource.CleartextNotPermittedException ->
                "Cleartext HTTP traffic is blocked by network security policy. Use an HTTPS URL."

            is HttpDataSource.InvalidResponseCodeException -> mapHttpStatusCode(rootCause.responseCode)

            is UnknownHostException ->
                "Server could not be reached (DNS lookup failed). Check the domain name and internet connection."

            is SocketTimeoutException ->
                "Connection timed out while contacting the stream server. Tap Retry."

            is ConnectException ->
                "Connection refused by the stream server. Check that the host and port are reachable."

            is SSLHandshakeException ->
                "Secure TLS connection failed (certificate error). VidGlass does not bypass HTTPS verification."

            else -> mapErrorCode(
                errorCode = errorCode,
                rawMessage = rawMessage,
            )
        }
    }

    fun mapHttpStatusCode(responseCode: Int): String = when (responseCode) {
        401 -> "The stream server requires authentication (HTTP 401)."
        403 -> "Access to this stream was denied by the server (HTTP 403)."
        404 -> "Stream not found on the server (HTTP 404). Verify the URL and try again."
        410 -> "This stream link has expired or is no longer available (HTTP 410)."
        in 500..599 -> "The remote stream server returned an error (HTTP $responseCode). Try again later."
        else -> "The server returned HTTP $responseCode for this stream URL."
    }

    fun mapErrorCode(errorCode: Int, rawMessage: String? = null): String = when (errorCode) {
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
            "Permission to open this video was revoked or expired. Grant access or re-select it from your library."

        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
            "This video file could not be found. It may have been moved or deleted—run Scan Now to refresh."

        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
        -> "This media container or stream format is not supported by Android Media3."

        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        -> "This media file or stream playlist appears damaged, invalid, or is not a direct video stream."

        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        -> "Your device decoder cannot play this video or audio codec."

        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ->
            "Network connection failed while loading the stream. Check your internet connection and retry."

        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
            "Network request timed out while buffering the stream. Tap Retry."

        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
            "The server returned an HTTP error for this stream URL."

        PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED ->
            "Cleartext HTTP traffic is blocked by network security policy. Use an HTTPS URL."

        PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW ->
            "Live stream fell behind the live edge. Tap Retry to rejoin live playback."

        PlaybackException.ERROR_CODE_DRM_UNSPECIFIED,
        PlaybackException.ERROR_CODE_DRM_SCHEME_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DRM_PROVISIONING_FAILED,
        PlaybackException.ERROR_CODE_DRM_CONTENT_ERROR,
        PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED,
        PlaybackException.ERROR_CODE_DRM_DISALLOWED_OPERATION,
        PlaybackException.ERROR_CODE_DRM_SYSTEM_ERROR,
        PlaybackException.ERROR_CODE_DRM_DEVICE_REVOKED,
        PlaybackException.ERROR_CODE_DRM_LICENSE_EXPIRED,
        -> "This media is DRM-protected and cannot be played without license authorization."

        else -> {
            if (!rawMessage.isNullOrBlank() && rawMessage.contains("Private Vault", ignoreCase = true)) {
                rawMessage
            } else {
                "Playback failed (${PlaybackException.getErrorCodeName(errorCode)}). Tap Retry to try again."
            }
        }
    }

    private fun findRelevantCause(initialCause: Throwable?): Throwable? {
        var current: Throwable? = initialCause
        var depth = 0
        while (current != null && depth < 5) {
            if (current is HttpDataSource.CleartextNotPermittedException ||
                current is HttpDataSource.InvalidResponseCodeException ||
                current is UnknownHostException ||
                current is SocketTimeoutException ||
                current is ConnectException ||
                current is SSLHandshakeException
            ) {
                return current
            }
            current = current.cause
            depth++
        }
        return null
    }
}
