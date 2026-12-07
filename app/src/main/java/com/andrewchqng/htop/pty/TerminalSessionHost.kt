package com.andrewchqng.htop.pty

import java.io.File

interface TerminalSessionHost {
    fun onSessionReset()

    fun configPaths(filesDir: File, backend: ExecutionBackend): Pair<String, String>

    fun createSession(
        backend: ExecutionBackend,
        modeLabel: String,
        command: String,
        envp: Array<String>,
        onOutput: (ByteArray, Int) -> Unit,
        onExit: (Int) -> Unit,
    ): TerminalSession?
}
