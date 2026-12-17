package com.vidglass.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppFoundationModelsTest {

    @Test
    fun permissionState_hasAnyVideoAccess_reflectsFullAndPartialOnly() {
        assertTrue(PermissionState.FullAccess.hasAnyVideoAccess)
        assertTrue(PermissionState.PartialAccess.hasAnyVideoAccess)
        assertFalse(PermissionState.Unknown.hasAnyVideoAccess)
        assertFalse(PermissionState.Denied(isPermanentlyDenied = false).hasAnyVideoAccess)
        assertFalse(PermissionState.Denied(isPermanentlyDenied = true).hasAnyVideoAccess)
    }

    @Test
    fun audioGainLimits_clampPercent_respectsBoostPolicyAndBounds() {
        assertEquals(0, AudioGainLimits.clampPercent(-25, allowBoostAboveNormal = true))
        assertEquals(100, AudioGainLimits.clampPercent(100, allowBoostAboveNormal = true))
        assertEquals(400, AudioGainLimits.clampPercent(400, allowBoostAboveNormal = true))
        assertEquals(400, AudioGainLimits.clampPercent(550, allowBoostAboveNormal = true))

        assertEquals(100, AudioGainLimits.clampPercent(250, allowBoostAboveNormal = false))
        assertEquals(75, AudioGainLimits.clampPercent(75, allowBoostAboveNormal = false))
    }

    @Test
    fun audioGainLimits_toLinearGain_mapsPercentAccurately() {
        assertEquals(0.0f, AudioGainLimits.toLinearGain(0), 0.0001f)
        assertEquals(0.5f, AudioGainLimits.toLinearGain(50), 0.0001f)
        assertEquals(1.0f, AudioGainLimits.toLinearGain(100), 0.0001f)
        assertEquals(2.0f, AudioGainLimits.toLinearGain(200), 0.0001f)
        assertEquals(4.0f, AudioGainLimits.toLinearGain(400), 0.0001f)
        assertEquals(4.0f, AudioGainLimits.toLinearGain(999), 0.0001f)
        assertEquals(0.0f, AudioGainLimits.toLinearGain(-10), 0.0001f)
    }
}
