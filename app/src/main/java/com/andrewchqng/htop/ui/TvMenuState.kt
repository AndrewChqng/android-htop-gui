package com.andrewchqng.htop.ui

enum class TvMenuState {
    BAR_SHOWN,
    BAR_HIDDEN,
    ;

    fun next(): TvMenuState = when (this) {
        BAR_SHOWN -> BAR_HIDDEN
        BAR_HIDDEN -> BAR_SHOWN
    }

    companion object {
        fun current(barVisible: Boolean): TvMenuState =
            if (barVisible) BAR_SHOWN else BAR_HIDDEN
    }
}
