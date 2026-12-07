package com.andrewchqng.htop.pty

object SessionExitGuidance {
    enum class Kind {
        SYSTEM_HTOP_MISSING,
        BUNDLED_HTOP_FAILED,
        TOP_MISSING,
        ROOT_LAUNCH_FAILED,
    }

    fun classify(mode: MonitorMode, backend: ExecutionBackend, exitCode: Int): Kind? = when {
        exitCode == 127 -> when (mode) {
            MonitorMode.HTOP -> Kind.SYSTEM_HTOP_MISSING
            MonitorMode.BUNDLED_HTOP -> Kind.BUNDLED_HTOP_FAILED
            MonitorMode.TOP -> Kind.TOP_MISSING
        }
        exitCode == 126 && backend == ExecutionBackend.ROOT -> Kind.ROOT_LAUNCH_FAILED
        else -> null
    }
}
