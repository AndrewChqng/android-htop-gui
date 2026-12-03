package com.andrewchqng.htop.pty

object BackendSelector {

    fun selectInitialBackend(
        preferred: ExecutionBackend?,
        saved: ExecutionBackend? = null,
    ): ExecutionBackend = preferred ?: saved ?: ExecutionBackend.ROOT

    fun nextBackend(current: ExecutionBackend): ExecutionBackend {
        val values = ExecutionBackend.entries
        return values[(values.indexOf(current) + 1) % values.size]
    }
}
