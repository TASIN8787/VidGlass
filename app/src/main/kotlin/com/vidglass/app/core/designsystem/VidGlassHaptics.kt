package com.vidglass.app.core.designsystem

import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView

/**
 * Global opt-out toggle backed by SettingsDataStore (`Haptic Feedback` in Settings).
 * Defaults to true and automatically respects Android's system Touch Feedback setting via
 * [View.performHapticFeedback].
 */
val LocalVidGlassHapticsEnabled = staticCompositionLocalOf { true }

/**
 * Nuanced, SDK-aware Android haptic feedback language for VidGlass.
 *
 * Uses native [View.performHapticFeedback] (zero extra permissions required) with fine-grained
 * modern constants on Android 11+ / 14+ and crisp fallbacks down to API 26, plus rate-limiting
 * on continuous ticks so fast dial/slider/scrub sweeps feel mechanical and never muddy.
 */
@Stable
class VidGlassHapticController(
    private val view: View,
    private val enabled: Boolean,
) {
    private var lastTickElapsedMs: Long = 0L

    /** Light crisp click for buttons, cards, chips, and navigation controls. */
    fun tap() {
        if (!enabled) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            HapticFeedbackConstants.KEYBOARD_TAP
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        view.performHapticFeedback(constant)
    }

    /** Ultra-fine mechanical watch-crown tick for incremental sweeps (rate-limited). */
    fun tick(minIntervalMs: Long = DEFAULT_TICK_INTERVAL_MS) {
        if (!enabled) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastTickElapsedMs < minIntervalMs) return
        lastTickElapsedMs = now
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        view.performHapticFeedback(constant)
    }

    /** Distinct mechanical notch when crossing key milestones (e.g., 100% Normal, 0 dB flat, 1.0x). */
    fun detent() {
        if (!enabled) return
        lastTickElapsedMs = SystemClock.elapsedRealtime()
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_TICK
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        view.performHapticFeedback(constant)
    }

    /** Directional tactile click for switches and binary toggles. */
    fun toggle(checked: Boolean) {
        if (!enabled) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (checked) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF
        } else {
            if (checked) HapticFeedbackConstants.CONTEXT_CLICK else HapticFeedbackConstants.CLOCK_TICK
        }
        view.performHapticFeedback(constant)
    }

    /** Solid affirmative pulse for Play/Pause, seek commit, fullscreen, or primary confirmations. */
    fun confirm() {
        if (!enabled) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        view.performHapticFeedback(constant)
    }

    /** Crisp negative double-pulse for invalid links, locked taps, wrong PIN, or errors. */
    fun reject() {
        if (!enabled) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(constant)
    }

    /** Subtle bookend feedback when beginning a drag/scrub/dial gesture. */
    fun gestureStart() {
        if (!enabled) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.GESTURE_START
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        view.performHapticFeedback(constant)
    }

    /** Subtle bookend feedback when releasing a drag/scrub/dial gesture. */
    fun gestureEnd() {
        if (!enabled) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.GESTURE_END
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        view.performHapticFeedback(constant)
    }

    /** Crisp feedback for double-tap +-10s skip gestures. */
    fun doubleSkip() {
        if (!enabled) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_TICK
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        view.performHapticFeedback(constant)
    }

    /** Tactile feedback for long-press multi-select activation. */
    fun longPress() {
        if (!enabled) return
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    companion object {
        private const val DEFAULT_TICK_INTERVAL_MS = 28L
    }
}

@Composable
fun rememberVidGlassHaptics(): VidGlassHapticController {
    val view = LocalView.current
    val enabled = LocalVidGlassHapticsEnabled.current
    return remember(view, enabled) {
        VidGlassHapticController(view = view, enabled = enabled)
    }
}
