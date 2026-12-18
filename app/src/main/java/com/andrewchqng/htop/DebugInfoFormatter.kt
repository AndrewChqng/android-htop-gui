package com.andrewchqng.htop

import com.andrewchqng.htop.pty.ExecutionBackend
import com.andrewchqng.htop.pty.MonitorMode

object DebugInfoFormatter {

    fun format(
        versionName: String,
        versionCode: Long,
        flavor: String,
        androidRelease: String,
        sdkInt: Int,
        deviceModel: String,
        primaryAbi: String,
        backend: ExecutionBackend,
        monitorMode: MonitorMode,
        bundledAvailable: Boolean,
        cols: Int,
        rows: Int,
        isTv: Boolean,
    ): String = buildString {
        appendLine("android-htop-gui $versionName ($versionCode, $flavor)")
        appendLine("Android $androidRelease (API $sdkInt) | $deviceModel | ABI: $primaryAbi")
        appendLine("Backend: ${backend.badge} | Monitor: ${monitorMode.label} | Bundled: $bundledAvailable")
        append("Grid: ${cols}x${rows} | TV: $isTv")
    }
}
