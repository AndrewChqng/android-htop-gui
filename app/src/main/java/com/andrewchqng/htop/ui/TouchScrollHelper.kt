package com.andrewchqng.htop.ui

import kotlin.math.abs

enum class ScrollAxis {
    NONE,
    VERTICAL,
    HORIZONTAL,
}

object TouchScrollHelper {

    fun lockAxis(dxTotal: Float, dyTotal: Float): ScrollAxis =
        if (abs(dyTotal) >= abs(dxTotal) * 0.85f) {
            ScrollAxis.VERTICAL
        } else {
            ScrollAxis.HORIZONTAL
        }

    fun consumeSteps(accum: Float, stepPx: Float): Pair<Int, Float> {
        if (stepPx <= 0f) {
            return 0 to 0f
        }
        val steps = (accum / stepPx).toInt()
        if (steps == 0) {
            return 0 to accum
        }
        return steps to (accum - steps * stepPx)
    }
}
