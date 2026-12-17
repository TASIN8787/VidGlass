package com.vidglass.app.playback.scrub

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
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
 * Crash-resilient, low-memory video-frame scrub preview engine.
 *
 * Architecture & stability guarantees:
 * - Never executes decoding or disk I/O on the Main thread.
 * - Uses Android's hardware-downscaled [MediaMetadataRetriever.getScaledFrameAtTime]
 *   (`OPTION_CLOSEST_SYNC`, <= 240px, ~64 KB RGB_565) on a single dedicated [HandlerThread].
 *   This avoids spawning a competing secondary 4K OpenGL/MediaCodec pipeline alongside ExoPlayer
 *   (preventing concurrent 4K hardware codec exhaustion and 33 MB full-frame OOM crashes on devices).
 * - Coalesces rapid drag events via [Channel.CONFLATED] + decode pacing (`MIN_DECODE_INTERVAL_MS`)
 *   and adaptive bucket quantization so continuous scrubbing stays smooth and cool.
 * - Full [Throwable] & [OutOfMemoryError] containment with a per-URI circuit breaker: if a corrupt
 *   or unsupported container fails 3 consecutive decodes (or OOMs), scrubbing degrades cleanly to
 *   time-only preview without endless loading spinners or crashes.
 * - Private Vault videos NEVER write decrypted frames to disk and use time-only preview.
 */
