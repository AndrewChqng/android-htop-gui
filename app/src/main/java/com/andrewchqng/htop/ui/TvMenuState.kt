package com.andrewchqng.htop.ui

enum class TvMenuState {
    TERMINAL_WITH_BAR,
    BAR_FOCUSED,
    TERMINAL_BAR_HIDDEN,
    ;

    fun next(): TvMenuState = when (this) {
        TERMINAL_WITH_BAR -> BAR_FOCUSED
        BAR_FOCUSED -> TERMINAL_BAR_HIDDEN
        TERMINAL_BAR_HIDDEN -> TERMINAL_WITH_BAR
    }

    companion object {
        fun current(barVisible: Boolean, barFocused: Boolean): TvMenuState = when {
            !barVisible -> TERMINAL_BAR_HIDDEN
            barFocused -> BAR_FOCUSED
            else -> TERMINAL_WITH_BAR
        }
    }
}
