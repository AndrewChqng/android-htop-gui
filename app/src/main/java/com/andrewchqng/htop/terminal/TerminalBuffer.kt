package com.andrewchqng.htop.terminal

import kotlin.math.min

class TerminalBuffer(initialCols: Int = 80, initialRows: Int = 24) {

    class Screen(var cols: Int, var rows: Int) {
        var chars: IntArray = IntArray(cols * rows) { ' '.code }
        var fg: IntArray = IntArray(cols * rows)
        var bg: IntArray = IntArray(cols * rows)
        var attrs: ByteArray = ByteArray(cols * rows)
        var wrapped: BooleanArray = BooleanArray(rows)

        fun resize(newCols: Int, newRows: Int) {
            if (newCols == cols && newRows == rows) {
                return
            }
            val newSize = newCols * newRows
            val newChars = IntArray(newSize) { ' '.code }
            val newFg = IntArray(newSize)
            val newBg = IntArray(newSize)
            val newAttrs = ByteArray(newSize)
            val newWrapped = BooleanArray(newRows)

            val copyRows = min(rows, newRows)
            val copyCols = min(cols, newCols)
            for (r in 0 until copyRows) {
                val srcOff = r * cols
                val dstOff = r * newCols
                chars.copyInto(newChars, dstOff, srcOff, srcOff + copyCols)
                fg.copyInto(newFg, dstOff, srcOff, srcOff + copyCols)
                bg.copyInto(newBg, dstOff, srcOff, srcOff + copyCols)
                attrs.copyInto(newAttrs, dstOff, srcOff, srcOff + copyCols)
                if (copyCols > 0 && copyCols < cols && chars[srcOff + copyCols] == WIDE_CONTINUATION) {
                    newChars[dstOff + copyCols - 1] = ' '.code
                    newFg[dstOff + copyCols - 1] = 0
                    newAttrs[dstOff + copyCols - 1] = 0
                }
                newWrapped[r] = wrapped[r]
            }

            cols = newCols
            rows = newRows
            chars = newChars
            fg = newFg
            bg = newBg
            attrs = newAttrs
            wrapped = newWrapped
        }

        fun clearAll(fillBg: Int) {
            chars.fill(' '.code)
            fg.fill(0)
            bg.fill(fillBg)
            attrs.fill(0)
            wrapped.fill(false)
        }
    }

    data class SavedCursor(
        var row: Int = 0,
        var col: Int = 0,
        var fg: Int = 0,
        var bg: Int = 0,
        var attrs: Int = 0,
        var pendingWrap: Boolean = false,
        var g0DecGraphics: Boolean = false,
        var g1DecGraphics: Boolean = false,
        var useG1: Boolean = false,
        var originMode: Boolean = false,
    )

    var cols: Int = initialCols.coerceAtLeast(1)
        private set
    var rows: Int = initialRows.coerceAtLeast(1)
        private set

    private val mainScreen = Screen(cols, rows)
    private var altScreen: Screen? = null
    val hasAltScreenAllocated: Boolean
        get() = altScreen != null
    var isAltScreen: Boolean = false
        private set

    var active: Screen = mainScreen
        private set

    var cursorRow: Int = 0
    var cursorCol: Int = 0
    var pendingWrap: Boolean = false
    var cursorVisible: Boolean = true

    var scrollTop: Int = 0
    var scrollBottom: Int = rows - 1

    var curFg: Int = 0
    var curBg: Int = 0
    var curAttrs: Int = 0

    var autoWrap: Boolean = true
    var originMode: Boolean = false
    var insertMode: Boolean = false
    var newLineMode: Boolean = false
    var applicationCursorKeys: Boolean = false
    var applicationKeypad: Boolean = false
    var mouseTrackingMode: Int = 0 // 0=off, 1000=normal, 1002=button-event, 1003=any-event
    var sgrMouseMode: Boolean = false
    var bracketedPasteMode: Boolean = false

    var g0DecGraphics: Boolean = false
    var g1DecGraphics: Boolean = false
    var useG1: Boolean = false

    private val savedMainCursor = SavedCursor()
    private val savedAltCursor = SavedCursor()

    var dirtyAll: Boolean = true
        private set
    private var dirtyRowBits = LongArray(4)

