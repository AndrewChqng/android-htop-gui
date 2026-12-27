package com.andrewchqng.htop.pty

import java.util.concurrent.atomic.AtomicBoolean

internal object ChildProcessKiller {
    const val SIGKILL_TIMEOUT_MS = 300L

    fun scheduleGracefulKill(
        pid: Int,
        exited: AtomicBoolean,
        exitMonitor: Object,
        threadName: String,
        isStillActive: () -> Boolean = { true },
    ) {
        if (pid <= 0) {
            return
        }
        PtyNative.sendSignal(pid, PtyNative.SIGHUP)
        PtyNative.sendSignal(pid, PtyNative.SIGTERM)
        PtyNative.sendSignal(pid, PtyNative.SIGCONT)
        Thread({
            val deadline = System.nanoTime() + SIGKILL_TIMEOUT_MS * 1_000_000L
            synchronized(exitMonitor) {
                while (!exited.get() && isStillActive()) {
                    val remainingMs = (deadline - System.nanoTime()) / 1_000_000L
                    if (remainingMs <= 0L) {
                        break
                    }
                    try {
                        exitMonitor.wait(remainingMs)
                    } catch (_: InterruptedException) {
                        return@Thread
                    }
                }
            }
            if (!exited.get() && isStillActive()) {
                PtyNative.sendSignal(pid, PtyNative.SIGKILL)
            }
        }, threadName).apply {
            isDaemon = true
            start()
        }
    }
}
