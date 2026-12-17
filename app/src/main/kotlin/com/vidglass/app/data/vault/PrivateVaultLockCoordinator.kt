package com.vidglass.app.data.vault

import com.vidglass.app.domain.model.VaultLockPolicy

/**
 * Pure deterministic policy controller for Private Vault background auto-locking and failed PIN
 * attempt throttling. Kept framework-free so every policy edge case is unit-tested cleanly.
 */
class PrivateVaultLockCoordinator(
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private var backgroundedAtEpochMs: Long? = null
    private var failedAttempts: Int = 0
    private var lockoutUntilEpochMs: Long = 0L

    fun onAppBackgrounded(isUnlocked: Boolean, policy: VaultLockPolicy): Boolean {
        if (!isUnlocked) {
            backgroundedAtEpochMs = null
            return false
        }
        return if (policy == VaultLockPolicy.Immediate) {
            backgroundedAtEpochMs = null
            true // Caller should lock immediately
        } else {
            backgroundedAtEpochMs = clockMs()
            false
        }
    }

    fun shouldLockOnForeground(isUnlocked: Boolean, policy: VaultLockPolicy): Boolean {
        if (!isUnlocked) {
            backgroundedAtEpochMs = null
            return false
        }
        val bgAt = backgroundedAtEpochMs ?: return false
        backgroundedAtEpochMs = null
        if (policy == VaultLockPolicy.Immediate) return true
        val elapsed = (clockMs() - bgAt).coerceAtLeast(0L)
        return elapsed >= policy.timeoutMs
    }

    fun clearBackgroundMarker() {
        backgroundedAtEpochMs = null
    }

    fun isLockedOut(): Boolean = clockMs() < lockoutUntilEpochMs

    fun lockoutRemainingSeconds(): Int {
        val remainingMs = (lockoutUntilEpochMs - clockMs()).coerceAtLeast(0L)
        return ((remainingMs + 999L) / 1000L).toInt()
    }

    fun currentFailedAttempts(): Int = failedAttempts

    fun recordFailedPinAttempt(): Int {
        failedAttempts++
        if (failedAttempts >= MAX_ATTEMPTS_BEFORE_LOCKOUT) {
            val multiplier = (failedAttempts - MAX_ATTEMPTS_BEFORE_LOCKOUT + 1).coerceAtMost(4)
            lockoutUntilEpochMs = clockMs() + (BASE_LOCKOUT_MS * multiplier)
        }
        return failedAttempts
    }

    fun recordUnlockSuccess() {
        failedAttempts = 0
        lockoutUntilEpochMs = 0L
        backgroundedAtEpochMs = null
    }

    companion object {
        const val MAX_ATTEMPTS_BEFORE_LOCKOUT = 5
        const val BASE_LOCKOUT_MS = 30_000L
    }
}
