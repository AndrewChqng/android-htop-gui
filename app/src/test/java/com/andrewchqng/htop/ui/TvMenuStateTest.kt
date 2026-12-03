package com.andrewchqng.htop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TvMenuStateTest {

    @Test
    fun `next toggles between bar shown and bar hidden`() {
        val shown = TvMenuState.BAR_SHOWN
        val hidden = shown.next()
        val shownAgain = hidden.next()

        assertEquals(TvMenuState.BAR_HIDDEN, hidden)
        assertEquals(TvMenuState.BAR_SHOWN, shownAgain)
    }

    @Test
    fun `current maps bar visibility`() {
        assertEquals(TvMenuState.BAR_SHOWN, TvMenuState.current(barVisible = true))
        assertEquals(TvMenuState.BAR_HIDDEN, TvMenuState.current(barVisible = false))
    }
}
