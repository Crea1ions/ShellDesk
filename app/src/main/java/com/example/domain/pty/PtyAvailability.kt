package com.example.domain.pty

sealed interface PtyStatus {
    data object Available : PtyStatus
    data class Unavailable(val reason: String) : PtyStatus
}

/**
 * Tells whether the native PTY library (`libtermux.so`) can be used on this device. The result is computed once
 * and cached; a failure observed later at spawn time can be recorded with [markFailed] so every following
 * request falls back to the line mode without retrying.
 */
class PtyAvailability(private val loader: () -> Unit = DEFAULT_LOADER) {

    @Volatile private var cached: PtyStatus? = null

    fun status(): PtyStatus = cached ?: synchronized(this) { cached ?: probe().also { cached = it } }

    fun markFailed(reason: String) {
        cached = PtyStatus.Unavailable(reason)
    }

    private fun probe(): PtyStatus = try {
        loader()
        PtyStatus.Available
    } catch (t: Throwable) {
        PtyStatus.Unavailable(describe(t))
    }

    companion object {
        /** Initialising the JNI class runs `System.loadLibrary("termux")`. */
        val DEFAULT_LOADER: () -> Unit = { Class.forName("com.termux.terminal.JNI") }

        val shared = PtyAvailability()

        fun describe(t: Throwable): String {
            val root = generateSequence(t) { it.cause }.last()
            return root.message?.takeIf { it.isNotBlank() }?.let { "${root.javaClass.simpleName}: $it" }
                ?: root.javaClass.simpleName
        }
    }
}
