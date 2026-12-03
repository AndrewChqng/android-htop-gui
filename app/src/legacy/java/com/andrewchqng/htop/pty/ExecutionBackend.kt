package com.andrewchqng.htop.pty

enum class ExecutionBackend(val label: String, val badge: String) {
    ROOT("root", "ROOT"),
    NON_ROOT("non-root", "USER"),
}
