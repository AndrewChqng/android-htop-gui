package com.andrewchqng.htop.ui

import androidx.annotation.StringRes
import com.andrewchqng.htop.R

enum class TvOverscanPreset(
    @param:StringRes val labelRes: Int,
    val badge: String,
    val horizontalDp: Int,
    val verticalDp: Int,
) {
    NONE(R.string.overscan_none, "OV0", 0, 0),
    COMPACT(R.string.overscan_compact, "OV2", 24, 16),
    STANDARD(R.string.overscan_standard, "OV5", 48, 27),
    WIDE(R.string.overscan_wide, "OV7", 72, 40),
    ;

    companion object {
        fun fromName(raw: String?): TvOverscanPreset =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: COMPACT

        fun parseExtra(raw: String?): TvOverscanPreset? = when (raw?.lowercase()) {
            "none", "off", "0" -> NONE
            "compact", "small", "2", "2.5" -> COMPACT
            "standard", "medium", "5" -> STANDARD
            "wide", "large", "7", "7.5" -> WIDE
            else -> null
        }
    }
}
