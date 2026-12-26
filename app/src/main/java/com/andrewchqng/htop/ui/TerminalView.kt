package com.andrewchqng.htop.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.InputType
import android.util.AttributeSet
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.OverScroller
import com.andrewchqng.htop.terminal.ProcessRowParser
import com.andrewchqng.htop.terminal.TerminalBuffer
import com.andrewchqng.htop.terminal.TerminalColors
import com.andrewchqng.htop.terminal.TerminalEmulator
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

class TerminalView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    interface ModifierDelegate {
        fun consumeCtrl(): Boolean
    }

    var emulator: TerminalEmulator? = null
        set(value) {
            field = value
            snapValid = false
            if (value != null) {
                synchronized(value.lock) {
                    ensureSnapshotCapacity(value.buffer.cols, value.buffer.rows)
                }
            }
            updateTerminalGridSize()
            invalidate()
        }

    var onInputBytes: ((ByteArray) -> Unit)? = null
    var onGridSizeChanged: ((rows: Int, cols: Int, widthPx: Int, heightPx: Int) -> Unit)? = null
    var onFontSizeChanged: ((Float) -> Unit)? = null
    var onToggleToolbarFocus: (() -> Unit)? = null
    var onCopyLine: ((text: String, pid: Int?, mayBeTruncated: Boolean) -> Unit)? = null
    var onPasteRequested: (() -> Unit)? = null
    var enablePidLookup: Boolean = true
    var modifierDelegate: ModifierDelegate? = null

    private var normalTypeface: Typeface = Typeface.MONOSPACE
    private var boldTypeface: Typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private var italicTypeface: Typeface = Typeface.create(Typeface.MONOSPACE, Typeface.ITALIC)
    private var boldItalicTypeface: Typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD_ITALIC)

    var isTrueMonospace: Boolean = true
        private set

    // Cached ASCII 0x20..0x7E advance widths populated only when !isTrueMonospace
    private var normalAsciiWidths: FloatArray? = null
    private var boldAsciiWidths: FloatArray? = null
    private var italicAsciiWidths: FloatArray? = null
    private var boldItalicAsciiWidths: FloatArray? = null

    fun setTerminalTypeface(base: Typeface) {
        normalTypeface = base
        boldTypeface = Typeface.create(base, Typeface.BOLD)
        italicTypeface = Typeface.create(base, Typeface.ITALIC)
        boldItalicTypeface = Typeface.create(base, Typeface.BOLD_ITALIC)
        recomputeMetrics()
        updateTerminalGridSize()
        invalidate()
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = normalTypeface
        isSubpixelText = true
    }
    private val bgPaint = Paint().apply {
        style = Paint.Style.FILL
    }
    private val linePaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
    }
    private val cursorPaint = Paint().apply {
        color = TerminalColors.CURSOR_COLOR
        alpha = 140
        style = Paint.Style.FILL
    }

    private var cellWidth = 14f
    private var cellHeight = 28f
    private var baselineOffset = 22f
    private var originX = 0f
    private var originY = 0f

    var terminalCols: Int = 80
        private set
    var terminalRows: Int = 24
        private set

    var fontSizeSp: Float = 11f
        set(value) {
            val clamped = value.coerceIn(7f, 28f)
            if (field != clamped) {
                field = clamped
                recomputeMetrics()
                updateTerminalGridSize()
                invalidate()
            }
        }

    private val redrawScheduled = AtomicBoolean(false)

    // Reusable snapshot buffers so onDraw never allocates or holds emulator.lock during Canvas
    private var snapValid = false
    private var snapCols = 0
    private var snapRows = 0
    private var snapChars = IntArray(0)
    private var snapFg = IntArray(0)
    private var snapBg = IntArray(0)
    private var snapAttrs = ByteArray(0)
    private var snapRowHasBg = BooleanArray(0)
    private var snapRowHasText = BooleanArray(0)
    private var rowCharScratch = CharArray(256)

    // Gesture & mouse state
    private val viewConfig = ViewConfiguration.get(context)
    private val touchSlop = viewConfig.scaledTouchSlop.toFloat()
    private val minFlingVelocity = viewConfig.scaledMinimumFlingVelocity.toFloat()
    private val maxFlingVelocity = viewConfig.scaledMaximumFlingVelocity.toFloat()
    private val scroller = OverScroller(context)
    private var velocityTracker: VelocityTracker? = null
    private var scrollAxis = ScrollAxis.NONE
    private var wasFlingingOnDown = false
    private var lastFlingX = 0
    private var lastFlingY = 0
    private var downX = 0f
    private var downY = 0f
    private var lastDragX = 0f
    private var lastDragY = 0f
    private var accumDy = 0f
    private var accumDx = 0f
    private var touchMoved = false
    private var multiTouchUsed = false
    private var longPressTriggered = false
    private var longPressRow = 0
    private var activeMouseButton = -1
    private var activeMouseDown = false
    private var isScaling = false
    private val pendingScaleResize = Runnable { updateTerminalGridSize() }
    private val flingRunnable = object : Runnable {
        override fun run() {
            if (!scroller.computeScrollOffset()) {
                return
            }
            val currX = scroller.currX
            val currY = scroller.currY
            val dx = currX - lastFlingX
            val dy = currY - lastFlingY
            lastFlingX = currX
            lastFlingY = currY

            if (scrollAxis == ScrollAxis.VERTICAL && dy != 0) {
                accumDy += dy
                val vStep = cellHeight.coerceAtLeast(16f)
                val (steps, rem) = TouchScrollHelper.consumeSteps(accumDy, vStep)
                accumDy = rem
                val clamped = steps.coerceIn(-MAX_FLING_STEPS_PER_FRAME, MAX_FLING_STEPS_PER_FRAME)
                if (clamped != 0) {
                    val key = if (clamped < 0) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP
                    sendArrowKey(key, abs(clamped))
                }
            } else if (scrollAxis == ScrollAxis.HORIZONTAL && dx != 0) {
                accumDx += dx
                val hStep = (cellWidth * 1.5f).coerceAtLeast(16f)
                val (steps, rem) = TouchScrollHelper.consumeSteps(accumDx, hStep)
                accumDx = rem
                val clamped = steps.coerceIn(-MAX_FLING_STEPS_PER_FRAME, MAX_FLING_STEPS_PER_FRAME)
                if (clamped != 0) {
                    val key = if (clamped < 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
                    sendArrowKey(key, abs(clamped))
                }
            }

            if (!scroller.isFinished) {
                postOnAnimation(this)
            }
        }
    }
    private val pendingLongPress = Runnable {
        if (!touchMoved && !multiTouchUsed && !isScaling) {
            val (line, pid, mayBeTruncated) = readLogicalLineAndPid(longPressRow)
            if (line.isNotBlank()) {
                longPressTriggered = true
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onCopyLine?.invoke(line, pid, mayBeTruncated)
            }
        }
    }

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                isScaling = true
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val next = (fontSizeSp * detector.scaleFactor).coerceIn(7f, 28f)
                if (abs(next - fontSizeSp) >= 0.05f) {
                    fontSizeSp = next
                    removeCallbacks(pendingScaleResize)
                    postDelayed(pendingScaleResize, 100L)
                }
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                isScaling = false
                removeCallbacks(pendingScaleResize)
                updateTerminalGridSize()
                onFontSizeChanged?.invoke(fontSizeSp)
            }
        },
    )

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        recomputeMetrics()
        ensureSnapshotCapacity(terminalCols, terminalRows)
    }

    private fun ensureSnapshotCapacity(cols: Int, rows: Int) {
        val safeCols = cols.coerceAtLeast(1)
        val safeRows = rows.coerceAtLeast(1)
        val total = safeCols * safeRows
        if (snapChars.size < total) {
            snapChars = IntArray(total)
            snapFg = IntArray(total)
            snapBg = IntArray(total)
            snapAttrs = ByteArray(total)
            snapValid = false
        }
        if (snapRowHasBg.size < safeRows) {
            snapRowHasBg = BooleanArray(safeRows)
            snapRowHasText = BooleanArray(safeRows)
            snapValid = false
        }
        val minScratch = safeCols * 2
        if (rowCharScratch.size < minScratch) {
            rowCharScratch = CharArray(minScratch)
        }
    }

    fun notifyScreenUpdated() {
        if (redrawScheduled.compareAndSet(false, true)) {
            postInvalidateOnAnimation()
        }
    }

    private fun buildAsciiWidthTable(tf: Typeface): FloatArray {
        textPaint.typeface = tf
        val widths = FloatArray(95)
        for (i in widths.indices) {
            rowCharScratch[0] = (0x20 + i).toChar()
            widths[i] = textPaint.measureText(rowCharScratch, 0, 1)
        }
        return widths
    }

    private fun asciiWidthTableFor(attrs: Int): FloatArray? {
        val bold = (attrs and TerminalBuffer.ATTR_BOLD) != 0
        val italic = (attrs and TerminalBuffer.ATTR_ITALIC) != 0
        return when {
            bold && italic -> boldItalicAsciiWidths
            bold -> boldAsciiWidths
            italic -> italicAsciiWidths
            else -> normalAsciiWidths
        }
    }

    private fun recomputeMetrics() {
        val px = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            fontSizeSp,
            resources.displayMetrics,
        )
        textPaint.textSize = px
        textPaint.typeface = normalTypeface
        cellWidth = max(4f, textPaint.measureText("M"))
        isTrueMonospace = TerminalFont.checkMonospace(
            paint = textPaint,
            normal = normalTypeface,
            bold = boldTypeface,
            italic = italicTypeface,
            boldItalic = boldItalicTypeface,
        )
        if (isTrueMonospace) {
            normalAsciiWidths = null
            boldAsciiWidths = null
            italicAsciiWidths = null
            boldItalicAsciiWidths = null
        } else {
            normalAsciiWidths = buildAsciiWidthTable(normalTypeface)
            boldAsciiWidths = buildAsciiWidthTable(boldTypeface)
            italicAsciiWidths = buildAsciiWidthTable(italicTypeface)
            boldItalicAsciiWidths = buildAsciiWidthTable(boldItalicTypeface)
            textPaint.typeface = normalTypeface
        }
        val fm = textPaint.fontMetrics
        val rawHeight = fm.descent - fm.ascent + fm.leading
        cellHeight = max(8f, ceil(rawHeight))
        baselineOffset = -fm.ascent + (cellHeight - (fm.descent - fm.ascent)) * 0.5f
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateTerminalGridSize()
    }

    private var hasReportedSize = false
    private var lastReportedWidth = 0
    private var lastReportedHeight = 0

    private fun updateTerminalGridSize() {
        val availW = (width - paddingLeft - paddingRight).toFloat()
        val availH = (height - paddingTop - paddingBottom).toFloat()
        if (availW <= cellWidth || availH <= cellHeight) {
            return
        }
        val newCols = max(1, floor(availW / cellWidth).toInt())
        val newRows = max(1, floor(availH / cellHeight).toInt())
        originX = paddingLeft.toFloat()
        originY = paddingTop.toFloat()

        val changed = !hasReportedSize ||
            newCols != terminalCols ||
            newRows != terminalRows ||
            width != lastReportedWidth ||
            height != lastReportedHeight
        terminalCols = newCols
        terminalRows = newRows
        ensureSnapshotCapacity(newCols, newRows)
        emulator?.resize(newCols, newRows)
        snapValid = false
        if (changed) {
            hasReportedSize = true
            lastReportedWidth = width
            lastReportedHeight = height
            onGridSizeChanged?.invoke(newRows, newCols, width, height)
        }
    }

    override fun onDraw(canvas: Canvas) {
        redrawScheduled.set(false)
        canvas.drawColor(TerminalColors.DEFAULT_BG)

        val emu = emulator ?: return
        var cols = 0
        var rows = 0
        var cursorRow = 0
        var cursorCol = 0
        var cursorVisible = false

        synchronized(emu.lock) {
            val buf = emu.buffer
            val bufCols = buf.cols
            val bufRows = buf.rows
            if (bufCols <= 0 || bufRows <= 0) {
                return
            }
            if (bufCols * bufRows > snapChars.size) {
                ensureSnapshotCapacity(bufCols, bufRows)
            }
            cols = bufCols
            rows = bufRows
            cursorRow = buf.cursorRow
            cursorCol = buf.cursorCol
            cursorVisible = buf.cursorVisible
            val forceAll = !snapValid || snapCols != cols || snapRows != rows
            snapCols = cols
            snapRows = rows
            val scr = buf.active
            for (r in 0 until rows) {
                if (forceAll || buf.isRowDirty(r)) {
                    val off = r * cols
                    scr.chars.copyInto(snapChars, off, off, off + cols)
                    scr.fg.copyInto(snapFg, off, off, off + cols)
                    scr.bg.copyInto(snapBg, off, off, off + cols)
                    scr.attrs.copyInto(snapAttrs, off, off, off + cols)
                    var hasBg = false
                    var hasText = false
                    for (c in 0 until cols) {
                        val idx = off + c
                        val attrs = snapAttrs[idx].toInt() and 0xFF
                        if (!hasBg && effectiveBg(snapFg[idx], snapBg[idx], attrs) != TerminalColors.DEFAULT_BG) {
                            hasBg = true
                        }
                        if (!hasText) {
                            val cp = snapChars[idx]
                            val hasDecor = (attrs and (TerminalBuffer.ATTR_UNDERLINE or TerminalBuffer.ATTR_STRIKETHROUGH)) != 0
                            if ((cp > ' '.code || hasDecor) && (attrs and TerminalBuffer.ATTR_INVISIBLE) == 0) {
                                hasText = true
                            }
                        }
                        if (hasBg && hasText) break
                    }
                    snapRowHasBg[r] = hasBg
                    snapRowHasText[r] = hasText
                }
            }
            buf.clearDirty()
            snapValid = true
        }

        if (cols <= 0 || rows <= 0 || rowCharScratch.size < cols * 2) {
            return
        }

        for (r in 0 until rows) {
            val rowHasBg = snapRowHasBg[r]
            val rowHasText = snapRowHasText[r]
            if (!rowHasBg && !rowHasText) {
                continue
            }
            val rowOff = r * cols
            val top = originY + r * cellHeight
            val bottom = top + cellHeight
            val baseline = top + baselineOffset

            // 1. Background fill runs
            if (rowHasBg) {
                var c = 0
                while (c < cols) {
                    val idx = rowOff + c
                    val effBg = effectiveBg(snapFg[idx], snapBg[idx], snapAttrs[idx].toInt() and 0xFF)
                    var runEnd = c + 1
                    while (runEnd < cols) {
                        val nIdx = rowOff + runEnd
                        if (effectiveBg(snapFg[nIdx], snapBg[nIdx], snapAttrs[nIdx].toInt() and 0xFF) != effBg) {
                            break
                        }
                        runEnd++
                    }
                    if (effBg != TerminalColors.DEFAULT_BG) {
                        bgPaint.color = effBg
                        canvas.drawRect(
                            originX + c * cellWidth,
                            top,
                            originX + runEnd * cellWidth,
                            bottom,
                            bgPaint,
                        )
                    }
                    c = runEnd
                }
            }

            // 2. Foreground text runs (batch contiguous ASCII, place non-ASCII/wide individually)
            if (!rowHasText) {
                continue
            }
            var c = 0
            while (c < cols) {
                val idx = rowOff + c
                val cp = snapChars[idx]
                if (cp == TerminalBuffer.WIDE_CONTINUATION) {
                    c++
                    continue
                }
                val attrs = snapAttrs[idx].toInt() and 0xFF
                if ((attrs and TerminalBuffer.ATTR_INVISIBLE) != 0) {
                    c++
                    continue
                }
                val hasDecor = (attrs and (TerminalBuffer.ATTR_UNDERLINE or TerminalBuffer.ATTR_STRIKETHROUGH)) != 0
                if (cp <= ' '.code) {
                    if (!hasDecor) {
                        c++
                        continue
                    }
                    val effFg = effectiveFg(snapFg[idx], snapBg[idx], attrs)
                    val startCol = c
                    c++
                    while (c < cols) {
                        val nIdx = rowOff + c
                        val nCp = snapChars[nIdx]
                        val nAttrs = snapAttrs[nIdx].toInt() and 0xFF
                        if (nCp == TerminalBuffer.WIDE_CONTINUATION || nCp > ' '.code ||
                            nAttrs != attrs ||
                            effectiveFg(snapFg[nIdx], snapBg[nIdx], nAttrs) != effFg
                        ) {
                            break
                        }
                        c++
                    }
                    val x = originX + startCol * cellWidth
                    drawDecorations(canvas, x, x + (c - startCol) * cellWidth, top, bottom, baseline, effFg, attrs)
                    continue
                }
                val effFg = effectiveFg(snapFg[idx], snapBg[idx], attrs)
                applyTextStyle(effFg, attrs)

                if (cp in 0x21..0x7E) {
                    val startCol = c
                    var charLen = 0
                    while (c < cols) {
                        val nIdx = rowOff + c
                        val nCp = snapChars[nIdx]
                        val nAttrs = snapAttrs[nIdx].toInt() and 0xFF
                        if (nCp !in 0x20..0x7E || nAttrs != attrs ||
                            effectiveFg(snapFg[nIdx], snapBg[nIdx], nAttrs) != effFg
                        ) {
                            break
                        }
                        rowCharScratch[charLen++] = nCp.toChar()
                        c++
                    }
                    val x = originX + startCol * cellWidth
                    if (isTrueMonospace) {
                        canvas.drawText(rowCharScratch, 0, charLen, x, baseline, textPaint)
                    } else {
                        val widthTable = asciiWidthTableFor(attrs)
                        for (i in 0 until charLen) {
                            val ch = rowCharScratch[i]
                            if (ch != ' ') {
                                val tableIdx = ch.code - 0x20
                                val glyphW = if (widthTable != null && tableIdx in widthTable.indices) {
                                    widthTable[tableIdx]
                                } else {
                                    textPaint.measureText(rowCharScratch, i, 1)
                                }
                                val drawX = originX + (startCol + i) * cellWidth + (cellWidth - glyphW) * 0.5f
                                canvas.drawText(rowCharScratch, i, 1, drawX, baseline, textPaint)
                            }
                        }
                    }
                    drawDecorations(canvas, x, x + (c - startCol) * cellWidth, top, bottom, baseline, effFg, attrs)
                } else {
                    val isWide = (c + 1 < cols && snapChars[idx + 1] == TerminalBuffer.WIDE_CONTINUATION)
                    val charCount = Character.toChars(cp, rowCharScratch, 0)
                    val x = originX + c * cellWidth
                    val widthCells = if (isWide) 2 else 1
                    if (isTrueMonospace) {
                        canvas.drawText(rowCharScratch, 0, charCount, x, baseline, textPaint)
                    } else {
                        val glyphW = textPaint.measureText(rowCharScratch, 0, charCount)
                        val drawX = x + (widthCells * cellWidth - glyphW) * 0.5f
                        canvas.drawText(rowCharScratch, 0, charCount, drawX, baseline, textPaint)
                    }
                    drawDecorations(canvas, x, x + widthCells * cellWidth, top, bottom, baseline, effFg, attrs)
                    c += widthCells
                }
            }
        }

        if (cursorVisible && cursorRow in 0 until rows && cursorCol in 0 until cols) {
            val left = originX + cursorCol * cellWidth
            val top = originY + cursorRow * cellHeight
            canvas.drawRect(left, top, left + cellWidth, top + cellHeight, cursorPaint)
        }
    }

    private fun effectiveFg(rawFg: Int, rawBg: Int, attrs: Int): Int {
        val reverse = (attrs and TerminalBuffer.ATTR_REVERSE) != 0
        var color = if (reverse) {
            if (rawBg != 0) rawBg else TerminalColors.DEFAULT_BG
        } else {
            if (rawFg != 0) rawFg else TerminalColors.DEFAULT_FG
        }
        if ((attrs and TerminalBuffer.ATTR_DIM) != 0) {
            color = (color and 0x00FFFFFF) or 0xAA000000.toInt()
        }
        return color
    }

    private fun effectiveBg(rawFg: Int, rawBg: Int, attrs: Int): Int {
        val reverse = (attrs and TerminalBuffer.ATTR_REVERSE) != 0
        return if (reverse) {
            if (rawFg != 0) rawFg else TerminalColors.DEFAULT_FG
        } else {
            if (rawBg != 0) rawBg else TerminalColors.DEFAULT_BG
        }
    }

    private fun applyTextStyle(fgColor: Int, attrs: Int) {
        textPaint.color = fgColor
        val bold = (attrs and TerminalBuffer.ATTR_BOLD) != 0
        val italic = (attrs and TerminalBuffer.ATTR_ITALIC) != 0
        textPaint.typeface = when {
            bold && italic -> boldItalicTypeface
            bold -> boldTypeface
            italic -> italicTypeface
            else -> normalTypeface
        }
    }

    private fun drawDecorations(
        canvas: Canvas,
        xStart: Float,
        xEnd: Float,
        top: Float,
        bottom: Float,
        baseline: Float,
        color: Int,
        attrs: Int,
    ) {
        if ((attrs and TerminalBuffer.ATTR_UNDERLINE) != 0) {
            linePaint.color = color
            val y = (baseline + 2f).coerceAtMost(bottom - 1f)
            canvas.drawLine(xStart, y, xEnd, y, linePaint)
        }
        if ((attrs and TerminalBuffer.ATTR_STRIKETHROUGH) != 0) {
            linePaint.color = color
            val y = (top + bottom) * 0.5f
            canvas.drawLine(xStart, y, xEnd, y, linePaint)
        }
    }

    private fun cellColForX(x: Float): Int =
        ((x - originX) / cellWidth).toInt().coerceIn(0, terminalCols - 1) + 1

    private fun cellRowForY(y: Float): Int =
        ((y - originY) / cellHeight).toInt().coerceIn(0, terminalRows - 1) + 1

    private fun hasSource(event: MotionEvent, source: Int): Boolean =
        (event.source and source) == source

    private fun isHardwareMouse(event: MotionEvent): Boolean =
        hasSource(event, InputDevice.SOURCE_MOUSE) ||
            (event.pointerCount > 0 && event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE)

    private fun mouseModifiers(event: MotionEvent): Int {
        var mod = 0
        val meta = event.metaState
        if ((meta and KeyEvent.META_SHIFT_ON) != 0) mod = mod or 4
        if ((meta and KeyEvent.META_ALT_ON) != 0) mod = mod or 8
        if ((meta and KeyEvent.META_CTRL_ON) != 0) mod = mod or 16
        return mod
    }

    private fun sendMouse(button: Int, col: Int, row: Int, pressed: Boolean, modifiers: Int = 0) {
        val emu = emulator ?: return
        val sgr: Boolean
        val tracking: Int
        synchronized(emu.lock) {
            sgr = emu.buffer.sgrMouseMode
            tracking = emu.buffer.mouseTrackingMode
        }
        val bytes = InputEncoder.encodeMouse(button, col, row, pressed, sgr, tracking, modifiers)
        if (bytes != null) {
            onInputBytes?.invoke(bytes)
        }
    }

    private fun isMouseTrackingActive(): Boolean {
        val emu = emulator ?: return false
        synchronized(emu.lock) {
            return emu.buffer.mouseTrackingMode != 0
        }
    }

    private fun isAppCursorKeys(): Boolean {
        val emu = emulator ?: return false
        synchronized(emu.lock) {
            return emu.buffer.applicationCursorKeys
        }
    }

    private fun isAppKeypad(): Boolean {
        val emu = emulator ?: return false
        synchronized(emu.lock) {
            return emu.buffer.applicationKeypad
        }
    }

    private fun readLogicalLineAndPid(rowZeroBased: Int): Triple<String, Int?, Boolean> {
        val emu = emulator ?: return Triple("", null, false)
        return synchronized(emu.lock) {
            val buf = emu.buffer
            if (buf.rows <= 0) {
                return@synchronized Triple("", null, false)
            }
            val target = rowZeroBased.coerceIn(0, buf.rows - 1)
            val text = buf.logicalLineText(target)
            val mayBeTruncated = buf.isLogicalLineFullWidth(target)
            val pid = if (enablePidLookup) {
                ProcessRowParser.extractPid(buf.rows, buf::rowText, target)
            } else {
                null
            }
            Triple(text, pid, mayBeTruncated)
        }
    }

    private fun stopFling() {
        removeCallbacks(flingRunnable)
        if (!scroller.isFinished) {
            scroller.abortAnimation()
        }
    }

    private fun recycleVelocityTracker() {
        velocityTracker?.recycle()
        velocityTracker = null
    }

    private fun setFontSizeAndNotify(newSizeSp: Float) {
        val prev = fontSizeSp
        fontSizeSp = newSizeSp
        if (fontSizeSp != prev) {
            onFontSizeChanged?.invoke(fontSizeSp)
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(pendingLongPress)
        removeCallbacks(pendingScaleResize)
        stopFling()
        recycleVelocityTracker()
        super.onDetachedFromWindow()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isHardwareMouse(event)) {
            return handleHardwareMouseTouch(event)
        }

        scaleDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                requestFocus()
                wasFlingingOnDown = !scroller.isFinished
                stopFling()
                recycleVelocityTracker()
                velocityTracker = VelocityTracker.obtain().also { it.addMovement(event) }
                downX = event.x
                downY = event.y
                lastDragX = event.x
                lastDragY = event.y
                accumDy = 0f
                accumDx = 0f
                scrollAxis = ScrollAxis.NONE
                touchMoved = false
                multiTouchUsed = false
                longPressTriggered = false
                longPressRow = ((event.y - originY) / cellHeight).toInt().coerceIn(0, terminalRows - 1)
                removeCallbacks(pendingLongPress)
                if (onCopyLine != null && !wasFlingingOnDown) {
                    postDelayed(pendingLongPress, ViewConfiguration.getLongPressTimeout().toLong())
                }
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                multiTouchUsed = true
                stopFling()
                recycleVelocityTracker()
                removeCallbacks(pendingLongPress)
            }

            MotionEvent.ACTION_MOVE -> {
                if (multiTouchUsed || scaleDetector.isInProgress || event.pointerCount > 1) {
                    multiTouchUsed = true
                    stopFling()
                    recycleVelocityTracker()
                    removeCallbacks(pendingLongPress)
                    return true
                }
                velocityTracker?.addMovement(event)
                val dxTotal = event.x - downX
                val dyTotal = event.y - downY
                if (!touchMoved && (dxTotal * dxTotal + dyTotal * dyTotal) > touchSlop * touchSlop) {
                    touchMoved = true
                    scrollAxis = TouchScrollHelper.lockAxis(dxTotal, dyTotal)
                    removeCallbacks(pendingLongPress)
                }
                if (touchMoved) {
                    val dy = event.y - lastDragY
                    val dx = event.x - lastDragX
                    lastDragX = event.x
                    lastDragY = event.y

                    if (scrollAxis == ScrollAxis.VERTICAL) {
                        accumDy += dy
                        val vStep = cellHeight.coerceAtLeast(16f)
                        val (steps, rem) = TouchScrollHelper.consumeSteps(accumDy, vStep)
                        accumDy = rem
                        if (steps != 0) {
                            val key = if (steps < 0) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP
                            sendArrowKey(key, abs(steps))
                        }
                    } else if (scrollAxis == ScrollAxis.HORIZONTAL) {
                        accumDx += dx
                        val hStep = (cellWidth * 1.5f).coerceAtLeast(16f)
                        val (steps, rem) = TouchScrollHelper.consumeSteps(accumDx, hStep)
                        accumDx = rem
                        if (steps != 0) {
                            val key = if (steps < 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
                            sendArrowKey(key, abs(steps))
                        }
                    }
                }
            }

            MotionEvent.ACTION_UP -> {
                removeCallbacks(pendingLongPress)
                val vt = velocityTracker
                if (vt != null && touchMoved && !multiTouchUsed && !scaleDetector.isInProgress) {
                    vt.addMovement(event)
                    vt.computeCurrentVelocity(1000, maxFlingVelocity)
                    val vx = if (scrollAxis == ScrollAxis.HORIZONTAL) vt.xVelocity else 0f
                    val vy = if (scrollAxis == ScrollAxis.VERTICAL) vt.yVelocity else 0f
                    if (abs(vy) >= minFlingVelocity || abs(vx) >= minFlingVelocity) {
                        lastFlingX = 0
                        lastFlingY = 0
                        scroller.fling(
                            0,
                            0,
                            vx.toInt(),
                            vy.toInt(),
                            Int.MIN_VALUE / 2,
                            Int.MAX_VALUE / 2,
                            Int.MIN_VALUE / 2,
                            Int.MAX_VALUE / 2,
                        )
                        postOnAnimation(flingRunnable)
                    }
                } else if (!longPressTriggered && !touchMoved && !multiTouchUsed && !scaleDetector.isInProgress && !wasFlingingOnDown) {
                    val col = cellColForX(event.x)
                    val row = cellRowForY(event.y)
                    if (isMouseTrackingActive()) {
                        sendMouse(InputEncoder.MOUSE_LEFT, col, row, pressed = true)
                        sendMouse(InputEncoder.MOUSE_LEFT, col, row, pressed = false)
                    }
                    performClick()
                }
                recycleVelocityTracker()
                longPressTriggered = false
                wasFlingingOnDown = false
            }

            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(pendingLongPress)
                stopFling()
                recycleVelocityTracker()
                longPressTriggered = false
                wasFlingingOnDown = false
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun handleHardwareMouseTouch(event: MotionEvent): Boolean {
        val col = cellColForX(event.x)
        val row = cellRowForY(event.y)
        val mods = mouseModifiers(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                requestFocus()
                val btnState = event.buttonState
                activeMouseButton = when {
                    (btnState and MotionEvent.BUTTON_SECONDARY) != 0 -> InputEncoder.MOUSE_RIGHT
                    (btnState and MotionEvent.BUTTON_TERTIARY) != 0 -> InputEncoder.MOUSE_MIDDLE
                    else -> InputEncoder.MOUSE_LEFT
                }
                activeMouseDown = true
                sendMouse(activeMouseButton, col, row, pressed = true, modifiers = mods)
            }

            MotionEvent.ACTION_MOVE -> {
                val emu = emulator
                val tracking = if (emu != null) synchronized(emu.lock) { emu.buffer.mouseTrackingMode } else 0
                if (activeMouseDown && tracking >= 1002 && activeMouseButton >= 0) {
                    sendMouse(activeMouseButton + 32, col, row, pressed = true, modifiers = mods)
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (activeMouseDown && activeMouseButton >= 0) {
                    sendMouse(activeMouseButton, col, row, pressed = false, modifiers = mods)
                }
                activeMouseDown = false
                activeMouseButton = -1
            }
        }
        return true
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (!isHardwareMouse(event) && !hasSource(event, InputDevice.SOURCE_CLASS_POINTER)) {
            return super.onGenericMotionEvent(event)
        }
        val col = cellColForX(event.x)
        val row = cellRowForY(event.y)
        val mods = mouseModifiers(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_SCROLL -> {
                val vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
                if (vScroll != 0f) {
                    val steps = abs(vScroll).toInt().coerceIn(1, 5)
                    val down = vScroll < 0f
                    if (isMouseTrackingActive()) {
                        val btn = if (down) InputEncoder.MOUSE_WHEEL_DOWN else InputEncoder.MOUSE_WHEEL_UP
                        repeat(steps) { sendMouse(btn, col, row, pressed = true, modifiers = mods) }
                    } else {
                        sendArrowKey(if (down) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP, steps)
                    }
                    return true
                }
                val hScroll = event.getAxisValue(MotionEvent.AXIS_HSCROLL)
                if (hScroll != 0f) {
                    val key = if (hScroll > 0f) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
                    sendArrowKey(key)
                    return true
                }
            }

            MotionEvent.ACTION_HOVER_MOVE -> {
                val emu = emulator
                val tracking = if (emu != null) synchronized(emu.lock) { emu.buffer.mouseTrackingMode } else 0
                if (tracking == 1003) {
                    sendMouse(35, col, row, pressed = true, modifiers = mods)
                    return true
                }
            }
        }
        return super.onGenericMotionEvent(event)
    }

    private fun sendArrowKey(keyCode: Int, count: Int = 1) {
        val bytes = InputEncoder.encodeRepeatedArrow(keyCode, count, isAppCursorKeys())
        if (bytes != null) {
            onInputBytes?.invoke(bytes)
        }
    }

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = InputType.TYPE_NULL
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_ACTION_NONE
        return object : BaseInputConnection(this, false) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                if (!text.isNullOrEmpty()) {
                    val ctrl = modifierDelegate?.consumeCtrl() ?: false
                    val bytes = InputEncoder.encodeText(text, ctrl = ctrl, alt = false)
                    if (bytes.isNotEmpty()) {
                        onInputBytes?.invoke(bytes)
                    }
                }
                return true
            }

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                repeat(beforeLength.coerceIn(0, 32)) {
                    onInputBytes?.invoke(byteArrayOf(0x7F))
                }
                return true
            }

            override fun sendKeyEvent(event: KeyEvent): Boolean {
                return if (event.action == KeyEvent.ACTION_DOWN) {
                    handleTerminalKeyDown(event.keyCode, event)
                } else {
                    super.sendKeyEvent(event)
                }
            }

            override fun performEditorAction(actionCode: Int): Boolean {
                onInputBytes?.invoke(byteArrayOf('\r'.code.toByte()))
                return true
            }

            override fun finishComposingText(): Boolean = true
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK ||
            keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
            keyCode == KeyEvent.KEYCODE_VOLUME_MUTE
        ) {
            return super.onKeyDown(keyCode, event)
        }
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            onToggleToolbarFocus?.invoke()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER) {
            if (event.repeatCount == 0) {
                event.startTracking()
            }
            return true
        }
        if (handleTerminalKeyDown(keyCode, event)) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyLongPress(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER) {
            onToggleToolbarFocus?.invoke()
            return true
        }
        return super.onKeyLongPress(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER && event.isTracking && !event.isCanceled) {
            if (handleTerminalKeyDown(keyCode, event)) {
                return true
            }
        }
        return super.onKeyUp(keyCode, event)
    }

    @Suppress("DEPRECATION")
    override fun onKeyMultiple(keyCode: Int, repeatCount: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_UNKNOWN && event.characters != null) {
            val ctrl = modifierDelegate?.consumeCtrl() ?: false
            val bytes = InputEncoder.encodeText(event.characters, ctrl = ctrl, alt = event.isAltPressed)
            if (bytes.isNotEmpty()) {
                onInputBytes?.invoke(bytes)
                return true
            }
        }
        return super.onKeyMultiple(keyCode, repeatCount, event)
    }

    fun handleTerminalKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (KeyEvent.isModifierKey(keyCode)) {
            return false
        }
        val hwCtrl = event.isCtrlPressed
        val alt = event.isAltPressed
        val shift = event.isShiftPressed

        if (hwCtrl && !alt) {
            when (keyCode) {
                KeyEvent.KEYCODE_EQUALS,
                KeyEvent.KEYCODE_PLUS,
                KeyEvent.KEYCODE_NUMPAD_ADD,
                -> {
                    setFontSizeAndNotify(fontSizeSp + 1f)
                    return true
                }

                KeyEvent.KEYCODE_MINUS,
                KeyEvent.KEYCODE_NUMPAD_SUBTRACT,
                -> {
                    setFontSizeAndNotify(fontSizeSp - 1f)
                    return true
                }

                KeyEvent.KEYCODE_0,
                KeyEvent.KEYCODE_NUMPAD_0,
                -> {
                    setFontSizeAndNotify(11f)
                    return true
                }

                KeyEvent.KEYCODE_V -> if (shift && onPasteRequested != null) {
                    onPasteRequested?.invoke()
                    return true
                }

                KeyEvent.KEYCODE_C -> if (shift && onCopyLine != null) {
                    val emu = emulator
                    val (text, pid, mayBeTruncated) = if (emu != null) {
                        synchronized(emu.lock) {
                            val buf = emu.buffer
                            val line = buf.logicalLineText(buf.cursorRow)
                            if (line.isNotBlank()) {
                                val truncated = buf.isLogicalLineFullWidth(buf.cursorRow)
                                val pid = if (enablePidLookup) {
                                    ProcessRowParser.extractPid(buf.rows, buf::rowText, buf.cursorRow)
                                } else {
                                    null
                                }
                                Triple(line, pid, truncated)
                            } else {
                                Triple(buf.snapshotText(), null, false)
                            }
                        }
                    } else {
                        Triple("", null, false)
                    }
                    if (text.isNotBlank()) {
                        onCopyLine?.invoke(text, pid, mayBeTruncated)
                    }
                    return true
                }
            }
        }

        val virtualCtrl = modifierDelegate?.consumeCtrl() ?: false
        val ctrl = hwCtrl || virtualCtrl

        // When Ctrl is held on hardware keyboard, getUnicodeChar(meta) may return 0; strip Ctrl/Meta to extract letter
        val metaForChar = event.metaState and
            (KeyEvent.META_CTRL_MASK or KeyEvent.META_ALT_MASK or KeyEvent.META_META_MASK).inv()
        val unicode = if (ctrl || alt) event.getUnicodeChar(metaForChar) else event.unicodeChar

        val bytes = InputEncoder.encodeKeyEvent(
            keyCode = keyCode,
            unicodeChar = unicode,
            ctrl = ctrl,
            alt = alt,
            shift = shift,
            appCursorKeys = isAppCursorKeys(),
            appKeypad = isAppKeypad() && !event.isNumLockOn,
        )
        if (bytes != null) {
            onInputBytes?.invoke(bytes)
            return true
        }
        return false
    }

    companion object {
        private const val MAX_FLING_STEPS_PER_FRAME = 6
    }
}
