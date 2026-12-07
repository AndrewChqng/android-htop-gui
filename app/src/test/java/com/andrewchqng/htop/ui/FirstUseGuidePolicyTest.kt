package com.andrewchqng.htop.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstUseGuidePolicyTest {

    @Test
    fun showsOnFirstLaunchUnlessExplicitlySkipped() {
        assertTrue(FirstUseGuidePolicy.shouldShow(alreadySeen = false, requestedExtra = null))
        assertFalse(FirstUseGuidePolicy.shouldShow(alreadySeen = false, requestedExtra = false))
        assertTrue(FirstUseGuidePolicy.shouldShow(alreadySeen = false, requestedExtra = true))
    }

    @Test
    fun hidesAfterSeenUnlessExplicitlyRequested() {
        assertFalse(FirstUseGuidePolicy.shouldShow(alreadySeen = true, requestedExtra = null))
        assertFalse(FirstUseGuidePolicy.shouldShow(alreadySeen = true, requestedExtra = false))
        assertTrue(FirstUseGuidePolicy.shouldShow(alreadySeen = true, requestedExtra = true))
    }
}
