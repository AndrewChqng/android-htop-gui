package com.andrewchqng.htop.pty

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TerminalSessionControllerTest {

    @Test
    fun restartClosesPriorSessionAndIgnoresItsLateExit() {
        val host = FakeSessionHost()
        val exits = mutableListOf<Int>()
        var redraws = 0
        val controller = controller(host, exits) { redraws++ }

        assertEquals(
            TerminalSessionController.StartResult.STARTED,
            controller.start(ExecutionBackend.ROOT, MonitorMode.HTOP, 3, 10, 100, 60),
        )
        val oldSession = host.sessions.single()
        assertTrue(controller.isRunning())

        oldSession.emitOutput("hello")
        assertEquals("hello", controller.emulator?.buffer?.rowText(0))
        assertEquals(1, redraws)
        controller.write(byteArrayOf(1, 2))
        controller.resize(5, 15, 150, 90)
        controller.setPaused(true)
        assertEquals(listOf(listOf<Byte>(1, 2)), oldSession.writes)
        assertEquals(listOf(5, 15, 150, 90), oldSession.resize)
        assertEquals(listOf(true), oldSession.pauseChanges)

        assertEquals(
            TerminalSessionController.StartResult.STARTED,
            controller.start(ExecutionBackend.NON_ROOT, MonitorMode.TOP, 4, 12, 120, 80),
        )
        assertTrue(oldSession.closed)
        val newSession = host.sessions.last()
        newSession.emitExit(0)
        assertEquals(listOf(0), exits)
        oldSession.emitExit(127)
        assertEquals(listOf(0), exits)
        oldSession.emitOutput("\u001B[6nlate")
        assertTrue(newSession.writes.isEmpty())
        assertEquals(1, redraws)
        assertFalse(controller.isRunning())
        assertTrue(host.resetCount >= 2)
    }

    @Test
    fun failedPtyStartClosesSessionAndControllerCanBeClosed() {
        val host = FakeSessionHost(startSucceeds = false)
        val controller = controller(host, mutableListOf()) {}

        assertEquals(
            TerminalSessionController.StartResult.PTY_FAILED,
            controller.start(ExecutionBackend.ROOT, MonitorMode.HTOP, 2, 8, 80, 40),
        )
        assertTrue(host.sessions.single().closed)
        assertFalse(controller.isRunning())

        controller.close()
        assertEquals(null, controller.emulator)
    }

    @Test
    fun unavailableHostDoesNotCreateOrMarkSessionRunning() {
        val host = FakeSessionHost(createAvailable = false)
        val controller = controller(host, mutableListOf()) {}

        assertEquals(
            TerminalSessionController.StartResult.HOST_UNAVAILABLE,
            controller.start(ExecutionBackend.ROOT, MonitorMode.HTOP, 2, 8, 80, 40),
        )
        assertTrue(host.sessions.isEmpty())
        assertFalse(controller.isRunning())
    }

    private fun controller(
        host: FakeSessionHost,
        exits: MutableList<Int>,
        onRedraw: () -> Unit,
    ) = TerminalSessionController(
        sessionHost = host,
        filesDir = File("."),
        bundledHtopPath = { null },
        onEmulatorChanged = {},
        onScreenUpdated = onRedraw,
        onExit = { _, _, _, code -> exits += code },
    )

    private class FakeSessionHost(
        private val startSucceeds: Boolean = true,
        private val createAvailable: Boolean = true,
    ) : TerminalSessionHost {
        val sessions = mutableListOf<FakeSession>()
        var resetCount = 0
            private set

        override fun onSessionReset() {
            resetCount++
        }

        override fun configPaths(filesDir: File, backend: ExecutionBackend): Pair<String, String> =
            "/tmp/config" to "/tmp/home"

        override fun createSession(
            backend: ExecutionBackend,
            modeLabel: String,
            command: String,
            envp: Array<String>,
            onOutput: (ByteArray, Int) -> Unit,
            onExit: (Int) -> Unit,
        ): TerminalSession? {
            if (!createAvailable) {
                return null
            }
            return FakeSession(startSucceeds, onOutput, onExit).also { sessions.add(it) }
        }
    }

    private class FakeSession(
        private val startSucceeds: Boolean,
        private val onOutput: (ByteArray, Int) -> Unit,
        private val onExit: (Int) -> Unit,
    ) : TerminalSession {
        var closed = false
            private set
        private var running = false
        val writes = mutableListOf<List<Byte>>()
        var resize: List<Int> = emptyList()
            private set
        val pauseChanges = mutableListOf<Boolean>()

        override fun start(rows: Int, cols: Int, xpixel: Int, ypixel: Int): Boolean {
            running = startSucceeds
            return startSucceeds
        }

        override fun write(bytes: ByteArray) {
            writes += bytes.toList()
        }

        override fun resize(rows: Int, cols: Int, xpixel: Int, ypixel: Int) {
            resize = listOf(rows, cols, xpixel, ypixel)
        }

        override fun setPaused(paused: Boolean) {
            pauseChanges += paused
        }

        override fun isRunning(): Boolean = running && !closed

        override fun close() {
            closed = true
            running = false
        }

        fun emitOutput(text: String) {
            val bytes = text.toByteArray()
            onOutput(bytes, bytes.size)
        }

        fun emitExit(code: Int) {
            running = false
            onExit(code)
        }
    }
}
