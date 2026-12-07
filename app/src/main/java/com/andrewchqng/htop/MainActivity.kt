package com.andrewchqng.htop

import android.annotation.SuppressLint
import android.app.Activity
import android.app.UiModeManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.StateSet
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import com.andrewchqng.htop.pty.BackendFlavor
import com.andrewchqng.htop.pty.BackendSelector
import com.andrewchqng.htop.pty.ExecutionBackend
import com.andrewchqng.htop.pty.MonitorMode
import com.andrewchqng.htop.pty.SessionExitGuidance
import com.andrewchqng.htop.pty.TerminalSessionController
import com.andrewchqng.htop.ui.ExtraKeysBar
import com.andrewchqng.htop.ui.InputEncoder
import com.andrewchqng.htop.ui.TerminalView
import com.andrewchqng.htop.ui.TvMenuState
import com.andrewchqng.htop.ui.TvOverscanPreset
import java.io.File

class MainActivity : Activity() {

    private lateinit var rootLayout: LinearLayout
    private lateinit var exitBanner: LinearLayout
    private lateinit var exitStatusText: TextView
    private lateinit var terminalView: TerminalView
    private lateinit var extraKeysBar: ExtraKeysBar

    private lateinit var sessionController: TerminalSessionController
    private var monitorMode = MonitorMode.HTOP
    private var activeBackend = ExecutionBackend.ROOT
    private var hasStartedOnce = false
    private var lastCols = 0
    private var lastRows = 0
    private var lastWidthPx = 0
    private var lastHeightPx = 0
    private var lastBackPressMs = 0L
    private var backCallback: Any? = null
    private var isTvDevice = false
    private var useVerticalBar = false
    private var tvOverscanPreset = TvOverscanPreset.COMPACT
    private var lastInsetLeft = 0
    private var lastInsetTop = 0
    private var lastInsetRight = 0
    private var lastInsetBottom = 0
    private lateinit var contentColumn: LinearLayout
    private lateinit var barDivider: View
    private var tvBarToast: Toast? = null
    private var bannerFirstButton: Button? = null
    private var bannerBundledButton: Button? = null
    private lateinit var flavorSessionHost: BackendFlavor.SessionHost

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = 0xFF0D0F12.toInt()
        @Suppress("DEPRECATION")
        window.navigationBarColor = 0xFF161B22.toInt()
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        isTvDevice = detectTelevision()
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val defaultFontSp = when {
            isTvDevice -> 14f
            resources.configuration.smallestScreenWidthDp >= 600 -> 12f
            else -> 10.5f
        }
        val savedFontSp = prefs.getFloat(KEY_FONT_SP, defaultFontSp)
        val bundledAvailable = resolveBundledHtopPath() != null
        val savedMode = runCatching {
            MonitorMode.valueOf(prefs.getString(KEY_MONITOR_MODE, MonitorMode.HTOP.name).orEmpty())
        }.getOrDefault(MonitorMode.HTOP)
        val requestedMode = parseRequestedMode(intent)
        monitorMode = (requestedMode ?: savedMode).let { candidate ->
            if (candidate == MonitorMode.BUNDLED_HTOP && !bundledAvailable) {
                MonitorMode.HTOP
            } else {
                candidate
            }
        }
        val savedBackend = runCatching {
            ExecutionBackend.valueOf(prefs.getString(KEY_BACKEND, ExecutionBackend.ROOT.name).orEmpty())
        }.getOrDefault(ExecutionBackend.ROOT)
        activeBackend = BackendSelector.selectInitialBackend(
            preferred = parseRequestedBackend(intent),
            saved = savedBackend,
        )
        tvOverscanPreset = TvOverscanPreset.parseExtra(intent?.getStringExtra(EXTRA_OVERSCAN))
            ?: TvOverscanPreset.fromName(prefs.getString(KEY_TV_OVERSCAN, null))
        useVerticalBar = parseRequestedBarVertical(intent)
            ?: prefs.getBoolean(KEY_BAR_VERTICAL, isTvDevice)

        rootLayout = LinearLayout(this).apply {
            setBackgroundColor(0xFF0D0F12.toInt())
        }

