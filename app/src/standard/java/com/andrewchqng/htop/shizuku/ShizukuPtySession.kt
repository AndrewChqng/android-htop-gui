package com.andrewchqng.htop.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.IBinder
import android.os.ParcelFileDescriptor
import com.andrewchqng.htop.pty.PtyNative
import com.andrewchqng.htop.pty.TerminalSession
import rikka.shizuku.Shizuku
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class ShizukuPtySession(
    context: Context,
    private val command: String,
    private val envp: Array<String>?,
    private val outputListener: (ByteArray, Int) -> Unit,
    private val exitListener: (Int) -> Unit,
) : TerminalSession {

    private val appContext = context.applicationContext
    private val closed = AtomicBoolean(false)
    private val exitReported = AtomicBoolean(false)
    private val sizeLock = Any()
    private val pauseLock = Object()
    private val stdinWriteFd = AtomicInteger(-1)
    private val stdoutReadFd = AtomicInteger(-1)

    @Volatile
    private var paused = false

    @Volatile
    private var localWriter: ExecutorService? = null

    private var latestRows = 24
    private var latestCols = 80
    private var latestXPixel = 0
    private var latestYPixel = 0

    private val aidlCallback = object : IShizukuPtyCallback.Stub() {
        override fun onExit(exitCode: Int) {
            closeLocalFds()
            reportExitOnce(exitCode)
        }
    }

    override fun start(rows: Int, cols: Int, xpixel: Int, ypixel: Int): Boolean {
        synchronized(sizeLock) {
            latestRows = rows.coerceAtLeast(1)
            latestCols = cols.coerceAtLeast(1)
            latestXPixel = xpixel.coerceAtLeast(0)
            latestYPixel = ypixel.coerceAtLeast(0)
        }
        if (!ShizukuHelper.isRunning() || !PtyNative.ensureLoaded()) {
            return false
        }
        startWithSharedConnection(appContext, this)
        return true
    }

    private fun startOnService(svc: IShizukuPtyService) {
        if (closed.get()) {
            return
        }
        val r: Int
        val c: Int
        val xp: Int
        val yp: Int
        synchronized(sizeLock) {
            r = latestRows
            c = latestCols
            xp = latestXPixel
            yp = latestYPixel
        }

        val stdinPipe = runCatching { ParcelFileDescriptor.createPipe() }.getOrNull() ?: run {
            reportExitOnce(-1)
            return
        }
        val stdoutPipe = runCatching { ParcelFileDescriptor.createPipe() }.getOrNull() ?: run {
            runCatching { stdinPipe[0].close() }
            runCatching { stdinPipe[1].close() }
            reportExitOnce(-1)
            return
        }

        val started = try {
            svc.start(
                command,
                envp,
                r,
                c,
                xp,
                yp,
                stdinPipe[0],
                stdoutPipe[1],
                aidlCallback,
            )
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { stdinPipe[0].close() }
            runCatching { stdoutPipe[1].close() }
        }

        if (!started || closed.get()) {
            runCatching { stdinPipe[1].close() }
            runCatching { stdoutPipe[0].close() }
            if (started) {
                runCatching { svc.stopSession() }
            }
            reportExitOnce(-1)
            return
        }

        val inFd = runCatching { stdinPipe[1].detachFd() }.getOrElse { -1 }
        val outFd = runCatching { stdoutPipe[0].detachFd() }.getOrElse { -1 }
        if (inFd < 0 || outFd < 0) {
            if (inFd >= 0) PtyNative.closeFd(inFd)
            if (outFd >= 0) PtyNative.closeFd(outFd)
            runCatching { svc.stopSession() }
            reportExitOnce(-1)
            return
        }

        stdinWriteFd.set(inFd)
        stdoutReadFd.set(outFd)
        localWriter = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "htop-shz-local-write").apply { isDaemon = true }
        }

        Thread({
            val buffer = ByteArray(8192)
            while (!closed.get()) {
                synchronized(pauseLock) {
                    while (paused && !closed.get() && stdoutReadFd.get() >= 0) {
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
                val fd = stdoutReadFd.get()
                if (fd < 0) {
                    break
                }
                val n = PtyNative.readFd(fd, buffer, 0, buffer.size)
                if (n > 0) {
                    outputListener(buffer, n)
                } else {
                    break
                }
            }
            closeAtomicFd(stdoutReadFd)
        }, "htop-shz-local-read").apply {
            isDaemon = true
            start()
        }
    }

    override fun write(bytes: ByteArray) {
        if (closed.get() || bytes.isEmpty()) {
            return
        }
        val writer = localWriter ?: return
        if (writer.isShutdown) {
            return
        }
        val copy = bytes.copyOf()
        try {
            writer.execute {
                val fd = stdinWriteFd.get()
                if (fd >= 0 && !closed.get()) {
                    PtyNative.writeFd(fd, copy, 0, copy.size)
                }
            }
        } catch (_: Exception) {
            // Executor already shutting down
        }
    }

    override fun resize(rows: Int, cols: Int, xpixel: Int, ypixel: Int) {
        if (closed.get() || rows <= 0 || cols <= 0) {
            return
        }
        synchronized(sizeLock) {
            latestRows = rows
            latestCols = cols
            latestXPixel = xpixel
            latestYPixel = ypixel
        }
        ipcExecutor.execute {
            if (closed.get() || activeSession !== this) return@execute
            val svc = sharedService ?: return@execute
            runCatching { svc.resize(rows, cols, xpixel, ypixel) }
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
        ipcExecutor.execute {
            if (closed.get() || activeSession !== this) return@execute
            val svc = sharedService ?: return@execute
            runCatching { svc.setPaused(paused) }
        }
    }

    override fun isRunning(): Boolean = !closed.get() && !exitReported.get()

    override fun close() {
        if (!closed.compareAndSet(false, true)) {
            return
        }
        closeLocalFds()
        ipcExecutor.execute {
            if (activeSession === this) {
                activeSession = null
                runCatching { sharedService?.stopSession() }
            }
        }
    }

    private fun closeLocalFds() {
        synchronized(pauseLock) {
            paused = false
            pauseLock.notifyAll()
        }
        closeAtomicFd(stdinWriteFd)
        closeAtomicFd(stdoutReadFd)
        localWriter?.shutdownNow()
    }

    private fun closeAtomicFd(slot: AtomicInteger) {
        val fd = slot.getAndSet(-1)
        if (fd >= 0) {
            PtyNative.closeFd(fd)
        }
    }

    private fun reportExitOnce(code: Int) {
        if (!closed.get() && exitReported.compareAndSet(false, true)) {
            exitListener(code)
        }
    }

    companion object {
        private val ipcExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "htop-shizuku-ipc").apply { isDaemon = true }
        }

        @Volatile
        private var activeSession: ShizukuPtySession? = null

        @Volatile
        private var sharedService: IShizukuPtyService? = null

        @Volatile
        private var bindingInProgress = false

        @Volatile
        private var cachedArgs: Shizuku.UserServiceArgs? = null

        private val sharedConnection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                bindingInProgress = false
                val svc = IShizukuPtyService.Stub.asInterface(binder)
                sharedService = svc
                ipcExecutor.execute {
                    val session = activeSession
                    if (session != null && !session.closed.get()) {
                        if (svc != null) {
                            session.startOnService(svc)
                        } else {
                            session.reportExitOnce(-1)
                        }
                    }
                }
            }

            override fun onServiceDisconnected(name: ComponentName) {
                bindingInProgress = false
                sharedService = null
                ipcExecutor.execute {
                    activeSession?.let { s ->
                        s.closeLocalFds()
                        s.reportExitOnce(-1)
                    }
                }
            }
        }

        private fun getArgs(appContext: Context): Shizuku.UserServiceArgs {
            cachedArgs?.let { return it }
            return Shizuku.UserServiceArgs(
                ComponentName(appContext, ShizukuPtyService::class.java),
            )
                .daemon(false)
                .processNameSuffix("htoppty")
                .debuggable(false)
                .version(6)
                .also { cachedArgs = it }
        }

        private fun startWithSharedConnection(appContext: Context, session: ShizukuPtySession) {
            val args = getArgs(appContext)
            ipcExecutor.execute {
                activeSession = session
                val existing = sharedService
                if (existing != null && existing.asBinder().isBinderAlive) {
                    session.startOnService(existing)
                    return@execute
                }
                sharedService = null
                if (!bindingInProgress) {
                    bindingInProgress = true
                    try {
                        Shizuku.bindUserService(args, sharedConnection)
                    } catch (_: Throwable) {
                        bindingInProgress = false
                        session.reportExitOnce(-1)
                    }
                }
            }
        }

        fun release(context: Context) {
            val appContext = context.applicationContext
            val args = getArgs(appContext)
            ipcExecutor.execute {
                activeSession = null
                val svc = sharedService
                sharedService = null
                bindingInProgress = false
                runCatching { svc?.stopSession() }
                runCatching { Shizuku.unbindUserService(args, sharedConnection, true) }
            }
        }
    }
}
