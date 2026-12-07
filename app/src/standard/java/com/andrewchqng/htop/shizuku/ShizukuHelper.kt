package com.andrewchqng.htop.shizuku

import android.content.pm.PackageManager
import android.util.Log
import rikka.shizuku.Shizuku

object ShizukuHelper {

    private const val TAG = "ShizukuHelper"

    fun isRunning(): Boolean = try {
        Shizuku.getBinder() != null && Shizuku.pingBinder()
    } catch (t: Throwable) {
        Log.w(TAG, "Shizuku binder check failed", t)
        false
    }

    fun isPermissionGranted(): Boolean = try {
        isRunning() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (t: Throwable) {
        Log.w(TAG, "Shizuku permission check failed", t)
        false
    }

    fun requestPermission(requestCode: Int): Boolean = try {
        if (!isRunning()) {
            false
        } else if (isPermissionGranted()) {
            true
        } else {
            Shizuku.requestPermission(requestCode)
            true
        }
    } catch (t: Throwable) {
        Log.w(TAG, "Shizuku requestPermission failed", t)
        false
    }
}
