package com.andrewchqng.htop.pty

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class PtySession(
    private val command: String,
    private val envp: Array<String>?,
    private val onOutput: (ByteArray, Int) -> Unit,
    private val onExit: (Int) -> Unit,
) : TerminalSession {
    private val masterFd = AtomicInteger(-1)
    private val childPid = AtomicInteger(-1)
    private val closed = AtomicBoolean(false)
    private val exitReported = AtomicBoolean(false)
    private val fdLock = Any()
    private val pauseLock = Object()

    @Volatile
    private var paused = false

    @Volatile
    private var writerExecutor: ExecutorService? = null

    @Volatile
    private var readerThread: Thread? = null

    override fun start(rows: Int, cols: Int, xpixel: Int, ypixel: Int): Boolean {
        val ids = PtyNative.openPty(command, envp, rows, cols, xpixel, ypixel) ?: return false
        if (ids.size < 2 || ids[0] < 0 || ids[1] <= 0) {
            if (ids.isNotEmpty() && ids[0] >= 0) {
                PtyNative.closeFd(ids[0])
            }
            return false
        }

        val fd = ids[0]
        val pid = ids[1]
        masterFd.set(fd)
        childPid.set(pid)

        val writer = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "htop-pty-write").apply { isDaemon = true }
        }
        writerExecutor = writer

        val reader = Thread({
            val buffer = ByteArray(8192)
            while (!closed.get()) {
                synchronized(pauseLock) {
                    while (paused && !closed.get() && masterFd.get() >= 0) {
                        try {
                            pauseLock.wait()
                        } catch (_: InterruptedException) {
                            break
                        }
                    }
                }
                if (closed.get()) {
                    break
                }
                val activeFd = masterFd.get()
                if (activeFd < 0) {
                    break
                }
                val n = PtyNative.readFd(activeFd, buffer, 0, buffer.size)
                if (n > 0) {
                    onOutput(buffer, n)
                } else {
                    break
                }
            }
            closeMasterFd()
        }, "htop-pty-read").apply {
            isDaemon = true
            start()
        }
        readerThread = reader

        Thread({
            val status = PtyNative.waitFor(pid)
            synchronized(pauseLock) {
                paused = false
                pauseLock.notifyAll()
            }
            try {
                reader.join(150)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            closeMasterFd()
            writer.shutdown()
            if (exitReported.compareAndSet(false, true)) {
                onExit(status)
            }
        }, "htop-pty-wait").apply {
            isDaemon = true
            start()
        }

        return true
    }

    override fun write(bytes: ByteArray) {
        if (closed.get() || bytes.isEmpty()) {
            return
        }
        val executor = writerExecutor ?: return
        if (executor.isShutdown) {
            return
        }
        val copy = bytes.copyOf()
        try {
            executor.execute {
                val fd = masterFd.get()
                if (fd >= 0 && !closed.get()) {
                    PtyNative.writeFd(fd, copy, 0, copy.size)
                }
            }
        } catch (_: Exception) {
            // Executor already shutting down during session teardown
        }
    }

    override fun resize(rows: Int, cols: Int, xpixel: Int, ypixel: Int) {
        if (closed.get() || rows <= 0 || cols <= 0) {
            return
        }
        synchronized(fdLock) {
            val fd = masterFd.get()
            if (fd >= 0) {
                PtyNative.setWindowSize(fd, rows, cols, xpixel, ypixel)
            }
        }
    }

    override fun setPaused(paused: Boolean) {
        if (closed.get()) {
            return
        }
        val changed: Boolean
        synchronized(pauseLock) {
            changed = (this.paused != paused)
            this.paused = paused
            if (!paused) {
                pauseLock.notifyAll()
            }
        }
        if (!changed) {
            return
        }
        val pid = childPid.get()
        if (pid > 0) {
            PtyNative.sendSignal(pid, if (paused) SIGSTOP else SIGCONT)
        }
    }

    override fun isRunning(): Boolean = !closed.get() && !exitReported.get() && childPid.get() > 0

    override fun close() {
        if (!closed.compareAndSet(false, true)) {
            return
        }
        synchronized(pauseLock) {
            paused = false
            pauseLock.notifyAll()
        }
        val pid = childPid.get()
        if (pid > 0) {
            PtyNative.sendSignal(pid, SIGHUP)
            PtyNative.sendSignal(pid, SIGTERM)
            PtyNative.sendSignal(pid, SIGCONT)
        }
        closeMasterFd()
        writerExecutor?.shutdownNow()
    }

    private fun closeMasterFd() {
        synchronized(fdLock) {
            val fd = masterFd.getAndSet(-1)
            if (fd >= 0) {
                PtyNative.closeFd(fd)
            }
        }
    }

    companion object {
        private const val SIGHUP = 1
        private const val SIGTERM = 15
        private const val SIGCONT = 18
        private const val SIGSTOP = 19
    }
}