class ScrubPreviewEngine(
    context: Context,
    val cache: ScrubPreviewCache,
    private val applicationScope: CoroutineScope,
) {
    private val appContext = context.applicationContext

    private val extractorThread = HandlerThread("VidGlassScrubExtractor").apply { start() }
    private val extractorDispatcher = Handler(extractorThread.looper)
        .asCoroutineDispatcher("VidGlassScrubDispatcher")

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.w(TAG, "Recovered from scrub extractor error: ${throwable.javaClass.simpleName}: ${throwable.message}")
    }

    private val _state = MutableStateFlow(ScrubPreviewUiState())
    val state: StateFlow<ScrubPreviewUiState> = _state.asStateFlow()

    /**
     * Conflated single-slot channel keeps only the latest drag target while the current sync-frame
     * finishes decoding — prevents decode queue backlog and never starves frame updates mid-drag.
     */
    private val requestChannel = Channel<ScrubExtractionRequest>(Channel.CONFLATED)
    private val scrubGeneration = AtomicLong(0L)

    @Volatile
    private var lastSubmittedKey: String? = null

    @Volatile
    private var disabledPreviewUri: String? = null

    private var activeRetrieverUri: String? = null
    private var retriever: MediaMetadataRetriever? = null
    private var consecutiveFailuresForUri: Int = 0
    private var lastDecodeCompletedElapsedMs: Long = 0L
    private var idleCloseJob: Job? = null

    init {
        applicationScope.launch(extractorDispatcher + exceptionHandler) {
            for (req in requestChannel) {
                if (!isActive) break
                try {
                    processRequestOnExtractorThread(req)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (oom: OutOfMemoryError) {
                    Log.w(TAG, "OOM during scrub preview; clearing L1 cache & falling back to time-only", oom)
                    runCatching { cache.clearMemory() }
                    disabledPreviewUri = req.mediaUri
                    closeRetrieverOnly()
                    fallbackToTimeOnlyIfCurrent(req.mediaUri)
                } catch (t: Throwable) {
                    Log.w(TAG, "Scrub preview decode error contained: ${t.javaClass.simpleName}: ${t.message}")
                    handleDecodeFailureOnThread(req.mediaUri)
                }
            }
        }
    }

    /**
     * Called while the user drags the player seek bar.
     * Immediately updates [ScrubPreviewUiState.scrubPositionMs] and checks L1 RAM cache synchronously
     * for 0ms hits; schedules coalesced async decoding only on bucket cache miss.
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
            mediaUri != disabledPreviewUri &&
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
        if (memBitmap != null && !memBitmap.isRecycled) {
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

        // 2. Keep previous valid preview bitmap visible while conflated async extraction resolves
        _state.update { current ->
            val validPrev = current.previewBitmap?.takeUnless { it.isRecycled }
            current.copy(
                isScrubbing = true,
                scrubPositionMs = safePos,
                previewBitmap = validPrev,
                isFrameLoading = validPrev == null,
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
     * Releases retriever handles after a short idle window so follow-up scrubs stay snappy
     * without holding native file descriptors permanently.
     */
    fun endScrubbing() {
        lastSubmittedKey = null
        scrubGeneration.incrementAndGet()
        _state.update {
            it.copy(
                isScrubbing = false,
                previewBitmap = null,
                isFrameLoading = false,
            )
        }
        idleCloseJob?.cancel()
        idleCloseJob = applicationScope.launch(extractorDispatcher + exceptionHandler) {
            delay(IDLE_RELEASE_DELAY_MS)
            if (!_state.value.isScrubbing) {
                releaseExtractorsOnThread()
            }
        }
    }

    /**
     * Immediately releases active extractors and clears transient UI state when leaving PlayerScreen.
     */
    fun releaseForPlayerExit() {
        lastSubmittedKey = null
        disabledPreviewUri = null
        scrubGeneration.incrementAndGet()
        idleCloseJob?.cancel()
        _state.value = ScrubPreviewUiState()
        applicationScope.launch(extractorDispatcher + exceptionHandler) {
            releaseExtractorsOnThread()
        }
    }

    private suspend fun processRequestOnExtractorThread(req: ScrubExtractionRequest) {
        if (!_state.value.isScrubbing) return
        if (req.mediaUri == disabledPreviewUri) {
            fallbackToTimeOnlyIfCurrent(req.mediaUri)
            return
        }

        val generationAtStart = scrubGeneration.get()
        val key = ScrubQuantizer.cacheKey(req.mediaSignature, req.bucketMs)

        // 1. Check L1 then L2 disk cache off the main thread
        val cachedHit = cache.getFromMemory(key) ?: if (!req.isVault) cache.getFromDisk(key) else null
        if (cachedHit != null && !cachedHit.isRecycled) {
            consecutiveFailuresForUri = 0
            if (_state.value.isScrubbing && scrubGeneration.get() == generationAtStart) {
                _state.update { current ->
                    current.copy(
                        previewBitmap = cachedHit,
                        isFrameLoading = false,
                        isTimeOnlyFallback = false,
                        cachedHitCount = current.cachedHitCount + 1,
                    )
                }
            }
            return
        }

        // 2. Pace consecutive native decodes to prevent saturating I/O and 4K decoders during fast drags
        val elapsedSinceLast = SystemClock.elapsedRealtime() - lastDecodeCompletedElapsedMs
        if (elapsedSinceLast in 0 until MIN_DECODE_INTERVAL_MS) {
            delay(MIN_DECODE_INTERVAL_MS - elapsedSinceLast)
            if (!_state.value.isScrubbing || scrubGeneration.get() != generationAtStart) return
        }

        val extracted = tryExtractViaRetriever(req.mediaUri, req.bucketMs)
        lastDecodeCompletedElapsedMs = SystemClock.elapsedRealtime()
        if (!applicationScope.isActive) return

        if (extracted != null && !extracted.isRecycled) {
            consecutiveFailuresForUri = 0
            runCatching { cache.put(key, extracted, allowDisk = !req.isVault) }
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
        } else {
            handleDecodeFailureOnThread(req.mediaUri, generationAtStart)
        }
    }

    private fun handleDecodeFailureOnThread(mediaUri: String, generationAtStart: Long? = null) {
        consecutiveFailuresForUri += 1
        if (consecutiveFailuresForUri >= MAX_CONSECUTIVE_FAILURES) {
            Log.w(TAG, "Scrub preview circuit breaker tripped after $consecutiveFailuresForUri failures; using time-only preview.")
            disabledPreviewUri = mediaUri
            closeRetrieverOnly()
            fallbackToTimeOnlyIfCurrent(mediaUri, generationAtStart)
        } else if (
            _state.value.isScrubbing &&
            (generationAtStart == null || scrubGeneration.get() == generationAtStart)
        ) {
            _state.update { current ->
                val validPrev = current.previewBitmap?.takeUnless { it.isRecycled }
                current.copy(
                    previewBitmap = validPrev,
                    isFrameLoading = false,
                    isTimeOnlyFallback = validPrev == null,
                )
            }
        }
    }

    private fun fallbackToTimeOnlyIfCurrent(
        @Suppress("UNUSED_PARAMETER") mediaUri: String,
        generationAtStart: Long? = null,
    ) {
        if (
            _state.value.isScrubbing &&
            (generationAtStart == null || scrubGeneration.get() == generationAtStart)
        ) {
            _state.update { current ->
                current.copy(
                    previewBitmap = null,
                    isFrameLoading = false,
                    isTimeOnlyFallback = true,
                )
            }
        }
    }

    private fun tryExtractViaRetriever(
        mediaUri: String,
        positionMs: Long,
    ): Bitmap? {
        if (activeRetrieverUri != mediaUri || retriever == null) {
            closeRetrieverOnly()
            consecutiveFailuresForUri = 0
            val mmr = MediaMetadataRetriever()
            val opened = runCatching {
                val parsed = Uri.parse(mediaUri)
                if (parsed.scheme == "content") {
                    appContext.contentResolver.openFileDescriptor(parsed, "r")?.use { pfd ->
                        mmr.setDataSource(pfd.fileDescriptor)
                        true
                    } ?: false
                } else {
                    false
                }
            }.getOrDefault(false)

            if (!opened) {
                runCatching {
                    mmr.setDataSource(appContext, Uri.parse(mediaUri))
                }.onFailure { err ->
                    runCatching { mmr.release() }
                    Log.d(TAG, "Retriever setDataSource failed: ${err.message}")
                    return null
                }
            }
            retriever = mmr
            activeRetrieverUri = mediaUri
        }

        val mmr = retriever ?: return null
        val timeUs = (positionMs * 1_000L).coerceAtLeast(0L)
        val raw = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                mmr.getScaledFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    ScrubQuantizer.PREVIEW_MAX_WIDTH_PX,
                    ScrubQuantizer.PREVIEW_MAX_HEIGHT_PX,
                )
            } else {
                mmr.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
        } catch (oom: OutOfMemoryError) {
            throw oom
        } catch (err: Throwable) {
            Log.d(TAG, "Retriever frame decode failed at ${positionMs}ms: ${err.message}")
            // Reset potentially wedged retriever instance so next attempt can recover cleanly
            closeRetrieverOnly()
            null
        } ?: return null

        return compactForPreviewSafe(raw)
    }

    /**
     * Converts a strictly local decoded bitmap into a compact <= 240px RGB_565 thumbnail (~64 KB)
     * before it is ever exposed to the cache or Compose UI.
     */
    private fun compactForPreviewSafe(source: Bitmap): Bitmap? {
        if (source.isRecycled) return null
        val w = source.width
        val h = source.height
        if (w <= 0 || h <= 0) return null

        return try {
            val scale = minOf(
                ScrubQuantizer.PREVIEW_MAX_WIDTH_PX.toFloat() / w.toFloat(),
                ScrubQuantizer.PREVIEW_MAX_HEIGHT_PX.toFloat() / h.toFloat(),
                1f,
            )
            val targetW = (w * scale).roundToInt().coerceAtLeast(1)
            val targetH = (h * scale).roundToInt().coerceAtLeast(1)

            val resized = if (scale < 0.98f) {
                val scaled = Bitmap.createScaledBitmap(source, targetW, targetH, true)
                if (scaled !== source && !source.isRecycled) {
                    source.recycle()
                }
                scaled
            } else {
                source
            }

            if (resized.config != Bitmap.Config.RGB_565) {
                val compact = resized.copy(Bitmap.Config.RGB_565, false)
                if (compact != null) {
                    if (compact !== resized && !resized.isRecycled) {
                        resized.recycle()
                    }
                    compact
                } else {
                    resized
                }
            } else {
                resized
            }
        } catch (oom: OutOfMemoryError) {
            throw oom
        } catch (err: Throwable) {
            Log.d(TAG, "Preview bitmap downscale failed: ${err.message}")
            null
        }
    }

    private fun releaseExtractorsOnThread() {
        closeRetrieverOnly()
        consecutiveFailuresForUri = 0
    }

    private fun closeRetrieverOnly() {
        runCatching { retriever?.release() }
        retriever = null
        activeRetrieverUri = null
    }

    companion object {
        private const val TAG = "VidGlassScrub"
        private const val MIN_DECODE_INTERVAL_MS = 75L
        private const val MAX_CONSECUTIVE_FAILURES = 3
        private const val IDLE_RELEASE_DELAY_MS = 2_500L
    }
}
