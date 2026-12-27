package com.andrewchqng.htop

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.app.UiModeManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import com.andrewchqng.htop.pty.BackendFlavor
import com.andrewchqng.htop.pty.ExecutionBackend
import com.andrewchqng.htop.pty.MonitorMode
import com.andrewchqng.htop.pty.RootCmdlineReader
import com.andrewchqng.htop.pty.SessionAutoFallbackPolicy
import com.andrewchqng.htop.pty.SessionExitGuidance
import com.andrewchqng.htop.pty.TerminalSessionController
import com.andrewchqng.htop.ui.ExitBannerView
import com.andrewchqng.htop.ui.ExtraKeysBar
import com.andrewchqng.htop.ui.FirstUseGuideDialog
import com.andrewchqng.htop.ui.FirstUseGuidePolicy
import com.andrewchqng.htop.ui.InputEncoder
import com.andrewchqng.htop.ui.SandboxNoticeBar
import com.andrewchqng.htop.ui.TerminalFont
import com.andrewchqng.htop.ui.TerminalView
import com.andrewchqng.htop.ui.TvOverscanPreset
import com.andrewchqng.htop.ui.UiTheme
import java.io.File

class MainActivity : Activity() {

    private lateinit var appPrefs: AppPreferences
    private lateinit var rootLayout: LinearLayout
    private lateinit var exitBanner: ExitBannerView
    private lateinit var sandboxNoticeBar: LinearLayout
    private lateinit var terminalView: TerminalView
    private lateinit var extraKeysBar: ExtraKeysBar
    private lateinit var contentColumn: LinearLayout
    private lateinit var barDivider: View
    private lateinit var sessionController: TerminalSessionController
    private lateinit var flavorSessionHost: BackendFlavor.SessionHost

