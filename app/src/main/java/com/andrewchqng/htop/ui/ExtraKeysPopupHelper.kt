package com.andrewchqng.htop.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.PopupWindow
import android.widget.TextView
import androidx.annotation.RequiresApi

internal object ExtraKeysPopupHelper {

    private tailrec fun findActivity(context: Context): Activity? = when (context) {
        is Activity -> context
        is ContextWrapper -> findActivity(context.baseContext)
        else -> null
    }

    fun canShowPopup(anchor: View): Boolean {
        if (anchor.windowToken == null) {
            return false
        }
        val activity = findActivity(anchor.context) ?: return true
        if (activity.isFinishing) {
            return false
        }
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.JELLY_BEAN_MR1 || !Api17Impl.isDestroyed(activity)
    }

    @RequiresApi(Build.VERSION_CODES.JELLY_BEAN_MR1)
    private object Api17Impl {
        fun isDestroyed(activity: Activity): Boolean = activity.isDestroyed
    }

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
            rightMargin = UiTheme.dp(context, 4)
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

    fun buildFnCard(
        context: Context,
        fKeyShortHints: Array<String>,
        onKey: (Int) -> Unit,
    ): LinearLayout {
        val card = makeCard(context)
        val btnW = UiTheme.dp(context, 56)
        val btnH = UiTheme.dp(context, 44)
        for (rowIdx in 0..1) {
            val row = makeRow(context, bottomMarginDp = if (rowIdx == 0) 4 else 0)
            for (colIdx in 0..4) {
                val i = rowIdx * 5 + colIdx
                val btn = makeKey(
                    context,
                    "F${i + 1}\n${fKeyShortHints[i]}",
                    minW = btnW,
                    heightPx = btnH,
                )
                btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                btn.setOnClickListener { onKey(KeyEvent.KEYCODE_F1 + i) }
                if (colIdx == 4) {
                    (btn.layoutParams as LinearLayout.LayoutParams).rightMargin = 0
                }
                row.addView(btn)
            }
            card.addView(row)
        }
        return card
    }

    class OverflowCardBuilder(context: Context) {
        private val card: LinearLayout = makeCard(context)
        private val maxCardWidth =
            (context.resources.displayMetrics.widthPixels - UiTheme.dp(context, 24))
                .coerceAtLeast(UiTheme.dp(context, 200))
        private val innerMaxWidth = (maxCardWidth - UiTheme.dp(context, 12))
            .coerceAtLeast(UiTheme.dp(context, 180))
        private val gap = UiTheme.dp(context, 4)
        private val defaultHeight = UiTheme.dp(context, 38)
        private var currentRow: LinearLayout? = null
        private var currentRowWidth = 0

        fun add(view: View, widthPx: Int, heightPx: Int = defaultHeight) {
            view.layoutParams = LinearLayout.LayoutParams(widthPx, heightPx).apply {
                rightMargin = gap
            }
            val prevRow = currentRow
            if (prevRow == null || currentRowWidth + widthPx > innerMaxWidth) {
                if (prevRow != null && prevRow.childCount > 0) {
                    (prevRow.getChildAt(prevRow.childCount - 1).layoutParams as? LinearLayout.LayoutParams)
                        ?.rightMargin = 0
                }
                val nextRow = makeRow(card.context, bottomMarginDp = 4)
                card.addView(nextRow)
                currentRow = nextRow
                currentRowWidth = 0
            }
            currentRow?.addView(view)
            currentRowWidth += widthPx + gap
        }

        fun build(): LinearLayout {
            currentRow?.let { row ->
                if (row.childCount > 0) {
                    (row.getChildAt(row.childCount - 1).layoutParams as? LinearLayout.LayoutParams)
                        ?.rightMargin = 0
                }
                (row.layoutParams as? LinearLayout.LayoutParams)?.bottomMargin = 0
            }
            return card
        }
    }

    fun <T> showOptionMenu(
        context: Context,
        anchor: TextView,
        options: List<Pair<T, String>>,
        current: T,
        onDismiss: () -> Unit,
        onSelected: (T) -> Unit,
    ): PopupMenu? {
        if (!canShowPopup(anchor)) {
            return null
        }
        val popup = PopupMenu(context, anchor)
        popup.setOnDismissListener { onDismiss() }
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
        return popup
    }

    fun showFloating(
        anchor: View,
        content: View,
        onDismiss: () -> Unit,
    ): PopupWindow? {
        if (!canShowPopup(anchor)) {
            return null
        }
        val context = anchor.context
        content.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val popupW = content.measuredWidth
        val popupH = content.measuredHeight
        val popup = PopupWindow(content, popupW, popupH, true).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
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
