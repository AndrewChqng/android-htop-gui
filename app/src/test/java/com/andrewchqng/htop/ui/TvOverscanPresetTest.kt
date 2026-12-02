package com.andrewchqng.htop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvOverscanPresetTest {

    @Test
    fun testFromNameDefaultsToCompact() {
        assertEquals(TvOverscanPreset.COMPACT, TvOverscanPreset.fromName(null))
        assertEquals(TvOverscanPreset.COMPACT, TvOverscanPreset.fromName("unknown"))
        assertEquals(TvOverscanPreset.NONE, TvOverscanPreset.fromName("none"))
        assertEquals(TvOverscanPreset.STANDARD, TvOverscanPreset.fromName("STANDARD"))
        assertEquals(TvOverscanPreset.WIDE, TvOverscanPreset.fromName("wide"))
    }

    @Test
    fun testParseExtraAliases() {
        assertEquals(TvOverscanPreset.NONE, TvOverscanPreset.parseExtra("0"))
        assertEquals(TvOverscanPreset.NONE, TvOverscanPreset.parseExtra("off"))
        assertEquals(TvOverscanPreset.COMPACT, TvOverscanPreset.parseExtra("compact"))
        assertEquals(TvOverscanPreset.COMPACT, TvOverscanPreset.parseExtra("2.5"))
        assertEquals(TvOverscanPreset.STANDARD, TvOverscanPreset.parseExtra("5"))
        assertEquals(TvOverscanPreset.STANDARD, TvOverscanPreset.parseExtra("standard"))
        assertEquals(TvOverscanPreset.WIDE, TvOverscanPreset.parseExtra("wide"))
        assertEquals(TvOverscanPreset.WIDE, TvOverscanPreset.parseExtra("7.5"))
        assertNull(TvOverscanPreset.parseExtra("invalid"))
        assertNull(TvOverscanPreset.parseExtra(null))
    }

    @Test
    fun testMonotonicDpMargins() {
        val ordered = TvOverscanPreset.entries
        for (i in 0 until ordered.size - 1) {
            assertTrue(ordered[i].horizontalDp < ordered[i + 1].horizontalDp)
            assertTrue(ordered[i].verticalDp < ordered[i + 1].verticalDp)
        }
    }
}
