package com.dragon.floral.playback

/** Tracks whether the always-on display activity is currently on screen. */
object AmbientState {
    const val AOD_CHANNEL_ID = "floral_aod"
    const val AOD_NOTIFICATION_ID = 4109

    @Volatile
    var active: Boolean = false
}
