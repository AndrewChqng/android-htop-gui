package com.andrewchqng.htop.pty

import android.annotation.SuppressLint
import android.util.Log
import java.io.File

object PtyNative {
    private const val TAG = "PtyNative"

    const val SIGHUP = 1
    const val SIGKILL = 9
    const val SIGTERM = 15
    const val SIGCONT = 18
    const val SIGSTOP = 19

    @Volatile
    private var loaded = false

    init {
        tryLoad(null)
    }

    @Synchronized
    fun ensureLoaded(nativeLibDir: String? = null): Boolean {
        if (loaded) {
            return true
        }
        return tryLoad(nativeLibDir)
    }

    @SuppressLint("UnsafeDynamicallyLoadedCode")
    private fun tryLoad(nativeLibDir: String?): Boolean {
        try {
            System.loadLibrary("htoppty")
            loaded = true
            return true
        } catch (err: UnsatisfiedLinkError) {
            logWarn("System.loadLibrary(htoppty) failed: ${err.message}")
            if (!nativeLibDir.isNullOrBlank()) {
                val soFile = File(nativeLibDir, "libhtoppty.so")
                if (soFile.exists()) {
                    try {
                        System.load(soFile.absolutePath)
                        loaded = true
                        return true
                    } catch (fallbackErr: UnsatisfiedLinkError) {
                        logWarn("System.load(${soFile.absolutePath}) failed: ${fallbackErr.message}")
                    }
                }
            }
        }
        return false
    }

    private fun logWarn(message: String) {
        try {
            Log.w(TAG, message)
        } catch (_: RuntimeException) {
            // Ignored when running inside local JVM unit tests without Android Log stubs.
        }
    }

    @JvmStatic
    external fun openPty(
        cmd: String,
        envp: Array<String>?,
        rows: Int,
        cols: Int,
        xpixel: Int,
        ypixel: Int,
    ): IntArray?

    @JvmStatic
    external fun setWindowSize(
        masterFd: Int,
        rows: Int,
        cols: Int,
        xpixel: Int,
        ypixel: Int,
    ): Int

    @JvmStatic
    external fun readFd(
        fd: Int,
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int

    @JvmStatic
    external fun writeFd(
        fd: Int,
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int

    @JvmStatic
    external fun waitFor(pid: Int): Int

    @JvmStatic
    external fun sendSignal(pid: Int, signal: Int): Int

    @JvmStatic
    external fun bridgeFd(srcFd: Int, dstFd: Int): Int

    @JvmStatic
    external fun closeFd(fd: Int)

    @JvmStatic
    external fun createWakeFd(): Int

    @JvmStatic
    external fun signalWakeFd(wakeFd: Int)

    @JvmStatic
    external fun readFdInterruptible(
        fd: Int,
        wakeFd: Int,
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int

    @JvmStatic
    external fun bridgeFdInterruptible(srcFd: Int, dstFd: Int, wakeFd: Int): Int
}
