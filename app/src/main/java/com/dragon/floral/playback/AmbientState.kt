package com.dragon.floral.playback

import android.content.Context
import android.net.Uri
import android.os.Bundle

/**
 * Tracks whether the always-on display is active. The AOD runs in its own
 * process (:aod), so the flag is shared through [com.dragon.floral.AodStateProvider]
 * instead of a static field.
 */
object AmbientState {
    const val AOD_CHANNEL_ID = "floral_aod"
    const val AOD_NOTIFICATION_ID = 4109

    @Volatile
    private var fallbackActive = false

    private fun uri(context: Context): Uri =
        Uri.parse("content://${context.packageName}.aodstate")

    fun isActive(context: Context): Boolean {
        val shared = runCatching {
            context.contentResolver.call(uri(context), "isActive", null, null)?.getBoolean("value")
        }.getOrNull()
        return shared ?: fallbackActive
    }

    fun setActive(context: Context, active: Boolean) {
        fallbackActive = active
        runCatching {
            val extras = Bundle().apply { putBoolean("value", active) }
            context.contentResolver.call(uri(context), "setActive", null, extras)
        }
    }
}
