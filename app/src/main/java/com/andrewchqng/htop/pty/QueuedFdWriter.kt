package com.andrewchqng.htop.pty

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

internal class QueuedFdWriter(threadName: String) {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, threadName).apply { isDaemon = true }
    }

    fun write(bytes: ByteArray, action: (ByteArray) -> Unit) {
        if (bytes.isEmpty() || executor.isShutdown) {
            return
        }
        val copy = bytes.copyOf()
        try {
            executor.execute {
                action(copy)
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
