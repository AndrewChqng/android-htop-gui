package com.andrewchqng.htop.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import com.andrewchqng.htop.pty.PtyNative
import com.andrewchqng.htop.pty.QueuedFdWriter
import com.andrewchqng.htop.pty.TerminalSession
import rikka.shizuku.Shizuku
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

class ShizukuPtySession(
    context: Context,
    private val command: String,
    private val envp: Array<String>?,
    private val outputListener: (ByteArray, Int) -> Unit,
    private val exitListener: (Int) -> Unit,
) : TerminalSession {

    private val appContext = context.applicationContext
    private val closed = AtomicBoolean(false)
    private val localFdsClosed = AtomicBoolean(false)
    private val exitReported = AtomicBoolean(false)
    private val sizeLock = Any()
    private val pauseLock = Object()
    private val fdLock = ReentrantReadWriteLock()
    private val fdUsers = AtomicInteger(1)
    private val stdinWriteFd = AtomicInteger(-1)
    private val stdoutReadFd = AtomicInteger(-1)
    private val wakeFd = AtomicInteger(-1)
    private val localWriter = QueuedFdWriter("htop-shz-local-write")

    @Volatile
    private var paused = false

    @Volatile
    private var readerThread: Thread? = null

    private var latestRows = 24
    private var latestCols = 80
    private var latestXPixel = 0
    private var latestYPixel = 0

    private val aidlCallback = object : IShizukuPtyCallback.Stub() {
        override fun onExit(exitCode: Int) {
            ipcExecutor.execute {
                synchronized(pauseLock) {
                    paused = false
                    pauseLock.notifyAll()
                }
                val reader = readerThread
                if (reader != null && reader.isAlive) {
                    try {
                        reader.join(150)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                    }
                }
                closeLocalFds()
                reportExitOnce(exitCode)
            }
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
            Log.w(TAG, "Cannot start Shizuku session: Shizuku running=${ShizukuHelper.isRunning()}")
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

        val stdinPipe = runCatching { ParcelFileDescriptor.createPipe() }
            .onFailure { Log.e(TAG, "Failed to create stdin pipe", it) }
            .getOrNull() ?: run {
            reportExitOnce(-1)
            return
        }
        val stdoutPipe = runCatching { ParcelFileDescriptor.createPipe() }
            .onFailure { Log.e(TAG, "Failed to create stdout pipe", it) }
            .getOrNull() ?: run {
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
        } catch (t: Throwable) {
            Log.e(TAG, "Shizuku service start() failed", t)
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

        val wake = PtyNative.createWakeFd().takeIf { it >= 0 } ?: -1
        var abortedAfterAttach = false
        fdLock.write {
            stdinWriteFd.set(inFd)
            stdoutReadFd.set(outFd)
            wakeFd.set(wake)
            if (closed.get() || localFdsClosed.get()) {
                abortedAfterAttach = true
                closeAtomicFd(stdinWriteFd)
                closeAtomicFd(stdoutReadFd)
                closeAtomicFd(wakeFd)
            }
        }
        if (abortedAfterAttach) {
            runCatching { svc.stopSession() }
            return
        }

        if (paused) {
            runCatching { svc.setPaused(true) }
        }

        fdUsers.incrementAndGet()
        readerThread = Thread({
            try {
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
                    val n = fdLock.read {
                        val fd = stdoutReadFd.get()
                        if (fd < 0 || closed.get()) {
                            0
                        } else {
                            PtyNative.readFdInterruptible(fd, wakeFd.get(), buffer, 0, buffer.size)
                        }
                    }
                    if (n > 0) {
                        outputListener(buffer, n)
                    } else {
                        break
                    }
                }
            } finally {
                releaseFdUser()
            }
        }, "htop-shz-local-read").apply {
            isDaemon = true
            start()
        }
    }

    override fun write(bytes: ByteArray) {
        if (!closed.get()) {
            localWriter.write(bytes) { copy ->
                fdLock.read {
                    val fd = stdinWriteFd.get()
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

    override fun readProcessCommand(pid: Int): String? {
        if (closed.get() || pid <= 0 || activeSession !== this) {
            return null
        }
        val svc = sharedService ?: return null
        return runCatching { svc.readProcessCommand(pid) }.getOrNull()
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
        if (!localFdsClosed.compareAndSet(false, true)) {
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
        localWriter.shutdownNow()
        releaseFdUser()
    }

    private fun releaseFdUser() {
        if (fdUsers.decrementAndGet() == 0) {
            fdLock.write {
                closeAtomicFd(stdinWriteFd)
                closeAtomicFd(stdoutReadFd)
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

    private fun reportExitOnce(code: Int) {
        if (!closed.get() && exitReported.compareAndSet(false, true)) {
            exitListener(code)
        }
    }

    companion object {
        private const val TAG = "ShizukuPtySession"
        private const val BIND_TIMEOUT_MS = 5000L

        private val ipcExecutor: ScheduledExecutorService =
            Executors.newSingleThreadScheduledExecutor { runnable ->
                Thread(runnable, "htop-shizuku-ipc").apply { isDaemon = true }
            }

        @Volatile
        private var activeSession: ShizukuPtySession? = null
        @Volatile
        private var sharedService: IShizukuPtyService? = null
        private var bindingInProgress = false
        private var bindStartedMs = 0L
        private var bindTimeoutFuture: ScheduledFuture<*>? = null

        @Volatile
        private var cachedArgs: Shizuku.UserServiceArgs? = null

        private val sharedConnection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                val svc = IShizukuPtyService.Stub.asInterface(binder)
                ipcExecutor.execute {
                    bindTimeoutFuture?.cancel(false)
                    bindTimeoutFuture = null
                    bindingInProgress = false
                    sharedService = svc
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
                ipcExecutor.execute {
                    bindTimeoutFuture?.cancel(false)
                    bindTimeoutFuture = null
                    bindingInProgress = false
                    sharedService = null
                    activeSession?.let { s ->
                        s.closeLocalFds()
                        s.reportExitOnce(-1)
                    }
                }
            }
        }

        private fun getArgs(appContext: Context): Shizuku.UserServiceArgs {
            cachedArgs?.let { return it }
            val serviceVersion = runCatching {
                val pkgInfo = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    pkgInfo.longVersionCode.toInt()
                } else {
                    @Suppress("DEPRECATION")
                    pkgInfo.versionCode
                }
            }.getOrDefault(1)
            return Shizuku.UserServiceArgs(
                ComponentName(appContext, ShizukuPtyService::class.java),
            )
                .daemon(false)
                .processNameSuffix("htoppty")
                .debuggable(false)
                .version(serviceVersion)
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
                val now = SystemClock.elapsedRealtime()
                if (bindingInProgress && now - bindStartedMs > BIND_TIMEOUT_MS) {
                    Log.w(TAG, "Previous Shizuku UserService bind timed out; retrying")
                    bindingInProgress = false
                }
                if (!bindingInProgress) {
                    bindingInProgress = true
                    bindStartedMs = now
                    bindTimeoutFuture?.cancel(false)
                    bindTimeoutFuture = ipcExecutor.schedule({
                        if (bindingInProgress && activeSession === session && sharedService == null) {
                            Log.w(TAG, "Shizuku UserService bind timed out")
                            bindingInProgress = false
                            bindTimeoutFuture = null
                            runCatching { Shizuku.unbindUserService(args, sharedConnection, false) }
                            session.reportExitOnce(-1)
                        }
                    }, BIND_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    try {
                        Shizuku.bindUserService(args, sharedConnection)
                    } catch (t: Throwable) {
                        Log.e(TAG, "Shizuku.bindUserService failed", t)
                        bindTimeoutFuture?.cancel(false)
                        bindTimeoutFuture = null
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
                bindTimeoutFuture?.cancel(false)
                bindTimeoutFuture = null
                bindingInProgress = false
                runCatching { svc?.stopSession() }
                runCatching { Shizuku.unbindUserService(args, sharedConnection, true) }
            }
        }
    }
}
