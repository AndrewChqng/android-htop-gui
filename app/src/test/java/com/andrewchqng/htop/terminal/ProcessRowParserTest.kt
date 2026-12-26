package com.andrewchqng.htop.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProcessRowParserTest {

    @Test
    fun extractsPidFromDefaultFirstColumn() {
        val rows = listOf(
            "  0[|||   10.0%] Tasks: 120",
            "  Main  I/O",
            "  PID USER      PRI  NI  VIRT   RES S CPU% MEM%  TIME+ Command",
            "10392 root       10 -10 2091M 17720 R 12.3  0.1 0:01.2 /system/bin/htop",
            "  258 root       20   0 2283M   896 S  0.0  0.0 0:17.5 /system/bin/init",
        )
        assertEquals(10392, ProcessRowParser.extractPid(rows, 3))
        assertEquals(258, ProcessRowParser.extractPid(rows, 4))
        assertNull(ProcessRowParser.extractPid(rows, 2))
        assertNull(ProcessRowParser.extractPid(rows, 0))
    }

    @Test
    fun extractsPidWhenColumnIsReordered() {
        val rows = listOf(
            "USER       PID  PRI Command",
            "root     12345   20 /system/bin/surfaceflinger",
            "system     420   10 /system/bin/servicemanager",
        )
        assertEquals(12345, ProcessRowParser.extractPid(rows, 1))
        assertEquals(420, ProcessRowParser.extractPid(rows, 2))
    }

    @Test
    fun returnsNullWhenPidColumnHiddenOrInvalid() {
        val rows = listOf(
            "USER      PRI  NI  VIRT   RES S CPU% MEM%  TIME+ Command",
            "root       10 -10 2091M 17720 R 12.3  0.1 0:01.2 /system/bin/htop",
        )
        assertNull(ProcessRowParser.extractPid(rows, 1))

        val badRows = listOf(
            "  PID USER      Command",
            "  abc root      foo",
            "   ",
        )
        assertNull(ProcessRowParser.extractPid(badRows, 1))
        assertNull(ProcessRowParser.extractPid(badRows, 2))
        assertNull(ProcessRowParser.extractPid(badRows, 99))
    }

    @Test
    fun lazyRowProviderOnlyReadsTargetAndHeaderRows() {
        val rows = listOf(
            "header0",
            "header1",
            "  PID USER Command",
            "  123 root init",
            "  456 root tail",
        )
        val accessed = mutableListOf<Int>()
        val pid = ProcessRowParser.extractPid(rows.size, { idx ->
            accessed += idx
            rows[idx]
        }, 3)
        assertEquals(123, pid)
        assertEquals(listOf(3, 2), accessed)
    }
}
