package com.andrewchqng.htop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TouchScrollHelperTest {

    @Test
    fun lockAxisChoosesVerticalOrHorizontalCleanly() {
        assertEquals(ScrollAxis.VERTICAL, TouchScrollHelper.lockAxis(0f, 30f))
        assertEquals(ScrollAxis.VERTICAL, TouchScrollHelper.lockAxis(20f, 18f))
        assertEquals(ScrollAxis.HORIZONTAL, TouchScrollHelper.lockAxis(30f, 5f))
        assertEquals(ScrollAxis.HORIZONTAL, TouchScrollHelper.lockAxis(25f, 20f))
    }

    @Test
    fun consumeStepsPreservesFractionalRemaindersAndHandlesDirection() {
        assertEquals(0 to 12.5f, TouchScrollHelper.consumeSteps(12.5f, 20f))
        assertEquals(2 to 5f, TouchScrollHelper.consumeSteps(45f, 20f))
        assertEquals(-3 to -4f, TouchScrollHelper.consumeSteps(-64f, 20f))
        assertEquals(0 to 0f, TouchScrollHelper.consumeSteps(50f, 0f))
    }
}
