package com.andrewchqng.htop.pty

import android.app.Activity
import android.content.pm.PackageManager
import android.widget.Button
import android.widget.LinearLayout
import com.andrewchqng.htop.R
import com.andrewchqng.htop.shizuku.ShizukuHelper
import com.andrewchqng.htop.shizuku.ShizukuPtySession
import rikka.shizuku.Shizuku
import java.io.File

object BackendFlavor {

    private const val SHIZUKU_REQ_CODE = 4201

    fun menuOptions(context: android.content.Context): List<Pair<ExecutionBackend, String>> = listOf(
        ExecutionBackend.ROOT to context.getString(R.string.backend_root_option),
        ExecutionBackend.SHIZUKU to context.getString(R.string.backend_shizuku_option),
        ExecutionBackend.NON_ROOT to context.getString(R.string.backend_user_option),
    )

    fun displayName(context: android.content.Context, backend: ExecutionBackend): String = when (backend) {
        ExecutionBackend.ROOT -> context.getString(R.string.backend_root_name)
        ExecutionBackend.SHIZUKU -> context.getString(R.string.backend_shizuku_name)
        ExecutionBackend.NON_ROOT -> context.getString(R.string.backend_user_name)
    }

    fun badgeColors(backend: ExecutionBackend): Triple<Int, Int, Int> = when (backend) {
        ExecutionBackend.ROOT -> Triple(0xFF21262D.toInt(), 0xFF30363D.toInt(), 0xFFE6EDF3.toInt())
        ExecutionBackend.SHIZUKU -> Triple(0xFF132F38.toInt(), 0xFF22D3EE.toInt(), 0xFF67E8F9.toInt())
        ExecutionBackend.NON_ROOT -> Triple(0xFF2B2313.toInt(), 0xFFD29922.toInt(), 0xFFFACC15.toInt())
    }

    fun parseBackendExtra(raw: String?): ExecutionBackend? = when (raw?.lowercase()) {
        "root" -> ExecutionBackend.ROOT
        "shizuku", "shz" -> ExecutionBackend.SHIZUKU
        "non_root", "non-root", "user" -> ExecutionBackend.NON_ROOT
        else -> null
    }

    fun configPaths(filesDir: File, backend: ExecutionBackend): Pair<String, String> =
        if (backend == ExecutionBackend.SHIZUKU) {
            "/data/local/tmp/.android-htop-config" to "/data/local/tmp"
        } else {
            File(filesDir, "config").apply { mkdirs() }.absolutePath to filesDir.absolutePath
        }

    fun addExtraBannerButtons(
        row: LinearLayout,
        makeButton: (String, () -> Unit) -> Button,
        onSelect: (ExecutionBackend) -> Unit,
    ) {
        row.addView(makeButton(row.context.getString(R.string.btn_use_shizuku)) {
            onSelect(ExecutionBackend.SHIZUKU)
        })
    }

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

        private val binderListener = Shizuku.OnBinderReceivedListener {
            // Binder became available while activity is alive
        }

        fun register() {
            runCatching {
                Shizuku.addRequestPermissionResultListener(permissionListener)
                Shizuku.addBinderReceivedListener(binderListener)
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
                    onBanner(activity.getString(R.string.banner_shizuku_permission_failed, modeLabel))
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
                Shizuku.removeBinderReceivedListener(binderListener)
            }
            ShizukuPtySession.release(activity)
        }
    }
}
