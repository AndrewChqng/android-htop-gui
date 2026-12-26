package com.andrewchqng.htop.ui

import android.content.Context
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.util.StateSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import java.lang.ref.WeakReference

object UiTheme {
    const val BG_DARK = 0xFF0D0F12.toInt()
    const val BAR_BG = 0xFF161B22.toInt()
    const val SURFACE = 0xFF21262D.toInt()
    const val SURFACE_PRESSED = 0xFF30363D.toInt()
    const val BORDER = 0xFF30363D.toInt()
    const val ACCENT_BLUE = 0xFF58A6FF.toInt()
    const val ACCENT_BLUE_FILL = 0xFF1F6FEB.toInt()
    const val TEXT_PRIMARY = 0xFFE6EDF3.toInt()
    const val TEXT_MUTED = 0xFF8B949E.toInt()
    const val WHITE = 0xFFFFFFFF.toInt()

    const val CYAN_FILL = 0xFF132F38.toInt()
    const val CYAN_STROKE = 0xFF22D3EE.toInt()
    const val CYAN_TEXT = 0xFF67E8F9.toInt()

    const val GREEN_FILL = 0xFF132F23.toInt()
    const val GREEN_STROKE = 0xFF3FB950.toInt()
    const val GREEN_TEXT = 0xFF56D364.toInt()

    const val PURPLE_FILL = 0xFF241D35.toInt()
    const val PURPLE_STROKE = 0xFFA371F7.toInt()
    const val PURPLE_TEXT = 0xFFD2A8FF.toInt()

    const val BLUE_FILL = 0xFF1F2D42.toInt()
    const val BLUE_TEXT = 0xFF93C5FD.toInt()

    const val AMBER_FILL = 0xFF2B2313.toInt()
    const val AMBER_STROKE = 0xFFD29922.toInt()
    const val AMBER_TEXT = 0xFFFACC15.toInt()

    fun dp(context: Context, value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics,
        ).toInt()

    fun createStaticPillDrawable(context: Context, fill: Int, stroke: Int): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = dp(context, 6).toFloat()
            setColor(fill)
            setStroke(1, stroke)
        }

    fun createPillDrawable(context: Context, fill: Int, stroke: Int): Drawable {
        val radius = dp(context, 6).toFloat()
        val focused = GradientDrawable().apply {
            cornerRadius = radius
            setColor(ACCENT_BLUE_FILL)
            setStroke(dp(context, 2).coerceAtLeast(2), ACCENT_BLUE)
        }
        val pressed = GradientDrawable().apply {
            cornerRadius = radius
            setColor(SURFACE_PRESSED)
            setStroke(dp(context, 1).coerceAtLeast(1), ACCENT_BLUE)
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

    private var activeHelpToast: WeakReference<Toast>? = null

    fun attachHelpLabel(
        view: View,
        text: CharSequence,
        allowLongPress: Boolean = true,
        updateContentDescription: Boolean = true,
    ) {
        if (updateContentDescription) {
            view.contentDescription = text
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && allowLongPress) {
            view.tooltipText = text
            return
        }
        if (allowLongPress) {
            view.setOnLongClickListener { v ->
                showHelpToast(v.context, text)
                true
            }
        }
        view.setOnHoverListener { v, event ->
            if (event.actionMasked == MotionEvent.ACTION_HOVER_ENTER) {
                showHelpToast(v.context, text)
            }
            false
        }
    }

    private fun showHelpToast(context: Context, text: CharSequence) {
        activeHelpToast?.get()?.cancel()
        val toast = Toast.makeText(context.applicationContext, text, Toast.LENGTH_SHORT)
        activeHelpToast = WeakReference(toast)
        toast.show()
    }

    fun cancelHelpToast() {
        activeHelpToast?.get()?.cancel()
        activeHelpToast = null
    }

    fun setMarginEnd(params: ViewGroup.MarginLayoutParams, px: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
            params.marginEnd = px
        } else {
            params.rightMargin = px
        }
    }

    fun createBannerButtonDrawable(context: Context): Drawable {
        val radius = dp(context, 6).toFloat()
        val focused = GradientDrawable().apply {
            cornerRadius = radius
            setColor(ACCENT_BLUE_FILL)
            setStroke(dp(context, 2).coerceAtLeast(2), ACCENT_BLUE)
        }
        val normal = GradientDrawable().apply {
            cornerRadius = radius
            setColor(SURFACE_PRESSED)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(StateSet.WILD_CARD, normal)
        }
    }
}
