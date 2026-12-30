package com.dragon.floral.playback

import android.content.Context
import android.provider.Settings

/**
 * Best-effort view of the system's own always-on display switches.
 * Android has no public API to disable the vendor AOD, so Floral reads the
 * doze settings and yields to the system AOD, the keyguard and system dreams
 * instead of fighting them.
 */
object AodNegotiator {

    data class SystemAod(
        val dozeEnabled: Boolean,
        val alwaysOn: Boolean,
    ) {
        val enabled: Boolean get() = dozeEnabled || alwaysOn
    }

    fun systemAod(context: Context): SystemAod {
        val resolver = context.contentResolver
        val doze = runCatching {
            Settings.Secure.getInt(resolver, "doze_enabled", 0)
        }.getOrDefault(0) == 1
        val alwaysOn = runCatching {
            Settings.Secure.getInt(resolver, "doze_always_on", 0)
        }.getOrDefault(0) == 1
        return SystemAod(dozeEnabled = doze, alwaysOn = alwaysOn)
    }
}