    fun markRowDirty(row: Int) {
        if (row !in 0 until rows || dirtyAll) {
            return
        }
        val word = row ushr 6
        if (word < dirtyRowBits.size) {
            dirtyRowBits[word] = dirtyRowBits[word] or (1L shl (row and 63))
        } else {
            dirtyAll = true
        }
    }

    fun markRangeRowsDirty(startRow: Int, endRowExclusive: Int) {
        if (dirtyAll) {
            return
        }
        val s = startRow.coerceAtLeast(0)
        val e = endRowExclusive.coerceAtMost(rows)
        for (r in s until e) {
            markRowDirty(r)
        }
    }

    fun markAllDirty() {
        dirtyAll = true
    }

    fun hasDirtyRows(): Boolean {
        if (dirtyAll) {
            return true
        }
        for (word in dirtyRowBits) {
            if (word != 0L) {
                return true
            }
        }
        return false
    }

    fun isRowDirty(row: Int): Boolean {
        if (dirtyAll) {
            return true
        }
        if (row !in 0 until rows) {
            return false
        }
        val word = row ushr 6
        return word < dirtyRowBits.size && (dirtyRowBits[word] and (1L shl (row and 63))) != 0L
    }

    fun clearDirty() {
        dirtyAll = false
        dirtyRowBits.fill(0L)
    }

    fun useAlternateScreen(enable: Boolean, clearOnSwitch: Boolean = true, saveRestoreCursor: Boolean = true) {
        if (enable == isAltScreen) {
            if (enable && clearOnSwitch) {
                active.clearAll(0)
                markAllDirty()
            }
            return
        }
        if (saveRestoreCursor) {
            saveCursor()
        }
        isAltScreen = enable
        active = if (enable) {
            altScreen ?: Screen(cols, rows).also { altScreen = it }
        } else {
            mainScreen
        }
        if (enable && clearOnSwitch) {
            active.clearAll(0)
        }
        if (saveRestoreCursor) {
            restoreCursor()
        }
        scrollTop = 0
        scrollBottom = rows - 1
        cursorRow = cursorRow.coerceIn(0, rows - 1)
        cursorCol = cursorCol.coerceIn(0, cols - 1)
        pendingWrap = false
        markAllDirty()
    }

    fun saveCursor() {
        val target = if (isAltScreen) savedAltCursor else savedMainCursor
        target.row = cursorRow
        target.col = cursorCol
        target.fg = curFg
        target.bg = curBg
        target.attrs = curAttrs
        target.pendingWrap = pendingWrap
        target.g0DecGraphics = g0DecGraphics
        target.g1DecGraphics = g1DecGraphics
        target.useG1 = useG1
        target.originMode = originMode
    }

    fun restoreCursor() {
        val src = if (isAltScreen) savedAltCursor else savedMainCursor
        cursorRow = src.row.coerceIn(0, rows - 1)
        cursorCol = src.col.coerceIn(0, cols - 1)
        curFg = src.fg
        curBg = src.bg
        curAttrs = src.attrs
        pendingWrap = src.pendingWrap && cursorCol == cols - 1
        g0DecGraphics = src.g0DecGraphics
        g1DecGraphics = src.g1DecGraphics
        useG1 = src.useG1
        originMode = src.originMode
    }

    fun reset() {
        useAlternateScreen(enable = false, clearOnSwitch = false, saveRestoreCursor = false)
        mainScreen.clearAll(0)
        altScreen?.clearAll(0)
        cursorRow = 0
        cursorCol = 0
        pendingWrap = false
        cursorVisible = true
        scrollTop = 0
        scrollBottom = rows - 1
        curFg = 0
        curBg = 0
        curAttrs = 0
        autoWrap = true
        originMode = false
        insertMode = false
        newLineMode = false
        applicationCursorKeys = false
        applicationKeypad = false
        mouseTrackingMode = 0
        sgrMouseMode = false
        bracketedPasteMode = false
        g0DecGraphics = false
        g1DecGraphics = false
        useG1 = false
        savedMainCursor.apply {
            row = 0; col = 0; fg = 0; bg = 0; attrs = 0; pendingWrap = false
            g0DecGraphics = false; g1DecGraphics = false; useG1 = false; originMode = false
        }
        savedAltCursor.apply {
            row = 0; col = 0; fg = 0; bg = 0; attrs = 0; pendingWrap = false
            g0DecGraphics = false; g1DecGraphics = false; useG1 = false; originMode = false
        }
        markAllDirty()
    }

