package com.example.domain

import com.example.data.db.StackConfigEntity
import com.example.data.runtime.DebianRootfsRepository
import com.example.data.runtime.MintRepository
import com.example.data.runtime.RealAptEngine
import com.example.data.runtime.ShellIdentity
import com.example.model.FileOpenResolver
import com.example.model.MintAppId
import com.example.model.TerminalLine
import com.example.model.TerminalLineType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

data class ShellSessionCallbacks(
    val onAppendLine: (TerminalLine) -> Unit,
    val onClearScreen: () -> Unit,
    val onCwdChanged: (String) -> Unit,
    val onOpenApp: (MintAppId, String?) -> Unit,
    val onClearHistory: () -> Unit,
    val onExitTerminal: () -> Unit = {}
)

class ShellEngine(private val repository: MintRepository) {

    private val aptToolRunner = AptToolRunner(repository)

    private fun nextId(): Long = allocateLineId()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val processMutex = Mutex()

    private var shellProcess: Process? = null
    private var shellWriter: BufferedWriter? = null
    private var stdoutJob: Job? = null
    private var stderrJob: Job? = null
    private var activeToolJob: Job? = null

    private var activeUsername: String = ShellIdentity.DEFAULT_USERNAME
    private var activeStackConfig: StackConfigEntity = StackConfigEntity()
    private var callbacks: ShellSessionCallbacks? = null

    private val _isSessionActive = MutableStateFlow(false)
    val isSessionActive: StateFlow<Boolean> = _isSessionActive.asStateFlow()

    private val _isCommandRunning = MutableStateFlow(false)
    val isCommandRunning: StateFlow<Boolean> = _isCommandRunning.asStateFlow()

    private val _lastExitCode = MutableStateFlow(0)
    val lastExitCode: StateFlow<Int> = _lastExitCode.asStateFlow()

    private val _currentCwd = MutableStateFlow(repository.rootfs.physicalRootPath)
    val currentCwd: StateFlow<String> = _currentCwd.asStateFlow()

    fun attachCallbacks(cb: ShellSessionCallbacks) {
        callbacks = cb
    }

    fun isSessionAlive(): Boolean {
        val proc = shellProcess
        return _isSessionActive.value && proc != null && proc.isAlive
    }

    suspend fun startOrResetSession(
        username: String,
        stackConfig: StackConfigEntity,
        initialCwd: String? = null
    ) = processMutex.withLock {
        activeUsername = username
        activeStackConfig = stackConfig
        val homeDir = File(repository.rootfs.physicalRootPath, "home/${sanitizeUser(username)}").apply { mkdirs() }
        val startDir = initialCwd?.let { File(it) }?.takeIf { it.exists() && it.isDirectory } ?: homeDir
        _currentCwd.value = startDir.absolutePath
        callbacks?.onCwdChanged(startDir.absolutePath)
        respawnShellLocked(startDir)
    }

    suspend fun closeSession() = withContext(Dispatchers.IO) {
        processMutex.withLock {
            activeToolJob?.cancel()
            activeToolJob = null
            destroyShellProcessLocked()
            // Do not create the home here: with a not-yet-created profile this would resurrect the default user's directory.
            val homeDir = File(repository.rootfs.physicalRootPath, "home/${sanitizeUser(activeUsername)}")
            _isSessionActive.value = false
            _isCommandRunning.value = false
            _lastExitCode.value = 0
            _currentCwd.value = homeDir.absolutePath
            callbacks?.onCwdChanged(homeDir.absolutePath)
        }
    }

    private fun destroyShellProcessLocked() {
        stdoutJob?.cancel()
        stderrJob?.cancel()
        stdoutJob = null
        stderrJob = null
        runCatching {
            shellWriter?.apply {
                write("exit\n")
                flush()
                close()
            }
        }
        shellWriter = null
        val proc = shellProcess
        shellProcess = null
        if (proc != null) {
            runCatching { proc.destroy() }
            runCatching { proc.destroyForcibly() }
        }
    }

    private fun buildEnvironmentMap(): Map<String, String> {
        val mintRoot = repository.rootfs.physicalRootPath
        val homeDir = File(mintRoot, "home/${sanitizeUser(activeUsername)}").apply { mkdirs() }
        val tmpDir = File(mintRoot, "tmp").apply { mkdirs() }
        val binPath = listOf(
            "$mintRoot/usr/local/bin",
            "$mintRoot/usr/bin",
            "$mintRoot/bin",
            "$mintRoot/usr/sbin",
            "$mintRoot/sbin",
            "/system/bin",
            "/system/xbin",
            "/vendor/bin"
        ).joinToString(":")

        return mapOf(
            "HOME" to homeDir.absolutePath,
            "MINT_ROOT" to mintRoot,
            "USER" to sanitizeUser(activeUsername),
            "LOGNAME" to sanitizeUser(activeUsername),
            "SHELL" to "/system/bin/sh",
            "TERM" to "xterm-256color",
            "LANG" to "fr_FR.UTF-8",
            "TMPDIR" to tmpDir.absolutePath,
            "PATH" to binPath,
            "PWD" to _currentCwd.value,
            "DEBIAN_FRONTEND" to "noninteractive",
            "XDG_SESSION_TYPE" to "wayland",
            "DESKTOP_SESSION" to activeStackConfig.desktopEnvironmentId
        )
    }

