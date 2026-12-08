package com.example

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.domain.ProcessTree
import com.example.domain.pty.PtyAvailability
import com.example.domain.pty.PtyCommandRunner
import com.example.domain.pty.PtyEnvironment
import com.example.domain.pty.PtyShellSession
import com.example.domain.pty.PtyStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Real pseudo-terminal behaviour on a device or emulator (E2.1). Run with
 * `adb shell am instrument -w com.shelldesk.desktop.test/androidx.test.runner.AndroidJUnitRunner`
 * (not `connectedAndroidTest`, which uninstalls the app and wipes its data).
 */
@RunWith(AndroidJUnit4::class)
class PtyInstrumentedTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val cwd = context.filesDir.absolutePath
    private val shell = "/system/bin/sh"
    private val env = PtyEnvironment.build(
        mapOf("PATH" to "/system/bin:/system/xbin", "HOME" to cwd, "USER" to "mint", "LOGNAME" to "mint"),
        "mint"
    )
    private val sessions = mutableListOf<PtyShellSession>()

    @After
    fun closeSessions() {
        sessions.forEach { runCatching { it.close() } }
    }

    private fun start(args: List<String>, columns: Int = 80, rows: Int = 24, shellPath: String = shell) =
        PtyShellSession.start(shellPath, cwd, args, env, columns, rows).also { sessions += it }

    private fun run(command: String, columns: Int = 80, rows: Int = 24) =
        runBlocking { PtyCommandRunner.run(command, shell, cwd, env, columns, rows) }

    private fun await(what: String, timeoutMs: Long = 8_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) throw AssertionError("Timed out waiting for: $what")
            Thread.sleep(40)
        }
    }

    private fun awaitScreen(session: PtyShellSession, what: String, timeoutMs: Long = 8_000, predicate: (String) -> Boolean) {
        var last = ""
        try {
            await(what, timeoutMs) { last = session.screenText(); predicate(last) }
        } catch (e: AssertionError) {
            throw AssertionError("${e.message}\n--- screen ---\n$last\n--------------", e)
        }
    }

    private fun alive(pid: Int) = File("/proc/$pid/stat").let { f ->
        f.exists() && runCatching { f.readText().substringAfterLast(')').trim().first() != 'Z' }.getOrDefault(false)
    }

    @Test
    fun nativeLibraryLoads() {
        val status = PtyAvailability().status()
        assertTrue("PTY status: $status", status == PtyStatus.Available)
    }

    @Test
    fun commandOutputAndExitCodeAreCaptured() {
        val result = run("echo hello; echo world; (exit 3)")
        assertEquals(listOf("hello", "world"), result.output)
        assertEquals(3, result.exitCode)
        assertFalse(result.timedOut)
    }

    @Test
    fun theChildHasARealControllingTerminal() {
        val result = run("tty; if [ -t 0 ] && [ -t 1 ] && [ -t 2 ]; then echo istty; fi")
        assertTrue(result.output.toString(), result.output.first().startsWith("/dev/pts/"))
        assertTrue(result.output.toString(), "istty" in result.output)
    }

    @Test
    fun environmentReachesTheChild() {
        val result = run("echo \$TERM \$COLORTERM \$USER")
        assertEquals(listOf("xterm-256color truecolor mint"), result.output)
    }

    @Test
    fun initialWindowSizeIsReported() {
        assertEquals(listOf("24 80"), run("stty size").output)
        assertEquals(listOf("30 100"), run("stty size", columns = 100, rows = 30).output)
    }

    @Test
    fun resizeIsSeenByARunningShell() {
        val s = start(emptyList())
        awaitScreen(s, "prompt") { it.contains("shelldesk@mint") }
        s.write("stty size\n")
        awaitScreen(s, "initial size") { it.contains("24 80") }
        s.resize(100, 30)
        s.write("stty size\n")
        awaitScreen(s, "resized size") { it.contains("30 100") }
        assertEquals(100, s.columns())
        assertEquals(30, s.rows())
    }

    @Test
    fun interactiveShellShowsTheShelldeskPrompt() {
        val s = start(emptyList())
        awaitScreen(s, "shelldesk prompt") { it.lines().any { line -> line.startsWith("shelldesk@mint:") && line.endsWith("$") } }
        s.write("echo typed-in-pty\n")
        awaitScreen(s, "command output") { it.lines().any { line -> line == "typed-in-pty" } }
    }

    @Test
    fun utf8RoundTrips() {
        val result = run("printf 'caf\\303\\251 \\342\\202\\254\\n'")
        assertEquals(listOf("café €"), result.output)
    }

    @Test
    fun ctrlCInterruptsTheForegroundJobAndKeepsTheShell() {
        val s = start(emptyList())
        awaitScreen(s, "prompt") { it.contains("shelldesk@mint") }
        s.write("MARK=kept\n")
        s.write("sleep 300\n")
        await("sleep started") { ProcessTree.descendants(s.pid).isNotEmpty() }
        val sleepPids = ProcessTree.descendants(s.pid)

        s.sendInterrupt()
        await("sleep killed by SIGINT") { sleepPids.none { alive(it) } }
        assertTrue("shell must survive Ctrl+C", s.isRunning)

        s.write("echo mark=\$MARK\n")
        awaitScreen(s, "shell still usable with its variables") { it.lines().any { line -> line == "mark=kept" } }
    }

    @Test
    fun closeLeavesNoOrphanProcess() {
        val s = start(emptyList())
        awaitScreen(s, "prompt") { it.contains("shelldesk@mint") }
        s.write("sleep 300 &\n")
        await("background job started") { ProcessTree.descendants(s.pid).isNotEmpty() }
        val shellPid = s.pid
        val children = ProcessTree.descendants(shellPid)

        s.close()
        await("shell gone") { !s.isRunning }
        await("background job gone") { children.none { alive(it) } }
        assertFalse(alive(shellPid))
    }

    @Test
    fun manySessionsDoNotLeakFileDescriptors() {
        run("true") // warm up lazily created descriptors
        val before = File("/proc/self/fd").list()!!.size
        repeat(15) { assertEquals(0, run("true").exitCode) }
        Thread.sleep(600)
        val after = File("/proc/self/fd").list()!!.size
        assertTrue("fd count grew from $before to $after", after <= before + 4)
    }

    @Test
    fun anExecFailureIsReportedOnTheTerminal() {
        val s = start(emptyList(), shellPath = "/nonexistent/shell")
        await("process ended") { !s.isRunning }
        assertEquals(1, s.exitStatus)
        awaitScreen(s, "exec error text") { it.contains("exec(") }
    }

    @Test
    fun aToyboxFullScreenEditorRunsUnderThePty() {
        val s = start(emptyList(), shellPath = "/system/bin/vi")
        await("vi drew something") { s.screenText().isNotBlank() || s.isAlternateScreenActive() }
        assertTrue("vi should still be running", s.isRunning)
        s.write(":q\r")
        await("vi exits on :q", 6_000) { !s.isRunning }
    }
}
