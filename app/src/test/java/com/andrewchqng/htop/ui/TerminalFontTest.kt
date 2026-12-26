package com.andrewchqng.htop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalFontTest {

    @Test
    fun isMonospaceWidthsMatchesStrictlyEqualAndRejectsProportionalOrBoldMismatch() {
        assertTrue(TerminalFont.isMonospaceWidths(12.0f, floatArrayOf(12.0f, 12.01f, 11.98f)))
        assertFalse(TerminalFont.isMonospaceWidths(12.0f, floatArrayOf(12.0f, 4.5f, 10.0f)))
        assertFalse(TerminalFont.isMonospaceWidths(12.0f, floatArrayOf(12.0f, 12.6f)))
        assertFalse(TerminalFont.isMonospaceWidths(0f, floatArrayOf(0f)))
    }

    @Test
    fun shouldIncludeFontFileFiltersWeightsScriptsAndExtensions() {
        assertTrue(TerminalFont.shouldIncludeFontFile("DroidSansMono.ttf"))
        assertTrue(TerminalFont.shouldIncludeFontFile("CutiveMono.ttf"))
        assertTrue(TerminalFont.shouldIncludeFontFile("Roboto-Regular.ttf"))
        assertTrue(TerminalFont.shouldIncludeFontFile("SourceSansPro-Regular.ttf"))
        assertTrue(TerminalFont.shouldIncludeFontFile("JetBrainsMono.otf"))
        assertTrue(TerminalFont.shouldIncludeFontFile("NotoSerif-Regular.ttf"))

        assertFalse(TerminalFont.shouldIncludeFontFile("Roboto-Bold.ttf"))
        assertFalse(TerminalFont.shouldIncludeFontFile("SourceSansPro-Italic.ttf"))
        assertFalse(TerminalFont.shouldIncludeFontFile("SourceSansPro-SemiBold.ttf"))
        assertFalse(TerminalFont.shouldIncludeFontFile("OplusOSUI-XThin.ttf"))
        assertFalse(TerminalFont.shouldIncludeFontFile("NotoSansArmenian-VF.ttf"))
        assertFalse(TerminalFont.shouldIncludeFontFile("NotoSansDevanagari-VF.ttf"))
        assertFalse(TerminalFont.shouldIncludeFontFile("NotoSerifBengali-Regular.ttf"))
        assertFalse(TerminalFont.shouldIncludeFontFile("NotoColorEmoji.ttf"))
        assertFalse(TerminalFont.shouldIncludeFontFile("DroidSansFallback.ttf"))
        assertFalse(TerminalFont.shouldIncludeFontFile("DroidSansThai.ttf"))
        assertFalse(TerminalFont.shouldIncludeFontFile("DroidSansHebrew-Regular.ttf"))
        assertFalse(TerminalFont.shouldIncludeFontFile("DroidSansDevanagari-Regular.ttf"))
        assertFalse(TerminalFont.shouldIncludeFontFile("DroidNaskh-Regular.ttf"))
        assertFalse(TerminalFont.shouldIncludeFontFile("AndroidClock.ttf"))
        assertFalse(TerminalFont.shouldIncludeFontFile("NotoSansCJK-Regular.ttc"))
        assertFalse(TerminalFont.shouldIncludeFontFile("fonts.xml"))
    }

    @Test
    fun formatDisplayNameProducesCleanLabels() {
        assertEquals("Droid Sans Mono", TerminalFont.formatDisplayName("DroidSansMono.ttf"))
        assertEquals("Source Sans Pro", TerminalFont.formatDisplayName("SourceSansPro-Regular.ttf"))
        assertEquals("OP Sans En", TerminalFont.formatDisplayName("OPSans-En-Regular.ttf"))
        assertEquals("Roboto", TerminalFont.formatDisplayName("Roboto-Regular.ttf"))
        assertEquals("Cutive Mono", TerminalFont.formatDisplayName("CutiveMono.ttf"))
    }

    @Test
    fun isAllowedFontPathRestrictsToSystemFontDirs() {
        assertTrue(TerminalFont.isAllowedFontPath("/system/fonts/DroidSansMono.ttf"))
        assertTrue(TerminalFont.isAllowedFontPath("/product/fonts/Roboto-Regular.ttf"))
        assertTrue(TerminalFont.isAllowedFontPath("/system_ext/fonts/CustomMono.ttf"))
        assertFalse(TerminalFont.isAllowedFontPath("/data/local/tmp/evil.ttf"))
        assertFalse(TerminalFont.isAllowedFontPath("/system/fonts_evil/a.ttf"))
    }
}
