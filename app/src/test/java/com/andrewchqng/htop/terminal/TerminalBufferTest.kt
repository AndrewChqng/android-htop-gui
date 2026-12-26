package com.andrewchqng.htop.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalBufferTest {

    @Test
    fun altScreenAllocatedLazily() {
        val buf = TerminalBuffer(initialCols = 10, initialRows = 4)
        assertFalse(buf.hasAltScreenAllocated)
        buf.useAlternateScreen(enable = true)
        assertTrue(buf.hasAltScreenAllocated)
        assertTrue(buf.isAltScreen)
    }

    @Test
    fun wideCharResizeInsertDeleteAndSetWideResetAttrs() {
        val resizeBuf = TerminalBuffer(initialCols = 4, initialRows = 1)
        resizeBuf.setWideCell(0, 2, '漢'.code, 5, 0, TerminalBuffer.ATTR_UNDERLINE or TerminalBuffer.ATTR_REVERSE)
        resizeBuf.resize(newCols = 3, newRows = 1)
        assertEquals(' '.code, resizeBuf.active.chars[2])
        assertEquals(0, resizeBuf.active.fg[2])
        assertEquals(0.toByte(), resizeBuf.active.attrs[2])

        val setWideBuf = TerminalBuffer(initialCols = 5, initialRows = 1)
        setWideBuf.setWideCell(0, 2, '字'.code, 3, 0, TerminalBuffer.ATTR_REVERSE)
        setWideBuf.setWideCell(0, 1, '漢'.code, 2, 0, TerminalBuffer.ATTR_BOLD)
        assertEquals(' '.code, setWideBuf.active.chars[3])
        assertEquals(0, setWideBuf.active.fg[3])
        assertEquals(0.toByte(), setWideBuf.active.attrs[3])

        val insertBuf = TerminalBuffer(initialCols = 4, initialRows = 1)
        insertBuf.setWideCell(0, 2, '漢'.code, 5, 0, TerminalBuffer.ATTR_UNDERLINE)
        insertBuf.insertChars(0, 0, 1)
        assertEquals(' '.code, insertBuf.active.chars[3])
        assertEquals(0, insertBuf.active.fg[3])
        assertEquals(0.toByte(), insertBuf.active.attrs[3])

        val deleteBuf = TerminalBuffer(initialCols = 4, initialRows = 1)
        deleteBuf.setWideCell(0, 1, '漢'.code, 5, 0, TerminalBuffer.ATTR_UNDERLINE)
        deleteBuf.deleteChars(0, 0, 2)
        assertEquals(' '.code, deleteBuf.active.chars[0])
        assertEquals(0, deleteBuf.active.fg[0])
        assertEquals(0.toByte(), deleteBuf.active.attrs[0])
    }

    @Test
    fun logicalLineFullWidthDetection() {
        val buf = TerminalBuffer(initialCols = 5, initialRows = 2)
        buf.setCell(0, 0, 'a'.code, 0, 0, 0)
        assertFalse(buf.isLogicalLineFullWidth(0))
        buf.setCell(0, 4, 'z'.code, 0, 0, 0)
        assertTrue(buf.isLogicalLineFullWidth(0))
    }
}
