package com.winteros.settings

import android.content.Context
import android.content.SharedPreferences
import com.winteros.engine.SnowConfig

enum class WinterMode { CLASSIC, SOFT, BLIZZARD, NIGHT, MAGICAL }

enum class WindDirection { LEFT, VARIABLE, RIGHT }

enum class ThemeChoice { SYSTEM, LIGHT, DARK }

/** [tag] is a BCP-47 language tag; null means "follow the system language". */
enum class LanguageChoice(val tag: String?) { SYSTEM(null), ENGLISH("en"), UZBEK("uz") }

/**
 * Single source of truth for every user-visible setting, backed by SharedPreferences.
 *
 * The UI writes here and the overlay service listens to [prefs] changes, so a slider
 * move reaches the running overlay immediately without any Intent traffic.
 */
class WinterSettings(context: Context) {

    val prefs: SharedPreferences =
        (context.applicationContext ?: context).getSharedPreferences(FILE, Context.MODE_PRIVATE)

    init {
        migrateFromAlpha()
    }

    /** True while the user wants snow on (survives process death so it can be restored). */
    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    var paused: Boolean
        get() = prefs.getBoolean(KEY_PAUSED, false)
        set(value) = prefs.edit().putBoolean(KEY_PAUSED, value).apply()

    var mode: WinterMode
        get() = enumOf(KEY_MODE, WinterMode.CLASSIC)
        set(value) = prefs.edit().putString(KEY_MODE, value.name).apply()

    var density: Int
        get() = prefs.getInt(KEY_DENSITY, 50).coerceIn(0, 100)
        set(value) = prefs.edit().putInt(KEY_DENSITY, value.coerceIn(0, 100)).apply()

    var speed: Int
        get() = prefs.getInt(KEY_SPEED, 40).coerceIn(0, 100)
        set(value) = prefs.edit().putInt(KEY_SPEED, value.coerceIn(0, 100)).apply()

    var windIntensity: Int
        get() = prefs.getInt(KEY_WIND, 25).coerceIn(0, 100)
        set(value) = prefs.edit().putInt(KEY_WIND, value.coerceIn(0, 100)).apply()

    var windDirection: WindDirection
        get() = enumOf(KEY_WIND_DIR, WindDirection.VARIABLE)
        set(value) = prefs.edit().putString(KEY_WIND_DIR, value.name).apply()

    var motionEnabled: Boolean
        get() = prefs.getBoolean(KEY_MOTION, true)
        set(value) = prefs.edit().putBoolean(KEY_MOTION, value).apply()

    var performanceMode: Boolean
        get() = prefs.getBoolean(KEY_PERFORMANCE, false)
        set(value) = prefs.edit().putBoolean(KEY_PERFORMANCE, value).apply()

    var batterySaving: Boolean
        get() = prefs.getBoolean(KEY_BATTERY, false)
        set(value) = prefs.edit().putBoolean(KEY_BATTERY, value).apply()

    var autoOptimize: Boolean
        get() = prefs.getBoolean(KEY_AUTO, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO, value).apply()

    var theme: ThemeChoice
        get() = enumOf(KEY_THEME, ThemeChoice.SYSTEM)
        set(value) = prefs.edit().putString(KEY_THEME, value.name).apply()

    var language: LanguageChoice
        get() = enumOf(KEY_LANGUAGE, LanguageChoice.SYSTEM)
        set(value) = prefs.edit().putString(KEY_LANGUAGE, value.name).apply()

    /**
     * Builds the immutable config the renderer consumes.
     * Android's system Battery Saver counts as battery saving when automatic
     * optimization is enabled.
     */
    fun toSnowConfig(systemPowerSave: Boolean = false): SnowConfig = SnowConfig(
        mode = mode,
        density = density,
        speed = speed,
        windIntensity = windIntensity,
        windDirection = windDirection,
        motionEnabled = motionEnabled,
        performanceMode = performanceMode,
        batterySaving = batterySaving || (autoOptimize && systemPowerSave),
        autoOptimize = autoOptimize
    )

    /** Restores every snow-related option to its default (theme and language are kept). */
    fun resetSnowSettings() {
        prefs.edit()
            .remove(KEY_MODE).remove(KEY_DENSITY).remove(KEY_SPEED).remove(KEY_WIND)
            .remove(KEY_WIND_DIR).remove(KEY_MOTION).remove(KEY_PERFORMANCE)
            .remove(KEY_BATTERY).remove(KEY_AUTO)
            .apply()
    }

    private inline fun <reified T : Enum<T>> enumOf(key: String, default: T): T {
        val name = prefs.getString(key, null) ?: return default
        return enumValues<T>().firstOrNull { it.name == name } ?: default
    }

    /** Carries Alpha 0.2.0 preferences over once, so upgrading users keep their choices. */
    private fun migrateFromAlpha() {
        if (prefs.getInt(KEY_SCHEMA, 0) >= SCHEMA) return
        val edit = prefs.edit()
        runCatching {
            prefs.getString("theme", null)?.let { old ->
                if (WinterMode.values().any { it.name == old }) edit.putString(KEY_MODE, old)
                edit.remove("theme")
            }
        }
        runCatching {
            prefs.getString("density", null)?.let { old ->
                edit.putInt(
                    KEY_DENSITY,
                    when (old) { "LOW" -> 20; "HIGH" -> 80; else -> 50 }
                )
                edit.remove("density")
            }
        }
        runCatching {
            if (prefs.contains("motion")) edit.putBoolean(KEY_MOTION, prefs.getBoolean("motion", true)).remove("motion")
            if (prefs.contains("performance")) edit.putBoolean(KEY_PERFORMANCE, prefs.getBoolean("performance", false)).remove("performance")
        }
        edit.putInt(KEY_SCHEMA, SCHEMA).apply()
    }

    companion object {
        private const val FILE = "winter_settings"
        private const val SCHEMA = 1

        const val KEY_ENABLED = "enabled"
        const val KEY_PAUSED = "paused"
        const val KEY_MODE = "mode"
        const val KEY_DENSITY = "density_level"
        const val KEY_SPEED = "speed_level"
        const val KEY_WIND = "wind_level"
        const val KEY_WIND_DIR = "wind_direction"
        const val KEY_MOTION = "motion_enabled"
        const val KEY_PERFORMANCE = "performance_mode"
        const val KEY_BATTERY = "battery_saving"
        const val KEY_AUTO = "auto_optimize"
        const val KEY_THEME = "theme_choice"
        const val KEY_LANGUAGE = "language_choice"
        private const val KEY_SCHEMA = "schema"
    }
}
