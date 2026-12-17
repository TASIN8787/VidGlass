package com.vidglass.app.playback.scrub

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.inspector.frame.FrameExtractor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

@Immutable
data class ScrubPreviewUiState(
    val isScrubbing: Boolean = false,
    val scrubPositionMs: Long = 0L,
    val previewBitmap: Bitmap? = null,
    val isFrameLoading: Boolean = false,
    val isTimeOnlyFallback: Boolean = false,
    val cachedHitCount: Int = 0,
    val decodedFrameCount: Int = 0,
)

private data class ScrubExtractionRequest(
    val mediaUri: String,
    val mediaSignature: String,
    val rawPositionMs: Long,
    val bucketMs: Long,
    val durationMs: Long,
    val isVault: Boolean,
    val isSeekable: Boolean,
)

/**
 * Priority non-blocking video-frame scrub preview engine.
 *
 * Architecture & performance guarantees:
 * - Never executes decoding or disk I/O on the Main thread.
 * - Uses a dedicated single-threaded [HandlerThread] dispatcher as required by Media3's
 *   [FrameExtractor] (`androidx.media3:media3-inspector-frame:1.11.1`), with automatic scaled
 *   [MediaMetadataRetriever] fallback if a codec/GL context cannot allocate a secondary decoder.
 * - Coalesces rapid drag events via [collectLatest] + adaptive bucket quantization so obsolete
 *   mid-drag requests cancel cleanly and never starve ExoPlayer.
 * - Reuses frames from a bounded L1 (12 MB) + L2 (40 MB) cache; Private Vault videos NEVER write
 *   decrypted frames to disk and degrade cleanly to time-only preview to preserve zero-disk privacy.
 * - Unseekable / live / remote streams gracefully display a time-only preview instead of faking frames.
 */
