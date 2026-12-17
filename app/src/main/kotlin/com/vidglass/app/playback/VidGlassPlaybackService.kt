package com.vidglass.app.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.vidglass.app.MainActivity
import com.vidglass.app.VidGlassApplication
import com.vidglass.app.data.vault.PrivateVaultRepository
import java.io.File

/**
 * Single lifecycle-managed AndroidX Media3 [MediaSessionService] hosting VidGlass's sole
 * [ExoPlayer] instance. Survives UI recomposition, navigation, and configuration/rotation changes.
 */
@OptIn(UnstableApi::class)
class VidGlassPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null

    override fun onCreate() {
        super.onCreate()
        val appContainer = (application as VidGlassApplication).appContainer

        val appContext = applicationContext
        val vaultFactory = VaultDataSource.Factory(
            cryptoEngine = appContainer.vaultCryptoEngine,
            vaultRootDirProvider = { File(appContext.filesDir, PrivateVaultRepository.VAULT_DIR_NAME) },
            isVaultUnlocked = { appContainer.privateVaultRepository.vaultState.value.isUnlocked },
        )
        val routingDataSourceFactory = VidGlassRoutingDataSource.Factory(
            context = this,
            vaultDataSourceFactory = vaultFactory,
            streamHeadersProvider = { appContainer.activeStreamHeaders.get() },
        )

        val audioDspEngine = appContainer.audioDspEngine

        val allowFallback = appContainer.playbackSessionGateway.playbackToolsState.value.allowDecoderFallback

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setAudioProcessors(arrayOf(audioDspEngine.audioProcessor))
                .build()
        }.setEnableDecoderFallback(allowFallback)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val bufferProfile = appContainer.settingsGateway.settingsState.value.networkBufferProfile
        val loadControl = BufferProfileConfig.buildLoadControl(bufferProfile)

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(DefaultMediaSourceFactory(routingDataSourceFactory))
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        player.addAnalyticsListener(
            object : AnalyticsListener {
                override fun onAudioSessionIdChanged(
                    eventTime: AnalyticsListener.EventTime,
                    audioSessionId: Int,
                ) {
                    audioDspEngine.onAudioSessionIdChanged(audioSessionId)
                }

                override fun onVideoDecoderInitialized(
                    eventTime: AnalyticsListener.EventTime,
                    decoderName: String,
                    initializedTimestampMs: Long,
                    initializationDurationMs: Long,
                ) {
                    appContainer.playbackSessionGateway.reportActiveVideoDecoder(decoderName)
                }
            },
        )
        if (player.audioSessionId != C.AUDIO_SESSION_ID_UNSET && player.audioSessionId != 0) {
            audioDspEngine.onAudioSessionIdChanged(player.audioSessionId)
        }

        val sessionActivityIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            sessionActivityIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val session = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityPendingIntent)
            .build()

        exoPlayer = player
        mediaSession = session
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val appContainer = (application as? VidGlassApplication)?.appContainer
        val allowBackground = appContainer?.playbackSessionGateway?.playbackToolsState?.value?.backgroundAudioEnabled == true
        val player = mediaSession?.player
        if (!allowBackground || player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            player?.pause()
            stopSelf()
        }
    }

    override fun onDestroy() {
        (application as? VidGlassApplication)?.appContainer?.audioDspEngine?.onPlaybackServiceDestroyed()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        exoPlayer = null
        super.onDestroy()
    }
}
