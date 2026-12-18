package com.andrewchqng.htop

import com.andrewchqng.htop.pty.ExecutionBackend
import com.andrewchqng.htop.pty.MonitorMode
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugInfoFormatterTest {

    @Test
    fun formatsAllDiagnosticFields() {
        val out = DebugInfoFormatter.format(
            versionName = "1.5.3",
            versionCode = 11L,
            flavor = "standard",
            androidRelease = "15",
            sdkInt = 35,
            deviceModel = "Pixel 9",
            primaryAbi = "arm64-v8a",
            backend = ExecutionBackend.NON_ROOT,
            monitorMode = MonitorMode.BUNDLED_HTOP,
            bundledAvailable = true,
            cols = 120,
            rows = 40,
            isTv = false,
        )
        assertTrue(out.contains("android-htop-gui 1.5.3 (11, standard)"))
        assertTrue(out.contains("Android 15 (API 35) | Pixel 9 | ABI: arm64-v8a"))
        assertTrue(out.contains("Backend: ${ExecutionBackend.NON_ROOT.badge} | Monitor: ${MonitorMode.BUNDLED_HTOP.label} | Bundled: true"))
        assertTrue(out.contains("Grid: 120x40 | TV: false"))
    }
}
