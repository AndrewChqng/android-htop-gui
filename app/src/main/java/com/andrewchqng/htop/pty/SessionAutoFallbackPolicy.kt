package com.andrewchqng.htop.pty

object SessionAutoFallbackPolicy {
    data class Decision(
        val nextBackend: ExecutionBackend,
        val nextMode: MonitorMode,
        val consumedRootFallback: Boolean,
        val consumedModeFallback: Boolean,
    )

    fun decide(
        mode: MonitorMode,
        backend: ExecutionBackend,
        exitCode: Int,
        autoFallbackRootRemaining: Boolean,
        autoFallbackModeRemaining: Boolean,
        bundledAvailable: Boolean,
    ): Decision? {
        val kind = SessionExitGuidance.classify(mode, backend, exitCode)
        if (autoFallbackRootRemaining &&
            backend == ExecutionBackend.ROOT &&
            kind == SessionExitGuidance.Kind.ROOT_LAUNCH_FAILED
        ) {
            val switchToBundled = autoFallbackModeRemaining &&
                mode == MonitorMode.HTOP &&
                bundledAvailable
            return Decision(
                nextBackend = ExecutionBackend.NON_ROOT,
                nextMode = if (switchToBundled) MonitorMode.BUNDLED_HTOP else mode,
                consumedRootFallback = true,
                consumedModeFallback = switchToBundled,
            )
        }
        if (autoFallbackModeRemaining &&
            mode == MonitorMode.HTOP &&
            kind == SessionExitGuidance.Kind.SYSTEM_HTOP_MISSING &&
            bundledAvailable
        ) {
            return Decision(
                nextBackend = backend,
                nextMode = MonitorMode.BUNDLED_HTOP,
                consumedRootFallback = false,
                consumedModeFallback = true,
            )
        }
        return null
    }
}
