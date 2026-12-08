package com.example.data.runtime

/**
 * Single source of truth for the system identity shown to the user: the terminal prompt,
 * `$USER` / `$LOGNAME`, the git author e-mail and the home directory name all derive from here.
 * `username` (technical identifier) and `fullName` (display name) are never derived from each other.
 */
object ShellIdentity {
    const val PROMPT_HOST = "shelldesk"
    const val DEFAULT_USERNAME = "mint"
    const val MAX_USERNAME_LENGTH = 32
    const val MAX_FULL_NAME_LENGTH = 64

    private val USERNAME_REGEX = Regex("^[a-z][a-z0-9_-]*$")
    private val RESERVED = setOf("root", "system", "shell", "shelldesk", "admin", "android", "daemon", "nobody")

    enum class UsernameError(val messageFr: String) {
        EMPTY("L'identifiant est obligatoire"),
        TOO_LONG("32 caractères maximum"),
        INVALID_START("Doit commencer par une lettre minuscule"),
        INVALID_CHARS("Uniquement minuscules, chiffres, - et _"),
        RESERVED("Cet identifiant est réservé"),
        TAKEN("Cet identifiant existe déjà")
    }

    /** Returns the first problem found, or null when [raw] is an acceptable new identifier. Never rewrites the input. */
    fun validateUsername(raw: String, existing: Collection<String> = emptyList()): UsernameError? = when {
        raw.isEmpty() -> UsernameError.EMPTY
        raw.length > MAX_USERNAME_LENGTH -> UsernameError.TOO_LONG
        !raw[0].isLetter() || !raw[0].isLowerCase() || raw[0].code > 127 -> UsernameError.INVALID_START
        !USERNAME_REGEX.matches(raw) -> UsernameError.INVALID_CHARS
        raw in RESERVED -> UsernameError.RESERVED
        existing.any { it == raw } -> UsernameError.TAKEN
        else -> null
    }

    /** The identifier actually used on disk and in the shell; identical to the profile username once validated. */
    fun systemUser(username: String): String = DebianRootfsRepository.sanitizeUsername(username)

    fun promptLabel(username: String): String = "$PROMPT_HOST@${systemUser(username)}"

    fun prompt(username: String, displayPath: String): String = "${promptLabel(username)}:$displayPath$ "

    fun gitEmail(username: String): String = "${systemUser(username)}@$PROMPT_HOST.local"
}
