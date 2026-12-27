package com.andrewchqng.htop

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import com.andrewchqng.htop.pty.BackendFlavor
import com.andrewchqng.htop.pty.ExecutionBackend
import com.andrewchqng.htop.pty.MonitorMode
import com.andrewchqng.htop.ui.TvOverscanPreset

class AppPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadFontSizeSp(defaultSp: Float): Float = prefs.getFloat(KEY_FONT_SP, defaultSp)

    fun saveFontSizeSp(fontSp: Float) {
        prefs.edit().putFloat(KEY_FONT_SP, fontSp).apply()
    }

    fun loadFontId(): String = prefs.getString(KEY_FONT_ID, "").orEmpty()

    fun saveFontId(fontId: String) {
        prefs.edit().putString(KEY_FONT_ID, fontId).apply()
    }

    fun loadMonitorMode(intent: Intent?, bundledAvailable: Boolean): MonitorMode {
        val saved = runCatching {
            MonitorMode.valueOf(prefs.getString(KEY_MONITOR_MODE, MonitorMode.HTOP.name).orEmpty())
        }.getOrDefault(MonitorMode.HTOP)
        val requested = parseRequestedMode(intent)
        return resolveMonitorMode(requested ?: saved, bundledAvailable)
    }

    fun resolveMonitorMode(candidate: MonitorMode, bundledAvailable: Boolean): MonitorMode =
        Companion.resolveMonitorMode(candidate, bundledAvailable)

    fun hasSavedMonitorMode(): Boolean = prefs.contains(KEY_MONITOR_MODE)

    fun saveMonitorMode(mode: MonitorMode) {
        prefs.edit().putString(KEY_MONITOR_MODE, mode.name).apply()
    }

    fun hasSavedBackend(): Boolean = prefs.contains(KEY_BACKEND)

    fun loadBackend(intent: Intent?): ExecutionBackend {
        val saved = runCatching {
            ExecutionBackend.valueOf(prefs.getString(KEY_BACKEND, ExecutionBackend.ROOT.name).orEmpty())
        }.getOrDefault(ExecutionBackend.ROOT)
        val candidate = parseRequestedBackend(intent) ?: saved
        val shizuku = BackendFlavor.shizukuBackendOrNull()
        return if (shizuku == null && candidate != ExecutionBackend.ROOT && candidate != ExecutionBackend.NON_ROOT) {
            ExecutionBackend.ROOT
        } else {
            candidate
        }
    }

    fun saveBackend(backend: ExecutionBackend) {
        prefs.edit().putString(KEY_BACKEND, backend.name).apply()
    }

    fun loadOverscanPreset(intent: Intent?): TvOverscanPreset =
        parseRequestedOverscan(intent) ?: TvOverscanPreset.fromName(prefs.getString(KEY_TV_OVERSCAN, null))

    fun saveOverscanPreset(preset: TvOverscanPreset) {
        prefs.edit().putString(KEY_TV_OVERSCAN, preset.name).apply()
    }

    fun loadBarVertical(intent: Intent?, defaultVertical: Boolean): Boolean =
        parseRequestedBarVertical(intent) ?: prefs.getBoolean(KEY_BAR_VERTICAL, defaultVertical)

    fun saveBarVertical(vertical: Boolean) {
        prefs.edit().putBoolean(KEY_BAR_VERTICAL, vertical).apply()
    }

    fun parseRequestedBarVertical(intent: Intent?): Boolean? =
        parseBarVerticalValue(intent?.getStringExtra(EXTRA_BAR))

    fun parseRequestedBackend(intent: Intent?): ExecutionBackend? =
        BackendFlavor.parseBackendExtra(intent?.getStringExtra(EXTRA_BACKEND))

    fun parseRequestedMode(intent: Intent?): MonitorMode? =
        parseModeValue(intent?.getStringExtra(EXTRA_MODE))

    fun parseRequestedOverscan(intent: Intent?): TvOverscanPreset? =
        TvOverscanPreset.parseExtra(intent?.getStringExtra(EXTRA_OVERSCAN))

    fun hasSeenFirstUseGuide(): Boolean = prefs.getBoolean(KEY_GUIDE_SEEN, false)

    fun markFirstUseGuideSeen() {
        prefs.edit().putBoolean(KEY_GUIDE_SEEN, true).apply()
    }

    fun parseRequestedGuide(intent: Intent?): Boolean? =
        parseGuideValue(intent?.getStringExtra(EXTRA_GUIDE))

    companion object {
        fun resolveMonitorMode(candidate: MonitorMode, bundledAvailable: Boolean): MonitorMode =
            if (candidate == MonitorMode.BUNDLED_HTOP && !bundledAvailable) {
                MonitorMode.HTOP
            } else {
                candidate
            }

        fun parseBarVerticalValue(raw: String?): Boolean? =
            when (raw?.lowercase()) {
                "vertical", "left", "sidebar" -> true
                "horizontal", "bottom" -> false
                else -> null
            }

        fun parseModeValue(raw: String?): MonitorMode? =
            when (raw?.lowercase()) {
                "htop", "system" -> MonitorMode.HTOP
                "bundled", "bundled_htop", "arter97" -> MonitorMode.BUNDLED_HTOP
                "top" -> MonitorMode.TOP
                else -> null
            }

        fun parseGuideValue(raw: String?): Boolean? =
            when (raw?.lowercase()) {
                "show", "true", "1" -> true
                "skip", "hide", "false", "0" -> false
                else -> null
            }

        private const val PREFS_NAME = "htop_prefs"
        private const val KEY_FONT_SP = "font_sp"
        private const val KEY_FONT_ID = "terminal_font_id"
        private const val KEY_MONITOR_MODE = "monitor_mode"
        private const val KEY_BACKEND = "execution_backend"
        private const val KEY_TV_OVERSCAN = "tv_overscan"
        private const val KEY_BAR_VERTICAL = "bar_vertical"
        private const val KEY_GUIDE_SEEN = "first_use_guide_seen"
        private const val EXTRA_BACKEND = "backend"
        private const val EXTRA_MODE = "mode"
        private const val EXTRA_OVERSCAN = "overscan"
        private const val EXTRA_BAR = "bar"
        private const val EXTRA_GUIDE = "guide"
    }
}
