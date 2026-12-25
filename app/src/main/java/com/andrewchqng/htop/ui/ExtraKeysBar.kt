package com.andrewchqng.htop.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.isEmpty
import com.andrewchqng.htop.R
import com.andrewchqng.htop.pty.BackendFlavor
import com.andrewchqng.htop.pty.ExecutionBackend
import com.andrewchqng.htop.pty.MonitorMode

class ExtraKeysBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    verticalSidebar: Boolean = false,
    private val showOverscan: Boolean = verticalSidebar,
    private val showTvMenuHint: Boolean = verticalSidebar,
) : LinearLayout(context, attrs), TerminalView.ModifierDelegate {

    constructor(
        context: Context,
        verticalSidebar: Boolean,
        showOverscan: Boolean = verticalSidebar,
        showTvMenuHint: Boolean = verticalSidebar,
    ) : this(context, null, verticalSidebar, showOverscan, showTvMenuHint)

    private var verticalSidebar: Boolean = verticalSidebar

    var onKeyBytes: ((ByteArray) -> Unit)? = null
    var onSpecialKeyCode: ((Int) -> Unit)? = null
    var onToggleKeyboard: (() -> Unit)? = null
    var onZoomDelta: ((Float) -> Unit)? = null
    var onCopyRequested: (() -> Unit)? = null
    var onRestartRequested: (() -> Unit)? = null
    var onSelectMonitorMode: ((MonitorMode) -> Unit)? = null
    var onSelectBackend: ((ExecutionBackend) -> Unit)? = null
    var onSelectOverscan: ((TvOverscanPreset) -> Unit)? = null
    var onSelectFont: ((String) -> Unit)? = null
    var onToggleBarOrientation: (() -> Unit)? = null
    var onMoveFocusUp: (() -> Unit)? = null
    var onBarFocusChanged: ((Boolean) -> Unit)? = null
    var onHelpRequested: (() -> Unit)? = null

    private var ctrlSticky = false
    private var currentMode = MonitorMode.HTOP
    private var currentBackend = ExecutionBackend.ROOT
    private var currentOverscan = TvOverscanPreset.COMPACT
    private var currentFontId = TerminalFont.DEFAULT_FONT_ID
    private var bundledAvailable = true
    private lateinit var ctrlButton: TextView
    private lateinit var modeButton: TextView
    private lateinit var backendButton: TextView
    private var fontButton: TextView? = null
    private var navPopupButton: TextView? = null
    private var fnPopupButton: TextView? = null
    private var moreButton: TextView? = null
    private var overscanButton: TextView? = null
    private var orientationButton: ImageButton? = null
    private var focusHintView: TextView? = null
    private var pendingRow: LinearLayout? = null
    private var verticalScrollView: ScrollView? = null
    private var horizontalScrollView: HorizontalScrollView? = null
    private val activeRepeaters = mutableListOf<Pair<View, Runnable>>()
    private val popupRepeaters = mutableListOf<Pair<View, Runnable>>()
    private var activePopupWindow: PopupWindow? = null

    private val container: LinearLayout = LinearLayout(context)

    init {
        setBackgroundColor(UiTheme.BAR_BG)
        rebuildLayout()
    }

    fun setVerticalSidebar(vertical: Boolean) {
        if (verticalSidebar == vertical) {
            return
        }
        verticalSidebar = vertical
        rebuildLayout()
        setBackend(currentBackend)
        setMonitorMode(currentMode, bundledAvailable)
        setOverscanPreset(currentOverscan)
        updateCtrlStyle()
        updateBarFocusState()
    }

    private fun cancelActiveRepeaters() {
        for ((view, runnable) in activeRepeaters) {
            view.isPressed = false
            view.removeCallbacks(runnable)
        }
        for ((view, runnable) in popupRepeaters) {
            view.isPressed = false
            view.removeCallbacks(runnable)
        }
    }

    private fun dismissPopups() {
        activePopup?.dismiss()
        activePopup = null
        activePopupWindow?.dismiss()
        activePopupWindow = null
    }

    override fun onDetachedFromWindow() {
        cancelActiveRepeaters()
        dismissPopups()
        super.onDetachedFromWindow()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) {
            cancelActiveRepeaters()
        }
    }

    private fun rebuildLayout() {
        cancelActiveRepeaters()
        dismissPopups()
        activeRepeaters.clear()
        popupRepeaters.clear()
        pendingRow = null
        fontButton = null
        navPopupButton = null
        fnPopupButton = null
        moreButton = null
        overscanButton = null
        orientationButton = null
        focusHintView = null
        verticalScrollView = null
        horizontalScrollView = null
        (container.parent as? ViewGroup)?.removeView(container)
        removeAllViews()
        container.removeAllViews()

        orientation = if (verticalSidebar) VERTICAL else HORIZONTAL
        gravity = if (verticalSidebar) Gravity.NO_GRAVITY else Gravity.CENTER_VERTICAL
        container.orientation = if (verticalSidebar) VERTICAL else HORIZONTAL
        if (verticalSidebar) {
            container.gravity = Gravity.NO_GRAVITY
            container.setPadding(dp(4), dp(2), dp(4), dp(4))
        } else {
            container.gravity = Gravity.CENTER_VERTICAL
            container.setPadding(dp(4), dp(3), dp(4), dp(3))
        }

        if (showTvMenuHint) {
            val hint = TextView(context).apply {
                setText(R.string.tv_hint_menu_to_hide)
                setTextColor(UiTheme.CYAN_TEXT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                gravity = Gravity.CENTER
                if (verticalSidebar) {
                    setPadding(dp(4), dp(4), dp(4), dp(4))
                } else {
                    setPadding(dp(6), dp(4), dp(6), dp(4))
                }
                isFocusable = false
                isFocusableInTouchMode = false
                background = UiTheme.createStaticPillDrawable(context, UiTheme.CYAN_FILL, UiTheme.CYAN_STROKE)
            }
            val hintLp = if (verticalSidebar) {
                LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    setMargins(dp(4), dp(4), dp(4), dp(2))
                }
            } else {
                LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    dp(32),
                ).apply {
                    setMargins(dp(4), dp(3), dp(2), dp(3))
                }
            }
            focusHintView = hint
            addView(hint, hintLp)
        }

        if (verticalSidebar) {
            val scroll = ScrollView(context).apply {
                isVerticalScrollBarEnabled = false
                overScrollMode = OVER_SCROLL_NEVER
                addView(
                    container,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ),
                )
            }
            verticalScrollView = scroll
            addView(scroll, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        } else {
            val scroll = HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                overScrollMode = OVER_SCROLL_NEVER
                addView(
                    container,
                    ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)),
                )
            }
            horizontalScrollView = scroll
            addView(
                scroll,
                LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
            )
        }
        buildButtons()
    }

    fun focusFirstButton() {
        verticalScrollView?.scrollTo(0, 0)
        horizontalScrollView?.scrollTo(0, 0)
        backendButton.requestFocus()
    }

    fun focusOrientationButton() {
        verticalScrollView?.post {
            verticalScrollView?.fullScroll(View.FOCUS_DOWN)
            (orientationButton ?: moreButton)?.requestFocus()
        }
        horizontalScrollView?.post {
            horizontalScrollView?.fullScroll(View.FOCUS_RIGHT)
            (orientationButton ?: moreButton)?.requestFocus()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (showTvMenuHint) {
                if (verticalSidebar &&
                    event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT &&
                    findFocus()?.tag == COL_RIGHT
                ) {
                    return true
                }
                if (!verticalSidebar && event.keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    return true
                }
            } else if (verticalSidebar) {
                if (event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && findFocus()?.tag == COL_RIGHT) {
                    onMoveFocusUp?.invoke()
                    return true
                }
            } else if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP ||
                event.keyCode == KeyEvent.KEYCODE_MENU
            ) {
                onMoveFocusUp?.invoke()
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun consumeCtrl(): Boolean {
        if (!ctrlSticky) {
            return false
        }
        ctrlSticky = false
        updateCtrlStyle()
        return true
    }

    private sealed class KeySpec {
        class Action(
            val label: String,
            @param:StringRes val helpTextRes: Int,
            val fullWidth: Boolean = false,
            val assign: ((TextView) -> Unit)? = null,
            val onClick: () -> Unit,
        ) : KeySpec()

        class Bytes(
            val label: String,
            @param:StringRes val helpTextRes: Int,
            val bytes: ByteArray,
        ) : KeySpec()

        class Key(
            val label: String,
            @param:StringRes val helpTextRes: Int,
            val keyCode: Int,
            val repeatable: Boolean = false,
        ) : KeySpec()
    }

    private fun buildButtons() {
        backendButton = addActionButton(ExecutionBackend.ROOT.badge) { showBackendMenu() }
        modeButton = addActionButton(MonitorMode.HTOP.badge) { showMonitorModeMenu() }

        if (!verticalSidebar && !showTvMenuHint) {
            buildCompactHorizontalButtons()
            updateCtrlStyle()
            return
        }

        val specs = buildKeySpecs()
        for (spec in specs) {
            when (spec) {
                is KeySpec.Action -> {
                    val btn = addActionButton(spec.label, fullWidth = spec.fullWidth, onClick = spec.onClick)
                    UiTheme.attachHelpLabel(btn, context.getString(spec.helpTextRes))
                    spec.assign?.invoke(btn)
                }
                is KeySpec.Bytes -> {
                    val btn = addBytesButton(spec.label, spec.bytes)
                    UiTheme.attachHelpLabel(btn, context.getString(spec.helpTextRes))
                }
                is KeySpec.Key -> {
                    val btn = if (spec.repeatable) {
                        addRepeatableKeyButton(spec.label, spec.keyCode)
                    } else {
                        addKeyCodeButton(spec.label, spec.keyCode)
                    }
                    UiTheme.attachHelpLabel(
                        btn,
                        context.getString(spec.helpTextRes),
                        allowLongPress = !spec.repeatable,
                    )
                }
            }
        }
        updateCtrlStyle()

        if (showOverscan) {
            overscanButton = addActionButton(currentOverscan.badge) { showOverscanMenu() }
            orientationButton = addOrientationButton()
        } else {
            orientationButton = addOrientationButton(fullWidth = verticalSidebar)
        }
    }

    private fun buildCompactHorizontalButtons() {
        val kbBtn = addActionButton("KB") { onToggleKeyboard?.invoke() }
        UiTheme.attachHelpLabel(kbBtn, context.getString(R.string.help_key_kb))

        val escBtn = addBytesButton("ESC", byteArrayOf(0x1B))
        UiTheme.attachHelpLabel(escBtn, context.getString(R.string.help_key_esc))

        ctrlButton = addActionButton("CTRL") {
            ctrlSticky = !ctrlSticky
            updateCtrlStyle()
        }
        UiTheme.attachHelpLabel(ctrlButton, context.getString(R.string.help_key_ctrl))

        navPopupButton = addActionButton("↑↓") { showNavPopup() }.also {
            UiTheme.attachHelpLabel(it, context.getString(R.string.help_key_nav_menu))
        }

        fnPopupButton = addActionButton("Fn") { showFnPopup() }.also {
            UiTheme.attachHelpLabel(it, context.getString(R.string.help_key_fn_menu))
        }

        moreButton = addActionButton("⋯") { showMoreMenu() }.also {
            UiTheme.attachHelpLabel(it, context.getString(R.string.help_key_more_menu))
            fontButton = it
        }
    }

    private fun buildKeySpecs(): List<KeySpec> = buildList {
        add(KeySpec.Action("KB", R.string.help_key_kb, fullWidth = verticalSidebar) { onToggleKeyboard?.invoke() })
        add(KeySpec.Bytes("ESC", R.string.help_key_esc, byteArrayOf(0x1B)))
        add(KeySpec.Bytes("TAB", R.string.help_key_tab, byteArrayOf('\t'.code.toByte())))
        add(
            KeySpec.Action(
                label = "CTRL",
                helpTextRes = R.string.help_key_ctrl,
                assign = { ctrlButton = it },
                onClick = {
                    ctrlSticky = !ctrlSticky
                    updateCtrlStyle()
                },
            ),
        )
        if (verticalSidebar) {
            add(KeySpec.Bytes("SPC", R.string.help_key_spc, " ".toByteArray()))
            add(KeySpec.Key("←", R.string.help_key_left, KeyEvent.KEYCODE_DPAD_LEFT, repeatable = true))
            add(KeySpec.Key("→", R.string.help_key_right, KeyEvent.KEYCODE_DPAD_RIGHT, repeatable = true))
            add(KeySpec.Key("↑", R.string.help_key_up, KeyEvent.KEYCODE_DPAD_UP, repeatable = true))
            add(KeySpec.Key("↓", R.string.help_key_down, KeyEvent.KEYCODE_DPAD_DOWN, repeatable = true))
            add(KeySpec.Bytes("/", R.string.help_key_slash, "/".toByteArray()))
            add(KeySpec.Bytes("\\", R.string.help_key_backslash, "\\".toByteArray()))
        } else {
            add(KeySpec.Key("←", R.string.help_key_left, KeyEvent.KEYCODE_DPAD_LEFT, repeatable = true))
            add(KeySpec.Key("↓", R.string.help_key_down, KeyEvent.KEYCODE_DPAD_DOWN, repeatable = true))
            add(KeySpec.Key("↑", R.string.help_key_up, KeyEvent.KEYCODE_DPAD_UP, repeatable = true))
            add(KeySpec.Key("→", R.string.help_key_right, KeyEvent.KEYCODE_DPAD_RIGHT, repeatable = true))
            add(KeySpec.Bytes("/", R.string.help_key_slash, "/".toByteArray()))
            add(KeySpec.Bytes("\\", R.string.help_key_backslash, "\\".toByteArray()))
            add(KeySpec.Bytes("SPC", R.string.help_key_spc, " ".toByteArray()))
        }
        add(KeySpec.Key("PGUP", R.string.help_key_pgup, KeyEvent.KEYCODE_PAGE_UP))
        add(KeySpec.Key("PGDN", R.string.help_key_pgdn, KeyEvent.KEYCODE_PAGE_DOWN))
        add(KeySpec.Key("HOME", R.string.help_key_home, KeyEvent.KEYCODE_MOVE_HOME))
        add(KeySpec.Key("END", R.string.help_key_end, KeyEvent.KEYCODE_MOVE_END))
        val fKeyHelpRes = intArrayOf(
            R.string.help_key_f1,
            R.string.help_key_f2,
            R.string.help_key_f3,
            R.string.help_key_f4,
            R.string.help_key_f5,
            R.string.help_key_f6,
            R.string.help_key_f7,
            R.string.help_key_f8,
            R.string.help_key_f9,
            R.string.help_key_f10,
        )
        for (i in fKeyHelpRes.indices) {
            add(KeySpec.Key("F${i + 1}", fKeyHelpRes[i], KeyEvent.KEYCODE_F1 + i))
        }
        if (verticalSidebar) {
            add(KeySpec.Action("A-", R.string.help_key_zoom_out) { onZoomDelta?.invoke(-1f) })
            add(KeySpec.Action("A+", R.string.help_key_zoom_in) { onZoomDelta?.invoke(+1f) })
            add(KeySpec.Action("Aa", R.string.help_key_font, assign = { fontButton = it }) { showFontMenu() })
            add(KeySpec.Action("CPY", R.string.help_key_copy) { onCopyRequested?.invoke() })
        } else {
            add(KeySpec.Action("CPY", R.string.help_key_copy) { onCopyRequested?.invoke() })
            add(KeySpec.Action("A-", R.string.help_key_zoom_out) { onZoomDelta?.invoke(-1f) })
            add(KeySpec.Action("A+", R.string.help_key_zoom_in) { onZoomDelta?.invoke(+1f) })
            add(KeySpec.Action("Aa", R.string.help_key_font, assign = { fontButton = it }) { showFontMenu() })
        }
        add(KeySpec.Action("↻", R.string.help_key_restart) { onRestartRequested?.invoke() })
        add(KeySpec.Action("?", R.string.help_key_guide) { onHelpRequested?.invoke() })
    }

    fun setMonitorMode(mode: MonitorMode, bundledHtopAvailable: Boolean = true) {
        currentMode = mode
        bundledAvailable = bundledHtopAvailable
        modeButton.text = mode.badge
        val helpDesc = context.getString(
            R.string.cd_monitor_selected,
            monitorDisplayName(mode),
        )
        UiTheme.attachHelpLabel(modeButton, helpDesc)
        when (mode) {
            MonitorMode.HTOP -> applyBadgeStyle(modeButton, UiTheme.SURFACE, UiTheme.BORDER, UiTheme.TEXT_PRIMARY)
            MonitorMode.BUNDLED_HTOP -> applyBadgeStyle(modeButton, UiTheme.GREEN_FILL, UiTheme.GREEN_STROKE, UiTheme.GREEN_TEXT)
            MonitorMode.TOP -> applyBadgeStyle(modeButton, UiTheme.PURPLE_FILL, UiTheme.PURPLE_STROKE, UiTheme.PURPLE_TEXT)
        }
    }

    fun setBackend(backend: ExecutionBackend) {
        currentBackend = backend
        backendButton.text = backend.badge
        val helpDesc = context.getString(
            R.string.cd_backend_selected,
            backendDisplayName(backend),
        )
        UiTheme.attachHelpLabel(backendButton, helpDesc)
        val (fill, stroke, text) = BackendFlavor.badgeColors(backend)
        applyBadgeStyle(backendButton, fill, stroke, text)
    }

    fun setOverscanPreset(preset: TvOverscanPreset) {
        currentOverscan = preset
        val btn = overscanButton ?: return
        btn.text = preset.badge
        UiTheme.attachHelpLabel(btn, context.getString(R.string.cd_overscan_selected, preset.label))
        when (preset) {
            TvOverscanPreset.NONE -> applyBadgeStyle(btn, UiTheme.SURFACE, UiTheme.BORDER, UiTheme.TEXT_MUTED)
            TvOverscanPreset.COMPACT -> applyBadgeStyle(btn, UiTheme.CYAN_FILL, UiTheme.CYAN_STROKE, UiTheme.CYAN_TEXT)
            TvOverscanPreset.STANDARD -> applyBadgeStyle(btn, UiTheme.BLUE_FILL, UiTheme.ACCENT_BLUE, UiTheme.BLUE_TEXT)
            TvOverscanPreset.WIDE -> applyBadgeStyle(btn, UiTheme.AMBER_FILL, UiTheme.AMBER_STROKE, UiTheme.AMBER_TEXT)
        }
    }

    private fun updateBarFocusState() {
        val focused = hasFocus()
        focusHintView?.let { hint ->
            hint.setText(R.string.tv_hint_menu_to_hide)
            if (focused) {
                hint.setTextColor(UiTheme.CYAN_TEXT)
                hint.background = UiTheme.createStaticPillDrawable(context, UiTheme.CYAN_FILL, UiTheme.CYAN_STROKE)
            } else {
                hint.setTextColor(UiTheme.TEXT_MUTED)
                hint.background = UiTheme.createStaticPillDrawable(context, UiTheme.BG_DARK, UiTheme.BORDER)
            }
        }
        onBarFocusChanged?.invoke(focused)
    }

    private fun showBackendMenu() {
        val options = BackendFlavor.menuOptions(context)
        showOptionMenu(backendButton, options, currentBackend) { selected ->
            onSelectBackend?.invoke(selected)
        }
    }

    private fun showMonitorModeMenu() {
        val options = buildList {
            add(MonitorMode.HTOP to context.getString(R.string.monitor_system_htop))
            if (bundledAvailable) {
                add(MonitorMode.BUNDLED_HTOP to context.getString(R.string.monitor_bundled_htop))
            }
            add(MonitorMode.TOP to context.getString(R.string.monitor_system_top))
        }
        showOptionMenu(modeButton, options, currentMode) { selected ->
            onSelectMonitorMode?.invoke(selected)
        }
    }

    private fun backendDisplayName(backend: ExecutionBackend): String =
        BackendFlavor.displayName(context, backend)

    private fun monitorDisplayName(mode: MonitorMode): String = when (mode) {
        MonitorMode.HTOP -> context.getString(R.string.monitor_system_htop)
        MonitorMode.BUNDLED_HTOP -> context.getString(R.string.monitor_bundled_htop)
        MonitorMode.TOP -> context.getString(R.string.monitor_system_top)
    }

    fun setFontId(fontId: String) {
        currentFontId = fontId
    }

    private fun showFontMenu() {
        val anchor = fontButton ?: moreButton ?: return
        val defaultLabel = context.getString(R.string.font_default_monospace)
        val monoSuffix = context.getString(R.string.font_mono_badge)
        val options = TerminalFont.loadOptions(defaultLabel).map { option ->
            val label = if (option.isMonospace && option.id != TerminalFont.DEFAULT_FONT_ID) {
                "${option.displayName} ($monoSuffix)"
            } else {
                option.displayName
            }
            option.id to label
        }
        showOptionMenu(anchor, options, currentFontId) { selected ->
            currentFontId = selected
            onSelectFont?.invoke(selected)
        }
    }

    private fun makePopupCard(): LinearLayout = LinearLayout(context).apply {
        orientation = VERTICAL
        setPadding(dp(6), dp(6), dp(6), dp(6))
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(10).toFloat()
            setColor(UiTheme.BAR_BG)
            setStroke(dp(1).coerceAtLeast(1), UiTheme.BORDER)
        }
    }

    private fun makePopupKey(
        label: String,
        minW: Int = dp(48),
        heightPx: Int = dp(38),
        btn: TextView = TextView(context),
    ): TextView = btn.apply {
        text = label
        setTextColor(UiTheme.TEXT_PRIMARY)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        typeface = Typeface.MONOSPACE
        gravity = Gravity.CENTER
        minWidth = minW
        setPadding(dp(8), dp(4), dp(8), dp(4))
        isFocusable = true
        isFocusableInTouchMode = false
        background = UiTheme.createPillDrawable(context, UiTheme.SURFACE, UiTheme.BORDER)
        layoutParams = LayoutParams(minW, heightPx).apply {
            marginEnd = dp(4)
        }
    }

    private fun makePopupRow(bottomMarginDp: Int = 4): LinearLayout = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(bottomMarginDp)
        }
    }

    private fun showNavPopup() {
        val anchor = navPopupButton ?: return
        val card = makePopupCard()

        val rowArrows = makePopupRow()
        val arrows = listOf(
            "←" to KeyEvent.KEYCODE_DPAD_LEFT,
            "↓" to KeyEvent.KEYCODE_DPAD_DOWN,
            "↑" to KeyEvent.KEYCODE_DPAD_UP,
            "→" to KeyEvent.KEYCODE_DPAD_RIGHT,
        )
        for ((idx, pair) in arrows.withIndex()) {
            val (label, keyCode) = pair
            val btn = attachRepeatableBehavior(
                makePopupKey(label, minW = dp(52), btn = RepeatableKeyButton(context)) as RepeatableKeyButton,
                keyCode,
                popupRepeaters,
            )
            if (idx == arrows.lastIndex) {
                (btn.layoutParams as LayoutParams).marginEnd = 0
            }
            rowArrows.addView(btn)
        }
        card.addView(rowArrows)

        val rowNav = makePopupRow()
        val navKeys = listOf(
            "PGUP" to KeyEvent.KEYCODE_PAGE_UP,
            "PGDN" to KeyEvent.KEYCODE_PAGE_DOWN,
            "HOME" to KeyEvent.KEYCODE_MOVE_HOME,
            "END" to KeyEvent.KEYCODE_MOVE_END,
        )
        for ((idx, pair) in navKeys.withIndex()) {
            val (label, keyCode) = pair
            val btn = makePopupKey(label, minW = dp(52))
            btn.setOnClickListener { onSpecialKeyCode?.invoke(keyCode) }
            if (idx == navKeys.lastIndex) {
                (btn.layoutParams as LayoutParams).marginEnd = 0
            }
            rowNav.addView(btn)
        }
        card.addView(rowNav)

        val rowExtras = makePopupRow(bottomMarginDp = 0)
        val extraBytes = listOf(
            "TAB" to byteArrayOf('\t'.code.toByte()),
            "SPC" to " ".toByteArray(),
            "/" to "/".toByteArray(),
            "\\" to "\\".toByteArray(),
        )
        for ((idx, pair) in extraBytes.withIndex()) {
            val (label, bytes) = pair
            val btn = makePopupKey(label, minW = dp(52))
            btn.setOnClickListener { sendBytesWithCtrl(bytes) }
            if (idx == extraBytes.lastIndex) {
                (btn.layoutParams as LayoutParams).marginEnd = 0
            }
            rowExtras.addView(btn)
        }
        card.addView(rowExtras)

        showFloatingPopup(anchor, card)
    }

    private fun showFnPopup() {
        val anchor = fnPopupButton ?: return
        val card = makePopupCard()
        val labels = listOf(
            "F1\nHelp", "F2\nSetup", "F3\nSrch", "F4\nFltr", "F5\nTree",
            "F6\nSort", "F7\nNic-", "F8\nNic+", "F9\nKill", "F10\nQuit",
        )
        for (rowIdx in 0..1) {
            val row = makePopupRow(bottomMarginDp = if (rowIdx == 0) 4 else 0)
            for (colIdx in 0..4) {
                val i = rowIdx * 5 + colIdx
                val btn = makePopupKey(labels[i], minW = dp(52), heightPx = dp(44))
                btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                btn.setOnClickListener {
                    activePopupWindow?.dismiss()
                    onSpecialKeyCode?.invoke(KeyEvent.KEYCODE_F1 + i)
                }
                if (colIdx == 4) {
                    (btn.layoutParams as LayoutParams).marginEnd = 0
                }
                row.addView(btn)
            }
            card.addView(row)
        }
        showFloatingPopup(anchor, card)
    }

    private fun showMoreMenu() {
        val anchor = moreButton ?: return
        dismissPopups()
        val popup = PopupMenu(context, anchor)
        activePopup = popup
        popup.setOnDismissListener {
            if (activePopup === popup) {
                activePopup = null
            }
        }
        val items = buildList {
            add(MORE_ZOOM_IN to context.getString(R.string.menu_zoom_in))
            add(MORE_ZOOM_OUT to context.getString(R.string.menu_zoom_out))
            add(MORE_FONT to context.getString(R.string.menu_font))
            add(MORE_COPY to context.getString(R.string.menu_copy_screen))
            add(MORE_RESTART to context.getString(R.string.menu_restart))
            add(MORE_GUIDE to context.getString(R.string.menu_guide))
            if (showOverscan) {
                add(MORE_OVERSCAN to context.getString(R.string.menu_overscan))
            }
            add(MORE_VERTICAL_BAR to context.getString(R.string.cd_switch_bar_vertical))
        }
        items.forEachIndexed { index, (id, label) ->
            popup.menu.add(0, id, index, label)
        }
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MORE_ZOOM_IN -> onZoomDelta?.invoke(+1f)
                MORE_ZOOM_OUT -> onZoomDelta?.invoke(-1f)
                MORE_FONT -> anchor.post { showFontMenu() }
                MORE_COPY -> onCopyRequested?.invoke()
                MORE_RESTART -> onRestartRequested?.invoke()
                MORE_GUIDE -> onHelpRequested?.invoke()
                MORE_OVERSCAN -> anchor.post { showOverscanMenu() }
                MORE_VERTICAL_BAR -> onToggleBarOrientation?.invoke()
                else -> return@setOnMenuItemClickListener false
            }
            true
        }
        popup.show()
    }

    private fun showFloatingPopup(anchor: View, content: View) {
        dismissPopups()
        content.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val popupW = content.measuredWidth
        val popupH = content.measuredHeight
        val popup = PopupWindow(content, popupW, popupH, true).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
            elevation = dp(8).toFloat()
            setOnDismissListener {
                cancelActiveRepeaters()
                popupRepeaters.clear()
                if (activePopupWindow === this) {
                    activePopupWindow = null
                }
            }
        }
        activePopupWindow = popup
        val xOff = (anchor.width - popupW) / 2
        val yOff = -(anchor.height + popupH + dp(8))
        val loc = IntArray(2)
        anchor.getLocationOnScreen(loc)
        val screenW = resources.displayMetrics.widthPixels
        val margin = dp(6)
        val desiredX = loc[0] + xOff
        val clampedXOff = xOff + when {
            desiredX < margin -> margin - desiredX
            desiredX + popupW > screenW - margin -> (screenW - margin) - (desiredX + popupW)
            else -> 0
        }
        popup.showAsDropDown(anchor, clampedXOff, yOff)
    }

    private fun showOverscanMenu() {
        val anchor = overscanButton ?: return
        val options = TvOverscanPreset.entries.map { it to it.label }
        showOptionMenu(anchor, options, currentOverscan) { selected ->
            onSelectOverscan?.invoke(selected)
        }
    }

    private var activePopup: PopupMenu? = null

    private fun <T> showOptionMenu(
        anchor: TextView,
        options: List<Pair<T, String>>,
        current: T,
        onSelected: (T) -> Unit,
    ) {
        dismissPopups()
        val popup = PopupMenu(context, anchor)
        activePopup = popup
        popup.setOnDismissListener {
            if (activePopup === popup) {
                activePopup = null
            }
        }
        options.forEachIndexed { index, (option, label) ->
            val title = if (option == current) "✓ $label" else label
            popup.menu.add(0, index, index, title)
        }
        popup.setOnMenuItemClickListener { item ->
            val selected = options.getOrNull(item.itemId)?.first ?: return@setOnMenuItemClickListener false
            if (selected != current) {
                onSelected(selected)
            }
            true
        }
        popup.show()
    }

    private fun applyBadgeStyle(button: TextView, fill: Int, stroke: Int, textColor: Int) {
        button.background = UiTheme.createPillDrawable(context, fill, stroke)
        button.setTextColor(textColor)
    }

    private class RepeatableKeyButton(context: Context) : TextView(context) {
        override fun performClick(): Boolean {
            super.performClick()
            return true
        }
    }

    private fun <T : TextView> makeButton(label: String, btn: T, fullWidth: Boolean = false): T {
        btn.apply {
            text = label
            setTextColor(UiTheme.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (verticalSidebar) 11f else 12f)
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            minWidth = if (verticalSidebar) 0 else dp(40)
            if (verticalSidebar) {
                setPadding(dp(4), dp(2), dp(4), dp(2))
            } else {
                setPadding(dp(9), dp(4), dp(9), dp(4))
            }
            isFocusable = true
            isFocusableInTouchMode = false
            background = UiTheme.createPillDrawable(context, UiTheme.SURFACE, UiTheme.BORDER)
            setOnFocusChangeListener { _, _ -> post { updateBarFocusState() } }
        }
        attachViewToLayout(btn, fullWidth)
        return btn
    }

    private fun attachViewToLayout(view: View, fullWidth: Boolean = false) {
        if (verticalSidebar) {
            if (fullWidth) {
                pendingRow = null
                view.tag = COL_RIGHT
                val lp = LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(28),
                ).apply {
                    bottomMargin = dp(3)
                }
                container.addView(view, lp)
                return
            }
            val rowLayout = pendingRow ?: LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }.also { newRow ->
                pendingRow = newRow
                val rowLp = LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    bottomMargin = dp(3)
                }
                container.addView(newRow, rowLp)
            }
            val isFirstCol = rowLayout.isEmpty()
            view.tag = if (isFirstCol) COL_LEFT else COL_RIGHT
            val cellLp = LayoutParams(0, dp(28), 1f).apply {
                marginEnd = if (isFirstCol) dp(3) else 0
            }
            rowLayout.addView(view, cellLp)
            if (!isFirstCol) {
                pendingRow = null
            }
        } else {
            val lp = LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(32),
            ).apply {
                marginEnd = dp(4)
            }
            container.addView(view, lp)
        }
    }

    private fun addOrientationButton(fullWidth: Boolean = false): ImageButton {
        val btn = ImageButton(context).apply {
            setImageResource(
                if (verticalSidebar) R.drawable.ic_bar_to_horizontal else R.drawable.ic_bar_to_vertical,
            )
            scaleType = ImageView.ScaleType.CENTER
            val desc = context.getString(
                if (verticalSidebar) R.string.cd_switch_bar_horizontal else R.string.cd_switch_bar_vertical,
            )
            UiTheme.attachHelpLabel(this, desc)
            minimumWidth = if (verticalSidebar) 0 else dp(40)
            if (verticalSidebar) {
                setPadding(dp(4), dp(2), dp(4), dp(2))
            } else {
                setPadding(dp(9), dp(4), dp(9), dp(4))
            }
            isFocusable = true
            isFocusableInTouchMode = false
            background = UiTheme.createPillDrawable(context, UiTheme.SURFACE, UiTheme.BORDER)
            setOnFocusChangeListener { _, _ -> post { updateBarFocusState() } }
            setOnClickListener { onToggleBarOrientation?.invoke() }
        }
        attachViewToLayout(btn, fullWidth)
        return btn
    }

    private fun makeButton(label: String, fullWidth: Boolean = false): TextView =
        makeButton(label, TextView(context), fullWidth)

    private fun addActionButton(label: String, fullWidth: Boolean = false, onClick: () -> Unit): TextView {
        val btn = makeButton(label, fullWidth)
        btn.setOnClickListener { onClick() }
        return btn
    }

    private fun sendBytesWithCtrl(bytes: ByteArray) {
        val ctrl = consumeCtrl()
        val out = if (ctrl && bytes.size == 1) {
            InputEncoder.encodeText(
                bytes[0].toInt().toChar().toString(),
                ctrl = true,
                alt = false,
            )
        } else {
            bytes
        }
        onKeyBytes?.invoke(out)
    }

    private fun addBytesButton(label: String, bytes: ByteArray): TextView {
        val btn = makeButton(label)
        btn.setOnClickListener { sendBytesWithCtrl(bytes) }
        return btn
    }

    private fun addKeyCodeButton(label: String, keyCode: Int): TextView {
        val btn = makeButton(label)
        btn.setOnClickListener { onSpecialKeyCode?.invoke(keyCode) }
        return btn
    }

    private fun addRepeatableKeyButton(label: String, keyCode: Int): TextView =
        attachRepeatableBehavior(makeButton(label, RepeatableKeyButton(context)), keyCode, activeRepeaters)

    private fun attachRepeatableBehavior(
        btn: RepeatableKeyButton,
        keyCode: Int,
        registry: MutableList<Pair<View, Runnable>>,
    ): TextView {
        val repeater = object : Runnable {
            override fun run() {
                onSpecialKeyCode?.invoke(keyCode)
                btn.postDelayed(this, 55L)
            }
        }
        registry.add(btn to repeater)
        btn.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    onSpecialKeyCode?.invoke(keyCode)
                    v.removeCallbacks(repeater)
                    v.postDelayed(repeater, 320L)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    v.removeCallbacks(repeater)
                    v.performClick()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    v.removeCallbacks(repeater)
                    true
                }
                else -> false
            }
        }
        btn.setOnKeyListener { _, key, event ->
            if (key == KeyEvent.KEYCODE_DPAD_CENTER ||
                key == KeyEvent.KEYCODE_ENTER ||
                key == KeyEvent.KEYCODE_NUMPAD_ENTER
            ) {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    onSpecialKeyCode?.invoke(keyCode)
                }
                true
            } else {
                false
            }
        }
        return btn
    }

    private fun updateCtrlStyle() {
        if (ctrlSticky) {
            ctrlButton.background = UiTheme.createPillDrawable(context, UiTheme.ACCENT_BLUE_FILL, UiTheme.ACCENT_BLUE)
            ctrlButton.setTextColor(UiTheme.WHITE)
        } else {
            ctrlButton.background = UiTheme.createPillDrawable(context, UiTheme.SURFACE, UiTheme.BORDER)
            ctrlButton.setTextColor(UiTheme.TEXT_PRIMARY)
        }
    }

    private fun dp(value: Int): Int = UiTheme.dp(context, value)

    companion object {
        private const val COL_LEFT = "col_left"
        private const val COL_RIGHT = "col_right"
        private const val MORE_ZOOM_IN = 1
        private const val MORE_ZOOM_OUT = 2
        private const val MORE_FONT = 3
        private const val MORE_COPY = 4
        private const val MORE_RESTART = 5
        private const val MORE_GUIDE = 6
        private const val MORE_OVERSCAN = 7
        private const val MORE_VERTICAL_BAR = 8
    }
}
