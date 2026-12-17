package com.vidglass.app.playback

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.util.Rational

/**
 * Android Picture-in-Picture helper ensuring safe aspect-ratio clamping, capability probing,
 * API 31+ seamless auto-enter configuration, and graceful failure handling.
 */
object PictureInPictureHelper {

    /** Android enforces aspect ratios strictly between 1:2.39 and 2.39:1. */
    private const val MIN_ASPECT = 0.45f
    private const val MAX_ASPECT = 2.35f

    fun isSupported(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    fun computeClampedAspectRatio(videoWidth: Int, videoHeight: Int): Rational {
        if (videoWidth <= 0 || videoHeight <= 0) return Rational(16, 9)
        val raw = videoWidth.toFloat() / videoHeight.toFloat()
        return when {
            raw < MIN_ASPECT -> Rational(9, 20)
            raw > MAX_ASPECT -> Rational(235, 100)
            else -> Rational(videoWidth, videoHeight)
        }
    }

    fun buildParams(
        videoWidth: Int,
        videoHeight: Int,
        autoEnterEnabled: Boolean,
        sourceRectHint: Rect? = null,
    ): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(computeClampedAspectRatio(videoWidth, videoHeight))
        if (sourceRectHint != null && !sourceRectHint.isEmpty) {
            builder.setSourceRectHint(sourceRectHint)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnterEnabled)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    fun updateAutoEnter(
        activity: Activity?,
        autoEnterEnabled: Boolean,
        videoWidth: Int,
        videoHeight: Int,
        sourceRectHint: Rect? = null,
    ) {
        if (activity == null || !isSupported(activity)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                activity.setPictureInPictureParams(
                    buildParams(
                        videoWidth = videoWidth,
                        videoHeight = videoHeight,
                        autoEnterEnabled = autoEnterEnabled,
                        sourceRectHint = sourceRectHint,
                    ),
                )
            }
        }
    }

    fun enterPipMode(
        activity: Activity?,
        videoWidth: Int,
        videoHeight: Int,
        sourceRectHint: Rect? = null,
    ): Boolean {
        if (activity == null || !isSupported(activity) || activity.isFinishing) return false
        return runCatching {
            activity.enterPictureInPictureMode(
                buildParams(
                    videoWidth = videoWidth,
                    videoHeight = videoHeight,
                    autoEnterEnabled = true,
                    sourceRectHint = sourceRectHint,
                ),
            )
        }.getOrDefault(false)
    }
}
