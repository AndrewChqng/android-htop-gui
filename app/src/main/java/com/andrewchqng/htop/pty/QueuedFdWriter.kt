package com.andrewchqng.htop.pty

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

internal class QueuedFdWriter(threadName: String) {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, threadName).apply { isDaemon = true }
    }

    fun write(bytes: ByteArray, fd: () -> Int, isClosed: () -> Boolean) {
        if (bytes.isEmpty() || executor.isShutdown) {
            return
        }
        val copy = bytes.copyOf()
        try {
            executor.execute {
                val targetFd = fd()
                if (targetFd >= 0 && !isClosed()) {
                    PtyNative.writeFd(targetFd, copy, 0, copy.size)
                }
            }
        } catch (_: RejectedExecutionException) {
            // The session may close between checking the executor and enqueuing the write.
        }
    }

    fun shutdown() {
        executor.shutdown()
    }

    fun shutdownNow() {
        executor.shutdownNow()
    }
}
