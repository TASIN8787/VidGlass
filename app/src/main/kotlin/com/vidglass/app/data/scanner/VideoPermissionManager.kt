package com.vidglass.app.data.scanner

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.vidglass.app.domain.model.PermissionState

/**
 * Evaluates and builds Android video-library permission requests strictly compliant with
 * Scoped Storage across API 26–36+:
 * - API 34+: READ_MEDIA_VIDEO + READ_MEDIA_VISUAL_USER_SELECTED (single operation, videos only)
 * - API 33:  READ_MEDIA_VIDEO
 * - API 26–32: READ_EXTERNAL_STORAGE (declared with maxSdkVersion="32")
 * Never requests READ_MEDIA_IMAGES or MANAGE_EXTERNAL_STORAGE.
 */
@SuppressLint("InlinedApi")
object VideoPermissionManager {

    fun requiredPermissionsForSdk(sdkInt: Int = Build.VERSION.SDK_INT): Array<String> =
        when {
            sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            )
            sdkInt >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
            )
            else -> arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
            )
        }

    fun primaryPermissionForSdk(sdkInt: Int = Build.VERSION.SDK_INT): String =
        if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    fun checkCurrentState(
        context: Context,
        activity: Activity? = null,
        hasRequestedBefore: Boolean = false,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): PermissionState {
        val hasReadMediaVideo = if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_VIDEO,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            false
        }

        val hasVisualUserSelected = if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            false
        }

        val hasLegacyReadExternal = if (sdkInt < Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            false
        }

        val shouldShowRationale = if (activity != null) {
            ActivityCompat.shouldShowRequestPermissionRationale(
                activity,
                primaryPermissionForSdk(sdkInt),
            )
        } else {
            false
        }

        return evaluatePermissionState(
            sdkInt = sdkInt,
            hasReadMediaVideo = hasReadMediaVideo,
            hasVisualUserSelected = hasVisualUserSelected,
            hasLegacyReadExternal = hasLegacyReadExternal,
            hasRequestedBefore = hasRequestedBefore,
            shouldShowRationale = shouldShowRationale,
        )
    }

    /**
     * Pure deterministic evaluator for JVM unit testing across all Android API tiers.
     */
    fun evaluatePermissionState(
        sdkInt: Int,
        hasReadMediaVideo: Boolean,
        hasVisualUserSelected: Boolean,
        hasLegacyReadExternal: Boolean,
        hasRequestedBefore: Boolean,
        shouldShowRationale: Boolean,
    ): PermissionState =
        when {
            sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> when {
                hasReadMediaVideo -> PermissionState.FullAccess
                hasVisualUserSelected -> PermissionState.PartialAccess
                else -> PermissionState.Denied(
                    isPermanentlyDenied = hasRequestedBefore && !shouldShowRationale,
                )
            }
            sdkInt >= Build.VERSION_CODES.TIRAMISU -> when {
                hasReadMediaVideo -> PermissionState.FullAccess
                else -> PermissionState.Denied(
                    isPermanentlyDenied = hasRequestedBefore && !shouldShowRationale,
                )
            }
            else -> when {
                hasLegacyReadExternal -> PermissionState.FullAccess
                else -> PermissionState.Denied(
                    isPermanentlyDenied = hasRequestedBefore && !shouldShowRationale,
                )
            }
        }
}
