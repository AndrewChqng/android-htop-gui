package com.andrewchqng.htop.shizuku

import android.content.Context
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import android.util.Log
import androidx.annotation.Keep
import com.andrewchqng.htop.pty.ChildProcessKiller
import com.andrewchqng.htop.pty.PtyNative
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write
import kotlin.system.exitProcess

@Keep
class ShizukuPtyService : IShizukuPtyService.Stub {

    private class SessionHandle(
        masterFd: Int,
        val pid: Int,
        stdinFd: Int,
        stdoutFd: Int,
        wakeFd: Int,
    ) {
        val masterFd = AtomicInteger(masterFd)
        val stdinFd = AtomicInteger(stdinFd)
        val stdoutFd = AtomicInteger(stdoutFd)
        val wakeFd = AtomicInteger(wakeFd)
        val closed = AtomicBoolean(false)
        val fdUsers = AtomicInteger(1)
        val fdLock = ReentrantReadWriteLock()

        val exited = AtomicBoolean(false)
        val exitMonitor = Object()

        fun addFdUser() {
            fdUsers.incrementAndGet()
        }

        fun releaseFdUser() {
            if (fdUsers.decrementAndGet() == 0) {
                fdLock.write {
                    closeAtomicFd(masterFd)
                    closeAtomicFd(stdinFd)
                    closeAtomicFd(stdoutFd)
                    closeAtomicFd(wakeFd)
                }
            }
        }

        private fun closeAtomicFd(slot: AtomicInteger) {
            val fd = slot.getAndSet(-1)
            if (fd >= 0) {
                PtyNative.closeFd(fd)
            }
        }

        fun terminate(signalChild: Boolean) {
            if (!closed.compareAndSet(false, true)) {
                return
            }
            val wFd = wakeFd.get()
            if (wFd >= 0) {
                PtyNative.signalWakeFd(wFd)
            }
            if (signalChild && pid > 0) {
                ChildProcessKiller.scheduleGracefulKill(
                    pid = pid,
                    exited = exited,
                    exitMonitor = exitMonitor,
                    threadName = "htop-shz-kill",
                )
            }
            releaseFdUser()
        }
    }

    private val nativeLibDir: String?
    @Volatile
    private var activeSession: SessionHandle? = null
    private var activeCallbackBinder: IBinder? = null
    private var activeDeathRecipient: IBinder.DeathRecipient? = null

    @Volatile
    private var stopRequested = false

    constructor() : super() {
        nativeLibDir = null
    }

    @Keep
    constructor(context: Context) : super() {
        nativeLibDir = context.applicationInfo?.nativeLibraryDir
    }

