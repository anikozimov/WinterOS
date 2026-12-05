package com.winteros.util

import android.content.Context
import android.content.res.Configuration
import java.util.Locale
import com.winteros.settings.WinterSettings

/**
 * Applies the in-app language choice. Works on every API level because it simply
 * wraps the base context of each Activity/Service with a locale-specific configuration.
 */
object LocaleHelper {
    fun wrap(base: Context): Context {
        val tag = WinterSettings(base).language.tag ?: return base
        val locale = Locale.forLanguageTag(tag)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }
}
