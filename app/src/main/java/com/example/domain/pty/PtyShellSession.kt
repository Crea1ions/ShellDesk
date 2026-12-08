package com.example.domain.pty

import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.domain.ProcessSignals
import com.example.domain.ProcessSignaler
import com.example.domain.ProcessTree
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class PtyUnavailableException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * A process attached to a real pseudo-terminal, built on the Termux `terminal-emulator` library (the PTY is
 * created by its JNI code; ShellDesk only compiles that C file, see `app/src/main/cpp`).
 *
 * E2.1 scope: spawning, input, resize, interrupt, reading the emulated screen, clean shutdown. There is no
 * on-screen rendering yet (E2.2), and no key mapping / terminfo (E2.3).
 *
 * Threading: [TerminalSession] builds a main-thread Handler and feeds its emulator on the main thread, so the
 * session is created and read on the main looper. Public methods may be called from any thread; called from
 * the main thread itself they run inline instead of blocking on the looper.
 */
class PtyShellSession private constructor(
    private val session: TerminalSession,
    private val signaler: ProcessSignaler
) {
    /** 0 before start, -1 once the process has finished. */
    val pid: Int get() = session.pid
    val isRunning: Boolean get() = session.isRunning

    /** Exit code, or the negated signal number. Only meaningful once [isRunning] is false. */
    val exitStatus: Int get() = session.exitStatus

    fun write(text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        session.write(bytes, 0, bytes.size)
    }

    /** What the Ctrl+C key does on a terminal: the line discipline turns it into SIGINT for the foreground job. */
    fun sendInterrupt() = write("\u0003")

    fun resize(columns: Int, rows: Int) {
        runOnMain { session.updateSize(columns, rows, CELL_WIDTH_PX, CELL_HEIGHT_PX) }
    }

    /** Emulated screen and scrollback as plain text (escape sequences already interpreted), trailing blanks trimmed. */
    fun screenText(): String = runOnMain {
        val emulator = session.emulator ?: return@runOnMain ""
        emulator.screen.transcriptText.lines().joinToString("\n") { it.trimEnd() }.trimEnd('\n')
    }

    /** True when a full-screen program switched the emulator to the alternate screen (vi, less, htop...). */
    fun isAlternateScreenActive(): Boolean = runOnMain { session.emulator?.isAlternateBufferActive == true }

    fun columns(): Int = runOnMain { session.emulator?.mColumns ?: 0 }
    fun rows(): Int = runOnMain { session.emulator?.mRows ?: 0 }

    /**
     * Ends the session without leaving orphans: the shell's descendants are killed first (background jobs would
     * otherwise survive the hang-up), then the shell itself.
     */
    fun close() {
        val shellPid = session.pid
        if (shellPid > 0) {
            ProcessTree.descendants(shellPid).forEach { signaler.send(it, ProcessSignals.SIGKILL) }
        }
        session.finishIfRunning()
    }

    companion object {
        const val DEFAULT_COLUMNS = 80
        const val DEFAULT_ROWS = 24
        private const val CELL_WIDTH_PX = 8
        private const val CELL_HEIGHT_PX = 16
        private const val DEFAULT_TRANSCRIPT_ROWS = 2000
        private const val MAIN_THREAD_TIMEOUT_MS = 5_000L
        private const val LOG_TAG = "PtyShellSession"

        /**
         * @param args arguments after argv[0] (argv[0] is [shellPath], as a shell expects).
         * @throws PtyUnavailableException when the native library or the PTY cannot be used.
         */
        fun start(
            shellPath: String,
            cwd: String,
            args: List<String>,
            env: Map<String, String>,
            columns: Int = DEFAULT_COLUMNS,
            rows: Int = DEFAULT_ROWS,
            signaler: ProcessSignaler = ProcessSignaler.DEFAULT
        ): PtyShellSession = try {
            runOnMain {
                val session = TerminalSession(
                    shellPath,
                    cwd,
                    (listOf(shellPath) + args).toTypedArray(),
                    env.map { (k, v) -> "$k=$v" }.toTypedArray(),
                    DEFAULT_TRANSCRIPT_ROWS,
                    HeadlessClient
                )
                session.initializeEmulator(columns, rows, CELL_WIDTH_PX, CELL_HEIGHT_PX)
                PtyShellSession(session, signaler)
            }
        } catch (e: PtyUnavailableException) {
            throw e
        } catch (t: Throwable) {
            throw PtyUnavailableException("PTY impossible à démarrer : ${PtyAvailability.describe(t)}", t)
        }

        internal fun <T> runOnMain(block: () -> T): T {
            val main = Looper.getMainLooper()
            if (Looper.myLooper() == main) return block()
            val result = AtomicReference<Result<T>>()
            val done = CountDownLatch(1)
            Handler(main).post {
                result.set(runCatching(block))
                done.countDown()
            }
            if (!done.await(MAIN_THREAD_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                throw PtyUnavailableException("Le thread principal ne répond pas")
            }
            return result.get().getOrThrow()
        }

        /** No UI yet: events are ignored, errors go to logcat. */
        private object HeadlessClient : TerminalSessionClient {
            override fun onTextChanged(changedSession: TerminalSession) = Unit
            override fun onTitleChanged(changedSession: TerminalSession) = Unit
            override fun onSessionFinished(finishedSession: TerminalSession) = Unit
            override fun onCopyTextToClipboard(session: TerminalSession, text: String?) = Unit
            override fun onPasteTextFromClipboard(session: TerminalSession?) = Unit
            override fun onBell(session: TerminalSession) = Unit
            override fun onColorsChanged(session: TerminalSession) = Unit
            override fun onTerminalCursorStateChange(state: Boolean) = Unit
            override fun getTerminalCursorStyle(): Int? = null
            override fun logError(tag: String?, message: String?) { Log.e(tag ?: LOG_TAG, message.orEmpty()) }
            override fun logWarn(tag: String?, message: String?) { Log.w(tag ?: LOG_TAG, message.orEmpty()) }
            override fun logInfo(tag: String?, message: String?) { Log.i(tag ?: LOG_TAG, message.orEmpty()) }
            override fun logDebug(tag: String?, message: String?) { Log.d(tag ?: LOG_TAG, message.orEmpty()) }
            override fun logVerbose(tag: String?, message: String?) { Log.v(tag ?: LOG_TAG, message.orEmpty()) }
            override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) {
                Log.e(tag ?: LOG_TAG, message.orEmpty(), e)
            }
            override fun logStackTrace(tag: String?, e: Exception?) { Log.e(tag ?: LOG_TAG, "", e) }
        }
    }
}
