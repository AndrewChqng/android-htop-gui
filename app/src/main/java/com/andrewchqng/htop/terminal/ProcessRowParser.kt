package com.andrewchqng.htop.terminal

object ProcessRowParser {

    private val PID_TOKEN_REGEX = Regex("""\bPID\b""")

    fun extractPid(rows: List<String>, targetRow: Int): Int? =
        extractPid(rows.size, { rows[it] }, targetRow)

    fun extractPid(rowCount: Int, rowAt: (Int) -> String, targetRow: Int): Int? {
        if (targetRow !in 0 until rowCount) {
            return null
        }
        val target = rowAt(targetRow)
        if (target.isBlank()) {
            return null
        }
        val (startCol, endCol) = findPidHeaderAbove(rowAt, targetRow) ?: return null
        if (target.length <= startCol) {
            return null
        }
        val probeEnd = endCol.coerceAtMost(target.length)
        var sliceStart = startCol
        var sliceEnd = probeEnd
        while (sliceStart < probeEnd && target[sliceStart] == ' ') {
            sliceStart++
        }
        while (sliceEnd > sliceStart && target[sliceEnd - 1] == ' ') {
            sliceEnd--
        }
        if (sliceStart >= sliceEnd) {
            return null
        }
        // Expand across adjacent digits belonging to the same right- or left-aligned PID token.
        while (sliceStart > 0 && !target[sliceStart - 1].isWhitespace()) {
            sliceStart--
        }
        while (sliceEnd < target.length && !target[sliceEnd].isWhitespace()) {
            sliceEnd++
        }
        val raw = target.substring(sliceStart, sliceEnd)
        if (raw.isEmpty() || !raw.all { it in '0'..'9' }) {
            return null
        }
        return raw.toIntOrNull()?.takeIf { it > 0 }
    }

    private fun findPidHeaderAbove(rowAt: (Int) -> String, targetRow: Int): Pair<Int, Int>? {
        for (r in targetRow - 1 downTo 0) {
            val line = rowAt(r)
            val match = PID_TOKEN_REGEX.find(line) ?: continue
            // Ensure this looks like an htop/top column header line (multiple column tokens)
            if (line.contains("USER") || line.contains("PRI") || line.contains("Command") || line.contains("ARGS")) {
                return match.range.first to (match.range.last + 1)
            }
        }
        return null
    }
}
