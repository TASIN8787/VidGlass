package com.vidglass.app.playback

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class PlaybackErrorMapperTest {

    @Test
    fun mapsHttpStatusCodesCleanly() {
        assertTrue(PlaybackErrorMapper.mapHttpStatusCode(401).contains("401"))
        assertTrue(PlaybackErrorMapper.mapHttpStatusCode(403).contains("403"))
        assertTrue(PlaybackErrorMapper.mapHttpStatusCode(404).contains("404"))
        assertTrue(PlaybackErrorMapper.mapHttpStatusCode(410).contains("410"))
        assertTrue(PlaybackErrorMapper.mapHttpStatusCode(503).contains("503"))
    }

    @Test
    fun mapsDnsTimeoutTlsCleartextAndLiveEdgeErrorsWithoutLeakingSecrets() {
        val dnsMsg = PlaybackErrorMapper.mapCauseAndCode(
            errorCode = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            cause = UnknownHostException("no-such-host.invalid"),
            rawMessage = "https://cdn.example.com/live.m3u8?token=TOPSECRET999",
        )
        assertTrue(dnsMsg.contains("DNS", ignoreCase = true))
        assertFalse("Error message must never echo raw tokens", dnsMsg.contains("TOPSECRET999"))

        val timeoutMsg = PlaybackErrorMapper.mapCauseAndCode(
            errorCode = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            cause = SocketTimeoutException("timed out"),
        )
        assertTrue(timeoutMsg.contains("timed out", ignoreCase = true))

        val refusedMsg = PlaybackErrorMapper.mapCauseAndCode(
            errorCode = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            cause = ConnectException("Connection refused"),
        )
        assertTrue(refusedMsg.contains("refused", ignoreCase = true))

        val tlsMsg = PlaybackErrorMapper.mapCauseAndCode(
            errorCode = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            cause = SSLHandshakeException("CertPathValidatorException"),
        )
        assertTrue(tlsMsg.contains("TLS", ignoreCase = true))

        assertTrue(
            PlaybackErrorMapper.mapErrorCode(PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED)
                .contains("HTTPS", ignoreCase = true),
        )
        assertTrue(
            PlaybackErrorMapper.mapErrorCode(PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW)
                .contains("live edge", ignoreCase = true),
        )
    }
}
