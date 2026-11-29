package com.andrewchqng.htop.shizuku

import android.content.Context
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.RemoteException
import android.util.Log
import androidx.annotation.Keep
import com.andrewchqng.htop.pty.PtyNative
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.exitProcess

@Keep
class ShizukuPtyService : IShizukuPtyService.Stub {

    private class SessionHandle(
        masterFd: Int,
        val pid: Int,
        stdinFd: Int,
        stdoutFd: Int,
    ) {
        val masterFd = AtomicInteger(masterFd)
        val stdinFd = AtomicInteger(stdinFd)
        val stdoutFd = AtomicInteger(stdoutFd)
        val closed = AtomicBoolean(false)

        fun closeFd(slot: AtomicInteger) {
            val fd = slot.getAndSet(-1)
            if (fd >= 0) {
                PtyNative.closeFd(fd)
            }
        }

        fun terminate(signalChild: Boolean) {
            if (!closed.compareAndSet(false, true)) {
                return
            }
            if (signalChild && pid > 0) {
                PtyNative.sendSignal(pid, SIGHUP)
                PtyNative.sendSignal(pid, SIGTERM)
                PtyNative.sendSignal(pid, SIGCONT)
            }
            closeFd(masterFd)
            closeFd(stdinFd)
            closeFd(stdoutFd)
        }
    }

    private val nativeLibDir: String?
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
            stopSession()
            exitProcess(0)
        }
        runCatching { binder.linkToDeath(deathRecipient, 0) }
        activeCallbackBinder = binder
        activeDeathRecipient = deathRecipient

        val handle = SessionHandle(
            masterFd = ids[0],
            pid = ids[1],
            stdinFd = inFd,
            stdoutFd = outFd,
        )
        activeSession = handle

        val outBridge = Thread({
            val mFd = handle.masterFd.get()
            val oFd = handle.stdoutFd.get()
            if (mFd >= 0 && oFd >= 0) {
                PtyNative.bridgeFd(mFd, oFd)
            }
            handle.closeFd(handle.stdoutFd)
        }, "htop-shz-out").apply {
            isDaemon = true
            start()
        }

        Thread({
            val iFd = handle.stdinFd.get()
            val mFd = handle.masterFd.get()
            if (iFd >= 0 && mFd >= 0) {
                PtyNative.bridgeFd(iFd, mFd)
            }
            handle.closeFd(handle.stdinFd)
        }, "htop-shz-in").apply {
            isDaemon = true
            start()
        }

        Thread({
            val status = PtyNative.waitFor(handle.pid)
            try {
                outBridge.join(150)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            handle.terminate(signalChild = false)
            if (!stopRequested && activeSession === handle) {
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
        val fd = activeSession?.masterFd?.get() ?: -1
        if (fd >= 0 && rows > 0 && cols > 0) {
            PtyNative.setWindowSize(fd, rows, cols, xpixel, ypixel)
        }
    }

    override fun setPaused(paused: Boolean) {
        val pid = activeSession?.pid ?: -1
        if (pid > 0) {
            PtyNative.sendSignal(pid, if (paused) SIGSTOP else SIGCONT)
        }
    }

    @Synchronized
    override fun stopSession() {
        stopRequested = true
        val binder = activeCallbackBinder
        val dr = activeDeathRecipient
        if (binder != null && dr != null) {
            runCatching { binder.unlinkToDeath(dr, 0) }
        }
        activeCallbackBinder = null
        activeDeathRecipient = null
        activeSession?.terminate(signalChild = true)
        activeSession = null
    }

    override fun getUid(): Int = Process.myUid()

    @Synchronized
    override fun destroy() {
        stopSession()
        exitProcess(0)
    }

    companion object {
        private const val TAG = "ShizukuPtyService"
        private const val SIGHUP = 1
        private const val SIGTERM = 15
        private const val SIGCONT = 18
        private const val SIGSTOP = 19
    }
}
