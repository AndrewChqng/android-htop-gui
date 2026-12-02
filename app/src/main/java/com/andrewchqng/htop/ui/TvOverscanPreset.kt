package com.andrewchqng.htop.ui

enum class TvOverscanPreset(
    val label: String,
    val badge: String,
    val horizontalDp: Int,
    val verticalDp: Int,
) {
    NONE("Overscan: Off (0%)", "OV0", 0, 0),
    COMPACT("Overscan: Compact (2.5%)", "OV2", 24, 16),
    STANDARD("Overscan: Standard (5%)", "OV5", 48, 27),
    WIDE("Overscan: Wide (7.5%)", "OV7", 72, 40),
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