    fun resize(newCols: Int, newRows: Int) {
        val clampedCols = newCols.coerceAtLeast(1)
        val clampedRows = newRows.coerceAtLeast(1)
        if (clampedCols == cols && clampedRows == rows) {
            return
        }
        mainScreen.resize(clampedCols, clampedRows)
        altScreen?.resize(clampedCols, clampedRows)
        cols = clampedCols
        rows = clampedRows
        val neededWords = (clampedRows + 63) ushr 6
        if (dirtyRowBits.size < neededWords) {
            dirtyRowBits = LongArray(neededWords)
        }
        scrollTop = 0
        scrollBottom = rows - 1
        cursorRow = cursorRow.coerceIn(0, rows - 1)
        cursorCol = cursorCol.coerceIn(0, cols - 1)
        pendingWrap = false
        markAllDirty()
    }

    fun setCell(row: Int, col: Int, codePoint: Int, fg: Int, bg: Int, attrs: Int) {
        if (row !in 0 until rows || col !in 0 until cols) {
            return
        }
        val idx = row * cols + col
        // Clean up any orphaned half of an existing wide character
        if (active.chars[idx] == WIDE_CONTINUATION && col > 0) {
            active.chars[idx - 1] = ' '.code
            active.fg[idx - 1] = 0
            active.attrs[idx - 1] = 0
        } else if (col + 1 < cols && active.chars[idx + 1] == WIDE_CONTINUATION) {
            active.chars[idx + 1] = ' '.code
            active.fg[idx + 1] = 0
            active.attrs[idx + 1] = 0
        }
        active.chars[idx] = codePoint
        active.fg[idx] = fg
        active.bg[idx] = bg
        active.attrs[idx] = attrs.toByte()
        markRowDirty(row)
    }

    fun setWideCell(row: Int, col: Int, codePoint: Int, fg: Int, bg: Int, attrs: Int) {
        if (row !in 0 until rows || col !in 0 until (cols - 1)) {
            return
        }
        setCell(row, col, codePoint, fg, bg, attrs)
        val nextIdx = row * cols + col + 1
        if (col + 2 < cols && active.chars[nextIdx + 1] == WIDE_CONTINUATION) {
            active.chars[nextIdx + 1] = ' '.code
            active.fg[nextIdx + 1] = 0
            active.attrs[nextIdx + 1] = 0
        }
        active.chars[nextIdx] = WIDE_CONTINUATION
        active.fg[nextIdx] = fg
        active.bg[nextIdx] = bg
        active.attrs[nextIdx] = attrs.toByte()
    }

    fun clearRange(row: Int, startCol: Int, endColExclusive: Int, fillBg: Int = curBg) {
        if (row !in 0 until rows) {
            return
        }
        val start = startCol.coerceIn(0, cols)
        val end = endColExclusive.coerceIn(start, cols)
        if (start >= end) {
            return
        }
        val rowOff = row * cols
        if (start > 0 && active.chars[rowOff + start] == WIDE_CONTINUATION) {
            active.chars[rowOff + start - 1] = ' '.code
            active.fg[rowOff + start - 1] = 0
            active.attrs[rowOff + start - 1] = 0
        }
        if (end < cols && active.chars[rowOff + end] == WIDE_CONTINUATION) {
            active.chars[rowOff + end] = ' '.code
            active.fg[rowOff + end] = 0
            active.attrs[rowOff + end] = 0
        }
        active.chars.fill(' '.code, rowOff + start, rowOff + end)
        active.fg.fill(0, rowOff + start, rowOff + end)
        active.bg.fill(fillBg, rowOff + start, rowOff + end)
        active.attrs.fill(0, rowOff + start, rowOff + end)
        markRowDirty(row)
    }

    fun clearRows(startRow: Int, endRowExclusive: Int, fillBg: Int = curBg) {
        val s = startRow.coerceIn(0, rows)
        val e = endRowExclusive.coerceIn(s, rows)
        if (s >= e) {
            return
        }
        val startIdx = s * cols
        val endIdx = e * cols
        active.chars.fill(' '.code, startIdx, endIdx)
        active.fg.fill(0, startIdx, endIdx)
        active.bg.fill(fillBg, startIdx, endIdx)
        active.attrs.fill(0, startIdx, endIdx)
        active.wrapped.fill(false, s, e)
        markRangeRowsDirty(s, e)
    }

