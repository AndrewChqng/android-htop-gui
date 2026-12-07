package com.andrewchqng.htop.pty

import android.app.Activity
import android.widget.Button
import android.widget.LinearLayout
import com.andrewchqng.htop.R
import java.io.File

object BackendFlavor {

    fun menuOptions(context: android.content.Context): List<Pair<ExecutionBackend, String>> = listOf(
        ExecutionBackend.ROOT to context.getString(R.string.backend_root_option),
        ExecutionBackend.NON_ROOT to context.getString(R.string.backend_user_option),
    )

    fun displayName(context: android.content.Context, backend: ExecutionBackend): String = when (backend) {
        ExecutionBackend.ROOT -> context.getString(R.string.backend_root_name)
        ExecutionBackend.NON_ROOT -> context.getString(R.string.backend_user_name)
    }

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
    ) : TerminalSessionHost {
        fun register() = Unit

        override fun onSessionReset() = Unit

        override fun configPaths(filesDir: File, backend: ExecutionBackend): Pair<String, String> =
            BackendFlavor.configPaths(filesDir, backend)

        override fun createSession(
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
