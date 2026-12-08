package com.example.domain.pty

import android.content.Context

/** Terminal back-ends: the historical pipe-based line mode, or a real pseudo-terminal. */
enum class TerminalBackendKind { LINE, PTY }

data class BackendDecision(val kind: TerminalBackendKind, val reason: String)

/** Persisted opt-in for the experimental PTY (off by default). */
interface PtyPreference {
    var experimentalEnabled: Boolean
}

class SharedPrefsPtyPreference(context: Context) : PtyPreference {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override var experimentalEnabled: Boolean
        get() = prefs.getBoolean(KEY_PTY_EXPERIMENTAL, false)
        set(value) = prefs.edit().putBoolean(KEY_PTY_EXPERIMENTAL, value).apply()

    private companion object {
        const val FILE = "shelldesk_terminal"
        const val KEY_PTY_EXPERIMENTAL = "pty_experimental"
    }
}

/**
 * Decides which back-end the terminal may use. The line mode is always the fallback: whenever the PTY is
 * disabled or unavailable (missing native library, unsupported ABI, spawn failure...) the line mode is chosen.
 */
class TerminalBackendSelector(
    private val preference: PtyPreference,
    private val availability: PtyAvailability
) {
    fun decide(): BackendDecision {
        if (!preference.experimentalEnabled) {
            return BackendDecision(TerminalBackendKind.LINE, "PTY expérimental désactivé (réglage par défaut)")
        }
        return when (val status = availability.status()) {
            PtyStatus.Available -> BackendDecision(TerminalBackendKind.PTY, "PTY expérimental activé")
            is PtyStatus.Unavailable -> BackendDecision(
                TerminalBackendKind.LINE,
                "PTY indisponible (${status.reason}) : repli sur le mode ligne"
            )
        }
    }
}
