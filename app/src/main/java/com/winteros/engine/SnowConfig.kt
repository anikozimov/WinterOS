package com.winteros.engine

import com.winteros.settings.WindDirection
import com.winteros.settings.WinterMode

/** Immutable snapshot of everything the renderer needs. */
data class SnowConfig(
    val mode: WinterMode = WinterMode.CLASSIC,
    val density: Int = 50,           // 0..100
    val speed: Int = 40,             // 0..100
    val windIntensity: Int = 25,     // 0..100
    val windDirection: WindDirection = WindDirection.VARIABLE,
    val motionEnabled: Boolean = true,
    val performanceMode: Boolean = false,
    val batterySaving: Boolean = false,
    val autoOptimize: Boolean = true
) {
    val lowPower: Boolean get() = performanceMode || batterySaving

    /** Desired time between simulation frames. 16 means "every vsync, capped at ~60 FPS". */
    val targetFrameIntervalMs: Int
        get() = when {
            batterySaving -> 41   // ~24 FPS
            performanceMode -> 33 // ~30 FPS
            else -> 16
        }

    /** Multiplier applied to the number of flakes. */
    val countFactor: Float
        get() = when {
            batterySaving && performanceMode -> 0.4f
            batterySaving -> 0.5f
            performanceMode -> 0.7f
            else -> 1f
        }

    /** Crystals are rotated sprites; they are skipped in battery saving. */
    val allowCrystals: Boolean get() = !batterySaving

    /** Halos, glows and haze are purely cosmetic and are dropped in any low-power mode. */
    val allowExtras: Boolean get() = !lowPower
}
