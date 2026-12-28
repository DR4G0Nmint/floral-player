package com.dragon.floral.playback

/** Tracks whether the app UI is visible and asks the service to update its notification. */
object ForegroundState {
    @Volatile
    var isForeground: Boolean = false
        private set

    @Volatile
    var listener: (() -> Unit)? = null

    fun update(foreground: Boolean) {
        if (isForeground == foreground) return
        isForeground = foreground
        listener?.invoke()
    }
}
