package com.andrewchqng.htop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TvMenuStateTest {

    @Test
    fun `next cycles through all three states and wraps around`() {
        val first = TvMenuState.TERMINAL_WITH_BAR
        val second = first.next()
        val third = second.next()
        val wrapped = third.next()

        assertEquals(TvMenuState.BAR_FOCUSED, second)
        assertEquals(TvMenuState.TERMINAL_BAR_HIDDEN, third)
        assertEquals(TvMenuState.TERMINAL_WITH_BAR, wrapped)
    }

    @Test
    fun `current maps visibility and focus combinations`() {
        assertEquals(
            TvMenuState.TERMINAL_WITH_BAR,
            TvMenuState.current(barVisible = true, barFocused = false),
        )
        assertEquals(
            TvMenuState.BAR_FOCUSED,
            TvMenuState.current(barVisible = true, barFocused = true),
        )
        assertEquals(
            TvMenuState.TERMINAL_BAR_HIDDEN,
            TvMenuState.current(barVisible = false, barFocused = false),
        )
        assertEquals(
            TvMenuState.TERMINAL_BAR_HIDDEN,
            TvMenuState.current(barVisible = false, barFocused = true),
        )
    }
}
