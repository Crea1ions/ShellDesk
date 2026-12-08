package com.example.domain.pty

import com.example.data.runtime.ShellIdentity
import kotlinx.coroutines.delay

data class PtyRunResult(
    /** Screen lines produced by the command, without the completion marker. */
    val output: List<String>,
    /** Exit code of the command; null when it timed out. Negative means "killed by that signal". */
    val exitCode: Int?,
    val timedOut: Boolean
)

/** Environment of a PTY session: the shell environment plus the terminal-specific variables. */
object PtyEnvironment {
    const val TERM = "xterm-256color"

    fun build(base: Map<String, String>, username: String): Map<String, String> = base + mapOf(
        "TERM" to TERM,
        "COLORTERM" to "truecolor",
        // mksh expands \w (working directory) and \$ (# for root, $ otherwise).
        "PS1" to "${ShellIdentity.promptLabel(username)}:\\w\\$ "
    )
}

/**
 * Runs one command under a PTY and returns what ended up on the emulated screen. Used by the `pty run`
 * diagnostic command and by the device tests. Completion is detected with a marker printed after the command
 * (rather than on process exit) so output still in flight when the shell exits is not lost.
 */
object PtyCommandRunner {
    const val MARKER = "__SHELLDESK_PTY_DONE__"
    private const val COMPLETED_BANNER = "[Process completed"

    /** Script given to `sh -c`: the command, then a marker line carrying its exit status. */
    fun wrap(command: String): String = "$command\nprintf '\\n$MARKER%d\\n' \"\$?\""

    /** Extracts the result from the screen text, or null while the marker has not been printed yet. */
    fun parse(screen: String): PtyRunResult? {
        val lines = screen.lines()
        val markerIndex = lines.indexOfLast { it.startsWith(MARKER) && it.removePrefix(MARKER).toIntOrNull() != null }
        if (markerIndex < 0) return null
        val code = lines[markerIndex].removePrefix(MARKER).toInt()
        return PtyRunResult(clean(lines.subList(0, markerIndex)), code, timedOut = false)
    }

    /** Output when no marker arrived (the command called `exit`, or was killed). */
    fun parseWithoutMarker(screen: String, exitStatus: Int?, timedOut: Boolean): PtyRunResult =
        PtyRunResult(clean(screen.lines()), exitStatus, timedOut)

    private fun clean(lines: List<String>): List<String> =
        lines.filterNot { it.startsWith(COMPLETED_BANNER) || it.startsWith(MARKER) }
            .dropLastWhile { it.isBlank() }

    suspend fun run(
        command: String,
        shellPath: String,
        cwd: String,
        env: Map<String, String>,
        columns: Int = PtyShellSession.DEFAULT_COLUMNS,
        rows: Int = PtyShellSession.DEFAULT_ROWS,
        timeoutMs: Long = 15_000L,
        pollMs: Long = 40L
    ): PtyRunResult {
        val session = PtyShellSession.start(shellPath, cwd, listOf("-c", wrap(command)), env, columns, rows)
        try {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (true) {
                val screen = session.screenText()
                parse(screen)?.let { return it }
                if (!session.isRunning) {
                    // Let the main thread drain the last bytes before reading the final screen.
                    delay(150)
                    val final = session.screenText()
                    return parse(final) ?: parseWithoutMarker(final, session.exitStatus, timedOut = false)
                }
                if (System.currentTimeMillis() > deadline) {
                    return parseWithoutMarker(screen, null, timedOut = true)
                }
                delay(pollMs)
            }
        } finally {
            session.close()
        }
    }
}
