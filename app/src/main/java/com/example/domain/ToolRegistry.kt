package com.example.domain

import com.example.model.FileOpenResolver
import java.io.File

/** Where a command typed in the terminal is ultimately handled. */
enum class ToolSource {
    /** `apt`, `apt-get`, `apt-cache`, `dpkg`: ShellDesk package manager (Kotlin). */
    SHELLDESK_APT,

    /** `clear`, `exit`, `logout`: handled by the terminal itself. */
    SHELLDESK_BUILTIN,

    /** Opens a ShellDesk application window (files, browser, code editor, viewer...). */
    GUI_BRIDGE,

    /** Real executable shipped by the device (toybox / vendor), found in the system PATH. */
    SYSTEM,

    /** Command re-implemented in Kotlin/JVM, only used when the system does not provide it. */
    JVM,

    /** File extracted by APT inside the ShellDesk root (scripts only; ELF cannot be executed). */
    MINT_ROOT,

    NOT_FOUND
}

data class ToolResolution(val name: String, val source: ToolSource, val path: String? = null)

/**
 * Single table answering "who runs this command?". The dispatcher, `which` and the
 * completion all rely on it so they can never disagree about what exists.
 *
 * Resolution order: terminal built-ins, ShellDesk GUI bridges, device executables,
 * Kotlin/JVM fallbacks, then files extracted by APT.
 */
class ToolRegistry(
    private val jvmSupports: (String) -> Boolean,
    private val jvmNames: () -> Set<String>,
    private val systemDirs: List<String> = DEFAULT_SYSTEM_DIRS,
    private val mintRootBinDirs: () -> List<String> = { emptyList() }
) {

    fun resolve(name: String): ToolResolution {
        val cmd = name.substringAfterLast('/')
        if (cmd.isEmpty()) return ToolResolution(cmd, ToolSource.NOT_FOUND)
        return when {
            cmd in APT_COMMANDS -> ToolResolution(cmd, ToolSource.SHELLDESK_APT)
            cmd in TERMINAL_BUILTINS -> ToolResolution(cmd, ToolSource.SHELLDESK_BUILTIN)
            cmd in GUI_COMMANDS -> ToolResolution(cmd, ToolSource.GUI_BRIDGE)
            else -> {
                val system = findIn(systemDirs, cmd)
                when {
                    system != null -> ToolResolution(cmd, ToolSource.SYSTEM, system.absolutePath)
                    jvmSupports(cmd) -> ToolResolution(cmd, ToolSource.JVM)
                    else -> {
                        val extracted = findIn(mintRootBinDirs(), cmd)
                        if (extracted != null) ToolResolution(cmd, ToolSource.MINT_ROOT, extracted.absolutePath)
                        else ToolResolution(cmd, ToolSource.NOT_FOUND)
                    }
                }
            }
        }
    }

    /** True when the Kotlin side executes the command instead of the system shell. */
    fun isHandledInProcess(name: String): Boolean = resolve(name).source.let {
        it == ToolSource.SHELLDESK_APT || it == ToolSource.JVM
    }

    /** One-line, `which`-style description; null when the command is unknown. */
    fun describe(name: String): String? {
        val r = resolve(name)
        return when (r.source) {
            ToolSource.SYSTEM, ToolSource.MINT_ROOT -> r.path
            ToolSource.JVM -> "${r.name}: commande intégrée à ShellDesk"
            ToolSource.SHELLDESK_APT -> "${r.name}: gestionnaire de paquets intégré à ShellDesk"
            ToolSource.SHELLDESK_BUILTIN -> "${r.name}: commande du terminal ShellDesk"
            ToolSource.GUI_BRIDGE -> "${r.name}: ouvre l'application ShellDesk correspondante"
            ToolSource.NOT_FOUND -> null
        }
    }

    /** Every command name worth proposing for completion, sorted and distinct. */
    fun commandNames(): List<String> {
        val onDisk = (systemDirs + mintRootBinDirs()).flatMap { dir ->
            File(dir).listFiles()?.filter { it.isFile }?.map { it.name }.orEmpty()
        }
        return (APT_COMMANDS + TERMINAL_BUILTINS + GUI_COMMANDS + jvmNames() + onDisk).distinct().sorted()
    }

    private fun findIn(dirs: List<String>, cmd: String): File? =
        dirs.asSequence().map { File(it, cmd) }.firstOrNull { it.isFile }

    companion object {
        val DEFAULT_SYSTEM_DIRS = listOf("/system/bin", "/system/xbin", "/vendor/bin")

        /** Directories of the ShellDesk root searched for installed commands, in PATH order. */
        fun mintRootBinDirs(root: String): List<String> =
            listOf("usr/local/bin", "usr/bin", "bin", "usr/sbin", "sbin").map { "$root/$it" }

        val APT_COMMANDS = setOf("apt", "apt-get", "apt-cache", "dpkg")
        val TERMINAL_BUILTINS = setOf("clear", "exit", "logout", "pty")

        val FILES_COMMANDS = setOf("nemo", "fichiers")
        val BROWSER_COMMANDS = setOf("firefox", "chromium", "browser", "navigateur")
        val UPDATES_COMMANDS = setOf("mintupdate", "maj")
        val CODE_COMMANDS = setOf("code", "vscode")
        val IMAGE_VIEWER_COMMANDS = setOf("eog", "feh", "visionneuse")
        val AI_COMMANDS = setOf("ollama-gui", "codex-gui", "llm-gui")
        val REMOTE_COMMANDS = setOf("ssh", "vnc", "remote", "bureau-distant")

        val GUI_COMMANDS: Set<String> = FILES_COMMANDS + BROWSER_COMMANDS + UPDATES_COMMANDS + CODE_COMMANDS +
            IMAGE_VIEWER_COMMANDS + AI_COMMANDS + REMOTE_COMMANDS + FileOpenResolver.TEXT_EDIT_COMMANDS
    }
}
