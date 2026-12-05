package com.winteros.ui

import com.winteros.R
import com.winteros.settings.WinterMode

fun WinterMode.labelRes(): Int = when (this) {
    WinterMode.CLASSIC -> R.string.mode_classic
    WinterMode.SOFT -> R.string.mode_soft
    WinterMode.BLIZZARD -> R.string.mode_blizzard
    WinterMode.NIGHT -> R.string.mode_night
    WinterMode.MAGICAL -> R.string.mode_magical
}

fun WinterMode.descriptionRes(): Int = when (this) {
    WinterMode.CLASSIC -> R.string.mode_classic_desc
    WinterMode.SOFT -> R.string.mode_soft_desc
    WinterMode.BLIZZARD -> R.string.mode_blizzard_desc
    WinterMode.NIGHT -> R.string.mode_night_desc
    WinterMode.MAGICAL -> R.string.mode_magical_desc
}

fun WinterMode.iconKind(): IconKind = when (this) {
    WinterMode.CLASSIC -> IconKind.SNOWFLAKE
    WinterMode.SOFT -> IconKind.CLOUD
    WinterMode.BLIZZARD -> IconKind.WIND
    WinterMode.NIGHT -> IconKind.MOON
    WinterMode.MAGICAL -> IconKind.SPARKLE
}
