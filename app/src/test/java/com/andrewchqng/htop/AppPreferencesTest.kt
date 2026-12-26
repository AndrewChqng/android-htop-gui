package com.andrewchqng.htop

import com.andrewchqng.htop.pty.MonitorMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppPreferencesTest {

    @Test
    fun parsesBarModeAndGuideExtras() {
        assertEquals(true, AppPreferences.parseBarVerticalValue("vertical"))
        assertEquals(true, AppPreferences.parseBarVerticalValue("SIDEBAR"))
        assertEquals(false, AppPreferences.parseBarVerticalValue("bottom"))
        assertNull(AppPreferences.parseBarVerticalValue("unknown"))

        assertEquals(MonitorMode.HTOP, AppPreferences.parseModeValue("system"))
        assertEquals(MonitorMode.BUNDLED_HTOP, AppPreferences.parseModeValue("bundled"))
        assertEquals(MonitorMode.TOP, AppPreferences.parseModeValue("TOP"))
        assertNull(AppPreferences.parseModeValue("invalid"))

        assertTrue(AppPreferences.parseGuideValue("show") == true)
        assertFalse(AppPreferences.parseGuideValue("hide") == true)
        assertNull(AppPreferences.parseGuideValue(null))

        assertEquals(MonitorMode.HTOP, AppPreferences.resolveMonitorMode(MonitorMode.BUNDLED_HTOP, bundledAvailable = false))
        assertEquals(MonitorMode.BUNDLED_HTOP, AppPreferences.resolveMonitorMode(MonitorMode.BUNDLED_HTOP, bundledAvailable = true))
    }
}
