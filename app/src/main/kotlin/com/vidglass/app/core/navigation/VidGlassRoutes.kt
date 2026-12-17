package com.vidglass.app.core.navigation

import kotlinx.serialization.Serializable

sealed interface VidGlassRoute {
    @Serializable
    data object Welcome : VidGlassRoute

    @Serializable
    data object Home : VidGlassRoute

    @Serializable
    data object Folders : VidGlassRoute

    @Serializable
    data object Stream : VidGlassRoute

    @Serializable
    data object Settings : VidGlassRoute

    @Serializable
    data class Player(val mediaUri: String) : VidGlassRoute

    @Serializable
    data object VolumeAmplifier : VidGlassRoute

    @Serializable
    data object PlaybackTools : VidGlassRoute

    @Serializable
    data object PrivateVault : VidGlassRoute
}
