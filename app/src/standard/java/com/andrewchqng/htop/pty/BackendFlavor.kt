package com.andrewchqng.htop.pty

import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import android.widget.Button
import android.widget.LinearLayout
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import com.andrewchqng.htop.R
import com.andrewchqng.htop.shizuku.ShizukuHelper
import com.andrewchqng.htop.shizuku.ShizukuPtySession
import com.andrewchqng.htop.ui.UiTheme
import rikka.shizuku.Shizuku
import java.io.File

object BackendFlavor {

    private const val TAG = "BackendFlavor"
    private const val SHIZUKU_REQ_CODE = 4201

    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.N)
    private fun isShizukuSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N

    fun menuOptions(context: android.content.Context): List<Pair<ExecutionBackend, String>> =
        if (isShizukuSupported()) {
            listOf(
                BackendFlavorCommon.rootOption(context),
                ExecutionBackend.SHIZUKU to context.getString(R.string.backend_shizuku_option),
                BackendFlavorCommon.userOption(context),
            )
        } else {
            listOf(
                BackendFlavorCommon.rootOption(context),
                BackendFlavorCommon.userOption(context),
            )
        }

    fun displayName(context: android.content.Context, backend: ExecutionBackend): String =
        BackendFlavorCommon.commonDisplayName(context, backend)
            ?: context.getString(R.string.backend_shizuku_name)

    fun badgeColors(backend: ExecutionBackend): Triple<Int, Int, Int> =
        BackendFlavorCommon.commonBadgeColors(backend)
            ?: Triple(UiTheme.CYAN_FILL, UiTheme.CYAN_STROKE, UiTheme.CYAN_TEXT)

    fun parseBackendExtra(raw: String?): ExecutionBackend? = when (raw?.lowercase()) {
        "shizuku", "shz" -> if (isShizukuSupported()) ExecutionBackend.SHIZUKU else null
        else -> BackendFlavorCommon.parseCommonBackendExtra(raw)
    }

    fun configPaths(filesDir: File, backend: ExecutionBackend): Pair<String, String> =
        if (isShizukuSupported() && backend == ExecutionBackend.SHIZUKU) {
            "/data/local/tmp/.android-htop-shizuku/config" to "/data/local/tmp/.android-htop-shizuku/home"
        } else {
            BackendFlavorCommon.appConfigPaths(filesDir)
        }

    fun addExtraBannerButtons(
        row: LinearLayout,
        makeButton: (String, String?, () -> Unit) -> Button,
        onSelect: (ExecutionBackend) -> Unit,
    ) {
        if (!isShizukuSupported()) return
        val btn = makeButton(
            row.context.getString(R.string.btn_use_shizuku),
            row.context.getString(R.string.help_banner_use_shizuku),
        ) {
            onSelect(ExecutionBackend.SHIZUKU)
        }
        row.addView(btn)
    }

    fun shizukuBackendOrNull(): ExecutionBackend? =
        if (isShizukuSupported()) ExecutionBackend.SHIZUKU else null

    class SessionHost(
        private val activity: Activity,
        private val onNotice: (String) -> Unit,
        private val onBanner: (String) -> Unit,
        private val onStartBackend: (ExecutionBackend) -> Unit,
    ) : TerminalSessionHost {
        private var pendingShizukuStart = false
        private var permissionListener: Any? = null

        fun register() {
            if (!isShizukuSupported()) return
            permissionListener = Api24Impl.registerPermissionListener(
                activity = activity,
                isPending = { pendingShizukuStart },
                clearPending = { pendingShizukuStart = false },
                onGranted = { onStartBackend(ExecutionBackend.SHIZUKU) },
                onDenied = {
                    onNotice(activity.getString(R.string.notice_shizuku_permission_denied) + "\r\n")
                    onBanner(activity.getString(R.string.banner_shizuku_permission_denied))
                },
            )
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
            if (isShizukuSupported() && backend == ExecutionBackend.SHIZUKU) {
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
            if (!isShizukuSupported()) return
            Api24Impl.unregisterPermissionListener(permissionListener)
            permissionListener = null
            ShizukuPtySession.release(activity)
        }
    }

    @RequiresApi(Build.VERSION_CODES.N)
    private object Api24Impl {
        fun registerPermissionListener(
            activity: Activity,
            isPending: () -> Boolean,
            clearPending: () -> Unit,
            onGranted: () -> Unit,
            onDenied: () -> Unit,
        ): Any {
            val listener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
                if (requestCode == SHIZUKU_REQ_CODE) {
                    activity.runOnUiThread {
                        if (!activity.isDestroyed && !activity.isFinishing && isPending()) {
                            clearPending()
                            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                                onGranted()
                            } else {
                                onDenied()
                            }
                        }
                    }
                }
            }
            runCatching {
                Shizuku.addRequestPermissionResultListener(listener)
            }.onFailure {
                Log.w(TAG, "Failed to register Shizuku permission listener", it)
            }
            return listener
        }

        fun unregisterPermissionListener(listener: Any?) {
            val typed = listener as? Shizuku.OnRequestPermissionResultListener ?: return
            runCatching {
                Shizuku.removeRequestPermissionResultListener(typed)
            }.onFailure {
                Log.w(TAG, "Failed to unregister Shizuku permission listener", it)
            }
        }
    }
}
