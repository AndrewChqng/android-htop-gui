package com.andrewchqng.htop.pty

import android.app.Activity
import android.widget.Button
import android.widget.LinearLayout
import java.io.File

object BackendFlavor {

    fun menuOptions(): List<Pair<ExecutionBackend, String>> = listOf(
        ExecutionBackend.ROOT to "Root (su)",
        ExecutionBackend.NON_ROOT to "Non-Root",
    )

    fun badgeColors(backend: ExecutionBackend): Triple<Int, Int, Int> = when (backend) {
        ExecutionBackend.ROOT -> Triple(0xFF21262D.toInt(), 0xFF30363D.toInt(), 0xFFE6EDF3.toInt())
        ExecutionBackend.NON_ROOT -> Triple(0xFF2B2313.toInt(), 0xFFD29922.toInt(), 0xFFFACC15.toInt())
    }

    fun parseBackendExtra(raw: String?): ExecutionBackend? = when (raw?.lowercase()) {
        "root" -> ExecutionBackend.ROOT
        "non_root", "non-root", "user" -> ExecutionBackend.NON_ROOT
        else -> null
    }

    fun configPaths(filesDir: File, @Suppress("UNUSED_PARAMETER") backend: ExecutionBackend): Pair<String, String> =
        File(filesDir, "config").apply { mkdirs() }.absolutePath to filesDir.absolutePath

    fun addExtraBannerButtons(
        @Suppress("UNUSED_PARAMETER") row: LinearLayout,
        @Suppress("UNUSED_PARAMETER") makeButton: (String, () -> Unit) -> Button,
        @Suppress("UNUSED_PARAMETER") onSelect: (ExecutionBackend) -> Unit,
    ) = Unit

    class SessionHost(
        @Suppress("UNUSED_PARAMETER") activity: Activity,
        @Suppress("UNUSED_PARAMETER") onNotice: (String) -> Unit,
        @Suppress("UNUSED_PARAMETER") onBanner: (String) -> Unit,
        @Suppress("UNUSED_PARAMETER") onStartBackend: (ExecutionBackend) -> Unit,
    ) {
        fun register() = Unit

        fun onSessionReset() = Unit

        fun createSession(
            @Suppress("UNUSED_PARAMETER") backend: ExecutionBackend,
            @Suppress("UNUSED_PARAMETER") modeLabel: String,
            command: String,
            envp: Array<String>,
            onOutput: (ByteArray, Int) -> Unit,
            onExit: (Int) -> Unit,
        ): TerminalSession = PtySession(
            command = command,
            envp = envp,
            onOutput = onOutput,
            onExit = onExit,
        )

        fun destroy() = Unit
    }
}
