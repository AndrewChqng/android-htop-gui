package com.andrewchqng.htop.pty

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class HtopCommandBuilderTest {

    @Test
    fun testShellQuoteSingle() {
        assertEquals("'simple'", HtopCommandBuilder.shellQuoteSingle("simple"))
        assertEquals("'a'\\''b'", HtopCommandBuilder.shellQuoteSingle("a'b"))
        assertEquals("'path with spaces'", HtopCommandBuilder.shellQuoteSingle("path with spaces"))
    }

    @Test
    fun testBuildCommandRootUsesMagiskInteractivePty() {
        val cmd = HtopCommandBuilder.buildCommand(
            configDir = "/data/user/0/com.andrewchqng.htop/files/config",
            homeDir = "/data/user/0/com.andrewchqng.htop/files",
            asRoot = true,
            extraArgs = listOf("-d", "10"),
        )
        assertTrue(cmd.contains("TERM=xterm-256color"))
        assertTrue(cmd.contains("TERMINFO="))
        assertTrue(cmd.contains("XDG_CONFIG_HOME="))
        assertTrue(cmd.contains("/files/config/htop"))
        assertTrue(cmd.contains("stty raw -echo"))
        assertTrue(cmd.contains("exec \"\$SU\" -i -c \"\$CMD\""))
        assertTrue(cmd.contains("exec \"\$SU\" -c \"\$CMD\""))
        assertTrue(cmd.contains("'-d'"))
        assertTrue(cmd.contains("'10'"))
    }

    @Test
    fun testBuildCommandNonRootSkipsSuAndHasNoTopAutoFallback() {
        val cmd = HtopCommandBuilder.buildCommand(
            configDir = "/data/data/pkg/files/config",
            homeDir = "/data/data/pkg/files",
            asRoot = false,
        )
        assertTrue(cmd.contains("exec \"\$HTOP\""))
        assertTrue(cmd.contains("exit 127"))
        assertTrue(cmd.contains("Error: system htop binary not found on device."))
        assertFalse(cmd.contains("exec \"\$TOP\""))
        assertFalse(cmd.contains("su -i -c"))
    }

    @Test
    fun testBuildCommandTopModeSkipsHtopAndRunsTop() {
        val rootTop = HtopCommandBuilder.buildCommand(
            configDir = "/data/data/pkg/files/config",
            homeDir = "/data/data/pkg/files",
            asRoot = true,
            extraArgs = listOf("-H"),
            mode = MonitorMode.TOP,
        )
        assertFalse(rootTop.contains("/system_ext/bin/htop"))
        assertTrue(rootTop.contains("exec \"\$TOP\" -d 1"))
        assertTrue(rootTop.contains("-H"))
        assertTrue(rootTop.contains("exec \"\$SU\" -i -c \"\$CMD\""))

        val nonRootTop = HtopCommandBuilder.buildCommand(
            configDir = "/data/data/pkg/files/config",
            homeDir = "/data/data/pkg/files",
            asRoot = false,
            extraArgs = listOf("-H"),
            mode = MonitorMode.TOP,
        )
        assertFalse(nonRootTop.contains("/system_ext/bin/htop"))
        assertTrue(nonRootTop.contains("exec \"\$TOP\" -d 1 '-H'"))
        assertFalse(nonRootTop.contains("su -i -c"))
    }

    @Test
    fun testBuildCommandHtopModeDoesNotAutoFallbackToBundledOrTop() {
        val cmd = HtopCommandBuilder.buildCommand(
            configDir = "/data/data/pkg/files/config",
            homeDir = "/data/data/pkg/files",
            asRoot = false,
            mode = MonitorMode.HTOP,
            bundledHtopPath = "/data/app/pkg/lib/arm64/libhtop_bundled.so",
        )
        assertFalse(cmd.contains("libhtop_bundled.so"))
        assertFalse(cmd.contains("exec \"\$TOP\""))
        assertTrue(cmd.contains("exec \"\$HTOP\""))
        assertTrue(cmd.contains("exit 127"))
    }

    @Test
    fun testBuildCommandBundledHtopModeRunsBundledWithTmpFallback() {
        val bundledPath = "/data/app/com.andrewchqng.htop/lib/arm64/libhtop_bundled.so"
        val nonRoot = HtopCommandBuilder.buildCommand(
            configDir = "/data/data/pkg/files/config",
            homeDir = "/data/data/pkg/files",
            asRoot = false,
            extraArgs = listOf("-d", "5"),
            mode = MonitorMode.BUNDLED_HTOP,
            bundledHtopPath = bundledPath,
        )
        assertFalse(nonRoot.contains("/system_ext/bin/htop"))
        assertTrue(nonRoot.contains("BUNDLED='$bundledPath'"))
        assertTrue(nonRoot.contains("/data/local/tmp/.android-htop-\$TMP_UID"))
        assertTrue(nonRoot.contains("htop-bundled"))
        assertTrue(nonRoot.contains("exec \"\$BUNDLED\" '-d' '5'"))
        assertTrue(nonRoot.contains("exec \"\$TMP_HTOP\" '-d' '5'"))
        assertFalse(nonRoot.contains("su -i -c"))

        val root = HtopCommandBuilder.buildCommand(
            configDir = "/data/data/pkg/files/config",
            homeDir = "/data/data/pkg/files",
            asRoot = true,
            mode = MonitorMode.BUNDLED_HTOP,
            bundledHtopPath = bundledPath,
        )
        assertTrue(root.contains("libhtop_bundled.so"))
        assertTrue(root.contains("exec \"\$SU\" -i -c \"\$CMD\""))
    }

    @Test
    fun testBuildCommandBundledHtopModeMissingPathExits127() {
        val cmdNull = HtopCommandBuilder.buildCommand(
            configDir = "/data/data/pkg/files/config",
            homeDir = "/data/data/pkg/files",
            asRoot = false,
            mode = MonitorMode.BUNDLED_HTOP,
            bundledHtopPath = null,
        )
        assertTrue(cmdNull.contains("exit 127"))
        assertFalse(cmdNull.contains("exec \"\$BUNDLED\""))

        val cmdBlank = HtopCommandBuilder.buildCommand(
            configDir = "/data/data/pkg/files/config",
            homeDir = "/data/data/pkg/files",
            asRoot = false,
            mode = MonitorMode.BUNDLED_HTOP,
            bundledHtopPath = "  ",
        )
        assertTrue(cmdBlank.contains("exit 127"))
    }

    @Test
    fun testBuildCommandAndroid5ToolboxAndSuperSuCompat() {
        val bundled = HtopCommandBuilder.buildCommand(
            configDir = "/data/data/pkg/files/config",
            homeDir = "/data/data/pkg/files",
            asRoot = true,
            mode = MonitorMode.BUNDLED_HTOP,
            bundledHtopPath = "/data/app/pkg/lib/arm/libhtop_bundled.so",
        )
        assertTrue(bundled.contains("command -v cmp >/dev/null 2>&1"))
        assertTrue(bundled.contains("cmp \"\$BUNDLED\" \"\$TMP_HTOP\" >/dev/null 2>&1"))
        assertFalse(bundled.contains("cmp -s"))
        assertTrue(bundled.contains("wc -c < \"\$BUNDLED\""))
        assertTrue(bundled.contains("cat \"\$BUNDLED\" > \"\$TMP_HTOP.new.\$\$\""))
        assertTrue(bundled.contains("[ -O \"\$TMP_DIR\" ]"))
        assertTrue(bundled.contains("id -u 2>/dev/null || id 2>/dev/null"))
        assertTrue(bundled.contains("0|uid=0\\(*"))
        assertTrue(bundled.contains("*--interactive*)"))
        assertFalse(bundled.contains("grep -q"))
    }

    @Test
    fun testAllGeneratedCommandsPassPosixShellSyntaxCheck() {
        val trickyConfig = "/tmp/dir with 'quotes'/cfg"
        val trickyHome = "/tmp/home with spaces"
        val bundled = "/tmp/lib/arm64/lib'htop'.so"
        for (mode in MonitorMode.entries) {
            for (asRoot in listOf(false, true)) {
                val cmd = HtopCommandBuilder.buildCommand(
                    configDir = trickyConfig,
                    homeDir = trickyHome,
                    asRoot = asRoot,
                    extraArgs = listOf("-d", "10", "arg'with quote"),
                    mode = mode,
                    bundledHtopPath = bundled,
                )
                val proc = ProcessBuilder("sh", "-n", "-c", cmd).start()
                val err = proc.errorStream.bufferedReader().readText()
                assertEquals("sh -n failed for mode=$mode asRoot=$asRoot: $err", 0, proc.waitFor())
            }
        }
    }

    @Test
    fun testNonRootBundledAndTopCommandsExecuteStubs() {
        val tempRoot = Files.createTempDirectory("htop-cmd-test").toFile()
        try {
            val configDir = File(tempRoot, "cfg")
            val homeDir = File(tempRoot, "home").apply { mkdirs() }
            val stubBin = File(tempRoot, "bin").apply { mkdirs() }
            val stubTop = File(stubBin, "top").apply {
                writeText("#!/bin/sh\necho \"STUB_TOP \$*\"\n")
                setExecutable(true)
            }
            val stubBundled = File(tempRoot, "libhtop_bundled.so").apply {
                writeText("#!/bin/sh\necho \"STUB_BUNDLED \$*\"\n")
                setExecutable(true)
            }

            val bundledCmd = HtopCommandBuilder.buildCommand(
                configDir = configDir.absolutePath,
                homeDir = homeDir.absolutePath,
                asRoot = false,
                extraArgs = listOf("-d", "5"),
                mode = MonitorMode.BUNDLED_HTOP,
                bundledHtopPath = stubBundled.absolutePath,
            )
            val bundledProc = ProcessBuilder("sh", "-c", bundledCmd).start()
            val bundledOut = bundledProc.inputStream.bufferedReader().readText().trim()
            assertEquals(0, bundledProc.waitFor())
            assertEquals("STUB_BUNDLED -d 5", bundledOut)
            assertTrue(File(configDir, "htop").isDirectory)

            val topCmd = HtopCommandBuilder.buildCommand(
                configDir = configDir.absolutePath,
                homeDir = homeDir.absolutePath,
                asRoot = false,
                extraArgs = listOf("-H"),
                mode = MonitorMode.TOP,
            )
            val topProc = ProcessBuilder("sh", "-c", topCmd).apply {
                environment()["PATH"] = "${stubBin.absolutePath}:/usr/bin:/bin"
            }.start()
            val topOut = topProc.inputStream.bufferedReader().readText().trim()
            assertEquals(0, topProc.waitFor())
            assertEquals("STUB_TOP -d 1 -H", topOut)
            assertTrue(stubTop.exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun testBuildEnvironmentSetsExpectedVars() {
        val env = HtopCommandBuilder.buildEnvironment("/tmp/home", "/tmp/cfg")
        val map = env.associate { entry ->
            val idx = entry.indexOf('=')
            entry.substring(0, idx) to entry.substring(idx + 1)
        }
        assertEquals("xterm-256color", map["TERM"])
        assertEquals("C.UTF-8", map["LANG"])
        assertEquals("/tmp/home", map["HOME"])
        assertEquals("/tmp/cfg", map["XDG_CONFIG_HOME"])
        assertTrue(map["PATH"]!!.contains("/product/bin"))
    }

    @Test
    fun testRootHtopExcludesTmpAndTermux() {
        val cmd = HtopCommandBuilder.buildCommand(
            mode = MonitorMode.HTOP,
            asRoot = true,
            configDir = "/tmp/cfg",
            homeDir = "/tmp/home",
        )
        assertFalse(cmd.contains("/data/local/tmp/htop"))
        assertFalse(cmd.contains("LD_LIBRARY_PATH"))
        assertTrue(cmd.contains("/system/bin/htop"))
    }

    @Test
    fun testShizukuTmpConfigIsPerUidAndHardened() {
        val cmd = HtopCommandBuilder.buildCommand(
            configDir = "/data/local/tmp/.android-htop-shizuku/config",
            homeDir = "/data/local/tmp/.android-htop-shizuku/home",
            asRoot = false,
            mode = MonitorMode.TOP,
        )
        assertTrue(cmd.contains("CFG_BASE='/data/local/tmp/.android-htop-shizuku'-\"\$TMP_UID\""))
        assertTrue(cmd.contains("[ ! -L \"\$CFG_BASE\" ]"))
        assertTrue(cmd.contains("[ -O \"\$CFG_BASE\" ]"))
        assertTrue(cmd.contains("chmod 700 \"\$CFG_BASE\""))
        val proc = ProcessBuilder("sh", "-n", "-c", cmd).start()
        val err = proc.errorStream.bufferedReader().readText()
        assertEquals("sh -n failed: $err", 0, proc.waitFor())
    }
}
