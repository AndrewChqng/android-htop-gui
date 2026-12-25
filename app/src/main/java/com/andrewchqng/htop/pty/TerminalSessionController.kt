package com.andrewchqng.htop.pty

import com.andrewchqng.htop.terminal.TerminalEmulator
import java.io.File

class TerminalSessionController(
    private val sessionHost: TerminalSessionHost,
    private val filesDir: File,
    private val bundledHtopPath: () -> String?,
    private val onEmulatorChanged: (TerminalEmulator) -> Unit,
    private val onScreenUpdated: () -> Unit,
    private val onExit: (generation: Int, mode: MonitorMode, backend: ExecutionBackend, code: Int) -> Unit,
) {
    enum class StartResult {
        STARTED,
        HOST_UNAVAILABLE,
        PTY_FAILED,
    }

    @Volatile
    private var activeSession: TerminalSession? = null

    @Volatile
    private var generation = 0

    @Volatile
    var emulator: TerminalEmulator? = null
        private set

    fun start(
        backend: ExecutionBackend,
        mode: MonitorMode,
        rows: Int,
        cols: Int,
        widthPx: Int,
        heightPx: Int,
    ): StartResult {
        closeCurrent()
        val currentGeneration = ++generation
        sessionHost.onSessionReset()

        var createdSession: TerminalSession? = null
        val newEmulator = TerminalEmulator(
            initialCols = cols.coerceAtLeast(1),
            initialRows = rows.coerceAtLeast(1),
            onResponse = { bytes ->
                val session = createdSession
                if (session != null && generation == currentGeneration && activeSession === session) {
                    session.write(bytes)
                }
            },
        )
        emulator = newEmulator
        onEmulatorChanged(newEmulator)

        val (configDir, homeDir) = sessionHost.configPaths(filesDir, backend)
        val command = HtopCommandBuilder.buildCommand(
            configDir = configDir,
            homeDir = homeDir,
            asRoot = backend == ExecutionBackend.ROOT,
            mode = mode,
            bundledHtopPath = bundledHtopPath(),
        )
        val envp = HtopCommandBuilder.buildEnvironment(homeDir = homeDir, configDir = configDir)

        val newSession = sessionHost.createSession(
            backend = backend,
            modeLabel = mode.label,
            command = command,
            envp = envp,
            onOutput = { bytes, length ->
                val session = createdSession
                if (session != null && generation == currentGeneration && activeSession === session) {
                    if (newEmulator.process(bytes, length)) {
                        onScreenUpdated()
                    }
                }
            },
            onExit = { code ->
                if (generation == currentGeneration && activeSession === createdSession) {
                    onExit(currentGeneration, mode, backend, code)
                }
            },
        ) ?: return StartResult.HOST_UNAVAILABLE

        createdSession = newSession
        activeSession = newSession
        if (!newSession.start(rows.coerceAtLeast(1), cols.coerceAtLeast(1), widthPx, heightPx)) {
            newSession.close()
            if (activeSession === newSession) {
                activeSession = null
            }
            return StartResult.PTY_FAILED
        }
        return StartResult.STARTED
    }

    fun isCurrent(generation: Int): Boolean = this.generation == generation

    fun write(bytes: ByteArray) {
        activeSession?.write(bytes)
    }

    fun resize(rows: Int, cols: Int, widthPx: Int, heightPx: Int) {
        activeSession?.resize(rows, cols, widthPx, heightPx)
    }

    fun setPaused(paused: Boolean) {
        activeSession?.setPaused(paused)
    }

    fun readProcessCommand(pid: Int): String? = activeSession?.readProcessCommand(pid)

    fun isRunning(): Boolean = activeSession?.isRunning() == true

    fun close() {
        closeCurrent()
        generation++
        emulator = null
    }

    private fun closeCurrent() {
        activeSession?.close()
        activeSession = null
    }
}
