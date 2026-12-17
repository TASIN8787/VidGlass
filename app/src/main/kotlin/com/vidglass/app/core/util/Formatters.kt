package com.vidglass.app.core.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatters {
    fun formatDuration(durationMs: Long): String {
        val totalSeconds = (durationMs.coerceAtLeast(0L) / 1000L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            safe >= gb -> String.format(Locale.US, "%.1f GB", safe / gb)
            safe >= mb -> String.format(Locale.US, "%.0f MB", safe / mb)
            safe >= kb -> String.format(Locale.US, "%.0f KB", safe / kb)
            else -> "$safe B"
        }
    }

    fun resolutionBadge(width: Int, height: Int): String {
        val maxSide = maxOf(width, height)
        val minSide = minOf(width, height)
        return when {
            maxSide >= 3840 || minSide >= 2160 -> "4K"
            maxSide >= 2560 || minSide >= 1440 -> "1440p"
            maxSide >= 1920 || minSide >= 1080 -> "1080p"
            maxSide >= 1280 || minSide >= 720 -> "720p"
            minSide > 0 -> "${minSide}p"
            else -> "VIDEO"
        }
    }

    fun formatResolutionFull(width: Int, height: Int): String {
        if (width <= 0 || height <= 0) return "Unknown"
        return "$width \u00D7 $height (${resolutionBadge(width, height)})"
    }

    fun formatModifiedDate(epochSec: Long): String {
        if (epochSec <= 0L) return "Unknown"
        val formatter = SimpleDateFormat("MMM d, yyyy \u2022 HH:mm", Locale.getDefault())
        return formatter.format(Date(epochSec * 1000L))
    }
}
