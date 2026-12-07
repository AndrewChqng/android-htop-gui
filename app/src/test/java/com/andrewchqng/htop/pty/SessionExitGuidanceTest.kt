package com.andrewchqng.htop.pty

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionExitGuidanceTest {

    @Test
    fun missingMonitorGuidanceTracksSelectedMode() {
        assertEquals(
            SessionExitGuidance.Kind.SYSTEM_HTOP_MISSING,
            SessionExitGuidance.classify(MonitorMode.HTOP, ExecutionBackend.ROOT, 127),
        )
        assertEquals(
            SessionExitGuidance.Kind.BUNDLED_HTOP_FAILED,
            SessionExitGuidance.classify(MonitorMode.BUNDLED_HTOP, ExecutionBackend.NON_ROOT, 127),
        )
        assertEquals(
            SessionExitGuidance.Kind.TOP_MISSING,
            SessionExitGuidance.classify(MonitorMode.TOP, ExecutionBackend.ROOT, 127),
        )
    }

    @Test
    fun rootLaunchGuidanceIsLimitedToRootBackend() {
        assertEquals(
            SessionExitGuidance.Kind.ROOT_LAUNCH_FAILED,
            SessionExitGuidance.classify(MonitorMode.HTOP, ExecutionBackend.ROOT, 126),
        )
        assertNull(SessionExitGuidance.classify(MonitorMode.HTOP, ExecutionBackend.NON_ROOT, 126))
        assertNull(SessionExitGuidance.classify(MonitorMode.TOP, ExecutionBackend.ROOT, 1))
    }
}
