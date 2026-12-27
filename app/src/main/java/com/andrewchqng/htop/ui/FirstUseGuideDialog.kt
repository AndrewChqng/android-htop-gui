package com.andrewchqng.htop.ui

import android.app.Activity
import android.app.Dialog
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.RequiresApi
import com.andrewchqng.htop.R

object FirstUseGuidePolicy {
    fun shouldShow(alreadySeen: Boolean, requestedExtra: Boolean?): Boolean =
        requestedExtra ?: !alreadySeen
}

object FirstUseGuideDialog {

    fun show(
        activity: Activity,
        isTvDevice: Boolean,
        onCopyDebugInfo: (() -> Unit)? = null,
        onDismiss: () -> Unit,
    ): Dialog {
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setCanceledOnTouchOutside(true)

        val pad = UiTheme.dp(activity, 18)
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                cornerRadius = UiTheme.dp(activity, 12).toFloat()
                setColor(UiTheme.BAR_BG)
                setStroke(UiTheme.dp(activity, 1).coerceAtLeast(1), UiTheme.BORDER)
            }
        }

        val titleView = TextView(activity).apply {
            setText(R.string.guide_title)
            setTextColor(UiTheme.TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (isTvDevice) 18f else 16f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(0, 0, 0, UiTheme.dp(activity, 10))
        }
        card.addView(titleView)

        val bodyContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun addSection(headingRes: Int, bodyRes: Int, highlight: Boolean = false) {
            bodyContainer.addView(
                TextView(activity).apply {
                    setText(headingRes)
                    setTextColor(if (highlight) UiTheme.CYAN_TEXT else UiTheme.ACCENT_BLUE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, if (isTvDevice) 13.5f else 12.5f)
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    setPadding(0, UiTheme.dp(activity, 8), 0, UiTheme.dp(activity, 3))
                },
            )
            bodyContainer.addView(
                TextView(activity).apply {
                    setText(bodyRes)
                    setTextColor(UiTheme.TEXT_PRIMARY)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, if (isTvDevice) 13f else 12f)
                    typeface = Typeface.MONOSPACE
                    setLineSpacing(0f, 1.2f)
                },
            )
        }

        addSection(R.string.guide_section_backends, R.string.guide_backends_body)
        addSection(R.string.guide_section_monitors, R.string.guide_monitors_body)
        addSection(R.string.guide_section_controls, R.string.guide_controls_body)
        addSection(R.string.guide_section_tv, R.string.guide_tv_body, highlight = isTvDevice)

        val scrollView = ScrollView(activity).apply {
            isVerticalScrollBarEnabled = true
            addView(
                bodyContainer,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
        card.addView(
            scrollView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
        )

        val gotItBtn = Button(activity).apply {
            setText(R.string.guide_btn_got_it)
            isAllCaps = false
            isFocusable = true
            isFocusableInTouchMode = false
            setTextColor(UiTheme.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            background = UiTheme.createBannerButtonDrawable(activity)
            setPadding(UiTheme.dp(activity, 20), UiTheme.dp(activity, 6), UiTheme.dp(activity, 20), UiTheme.dp(activity, 6))
            setOnClickListener { dialog.dismiss() }
        }
        val btnRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, UiTheme.dp(activity, 12), 0, 0)
            if (onCopyDebugInfo != null) {
                val debugBtn = Button(activity).apply {
                    setText(R.string.guide_btn_copy_debug)
                    isAllCaps = false
                    isFocusable = true
                    isFocusableInTouchMode = false
                    setTextColor(UiTheme.TEXT_PRIMARY)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
                    background = UiTheme.createPillDrawable(activity, UiTheme.SURFACE, UiTheme.BORDER)
                    setPadding(UiTheme.dp(activity, 12), UiTheme.dp(activity, 6), UiTheme.dp(activity, 12), UiTheme.dp(activity, 6))
                    setOnClickListener { onCopyDebugInfo() }
                }
                addView(
                    debugBtn,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(activity, 36)).apply {
                        rightMargin = UiTheme.dp(activity, 8)
                    },
                )
            }
            addView(
                gotItBtn,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, UiTheme.dp(activity, 36)),
            )
        }
        card.addView(btnRow)

        dialog.setContentView(card)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
        }
        resize(activity, dialog, isTvDevice)
        dialog.setOnDismissListener { onDismiss() }
        dialog.show()
        gotItBtn.requestFocus()
        return dialog
    }

    fun resize(activity: Activity, dialog: Dialog, isTvDevice: Boolean) {
        dialog.window?.apply {
            val (availWidthPx, availHeightPx) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Api30Impl.availableBounds(activity)
            } else {
                activity.resources.displayMetrics.widthPixels to
                    activity.resources.displayMetrics.heightPixels
            }
            val widthPx = (availWidthPx * if (isTvDevice) 0.72f else 0.90f).toInt()
            val maxHeightPx = (availHeightPx * 0.85f).toInt()
            setLayout(widthPx, ViewGroup.LayoutParams.WRAP_CONTENT)
            decorView.post {
                if (dialog.isShowing && decorView.height > maxHeightPx) {
                    setLayout(widthPx, maxHeightPx)
                }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private object Api30Impl {
        fun availableBounds(activity: Activity): Pair<Int, Int> {
            val wmMetrics = activity.windowManager.currentWindowMetrics
            val insets = wmMetrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
            )
            val width = (wmMetrics.bounds.width() - insets.left - insets.right).coerceAtLeast(1)
            val height = (wmMetrics.bounds.height() - insets.top - insets.bottom).coerceAtLeast(1)
            return width to height
        }
    }
}
