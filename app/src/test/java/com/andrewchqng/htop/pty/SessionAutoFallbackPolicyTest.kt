package com.andrewchqng.htop.pty

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionAutoFallbackPolicyTest {

    @Test
    fun rootFailureFallsBackToNonRootAndBundledHtop() {
        val decision = SessionAutoFallbackPolicy.decide(
            mode = MonitorMode.HTOP,
            backend = ExecutionBackend.ROOT,
            exitCode = 126,
            autoFallbackRootRemaining = true,
            autoFallbackModeRemaining = true,
            bundledAvailable = true,
        )
        assertEquals(ExecutionBackend.NON_ROOT, decision?.nextBackend)
        assertEquals(MonitorMode.BUNDLED_HTOP, decision?.nextMode)
        assertTrue(decision?.consumedRootFallback == true)
        assertTrue(decision?.consumedModeFallback == true)
    }

    @Test
    fun rootFailureDoesNotLoopWhenAlreadyConsumed() {
        val decision = SessionAutoFallbackPolicy.decide(
            mode = MonitorMode.BUNDLED_HTOP,
            backend = ExecutionBackend.ROOT,
            exitCode = 126,
            autoFallbackRootRemaining = false,
            autoFallbackModeRemaining = false,
            bundledAvailable = true,
        )
        assertNull(decision)
    }

    @Test
    fun missingSystemHtopFallsBackToBundledOnSameBackend() {
        val decision = SessionAutoFallbackPolicy.decide(
            mode = MonitorMode.HTOP,
            backend = ExecutionBackend.NON_ROOT,
            exitCode = 127,
            autoFallbackRootRemaining = false,
            autoFallbackModeRemaining = true,
            bundledAvailable = true,
        )
        assertEquals(ExecutionBackend.NON_ROOT, decision?.nextBackend)
        assertEquals(MonitorMode.BUNDLED_HTOP, decision?.nextMode)
        assertFalse(decision?.consumedRootFallback == true)
        assertTrue(decision?.consumedModeFallback == true)
    }

    @Test
    fun normalExitNeverTriggersFallback() {
        val decision = SessionAutoFallbackPolicy.decide(
            mode = MonitorMode.HTOP,
            backend = ExecutionBackend.ROOT,
            exitCode = 0,
            autoFallbackRootRemaining = true,
            autoFallbackModeRemaining = true,
            bundledAvailable = true,
        )
        assertNull(decision)
    }

    @Test
    fun missingSystemHtopDoesNotFallbackWhenBundledUnavailable() {
        val decision = SessionAutoFallbackPolicy.decide(
            mode = MonitorMode.HTOP,
            backend = ExecutionBackend.NON_ROOT,
            exitCode = 127,
            autoFallbackRootRemaining = false,
            autoFallbackModeRemaining = true,
            bundledAvailable = false,
        )
        assertNull(decision)
    }
}
