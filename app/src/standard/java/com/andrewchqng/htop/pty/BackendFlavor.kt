package com.andrewchqng.htop.pty

import android.app.Activity
import android.content.pm.PackageManager
import android.util.Log
import android.widget.Button
import android.widget.LinearLayout
import com.andrewchqng.htop.R
import com.andrewchqng.htop.shizuku.ShizukuHelper
import com.andrewchqng.htop.shizuku.ShizukuPtySession
import com.andrewchqng.htop.ui.UiTheme
import rikka.shizuku.Shizuku
import java.io.File

object BackendFlavor {

    const val SUPPORTS_SHIZUKU = true
    const val FLAVOR_NAME = "standard"

    private const val TAG = "BackendFlavor"
    private const val SHIZUKU_REQ_CODE = 4201

    fun menuOptions(context: android.content.Context): List<Pair<ExecutionBackend, String>> = listOf(
        BackendFlavorCommon.rootOption(context),
        ExecutionBackend.SHIZUKU to context.getString(R.string.backend_shizuku_option),
        BackendFlavorCommon.userOption(context),
    )

    fun displayName(context: android.content.Context, backend: ExecutionBackend): String =
        BackendFlavorCommon.commonDisplayName(context, backend)
            ?: context.getString(R.string.backend_shizuku_name)

    fun badgeColors(backend: ExecutionBackend): Triple<Int, Int, Int> =
        BackendFlavorCommon.commonBadgeColors(backend)
            ?: Triple(UiTheme.CYAN_FILL, UiTheme.CYAN_STROKE, UiTheme.CYAN_TEXT)

    fun parseBackendExtra(raw: String?): ExecutionBackend? = when (raw?.lowercase()) {
        "shizuku", "shz" -> ExecutionBackend.SHIZUKU
        else -> BackendFlavorCommon.parseCommonBackendExtra(raw)
    }

    fun configPaths(filesDir: File, backend: ExecutionBackend): Pair<String, String> =
        if (backend == ExecutionBackend.SHIZUKU) {
            "/data/local/tmp/.android-htop-shizuku/config" to "/data/local/tmp/.android-htop-shizuku/home"
        } else {
            BackendFlavorCommon.appConfigPaths(filesDir)
        }

    fun addExtraBannerButtons(
        row: LinearLayout,
        makeButton: (String, () -> Unit) -> Button,
        onSelect: (ExecutionBackend) -> Unit,
    ) {
        val btn = makeButton(row.context.getString(R.string.btn_use_shizuku)) {
            onSelect(ExecutionBackend.SHIZUKU)
        }
        UiTheme.attachHelpLabel(btn, row.context.getString(R.string.help_banner_use_shizuku))
        row.addView(btn)
    }

    fun shizukuBackendOrNull(): ExecutionBackend? = ExecutionBackend.SHIZUKU

    class SessionHost(
        private val activity: Activity,
        private val onNotice: (String) -> Unit,
        private val onBanner: (String) -> Unit,
        private val onStartBackend: (ExecutionBackend) -> Unit,
    ) : TerminalSessionHost {
        private var pendingShizukuStart = false

        private val permissionListener =
            Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
                if (requestCode == SHIZUKU_REQ_CODE) {
                    activity.runOnUiThread {
                        if (!activity.isDestroyed && !activity.isFinishing && pendingShizukuStart) {
                            pendingShizukuStart = false
                            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                                onStartBackend(ExecutionBackend.SHIZUKU)
                            } else {
                                onNotice(activity.getString(R.string.notice_shizuku_permission_denied) + "\r\n")
                                onBanner(activity.getString(R.string.banner_shizuku_permission_denied))
                            }
                        }
                    }
                }
            }

        fun register() {
            runCatching {
                Shizuku.addRequestPermissionResultListener(permissionListener)
            }.onFailure {
                Log.w(TAG, "Failed to register Shizuku permission listener", it)
            }
        }

        override fun onSessionReset() {
            pendingShizukuStart = false
        }

        override fun configPaths(filesDir: File, backend: ExecutionBackend): Pair<String, String> =
            BackendFlavor.configPaths(filesDir, backend)

        override fun createSession(
            backend: ExecutionBackend,
            modeLabel: String,
            command: String,
            envp: Array<String>,
            onOutput: (ByteArray, Int) -> Unit,
            onExit: (Int) -> Unit,
        ): TerminalSession? {
            if (backend == ExecutionBackend.SHIZUKU) {
                if (!ShizukuHelper.isRunning()) {
                    onNotice(activity.getString(R.string.notice_shizuku_not_running) + "\r\n")
                    onBanner(activity.getString(R.string.banner_shizuku_not_running))
                    return null
                }
                if (!ShizukuHelper.isPermissionGranted()) {
                    pendingShizukuStart = true
                    onNotice(activity.getString(R.string.notice_shizuku_permission_requesting) + "\r\n")
                    if (!ShizukuHelper.requestPermission(SHIZUKU_REQ_CODE)) {
                        pendingShizukuStart = false
                        onBanner(activity.getString(R.string.banner_shizuku_permission_failed, modeLabel))
                    }
                    return null
                }
                return ShizukuPtySession(
                    context = activity,
                    command = command,
                    envp = envp,
                    outputListener = onOutput,
                    exitListener = onExit,
                )
            }
            return PtySession(
                command = command,
                envp = envp,
                onOutput = onOutput,
                onExit = onExit,
            )
        }

        fun destroy() {
            runCatching {
                Shizuku.removeRequestPermissionResultListener(permissionListener)
            }.onFailure {
                Log.w(TAG, "Failed to unregister Shizuku permission listener", it)
            }
            ShizukuPtySession.release(activity)
        }
    }
}
