package com.example.domain

import com.example.data.runtime.ShellIdentity
import com.example.data.runtime.DebianRootfsRepository
import com.example.data.runtime.MintRepository
import org.eclipse.jgit.api.CreateBranchCommand
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.lib.Repository
import org.eclipse.jgit.lib.TextProgressMonitor
import org.eclipse.jgit.storage.file.FileBasedConfig
import org.eclipse.jgit.storage.file.FileRepositoryBuilder
import org.eclipse.jgit.transport.URIish
import org.eclipse.jgit.util.FS
import java.io.File
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GitCliRunner(private val repository: MintRepository) {

    suspend fun execute(args: List<String>, cwd: File, username: String): ToolExecutionResult {
        if (args.isEmpty() || args.first() == "--help" || args.first() == "-h" || args.first() == "help") {
            return ToolExecutionResult(
                0,
                """
                usage: git [--version] [--help] <commande> [<args>]

                Commandes Git disponibles (moteur JGit natif) :
                   init        Créer un nouveau dépôt Git
                   clone       Cloner un dépôt distant (HTTPS)
                   status      Afficher l'état de l'arbre de travail
                   add         Ajouter des fichiers à l'index
                   commit      Enregistrer les modifications (-m "msg")
                   log         Afficher l'historique des commits
                   branch      Lister, créer ou supprimer des branches
                   checkout    Basculer de branche ou créer (-b)
                   switch      Basculer de branche (-c)
                   diff        Afficher les différences non indexées
                   remote      Gérer les dépôts distants (-v, add, remove)
                   fetch       Récupérer les objets distants
                   pull        Mettre à jour depuis le dépôt distant
                   config      Lire ou définir user.name / user.email
                   rev-parse   Afficher la branche ou la racine du dépôt
                """.trimIndent() + "\n"
            )
        }

        if (args.first() == "--version" || args.first() == "-v") {
            val ver = repository.getPackage("git")?.installedVersion ?: "2.39.5"
            return ToolExecutionResult(0, "git version $ver (ShellDesk • JGit)\n")
        }

        val sub = args.first()
        val rest = args.drop(1)

        return try {
            val res = when (sub) {
                "init" -> runInit(rest, cwd, username)
                "clone" -> runClone(rest, cwd, username)
                "config" -> runConfig(rest, cwd, username)
                "status" -> runStatus(cwd)
                "add" -> runAdd(rest, cwd)
                "commit" -> runCommit(rest, cwd, username)
                "log" -> runLog(rest, cwd)
                "branch" -> runBranch(rest, cwd)
                "checkout" -> runCheckout(rest, cwd)
                "switch" -> runSwitch(rest, cwd)
                "diff" -> runDiff(cwd)
                "remote" -> runRemote(rest, cwd)
                "fetch" -> runFetch(cwd)
                "pull" -> runPull(cwd)
                "rev-parse" -> runRevParse(rest, cwd)
                else -> ToolExecutionResult(1, stderr = "git: '$sub' n'est pas une commande git prise en charge. Voir 'git --help'.\n")
            }
            res
        } catch (t: Throwable) {
            ToolExecutionResult(128, stderr = "fatal: ${t.message ?: t.javaClass.simpleName}\n")
        }
    }

    private fun runInit(args: List<String>, cwd: File, username: String): ToolExecutionResult {
        val targetArg = args.firstOrNull { !it.startsWith("-") }
        val targetDir = if (targetArg != null) resolvePath(targetArg, cwd, username) else cwd
        targetDir.mkdirs()
        Git.init().setDirectory(targetDir).call().use { git ->
            repository.rootfs.notifyExternalChange()
            return ToolExecutionResult(
                0,
                "Dépôt Git vide initialisé dans ${git.repository.directory.absolutePath}\n"
            )
        }
    }

    private fun runClone(args: List<String>, cwd: File, username: String): ToolExecutionResult {
        val positional = args.filter { !it.startsWith("-") }
        val url = positional.firstOrNull()
            ?: return ToolExecutionResult(129, stderr = "fatal: Vous devez spécifier un dépôt à cloner.\nusage: git clone <url> [dossier]\n")
        val targetName = positional.getOrNull(1)
            ?: url.trimEnd('/').substringAfterLast('/').removeSuffix(".git").ifBlank { "repo" }
        val destDir = resolvePath(targetName, cwd, username)
        if (destDir.exists() && destDir.listFiles()?.isNotEmpty() == true) {
            return ToolExecutionResult(128, stderr = "fatal: le chemin de destination '$targetName' existe déjà et n'est pas un dossier vide.\n")
        }

        val logWriter = StringWriter()
        Git.cloneRepository()
            .setURI(url)
            .setDirectory(destDir)
            .setProgressMonitor(TextProgressMonitor(logWriter))
            .call()
            .use {
                repository.rootfs.notifyExternalChange()
            }

        val summary = buildString {
            append("Clonage dans '$targetName'...\n")
            val progressLines = logWriter.toString().lines().filter { it.isNotBlank() }.takeLast(4)
            progressLines.forEach { append(it).append('\n') }
            append("Dépôt cloné avec succès dans ${destDir.absolutePath}\n")
        }
        return ToolExecutionResult(0, stdout = summary)
    }

    private fun runStatus(cwd: File): ToolExecutionResult {
        openGit(cwd).use { git ->
            val repo = git.repository
            val status = git.status().call()
            val out = StringBuilder("Sur la branche ${repo.branch ?: "HEAD"}\n")
            if (status.isClean && status.untracked.isEmpty()) {
                out.append("rien à valider, la copie de travail est propre\n")
                return ToolExecutionResult(0, out.toString())
            }
            if (status.added.isNotEmpty() || status.changed.isNotEmpty() || status.removed.isNotEmpty()) {
                out.append("\nModifications qui seront validées :\n")
                status.added.sorted().forEach { out.append("  nouveau fichier : $it\n") }
                status.changed.sorted().forEach { out.append("  modifié :         $it\n") }
                status.removed.sorted().forEach { out.append("  supprimé :        $it\n") }
            }
            if (status.modified.isNotEmpty() || status.missing.isNotEmpty()) {
                out.append("\nModifications qui ne seront pas validées :\n")
                status.modified.sorted().forEach { out.append("  modifié :         $it\n") }
                status.missing.sorted().forEach { out.append("  supprimé :        $it\n") }
            }
            if (status.untracked.isNotEmpty()) {
                out.append("\nFichiers non suivis :\n")
                status.untracked.sorted().forEach { out.append("  $it\n") }
            }
            return ToolExecutionResult(0, out.toString())
        }
    }

    private fun runAdd(args: List<String>, cwd: File): ToolExecutionResult {
        if (args.isEmpty()) {
            return ToolExecutionResult(1, stderr = "Rien de spécifié, rien d'ajouté. Essayez 'git add .'.\n")
        }
        openGit(cwd).use { git ->
            val addAll = args.contains("-A") || args.contains("--all")
            if (addAll) {
                git.add().addFilepattern(".").call()
                git.add().setUpdate(true).addFilepattern(".").call()
            } else {
                val cmd = git.add()
                args.filter { !it.startsWith("-") }.forEach { pattern ->
                    cmd.addFilepattern(pattern)
                }
                cmd.call()
            }
            return ToolExecutionResult(0)
        }
    }

    private fun runCommit(args: List<String>, cwd: File, username: String): ToolExecutionResult {
        var message: String? = null
        var stageModified = false
        var i = 0
        while (i < args.size) {
            when (val a = args[i]) {
                "-m" -> message = args.getOrNull(++i)
                "-am", "-ma" -> {
                    stageModified = true
                    message = args.getOrNull(++i)
                }
                "-a", "--all" -> stageModified = true
                else -> if (a.startsWith("-m") && a.length > 2) message = a.substring(2)
            }
            i++
        }
        val msg = message?.takeIf { it.isNotBlank() }
            ?: return ToolExecutionResult(1, stderr = "Abandon de la validation : spécifiez un message avec -m \"message\".\n")

        openGit(cwd).use { git ->
            val (authorName, authorEmail) = resolveAuthor(git.repository, username)
            val commit = git.commit()
                .setAll(stageModified)
                .setAuthor(authorName, authorEmail)
                .setCommitter(authorName, authorEmail)
                .setMessage(msg)
                .call()
            val branch = git.repository.branch ?: "HEAD"
            return ToolExecutionResult(
                0,
                "[$branch ${commit.name.take(7)}] $msg\n"
            )
        }
    }

    private fun runLog(args: List<String>, cwd: File): ToolExecutionResult {
        var limit = 20
        var oneline = false
        var i = 0
        while (i < args.size) {
            when (val a = args[i]) {
                "--oneline" -> oneline = true
                "-n" -> limit = args.getOrNull(++i)?.toIntOrNull()?.coerceAtLeast(1) ?: limit
                else -> if (a.startsWith("-") && a.substring(1).toIntOrNull() != null) {
                    limit = a.substring(1).toInt().coerceAtLeast(1)
                }
            }
            i++
        }

        openGit(cwd).use { git ->
            val logCmd = git.log().setMaxCount(limit)
            val commits = logCmd.call().toList()
            if (commits.isEmpty()) {
                return ToolExecutionResult(128, stderr = "fatal: votre branche actuelle n'a pas encore de commit\n")
            }
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
            val out = StringBuilder()
            for (c in commits) {
                if (oneline) {
                    out.append(c.name.take(7)).append(' ').append(c.shortMessage).append('\n')
                } else {
                    out.append("commit ").append(c.name).append('\n')
                    out.append("Author: ").append(c.authorIdent.name).append(" <").append(c.authorIdent.emailAddress).append(">\n")
                    out.append("Date:   ").append(fmt.format(Date(c.commitTime * 1000L))).append("\n\n")
                    out.append("    ").append(c.shortMessage).append("\n\n")
                }
            }
            return ToolExecutionResult(0, out.toString())
        }
    }

    private fun runBranch(args: List<String>, cwd: File): ToolExecutionResult {
        openGit(cwd).use { git ->
            if (args.isEmpty()) {
                val cur = git.repository.branch
                val branches = git.branchList().call()
                val out = StringBuilder()
                branches.forEach { ref ->
                    val short = ref.name.removePrefix("refs/heads/")
                    out.append(if (short == cur) "* " else "  ").append(short).append('\n')
                }
                return ToolExecutionResult(0, out.toString())
            }
            val delIdx = args.indexOfFirst { it == "-d" || it == "-D" }
            if (delIdx >= 0) {
                val target = args.getOrNull(delIdx + 1)
                    ?: return ToolExecutionResult(1, stderr = "fatal: nom de branche requis\n")
                git.branchDelete().setBranchNames(target).setForce(args[delIdx] == "-D").call()
                return ToolExecutionResult(0, "Branche $target supprimée.\n")
            }
            val newBranch = args.firstOrNull { !it.startsWith("-") }
                ?: return ToolExecutionResult(1, stderr = "fatal: nom de branche requis\n")
            git.branchCreate().setName(newBranch).call()
            return ToolExecutionResult(0, "Branche '$newBranch' créée.\n")
        }
    }

    private fun runCheckout(args: List<String>, cwd: File): ToolExecutionResult {
        val create = args.contains("-b")
        val target = args.firstOrNull { !it.startsWith("-") }
            ?: return ToolExecutionResult(1, stderr = "fatal: nom de branche ou référence requis\n")
        openGit(cwd).use { git ->
            git.checkout()
                .setCreateBranch(create)
                .setName(target)
                .call()
            repository.rootfs.notifyExternalChange()
            return ToolExecutionResult(0, "Basculement sur la branche '$target'\n")
        }
    }

    private fun runSwitch(args: List<String>, cwd: File): ToolExecutionResult {
        val create = args.contains("-c")
        val target = args.firstOrNull { !it.startsWith("-") }
            ?: return ToolExecutionResult(1, stderr = "fatal: nom de branche requis\n")
        openGit(cwd).use { git ->
            git.checkout()
                .setCreateBranch(create)
                .setName(target)
                .setUpstreamMode(CreateBranchCommand.SetupUpstreamMode.TRACK)
                .call()
            repository.rootfs.notifyExternalChange()
            return ToolExecutionResult(0, "Basculement sur la branche '$target'\n")
        }
    }

    private fun runDiff(cwd: File): ToolExecutionResult {
        openGit(cwd).use { git ->
            val baos = java.io.ByteArrayOutputStream()
            git.diff().setOutputStream(baos).call()
            return ToolExecutionResult(0, baos.toString("UTF-8"))
        }
    }

    private fun runRemote(args: List<String>, cwd: File): ToolExecutionResult {
        openGit(cwd).use { git ->
            when {
                args.isEmpty() || args == listOf("-v") -> {
                    val verbose = args.contains("-v")
                    val remotes = git.remoteList().call()
                    val out = StringBuilder()
                    remotes.forEach { rc ->
                        if (verbose) {
                            rc.urIs.forEach { uri -> out.append("${rc.name}\t$uri (fetch)\n") }
                            val pushUris = if (rc.pushURIs.isNotEmpty()) rc.pushURIs else rc.urIs
                            pushUris.forEach { uri -> out.append("${rc.name}\t$uri (push)\n") }
                        } else {
                            out.append(rc.name).append('\n')
                        }
                    }
                    return ToolExecutionResult(0, out.toString())
                }
                args.firstOrNull() == "add" && args.size >= 3 -> {
                    git.remoteAdd().setName(args[1]).setUri(URIish(args[2])).call()
                    return ToolExecutionResult(0)
                }
                args.firstOrNull() == "remove" && args.size >= 2 -> {
                    git.remoteRemove().setRemoteName(args[1]).call()
                    return ToolExecutionResult(0)
                }
                else -> return ToolExecutionResult(1, stderr = "usage: git remote [-v | add <nom> <url> | remove <nom>]\n")
            }
        }
    }

    private fun runFetch(cwd: File): ToolExecutionResult {
        openGit(cwd).use { git ->
            val writer = StringWriter()
            val res = git.fetch().setProgressMonitor(TextProgressMonitor(writer)).call()
            val msg = buildString {
                val lines = writer.toString().lines().filter { it.isNotBlank() }.takeLast(3)
                lines.forEach { append(it).append('\n') }
                if (res.trackingRefUpdates.isEmpty()) append("À jour.\n")
                else res.trackingRefUpdates.forEach { append(" * ${it.localName}\n") }
            }
            return ToolExecutionResult(0, msg)
        }
    }

    private fun runPull(cwd: File): ToolExecutionResult {
        openGit(cwd).use { git ->
            val writer = StringWriter()
            val res = git.pull().setProgressMonitor(TextProgressMonitor(writer)).call()
            repository.rootfs.notifyExternalChange()
            return if (res.isSuccessful) {
                ToolExecutionResult(0, "Mise à jour réussie (${res.mergeResult?.mergeStatus ?: "OK"}).\n")
            } else {
                ToolExecutionResult(1, stderr = "git pull: échec (${res.mergeResult?.mergeStatus ?: "conflit"})\n")
            }
        }
    }

    private fun runConfig(args: List<String>, cwd: File, username: String): ToolExecutionResult {
        val isGlobal = args.contains("--global")
        val positional = args.filter { !it.startsWith("-") }
        val key = positional.getOrNull(0)
            ?: return ToolExecutionResult(1, stderr = "usage: git config [--global] section.clé [valeur]\n")
        val value = positional.getOrNull(1)
        val parts = key.split('.')
        if (parts.size < 2) {
            return ToolExecutionResult(1, stderr = "error: la clé doit contenir une section (ex: user.name)\n")
        }
        val section = parts.first()
        val name = parts.drop(1).joinToString(".")

        val configFile = if (isGlobal) {
            globalConfigFile(username)
        } else {
            val repo = runCatching { openRepository(cwd) }.getOrNull()
            if (repo != null) {
                val f = File(repo.directory, "config")
                repo.close()
                f
            } else {
                globalConfigFile(username)
            }
        }
        configFile.parentFile?.mkdirs()
        val cfg = FileBasedConfig(configFile, FS.DETECTED)
        cfg.load()
        return if (value == null) {
            val cur = cfg.getString(section, null, name)
            if (cur == null) ToolExecutionResult(1)
            else ToolExecutionResult(0, "$cur\n")
        } else {
            cfg.setString(section, null, name, value)
            cfg.save()
            ToolExecutionResult(0)
        }
    }

    private fun runRevParse(args: List<String>, cwd: File): ToolExecutionResult {
        openRepository(cwd).use { repo ->
            val out = when {
                args.contains("--show-toplevel") -> repo.workTree.absolutePath
                args.contains("--abbrev-ref") -> repo.branch ?: "HEAD"
                else -> repo.resolve("HEAD")?.name ?: "HEAD"
            }
            return ToolExecutionResult(0, "$out\n")
        }
    }

    private fun openGit(cwd: File): Git = Git(openRepository(cwd))

    private fun openRepository(cwd: File): Repository {
        val builder = FileRepositoryBuilder()
            .findGitDir(cwd)
        if (builder.gitDir == null) {
            throw IllegalStateException("ni ceci ni aucun de ses répertoires parents n'est un dépôt git (.git)")
        }
        return builder.build()
    }

    private fun globalConfigFile(username: String): File {
        val safeUser = DebianRootfsRepository.sanitizeUsername(username)
        return File(repository.rootfs.physicalRootPath, "home/$safeUser/.gitconfig")
    }

    private fun resolveAuthor(repo: Repository, username: String): Pair<String, String> {
        val repoName = repo.config.getString("user", null, "name")
        val repoEmail = repo.config.getString("user", null, "email")
        if (!repoName.isNullOrBlank() && !repoEmail.isNullOrBlank()) {
            return repoName to repoEmail
        }
        val globalCfg = FileBasedConfig(globalConfigFile(username), FS.DETECTED)
        runCatching { globalCfg.load() }
        val gName = globalCfg.getString("user", null, "name")?.takeIf { it.isNotBlank() } ?: username
        val gEmail = globalCfg.getString("user", null, "email")?.takeIf { it.isNotBlank() } ?: ShellIdentity.gitEmail(username)
        return gName to gEmail
    }

    private fun resolvePath(pathArg: String, cwd: File, username: String): File {
        val mintRoot = repository.rootfs.physicalRootPath
        val safeUser = DebianRootfsRepository.sanitizeUsername(username)
        val homeDir = File(mintRoot, "home/$safeUser").absolutePath
        val expanded = when {
            pathArg == "~" -> homeDir
            pathArg.startsWith("~/") -> "$homeDir/${pathArg.removePrefix("~/")}"
            else -> pathArg
        }
        val f = File(expanded)
        return if (f.isAbsolute) f else File(cwd, expanded).canonicalFile
    }
}
