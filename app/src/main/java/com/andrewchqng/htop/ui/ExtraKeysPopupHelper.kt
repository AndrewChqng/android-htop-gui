package com.andrewchqng.htop.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.graphics.drawable.toDrawable

internal object ExtraKeysPopupHelper {

    fun makeCard(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val pad = UiTheme.dp(context, 6)
        setPadding(pad, pad, pad, pad)
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = UiTheme.dp(context, 10).toFloat()
            setColor(UiTheme.BAR_BG)
            setStroke(UiTheme.dp(context, 1).coerceAtLeast(1), UiTheme.BORDER)
        }
    }

    fun makeKey(
        context: Context,
        label: String,
        minW: Int = UiTheme.dp(context, 48),
        heightPx: Int = UiTheme.dp(context, 38),
        btn: TextView = TextView(context),
    ): TextView = btn.apply {
        text = label
        setTextColor(UiTheme.TEXT_PRIMARY)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        typeface = Typeface.MONOSPACE
        gravity = Gravity.CENTER
        minWidth = minW
        setPadding(UiTheme.dp(context, 8), UiTheme.dp(context, 4), UiTheme.dp(context, 8), UiTheme.dp(context, 4))
        isFocusable = true
        isFocusableInTouchMode = false
        background = UiTheme.createPillDrawable(context, UiTheme.SURFACE, UiTheme.BORDER)
        layoutParams = LinearLayout.LayoutParams(minW, heightPx).apply {
            UiTheme.setMarginEnd(this, UiTheme.dp(context, 4))
        }
    }

    fun makeRow(context: Context, bottomMarginDp: Int = 4): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            bottomMargin = UiTheme.dp(context, bottomMarginDp)
        }
    }

    fun showFloating(
        anchor: View,
        content: View,
        onDismiss: () -> Unit,
    ): PopupWindow {
        val context = anchor.context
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
                elevation = UiTheme.dp(context, 8).toFloat()
            }
            setOnDismissListener { onDismiss() }
        }
        val loc = IntArray(2)
        anchor.getLocationOnScreen(loc)
        val visibleFrame = Rect()
        anchor.getWindowVisibleDisplayFrame(visibleFrame)
        if (visibleFrame.isEmpty) {
            visibleFrame.set(
                0,
                0,
                context.resources.displayMetrics.widthPixels,
                context.resources.displayMetrics.heightPixels,
            )
        }
        val margin = UiTheme.dp(context, 6)
        val desiredX = loc[0] + (anchor.width - popupW) / 2
        val desiredY = loc[1] - popupH - UiTheme.dp(context, 8)
        val minX = visibleFrame.left + margin
        val maxX = (visibleFrame.right - margin - popupW).coerceAtLeast(minX)
        val minY = visibleFrame.top + margin
        val maxY = (visibleFrame.bottom - margin - popupH).coerceAtLeast(minY)
        popup.showAtLocation(anchor, Gravity.NO_GRAVITY, desiredX.coerceIn(minX, maxX), desiredY.coerceIn(minY, maxY))
        return popup
    }
}
