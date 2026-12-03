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

    fun menuOptions(): List<Pair<ExecutionBackend, String>> = listOf(
        ExecutionBackend.ROOT to "Root (su)",
        ExecutionBackend.SHIZUKU to "Shizuku",
        ExecutionBackend.NON_ROOT to "Non-Root",
    )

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
    ) {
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
                                onNotice("Shizuku permission denied.\r\n")
                                onBanner("shizuku denied")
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

        fun onSessionReset() {
            pendingShizukuStart = false
        }

        fun createSession(
            backend: ExecutionBackend,
            modeLabel: String,
            command: String,
            envp: Array<String>,
            onOutput: (ByteArray, Int) -> Unit,
            onExit: (Int) -> Unit,
        ): TerminalSession? {
            if (backend == ExecutionBackend.SHIZUKU) {
                if (!ShizukuHelper.isRunning()) {
                    onNotice("Shizuku service is not running. Start Shizuku app first.\r\n")
                    onBanner("$modeLabel (shizuku) unavailable")
                    return null
                }
                if (!ShizukuHelper.isPermissionGranted()) {
                    pendingShizukuStart = true
                    onNotice("Requesting Shizuku permission...\r\n")
                    if (!ShizukuHelper.requestPermission(SHIZUKU_REQ_CODE)) {
                        pendingShizukuStart = false
                        onBanner("$modeLabel (shizuku) permission failed")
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