    fun setRowWrapped(row: Int, wrapped: Boolean) {
        if (row in 0 until rows) {
            active.wrapped[row] = wrapped
        }
    }

    fun isRowWrapped(row: Int): Boolean =
        row in 0 until rows && active.wrapped[row]

    fun scrollUp(top: Int = scrollTop, bottom: Int = scrollBottom, count: Int = 1, fillBg: Int = curBg) {
        val t = top.coerceIn(0, rows - 1)
        val b = bottom.coerceIn(t, rows - 1)
        val n = count.coerceAtLeast(1)
        val regionHeight = b - t + 1
        if (n >= regionHeight) {
            clearRows(t, b + 1, fillBg)
            return
        }
        val srcStart = (t + n) * cols
        val srcEnd = (b + 1) * cols
        val dstStart = t * cols
        active.chars.copyInto(active.chars, dstStart, srcStart, srcEnd)
        active.fg.copyInto(active.fg, dstStart, srcStart, srcEnd)
        active.bg.copyInto(active.bg, dstStart, srcStart, srcEnd)
        active.attrs.copyInto(active.attrs, dstStart, srcStart, srcEnd)
        active.wrapped.copyInto(active.wrapped, t, t + n, b + 1)
        clearRows(b - n + 1, b + 1, fillBg)
        markRangeRowsDirty(t, b + 1)
    }

    fun scrollDown(top: Int = scrollTop, bottom: Int = scrollBottom, count: Int = 1, fillBg: Int = curBg) {
        val t = top.coerceIn(0, rows - 1)
        val b = bottom.coerceIn(t, rows - 1)
        val n = count.coerceAtLeast(1)
        val regionHeight = b - t + 1
        if (n >= regionHeight) {
            clearRows(t, b + 1, fillBg)
            return
        }
        val srcStart = t * cols
        val srcEnd = (b - n + 1) * cols
        val dstStart = (t + n) * cols
        active.chars.copyInto(active.chars, dstStart, srcStart, srcEnd)
        active.fg.copyInto(active.fg, dstStart, srcStart, srcEnd)
        active.bg.copyInto(active.bg, dstStart, srcStart, srcEnd)
        active.attrs.copyInto(active.attrs, dstStart, srcStart, srcEnd)
        active.wrapped.copyInto(active.wrapped, t + n, t, b - n + 1)
        clearRows(t, t + n, fillBg)
        markRangeRowsDirty(t, b + 1)
    }

    fun insertChars(row: Int, col: Int, count: Int, fillBg: Int = curBg) {
        if (row !in 0 until rows || col !in 0 until cols) {
            return
        }
        val n = count.coerceIn(1, cols - col)
        val rowOff = row * cols
        if (col > 0 && active.chars[rowOff + col] == WIDE_CONTINUATION) {
            active.chars[rowOff + col - 1] = ' '.code
            active.fg[rowOff + col - 1] = 0
            active.bg[rowOff + col - 1] = fillBg
            active.attrs[rowOff + col - 1] = 0
        }
        val moveCount = cols - col - n
        val splitRightEdge = moveCount > 0 && active.chars[rowOff + col + moveCount] == WIDE_CONTINUATION
        if (moveCount > 0) {
            val srcStart = rowOff + col
            val dstStart = rowOff + col + n
            active.chars.copyInto(active.chars, dstStart, srcStart, srcStart + moveCount)
            active.fg.copyInto(active.fg, dstStart, srcStart, srcStart + moveCount)
            active.bg.copyInto(active.bg, dstStart, srcStart, srcStart + moveCount)
            active.attrs.copyInto(active.attrs, dstStart, srcStart, srcStart + moveCount)
        }
        clearRange(row, col, col + n, fillBg)
        if (splitRightEdge) {
            val edgeIdx = rowOff + cols - 1
            active.chars[edgeIdx] = ' '.code
            active.fg[edgeIdx] = 0
            active.bg[edgeIdx] = fillBg
            active.attrs[edgeIdx] = 0
        }
    }

