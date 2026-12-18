package com.andrewchqng.htop.pty

import android.app.Activity
import android.widget.Button
import android.widget.LinearLayout
import com.andrewchqng.htop.R
import java.io.File

object BackendFlavor {

    const val SUPPORTS_SHIZUKU = false
    const val FLAVOR_NAME = "legacy"

    fun menuOptions(context: android.content.Context): List<Pair<ExecutionBackend, String>> = listOf(
        BackendFlavorCommon.rootOption(context),
        BackendFlavorCommon.userOption(context),
    )

    fun displayName(context: android.content.Context, backend: ExecutionBackend): String =
        BackendFlavorCommon.commonDisplayName(context, backend)
            ?: context.getString(R.string.backend_user_name)

    fun badgeColors(backend: ExecutionBackend): Triple<Int, Int, Int> =
        BackendFlavorCommon.commonBadgeColors(backend)
            ?: Triple(
                com.andrewchqng.htop.ui.UiTheme.SURFACE,
                com.andrewchqng.htop.ui.UiTheme.BORDER,
                com.andrewchqng.htop.ui.UiTheme.TEXT_PRIMARY,
            )

    fun parseBackendExtra(raw: String?): ExecutionBackend? =
        BackendFlavorCommon.parseCommonBackendExtra(raw)

    fun configPaths(filesDir: File, @Suppress("UNUSED_PARAMETER") backend: ExecutionBackend): Pair<String, String> =
        BackendFlavorCommon.appConfigPaths(filesDir)

    fun addExtraBannerButtons(
        @Suppress("UNUSED_PARAMETER") row: LinearLayout,
        @Suppress("UNUSED_PARAMETER") makeButton: (String, () -> Unit) -> Button,
        @Suppress("UNUSED_PARAMETER") onSelect: (ExecutionBackend) -> Unit,
    ) = Unit

    fun shizukuBackendOrNull(): ExecutionBackend? = null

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
