package com.winteros.ui

import android.content.Context
import android.content.res.Configuration
import com.winteros.settings.ThemeChoice

/** Color set for the glassy winter look; one instance per light/dark theme. */
class Palette(val dark: Boolean) {
    val bgTop = if (dark) 0xFF061326.toInt() else 0xFFEEF7FF.toInt()
    val bgBottom = if (dark) 0xFF0F2D52.toInt() else 0xFFD2E7FA.toInt()
    val blobA = if (dark) 0x552E7BD6 else 0x66A5D8FF
    val blobB = if (dark) 0x4458C8F0 else 0x66DDF1FF

    val cardFill = if (dark) 0x1CFFFFFF else 0xB8FFFFFF.toInt()
    val cardStroke = if (dark) 0x33FFFFFF else 0xE6FFFFFF.toInt()
    val chipFill = if (dark) 0x14FFFFFF else 0x99FFFFFF.toInt()

    val textPrimary = if (dark) 0xFFEAF4FF.toInt() else 0xFF0F2A43.toInt()
    val textSecondary = if (dark) 0xFF9DB8D0.toInt() else 0xFF547089.toInt()

    val accentStart = if (dark) 0xFF4DA6FF.toInt() else 0xFF2F8BE6.toInt()
    val accentEnd = if (dark) 0xFF8EE3FF.toInt() else 0xFF5AC8FA.toInt()
    val onAccent = if (dark) 0xFF04203A.toInt() else 0xFFFFFFFF.toInt()

    val stopStart = 0xFFFF6B7A.toInt()
    val stopEnd = 0xFFFF9F87.toInt()
    val onStop = 0xFFFFFFFF.toInt()

    val trackOff = if (dark) 0x33FFFFFF else 0x33547089

    // The preview always shows a winter sky so white snow is visible in both themes.
    val skyTop = 0xFF0E2A55.toInt()
    val skyBottom = 0xFF3C78B8.toInt()

    companion object {
        fun resolve(context: Context, choice: ThemeChoice): Palette {
            val dark = when (choice) {
                ThemeChoice.LIGHT -> false
                ThemeChoice.DARK -> true
                ThemeChoice.SYSTEM ->
                    (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                        Configuration.UI_MODE_NIGHT_YES
            }
            return Palette(dark)
        }
    }
}