    @Synchronized
    override fun start(
        command: String,
        envp: Array<String>?,
        rows: Int,
        cols: Int,
        xpixel: Int,
        ypixel: Int,
        stdinRead: ParcelFileDescriptor?,
        stdoutWrite: ParcelFileDescriptor?,
        callback: IShizukuPtyCallback?,
    ): Boolean {
        stopSession()
        if (callback == null || stdinRead == null || stdoutWrite == null) {
            runCatching { stdinRead?.close() }
            runCatching { stdoutWrite?.close() }
            return false
        }

        val inFd = runCatching { stdinRead.detachFd() }.getOrElse { -1 }
        val outFd = runCatching { stdoutWrite.detachFd() }.getOrElse { -1 }
        if (inFd < 0 || outFd < 0) {
            if (inFd >= 0) PtyNative.closeFd(inFd)
            if (outFd >= 0) PtyNative.closeFd(outFd)
            return false
        }

        if (!PtyNative.ensureLoaded(nativeLibDir)) {
            Log.e(TAG, "Failed to load libhtoppty.so inside Shizuku UserService")
            PtyNative.closeFd(inFd)
            PtyNative.closeFd(outFd)
            return false
        }

        val ids = PtyNative.openPty(command, envp, rows, cols, xpixel, ypixel)
        if (ids == null || ids.size < 2 || ids[0] < 0 || ids[1] <= 0) {
            if (ids != null && ids.isNotEmpty() && ids[0] >= 0) {
                PtyNative.closeFd(ids[0])
            }
            PtyNative.closeFd(inFd)
            PtyNative.closeFd(outFd)
            return false
        }

        stopRequested = false
        val binder = callback.asBinder()
        val deathRecipient = IBinder.DeathRecipient {
            stopSessionAndWaitForKill()
            exitProcess(0)
        }
        runCatching { binder.linkToDeath(deathRecipient, 0) }
        activeCallbackBinder = binder
        activeDeathRecipient = deathRecipient

        val wakeFd = PtyNative.createWakeFd().takeIf { it >= 0 } ?: -1
        val handle = SessionHandle(
            masterFd = ids[0],
            pid = ids[1],
            stdinFd = inFd,
            stdoutFd = outFd,
            wakeFd = wakeFd,
        )
        activeSession = handle

        handle.addFdUser()
        val outBridge = Thread({
            try {
                handle.fdLock.read {
                    val mFd = handle.masterFd.get()
                    val oFd = handle.stdoutFd.get()
                    if (mFd >= 0 && oFd >= 0 && !handle.closed.get()) {
                        PtyNative.bridgeFdInterruptible(mFd, oFd, handle.wakeFd.get())
                    }
                }
            } finally {
                handle.releaseFdUser()
            }
        }, "htop-shz-out").apply {
            isDaemon = true
            start()
        }

        handle.addFdUser()
        Thread({
            try {
                handle.fdLock.read {
                    val iFd = handle.stdinFd.get()
                    val mFd = handle.masterFd.get()
                    if (iFd >= 0 && mFd >= 0 && !handle.closed.get()) {
                        PtyNative.bridgeFdInterruptible(iFd, mFd, handle.wakeFd.get())
                    }
                }
            } finally {
                handle.releaseFdUser()
            }
        }, "htop-shz-in").apply {
            isDaemon = true
            start()
        }

        Thread({
            val status = PtyNative.waitFor(handle.pid)
            handle.exited.set(true)
            synchronized(handle.exitMonitor) {
                handle.exitMonitor.notifyAll()
            }
            try {
                outBridge.join(150)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            handle.terminate(signalChild = false)
            val shouldReport = synchronized(this@ShizukuPtyService) {
                val isActive = activeSession === handle
                if (isActive) {
                    activeSession = null
                }
                !stopRequested && isActive
            }
            if (shouldReport) {
                try {
                    callback.onExit(status)
                } catch (_: RemoteException) {
                    // Client already disconnected
                }
            }
        }, "htop-shz-wait").apply {
            isDaemon = true
            start()
        }

        return true
    }

    override fun resize(rows: Int, cols: Int, xpixel: Int, ypixel: Int) {
        val handle = activeSession ?: return
        if (rows <= 0 || cols <= 0) {
            return
        }
        handle.fdLock.read {
            val fd = handle.masterFd.get()
            if (fd >= 0 && !handle.closed.get()) {
                PtyNative.setWindowSize(fd, rows, cols, xpixel, ypixel)
            }
        }
    }

    override fun setPaused(paused: Boolean) {
        val handle = activeSession ?: return
        if (handle.pid <= 0 || handle.closed.get() || handle.exited.get()) {
            return
        }
        PtyNative.sendSignal(handle.pid, if (paused) PtyNative.SIGSTOP else PtyNative.SIGCONT)
    }

    @Synchronized
    override fun stopSession() {
        stopSessionInternal()
    }

    @Synchronized
    private fun stopSessionInternal(): SessionHandle? {
        stopRequested = true
        val binder = activeCallbackBinder
        val dr = activeDeathRecipient
        if (binder != null && dr != null) {
            runCatching { binder.unlinkToDeath(dr, 0) }
        }
        activeCallbackBinder = null
        activeDeathRecipient = null
        val handle = activeSession
        activeSession = null
        handle?.terminate(signalChild = true)
        return handle
    }

    private fun stopSessionAndWaitForKill() {
        val handle = stopSessionInternal() ?: return
        if (handle.pid <= 0 || handle.exited.get()) {
            return
        }
        val deadline = System.nanoTime() + ChildProcessKiller.SIGKILL_TIMEOUT_MS * 1_000_000L
        synchronized(handle.exitMonitor) {
            while (!handle.exited.get()) {
                val remainingMs = (deadline - System.nanoTime()) / 1_000_000L
                if (remainingMs <= 0L) {
                    break
                }
                try {
                    handle.exitMonitor.wait(remainingMs)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    break
                }
            }
        }
        if (!handle.exited.get()) {
            PtyNative.sendSignal(handle.pid, PtyNative.SIGKILL)
        }
    }

    override fun readProcessCommand(pid: Int): String? {
        if (pid <= 0) {
            return null
        }
        val buf = ByteArray(8192)
        val cmdline = runCatching {
            val n = readProcBytes("/proc/$pid/cmdline", buf)
            if (n > 0) {
                String(buf, 0, n, Charsets.UTF_8)
                    .replace('\u0000', ' ')
                    .trim()
                    .takeIf { it.isNotEmpty() }
            } else {
                null
            }
        }.getOrNull()
        if (cmdline != null) {
            return cmdline
        }
        return runCatching {
            val n = readProcBytes("/proc/$pid/comm", buf)
            if (n > 0) {
                String(buf, 0, n, Charsets.UTF_8).trim().takeIf { it.isNotEmpty() }
            } else {
                null
            }
        }.getOrNull()
    }

    private fun readProcBytes(path: String, buf: ByteArray): Int {
        val fis = FileInputStream(path)
        return try {
            fis.read(buf)
        } finally {
            runCatching { fis.close() }
        }
    }

    @Synchronized
    override fun destroy() {
        stopSessionAndWaitForKill()
        exitProcess(0)
    }

    companion object {
        private const val TAG = "ShizukuPtyService"
    }
}
