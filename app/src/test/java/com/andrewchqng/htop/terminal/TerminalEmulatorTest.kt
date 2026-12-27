package com.andrewchqng.htop.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class TerminalEmulatorTest {

    private fun feed(emu: TerminalEmulator, text: String) {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        emu.process(bytes, bytes.size)
    }

    @Test
    fun testPendingWrapSemantics() {
        val emu = TerminalEmulator(initialCols = 5, initialRows = 3)
        feed(emu, "ABCDE")
        assertEquals(0, emu.buffer.cursorRow)
        assertEquals(4, emu.buffer.cursorCol)
        assertTrue(emu.buffer.pendingWrap)
        assertEquals("ABCDE", emu.buffer.rowText(0))

        feed(emu, "F")
        assertEquals(1, emu.buffer.cursorRow)
        assertEquals(1, emu.buffer.cursorCol)
        assertFalse(emu.buffer.pendingWrap)
        assertEquals("F", emu.buffer.rowText(1))
    }

    @Test
    fun testMultiParamPrivateModesAndHtopSequences() {
        val emu = TerminalEmulator(initialCols = 80, initialRows = 24)
        feed(
            emu,
            "\u001B[?1049h\u001B[22;0;0t\u001B[1;24r\u001B(B\u001B[m\u001B[4l\u001B[?7h" +
                "\u001B[H\u001B[2J\u001B[?1h\u001B=\u001B[?25l\u001B[?1006;1000h" +
                "\u001B[2d  \u001B[36m  0\u001B[39m\u001B[0;1m[\u001B[0m\u001B[32m|||||\u001B[90m  46.2%\u001B[39m]",
        )

        assertTrue(emu.buffer.isAltScreen)
        assertTrue(emu.buffer.applicationCursorKeys)
        assertTrue(emu.buffer.applicationKeypad)
        assertFalse(emu.buffer.cursorVisible)
        assertTrue(emu.buffer.sgrMouseMode)
        assertEquals(1000, emu.buffer.mouseTrackingMode)
        assertEquals("    0[|||||  46.2%]", emu.buffer.rowText(1))

        feed(emu, "\u001B[?1006;1000l\u001B[?25h\u001B[?1049l")
        assertFalse(emu.buffer.sgrMouseMode)
        assertEquals(0, emu.buffer.mouseTrackingMode)
        assertTrue(emu.buffer.cursorVisible)
        assertFalse(emu.buffer.isAltScreen)
    }

    @Test
    fun testSgrColors16And256AndTrueColor() {
        val emu = TerminalEmulator(initialCols = 20, initialRows = 4)
        feed(emu, "\u001B[90mA\u001B[38;5;196;48;5;235mB\u001B[38;2;12;34;56;48:2::200:100:50mC\u001B[0mD")

        val scr = emu.buffer.active
        assertEquals(TerminalColors.ansi16(8), scr.fg[0])
        assertEquals(TerminalColors.indexed256(196), scr.fg[1])
        assertEquals(TerminalColors.indexed256(235), scr.bg[1])
        assertEquals(TerminalColors.rgb(12, 34, 56), scr.fg[2])
        assertEquals(TerminalColors.rgb(200, 100, 50), scr.bg[2])
        assertEquals(0, scr.fg[3])
        assertEquals(0, scr.bg[3])
    }

    @Test
    fun testEditEraseAndScrollRegion() {
        val emu = TerminalEmulator(initialCols = 10, initialRows = 5)
        feed(emu, "row1\r\nrow2\r\nrow3\r\nrow4\r\nrow5")
        feed(emu, "\u001B[2;4r\u001B[4;1H\n")
        assertEquals("row1", emu.buffer.rowText(0))
        assertEquals("row3", emu.buffer.rowText(1))
        assertEquals("row4", emu.buffer.rowText(2))
        assertEquals("", emu.buffer.rowText(3))
        assertEquals("row5", emu.buffer.rowText(4))

        // ECH (erase chars without moving cursor)
        feed(emu, "\u001B[1;2H\u001B[2X")
        assertEquals("r  1", emu.buffer.rowText(0))
        assertEquals(1, emu.buffer.cursorCol)
    }

    @Test
    fun testSplitUtf8AndDecLineDrawing() {
        val emu = TerminalEmulator(initialCols = 20, initialRows = 3)
        val utf8Bytes = "├─htop".toByteArray(StandardCharsets.UTF_8)
        // Feed 1 byte at a time to test split multi-byte UTF-8 sequences
        for (b in utf8Bytes) {
            emu.process(byteArrayOf(b), 1)
        }
        assertEquals("├─htop", emu.buffer.rowText(0))

        feed(emu, "\r\n\u001B(0lqkx\u001B(B")
        assertEquals("┌─┐│", emu.buffer.rowText(1))
    }

    @Test
    fun testAltScreenSavesMainScreenAndDsrResponse() {
        var reply = ""
        val emu = TerminalEmulator(initialCols = 20, initialRows = 5) { bytes ->
            reply = String(bytes, StandardCharsets.US_ASCII)
        }
        feed(emu, "MAIN")
        feed(emu, "\u001B[?1049h\u001B[2;5HALT\u001B[6n")
        assertEquals("\u001B[2;8R", reply)
        assertEquals("    ALT", emu.buffer.rowText(1))

        feed(emu, "\u001B[?1049l")
        assertEquals("MAIN", emu.buffer.rowText(0))
        assertEquals(0, emu.buffer.cursorRow)
        assertEquals(4, emu.buffer.cursorCol)
    }

    @Test
    fun testToyboxTopStartupAndDsrScreenProbe() {
        var reply = ""
        val emu = TerminalEmulator(initialCols = 80, initialRows = 24) { bytes ->
            reply = String(bytes, StandardCharsets.US_ASCII)
        }
        feed(
            emu,
            "\u001B[s\u001B[999C\u001B[999B\u001B[6n\u001B[u\u001B[H\u001B[J\u001B[?25l" +
                "Tasks: 599 total,   2 running, 597 sleeping",
        )
        assertEquals("\u001B[24;80R", reply)
        assertEquals("Tasks: 599 total,   2 running, 597 sleeping", emu.buffer.rowText(0))
        assertFalse(emu.buffer.cursorVisible)
    }

    @Test
    fun testZeroAllocCsiDefaultParamsColonColorsAndProcessDirtyFlag() {
        val emu = TerminalEmulator(initialCols = 20, initialRows = 5)
        emu.buffer.clearDirty()
        assertFalse(emu.buffer.hasDirtyRows())

        // Pure OSC title update should not dirty any screen row or move cursor
        val dirtyOsc = emu.process("\u001B]0;htop\u0007".toByteArray(StandardCharsets.UTF_8))
        assertFalse(dirtyOsc)
        assertFalse(emu.buffer.hasDirtyRows())

        // Default/omitted first param (;5H -> row 1, col 5) + 256/truecolor colon subparams + trailing reset
        val dirtyDraw = emu.process(
            "\u001B[;5H\u001B[38:5:196;48:2:10:20:30mXY\u001B[m!".toByteArray(StandardCharsets.UTF_8),
        )
        assertTrue(dirtyDraw)
        assertTrue(emu.buffer.isRowDirty(0))
        assertFalse(emu.buffer.isRowDirty(1))
        assertEquals("    XY!", emu.buffer.rowText(0))
        assertEquals(TerminalColors.indexed256(196), emu.buffer.active.fg[4])
        assertEquals(TerminalColors.rgb(10, 20, 30), emu.buffer.active.bg[4])
        assertEquals(0, emu.buffer.active.fg[6])
        assertEquals(0, emu.buffer.active.bg[6])

        emu.buffer.clearDirty()
        assertFalse(emu.buffer.hasDirtyRows())
    }

    @Test
    fun testSnapshotTextTrimsTrailingBlankRows() {
        val emu = TerminalEmulator(initialCols = 16, initialRows = 6)
        feed(emu, "├─header\r\n\r\n1234 htop")
        assertEquals("├─header\n\n1234 htop", emu.buffer.snapshotText())
    }

    @Test
    fun testResizePreservesVisibleIntersectionAndClearsPendingWrap() {
        val emu = TerminalEmulator(initialCols = 6, initialRows = 3)
        feed(emu, "abcdef\r\nghijkl")
        emu.resize(cols = 3, rows = 2)

        assertEquals(3, emu.buffer.cols)
        assertEquals(2, emu.buffer.rows)
        assertEquals("abc", emu.buffer.rowText(0))
        assertEquals("ghi", emu.buffer.rowText(1))

        val wrapEmu = TerminalEmulator(initialCols = 3, initialRows = 2)
        feed(wrapEmu, "abc")
        assertTrue(wrapEmu.buffer.pendingWrap)
        wrapEmu.resize(cols = 4, rows = 2)
        assertFalse(wrapEmu.buffer.pendingWrap)
    }

    @Test
    fun testMalformedUtf8RecoversAndContinuesPrinting() {
        val emu = TerminalEmulator(initialCols = 8, initialRows = 2)
        emu.process(byteArrayOf(0xF0.toByte(), '('.code.toByte(), 0x8C.toByte(), 'x'.code.toByte()))
        assertEquals("(�x", emu.buffer.rowText(0))
    }

    @Test
    fun testWideCharResizeAndInsertCharsBoundaryCleanup() {
        val emu = TerminalEmulator(initialCols = 6, initialRows = 2)
        feed(emu, "ab漢字")
        assertEquals("ab漢字", emu.buffer.rowText(0))
        emu.resize(cols = 4, rows = 2)
        assertEquals("ab漢", emu.buffer.rowText(0))
        emu.resize(cols = 3, rows = 2)
        assertEquals("ab", emu.buffer.rowText(0))

        val insEmu = TerminalEmulator(initialCols = 5, initialRows = 1)
        feed(insEmu, "ab漢d")
        feed(insEmu, "\u001B[1;1H\u001B[2@")
        assertEquals("  ab", insEmu.buffer.rowText(0))
    }

    @Test
    fun testCsiIntermediatesIgnoredMouseDisableScopedAndCanAbortsStrings() {
        val emu = TerminalEmulator(initialCols = 10, initialRows = 3)
        feed(emu, "hello")
        val colBefore = emu.buffer.cursorCol
        feed(emu, "\u001B[1 @\u001B[1 A")
        assertEquals("hello", emu.buffer.rowText(0))
        assertEquals(colBefore, emu.buffer.cursorCol)

        feed(emu, "\u001B[?1000h\u001B[?1002l")
        assertEquals(1000, emu.buffer.mouseTrackingMode)
        feed(emu, "\u001B[?1000l")
        assertEquals(0, emu.buffer.mouseTrackingMode)

        feed(emu, "\u001B]0;title\u0018A\u001BPdcs\u001AB")
        assertEquals("helloAB", emu.buffer.rowText(0))
    }

    @Test
    fun testUtf8Continuation0x9CInsideOscAndDcsDoesNotLeak() {
        val emu = TerminalEmulator(4, 20)
        // ✓ is U+2713 -> UTF-8 E2 9C 93 (contains 0x9C)
        feed(emu, "\u001B]0;ok ✓ title\u0007A")
        feed(emu, "\u001BPdcs ✓\u001B\\B")
        assertEquals("AB", emu.buffer.rowText(0))
    }

    @Test
    fun testWideCharDeleteCharsAndClearRangeResetAttrs() {
        val buf = TerminalBuffer(2, 10)
        buf.setWideCell(0, 0, '中'.code, 1, 0, TerminalBuffer.ATTR_UNDERLINE)
        buf.setCell(0, 2, 'x'.code, 1, 0, 0)
        // Deleting starting at col 1 (the WIDE_CONTINUATION half) must clear col 0 and its attrs
        buf.deleteChars(0, 1, 1)
        assertEquals(' '.code, buf.active.chars[0])
        assertEquals(0.toByte(), buf.active.attrs[0])
    }

    @Test
    fun testRowTextSkipsWideContinuationAndTrimsTrailingSpaces() {
        val buf = TerminalBuffer(12, 2)
        buf.setWideCell(0, 0, '中'.code, 0, 0, 0)
        buf.setCell(0, 2, '1'.code, 0, 0, 0)
        buf.setCell(0, 3, '2'.code, 0, 0, 0)
        assertEquals("中12", buf.rowText(0))
        assertEquals("", buf.rowText(1))
    }

    @Test
    fun testLogicalLineTextJoinsSoftWrappedRowsOnly() {
        val emu = TerminalEmulator(initialCols = 5, initialRows = 5)
        // Auto-wrap across 3 rows: "abcdefghijkl" -> "abcde", "fghij", "kl"
        feed(emu, "abcdefghijkl\r\nnext")
        assertEquals("abcdefghijkl", emu.buffer.logicalLineText(0))
        assertEquals("abcdefghijkl", emu.buffer.logicalLineText(1))
        assertEquals("abcdefghijkl", emu.buffer.logicalLineText(2))
        assertEquals("next", emu.buffer.logicalLineText(3))
        // rowText stays single-row for existing callers
        assertEquals("abcde", emu.buffer.rowText(0))
    }

    @Test
    fun testScrollUpAndEraseClearWrappedFlags() {
        val emu = TerminalEmulator(initialCols = 5, initialRows = 3)
        feed(emu, "abcdefgh") // row 0="abcde", row 1="fgh" (wrapped)
        assertEquals("abcdefgh", emu.buffer.logicalLineText(1))
        emu.buffer.scrollUp(0, 2, 1)
        assertEquals("fgh", emu.buffer.logicalLineText(0))
        // Row 0 wrapped flag shifted up from row 1
        assertEquals(true, emu.buffer.isRowWrapped(0))
        emu.buffer.clearRows(0, 1)
        assertEquals(false, emu.buffer.isRowWrapped(0))
    }

    @Test
    fun testAsciiFastPathWideCharOverlapPendingWrapAndRep() {
        val emu = TerminalEmulator(initialCols = 6, initialRows = 2)
        feed(emu, "ab漢字")
        // Overwrite right half of 漢 (col 3) and left half of 字 (col 4) with ASCII run
        feed(emu, "\u001B[1;4Hxy")
        assertEquals("ab xy", emu.buffer.rowText(0))
        assertEquals(0, emu.buffer.active.fg[2])
        assertEquals(0.toByte(), emu.buffer.active.attrs[2])
        assertEquals(0, emu.buffer.active.fg[5])
        assertEquals(0.toByte(), emu.buffer.active.attrs[5])

        // Right-margin pendingWrap and REP after ASCII run
        feed(emu, "\u001B[2;4HAB")
        feed(emu, "C")
        assertEquals(1, emu.buffer.cursorRow)
        assertEquals(5, emu.buffer.cursorCol)
        assertTrue(emu.buffer.pendingWrap)
        assertEquals("   ABC", emu.buffer.rowText(1))

        feed(emu, "\u001B[2;1HZ\u001B[2b")
        assertEquals("ZZZABC", emu.buffer.rowText(1))
    }

    @Test
    fun testAsciiFastPathWithMixedSgrAndUtf8() {
        val emu = TerminalEmulator(initialCols = 16, initialRows = 2)
        feed(emu, "\u001B[32mhello\u001B[0m├─\u001B[31mworld")
        assertEquals("hello├─world", emu.buffer.rowText(0))
        assertEquals(TerminalColors.ansi16(2), emu.buffer.active.fg[0])
        assertEquals(TerminalColors.ansi16(2), emu.buffer.active.fg[4])
        assertEquals(0, emu.buffer.active.fg[5])
        assertEquals(TerminalColors.ansi16(1), emu.buffer.active.fg[7])
    }
}
