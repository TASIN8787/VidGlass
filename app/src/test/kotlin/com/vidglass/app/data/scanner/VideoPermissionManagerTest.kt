package com.vidglass.app.data.scanner

import android.Manifest
import android.os.Build
import com.vidglass.app.domain.model.PermissionState
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class VideoPermissionManagerTest {

    @Test
    fun requiredPermissionsForSdk_requestsMinimalVideoOnlyPermissions() {
        val api34Perms = VideoPermissionManager.requiredPermissionsForSdk(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        assertArrayEquals(
            arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            ),
            api34Perms,
        )
        assertFalse(api34Perms.contains(Manifest.permission.READ_MEDIA_IMAGES))
        assertFalse(api34Perms.contains(Manifest.permission.MANAGE_EXTERNAL_STORAGE))

        val api33Perms = VideoPermissionManager.requiredPermissionsForSdk(Build.VERSION_CODES.TIRAMISU)
        assertArrayEquals(arrayOf(Manifest.permission.READ_MEDIA_VIDEO), api33Perms)

        val api32Perms = VideoPermissionManager.requiredPermissionsForSdk(Build.VERSION_CODES.S_V2)
        assertArrayEquals(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), api32Perms)
    }

    @Test
    fun evaluatePermissionState_api34_handlesFullPartialDeniedAndPermanentDenial() {
        assertEquals(
            PermissionState.FullAccess,
            VideoPermissionManager.evaluatePermissionState(
                sdkInt = 34,
                hasReadMediaVideo = true,
                hasVisualUserSelected = true,
                hasLegacyReadExternal = false,
                hasRequestedBefore = true,
                shouldShowRationale = false,
            ),
        )

        assertEquals(
            PermissionState.PartialAccess,
            VideoPermissionManager.evaluatePermissionState(
                sdkInt = 34,
                hasReadMediaVideo = false,
                hasVisualUserSelected = true,
                hasLegacyReadExternal = false,
                hasRequestedBefore = true,
                shouldShowRationale = false,
            ),
        )

        assertEquals(
            PermissionState.Denied(isPermanentlyDenied = false),
            VideoPermissionManager.evaluatePermissionState(
                sdkInt = 34,
                hasReadMediaVideo = false,
                hasVisualUserSelected = false,
                hasLegacyReadExternal = false,
                hasRequestedBefore = false,
                shouldShowRationale = false,
            ),
        )

        assertEquals(
            PermissionState.Denied(isPermanentlyDenied = false),
            VideoPermissionManager.evaluatePermissionState(
                sdkInt = 34,
                hasReadMediaVideo = false,
                hasVisualUserSelected = false,
                hasLegacyReadExternal = false,
                hasRequestedBefore = true,
                shouldShowRationale = true,
            ),
        )

        assertEquals(
            PermissionState.Denied(isPermanentlyDenied = true),
            VideoPermissionManager.evaluatePermissionState(
                sdkInt = 34,
                hasReadMediaVideo = false,
                hasVisualUserSelected = false,
                hasLegacyReadExternal = false,
                hasRequestedBefore = true,
                shouldShowRationale = false,
            ),
        )
    }

    @Test
    fun evaluatePermissionState_api33AndLegacy_mapCorrectly() {
        assertEquals(
            PermissionState.FullAccess,
            VideoPermissionManager.evaluatePermissionState(
                sdkInt = 33,
                hasReadMediaVideo = true,
                hasVisualUserSelected = false,
                hasLegacyReadExternal = false,
                hasRequestedBefore = true,
                shouldShowRationale = false,
            ),
        )

        assertEquals(
            PermissionState.FullAccess,
            VideoPermissionManager.evaluatePermissionState(
                sdkInt = 29,
                hasReadMediaVideo = false,
                hasVisualUserSelected = false,
                hasLegacyReadExternal = true,
                hasRequestedBefore = true,
                shouldShowRationale = false,
            ),
        )

        assertEquals(
            PermissionState.Denied(isPermanentlyDenied = true),
            VideoPermissionManager.evaluatePermissionState(
                sdkInt = 29,
                hasReadMediaVideo = false,
                hasVisualUserSelected = false,
                hasLegacyReadExternal = false,
                hasRequestedBefore = true,
                shouldShowRationale = false,
            ),
        )
    }
}