    fun deleteChars(row: Int, col: Int, count: Int, fillBg: Int = curBg) {
        if (row !in 0 until rows || col !in 0 until cols) {
            return
        }
        val n = count.coerceIn(1, cols - col)
        val rowOff = row * cols
        if (col > 0 && active.chars[rowOff + col] == WIDE_CONTINUATION) {
            active.chars[rowOff + col - 1] = ' '.code
            active.fg[rowOff + col - 1] = 0
            active.bg[rowOff + col - 1] = fillBg
            active.attrs[rowOff + col - 1] = 0
        }
        val moveCount = cols - col - n
        if (moveCount > 0) {
            val srcStart = rowOff + col + n
            val dstStart = rowOff + col
            active.chars.copyInto(active.chars, dstStart, srcStart, srcStart + moveCount)
            active.fg.copyInto(active.fg, dstStart, srcStart, srcStart + moveCount)
            active.bg.copyInto(active.bg, dstStart, srcStart, srcStart + moveCount)
            active.attrs.copyInto(active.attrs, dstStart, srcStart, srcStart + moveCount)
            if (active.chars[dstStart] == WIDE_CONTINUATION) {
                active.chars[dstStart] = ' '.code
                active.fg[dstStart] = 0
                active.bg[dstStart] = fillBg
                active.attrs[dstStart] = 0
            }
        }
        clearRange(row, cols - n, cols, fillBg)
    }

    fun rowText(row: Int): String {
        if (row !in 0 until rows) {
            return ""
        }
        val sb = StringBuilder(cols)
        val off = row * cols
        for (c in 0 until cols) {
            val cp = active.chars[off + c]
            if (cp == WIDE_CONTINUATION) {
                continue
            }
            if (cp <= 0) {
                sb.append(' ')
            } else {
                sb.appendCodePoint(cp)
            }
        }
        return sb.toString().trimEnd()
    }

    private fun rawRowText(row: Int): String {
        val sb = StringBuilder(cols)
        val off = row * cols
        for (c in 0 until cols) {
            val cp = active.chars[off + c]
            if (cp == WIDE_CONTINUATION) {
                continue
            }
            sb.appendCodePoint(if (cp <= 0) ' '.code else cp)
        }
        return sb.toString()
    }

    fun logicalLineText(row: Int): String {
        if (row !in 0 until rows) {
            return ""
        }
        var startRow = row
        while (startRow > 0 && active.wrapped[startRow]) {
            startRow--
        }
        var endRow = row
        while (endRow + 1 < rows && active.wrapped[endRow + 1]) {
            endRow++
        }
        if (startRow == endRow) {
            return rowText(row)
        }
        val sb = StringBuilder((endRow - startRow + 1) * cols)
        for (r in startRow..endRow) {
            sb.append(rawRowText(r))
        }
        return sb.toString().trimEnd()
    }

    fun isLogicalLineFullWidth(row: Int): Boolean {
        if (row !in 0 until rows) {
            return false
        }
        var endRow = row
        while (endRow + 1 < rows && active.wrapped[endRow + 1]) {
            endRow++
        }
        val lastCell = active.chars[endRow * cols + (cols - 1)]
        return lastCell > ' '.code || lastCell == WIDE_CONTINUATION
    }

    private fun isRowBlank(row: Int): Boolean {
        val off = row * cols
        val end = off + cols
        val cArr = active.chars
        for (i in off until end) {
            val cp = cArr[i]
            if (cp > ' '.code && cp != WIDE_CONTINUATION) {
                return false
            }
        }
        return true
    }

    fun snapshotText(): String {
        var lastNonEmpty = -1
        for (r in rows - 1 downTo 0) {
            if (!isRowBlank(r)) {
                lastNonEmpty = r
                break
            }
        }
        if (lastNonEmpty < 0) {
            return ""
        }
        val sb = StringBuilder((lastNonEmpty + 1) * 40)
        for (r in 0..lastNonEmpty) {
            if (r > 0) sb.append('\n')
            sb.append(rowText(r))
        }
        return sb.toString()
    }

    companion object {
        const val WIDE_CONTINUATION = -1

        const val ATTR_BOLD = 1 shl 0
        const val ATTR_DIM = 1 shl 1
        const val ATTR_ITALIC = 1 shl 2
        const val ATTR_UNDERLINE = 1 shl 3
        const val ATTR_REVERSE = 1 shl 4
        const val ATTR_INVISIBLE = 1 shl 5
        const val ATTR_STRIKETHROUGH = 1 shl 6
    }
}
