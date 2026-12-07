package com.andrewchqng.htop.pty

import android.content.Context
import com.andrewchqng.htop.R
import com.andrewchqng.htop.ui.UiTheme
import java.io.File

internal object BackendFlavorCommon {

    fun rootOption(context: Context): Pair<ExecutionBackend, String> =
        ExecutionBackend.ROOT to context.getString(R.string.backend_root_option)

    fun userOption(context: Context): Pair<ExecutionBackend, String> =
        ExecutionBackend.NON_ROOT to context.getString(R.string.backend_user_option)

    @Suppress("REDUNDANT_ELSE_IN_WHEN")
    fun commonDisplayName(context: Context, backend: ExecutionBackend): String? = when (backend) {
        ExecutionBackend.ROOT -> context.getString(R.string.backend_root_name)
        ExecutionBackend.NON_ROOT -> context.getString(R.string.backend_user_name)
        else -> null
    }

    @Suppress("REDUNDANT_ELSE_IN_WHEN")
    fun commonBadgeColors(backend: ExecutionBackend): Triple<Int, Int, Int>? = when (backend) {
        ExecutionBackend.ROOT -> Triple(UiTheme.SURFACE, UiTheme.BORDER, UiTheme.TEXT_PRIMARY)
        ExecutionBackend.NON_ROOT -> Triple(UiTheme.AMBER_FILL, UiTheme.AMBER_STROKE, UiTheme.AMBER_TEXT)
        else -> null
    }

    fun parseCommonBackendExtra(raw: String?): ExecutionBackend? = when (raw?.lowercase()) {
        "root" -> ExecutionBackend.ROOT
        "non_root", "non-root", "user" -> ExecutionBackend.NON_ROOT
        else -> null
    }

    fun appConfigPaths(filesDir: File): Pair<String, String> =
        File(filesDir, "config").apply { mkdirs() }.absolutePath to filesDir.absolutePath
}
