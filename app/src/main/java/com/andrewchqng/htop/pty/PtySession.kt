package com.andrewchqng.htop.pty

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

class PtySession(
    private val command: String,
    private val envp: Array<String>?,
    private val onOutput: (ByteArray, Int) -> Unit,
    private val onExit: (Int) -> Unit,
) : TerminalSession {
    private val masterFd = AtomicInteger(-1)
    private val wakeFd = AtomicInteger(-1)
    private val childPid = AtomicInteger(-1)
    private val closed = AtomicBoolean(false)
    private val exited = AtomicBoolean(false)
    private val exitReported = AtomicBoolean(false)
    private val fdUsers = AtomicInteger(1)
    private val fdLock = ReentrantReadWriteLock()
    private val pauseLock = Object()
    private val signalLock = Any()
    private val writer = QueuedFdWriter("htop-pty-write")

    @Volatile
    private var paused = false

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
        wakeFd.set(PtyNative.createWakeFd().takeIf { it >= 0 } ?: -1)
        childPid.set(pid)

        fdUsers.incrementAndGet()
        val reader = Thread({
            try {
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
                    val n = fdLock.read {
                        val activeFd = masterFd.get()
                        if (activeFd < 0 || closed.get()) {
                            0
                        } else {
                            PtyNative.readFdInterruptible(activeFd, wakeFd.get(), buffer, 0, buffer.size)
                        }
                    }
                    if (n > 0) {
                        onOutput(buffer, n)
                    } else {
                        break
                    }
                }
            } finally {
                releaseFdUser()
            }
        }, "htop-pty-read").apply {
            isDaemon = true
            start()
        }

        Thread({
            val status = PtyNative.waitFor(pid)
            exited.set(true)
            childPid.set(-1)
            synchronized(pauseLock) {
                paused = false
                pauseLock.notifyAll()
            }
            try {
                reader.join(150)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            close()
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
        if (!closed.get()) {
            writer.write(bytes) { copy ->
                fdLock.read {
                    val fd = masterFd.get()
                    if (fd >= 0 && !closed.get()) {
                        PtyNative.writeFd(fd, copy, 0, copy.size)
                    }
                }
            }
        }
    }

    override fun resize(rows: Int, cols: Int, xpixel: Int, ypixel: Int) {
        if (closed.get() || rows <= 0 || cols <= 0) {
            return
        }
        fdLock.read {
            val fd = masterFd.get()
            if (fd >= 0 && !closed.get()) {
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
        synchronized(signalLock) {
            val pid = childPid.get()
            if (pid > 0 && !closed.get() && !exited.get()) {
                PtyNative.sendSignal(pid, if (paused) PtyNative.SIGSTOP else PtyNative.SIGCONT)
            }
        }
    }

    override fun isRunning(): Boolean = !closed.get() && !exited.get() && !exitReported.get() && childPid.get() > 0

    override fun close() {
        if (!closed.compareAndSet(false, true)) {
            return
        }
        synchronized(pauseLock) {
            paused = false
            pauseLock.notifyAll()
        }
        val wFd = wakeFd.get()
        if (wFd >= 0) {
            PtyNative.signalWakeFd(wFd)
        }
        val pid = synchronized(signalLock) {
            val p = childPid.get()
            if (p > 0 && !exited.get()) {
                PtyNative.sendSignal(p, PtyNative.SIGHUP)
                PtyNative.sendSignal(p, PtyNative.SIGTERM)
                PtyNative.sendSignal(p, PtyNative.SIGCONT)
                p
            } else {
                -1
            }
        }
        if (pid > 0) {
            Thread({
                try {
                    Thread.sleep(300)
                } catch (_: InterruptedException) {
                    return@Thread
                }
                if (childPid.get() == pid && !exited.get()) {
                    PtyNative.sendSignal(pid, PtyNative.SIGKILL)
                }
            }, "htop-pty-kill").apply {
                isDaemon = true
                start()
            }
        }
        writer.shutdownNow()
        releaseFdUser()
    }

    private fun releaseFdUser() {
        if (fdUsers.decrementAndGet() == 0) {
            fdLock.write {
                val fd = masterFd.getAndSet(-1)
                if (fd >= 0) {
                    PtyNative.closeFd(fd)
                }
                val wFd = wakeFd.getAndSet(-1)
                if (wFd >= 0) {
                    PtyNative.closeFd(wFd)
                }
            }
        }
    }
}