        exitBanner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF21262D.toInt())
            setPadding(dp(10), dp(6), dp(10), dp(6))
            visibility = View.GONE
        }

        exitStatusText = TextView(this).apply {
            setTextColor(0xFFE6EDF3.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.MONOSPACE
            setPadding(0, 0, 0, dp(6))
        }
        exitBanner.addView(
            exitStatusText,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )

        val bannerActionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val restartRootBtn = makeBannerButton(getString(R.string.btn_restart_root)) {
            selectBackend(prefs, ExecutionBackend.ROOT)
        }
        bannerFirstButton = restartRootBtn
        bannerActionsRow.addView(restartRootBtn)
        BackendFlavor.addExtraBannerButtons(bannerActionsRow, ::makeBannerButton) { backend ->
            selectBackend(prefs, backend)
        }
        bannerActionsRow.addView(makeBannerButton(getString(R.string.btn_run_non_root)) {
            selectBackend(prefs, ExecutionBackend.NON_ROOT)
        })
        bannerActionsRow.addView(makeBannerButton(getString(R.string.btn_system_htop)) {
            selectMonitorMode(prefs, MonitorMode.HTOP)
        })
        if (bundledAvailable) {
            val bundledBtn = makeBannerButton(getString(R.string.btn_bundled_htop)) {
                selectMonitorMode(prefs, MonitorMode.BUNDLED_HTOP)
            }
            bannerBundledButton = bundledBtn
            bannerActionsRow.addView(bundledBtn)
        }
        bannerActionsRow.addView(makeBannerButton(getString(R.string.btn_use_top)) {
            selectMonitorMode(prefs, MonitorMode.TOP)
        })
        bannerActionsRow.addView(makeBannerButton(getString(R.string.btn_close)) {
            finish()
        })
        val bannerScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(
                bannerActionsRow,
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
        }
        exitBanner.addView(
            bannerScroll,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )

        terminalView = TerminalView(this).apply {
            fontSizeSp = savedFontSp
            setPadding(dp(2), dp(2), dp(2), dp(2))
        }

        extraKeysBar = ExtraKeysBar(
            context = this,
            verticalSidebar = useVerticalBar,
            showOverscan = isTvDevice,
            showTvMenuHint = isTvDevice,
        ).apply {
            setMonitorMode(monitorMode, bundledAvailable)
            setBackend(activeBackend)
            setOverscanPreset(tvOverscanPreset)
        }
        terminalView.modifierDelegate = extraKeysBar

        barDivider = View(this).apply {
            setBackgroundColor(0xFF30363D.toInt())
        }
        contentColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        applyBarLayout(vertical = useVerticalBar, restoreBarFocus = false)

        setContentView(rootLayout)
        applyRootPadding()

        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { _, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime(),
            )
            lastInsetLeft = insets.left
            lastInsetTop = insets.top
            lastInsetRight = insets.right
            lastInsetBottom = insets.bottom
            applyRootPadding()
            windowInsets
        }

        flavorSessionHost = BackendFlavor.SessionHost(
            activity = this,
            onNotice = ::appendTerminalNotice,
            onBanner = ::showExitBanner,
            onStartBackend = ::startSession,
        ).also { it.register() }
        sessionController = TerminalSessionController(
            sessionHost = flavorSessionHost,
            filesDir = filesDir,
            bundledHtopPath = ::resolveBundledHtopPath,
            onEmulatorChanged = { terminalView.emulator = it },
            onScreenUpdated = terminalView::notifyScreenUpdated,
            onExit = { generation, mode, backend, code ->
                runOnUiThread {
                    if (!isDestroyed && !isFinishing && sessionController.isCurrent(generation)) {
                        showExitBanner(sessionExitMessage(mode, backend, code))
                    }
                }
            },
        )

        wireCallbacks(prefs)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val cb = OnBackInvokedCallback { handleBackNavigation() }
            backCallback = cb
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                cb,
            )
        }
        syncDefaultFocus()
    }

    override fun onStart() {
        super.onStart()
        if (sessionController.isRunning()) {
            sessionController.setPaused(false)
            if (lastRows > 0 && lastCols > 0) {
                sessionController.resize(lastRows, lastCols, lastWidthPx, lastHeightPx)
            }
        }
    }

    override fun onStop() {
        if (!isChangingConfigurations) {
            sessionController.setPaused(true)
        }
        super.onStop()
    }

    @SuppressLint("GestureBackNavigation")
    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
    override fun onBackPressed() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            super.onBackPressed()
            return
        }
        handleBackNavigation()
    }

    private fun applyRootPadding() {
        val tvPadH = if (isTvDevice) dp(tvOverscanPreset.horizontalDp) else 0
        val tvPadV = if (isTvDevice) dp(tvOverscanPreset.verticalDp) else 0
        rootLayout.setPadding(
            maxOf(lastInsetLeft, tvPadH),
            maxOf(lastInsetTop, tvPadV),
            maxOf(lastInsetRight, tvPadH),
            maxOf(lastInsetBottom, tvPadV),
        )
    }

    private fun detectTelevision(): Boolean {
        val uiModeManager = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        if (uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) {
            return true
        }
        return packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (isTvDevice && event.keyCode == KeyEvent.KEYCODE_MENU) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                toggleTvMenuState()
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun handleBackNavigation() {
        if (extraKeysBar.hasFocus()) {
            if (isTvDevice) {
                toggleTvMenuState()
            } else {
                focusTerminalOrBanner()
            }
            return
        }
        if (!sessionController.isRunning() || exitBanner.isVisible) {
            finish()
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastBackPressMs < BACK_EXIT_WINDOW_MS) {
            finish()
        } else {
            lastBackPressMs = now
            sessionController.write(byteArrayOf(0x1B))
            Toast.makeText(this, R.string.toast_press_back_to_exit, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val requestedOverscan = TvOverscanPreset.parseExtra(intent.getStringExtra(EXTRA_OVERSCAN))
        val requestedBarVertical = parseRequestedBarVertical(intent)
        val requestedBackend = parseRequestedBackend(intent)
        val requestedMode = parseRequestedMode(intent)
        if (requestedOverscan != null) {
            val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            selectOverscanPreset(prefs, requestedOverscan)
        }
        if (requestedBarVertical != null) {
            val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            prefs.edit { putBoolean(KEY_BAR_VERTICAL, requestedBarVertical) }
            applyBarLayout(vertical = requestedBarVertical, restoreBarFocus = extraKeysBar.hasFocus())
        }
        if ((requestedBackend != null || requestedMode != null) && hasStartedOnce) {
            val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            prefs.edit {
                if (requestedMode != null) {
                    val bundledPath = resolveBundledHtopPath()
                    val effectiveMode = if (requestedMode == MonitorMode.BUNDLED_HTOP && bundledPath == null) {
                        MonitorMode.HTOP
                    } else {
                        requestedMode
                    }
                    monitorMode = effectiveMode
                    putString(KEY_MONITOR_MODE, effectiveMode.name)
                    extraKeysBar.setMonitorMode(effectiveMode, bundledPath != null)
                }
                if (requestedBackend != null) {
                    activeBackend = requestedBackend
                    putString(KEY_BACKEND, requestedBackend.name)
                }
            }
            startSession(requestedBackend ?: activeBackend)
        }
    }

    private fun wireCallbacks(prefs: android.content.SharedPreferences) {
        terminalView.onInputBytes = { bytes ->
            sessionController.write(bytes)
        }

        terminalView.onFontSizeChanged = { newSize ->
            prefs.edit { putFloat(KEY_FONT_SP, newSize) }
        }

        terminalView.onGridSizeChanged = { rows, cols, widthPx, heightPx ->
            lastRows = rows
            lastCols = cols
            lastWidthPx = widthPx
            lastHeightPx = heightPx
            if (!hasStartedOnce) {
                hasStartedOnce = true
                startSession(activeBackend)
            } else {
                sessionController.resize(rows, cols, widthPx, heightPx)
            }
        }

        extraKeysBar.onKeyBytes = { bytes ->
            sessionController.write(bytes)
        }

        extraKeysBar.onSpecialKeyCode = { keyCode ->
            val appCursor = sessionController.emulator
                ?.let { synchronized(it.lock) { it.buffer.applicationCursorKeys } } ?: false
            val ctrl = extraKeysBar.consumeCtrl()
            val bytes = InputEncoder.encodeKeyEvent(
                keyCode = keyCode,
                unicodeChar = 0,
                ctrl = ctrl,
                alt = false,
                shift = false,
                appCursorKeys = appCursor,
            )
            if (bytes != null) {
                sessionController.write(bytes)
            }
        }

        extraKeysBar.onToggleKeyboard = {
            terminalView.requestFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            val imeVisible = ViewCompat.getRootWindowInsets(rootLayout)
                ?.isVisible(WindowInsetsCompat.Type.ime()) == true
            if (imeVisible) {
                imm.hideSoftInputFromWindow(terminalView.windowToken, 0)
            } else {
                imm.showSoftInput(terminalView, InputMethodManager.SHOW_IMPLICIT)
            }
        }

        extraKeysBar.onZoomDelta = { delta ->
            val next = (terminalView.fontSizeSp + delta).coerceIn(7f, 28f)
            terminalView.fontSizeSp = next
            prefs.edit { putFloat(KEY_FONT_SP, next) }
        }

        extraKeysBar.onCopyRequested = {
            copySnapshotToClipboard()
        }

        extraKeysBar.onRestartRequested = {
            startSession(activeBackend)
        }

        extraKeysBar.onSelectMonitorMode = { selected ->
            selectMonitorMode(prefs, selected)
        }

        extraKeysBar.onSelectBackend = { selected ->
            selectBackend(prefs, selected)
        }

        extraKeysBar.onSelectOverscan = { selected ->
            selectOverscanPreset(prefs, selected)
        }

        extraKeysBar.onToggleBarOrientation = {
            val nextVertical = !useVerticalBar
            prefs.edit { putBoolean(KEY_BAR_VERTICAL, nextVertical) }
            applyBarLayout(vertical = nextVertical, restoreBarFocus = extraKeysBar.hasFocus())
        }

        extraKeysBar.onBarFocusChanged = { focused ->
            barDivider.setBackgroundColor(
                if (focused) 0xFF58A6FF.toInt() else 0xFF30363D.toInt(),
            )
        }

        terminalView.onToggleToolbarFocus = {
            if (isTvDevice) {
                toggleTvMenuState()
            } else {
                extraKeysBar.focusFirstButton()
            }
        }

        extraKeysBar.onMoveFocusUp = {
            focusTerminalOrBanner()
        }
    }

    private fun applyBarLayout(vertical: Boolean, restoreBarFocus: Boolean) {
        val barVisible = extraKeysBar.isVisible
        useVerticalBar = vertical
        extraKeysBar.setVerticalSidebar(vertical)
        rootLayout.removeAllViews()
        contentColumn.removeAllViews()

        if (vertical) {
            rootLayout.orientation = LinearLayout.HORIZONTAL
            rootLayout.addView(
                extraKeysBar,
                LinearLayout.LayoutParams(dp(116), ViewGroup.LayoutParams.MATCH_PARENT),
            )
            rootLayout.addView(
                barDivider,
                LinearLayout.LayoutParams(dp(1).coerceAtLeast(1), ViewGroup.LayoutParams.MATCH_PARENT),
            )
            contentColumn.addView(
                exitBanner,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
            contentColumn.addView(
                terminalView,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
            )
            rootLayout.addView(
                contentColumn,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f),
            )
        } else {
            rootLayout.orientation = LinearLayout.VERTICAL
            rootLayout.addView(
                exitBanner,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
            rootLayout.addView(
                terminalView,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
            )
            rootLayout.addView(
                barDivider,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1).coerceAtLeast(1)),
            )
            rootLayout.addView(
                extraKeysBar,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
        }

        extraKeysBar.isVisible = barVisible
        barDivider.isVisible = barVisible
        if (restoreBarFocus && barVisible && !rootLayout.isInTouchMode) {
            extraKeysBar.focusOrientationButton()
        } else {
            syncDefaultFocus()
        }
    }

    private fun syncDefaultFocus() {
        if (exitBanner.isVisible) {
            (bannerBundledButton ?: bannerFirstButton)?.requestFocus()
        } else if (isTvDevice && extraKeysBar.isVisible) {
            if (!extraKeysBar.hasFocus()) {
                extraKeysBar.focusFirstButton()
            }
        } else {
            terminalView.requestFocus()
        }
    }

    private fun focusTerminalOrBanner() {
        if (exitBanner.isVisible) {
            (bannerBundledButton ?: bannerFirstButton)?.requestFocus()
        } else {
            terminalView.requestFocus()
        }
    }

    private fun toggleTvMenuState() {
        val next = TvMenuState.current(barVisible = extraKeysBar.isVisible).next()
        when (next) {
            TvMenuState.BAR_SHOWN -> {
                tvBarToast?.cancel()
                extraKeysBar.isVisible = true
                barDivider.isVisible = true
                extraKeysBar.focusFirstButton()
            }
            TvMenuState.BAR_HIDDEN -> {
                extraKeysBar.isVisible = false
                barDivider.isVisible = false
                barDivider.setBackgroundColor(0xFF30363D.toInt())
                focusTerminalOrBanner()
                tvBarToast?.cancel()
                tvBarToast = Toast.makeText(this, R.string.toast_tv_bar_hidden, Toast.LENGTH_SHORT).also {
                    it.show()
                }
            }
        }
    }

    private fun parseRequestedBarVertical(intent: Intent?): Boolean? {
        return when (intent?.getStringExtra(EXTRA_BAR)?.lowercase()) {
            "vertical", "left", "sidebar" -> true
            "horizontal", "bottom" -> false
            else -> null
        }
    }

    private fun parseRequestedBackend(intent: Intent?): ExecutionBackend? =
        BackendFlavor.parseBackendExtra(intent?.getStringExtra(EXTRA_BACKEND))

    private fun parseRequestedMode(intent: Intent?): MonitorMode? {
        return when (intent?.getStringExtra(EXTRA_MODE)?.lowercase()) {
            "htop", "system" -> MonitorMode.HTOP
            "bundled", "bundled_htop", "arter97" -> MonitorMode.BUNDLED_HTOP
            "top" -> MonitorMode.TOP
            else -> null
        }
    }

    private fun resolveBundledHtopPath(): String? =
        File(applicationInfo.nativeLibraryDir, BUNDLED_HTOP_LIB_NAME)
            .takeIf { it.exists() }
            ?.absolutePath

    private fun copySnapshotToClipboard() {
        val snapshot = sessionController.emulator?.let { emu ->
            synchronized(emu.lock) { emu.buffer.snapshotText() }
        }.orEmpty()
        if (snapshot.isEmpty()) {
            return
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("htop", snapshot))
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(this, R.string.toast_copied_snapshot, Toast.LENGTH_SHORT).show()
        }
    }

    private fun selectOverscanPreset(prefs: android.content.SharedPreferences, preset: TvOverscanPreset) {
        tvOverscanPreset = preset
        prefs.edit { putString(KEY_TV_OVERSCAN, preset.name) }
        extraKeysBar.setOverscanPreset(preset)
        applyRootPadding()
    }

    private fun selectBackend(prefs: android.content.SharedPreferences, backend: ExecutionBackend) {
        activeBackend = backend
        prefs.edit { putString(KEY_BACKEND, backend.name) }
        startSession(backend)
    }

    private fun selectMonitorMode(prefs: android.content.SharedPreferences, mode: MonitorMode) {
        val bundledPath = resolveBundledHtopPath()
        val effective = if (mode == MonitorMode.BUNDLED_HTOP && bundledPath == null) {
            MonitorMode.HTOP
        } else {
            mode
        }
        monitorMode = effective
        prefs.edit { putString(KEY_MONITOR_MODE, effective.name) }
        extraKeysBar.setMonitorMode(effective, bundledPath != null)
        startSession(activeBackend)
    }

    private fun startSession(backend: ExecutionBackend) {
        activeBackend = backend
        extraKeysBar.setBackend(backend)
        val activeMode = monitorMode

        val rows = lastRows.coerceAtLeast(1)
        val cols = lastCols.coerceAtLeast(1)
        exitBanner.visibility = View.GONE
        when (
            sessionController.start(
                backend = backend,
                mode = activeMode,
                rows = rows,
                cols = cols,
                widthPx = lastWidthPx,
                heightPx = lastHeightPx,
            )
        ) {
            TerminalSessionController.StartResult.STARTED ->
                if (isTvDevice) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            TerminalSessionController.StartResult.PTY_FAILED -> {
                val backendName = BackendFlavor.displayName(this, backend)
                appendTerminalNotice(getString(R.string.notice_pty_start_failed, backendName) + "\r\n")
                showExitBanner(getString(R.string.banner_pty_start_failed, backendName))
            }
            TerminalSessionController.StartResult.HOST_UNAVAILABLE -> Unit
        }
        if (!exitBanner.isVisible) {
            syncDefaultFocus()
        }
    }

    private fun appendTerminalNotice(text: String) {
        val emu = sessionController.emulator ?: return
        val bytes = text.toByteArray()
        emu.process(bytes, bytes.size)
        terminalView.notifyScreenUpdated()
    }

    private fun showExitBanner(status: String) {
        if (isTvDevice) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        exitStatusText.text = status
        exitBanner.visibility = View.VISIBLE
        if (isTvDevice) {
            val preferred = if (monitorMode == MonitorMode.HTOP && bannerBundledButton != null) {
                bannerBundledButton
            } else {
                bannerFirstButton
            }
            preferred?.requestFocus()
        }
    }

    private fun sessionExitMessage(
        mode: MonitorMode,
        backend: ExecutionBackend,
        exitCode: Int,
    ): String {
        val base = getString(R.string.banner_session_exited, mode.label, backend.badge, exitCode)
        val hint = when (SessionExitGuidance.classify(mode, backend, exitCode)) {
            SessionExitGuidance.Kind.SYSTEM_HTOP_MISSING -> getString(R.string.hint_system_htop_missing)
            SessionExitGuidance.Kind.BUNDLED_HTOP_FAILED -> getString(R.string.hint_bundled_htop_failed)
            SessionExitGuidance.Kind.TOP_MISSING -> getString(R.string.hint_top_missing)
            SessionExitGuidance.Kind.ROOT_LAUNCH_FAILED -> getString(R.string.hint_root_launch_failed)
            null -> return base
        }
        return "$base\n$hint"
    }

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            (backCallback as? OnBackInvokedCallback)?.let {
                onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it)
            }
            backCallback = null
        }
        sessionController.close()
        flavorSessionHost.destroy()
        super.onDestroy()
    }

    private fun makeBannerButton(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            isFocusable = true
            isFocusableInTouchMode = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(0xFFFFFFFF.toInt())
            background = createBannerButtonDrawable()
            setPadding(dp(10), dp(4), dp(10), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(32),
            ).apply {
                marginEnd = dp(6)
            }
            setOnClickListener { onClick() }
        }

    private fun createBannerButtonDrawable(): Drawable {
        val radius = dp(6).toFloat()
        val focused = GradientDrawable().apply {
            cornerRadius = radius
            setColor(0xFF1F6FEB.toInt())
            setStroke(dp(2).coerceAtLeast(2), 0xFF58A6FF.toInt())
        }
        val normal = GradientDrawable().apply {
            cornerRadius = radius
            setColor(0xFF30363D.toInt())
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(StateSet.WILD_CARD, normal)
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics,
        ).toInt()

    companion object {
        private const val PREFS_NAME = "htop_prefs"
        private const val KEY_FONT_SP = "font_sp"
        private const val KEY_MONITOR_MODE = "monitor_mode"
        private const val KEY_BACKEND = "execution_backend"
        private const val KEY_TV_OVERSCAN = "tv_overscan"
        private const val KEY_BAR_VERTICAL = "bar_vertical"
        private const val EXTRA_BACKEND = "backend"
        private const val EXTRA_MODE = "mode"
        private const val EXTRA_OVERSCAN = "overscan"
        private const val EXTRA_BAR = "bar"
        private const val BUNDLED_HTOP_LIB_NAME = "libhtop_bundled.so"
        private const val BACK_EXIT_WINDOW_MS = 2000L
    }
}
