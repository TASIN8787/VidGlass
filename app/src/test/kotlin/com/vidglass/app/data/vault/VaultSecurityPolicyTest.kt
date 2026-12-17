package com.vidglass.app.data.vault

import com.vidglass.app.domain.model.VaultLockPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultSecurityPolicyTest {

    @Test
    fun pinHasher_createsUniqueSaltedDigestsAndVerifiesCorrectly() {
        assertFalse(VaultPinHasher.isValidPinFormat("123"))
        assertFalse(VaultPinHasher.isValidPinFormat("12ab"))
        assertTrue(VaultPinHasher.isValidPinFormat("2468"))
        assertTrue(VaultPinHasher.isValidPinFormat("12345678"))

        val first = VaultPinHasher.createDigest("2468")
        val second = VaultPinHasher.createDigest("2468")

        assertNotEquals("Each digest must use a unique random salt", first.saltBase64, second.saltBase64)
        assertNotEquals("Salted hashes must differ for identical PINs", first.hashBase64, second.hashBase64)

        assertTrue(VaultPinHasher.verify("2468", first.hashBase64, first.saltBase64))
        assertTrue(VaultPinHasher.verify("2468", second.hashBase64, second.saltBase64))
        assertFalse(VaultPinHasher.verify("9999", first.hashBase64, first.saltBase64))
        assertFalse(VaultPinHasher.verify("", first.hashBase64, first.saltBase64))
    }

    @Test
    fun lockCoordinator_immediatePolicyLocksOnBackground() {
        val coordinator = PrivateVaultLockCoordinator { 10_000L }

        assertFalse(coordinator.onAppBackgrounded(isUnlocked = false, policy = VaultLockPolicy.Immediate))
        assertTrue(coordinator.onAppBackgrounded(isUnlocked = true, policy = VaultLockPolicy.Immediate))
    }

    @Test
    fun lockCoordinator_timeoutPolicyLocksOnlyAfterElapsedTimeout() {
        var nowMs = 100_000L
        val coordinator = PrivateVaultLockCoordinator { nowMs }

        assertFalse(coordinator.onAppBackgrounded(isUnlocked = true, policy = VaultLockPolicy.OneMinute))

        // Return after 30s -> stays unlocked
        nowMs += 30_000L
        assertFalse(coordinator.shouldLockOnForeground(isUnlocked = true, policy = VaultLockPolicy.OneMinute))

        // Background again, return after 61s -> must lock
        assertFalse(coordinator.onAppBackgrounded(isUnlocked = true, policy = VaultLockPolicy.OneMinute))
        nowMs += 61_000L
        assertTrue(coordinator.shouldLockOnForeground(isUnlocked = true, policy = VaultLockPolicy.OneMinute))
    }

    @Test
    fun lockCoordinator_failedAttemptsTriggerCooldownAndResetOnSuccess() {
        var nowMs = 1_000L
        val coordinator = PrivateVaultLockCoordinator { nowMs }

        repeat(4) {
            coordinator.recordFailedPinAttempt()
            assertFalse("Should not lock out before 5 attempts", coordinator.isLockedOut())
        }

        coordinator.recordFailedPinAttempt()
        assertEquals(5, coordinator.currentFailedAttempts())
        assertTrue("5th failed attempt must enforce cooldown", coordinator.isLockedOut())
        assertEquals(30, coordinator.lockoutRemainingSeconds())

        nowMs += 31_000L
        assertFalse("Cooldown expires cleanly after 30s", coordinator.isLockedOut())

        coordinator.recordUnlockSuccess()
        assertEquals(0, coordinator.currentFailedAttempts())
        assertFalse(coordinator.isLockedOut())
    }
}
