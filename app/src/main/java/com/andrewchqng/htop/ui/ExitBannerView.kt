package com.andrewchqng.htop.ui

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.andrewchqng.htop.R
import com.andrewchqng.htop.pty.BackendFlavor
import com.andrewchqng.htop.pty.ExecutionBackend
import com.andrewchqng.htop.pty.MonitorMode

class ExitBannerView(
    context: Context,
    bundledAvailable: Boolean,
    onSelectBackend: (ExecutionBackend) -> Unit,
    onSelectMode: (MonitorMode) -> Unit,
    onClose: () -> Unit,
) : LinearLayout(context) {

    private val statusText: TextView
    private var firstButton: Button? = null
    private var bundledButton: Button? = null

    init {
        orientation = VERTICAL
        setBackgroundColor(UiTheme.SURFACE)
        setPadding(dp(10), dp(6), dp(10), dp(6))
        visibility = View.GONE

        statusText = TextView(context).apply {
            setTextColor(UiTheme.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.MONOSPACE
            setPadding(0, 0, 0, dp(6))
        }
        addView(
            statusText,
            LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )

        val actionsRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val restartRootBtn = makeBannerButton(
            context.getString(R.string.btn_restart_root),
            context.getString(R.string.help_banner_restart_root),
        ) {
            onSelectBackend(ExecutionBackend.ROOT)
        }
        firstButton = restartRootBtn
        actionsRow.addView(restartRootBtn)
        BackendFlavor.addExtraBannerButtons(actionsRow, ::makeBannerButton, onSelectBackend)
        actionsRow.addView(
            makeBannerButton(
                context.getString(R.string.btn_run_non_root),
                context.getString(R.string.help_banner_run_non_root),
            ) {
                onSelectBackend(ExecutionBackend.NON_ROOT)
            },
        )
        actionsRow.addView(
            makeBannerButton(
                context.getString(R.string.btn_system_htop),
                context.getString(R.string.help_banner_system_htop),
            ) {
                onSelectMode(MonitorMode.HTOP)
            },
        )
        if (bundledAvailable) {
            val btn = makeBannerButton(
                context.getString(R.string.btn_bundled_htop),
                context.getString(R.string.help_banner_bundled_htop),
            ) {
                onSelectMode(MonitorMode.BUNDLED_HTOP)
            }
            bundledButton = btn
            actionsRow.addView(btn)
        }
        actionsRow.addView(
            makeBannerButton(
                context.getString(R.string.btn_use_top),
                context.getString(R.string.help_banner_use_top),
            ) {
                onSelectMode(MonitorMode.TOP)
            },
        )
        actionsRow.addView(
            makeBannerButton(
                context.getString(R.string.btn_close),
                context.getString(R.string.help_banner_close),
            ) {
                onClose()
            },
        )

        val scroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
            addView(
                actionsRow,
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
        }
        addView(
            scroll,
            LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
    }

    fun show(status: String, monitorMode: MonitorMode, requestTvFocus: Boolean) {
        statusText.text = status
        visibility = View.VISIBLE
        if (requestTvFocus) {
            requestPreferredFocus(monitorMode)
        }
    }

    fun hide() {
        visibility = View.GONE
    }

    fun requestPreferredFocus(monitorMode: MonitorMode) {
        val preferred = if (monitorMode == MonitorMode.HTOP && bundledButton != null) {
            bundledButton
        } else {
            firstButton
        }
        preferred?.requestFocus()
    }

    private fun makeBannerButton(label: String, onClick: () -> Unit): Button =
        makeBannerButton(label, null, onClick)

    private fun makeBannerButton(label: String, helpText: String?, onClick: () -> Unit): Button =
        Button(context).apply {
            text = label
            isAllCaps = false
            isFocusable = true
            isFocusableInTouchMode = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(UiTheme.WHITE)
            background = UiTheme.createBannerButtonDrawable(context)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(32),
            ).apply {
                UiTheme.setMarginEnd(this, dp(6))
            }
            if (!helpText.isNullOrEmpty()) {
                UiTheme.attachHelpLabel(this, helpText)
            }
            setOnClickListener { onClick() }
        }

    private fun dp(value: Int): Int = UiTheme.dp(context, value)
}
