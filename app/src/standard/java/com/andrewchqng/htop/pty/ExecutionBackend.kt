package com.andrewchqng.htop.pty

enum class ExecutionBackend(val label: String, val badge: String) {
    ROOT("root", "ROOT"),
    SHIZUKU("shizuku", "SHZ"),
    NON_ROOT("non-root", "USER"),
}
