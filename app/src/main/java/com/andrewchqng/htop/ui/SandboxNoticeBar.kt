package com.andrewchqng.htop.ui

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import com.andrewchqng.htop.R
import com.andrewchqng.htop.pty.BackendFlavor
import com.andrewchqng.htop.pty.ExecutionBackend

object SandboxNoticeBar {
    fun create(
        context: Context,
        onSelectShizuku: (ExecutionBackend) -> Unit,
        onDismiss: () -> Unit,
    ): LinearLayout {
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(UiTheme.BAR_BG)
            setPadding(UiTheme.dp(context, 8), UiTheme.dp(context, 4), UiTheme.dp(context, 8), UiTheme.dp(context, 4))
            visibility = View.GONE
        }
        val msg = TextView(context).apply {
            setText(R.string.sandbox_notice_text)
            setTextColor(UiTheme.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.MONOSPACE
            maxLines = 2
        }
        bar.addView(
            msg,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                UiTheme.setMarginEnd(this, UiTheme.dp(context, 6))
            },
        )
        val shizukuBackend = BackendFlavor.shizukuBackendOrNull()
        if (shizukuBackend != null) {
            val shzBtn = TextView(context).apply {
                setText(R.string.sandbox_notice_shizuku)
                setTextColor(UiTheme.CYAN_TEXT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                background = UiTheme.createPillDrawable(context, UiTheme.CYAN_FILL, UiTheme.CYAN_STROKE)
                setPadding(UiTheme.dp(context, 8), UiTheme.dp(context, 3), UiTheme.dp(context, 8), UiTheme.dp(context, 3))
                isFocusable = true
                setOnClickListener { onSelectShizuku(shizukuBackend) }
            }
            bar.addView(
                shzBtn,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    UiTheme.setMarginEnd(this, UiTheme.dp(context, 6))
                },
            )
        }
        val dismissBtn = TextView(context).apply {
            text = "×"
            contentDescription = context.getString(R.string.sandbox_notice_dismiss)
            setTextColor(UiTheme.TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(UiTheme.dp(context, 6), UiTheme.dp(context, 2), UiTheme.dp(context, 6), UiTheme.dp(context, 2))
            isFocusable = true
            setOnClickListener {
                bar.isVisible = false
                onDismiss()
            }
        }
        bar.addView(
            dismissBtn,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        return bar
    }
}
