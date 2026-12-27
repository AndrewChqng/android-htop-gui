package com.andrewchqng.htop.pty

import android.annotation.SuppressLint

enum class MonitorMode(val label: String, val badge: String) {
    HTOP("htop", "HTOP"),
    BUNDLED_HTOP("htop (bundled)", "BND"),
    TOP("top", "TOP"),
}

object HtopCommandBuilder {

    internal const val EXTENDED_PATH =
        "/product/bin:/debug_ramdisk:/system_ext/bin:/system/bin:/system/xbin:/sbin:/su/bin:/vendor/bin"

    fun shellQuoteSingle(arg: String): String {
        val sb = StringBuilder(arg.length + 8)
        sb.append('\'')
        for (ch in arg) {
            if (ch == '\'') {
                sb.append("'\\''")
            } else {
                sb.append(ch)
            }
        }
        sb.append('\'')
        return sb.toString()
    }

    private fun StringBuilder.appendQuotedArgs(args: List<String>) {
        for (arg in args) {
            append(' ').append(shellQuoteSingle(arg))
        }
    }

    private fun StringBuilder.appendTopLookupAndExec(notFoundMsg: String, args: List<String>) {
        append("TOP=\$(command -v top 2>/dev/null); ")
        append("if [ -z \"\$TOP\" ]; then ")
        append("for p in /system/bin/top /system/xbin/top /vendor/bin/top /data/data/com.termux/files/usr/bin/top; do ")
        append("if [ -x \"\$p\" ]; then TOP=\"\$p\"; break; fi; ")
        append("done; ")
        append("fi; ")
        append("if [ -z \"\$TOP\" ]; then echo ").append(shellQuoteSingle(notFoundMsg)).append(" >&2; exit 127; fi; ")
        append("exec \"\$TOP\" -d 1")
        appendQuotedArgs(args)
    }

    private fun StringBuilder.appendPortableUid() {
        append("TMP_UID=\$(id -u 2>/dev/null || id 2>/dev/null); ")
        append("TMP_UID=\${TMP_UID#uid=}; TMP_UID=\${TMP_UID%%[^0-9]*}; TMP_UID=\${TMP_UID:-0}; ")
    }

    private fun StringBuilder.appendConfigAndHomeExports(configDir: String, homeDir: String) {
        if (configDir.startsWith("/data/local/tmp/") || homeDir.startsWith("/data/local/tmp/")) {
            val baseDir = configDir.substringBeforeLast('/').takeIf { it.startsWith("/data/local/tmp/") }
                ?: "/data/local/tmp/.android-htop-shizuku"
            val cfgLeaf = configDir.substringAfterLast('/').ifEmpty { "config" }
            val homeLeaf = homeDir.substringAfterLast('/').ifEmpty { "home" }
            appendPortableUid()
            append("CFG_BASE=").append(shellQuoteSingle(baseDir)).append("-\"\$TMP_UID\"; ")
            append("mkdir -p \"\$CFG_BASE\" 2>/dev/null && chmod 700 \"\$CFG_BASE\" 2>/dev/null || true; ")
            append("if [ ! -L \"\$CFG_BASE\" ] && [ -d \"\$CFG_BASE\" ] && [ -O \"\$CFG_BASE\" ] && [ -w \"\$CFG_BASE\" ]; then ")
            append("SAFE_CFG=\"\$CFG_BASE/").append(cfgLeaf).append("\"; ")
            append("SAFE_HOME=\"\$CFG_BASE/").append(homeLeaf).append("\"; ")
            append("mkdir -p \"\$SAFE_CFG\" \"\$SAFE_CFG/htop\" \"\$SAFE_HOME\" 2>/dev/null && ")
            append("chmod 700 \"\$SAFE_CFG\" \"\$SAFE_CFG/htop\" \"\$SAFE_HOME\" 2>/dev/null || true; ")
            append("if [ ! -L \"\$SAFE_CFG\" ] && [ -d \"\$SAFE_CFG\" ] && [ -O \"\$SAFE_CFG\" ]; then ")
            append("export XDG_CONFIG_HOME=\"\$SAFE_CFG\"; fi; ")
            append("if [ ! -L \"\$SAFE_HOME\" ] && [ -d \"\$SAFE_HOME\" ] && [ -O \"\$SAFE_HOME\" ]; then ")
            append("export HOME=\"\$SAFE_HOME\"; fi; ")
            append("fi; ")
        } else {
            val quotedConfig = shellQuoteSingle(configDir)
            val quotedHome = shellQuoteSingle(homeDir)
            append("mkdir -p ").append(quotedConfig).append(" ").append(shellQuoteSingle("$configDir/htop")).append(" 2>/dev/null || true; ")
            append("export XDG_CONFIG_HOME=").append(quotedConfig).append("; ")
            append("export HOME=").append(quotedHome).append("; ")
        }
    }

