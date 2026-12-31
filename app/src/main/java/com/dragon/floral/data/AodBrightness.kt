package com.dragon.floral.data

import com.dragon.floral.DeviceModels
import java.util.Calendar

enum class AodBrightnessMode {
    AUTO, LOW, MEDIUM, HIGH;

    val label: String
        get() = when (this) {
            AUTO -> Loc.t("Auto")
            LOW -> Loc.t("Low")
            MEDIUM -> Loc.t("Medium")
            HIGH -> Loc.t("High")
        }

    val description: String
        get() = when (this) {
            AUTO -> Loc.t("Follows the light around you and the time of day")
            LOW -> Loc.t("Very dim, best for a dark room")
            MEDIUM -> Loc.t("A little brighter than Low")
            HIGH -> Loc.t("Brightest always-on screen")
        }
}

/**
 * Picks the window brightness for Floral's always-on display.
 *
 * The screen brightness values are raw window values from 0 to 1. Samsung
 * AMOLED panels cannot show very small values (they turn black), so every
 * level starts from [DeviceModels.aodBrightness] as its floor.
 */
object AodBrightness {

    fun resolve(mode: AodBrightnessMode, lux: Float, hour: Int): Float {
        val floor = DeviceModels.aodBrightness()
        val value = when (mode) {
            AodBrightnessMode.LOW -> floor
            AodBrightnessMode.MEDIUM -> floor * 2.2f
            AodBrightnessMode.HIGH -> floor * 4.0f
            AodBrightnessMode.AUTO -> {
                val lightBoost = when {
                    lux >= 2000f -> 0.24f
                    lux >= 400f -> 0.14f
                    lux >= 40f -> 0.05f
                    lux >= 5f -> 0.01f
                    else -> 0f
                }
                val timeBoost = when (hour) {
                    in 7..17 -> 0.02f
                    in 18..21 -> 0.01f
                    else -> 0f
                }
                floor + lightBoost + timeBoost
            }
        }
        return value.coerceIn(floor * 0.85f, 0.6f)
    }

    fun currentHour(): Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
}
