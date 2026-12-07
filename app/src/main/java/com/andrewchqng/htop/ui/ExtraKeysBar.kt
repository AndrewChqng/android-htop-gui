package com.andrewchqng.htop.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.util.AttributeSet
import android.util.StateSet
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
import android.widget.ScrollView
import android.widget.TextView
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
    var onToggleBarOrientation: (() -> Unit)? = null
    var onMoveFocusUp: (() -> Unit)? = null
    var onBarFocusChanged: ((Boolean) -> Unit)? = null

    private var ctrlSticky = false
    private var currentMode = MonitorMode.HTOP
    private var currentBackend = ExecutionBackend.ROOT
    private var currentOverscan = TvOverscanPreset.COMPACT
    private var bundledAvailable = true
    private lateinit var ctrlButton: TextView
    private lateinit var modeButton: TextView
    private lateinit var backendButton: TextView
    private var overscanButton: TextView? = null
    private var orientationButton: ImageButton? = null
    private var focusHintView: TextView? = null
    private var pendingRow: LinearLayout? = null
    private var verticalScrollView: ScrollView? = null
    private var horizontalScrollView: HorizontalScrollView? = null

    private val container: LinearLayout = LinearLayout(context)

    init {
        setBackgroundColor(0xFF161B22.toInt())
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

    private fun rebuildLayout() {
        pendingRow = null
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
                setTextColor(0xFF67E8F9.toInt())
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
                background = createStaticPillDrawable(0xFF132F38.toInt(), 0xFF22D3EE.toInt())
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
            orientationButton?.requestFocus()
        }
        horizontalScrollView?.post {
            horizontalScrollView?.fullScroll(View.FOCUS_RIGHT)
            orientationButton?.requestFocus()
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

    override fun isCtrlActive(): Boolean = ctrlSticky

    override fun consumeCtrl(): Boolean {
        if (!ctrlSticky) {
            return false
        }
        ctrlSticky = false
        updateCtrlStyle()
        return true
    }

    private fun buildButtons() {
        backendButton = addActionButton(ExecutionBackend.ROOT.badge) { showBackendMenu() }
        modeButton = addActionButton(MonitorMode.HTOP.badge) { showMonitorModeMenu() }

        if (verticalSidebar) {
            addActionButton("KB", fullWidth = true) { onToggleKeyboard?.invoke() }
            addBytesButton("ESC", byteArrayOf(0x1B))
            addBytesButton("TAB", byteArrayOf('\t'.code.toByte()))
            ctrlButton = addActionButton("CTRL") {
                ctrlSticky = !ctrlSticky
                updateCtrlStyle()
            }
            addBytesButton("SPC", " ".toByteArray())
            updateCtrlStyle()

            addRepeatableKeyButton("←", KeyEvent.KEYCODE_DPAD_LEFT)
            addRepeatableKeyButton("→", KeyEvent.KEYCODE_DPAD_RIGHT)
            addRepeatableKeyButton("↑", KeyEvent.KEYCODE_DPAD_UP)
            addRepeatableKeyButton("↓", KeyEvent.KEYCODE_DPAD_DOWN)

            addBytesButton("/", "/".toByteArray())
            addBytesButton("\\", "\\".toByteArray())
            addKeyCodeButton("PGUP", KeyEvent.KEYCODE_PAGE_UP)
            addKeyCodeButton("PGDN", KeyEvent.KEYCODE_PAGE_DOWN)
            addKeyCodeButton("HOME", KeyEvent.KEYCODE_MOVE_HOME)
            addKeyCodeButton("END", KeyEvent.KEYCODE_MOVE_END)

            addKeyCodeButton("F1", KeyEvent.KEYCODE_F1)
            addKeyCodeButton("F2", KeyEvent.KEYCODE_F2)
            addKeyCodeButton("F3", KeyEvent.KEYCODE_F3)
            addKeyCodeButton("F4", KeyEvent.KEYCODE_F4)
            addKeyCodeButton("F5", KeyEvent.KEYCODE_F5)
            addKeyCodeButton("F6", KeyEvent.KEYCODE_F6)
            addKeyCodeButton("F7", KeyEvent.KEYCODE_F7)
            addKeyCodeButton("F8", KeyEvent.KEYCODE_F8)
            addKeyCodeButton("F9", KeyEvent.KEYCODE_F9)
            addKeyCodeButton("F10", KeyEvent.KEYCODE_F10)

            addActionButton("A-") { onZoomDelta?.invoke(-1f) }
            addActionButton("A+") { onZoomDelta?.invoke(+1f) }
            addActionButton("CPY") { onCopyRequested?.invoke() }
            addActionButton("↻") { onRestartRequested?.invoke() }
            if (showOverscan) {
                overscanButton = addActionButton(currentOverscan.badge) { showOverscanMenu() }
                orientationButton = addOrientationButton()
            } else {
                orientationButton = addOrientationButton(fullWidth = true)
            }
            return
        }

        addActionButton("KB") { onToggleKeyboard?.invoke() }
        addBytesButton("ESC", byteArrayOf(0x1B))
        addBytesButton("TAB", byteArrayOf('\t'.code.toByte()))
        ctrlButton = addActionButton("CTRL") {
            ctrlSticky = !ctrlSticky
            updateCtrlStyle()
        }
        updateCtrlStyle()

        addRepeatableKeyButton("←", KeyEvent.KEYCODE_DPAD_LEFT)
        addRepeatableKeyButton("↓", KeyEvent.KEYCODE_DPAD_DOWN)
        addRepeatableKeyButton("↑", KeyEvent.KEYCODE_DPAD_UP)
        addRepeatableKeyButton("→", KeyEvent.KEYCODE_DPAD_RIGHT)

        addBytesButton("/", "/".toByteArray())
        addBytesButton("\\", "\\".toByteArray())
        addBytesButton("SPC", " ".toByteArray())

        addKeyCodeButton("PGUP", KeyEvent.KEYCODE_PAGE_UP)
        addKeyCodeButton("PGDN", KeyEvent.KEYCODE_PAGE_DOWN)
        addKeyCodeButton("HOME", KeyEvent.KEYCODE_MOVE_HOME)
        addKeyCodeButton("END", KeyEvent.KEYCODE_MOVE_END)

        addKeyCodeButton("F1", KeyEvent.KEYCODE_F1)
        addKeyCodeButton("F2", KeyEvent.KEYCODE_F2)
        addKeyCodeButton("F3", KeyEvent.KEYCODE_F3)
        addKeyCodeButton("F4", KeyEvent.KEYCODE_F4)
        addKeyCodeButton("F5", KeyEvent.KEYCODE_F5)
        addKeyCodeButton("F6", KeyEvent.KEYCODE_F6)
        addKeyCodeButton("F7", KeyEvent.KEYCODE_F7)
        addKeyCodeButton("F8", KeyEvent.KEYCODE_F8)
        addKeyCodeButton("F9", KeyEvent.KEYCODE_F9)
        addKeyCodeButton("F10", KeyEvent.KEYCODE_F10)

        addActionButton("CPY") { onCopyRequested?.invoke() }
        addActionButton("A-") { onZoomDelta?.invoke(-1f) }
        addActionButton("A+") { onZoomDelta?.invoke(+1f) }
        addActionButton("↻") { onRestartRequested?.invoke() }
        if (showOverscan) {
            overscanButton = addActionButton(currentOverscan.badge) { showOverscanMenu() }
        }
        orientationButton = addOrientationButton()
    }

    fun setMonitorMode(mode: MonitorMode, bundledHtopAvailable: Boolean = true) {
        currentMode = mode
        bundledAvailable = bundledHtopAvailable
        modeButton.text = mode.badge
        modeButton.contentDescription = context.getString(
            R.string.cd_monitor_selected,
            monitorDisplayName(mode),
        )
        when (mode) {
            MonitorMode.HTOP -> applyBadgeStyle(modeButton, 0xFF21262D.toInt(), 0xFF30363D.toInt(), 0xFFE6EDF3.toInt())
            MonitorMode.BUNDLED_HTOP -> applyBadgeStyle(modeButton, 0xFF132F23.toInt(), 0xFF3FB950.toInt(), 0xFF56D364.toInt())
            MonitorMode.TOP -> applyBadgeStyle(modeButton, 0xFF241D35.toInt(), 0xFFA371F7.toInt(), 0xFFD2A8FF.toInt())
        }
    }

    fun setBackend(backend: ExecutionBackend) {
        currentBackend = backend
        backendButton.text = backend.badge
        backendButton.contentDescription = context.getString(
            R.string.cd_backend_selected,
            backendDisplayName(backend),
        )
        val (fill, stroke, text) = BackendFlavor.badgeColors(backend)
        applyBadgeStyle(backendButton, fill, stroke, text)
    }

    fun setOverscanPreset(preset: TvOverscanPreset) {
        currentOverscan = preset
        val btn = overscanButton ?: return
        btn.text = preset.badge
        when (preset) {
            TvOverscanPreset.NONE -> applyBadgeStyle(btn, 0xFF21262D.toInt(), 0xFF30363D.toInt(), 0xFF8B949E.toInt())
            TvOverscanPreset.COMPACT -> applyBadgeStyle(btn, 0xFF132F38.toInt(), 0xFF22D3EE.toInt(), 0xFF67E8F9.toInt())
            TvOverscanPreset.STANDARD -> applyBadgeStyle(btn, 0xFF1F2D42.toInt(), 0xFF58A6FF.toInt(), 0xFF93C5FD.toInt())
            TvOverscanPreset.WIDE -> applyBadgeStyle(btn, 0xFF2B2313.toInt(), 0xFFD29922.toInt(), 0xFFFACC15.toInt())
        }
    }

    private fun updateBarFocusState() {
        val focused = hasFocus()
        focusHintView?.let { hint ->
            hint.setText(R.string.tv_hint_menu_to_hide)
            if (focused) {
                hint.setTextColor(0xFF67E8F9.toInt())
                hint.background = createStaticPillDrawable(0xFF132F38.toInt(), 0xFF22D3EE.toInt())
            } else {
                hint.setTextColor(0xFF8B949E.toInt())
                hint.background = createStaticPillDrawable(0xFF0D0F12.toInt(), 0xFF30363D.toInt())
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

    private fun showOverscanMenu() {
        val anchor = overscanButton ?: return
        val options = TvOverscanPreset.entries.map { it to it.label }
        showOptionMenu(anchor, options, currentOverscan) { selected ->
            onSelectOverscan?.invoke(selected)
        }
    }

    private fun <T> showOptionMenu(
        anchor: TextView,
        options: List<Pair<T, String>>,
        current: T,
        onSelected: (T) -> Unit,
    ) {
        val popup = PopupMenu(context, anchor)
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
        button.background = createPillDrawable(fill, stroke)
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
            setTextColor(0xFFE6EDF3.toInt())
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
            background = createPillDrawable(0xFF21262D.toInt(), 0xFF30363D.toInt())
            if (showTvMenuHint) {
                setOnFocusChangeListener { _, _ -> post { updateBarFocusState() } }
            }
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
            contentDescription = context.getString(
                if (verticalSidebar) R.string.cd_switch_bar_horizontal else R.string.cd_switch_bar_vertical,
            )
            minimumWidth = if (verticalSidebar) 0 else dp(40)
            if (verticalSidebar) {
                setPadding(dp(4), dp(2), dp(4), dp(2))
            } else {
                setPadding(dp(9), dp(4), dp(9), dp(4))
            }
            isFocusable = true
            isFocusableInTouchMode = false
            background = createPillDrawable(0xFF21262D.toInt(), 0xFF30363D.toInt())
            if (showTvMenuHint) {
                setOnFocusChangeListener { _, _ -> post { updateBarFocusState() } }
            }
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

    private fun addBytesButton(label: String, bytes: ByteArray) {
        val btn = makeButton(label)
        btn.setOnClickListener { onKeyBytes?.invoke(bytes) }
    }

    private fun addKeyCodeButton(label: String, keyCode: Int) {
        val btn = makeButton(label)
        btn.setOnClickListener { onSpecialKeyCode?.invoke(keyCode) }
    }

    private fun addRepeatableKeyButton(label: String, keyCode: Int) {
        val btn = makeButton(label, RepeatableKeyButton(context))
        val repeater = object : Runnable {
            override fun run() {
                onSpecialKeyCode?.invoke(keyCode)
                btn.postDelayed(this, 55L)
            }
        }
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
    }

    private fun updateCtrlStyle() {
        if (ctrlSticky) {
            ctrlButton.background = createPillDrawable(0xFF1F6FEB.toInt(), 0xFF58A6FF.toInt())
            ctrlButton.setTextColor(0xFFFFFFFF.toInt())
        } else {
            ctrlButton.background = createPillDrawable(0xFF21262D.toInt(), 0xFF30363D.toInt())
            ctrlButton.setTextColor(0xFFE6EDF3.toInt())
        }
    }

    private fun createStaticPillDrawable(fill: Int, stroke: Int): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = dp(6).toFloat()
            setColor(fill)
            setStroke(1, stroke)
        }

    private fun createPillDrawable(fill: Int, stroke: Int): Drawable {
        val radius = dp(6).toFloat()
        val focused = GradientDrawable().apply {
            cornerRadius = radius
            setColor(0xFF1F6FEB.toInt())
            setStroke(dp(2).coerceAtLeast(2), 0xFF58A6FF.toInt())
        }
        val pressed = GradientDrawable().apply {
            cornerRadius = radius
            setColor(0xFF30363D.toInt())
            setStroke(dp(1).coerceAtLeast(1), 0xFF58A6FF.toInt())
        }
        val normal = GradientDrawable().apply {
            cornerRadius = radius
            setColor(fill)
            setStroke(1, stroke)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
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
        private const val COL_LEFT = "col_left"
        private const val COL_RIGHT = "col_right"
    }
}
