package com.dragon.floral

import android.os.Build

/**
 * Best-effort device model detection.
 *
 * Android has no reliable public API for "is this screen LCD or OLED", so we
 * keep a small list of known LCD models. On those, Floral disables its own
 * always-on display (which would light an LCD panel all night) and keeps the
 * normal media notification instead.
 */
object DeviceModels {

    /** Lower-cased model tokens that are known to use LCD panels. */
    private val lcdModelTokens = setOf(
        "sm-a05",
        "sm-a265",
    )

    fun model(): String = Build.MODEL.orEmpty()

    fun isLcd(): Boolean {
        val model = model().lowercase()
        return lcdModelTokens.any { token -> model.contains(token) }
    }
}