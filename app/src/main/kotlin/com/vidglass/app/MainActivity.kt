package com.vidglass.app

import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import com.vidglass.app.core.designsystem.VidGlassTheme
import com.vidglass.app.core.navigation.VidGlassNavHost
import com.vidglass.app.playback.PictureInPictureHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class MainActivity : FragmentActivity() {

    private val _isInPipMode = MutableStateFlow(false)
    val isInPipMode: StateFlow<Boolean> = _isInPipMode.asStateFlow()

    @Volatile
    var autoEnterPipOnUserLeave: Boolean = false

    @Volatile
    var pipAspectWidth: Int = 16

    @Volatile
    var pipAspectHeight: Int = 9

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        _isInPipMode.value = isInPictureInPictureMode
        val appContainer = (application as VidGlassApplication).appContainer
        setContent {
            VidGlassTheme {
                VidGlassNavHost(appContainer = appContainer)
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        _isInPipMode.value = isInPictureInPictureMode
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // On API 26-30, enter PiP explicitly on Home press; API 31+ uses PictureInPictureParams.setAutoEnterEnabled.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && autoEnterPipOnUserLeave) {
            PictureInPictureHelper.enterPipMode(
                activity = this,
                videoWidth = pipAspectWidth,
                videoHeight = pipAspectHeight,
            )
        }
    }
}
