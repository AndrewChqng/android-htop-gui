package com.andrewchqng.htop.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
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
    private var fnPopupButton: TextView? = null
    private var overflowButton: TextView? = null
    private var overscanButton: TextView? = null
    private var orientationButton: ImageButton? = null
    private var focusHintView: TextView? = null
    private var pendingRow: LinearLayout? = null
    private var verticalScrollView: ScrollView? = null
    private var horizontalScrollView: HorizontalScrollView? = null
    private val activeRepeaters = mutableListOf<Pair<View, Runnable>>()
    private val popupRepeaters = mutableListOf<Pair<View, Runnable>>()
    private val flowEntries = mutableListOf<FlowEntry>()
    private var overflowEntries: List<FlowEntry> = emptyList()
    private var lastOverflowWidth = -1
    private var activePopupWindow: PopupWindow? = null

    private data class FlowEntry(
        val view: View,
        val spec: KeySpec?,
        val isOrientationToggle: Boolean = false,
        val isOverscanToggle: Boolean = false,
    )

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
        rebuildAndRestoreState()
    }

    private fun useDynamicOverflow(): Boolean = !verticalSidebar && !showTvMenuHint

    private fun rebuildAndRestoreState() {
        rebuildLayout()
        setBackend(currentBackend)
        setMonitorMode(currentMode, bundledAvailable)
        setOverscanPreset(currentOverscan)
        updateCtrlStyle()
        updateBarFocusState()
        if (useDynamicOverflow() && width > 0) {
            post { applyDynamicOverflow(width, force = true) }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (useDynamicOverflow() && w > 0 && w != oldw) {
            post {
                if (isAttachedToWindowCompat()) {
                    applyDynamicOverflow(w)
                }
            }
        }
    }

    private fun isAttachedToWindowCompat(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) isAttachedToWindow else windowToken != null

    private fun applyDynamicOverflow(barWidthPx: Int, force: Boolean = false) {
        if (!useDynamicOverflow() || barWidthPx <= 0) {
            return
        }
        if (!force && barWidthPx == lastOverflowWidth) {
            return
        }
        val moreBtn = overflowButton ?: return
        lastOverflowWidth = barWidthPx

        val availW = (barWidthPx - paddingLeft - paddingRight - container.paddingLeft - container.paddingRight)
            .coerceAtLeast(0)

        fun measureOuterWidth(view: View): Int {
            view.measure(
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            val lp = view.layoutParams as? MarginLayoutParams
            return view.measuredWidth + (lp?.leftMargin ?: 0) + (lp?.rightMargin ?: 0)
        }

        val fixedW = measureOuterWidth(backendButton) + measureOuterWidth(modeButton)
        val moreW = measureOuterWidth(moreBtn)
        val itemWidths = IntArray(flowEntries.size) { i -> measureOuterWidth(flowEntries[i].view) }
        val totalFlowW = itemWidths.sum()

        if (fixedW + totalFlowW <= availW) {
            for (entry in flowEntries) {
                entry.view.visibility = View.VISIBLE
            }
            overflowEntries = emptyList()
            moreBtn.visibility = View.GONE
            return
        }

        val budget = (availW - fixedW - moreW).coerceAtLeast(0)
        var used = 0
        val hidden = mutableListOf<FlowEntry>()
        var overflowStarted = false
        for (i in flowEntries.indices) {
            val entry = flowEntries[i]
            val itemW = itemWidths[i]
            if (!overflowStarted && used + itemW <= budget) {
                entry.view.visibility = View.VISIBLE
                used += itemW
            } else {
                overflowStarted = true
                entry.view.visibility = View.GONE
                hidden.add(entry)
            }
        }
        overflowEntries = hidden
        moreBtn.visibility = if (hidden.isNotEmpty()) View.VISIBLE else View.GONE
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
        flowEntries.clear()
        overflowEntries = emptyList()
        lastOverflowWidth = -1
        pendingRow = null
        fontButton = null
        fnPopupButton = null
        overflowButton = null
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
            if (useDynamicOverflow()) {
                overflowButton = TextView(context).apply {
                    text = "..."
                    setTextColor(UiTheme.TEXT_PRIMARY)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    typeface = Typeface.MONOSPACE
                    gravity = Gravity.CENTER
                    minWidth = dp(40)
                    setPadding(dp(9), dp(4), dp(9), dp(4))
                    isFocusable = true
                    isFocusableInTouchMode = false
                    background = UiTheme.createPillDrawable(context, UiTheme.SURFACE, UiTheme.BORDER)
                    setOnFocusChangeListener { _, _ -> post { updateBarFocusState() } }
                    setOnClickListener { showOverflowPopup() }
                    visibility = View.GONE
                    UiTheme.attachHelpLabel(this, context.getString(R.string.help_key_more_menu))
                }.also { moreBtn ->
                    addView(
                        moreBtn,
                        LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)).apply {
                            leftMargin = dp(2)
                            rightMargin = dp(4)
                        },
                    )
                }
            }
        }
        buildButtons()
        if (useDynamicOverflow() && width > 0) {
            post { applyDynamicOverflow(width, force = true) }
        }
    }

    fun focusFirstButton() {
        verticalScrollView?.scrollTo(0, 0)
        horizontalScrollView?.scrollTo(0, 0)
        backendButton.requestFocus()
    }

    fun focusOrientationButton() {
        verticalScrollView?.post {
            verticalScrollView?.fullScroll(View.FOCUS_DOWN)
            (orientationButton?.takeIf { it.visibility == View.VISIBLE } ?: overflowButton)?.requestFocus()
        }
        horizontalScrollView?.post {
            horizontalScrollView?.fullScroll(View.FOCUS_RIGHT)
            (orientationButton?.takeIf { it.visibility == View.VISIBLE } ?: overflowButton)?.requestFocus()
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

        val specs = buildKeySpecs()
        for (spec in specs) {
            val btn = when (spec) {
                is KeySpec.Action -> {
                    addActionButton(spec.label, fullWidth = spec.fullWidth, onClick = spec.onClick).also {
                        UiTheme.attachHelpLabel(it, context.getString(spec.helpTextRes))
                        spec.assign?.invoke(it)
                    }
                }
                is KeySpec.Bytes -> {
                    addBytesButton(spec.label, spec.bytes).also {
                        UiTheme.attachHelpLabel(it, context.getString(spec.helpTextRes))
                    }
                }
                is KeySpec.Key -> {
                    val created = if (spec.repeatable) {
                        addRepeatableKeyButton(spec.label, spec.keyCode)
                    } else {
                        addKeyCodeButton(spec.label, spec.keyCode)
                    }
                    created.also {
                        UiTheme.attachHelpLabel(
                            it,
                            context.getString(spec.helpTextRes),
                            allowLongPress = !spec.repeatable,
                        )
                    }
                }
            }
            if (useDynamicOverflow()) {
                flowEntries += FlowEntry(btn, spec)
            }
        }
        updateCtrlStyle()

        if (showOverscan) {
            overscanButton = addActionButton(currentOverscan.badge) { showOverscanMenu() }.also {
                if (useDynamicOverflow()) {
                    flowEntries += FlowEntry(it, spec = null, isOverscanToggle = true)
                }
            }
            orientationButton = addOrientationButton().also {
                if (useDynamicOverflow()) {
                    flowEntries += FlowEntry(it, spec = null, isOrientationToggle = true)
                }
            }
        } else {
            orientationButton = addOrientationButton(fullWidth = verticalSidebar).also {
                if (useDynamicOverflow()) {
                    flowEntries += FlowEntry(it, spec = null, isOrientationToggle = true)
                }
            }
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
        if (useDynamicOverflow()) {
            add(
                KeySpec.Action(
                    label = "Fn",
                    helpTextRes = R.string.help_key_fn_menu,
                    assign = { fnPopupButton = it },
                    onClick = { showFnPopup(fnPopupButton ?: overflowButton) },
                ),
            )
        } else {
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
        if (useDynamicOverflow() && width > 0) {
            post { applyDynamicOverflow(width, force = true) }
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
        if (useDynamicOverflow() && width > 0) {
            post { applyDynamicOverflow(width, force = true) }
        }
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

    private var fontLoadSeq = 0

    private fun showFontMenu() {
        val anchor = fontButton?.takeIf { it.visibility == View.VISIBLE } ?: overflowButton ?: return
        val defaultLabel = context.getString(R.string.font_default_monospace)
        val monoSuffix = context.getString(R.string.font_mono_badge)
        val seq = ++fontLoadSeq
        TerminalFont.loadOptionsAsync(defaultLabel) { loaded ->
            post {
                if (seq != fontLoadSeq || !isAttachedToWindowCompat()) {
                    return@post
                }
                val liveAnchor = fontButton?.takeIf { it.visibility == View.VISIBLE } ?: overflowButton ?: return@post
                if (liveAnchor.windowToken == null) {
                    return@post
                }
                val options = loaded.map { option ->
                    val label = if (option.isMonospace && option.id != TerminalFont.DEFAULT_FONT_ID) {
                        "${option.displayName} ($monoSuffix)"
                    } else {
                        option.displayName
                    }
                    option.id to label
                }
                showOptionMenu(liveAnchor, options, currentFontId) { selected ->
                    currentFontId = selected
                    onSelectFont?.invoke(selected)
                }
            }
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
            UiTheme.setMarginEnd(this, dp(4))
        }
    }

    private fun makePopupRow(bottomMarginDp: Int = 4): LinearLayout = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(bottomMarginDp)
        }
    }

    private fun showFnPopup(anchor: View?) {
        val target = anchor ?: return
        val card = makePopupCard()
        for (rowIdx in 0..1) {
            val row = makePopupRow(bottomMarginDp = if (rowIdx == 0) 4 else 0)
            for (colIdx in 0..4) {
                val i = rowIdx * 5 + colIdx
                val btn = makePopupKey("F${i + 1}\n${F_KEY_SHORT_HINTS[i]}", minW = dp(56), heightPx = dp(44))
                btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                btn.setOnClickListener {
                    dismissPopups()
                    onSpecialKeyCode?.invoke(KeyEvent.KEYCODE_F1 + i)
                }
                if (colIdx == 4) {
                    UiTheme.setMarginEnd(btn.layoutParams as LayoutParams, 0)
                }
                row.addView(btn)
            }
            card.addView(row)
        }
        showFloatingPopup(target, card)
    }

    private fun showOverflowPopup() {
        val anchor = overflowButton ?: return
        val items = overflowEntries
        if (items.isEmpty()) {
            return
        }
        val card = makePopupCard()
        val maxCardWidth = (resources.displayMetrics.widthPixels - dp(24)).coerceAtLeast(dp(200))
        val innerMaxWidth = (maxCardWidth - dp(12)).coerceAtLeast(dp(180))

        var currentRow: LinearLayout? = null
        var currentRowWidth = 0
        val gap = dp(4)

        fun addToRow(btn: View, btnWidth: Int, btnHeight: Int = dp(38)) {
            val lp = LayoutParams(btnWidth, btnHeight).apply {
                UiTheme.setMarginEnd(this, gap)
            }
            btn.layoutParams = lp
            val prevRow = currentRow
            if (prevRow == null || currentRowWidth + btnWidth > innerMaxWidth) {
                if (prevRow != null && prevRow.childCount > 0) {
                    (prevRow.getChildAt(prevRow.childCount - 1).layoutParams as? LayoutParams)?.let {
                        UiTheme.setMarginEnd(it, 0)
                    }
                }
                val nextRow = makePopupRow(bottomMarginDp = 4)
                card.addView(nextRow)
                currentRow = nextRow
                currentRowWidth = 0
            }
            currentRow?.addView(btn)
            currentRowWidth += btnWidth + gap
        }

        for (entry in items) {
            when {
                entry.isOverscanToggle -> {
                    val btn = makePopupKey(currentOverscan.badge, minW = dp(52))
                    btn.setOnClickListener {
                        dismissPopups()
                        anchor.post { showOverscanMenu() }
                    }
                    addToRow(btn, dp(52))
                }
                entry.isOrientationToggle -> {
                    val btn = ImageButton(context).apply {
                        setImageResource(R.drawable.ic_bar_to_vertical)
                        scaleType = ImageView.ScaleType.CENTER
                        contentDescription = context.getString(R.string.cd_switch_bar_vertical)
                        background = UiTheme.createPillDrawable(context, UiTheme.SURFACE, UiTheme.BORDER)
                        setPadding(dp(8), dp(4), dp(8), dp(4))
                        isFocusable = true
                        isFocusableInTouchMode = false
                        setOnClickListener {
                            dismissPopups()
                            onToggleBarOrientation?.invoke()
                        }
                    }
                    addToRow(btn, dp(52))
                }
                entry.spec is KeySpec.Key -> {
                    val spec = entry.spec
                    val isFKey = spec.keyCode in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F10
                    val fHint = if (isFKey) F_KEY_SHORT_HINTS[spec.keyCode - KeyEvent.KEYCODE_F1] else null
                    val label = if (fHint != null) "${spec.label}\n$fHint" else spec.label
                    val btnW = if (fHint != null) dp(56) else dp(52)
                    val btnH = if (fHint != null) dp(44) else dp(38)
                    val baseBtn = if (spec.repeatable) RepeatableKeyButton(context) else TextView(context)
                    val btn = makePopupKey(label, minW = btnW, heightPx = btnH, btn = baseBtn)
                    if (fHint != null) {
                        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                    }
                    if (spec.repeatable) {
                        attachRepeatableBehavior(btn as RepeatableKeyButton, spec.keyCode, popupRepeaters)
                    } else {
                        btn.setOnClickListener {
                            if (isFKey) {
                                dismissPopups()
                            }
                            onSpecialKeyCode?.invoke(spec.keyCode)
                        }
                    }
                    addToRow(btn, btnW, btnH)
                }
                entry.spec is KeySpec.Bytes -> {
                    val spec = entry.spec
                    val btn = makePopupKey(spec.label, minW = dp(52))
                    btn.setOnClickListener { sendBytesWithCtrl(spec.bytes) }
                    addToRow(btn, dp(52))
                }
                entry.spec is KeySpec.Action -> {
                    val spec = entry.spec
                    val btn = makePopupKey(spec.label, minW = dp(52))
                    btn.setOnClickListener {
                        dismissPopups()
                        when (spec.label) {
                            "Aa" -> anchor.post { showFontMenu() }
                            "Fn" -> anchor.post { showFnPopup(anchor) }
                            else -> spec.onClick()
                        }
                    }
                    addToRow(btn, dp(52))
                }
            }
        }
        (currentRow?.getChildAt(currentRow.childCount - 1)?.layoutParams as? LayoutParams)?.let {
            UiTheme.setMarginEnd(it, 0)
        }
        (currentRow?.layoutParams as? LayoutParams)?.bottomMargin = 0

        showFloatingPopup(anchor, card)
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                elevation = dp(8).toFloat()
            }
            setOnDismissListener {
                cancelActiveRepeaters()
                popupRepeaters.clear()
                if (activePopupWindow === this) {
                    activePopupWindow = null
                }
            }
        }
        activePopupWindow = popup
        val loc = IntArray(2)
        anchor.getLocationOnScreen(loc)
        val visibleFrame = Rect()
        anchor.getWindowVisibleDisplayFrame(visibleFrame)
        if (visibleFrame.isEmpty) {
            visibleFrame.set(0, 0, resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
        }
        val margin = dp(6)
        val desiredX = loc[0] + (anchor.width - popupW) / 2
        val desiredY = loc[1] - popupH - dp(8)
        val minX = visibleFrame.left + margin
        val maxX = (visibleFrame.right - margin - popupW).coerceAtLeast(minX)
        val minY = visibleFrame.top + margin
        val maxY = (visibleFrame.bottom - margin - popupH).coerceAtLeast(minY)
        val clampedX = desiredX.coerceIn(minX, maxX)
        val clampedY = desiredY.coerceIn(minY, maxY)
        popup.showAtLocation(anchor, Gravity.NO_GRAVITY, clampedX, clampedY)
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
                UiTheme.setMarginEnd(this, if (isFirstCol) dp(3) else 0)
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
                UiTheme.setMarginEnd(this, dp(4))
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
        private val F_KEY_SHORT_HINTS = arrayOf(
            "Help", "Setup", "Srch", "Fltr", "Tree",
            "Sort", "Nic-", "Nic+", "Kill", "Quit",
        )
    }
}