    @SuppressLint("SdCardPath")
    fun buildCommand(
        configDir: String,
        homeDir: String,
        asRoot: Boolean,
        extraArgs: List<String> = emptyList(),
        mode: MonitorMode = MonitorMode.HTOP,
        bundledHtopPath: String? = null,
    ): String {
        val inner = StringBuilder().apply {
            append("export TERM=xterm-256color; ")
            append("export COLORTERM=truecolor; ")
            append("export LANG=C.UTF-8; ")
            append("export LC_ALL=C.UTF-8; ")
            append("for d in /system_ext/etc/terminfo /system/etc/terminfo /etc/terminfo /data/data/com.termux/files/usr/share/terminfo; do ")
            append("if [ -d \"\$d\" ]; then export TERMINFO=\"\$d\"; break; fi; ")
            append("done; ")
            appendConfigAndHomeExports(configDir, homeDir)

            when (mode) {
                MonitorMode.HTOP -> {
                    if (asRoot) {
                        append("HTOP=''; ")
                        append("for p in /system_ext/bin/htop /system/bin/htop /system/xbin/htop; do ")
                        append("if [ -x \"\$p\" ]; then HTOP=\"\$p\"; break; fi; ")
                        append("done; ")
                    } else {
                        append("HTOP=\$(command -v htop 2>/dev/null); ")
                        append("if [ -z \"\$HTOP\" ]; then ")
                        append("for p in /system_ext/bin/htop /system/bin/htop /system/xbin/htop /data/local/tmp/htop /data/data/com.termux/files/usr/bin/htop; do ")
                        append("if [ -x \"\$p\" ]; then ")
                        append("case \"\$p\" in /data/local/tmp/*) [ -O \"\$p\" ] || continue;; esac; ")
                        append("HTOP=\"\$p\"; break; ")
                        append("fi; ")
                        append("done; ")
                        append("fi; ")
                    }
                    append("if [ -n \"\$HTOP\" ]; then ")
                    if (!asRoot) {
                        append("case \"\$HTOP\" in /data/data/com.termux/*) ")
                        append("export LD_LIBRARY_PATH=\"/data/data/com.termux/files/usr/lib\${LD_LIBRARY_PATH:+:\$LD_LIBRARY_PATH}\"; ")
                        append("if [ -d /data/data/com.termux/files/usr/share/terminfo ]; then ")
                        append("export TERMINFO=/data/data/com.termux/files/usr/share/terminfo; ")
                        append("fi;; ")
                        append("esac; ")
                    }
                    append("exec \"\$HTOP\"")
                    appendQuotedArgs(extraArgs)
                    append("; fi; ")
                    append("echo 'Error: system htop binary not found on device.' >&2; exit 127")
                }
                MonitorMode.BUNDLED_HTOP -> {
                    if (bundledHtopPath.isNullOrBlank()) {
                        append("echo 'Error: bundled htop binary is unavailable for this device ABI.' >&2; exit 127")
                    } else {
                        append("BUNDLED=").append(shellQuoteSingle(bundledHtopPath)).append("; ")
                        append("if [ -r \"\$BUNDLED\" ]; then ")
                        append("if [ -x \"\$BUNDLED\" ] && \"\$BUNDLED\" --version >/dev/null 2>&1; then ")
                        append("exec \"\$BUNDLED\"")
                        appendQuotedArgs(extraArgs)
                        append("; elif [ -w /data/local/tmp ]; then ")
                        appendPortableUid()
                        append("TMP_DIR=\"/data/local/tmp/.android-htop-\$TMP_UID\"; ")
                        append("mkdir -p \"\$TMP_DIR\" 2>/dev/null && chmod 700 \"\$TMP_DIR\" 2>/dev/null || true; ")
                        append("if [ ! -L \"\$TMP_DIR\" ] && [ -d \"\$TMP_DIR\" ] && [ -O \"\$TMP_DIR\" ] && [ -w \"\$TMP_DIR\" ]; then ")
                        append("TMP_HTOP=\"\$TMP_DIR/htop-bundled\"; ")
                        append("[ ! -L \"\$TMP_HTOP\" ] || rm -f \"\$TMP_HTOP\"; ")
                        append("NEED_COPY=1; ")
                        append("if [ -f \"\$TMP_HTOP\" ] && [ ! -L \"\$TMP_HTOP\" ]; then ")
                        append("if command -v cmp >/dev/null 2>&1; then ")
                        append("cmp \"\$BUNDLED\" \"\$TMP_HTOP\" >/dev/null 2>&1 && NEED_COPY=0; ")
                        append("else ")
                        append("B_SZ=\$(wc -c < \"\$BUNDLED\" 2>/dev/null); T_SZ=\$(wc -c < \"\$TMP_HTOP\" 2>/dev/null); ")
                        append("set -- \$B_SZ; B_SZ=\"\$1\"; set -- \$T_SZ; T_SZ=\"\$1\"; ")
                        append("[ -n \"\$B_SZ\" ] && [ \"\$B_SZ\" = \"\$T_SZ\" ] && NEED_COPY=0; ")
                        append("fi; fi; ")
                        append("if [ \"\$NEED_COPY\" -eq 1 ]; then ")
                        append("({ cp \"\$BUNDLED\" \"\$TMP_HTOP.new.\$\$\" 2>/dev/null || cat \"\$BUNDLED\" > \"\$TMP_HTOP.new.\$\$\"; } && chmod 700 \"\$TMP_HTOP.new.\$\$\" && mv -f \"\$TMP_HTOP.new.\$\$\" \"\$TMP_HTOP\") || rm -f \"\$TMP_HTOP.new.\$\$\"; ")
                        append("fi; ")
                        append("if [ ! -L \"\$TMP_HTOP\" ] && [ -x \"\$TMP_HTOP\" ]; then exec \"\$TMP_HTOP\"")
                        appendQuotedArgs(extraArgs)
                        append("; fi; fi; ")
                        append("fi; fi; ")
                        append("echo 'Error: failed to execute bundled htop binary.' >&2; exit 127")
                    }
                }
                MonitorMode.TOP -> {
                    appendTopLookupAndExec("Error: top binary not found on device.", extraArgs)
                }
            }
        }.toString()

        if (!asRoot) {
            return inner
        }

        val quotedInner = shellQuoteSingle(inner)
        return buildString {
            append("export PATH=\"").append(EXTENDED_PATH).append(":\${PATH}\"; ")
            append("CMD=").append(quotedInner).append("; ")
            append("case \"\$(id -u 2>/dev/null || id 2>/dev/null)\" in 0|uid=0\\(*) eval \"\$CMD\";; *) ")
            append("SU=\$(command -v su 2>/dev/null); ")
            append("if [ -z \"\$SU\" ]; then ")
            append("for p in /product/bin/su /debug_ramdisk/su /system/bin/su /system/xbin/su /sbin/su /su/bin/su; do ")
            append("if [ -x \"\$p\" ]; then SU=\"\$p\"; break; fi; ")
            append("done; ")
            append("fi; ")
            append("if [ -z \"\$SU\" ]; then echo \"Error: su binary not found on device.\" >&2; exit 126; fi; ")
            append("case \"\$(\"\$SU\" --help 2>&1)\" in ")
            append("*--interactive*) stty raw -echo 2>/dev/null || true; exec \"\$SU\" -i -c \"\$CMD\";; ")
            append("*) exec \"\$SU\" -c \"\$CMD\";; ")
            append("esac;; ")
            append("esac")
        }
    }

    fun buildEnvironment(homeDir: String, configDir: String): Array<String> {
        val env = LinkedHashMap<String, String>(System.getenv())
        val currentPath = env["PATH"].orEmpty()
        env["PATH"] = if (currentPath.isEmpty()) EXTENDED_PATH else "$EXTENDED_PATH:$currentPath"
        env["TERM"] = "xterm-256color"
        env["COLORTERM"] = "truecolor"
        env["LANG"] = "C.UTF-8"
        env["LC_ALL"] = "C.UTF-8"
        env["HOME"] = homeDir
        env["XDG_CONFIG_HOME"] = configDir
        if (env["TERMINFO"].isNullOrEmpty()) {
            env["TERMINFO"] = "/system_ext/etc/terminfo"
        }
        return env.entries.map { (k, v) -> "$k=$v" }.toTypedArray()
    }
}