@OptIn(UnstableApi::class)
class ScrubPreviewEngine(
    context: Context,
    val cache: ScrubPreviewCache,
    private val applicationScope: CoroutineScope,
) {
    private val appContext = context.applicationContext

    private val extractorThread = HandlerThread("VidGlassScrubExtractor").apply { start() }
    private val extractorDispatcher = Handler(extractorThread.looper)
        .asCoroutineDispatcher("VidGlassScrubDispatcher")

    private val _state = MutableStateFlow(ScrubPreviewUiState())
    val state: StateFlow<ScrubPreviewUiState> = _state.asStateFlow()

    /**
     * Conflated single-slot channel: keeps ONLY the latest drag target while the current frame
     * finishes decoding. Unlike `collectLatest`, this never starves the decoder during continuous
     * dragging across buckets, delivering smooth ~6-15 fps live preview updates mid-drag.
     */
    private val requestChannel = Channel<ScrubExtractionRequest>(Channel.CONFLATED)
    private val scrubGeneration = AtomicLong(0L)
    @Volatile
    private var lastSubmittedKey: String? = null

    private var activeExtractorUri: String? = null
    private var frameExtractor: FrameExtractor? = null
    private var activeRetrieverUri: String? = null
    private var retriever: MediaMetadataRetriever? = null
    private var idleCloseJob: Job? = null
    private var frameExtractorDisabledForUri: String? = null

    init {
        applicationScope.launch(extractorDispatcher) {
            for (req in requestChannel) {
                if (!isActive) break
                processRequestOnExtractorThread(req)
            }
        }
    }

    /**
     * Called at up to 60fps while the user drags the player seek bar.
     * Immediately updates [ScrubPreviewUiState.scrubPositionMs] and checks L1 RAM cache synchronously
     * so repeated back-and-forth scrubbing shows cached frames in 0ms; schedules coalesced async
     * decoding only on a bucket cache miss.
     */
    fun onScrubPositionChanged(
        mediaUri: String?,
        mediaCacheSignature: String?,
        positionMs: Long,
        durationMs: Long,
        videoWidth: Int,
        videoHeight: Int,
        isSeekable: Boolean,
        isVaultPlayback: Boolean,
    ) {
        idleCloseJob?.cancel()
        val safePos = positionMs.coerceIn(0L, durationMs.coerceAtLeast(1L))

        val supportsLocalFramePreview = isSeekable &&
            durationMs > 0L &&
            !isVaultPlayback &&
            !mediaUri.isNullOrBlank() &&
            (mediaUri.startsWith("content://") || mediaUri.startsWith("file://"))

        if (!supportsLocalFramePreview) {
            lastSubmittedKey = null
            scrubGeneration.incrementAndGet()
            _state.update {
                it.copy(
                    isScrubbing = true,
                    scrubPositionMs = safePos,
                    previewBitmap = null,
                    isFrameLoading = false,
                    isTimeOnlyFallback = true,
                )
            }
            return
        }

        val uri = mediaUri
        val signature = mediaCacheSignature?.takeIf { it.isNotBlank() } ?: uri
        val bucketMs = ScrubQuantizer.quantizePositionMs(safePos, durationMs, videoWidth, videoHeight)
        val key = ScrubQuantizer.cacheKey(signature, bucketMs)

        // 1. Instant 0ms L1 memory cache hit
        val memBitmap = cache.getFromMemory(key)
        if (memBitmap != null) {
            lastSubmittedKey = key
            _state.update { current ->
                current.copy(
                    isScrubbing = true,
                    scrubPositionMs = safePos,
                    previewBitmap = memBitmap,
                    isFrameLoading = false,
                    isTimeOnlyFallback = false,
                    cachedHitCount = current.cachedHitCount + 1,
                )
            }
            return
        }

        // 2. Keep previous preview bitmap visible while conflated async extraction resolves
        _state.update { current ->
            current.copy(
                isScrubbing = true,
                scrubPositionMs = safePos,
                isFrameLoading = current.previewBitmap == null,
                isTimeOnlyFallback = false,
            )
        }

        // Skip redundant enqueues within the exact same quantized bucket
        if (lastSubmittedKey == key) return
        lastSubmittedKey = key

        requestChannel.trySend(
            ScrubExtractionRequest(
                mediaUri = uri,
                mediaSignature = signature,
                rawPositionMs = safePos,
                bucketMs = bucketMs,
                durationMs = durationMs,
                isVault = isVaultPlayback,
                isSeekable = isSeekable,
            ),
        )
    }

    /**
     * Ends active scrubbing (on thumb release or drag cancellation).
     * Schedules closing active decoder handles after a brief idle window so immediate follow-up
     * scrubs reuse warm instances without holding codecs permanently.
     */
    fun endScrubbing() {
        lastSubmittedKey = null
        scrubGeneration.incrementAndGet()
        _state.update {
            it.copy(
                isScrubbing = false,
                isFrameLoading = false,
            )
        }
        idleCloseJob?.cancel()
        idleCloseJob = applicationScope.launch(extractorDispatcher) {
            delay(IDLE_RELEASE_DELAY_MS)
            if (!_state.value.isScrubbing) {
                releaseExtractorsOnThread()
            }
        }
    }

    /**
     * Immediately releases active extractors and clears transient state when exiting PlayerScreen.
     */
    fun releaseForPlayerExit() {
        lastSubmittedKey = null
        scrubGeneration.incrementAndGet()
        idleCloseJob?.cancel()
        _state.value = ScrubPreviewUiState()
        applicationScope.launch(extractorDispatcher) {
            releaseExtractorsOnThread()
        }
    }

    private suspend fun processRequestOnExtractorThread(req: ScrubExtractionRequest) {
        if (!_state.value.isScrubbing) return
        val generationAtStart = scrubGeneration.get()
        val key = ScrubQuantizer.cacheKey(req.mediaSignature, req.bucketMs)

        // 1. Re-check L1 then L2 disk cache off the main thread
        val diskHit = cache.getFromMemory(key) ?: if (!req.isVault) cache.getFromDisk(key) else null
        if (diskHit != null) {
            if (_state.value.isScrubbing && scrubGeneration.get() == generationAtStart) {
                _state.update { current ->
                    current.copy(
                        previewBitmap = diskHit,
                        isFrameLoading = false,
                        isTimeOnlyFallback = false,
                        cachedHitCount = current.cachedHitCount + 1,
                    )
                }
            }
            return
        }

        val extracted = extractDownscaledFrameOnThread(req.mediaUri, req.bucketMs)
        if (!applicationScope.isActive) return

        if (extracted != null) {
            cache.put(key, extracted, allowDisk = !req.isVault)
            if (_state.value.isScrubbing && scrubGeneration.get() == generationAtStart) {
                _state.update { current ->
                    current.copy(
                        previewBitmap = extracted,
                        isFrameLoading = false,
                        isTimeOnlyFallback = false,
                        decodedFrameCount = current.decodedFrameCount + 1,
                    )
                }
            }
        } else if (_state.value.isScrubbing && scrubGeneration.get() == generationAtStart) {
            _state.update { current ->
                current.copy(
                    isFrameLoading = false,
                    isTimeOnlyFallback = current.previewBitmap == null,
                )
            }
        }
    }

    private suspend fun extractDownscaledFrameOnThread(
        mediaUri: String,
        positionMs: Long,
    ): Bitmap? {
        // Primary path: Media3 1.11.1 FrameExtractor (CLOSEST_SYNC, SDR, single-threaded)
        if (frameExtractorDisabledForUri != mediaUri) {
            val media3Bitmap = tryExtractViaMedia3FrameExtractor(mediaUri, positionMs)
            if (media3Bitmap != null) {
                return downscaleForPreview(media3Bitmap)
            }
            // Fall back cleanly for this URI if Media3 FrameExtractor couldn't allocate GL/codec
            frameExtractorDisabledForUri = mediaUri
            closeFrameExtractorOnly()
        }

        // Fallback path: Android MediaMetadataRetriever scaled sync-frame decode
        return tryExtractViaRetriever(mediaUri, positionMs)
    }

    private suspend fun tryExtractViaMedia3FrameExtractor(
        mediaUri: String,
        positionMs: Long,
    ): Bitmap? = try {
        if (activeExtractorUri != mediaUri || frameExtractor == null) {
            closeFrameExtractorOnly()
            val item = MediaItem.fromUri(Uri.parse(mediaUri))
            val builder = FrameExtractor.Builder(appContext, item)
                .setSeekParameters(SeekParameters.CLOSEST_SYNC)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                builder.setExtractHdrFrames(false)
            }
            frameExtractor = builder.build()
            activeExtractorUri = mediaUri
        }
        val extractor = frameExtractor ?: return null
        val frame = withTimeoutOrNull(FRAME_DECODE_TIMEOUT_MS) {
            extractor.getFrame(positionMs).await()
        }
        frame?.bitmap
    } catch (ce: CancellationException) {
        throw ce
    } catch (err: Throwable) {
        Log.d(TAG, "FrameExtractor fallback to MediaMetadataRetriever: ${err.message}")
        null
    }

    private fun tryExtractViaRetriever(
        mediaUri: String,
        positionMs: Long,
    ): Bitmap? = runCatching {
        if (activeRetrieverUri != mediaUri || retriever == null) {
            closeRetrieverOnly()
            val mmr = MediaMetadataRetriever()
            mmr.setDataSource(appContext, Uri.parse(mediaUri))
            retriever = mmr
            activeRetrieverUri = mediaUri
        }
        val mmr = retriever ?: return@runCatching null
        val timeUs = (positionMs * 1_000L).coerceAtLeast(0L)
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            mmr.getScaledFrameAtTime(
                timeUs,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                ScrubQuantizer.PREVIEW_MAX_WIDTH_PX,
                ScrubQuantizer.PREVIEW_MAX_HEIGHT_PX,
            )
        } else {
            mmr.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        }
        raw?.let { downscaleForPreview(it) }
    }.onFailure { err ->
        Log.d(TAG, "Retriever frame extraction skipped: ${err.message}")
    }.getOrNull()

    private fun downscaleForPreview(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= 0 || h <= 0) return source
        val scale = minOf(
            ScrubQuantizer.PREVIEW_MAX_WIDTH_PX.toFloat() / w.toFloat(),
            ScrubQuantizer.PREVIEW_MAX_HEIGHT_PX.toFloat() / h.toFloat(),
            1f,
        )
        val targetW = (w * scale).roundToInt().coerceAtLeast(1)
        val targetH = (h * scale).roundToInt().coerceAtLeast(1)
        val resized = if (scale < 0.98f) {
            Bitmap.createScaledBitmap(source, targetW, targetH, true).also {
                if (it !== source) source.recycle()
            }
        } else {
            source
        }
        // Convert to RGB_565 to cut L1 memory footprint in half when no alpha is needed
        return if (resized.config != Bitmap.Config.RGB_565) {
            val compact = resized.copy(Bitmap.Config.RGB_565, false)
            if (compact != null) {
                resized.recycle()
                compact
            } else {
                resized
            }
        } else {
            resized
        }
    }

    private fun releaseExtractorsOnThread() {
        closeFrameExtractorOnly()
        closeRetrieverOnly()
        frameExtractorDisabledForUri = null
    }

    private fun closeFrameExtractorOnly() {
        runCatching { frameExtractor?.close() }
        frameExtractor = null
        activeExtractorUri = null
    }

    private fun closeRetrieverOnly() {
        runCatching { retriever?.release() }
        retriever = null
        activeRetrieverUri = null
    }

    companion object {
        private const val TAG = "VidGlassScrub"
        private const val FRAME_DECODE_TIMEOUT_MS = 1_500L
        private const val IDLE_RELEASE_DELAY_MS = 2_500L
    }
}
