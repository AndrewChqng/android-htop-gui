package com.andrewchqng.htop.pty

import android.os.Build
import android.os.SystemClock
import java.util.concurrent.TimeUnit

object RootCmdlineReader {
    private const val TIMEOUT_MS = 400L

    fun read(pid: Int): String? {
        if (pid <= 0) {
            return null
        }
        return runCatching {
            val cmd =
                "if [ -r /proc/$pid/cmdline ]; then tr '\\000' ' ' < /proc/$pid/cmdline; " +
                    "elif [ -r /proc/$pid/comm ]; then cat /proc/$pid/comm; fi"
            val suResolveAndRun =
                "export PATH=\"${HtopCommandBuilder.EXTENDED_PATH}:\${PATH}\"; " +
                    "SU=\$(command -v su 2>/dev/null); " +
                    "if [ -z \"\$SU\" ]; then " +
                    "for p in /product/bin/su /debug_ramdisk/su /system/bin/su /system/xbin/su /sbin/su /su/bin/su; do " +
                    "if [ -x \"\$p\" ]; then SU=\"\$p\"; break; fi; " +
                    "done; " +
                    "fi; " +
                    "[ -n \"\$SU\" ] || exit 126; " +
                    "exec \"\$SU\" -c ${HtopCommandBuilder.shellQuoteSingle(cmd)}"
            val pb = ProcessBuilder("/system/bin/sh", "-c", suResolveAndRun)
            pb.redirectErrorStream(false)
            val proc = pb.start()
            val outputHolder = arrayOf("")
            val reader = Thread {
                outputHolder[0] = runCatching {
                    val r = proc.inputStream.bufferedReader(Charsets.UTF_8)
                    try {
                        val buf = CharArray(8192)
                        val sb = StringBuilder()
                        var total = 0
                        while (total < buf.size) {
                            val n = r.read(buf, 0, buf.size - total)
                            if (n <= 0) break
                            sb.append(buf, 0, n)
                            total += n
                        }
                        sb.toString().trim()
                    } finally {
                        runCatching { r.close() }
                    }
                }.getOrDefault("")
            }.apply {
                isDaemon = true
                start()
            }
            val finished = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                proc.waitFor(TIMEOUT_MS, TimeUnit.MILLISECONDS)
            } else {
                val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MS
                var done = false
                while (SystemClock.elapsedRealtime() < deadline) {
                    try {
                        proc.exitValue()
                        done = true
                        break
                    } catch (_: IllegalThreadStateException) {
                        Thread.sleep(20)
                    }
                }
                done
            }
            if (!finished) {
                proc.destroy()
                return@runCatching null
            }
            reader.join(100)
            outputHolder[0].takeIf { it.isNotEmpty() }
        }.getOrNull()
    }
}
