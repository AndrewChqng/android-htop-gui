package com.andrewchqng.htop.pty

object BackendSelector {

    fun selectInitialBackend(
        preferred: ExecutionBackend?,
        saved: ExecutionBackend? = null,
    ): ExecutionBackend = preferred ?: saved ?: ExecutionBackend.ROOT
}