    private fun respawnShellLocked(workingDir: File) {
        destroyShellProcessLocked()

        val pb = ProcessBuilder("/system/bin/sh")
        pb.directory(workingDir)
        pb.environment().putAll(buildEnvironmentMap())

        val proc = pb.start()
        shellProcess = proc
        shellWriter = BufferedWriter(OutputStreamWriter(proc.outputStream, Charsets.UTF_8))
        _isSessionActive.value = true
        _isCommandRunning.value = false

        stdoutJob = scope.launch {
            runCatching {
                BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8)).use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        val markerIdx = line.indexOf(DONE_MARKER)
                        if (markerIdx >= 0) {
                            if (markerIdx > 0) {
                                emitLine(line.substring(0, markerIdx), TerminalLineType.OUTPUT)
                            }
                            val payload = line.substring(markerIdx + DONE_MARKER.length)
                            val firstColon = payload.indexOf(':')
                            if (firstColon > 0) {
                                val code = payload.substring(0, firstColon).toIntOrNull() ?: 0
                                val newPwd = payload.substring(firstColon + 1)
                                _lastExitCode.value = code
                                if (newPwd.isNotBlank()) {
                                    _currentCwd.value = newPwd
                                    callbacks?.onCwdChanged(newPwd)
                                }
                            }
                            _isCommandRunning.value = false
                            repository.rootfs.notifyExternalChange()
                        } else {
                            emitLine(line, TerminalLineType.OUTPUT)
                        }
                        line = reader.readLine()
                    }
                }
            }
            _isCommandRunning.value = false
        }

        stderrJob = scope.launch {
            runCatching {
                BufferedReader(InputStreamReader(proc.errorStream, Charsets.UTF_8)).use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        emitLine(line, TerminalLineType.ERROR)
                        line = reader.readLine()
                    }
                }
            }
        }
    }

    suspend fun interruptCurrentCommand() = withContext(Dispatchers.IO) {
        activeToolJob?.cancel()
        activeToolJob = null
        processMutex.withLock {
            emitLine("^C", TerminalLineType.ERROR)
            _lastExitCode.value = 130
            _isCommandRunning.value = false
            val cwdDir = File(_currentCwd.value).takeIf { it.exists() && it.isDirectory }
                ?: File(repository.rootfs.physicalRootPath, "home/${sanitizeUser(activeUsername)}").apply { mkdirs() }
            respawnShellLocked(cwdDir)
        }
    }

    suspend fun submitInput(rawInput: String) = withContext(Dispatchers.IO) {
        // If a foreground shell process is waiting for stdin, forward raw line directly
        if (_isCommandRunning.value && activeToolJob == null) {
            emitLine(rawInput, TerminalLineType.OUTPUT)
            processMutex.withLock {
                runCatching {
                    shellWriter?.apply {
                        write(rawInput)
                        newLine()
                        flush()
                    }
                }
            }
            return@withContext
        }

        val trimmed = rawInput.trim()
        val shortPath = formatPromptPath(_currentCwd.value, activeUsername)
        emitLine(ShellIdentity.prompt(activeUsername, shortPath) + rawInput, TerminalLineType.PROMPT)
        if (trimmed.isEmpty()) return@withContext

        if (trimmed == "clear") {
            callbacks?.onClearScreen()
            return@withContext
        }
        if (trimmed == "history -c") {
            callbacks?.onClearHistory()
            emitLine("Historique effacé.", TerminalLineType.INFO)
            return@withContext
        }
        if (trimmed == "exit" || trimmed.startsWith("exit ") || trimmed == "logout") {
            closeSession()
            callbacks?.onExitTerminal?.invoke()
            return@withContext
        }

        // Strip optional leading 'sudo '
        val withoutSudo = if (trimmed.startsWith("sudo ")) trimmed.removePrefix("sudo ").trim() else trimmed

        // Check for GUI desktop bridge commands
        val firstWord = withoutSudo.split(Regex("\\s+")).firstOrNull() ?: ""
        when (firstWord) {
            "nemo", "fichiers" -> {
                val arg = withoutSudo.removePrefix(firstWord).trim().ifEmpty { null }
                val virtualTarget = arg?.let { toVirtualDisplayPath(it) } ?: "/home/$activeUsername"
                callbacks?.onOpenApp(MintAppId.FILES, virtualTarget)
                emitLine("Ouverture de Fichiers : $virtualTarget", TerminalLineType.INFO)
                return@withContext
            }
            in FileOpenResolver.TEXT_EDIT_COMMANDS -> {
                val arg = withoutSudo.removePrefix(firstWord).trim().ifEmpty { null }
                val target = arg?.let { resolveInCwd(it) }
                if (target != null && target.isDirectory) {
                    emitLine("$firstWord: ${target.name}: est un dossier", TerminalLineType.ERROR)
                    return@withContext
                }
                if (target != null && !target.exists()) {
                    target.parentFile?.mkdirs()
                    target.createNewFile()
                }
                val virtual = target?.let { toVirtualIfInsideRoot(it) }
                callbacks?.onOpenApp(MintAppId.EDITOR, virtual)
                emitLine("Ouverture de l'éditeur de texte${virtual?.let { " : $it" } ?: ""}", TerminalLineType.INFO)
                return@withContext
            }
            "firefox", "chromium", "browser", "navigateur" -> {
                val url = withoutSudo.removePrefix(firstWord).trim().ifEmpty { null }
                callbacks?.onOpenApp(MintAppId.BROWSER, url)
                emitLine("Ouverture du navigateur Web...", TerminalLineType.INFO)
                return@withContext
            }
            "mintupdate", "maj" -> {
                callbacks?.onOpenApp(MintAppId.UPDATES, null)
                emitLine("Ouverture du gestionnaire de mises à jour...", TerminalLineType.INFO)
                return@withContext
            }
            "code", "vscode" -> {
                val arg = withoutSudo.removePrefix(firstWord).trim().ifEmpty { null }
                val target = arg?.let { resolveInCwd(it) }
                val virtual = target?.let { toVirtualIfInsideRoot(it) } ?: "/home/${sanitizeUser(activeUsername)}/Projets/demo"
                callbacks?.onOpenApp(MintAppId.CODE_IDE, virtual)
                emitLine("Ouverture de l'éditeur de code : $virtual", TerminalLineType.INFO)
                return@withContext
            }
            "eog", "feh", "visionneuse" -> {
                val arg = withoutSudo.removePrefix(firstWord).trim().ifEmpty { null }
                val virtual = arg?.let { toVirtualDisplayPath(it) }
                callbacks?.onOpenApp(MintAppId.IMAGE_VIEWER, virtual)
                emitLine("Ouverture de la visionneuse d'images${virtual?.let { " : $it" } ?: ""}", TerminalLineType.INFO)
                return@withContext
            }
            "ollama-gui", "codex-gui", "llm-gui" -> {
                callbacks?.onOpenApp(MintAppId.OLLAMA_CODEX, null)
                emitLine("Ouverture du client IA / LLM...", TerminalLineType.INFO)
                return@withContext
            }
            "ssh", "vnc", "remote", "bureau-distant" -> {
                val target = withoutSudo.removePrefix(firstWord).trim().ifEmpty { null }
                callbacks?.onOpenApp(MintAppId.REMOTE_DESKTOP, target)
                emitLine("Ouverture de Bureau distant (SSH / VNC / code-server)${target?.let { " : $it" } ?: ""}", TerminalLineType.INFO)
                return@withContext
            }
        }

        // Handle commands targeting APT / DPKG or installed APT CLI tools (with pipes `|` & redirections `>`, `>>`)
        if (shouldInterceptCommandOrPipeline(withoutSudo)) {
            val job = scope.launch {
                _isCommandRunning.value = true
                try {
                    executeInterceptedStatementSequence(withoutSudo)
                } catch (_: CancellationException) {
                    _lastExitCode.value = 130
                } finally {
                    _isCommandRunning.value = false
                    activeToolJob = null
                }
            }
            activeToolJob = job
            job.join()
            return@withContext
        }

        // Check if command targets an installed script/ELF in $MINT_ROOT/usr/bin or $MINT_ROOT/bin
        val rewrittenCmd = rewriteMintRootCommandIfNeeded(withoutSudo)

        // Dispatch to REAL persistent /system/bin/sh process
        processMutex.withLock {
            val proc = shellProcess
            if (proc == null || !proc.isAlive) {
                val cwdDir = File(_currentCwd.value).takeIf { it.exists() && it.isDirectory }
                    ?: File(repository.rootfs.physicalRootPath, "home/${sanitizeUser(activeUsername)}").apply { mkdirs() }
                respawnShellLocked(cwdDir)
            }
            _isCommandRunning.value = true
            runCatching {
                shellWriter?.apply {
                    write("{\n")
                    write(rewrittenCmd)
                    write("\n}\n__mint_ec=$?\nprintf '${DONE_MARKER}%d:%s\\n' \"\$__mint_ec\" \"\$PWD\"\n")
                    flush()
                }
            }.onFailure { err ->
                _isCommandRunning.value = false
                emitLine("sh: ${err.message}", TerminalLineType.ERROR)
            }
        }
    }

    private fun shouldInterceptCommandOrPipeline(command: String): Boolean {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return false
        // Let full shell scripts with control blocks run natively in /system/bin/sh
        if (trimmed.contains("\n") || trimmed.startsWith("for ") || trimmed.startsWith("while ") || trimmed.startsWith("if ")) {
            return false
        }
        val statements = splitTopLevelStatements(trimmed)
        return statements.any { stmt ->
            val (pipelinePart, _) = extractTopLevelRedirection(stmt.command)
            val stages = splitTopLevelStages(pipelinePart, '|')
            stages.any { stage ->
                val cmdToken = tokenizeShellWords(stage.trim(), buildEnvironmentMap()).firstOrNull() ?: return@any false
                val cmdName = cmdToken.substringAfterLast('/')
                cmdName in setOf("apt", "apt-get", "apt-cache", "dpkg") ||
                    (aptToolRunner.supports(cmdName) && !File("/system/bin/$cmdName").exists())
            }
        }
    }

    private suspend fun executeInterceptedStatementSequence(commandLine: String) {
        val statements = splitTopLevelStatements(commandLine)
        var lastCode = 0
        for (stmt in statements) {
            if (stmt.operatorBefore == "&&" && lastCode != 0) continue
            if (stmt.operatorBefore == "||" && lastCode == 0) continue
            lastCode = executeInterceptedPipeline(stmt.command)
            _lastExitCode.value = lastCode
        }
    }

    private suspend fun executeInterceptedPipeline(statement: String): Int {
        val (pipelineRaw, redirection) = extractTopLevelRedirection(statement)
        val stages = splitTopLevelStages(pipelineRaw, '|').map { it.trim() }.filter { it.isNotEmpty() }
        if (stages.isEmpty()) return 0

        val env = buildEnvironmentMap()
        val singleStage = stages.size == 1 && redirection == null
        var currentStdin = ""
        var lastCode = 0

        for ((idx, stage) in stages.withIndex()) {
            val tokens = tokenizeShellWords(stage, env)
            val cmdToken = tokens.firstOrNull() ?: continue
            val cmdName = cmdToken.substringAfterLast('/')

            when {
                cmdName in setOf("apt", "apt-get", "apt-cache", "dpkg") -> {
                    val captured = StringBuilder()
                    val code = runAptOrDpkgCommand(tokens) { line ->
                        if (singleStage) {
                            callbacks?.onAppendLine(line)
                        } else {
                            if (line.type == TerminalLineType.ERROR) {
                                callbacks?.onAppendLine(line)
                            } else {
                                captured.append(line.text).append('\n')
                            }
                        }
                    }
                    lastCode = code
                    currentStdin = captured.toString()
                }

                aptToolRunner.supports(cmdName) && !File("/system/bin/$cmdName").exists() -> {
                    if (!aptToolRunner.isCommandInstalled(cmdName)) {
                        emitLine(
                            "sh: $cmdName: introuvable — installez '$cmdName' avec 'apt install $cmdName' ou depuis la Logithèque.",
                            TerminalLineType.ERROR
                        )
                        return 127
                    }
                    val res = aptToolRunner.execute(
                        commandName = cmdName,
                        args = tokens.drop(1),
                        cwd = File(_currentCwd.value),
                        stdinText = currentStdin,
                        username = activeUsername
                    )
                    if (res.stderr.isNotEmpty()) {
                        res.stderr.trimEnd('\n').lineSequence().forEach { errLine ->
                            emitLine(errLine, TerminalLineType.ERROR)
                        }
                    }
                    lastCode = res.exitCode
                    currentStdin = res.stdout
                }

                cmdName == "cd" && stages.size == 1 -> {
                    val targetArg = tokens.getOrNull(1) ?: "~"
                    val targetDir = resolveInCwd(targetArg)
                    if (targetDir.exists() && targetDir.isDirectory) {
                        _currentCwd.value = targetDir.absolutePath
                        callbacks?.onCwdChanged(targetDir.absolutePath)
                        processMutex.withLock {
                            shellWriter?.apply {
                                write("cd \"${targetDir.absolutePath}\"\n")
                                flush()
                            }
                        }
                        lastCode = 0
                    } else {
                        emitLine("cd: $targetArg: Aucun dossier de ce type", TerminalLineType.ERROR)
                        lastCode = 1
                    }
                    currentStdin = ""
                }

                else -> {
                    val rewritten = rewriteMintRootCommandIfNeeded(stage)
                    val res = runExternalShellStage(rewritten, currentStdin, env)
                    if (res.stderr.isNotEmpty()) {
                        res.stderr.trimEnd('\n').lineSequence().forEach { errLine ->
                            emitLine(errLine, TerminalLineType.ERROR)
                        }
                    }
                    lastCode = res.exitCode
                    currentStdin = res.stdout
                }
            }

            if (idx == stages.lastIndex) {
                if (redirection != null) {
                    val outFile = resolveInCwd(redirection.targetPath)
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile, redirection.append).use { fos ->
                        fos.write(currentStdin.toByteArray(Charsets.UTF_8))
                    }
                    repository.rootfs.notifyExternalChange()
                } else if (currentStdin.isNotEmpty() && !(singleStage && cmdName in setOf("apt", "apt-get", "apt-cache", "dpkg"))) {
                    currentStdin.trimEnd('\n').lineSequence().forEach { line ->
                        emitLine(line, TerminalLineType.OUTPUT)
                    }
                }
            }
        }
        return lastCode
    }

    private fun runExternalShellStage(
        stageCmd: String,
        stdinText: String,
        env: Map<String, String>
    ): ToolExecutionResult {
        return try {
            val cwd = File(_currentCwd.value).takeIf { it.exists() && it.isDirectory }
                ?: File(repository.rootfs.physicalRootPath)
            val pb = ProcessBuilder("/system/bin/sh", "-c", stageCmd).directory(cwd)
            pb.environment().putAll(env)
            val proc = pb.start()
            if (stdinText.isNotEmpty()) {
                proc.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(stdinText) }
            } else {
                proc.outputStream.close()
            }
            val outText = proc.inputStream.bufferedReader(Charsets.UTF_8).readText()
            val errText = proc.errorStream.bufferedReader(Charsets.UTF_8).readText()
            val code = proc.waitFor()
            ToolExecutionResult(code, stdout = outText, stderr = errText)
        } catch (t: Throwable) {
            ToolExecutionResult(1, stderr = "sh: ${t.message}\n")
        }
    }

    private fun rewriteMintRootCommandIfNeeded(command: String): String {
        val tokens = command.trim().split(Regex("\\s+"))
        val rawCmd = tokens.firstOrNull() ?: return command
        if (rawCmd.contains('|') || rawCmd.contains(';') || rawCmd.contains('&')) {
            return command
        }
        val cmdName = rawCmd.substringAfterLast('/')
        if (!rawCmd.contains('/') && File("/system/bin/$cmdName").exists()) return command

        val mintRoot = repository.rootfs.physicalRootPath
        val candidates = if (rawCmd.startsWith("/")) {
            listOf(File(rawCmd), File(mintRoot, rawCmd.trimStart('/')))
        } else {
            listOf(
                File("$mintRoot/usr/local/bin/$cmdName"),
                File("$mintRoot/usr/bin/$cmdName"),
                File("$mintRoot/bin/$cmdName"),
                File("$mintRoot/usr/sbin/$cmdName"),
                File("$mintRoot/sbin/$cmdName")
            )
        }
        val installedTarget = candidates.firstOrNull { it.exists() && it.isFile } ?: return command
        val header = readHeaderBytes(installedTarget, 16)
        val restArgs = command.removePrefix(rawCmd).trim()

        return when {
            isShebangScript(header) -> {
                "/system/bin/sh \"${installedTarget.absolutePath}\" $restArgs".trim()
            }
            isElfBinary(header) -> {
                val arch = detectElfArch(header)
                val msg = "[$cmdName • $arch] Fichiers extraits dans ${installedTarget.absolutePath}, mais Android SELinux (app_data_file W^X) bloque execve() sur les binaires ELF externes. " +
                    "Utilisez les apps intégrées (code, dessin, llm-gui) ou les outils CLI natifs : git, rg, diff, sqlite3, xxd, strings, sha256sum, dig, nc, ss, http, curl, jq, ollama, llm."
                "printf '%s\\n' \"$msg\" >&2; return 126"
            }
            else -> command
        }
    }

    private suspend fun runAptOrDpkgCommand(
        tokens: List<String>,
        emit: suspend (TerminalLine) -> Unit
    ): Int {
        val tool = tokens.firstOrNull() ?: return 0
        val args = tokens.drop(1)

        if (tool == "dpkg") {
            return handleDpkg(args, emit)
        }

        if (args.isEmpty()) {
            emit(TerminalLine(nextId(), "Usage : apt [update | upgrade | search <terme> | show <paquet> | list | install <paquet> | remove <paquet>]", TerminalLineType.INFO))
            return 0
        }

        val sub = args.first()
        return when (sub) {
            "update" -> {
                val res = repository.syncAptRepositories { logLine ->
                    val type = if (logLine.startsWith("Err:") || logLine.startsWith("E:")) TerminalLineType.ERROR
                    else if (logLine.startsWith("Atteint")) TerminalLineType.HIGHLIGHT
                    else TerminalLineType.INFO
                    emit(TerminalLine(nextId(), logLine, type))
                }
                if (res.isSuccess) 0 else 100
            }

            "upgrade", "full-upgrade", "dist-upgrade" -> {
                val res = repository.upgradeAllAptPackages { logLine ->
                    val type = if (logLine.startsWith("E:")) TerminalLineType.ERROR else TerminalLineType.INFO
                    emit(TerminalLine(nextId(), logLine, type))
                }
                if (res.isSuccess) 0 else 100
            }

            "search" -> {
                val query = args.drop(1).filter { !it.startsWith("-") }.joinToString(" ").trim()
                if (query.isEmpty()) {
                    emit(TerminalLine(nextId(), "E: Spécifiez un terme de recherche", TerminalLineType.ERROR))
                    return 1
                }
                val totalCount = repository.countCatalogPackagesOnce()
                if (totalCount == 0) {
                    emit(TerminalLine(nextId(), "Index APT vide. Lancez d'abord 'apt update' pour synchroniser deb.debian.org.", TerminalLineType.ERROR))
                    return 1
                }
                val matches = repository.searchPackagesOnce(query, limit = 40)
                if (matches.isEmpty()) {
                    emit(TerminalLine(nextId(), "Aucun paquet Debian ARM64 trouvé pour '$query'.", TerminalLineType.OUTPUT))
                } else {
                    matches.forEach { pkg ->
                        val inst = if (pkg.installed) " [installé]" else ""
                        emit(TerminalLine(nextId(), "${pkg.packageName}/${pkg.repoComponent},${pkg.architecture} ${pkg.version}$inst", TerminalLineType.HIGHLIGHT))
                        val firstDesc = pkg.description.lineSequence().firstOrNull().orEmpty()
                        if (firstDesc.isNotBlank()) {
                            emit(TerminalLine(nextId(), "  $firstDesc", TerminalLineType.OUTPUT))
                        }
                    }
                }
                0
            }

            "show" -> {
                val pkgName = args.drop(1).firstOrNull { !it.startsWith("-") }
                if (pkgName == null) {
                    emit(TerminalLine(nextId(), "E: Nom de paquet manquant", TerminalLineType.ERROR))
                    return 1
                }
                val pkg = repository.getPackage(pkgName)
                if (pkg == null) {
                    emit(TerminalLine(nextId(), "E: Impossible de trouver le paquet $pkgName", TerminalLineType.ERROR))
                    100
                } else {
                    emit(TerminalLine(nextId(), "Package: ${pkg.packageName}", TerminalLineType.HIGHLIGHT))
                    emit(TerminalLine(nextId(), "Version: ${pkg.version}", TerminalLineType.OUTPUT))
                    emit(TerminalLine(nextId(), "Architecture: ${pkg.architecture}", TerminalLineType.OUTPUT))
                    emit(TerminalLine(nextId(), "Section: ${pkg.section}", TerminalLineType.OUTPUT))
                    if (pkg.maintainer.isNotBlank()) emit(TerminalLine(nextId(), "Maintainer: ${pkg.maintainer}", TerminalLineType.OUTPUT))
                    emit(TerminalLine(nextId(), "Installed-Size: ${pkg.installedSizeKb} kB", TerminalLineType.OUTPUT))
                    emit(TerminalLine(nextId(), "Download-Size: ${RealAptEngine.formatBytes(pkg.downloadSizeBytes)}", TerminalLineType.OUTPUT))
                    if (pkg.depends.isNotBlank()) emit(TerminalLine(nextId(), "Depends: ${pkg.depends}", TerminalLineType.OUTPUT))
                    if (pkg.filename.isNotBlank()) emit(TerminalLine(nextId(), "APT-Sources: ${RealAptEngine.DEBIAN_MIRROR}/${pkg.filename}", TerminalLineType.INFO))
                    if (pkg.sha256.isNotBlank()) emit(TerminalLine(nextId(), "SHA256: ${pkg.sha256}", TerminalLineType.OUTPUT))
                    emit(TerminalLine(nextId(), "Description: ${pkg.description}", TerminalLineType.OUTPUT))
                    0
                }
            }

            "list" -> {
                val onlyInstalled = args.contains("--installed")
                val onlyUpgradable = args.contains("--upgradable")
                val pkgs = repository.listPackagesOnce(onlyInstalled, onlyUpgradable)
                if (pkgs.isEmpty()) {
                    emit(TerminalLine(nextId(), if (onlyInstalled) "Aucun paquet installé." else "Index APT vide (lancez 'apt update').", TerminalLineType.INFO))
                } else {
                    pkgs.forEach { pkg ->
                        val status = if (pkg.installed) "[installé]" else "[${pkg.architecture}]"
                        emit(
                            TerminalLine(
                                nextId(),
                                "${pkg.packageName}/${pkg.repoComponent} ${pkg.version} ${pkg.architecture} $status",
                                if (pkg.installed) TerminalLineType.HIGHLIGHT else TerminalLineType.OUTPUT
                            )
                        )
                    }
                }
                0
            }

            "install" -> {
                val targets = args.drop(1).filter { !it.startsWith("-") }
                if (targets.isEmpty()) {
                    emit(TerminalLine(nextId(), "E: Spécifiez au moins un paquet à installer", TerminalLineType.ERROR))
                    return 1
                }
                var allOk = true
                for (target in targets) {
                    if (target.endsWith(".deb")) {
                        val file = resolveInCwd(target)
                        val res = repository.installCustomDebFromFile(file.absolutePath) { log ->
                            emit(TerminalLine(nextId(), log, TerminalLineType.INFO))
                        }
                        if (res.isFailure) {
                            emit(TerminalLine(nextId(), res.exceptionOrNull()?.message ?: "Erreur dpkg", TerminalLineType.ERROR))
                            allOk = false
                        }
                    } else {
                        val res = repository.installAptPackage(target) { log ->
                            val type = if (log.startsWith("E:")) TerminalLineType.ERROR else TerminalLineType.INFO
                            emit(TerminalLine(nextId(), log, type))
                        }
                        if (res.isFailure) {
                            emit(TerminalLine(nextId(), res.exceptionOrNull()?.message ?: "Erreur apt install", TerminalLineType.ERROR))
                            allOk = false
                        } else {
                            val pkg = res.getOrThrow()
                            emit(TerminalLine(nextId(), "[OK] ${pkg.packageName} (${pkg.version}) installé (${pkg.installedFilesCount} fichier(s)).", TerminalLineType.HIGHLIGHT))
                        }
                    }
                }
                if (allOk) 0 else 100
            }

            "remove", "purge" -> {
                val targets = args.drop(1).filter { !it.startsWith("-") }
                if (targets.isEmpty()) {
                    emit(TerminalLine(nextId(), "E: Spécifiez un paquet à supprimer", TerminalLineType.ERROR))
                    return 1
                }
                var allOk = true
                for (target in targets) {
                    val res = repository.removeAptPackage(target) { log ->
                        emit(TerminalLine(nextId(), log, TerminalLineType.INFO))
                    }
                    if (res.isFailure) {
                        emit(TerminalLine(nextId(), res.exceptionOrNull()?.message ?: "Erreur suppression", TerminalLineType.ERROR))
                        allOk = false
                    }
                }
                if (allOk) 0 else 100
            }

            else -> {
                emit(TerminalLine(nextId(), "E: Opération non valide : $sub", TerminalLineType.ERROR))
                100
            }
        }
    }

    private suspend fun handleDpkg(args: List<String>, emit: suspend (TerminalLine) -> Unit): Int {
        return when (args.firstOrNull()) {
            "-i", "--install" -> {
                val pathArg = args.getOrNull(1)
                if (pathArg == null) {
                    emit(TerminalLine(nextId(), "dpkg: erreur: fichier .deb manquant", TerminalLineType.ERROR))
                    return 2
                }
                val file = resolveInCwd(pathArg)
                val res = repository.installCustomDebFromFile(file.absolutePath) { log ->
                    emit(TerminalLine(nextId(), log, TerminalLineType.INFO))
                }
                if (res.isSuccess) {
                    val pkg = res.getOrThrow()
                    emit(TerminalLine(nextId(), "[OK] ${pkg.packageName} (${pkg.version}) installé.", TerminalLineType.HIGHLIGHT))
                    0
                } else {
                    emit(TerminalLine(nextId(), res.exceptionOrNull()?.message ?: "Erreur dpkg", TerminalLineType.ERROR))
                    1
                }
            }

            "-r", "--remove" -> {
                val pkg = args.getOrNull(1)
                if (pkg == null) {
                    emit(TerminalLine(nextId(), "dpkg: erreur: nom de paquet manquant", TerminalLineType.ERROR))
                    return 2
                }
                val res = repository.removeAptPackage(pkg) { log ->
                    emit(TerminalLine(nextId(), log, TerminalLineType.INFO))
                }
                if (res.isFailure) {
                    emit(TerminalLine(nextId(), res.exceptionOrNull()?.message ?: "Erreur", TerminalLineType.ERROR))
                    1
                } else 0
            }

            "-l", "--list" -> {
                val installed = repository.getInstalledPackagesOnce()
                if (installed.isEmpty()) {
                    emit(TerminalLine(nextId(), "Aucun paquet .deb installé dans /var/lib/dpkg/status.", TerminalLineType.INFO))
                } else {
                    emit(TerminalLine(nextId(), "Souhait=inconnU/Installé/suppRimé/Purgé/H=à garder", TerminalLineType.INFO))
                    emit(TerminalLine(nextId(), "| État=Non/Installé/fichiers-Config/dépaqUeté/échec-conFig/H=semi-installé", TerminalLineType.INFO))
                    emit(TerminalLine(nextId(), "+++-========================-==================-=========-=================================", TerminalLineType.INFO))
                    installed.forEach { pkg ->
                        val descLine = pkg.description.lineSequence().firstOrNull().orEmpty().take(42)
                        emit(
                            TerminalLine(
                                nextId(),
                                String.format(Locale.US, "ii  %-24s %-18s %-9s %s", pkg.packageName, pkg.installedVersion ?: pkg.version, pkg.architecture, descLine),
                                TerminalLineType.OUTPUT
                            )
                        )
                    }
                }
                0
            }

            "-L", "--listfiles" -> {
                val pkg = args.getOrNull(1)
                if (pkg == null) {
                    emit(TerminalLine(nextId(), "dpkg: erreur: nom de paquet manquant", TerminalLineType.ERROR))
                    return 2
                }
                val listFile = File(repository.rootfs.physicalRootPath, "var/lib/dpkg/info/$pkg.list")
                if (!listFile.exists()) {
                    emit(TerminalLine(nextId(), "dpkg-query: le paquet '$pkg' n'est pas installé", TerminalLineType.ERROR))
                    1
                } else {
                    listFile.readLines().forEach { emit(TerminalLine(nextId(), it, TerminalLineType.OUTPUT)) }
                    0
                }
            }

            else -> {
                emit(TerminalLine(nextId(), "Usage : dpkg [-i fichier.deb | -r paquet | -l | -L paquet]", TerminalLineType.INFO))
                0
            }
        }
    }

    suspend fun autocomplete(input: String): String = withContext(Dispatchers.IO) {
        if (input.isBlank()) return@withContext input
        val endsWithSpace = input.endsWith(" ")
        val parts = input.trimStart().split(Regex("\\s+"))

        if (parts.size == 1 && !endsWithSpace) {
            val prefix = parts.first()
            val mintRoot = repository.rootfs.physicalRootPath
            val cmdDirs = listOf("$mintRoot/usr/bin", "$mintRoot/bin", "/system/bin")
            val realBins = cmdDirs.flatMap { dir ->
                File(dir).listFiles()?.map { it.name }.orEmpty()
            }
            val allCmds = (
                listOf("apt", "apt-get", "apt-cache", "dpkg", "clear", "exit", "fichiers", "editeur", "navigateur", "code", "dessin", "llm-gui", "ssh", "vnc", "remote") +
                    AptToolRunner.SUPPORTED_COMMANDS +
                    realBins
                ).distinct().sorted()
            return@withContext allCmds.firstOrNull { it.startsWith(prefix) } ?: input
        }

        // If completing an apt package name
        if (parts.firstOrNull() in listOf("apt", "apt-get") && parts.getOrNull(1) in listOf("install", "show", "remove") && parts.size >= 2) {
            val prefix = if (endsWithSpace) "" else parts.last()
            if (prefix.isNotEmpty()) {
                val match = repository.searchPackagesOnce(prefix, limit = 10).firstOrNull { it.packageName.startsWith(prefix) }
                if (match != null) {
                    return@withContext input.substring(0, input.lastIndexOf(prefix)) + match.packageName
                }
            }
        }

        // File/directory completion against REAL cwd on disk
        val lastArg = if (endsWithSpace) "" else parts.last()
        val lastSlash = lastArg.lastIndexOf('/')
        val dirPart = if (lastSlash >= 0) lastArg.substring(0, lastSlash + 1) else ""
        val namePrefix = if (lastSlash >= 0) lastArg.substring(lastSlash + 1) else lastArg

        val baseDir = if (dirPart.isEmpty()) File(_currentCwd.value) else resolveInCwd(dirPart)
        val match = baseDir.listFiles()?.sortedBy { it.name }?.firstOrNull {
            it.name.startsWith(namePrefix) && (namePrefix.startsWith(".") || !it.name.startsWith("."))
        } ?: return@withContext input

        val completedToken = dirPart + match.name + if (match.isDirectory) "/" else ""
        if (endsWithSpace) input + completedToken
        else input.substring(0, input.lastIndexOf(lastArg)) + completedToken
    }

    private fun resolveInCwd(pathArg: String): File {
        val mintHome = File(repository.rootfs.physicalRootPath, "home/${sanitizeUser(activeUsername)}").absolutePath
        val expanded = when {
            pathArg == "~" -> mintHome
            pathArg.startsWith("~/") -> "$mintHome/${pathArg.removePrefix("~/")}"
            else -> pathArg
        }
        val f = File(expanded)
        return if (f.isAbsolute) f else File(_currentCwd.value, expanded).canonicalFile
    }

    private fun toVirtualDisplayPath(arg: String): String {
        val resolved = resolveInCwd(arg)
        return toVirtualIfInsideRoot(resolved) ?: "/home/${sanitizeUser(activeUsername)}"
    }

    private fun toVirtualIfInsideRoot(file: File): String? {
        val rootPath = File(repository.rootfs.physicalRootPath).canonicalPath
        val targetPath = file.canonicalPath
        return when {
            targetPath == rootPath -> "/"
            targetPath.startsWith("$rootPath/") -> targetPath.removePrefix(rootPath)
            else -> null
        }
    }

    private fun formatPromptPath(physicalPath: String, username: String): String {
        val home = File(repository.rootfs.physicalRootPath, "home/${sanitizeUser(username)}").absolutePath
        val mintRoot = repository.rootfs.physicalRootPath.trimEnd('/')
        return when {
            physicalPath == home -> "~"
            physicalPath.startsWith("$home/") -> "~" + physicalPath.removePrefix(home)
            physicalPath == mintRoot -> "/"
            physicalPath.startsWith("$mintRoot/") -> physicalPath.removePrefix(mintRoot)
            else -> physicalPath
        }
    }

    private fun readHeaderBytes(file: File, count: Int): ByteArray {
        val buf = ByteArray(count)
        return runCatching {
            FileInputStream(file).use { fis ->
                val read = fis.read(buf)
                if (read > 0) buf.copyOf(read) else ByteArray(0)
            }
        }.getOrDefault(ByteArray(0))
    }

    private fun isShebangScript(bytes: ByteArray): Boolean =
        bytes.size >= 2 && bytes[0] == '#'.code.toByte() && bytes[1] == '!'.code.toByte()

    private fun isElfBinary(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0x7F.toByte() && bytes[1] == 'E'.code.toByte() &&
            bytes[2] == 'L'.code.toByte() && bytes[3] == 'F'.code.toByte()

    private fun detectElfArch(bytes: ByteArray): String {
        val bits = if (bytes.size > 4 && bytes[4].toInt() == 2) "64-bit" else "32-bit"
        return "ELF $bits"
    }

    private fun emitLine(text: String, type: TerminalLineType) {
        callbacks?.onAppendLine(TerminalLine(nextId(), text, type))
    }

    private fun sanitizeUser(username: String): String =
        DebianRootfsRepository.sanitizeUsername(username)

    data class ShellStatement(val operatorBefore: String?, val command: String)
    data class ShellRedirection(val targetPath: String, val append: Boolean)

    companion object {
        private const val DONE_MARKER = "__MINT_DONE__:"
        private val globalLineId = AtomicLong(100L)
        fun allocateLineId(): Long = globalLineId.incrementAndGet()

        fun splitTopLevelStatements(cmd: String): List<ShellStatement> {
            val result = mutableListOf<ShellStatement>()
            var inSingle = false
            var inDouble = false
            var escaped = false
            var start = 0
            var nextOp: String? = null
            var i = 0
            while (i < cmd.length) {
                val ch = cmd[i]
                when {
                    escaped -> escaped = false
                    ch == '\\' && !inSingle -> escaped = true
                    ch == '\'' && !inDouble -> inSingle = !inSingle
                    ch == '"' && !inSingle -> inDouble = !inDouble
                    !inSingle && !inDouble && ch == ';' -> {
                        val part = cmd.substring(start, i).trim()
                        if (part.isNotEmpty()) result += ShellStatement(nextOp, part)
                        nextOp = ";"
                        start = i + 1
                    }
                    !inSingle && !inDouble && ch == '&' && i + 1 < cmd.length && cmd[i + 1] == '&' -> {
                        val part = cmd.substring(start, i).trim()
                        if (part.isNotEmpty()) result += ShellStatement(nextOp, part)
                        nextOp = "&&"
                        i++
                        start = i + 1
                    }
                    !inSingle && !inDouble && ch == '|' && i + 1 < cmd.length && cmd[i + 1] == '|' -> {
                        val part = cmd.substring(start, i).trim()
                        if (part.isNotEmpty()) result += ShellStatement(nextOp, part)
                        nextOp = "||"
                        i++
                        start = i + 1
                    }
                }
                i++
            }
            val tail = cmd.substring(start).trim()
            if (tail.isNotEmpty()) result += ShellStatement(nextOp, tail)
            return result
        }

        fun splitTopLevelStages(cmd: String, delimiter: Char): List<String> {
            val result = mutableListOf<String>()
            var inSingle = false
            var inDouble = false
            var escaped = false
            var start = 0
            for (i in cmd.indices) {
                val ch = cmd[i]
                when {
                    escaped -> escaped = false
                    ch == '\\' && !inSingle -> escaped = true
                    ch == '\'' && !inDouble -> inSingle = !inSingle
                    ch == '"' && !inSingle -> inDouble = !inDouble
                    !inSingle && !inDouble && ch == delimiter -> {
                        result += cmd.substring(start, i)
                        start = i + 1
                    }
                }
            }
            result += cmd.substring(start)
            return result
        }

        fun extractTopLevelRedirection(cmd: String): Pair<String, ShellRedirection?> {
            var inSingle = false
            var inDouble = false
            var escaped = false
            var redirIdx = -1
            var isAppend = false
            var i = 0
            while (i < cmd.length) {
                val ch = cmd[i]
                when {
                    escaped -> escaped = false
                    ch == '\\' && !inSingle -> escaped = true
                    ch == '\'' && !inDouble -> inSingle = !inSingle
                    ch == '"' && !inSingle -> inDouble = !inDouble
                    !inSingle && !inDouble && ch == '>' -> {
                        val prevChar = if (i > 0) cmd[i - 1] else ' '
                        if (prevChar != '2' && prevChar != '&') {
                            redirIdx = i
                            isAppend = i + 1 < cmd.length && cmd[i + 1] == '>'
                            break
                        }
                    }
                }
                i++
            }
            if (redirIdx < 0) return cmd to null
            val before = cmd.substring(0, redirIdx).trim()
            val after = cmd.substring(redirIdx + if (isAppend) 2 else 1).trim()
            val target = tokenizeShellWords(after, emptyMap()).firstOrNull() ?: return cmd to null
            return before to ShellRedirection(target, isAppend)
        }

        fun tokenizeShellWords(input: String, env: Map<String, String>): List<String> {
            val tokens = mutableListOf<String>()
            val current = StringBuilder()
            var hasToken = false
            var inSingle = false
            var inDouble = false
            var escaped = false
            var i = 0

            while (i < input.length) {
                val ch = input[i]
                when {
                    escaped -> {
                        current.append(ch)
                        escaped = false
                        hasToken = true
                    }
                    ch == '\\' && !inSingle -> escaped = true
                    ch == '\'' && !inDouble -> {
                        inSingle = !inSingle
                        hasToken = true
                    }
                    ch == '"' && !inSingle -> {
                        inDouble = !inDouble
                        hasToken = true
                    }
                    ch == '$' && !inSingle && i + 1 < input.length && (input[i + 1].isLetterOrDigit() || input[i + 1] == '_' || input[i + 1] == '{') -> {
                        if (input[i + 1] == '{') {
                            val close = input.indexOf('}', i + 2)
                            if (close > i + 2) {
                                val varName = input.substring(i + 2, close)
                                current.append(env[varName] ?: "")
                                i = close
                                hasToken = true
                            } else {
                                current.append(ch)
                                hasToken = true
                            }
                        } else {
                            var end = i + 1
                            while (end < input.length && (input[end].isLetterOrDigit() || input[end] == '_')) end++
                            val varName = input.substring(i + 1, end)
                            current.append(env[varName] ?: "")
                            i = end - 1
                            hasToken = true
                        }
                    }
                    ch.isWhitespace() && !inSingle && !inDouble -> {
                        if (hasToken) {
                            tokens += current.toString()
                            current.clear()
                            hasToken = false
                        }
                    }
                    else -> {
                        current.append(ch)
                        hasToken = true
                    }
                }
                i++
            }
            if (hasToken) tokens += current.toString()
            return tokens
        }
    }
}