    private var monitorMode = MonitorMode.HTOP
    private var activeBackend = ExecutionBackend.ROOT
    private var hasStartedOnce = false
    private var lastCols = 0
    private var lastRows = 0
    private var lastWidthPx = 0
    private var lastHeightPx = 0
    private var lastBackPressMs = 0L
    private var backCallback: Any? = null
    private var backCallbackRegistered = false
    private var isTvDevice = false
    private var useVerticalBar = false
    private var tvOverscanPreset = TvOverscanPreset.COMPACT
    private var lastInsetLeft = 0
    private var lastInsetTop = 0
    private var lastInsetRight = 0
    private var lastInsetBottom = 0
    private var waitingForGuideDismiss = false
    private var autoFallbackRootRemaining = false
    private var autoFallbackModeRemaining = false
    private var sandboxNoticeDismissed = false
    private var tvBarToast: Toast? = null
    private var guideDialog: Dialog? = null
    private var activityDestroyed = false
    private val pendingResizeWinch = Runnable {
        if (!activityDestroyed && !isFinishing && sessionController.isRunning() && lastRows > 0 && lastCols > 0) {
            // Flip ws_ypixel LSB so the kernel TTY driver emits a follow-up SIGWINCH even for root children.
            // Upstream htop's actionHelp() consumes the first KEY_RESIZE on "Press any key to return" without
            // resizing MainPanel, leaving the process list stuck at the previous height until another SIGWINCH.
            val nudgeHeightPx = lastHeightPx.coerceIn(0, 65535) xor 1
            sessionController.resize(lastRows, lastCols, lastWidthPx, nudgeHeightPx)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        isTvDevice = detectTelevision()
        appPrefs = AppPreferences(this)
        val defaultFontSp = when {
            isTvDevice -> 14f
            resources.configuration.smallestScreenWidthDp >= 600 -> 12f
            else -> 10.5f
        }
        val savedFontSp = appPrefs.loadFontSizeSp(defaultFontSp)
        val savedFontId = appPrefs.loadFontId()
        val bundledAvailable = resolveBundledHtopPath() != null
        val allowBackendExtra = callingPackage == null || callingPackage == packageName
        val effectiveIntent = if (allowBackendExtra) intent else null
        monitorMode = appPrefs.loadMonitorMode(intent, bundledAvailable)
        activeBackend = appPrefs.loadBackend(effectiveIntent)
        autoFallbackRootRemaining =
            !appPrefs.hasSavedBackend() && appPrefs.parseRequestedBackend(effectiveIntent) == null
        autoFallbackModeRemaining =
            bundledAvailable && !appPrefs.hasSavedMonitorMode() && appPrefs.parseRequestedMode(intent) == null
        tvOverscanPreset = appPrefs.loadOverscanPreset(intent)
        useVerticalBar = appPrefs.loadBarVertical(intent, isTvDevice)

        rootLayout = LinearLayout(this).apply {
            setBackgroundColor(UiTheme.BG_DARK)
        }

        exitBanner = ExitBannerView(
            context = this,
            bundledAvailable = bundledAvailable,
            onSelectBackend = { selectBackend(it) },
            onSelectMode = { selectMonitorMode(it) },
            onClose = { finish() },
        )

        sandboxNoticeBar = SandboxNoticeBar.create(
            context = this,
            onSelectShizuku = { selectBackend(it) },
            onDismiss = { sandboxNoticeDismissed = true },
        )

        terminalView = TerminalView(this).apply {
            fontSizeSp = savedFontSp
            setTerminalTypeface(TerminalFont.resolveTypeface(savedFontId))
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
            setFontId(savedFontId)
        }
        terminalView.modifierDelegate = extraKeysBar

        barDivider = View(this).apply {
            setBackgroundColor(UiTheme.BORDER)
        }
        contentColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        applyBarLayout(vertical = useVerticalBar, restoreBarFocus = false)

        setContentView(rootLayout)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Api30Impl.configureEdgeToEdge(window)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Api21Impl.configureEdgeToEdge(window)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Api29Impl.disableNavBarContrast(window)
        }
        applyRootPadding()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Api30Impl.setInsetsListener(rootLayout) { left, top, right, bottom ->
                lastInsetLeft = left
                lastInsetTop = top
                lastInsetRight = right
                lastInsetBottom = bottom
                applyRootPadding()
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Api21Impl.setInsetsListener(rootLayout) { left, top, right, bottom ->
                lastInsetLeft = left
                lastInsetTop = top
                lastInsetRight = right
                lastInsetBottom = bottom
                applyRootPadding()
            }
        }

        flavorSessionHost = BackendFlavor.SessionHost(
            activity = this,
            onNotice = { appendTerminalNotice(it) },
            onBanner = { showExitBanner(it) },
            onStartBackend = { startSession(it) },
        ).also { it.register() }
        sessionController = TerminalSessionController(
            sessionHost = flavorSessionHost,
            filesDir = filesDir,
            bundledHtopPath = { resolveBundledHtopPath() },
            onEmulatorChanged = { terminalView.emulator = it },
            onScreenUpdated = { terminalView.notifyScreenUpdated() },
            onExit = { generation, mode, backend, code ->
                runOnUiThread {
                    if (!activityDestroyed && !isFinishing && sessionController.isCurrent(generation)) {
                        if (!tryAutoFallbackOnExit(mode, backend, code)) {
                            showExitBanner(sessionExitMessage(mode, backend, code))
                        }
                    }
                }
            },
        )

        wireCallbacks()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            backCallback = Api33Impl.createBackCallback { handleBackNavigation() }
            syncBackCallbackState()
        }
        syncDefaultFocus()
        val shouldShowGuide = FirstUseGuidePolicy.shouldShow(
            alreadySeen = appPrefs.hasSeenFirstUseGuide(),
            requestedExtra = appPrefs.parseRequestedGuide(intent),
        )
        waitingForGuideDismiss = shouldShowGuide
        if (shouldShowGuide) {
            rootLayout.post {
                if (!activityDestroyed && !isFinishing) {
                    showFirstUseGuide()
                }
            }
        }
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
        terminalView.removeCallbacks(pendingResizeWinch)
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
        val barHandlesBottom = !useVerticalBar && extraKeysBar.visibility == View.VISIBLE
        rootLayout.setPadding(
            maxOf(lastInsetLeft, tvPadH),
            maxOf(lastInsetTop, tvPadV),
            maxOf(lastInsetRight, tvPadH),
            if (barHandlesBottom) tvPadV else maxOf(lastInsetBottom, tvPadV),
        )
        extraKeysBar.setPadding(
            0,
            0,
            0,
            if (barHandlesBottom) maxOf(lastInsetBottom - tvPadV, 0) else 0,
        )
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        guideDialog?.let { dialog ->
            if (dialog.isShowing) {
                FirstUseGuideDialog.resize(this, dialog, isTvDevice)
            }
        }
    }

    private fun detectTelevision(): Boolean {
        val uiModeManager = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        if (uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) {
            return true
        }
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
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
        if (!sessionController.isRunning() || exitBanner.visibility == View.VISIBLE) {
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
        appPrefs.parseRequestedOverscan(intent)?.let { preset ->
            tvOverscanPreset = preset
            extraKeysBar.setOverscanPreset(preset)
            applyRootPadding()
        }
        appPrefs.parseRequestedBarVertical(intent)?.let { requestedVertical ->
            useVerticalBar = requestedVertical
            applyBarLayout(vertical = requestedVertical, restoreBarFocus = extraKeysBar.hasFocus())
        }
        val allowBackendExtra = callingPackage == null || callingPackage == packageName
        val requestedBackend = if (allowBackendExtra) appPrefs.parseRequestedBackend(intent) else null
        val requestedMode = appPrefs.parseRequestedMode(intent)
        if (requestedBackend != null || requestedMode != null) {
            if (requestedMode != null) {
                val bundledAvailable = resolveBundledHtopPath() != null
                val effectiveMode = appPrefs.resolveMonitorMode(requestedMode, bundledAvailable)
                monitorMode = effectiveMode
                extraKeysBar.setMonitorMode(effectiveMode, bundledAvailable)
            }
            if (requestedBackend != null) {
                activeBackend = requestedBackend
                extraKeysBar.setBackend(requestedBackend)
            }
            if (hasStartedOnce) {
                startSession(requestedBackend ?: activeBackend)
            }
        }
        if (appPrefs.parseRequestedGuide(intent) == true) {
            showFirstUseGuide()
        }
    }

    private fun wireCallbacks() {
        terminalView.onInputBytes = { bytes ->
            sessionController.write(bytes)
        }

        terminalView.onFontSizeChanged = { newSize ->
            appPrefs.saveFontSizeSp(newSize)
        }

        terminalView.onPasteRequested = {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clipText = runCatching { clipboard?.primaryClip }
                .getOrNull()
                ?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.coerceToText(this)
            if (!clipText.isNullOrEmpty()) {
                val bracketed = sessionController.emulator
                    ?.let { synchronized(it.lock) { it.buffer.bracketedPasteMode } } ?: false
                val bytes = InputEncoder.encodePaste(clipText, bracketed)
                if (bytes.isNotEmpty()) {
                    sessionController.write(bytes)
                }
            }
        }

        terminalView.onCopyLine = { line, pid, mayBeTruncated ->
            if (mayBeTruncated && pid != null && monitorMode != MonitorMode.TOP && activeBackend != ExecutionBackend.NON_ROOT) {
                val backendSnapshot = activeBackend
                Thread({
                    val full = resolveFullProcessCommand(pid, backendSnapshot) ?: line
                    runOnUiThread {
                        if (!activityDestroyed && !isFinishing) {
                            copyTextToClipboard("htop line", full)
                        }
                    }
                }, "htop-copy-cmdline").apply {
                    isDaemon = true
                    start()
                }
            } else {
                copyTextToClipboard("htop line", line)
            }
        }

        terminalView.onGridSizeChanged = { rows, cols, widthPx, heightPx ->
            val prevRows = lastRows
            val prevCols = lastCols
            lastRows = rows
            lastCols = cols
            lastWidthPx = widthPx
            lastHeightPx = heightPx
            if (waitingForGuideDismiss) {
                // Defer initial session start until the first-use guide is dismissed.
            } else if (!hasStartedOnce) {
                hasStartedOnce = true
                startSession(activeBackend)
            } else {
                sessionController.resize(rows, cols, widthPx, heightPx)
                if (prevRows > 0 && prevCols > 0 && (rows != prevRows || cols != prevCols)) {
                    terminalView.removeCallbacks(pendingResizeWinch)
                    terminalView.postDelayed(pendingResizeWinch, RESIZE_WINCH_SETTLE_MS)
                }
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
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            if (imm != null) {
                val imeVisible = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Api30Impl.isImeVisible(rootLayout)
                } else {
                    val visibleRect = Rect()
                    rootLayout.getWindowVisibleDisplayFrame(visibleRect)
                    val rootView = rootLayout.rootView
                    val loc = IntArray(2)
                    rootView.getLocationOnScreen(loc)
                    ((loc[1] + rootView.height) - visibleRect.bottom) > dp(100)
                }
                if (imeVisible) {
                    imm.hideSoftInputFromWindow(terminalView.windowToken, 0)
                } else {
                    imm.showSoftInput(terminalView, 0)
                }
            }
        }

        extraKeysBar.onZoomDelta = { delta ->
            val next = (terminalView.fontSizeSp + delta).coerceIn(7f, 28f)
            terminalView.fontSizeSp = next
            appPrefs.saveFontSizeSp(next)
        }

        extraKeysBar.onCopyRequested = {
            copySnapshotToClipboard()
        }

        extraKeysBar.onRestartRequested = {
            startSession(activeBackend)
        }

        extraKeysBar.onSelectMonitorMode = { selectMonitorMode(it) }
        extraKeysBar.onSelectBackend = { selectBackend(it) }
        extraKeysBar.onSelectOverscan = { selectOverscanPreset(it) }

        extraKeysBar.onSelectFont = { fontId ->
            appPrefs.saveFontId(fontId)
            terminalView.setTerminalTypeface(TerminalFont.resolveTypeface(fontId))
            extraKeysBar.setFontId(fontId)
        }

        extraKeysBar.onToggleBarOrientation = {
            val nextVertical = !useVerticalBar
            appPrefs.saveBarVertical(nextVertical)
            applyBarLayout(vertical = nextVertical, restoreBarFocus = extraKeysBar.hasFocus())
        }

        extraKeysBar.onBarFocusChanged = { focused ->
            barDivider.setBackgroundColor(if (focused) UiTheme.ACCENT_BLUE else UiTheme.BORDER)
            syncBackCallbackState()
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

        extraKeysBar.onHelpRequested = {
            showFirstUseGuide()
        }
    }

    private fun applyBarLayout(vertical: Boolean, restoreBarFocus: Boolean) {
        val barVisible = extraKeysBar.visibility == View.VISIBLE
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
                sandboxNoticeBar,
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
                sandboxNoticeBar,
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

        val barVis = if (barVisible) View.VISIBLE else View.GONE
        extraKeysBar.visibility = barVis
        barDivider.visibility = barVis
        applyRootPadding()
        if (restoreBarFocus && barVisible && !rootLayout.isInTouchMode) {
            extraKeysBar.focusOrientationButton()
        } else {
            syncDefaultFocus()
        }
    }

    private fun syncDefaultFocus() {
        if (exitBanner.visibility == View.VISIBLE) {
            exitBanner.requestPreferredFocus(monitorMode)
        } else if (isTvDevice && extraKeysBar.visibility == View.VISIBLE) {
            if (!extraKeysBar.hasFocus()) {
                extraKeysBar.focusFirstButton()
            }
        } else {
            terminalView.requestFocus()
        }
    }

    private fun focusTerminalOrBanner() {
        if (exitBanner.visibility == View.VISIBLE) {
            exitBanner.requestPreferredFocus(monitorMode)
        } else {
            terminalView.requestFocus()
        }
    }

    private fun toggleTvMenuState() {
        if (extraKeysBar.visibility == View.VISIBLE) {
            extraKeysBar.visibility = View.GONE
            barDivider.visibility = View.GONE
            barDivider.setBackgroundColor(UiTheme.BORDER)
            applyRootPadding()
            focusTerminalOrBanner()
            tvBarToast?.cancel()
            tvBarToast = Toast.makeText(this, R.string.toast_tv_bar_hidden, Toast.LENGTH_SHORT).also {
                it.show()
            }
        } else {
            tvBarToast?.cancel()
            extraKeysBar.visibility = View.VISIBLE
            barDivider.visibility = View.VISIBLE
            applyRootPadding()
            extraKeysBar.focusFirstButton()
        }
    }

    private fun resolveBundledHtopPath(): String? =
        File(applicationInfo.nativeLibraryDir, BUNDLED_HTOP_LIB_NAME)
            .takeIf { it.exists() }
            ?.absolutePath

    private fun copyTextToClipboard(label: String, text: String, @StringRes toastRes: Int = R.string.toast_copied_line) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val copied = clipboard != null && runCatching {
            clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        }.isSuccess
        if (copied && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(this, toastRes, Toast.LENGTH_SHORT).show()
        }
    }

    private fun resolveFullProcessCommand(pid: Int, backend: ExecutionBackend): String? {
        if (pid <= 0) {
            return null
        }
        return if (backend == ExecutionBackend.ROOT) {
            RootCmdlineReader.read(pid)
        } else if (backend == ExecutionBackend.NON_ROOT) {
            null
        } else {
            sessionController.readProcessCommand(pid)
        }
    }

    private fun copySnapshotToClipboard() {
        val snapshot = sessionController.emulator?.let { emu ->
            synchronized(emu.lock) { emu.buffer.snapshotText() }
        }.orEmpty()
        if (snapshot.isEmpty()) {
            return
        }
        copyTextToClipboard("htop", snapshot, R.string.toast_copied_snapshot)
    }

    private fun selectOverscanPreset(preset: TvOverscanPreset) {
        tvOverscanPreset = preset
        appPrefs.saveOverscanPreset(preset)
        extraKeysBar.setOverscanPreset(preset)
        applyRootPadding()
    }

    private fun selectBackend(backend: ExecutionBackend) {
        autoFallbackRootRemaining = false
        activeBackend = backend
        appPrefs.saveBackend(backend)
        startSession(backend)
    }

    private fun selectMonitorMode(mode: MonitorMode) {
        autoFallbackModeRemaining = false
        val bundledAvailable = resolveBundledHtopPath() != null
        val effective = appPrefs.resolveMonitorMode(mode, bundledAvailable)
        monitorMode = effective
        appPrefs.saveMonitorMode(effective)
        extraKeysBar.setMonitorMode(effective, bundledAvailable)
        startSession(activeBackend)
    }

    private fun startSession(backend: ExecutionBackend) {
        terminalView.removeCallbacks(pendingResizeWinch)
        activeBackend = backend
        extraKeysBar.setBackend(backend)
        val activeMode = monitorMode
        terminalView.enablePidLookup =
            activeMode != MonitorMode.TOP && backend != ExecutionBackend.NON_ROOT

        val rows = lastRows.coerceAtLeast(1)
        val cols = lastCols.coerceAtLeast(1)
        exitBanner.hide()
        updateSandboxNoticeVisibility()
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
        if (exitBanner.visibility != View.VISIBLE) {
            syncDefaultFocus()
        }
        syncBackCallbackState()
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
        sandboxNoticeBar.visibility = View.GONE
        exitBanner.show(status, monitorMode, requestTvFocus = isTvDevice)
        syncBackCallbackState()
    }

    private fun syncBackCallbackState() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return
        }
        val cb = backCallback ?: return
        val shouldIntercept = extraKeysBar.hasFocus() ||
            (sessionController.isRunning() && exitBanner.visibility != View.VISIBLE)
        if (shouldIntercept && !backCallbackRegistered) {
            Api33Impl.registerBackCallback(this, cb)
            backCallbackRegistered = true
        } else if (!shouldIntercept && backCallbackRegistered) {
            Api33Impl.unregisterBackCallback(this, cb)
            backCallbackRegistered = false
        }
    }

    private fun tryAutoFallbackOnExit(
        mode: MonitorMode,
        backend: ExecutionBackend,
        exitCode: Int,
    ): Boolean {
        val decision = SessionAutoFallbackPolicy.decide(
            mode = mode,
            backend = backend,
            exitCode = exitCode,
            autoFallbackRootRemaining = autoFallbackRootRemaining,
            autoFallbackModeRemaining = autoFallbackModeRemaining,
            bundledAvailable = resolveBundledHtopPath() != null,
        ) ?: return false
        if (decision.consumedRootFallback) {
            autoFallbackRootRemaining = false
        }
        if (decision.consumedModeFallback) {
            autoFallbackModeRemaining = false
            monitorMode = decision.nextMode
            extraKeysBar.setMonitorMode(monitorMode, true)
        }
        startSession(decision.nextBackend)
        return true
    }

    private fun updateSandboxNoticeVisibility() {
        val showSandboxNotice =
            activeBackend == ExecutionBackend.NON_ROOT &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                !sandboxNoticeDismissed &&
                exitBanner.visibility != View.VISIBLE
        sandboxNoticeBar.visibility = if (showSandboxNotice) View.VISIBLE else View.GONE
    }

    private fun copyDebugInfoToClipboard() {
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Api33Impl.getPackageInfo(packageManager, packageName)
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
        }.getOrNull()
        val versionName = pkgInfo?.versionName ?: "unknown"
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo?.let { Api28Impl.getLongVersionCode(it) } ?: 0L
        } else {
            @Suppress("DEPRECATION")
            pkgInfo?.versionCode?.toLong() ?: 0L
        }
        val primaryAbi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Api21Impl.primaryAbi()
        } else {
            @Suppress("DEPRECATION")
            Build.CPU_ABI?.takeIf { it.isNotEmpty() } ?: "unknown"
        }
        val info = DebugInfoFormatter.format(
            versionName = versionName,
            versionCode = versionCode,
            flavor = getString(R.string.flavor_name),
            androidRelease = Build.VERSION.RELEASE ?: "unknown",
            sdkInt = Build.VERSION.SDK_INT,
            deviceModel = Build.MODEL ?: "unknown",
            primaryAbi = primaryAbi,
            backend = activeBackend,
            monitorMode = monitorMode,
            bundledAvailable = resolveBundledHtopPath() != null,
            cols = lastCols,
            rows = lastRows,
            isTv = isTvDevice,
        )
        copyTextToClipboard("android-htop-gui debug info", info, R.string.toast_copied_debug_info)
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

    private fun showFirstUseGuide() {
        if (activityDestroyed || isFinishing || guideDialog?.isShowing == true) {
            return
        }
        guideDialog = FirstUseGuideDialog.show(
            activity = this,
            isTvDevice = isTvDevice,
            onCopyDebugInfo = { copyDebugInfoToClipboard() },
        ) {
            guideDialog = null
            waitingForGuideDismiss = false
            appPrefs.markFirstUseGuideSeen()
            syncDefaultFocus()
            if (!hasStartedOnce && lastRows > 0 && lastCols > 0) {
                hasStartedOnce = true
                startSession(activeBackend)
            }
        }
    }

    override fun onDestroy() {
        activityDestroyed = true
        terminalView.removeCallbacks(pendingResizeWinch)
        guideDialog?.dismiss()
        guideDialog = null
        UiTheme.cancelHelpToast()
        tvBarToast?.cancel()
        tvBarToast = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (backCallbackRegistered) {
                backCallback?.let { Api33Impl.unregisterBackCallback(this, it) }
                backCallbackRegistered = false
            }
            backCallback = null
        }
        sessionController.close()
        flavorSessionHost.destroy()
        super.onDestroy()
    }

    private fun dp(value: Int): Int = UiTheme.dp(this, value)

    @RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    private object Api21Impl {
        @Suppress("DEPRECATION")
        fun configureEdgeToEdge(window: Window) {
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        }

        @Suppress("DEPRECATION")
        fun setInsetsListener(view: View, onInsets: (Int, Int, Int, Int) -> Unit) {
            view.setOnApplyWindowInsetsListener { _, windowInsets ->
                onInsets(
                    windowInsets.systemWindowInsetLeft,
                    windowInsets.systemWindowInsetTop,
                    windowInsets.systemWindowInsetRight,
                    windowInsets.systemWindowInsetBottom,
                )
                windowInsets
            }
        }

        fun primaryAbi(): String = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private object Api28Impl {
        fun getLongVersionCode(pkgInfo: PackageInfo): Long = pkgInfo.longVersionCode
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private object Api29Impl {
        fun disableNavBarContrast(window: Window) {
            window.isNavigationBarContrastEnforced = false
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private object Api30Impl {
        fun configureEdgeToEdge(window: Window) {
            val decor = window.decorView
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                @Suppress("DEPRECATION")
                decor.systemUiVisibility =
                    (decor.systemUiVisibility or View.SYSTEM_UI_FLAG_LAYOUT_STABLE) and
                        (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR).inv()
                @Suppress("DEPRECATION")
                window.setDecorFitsSystemWindows(false)
            }
            decor.windowInsetsController?.setSystemBarsAppearance(
                0,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
            )
        }

        fun setInsetsListener(view: View, onInsets: (Int, Int, Int, Int) -> Unit) {
            view.setOnApplyWindowInsetsListener { _, windowInsets ->
                val insets = windowInsets.getInsets(
                    WindowInsets.Type.systemBars() or
                        WindowInsets.Type.displayCutout() or
                        WindowInsets.Type.ime(),
                )
                onInsets(insets.left, insets.top, insets.right, insets.bottom)
                windowInsets
            }
        }

        fun isImeVisible(view: View): Boolean =
            view.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private object Api33Impl {
        fun createBackCallback(onBack: () -> Unit): Any = OnBackInvokedCallback { onBack() }

        fun registerBackCallback(activity: Activity, callback: Any) {
            val cb = callback as? OnBackInvokedCallback ?: return
            activity.onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                cb,
            )
        }

        fun unregisterBackCallback(activity: Activity, callback: Any) {
            val cb = callback as? OnBackInvokedCallback ?: return
            activity.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(cb)
        }

        fun getPackageInfo(pm: PackageManager, packageName: String): PackageInfo =
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
    }

    companion object {
        private const val BUNDLED_HTOP_LIB_NAME = "libhtop_bundled.so"
        private const val BACK_EXIT_WINDOW_MS = 2000L
        private const val RESIZE_WINCH_SETTLE_MS = 120L
    }
}
