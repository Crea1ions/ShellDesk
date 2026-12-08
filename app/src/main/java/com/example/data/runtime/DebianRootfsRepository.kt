package com.example.data.runtime

import android.content.Context
import com.example.model.LinuxFileNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class DebianRootfsRepository(context: Context) {

    val appContext: Context = context.applicationContext
    private val rootDir: File = File(appContext.filesDir, "mint_root").apply { mkdirs() }

    private val _fsRevision = MutableStateFlow(0L)
    val fsRevision: StateFlow<Long> = _fsRevision.asStateFlow()

    val physicalRootPath: String get() = rootDir.absolutePath

    suspend fun ensureDebianBaseInitialized(username: String) {
        ensureSystemBaseInitialized()
        ensureUserHomeInitialized(username)
    }

    /** Creates the shared system tree only; no user home exists until a profile is created. */
    suspend fun ensureSystemBaseInitialized() = withContext(Dispatchers.IO) {
        val systemDirs = listOf(
            "bin", "etc", "etc/apt", "etc/xdg", "home", "tmp", "usr", "usr/bin", "usr/local/bin",
            "usr/share", "var", "var/lib", "var/lib/apt/lists", "var/lib/dpkg/info",
            "var/cache/apt/archives", "var/log"
        )
        systemDirs.forEach { File(rootDir, it).mkdirs() }

        writeIfMissing(
            "etc/os-release",
            """
            PRETTY_NAME="ShellDesk Workspace (Android ARM64)"
            NAME="ShellDesk"
            VERSION_ID="12"
            VERSION="12 (bookworm)"
            ID=debian
            HOME_URL="https://www.debian.org/"
            ARCHITECTURE="arm64"
            """.trimIndent()
        )
        writeIfMissing("etc/hostname", "${ShellIdentity.PROMPT_HOST}\n")
        writeIfMissing(
            "etc/apt/sources.list",
            """
            # Dépôts officiels Debian Bookworm ARM64
            deb https://deb.debian.org/debian bookworm main contrib non-free
            deb https://deb.debian.org/debian bookworm-updates main contrib non-free
            """.trimIndent()
        )
        writeIfMissing("var/lib/dpkg/status", "")
    }

    suspend fun ensureUserHomeInitialized(username: String) = withContext(Dispatchers.IO) {
        val safeUser = sanitizeUsername(username)
        val homeRel = "home/$safeUser"
        val userDirs = listOf(
            homeRel,
            "$homeRel/Bureau",
            "$homeRel/Documents",
            "$homeRel/Téléchargements",
            "$homeRel/Images",
            "$homeRel/Musique",
            "$homeRel/Scripts",
            "$homeRel/Projets",
            "$homeRel/Projets/demo",
            "$homeRel/.config"
        )
        userDirs.forEach { File(rootDir, it).mkdirs() }

        // Keep ~/Bureau completely blank by default so the user organizes it freely.
        val legacyDesktopWelcome = File(rootDir, "$homeRel/Bureau/Bienvenue.txt")
        if (legacyDesktopWelcome.exists()) {
            val existingText = runCatching { legacyDesktopWelcome.readText() }.getOrDefault("")
            if (existingText.startsWith("Bienvenue sur ShellDesk !") ||
                existingText.startsWith("Bienvenue sur Linux Mint")
            ) {
                legacyDesktopWelcome.delete()
            }
        }

        writeIfMissing(
            "$homeRel/Documents/Guide_ShellDesk.md",
            """
            # Guide rapide ShellDesk
            
            - Terminal local (`/system/bin/sh`) avec outils intégrés : `git`, `rg`, `diff`, `sqlite3`, `xxd`, `strings`, `dig`, `nc`, `ss`, `http`, `curl`, `jq`, `ollama`, `llm`.
            - Applications incluses : Éditeur de code, Éditeur de texte, Visionneuse d'images, Bureau distant (SSH / VNC), Client IA / LLM (GGUF local & API), Navigateur Web.
            - Clic droit (souris) ou appui long (tactile) dans **Fichiers** et sur le **Bureau** pour accéder aux actions contextuelles.
            """.trimIndent()
        )
        writeIfMissing(
            "$homeRel/Scripts/sysinfo.sh",
            """
            #!/system/bin/sh
            echo "=== Noyau & Architecture ==="
            uname -a
            echo ""
            echo "=== Mémoire ==="
            free -h 2>/dev/null || head -n 5 /proc/meminfo
            echo ""
            echo "=== Disque ==="
            df -h .
            """.trimIndent()
        )
        File(rootDir, "$homeRel/Scripts/sysinfo.sh").setExecutable(true, false)

        writeIfMissing(
            "$homeRel/Projets/demo/README.md",
            """
            # Démo ShellDesk

            Espace de travail prêt pour l'**Éditeur de code**, `git`, `rg`, `diff` et `llm`.

            Commandes rapides dans le Terminal :
            - `rg "TODO" ~/Projets`
            - `git status`
            - `http https://api.github.com/zen`
            - `ss -lt`
            """.trimIndent()
        )
        writeIfMissing(
            "$homeRel/Projets/demo/main.py",
            """
            # Exemple de script Python dans ~/Projets/demo
            import json
            from datetime import datetime

            def collect_status():
                # TODO: étendre l'inspection réseau ou SQLite
                return {
                    "host": "shelldesk",
                    "arch": "aarch64",
                    "timestamp": datetime.utcnow().isoformat()
                }

            if __name__ == "__main__":
                print(json.dumps(collect_status(), indent=2))
            """.trimIndent()
        )
        writeIfMissing(
            "$homeRel/Projets/demo/inspect.sh",
            """
            #!/system/bin/sh
            echo "--- Processus & sockets ---"
            uname -a
            ps | head -n 10
            """.trimIndent()
        )
        File(rootDir, "$homeRel/Projets/demo/inspect.sh").setExecutable(true, false)

        // Clean up legacy fake text .deb if present
        File(rootDir, "$homeRel/Téléchargements/mint-tools_1.2.0_arm64.deb").takeIf {
            it.exists() && !it.readText().startsWith("!<arch>")
        }?.delete()

        writeIfMissing(
            "$homeRel/.bashrc",
            "export PS1='shelldesk@\\u:\\w\\$ '\n"
        )
        bumpRevision()
    }

    private fun writeIfMissing(relativePath: String, content: String) {
        val target = File(rootDir, relativePath)
        if (!target.exists()) {
            target.parentFile?.mkdirs()
            target.writeText(content)
        }
    }

    fun normalizeVirtualPath(currentDir: String, inputPath: String, username: String): String {
        val home = "/home/${sanitizeUsername(username)}"
        val raw = when {
            inputPath.isBlank() || inputPath == "~" -> home
            inputPath.startsWith("~/") -> "$home/${inputPath.removePrefix("~/")}"
            inputPath.startsWith("/") -> inputPath
            else -> "${currentDir.trimEnd('/')}/$inputPath"
        }

        val segments = mutableListOf<String>()
        raw.split('/').forEach { part ->
            when (part) {
                "", "." -> Unit
                ".." -> if (segments.isNotEmpty()) segments.removeAt(segments.lastIndex)
                else -> segments.add(part)
            }
        }
        return if (segments.isEmpty()) "/" else "/" + segments.joinToString("/")
    }

    private fun toPhysicalFile(virtualPath: String): File {
        val clean = virtualPath.trimStart('/')
        val candidate = if (clean.isEmpty()) rootDir else File(rootDir, clean)
        val canonicalRoot = rootDir.canonicalPath
        val canonicalTarget = candidate.canonicalPath
        require(canonicalTarget == canonicalRoot || canonicalTarget.startsWith("$canonicalRoot${File.separator}")) {
            "Accès hors de l'espace Linux refusé"
        }
        return candidate
    }

    suspend fun exists(virtualPath: String): Boolean = withContext(Dispatchers.IO) {
        runCatching { toPhysicalFile(virtualPath).exists() }.getOrDefault(false)
    }

    suspend fun isDirectory(virtualPath: String): Boolean = withContext(Dispatchers.IO) {
        runCatching { toPhysicalFile(virtualPath).isDirectory }.getOrDefault(false)
    }

    suspend fun listDirectory(virtualPath: String, showHidden: Boolean = false): List<LinuxFileNode> =
        withContext(Dispatchers.IO) {
            val dir = toPhysicalFile(virtualPath)
            if (!dir.exists() || !dir.isDirectory) return@withContext emptyList()
            dir.listFiles().orEmpty()
                .filter { showHidden || !it.name.startsWith(".") }
                .map { file ->
                    val childVirtual = if (virtualPath == "/") "/${file.name}" else "${virtualPath.trimEnd('/')}/${file.name}"
                    toNode(file, childVirtual)
                }
                .sortedWith(compareByDescending<LinuxFileNode> { it.isDirectory }.thenBy { it.name.lowercase() })
        }

    suspend fun getNode(virtualPath: String): LinuxFileNode? = withContext(Dispatchers.IO) {
        runCatching {
            val file = toPhysicalFile(virtualPath)
            if (!file.exists()) null else toNode(file, virtualPath)
        }.getOrNull()
    }

    suspend fun readTextFile(virtualPath: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val file = toPhysicalFile(virtualPath)
            require(file.exists()) { "Fichier introuvable : $virtualPath" }
            require(file.isFile) { "Impossible de lire un répertoire comme un fichier : $virtualPath" }
            file.readText()
        }
    }

    suspend fun writeTextFile(virtualPath: String, content: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val file = toPhysicalFile(virtualPath)
            file.parentFile?.mkdirs()
            file.writeText(content)
            bumpRevision()
        }
    }

    suspend fun createDirectory(virtualPath: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = toPhysicalFile(virtualPath)
            require(!dir.exists()) { "Le dossier existe déjà : $virtualPath" }
            check(dir.mkdirs()) { "Impossible de créer le dossier : $virtualPath" }
            bumpRevision()
        }
    }

    suspend fun createEmptyFile(virtualPath: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val file = toPhysicalFile(virtualPath)
            file.parentFile?.mkdirs()
            if (!file.exists()) {
                check(file.createNewFile()) { "Impossible de créer le fichier : $virtualPath" }
            }
            bumpRevision()
        }
    }

    suspend fun renameNode(virtualPath: String, newName: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanName = newName.trim().replace("/", "")
            require(cleanName.isNotEmpty()) { "Le nom ne peut pas être vide" }
            val source = toPhysicalFile(virtualPath)
            require(source.exists()) { "Élément introuvable" }
            val parentVirtual = virtualPath.substringBeforeLast('/', "").ifEmpty { "/" }
            val targetVirtual = if (parentVirtual == "/") "/$cleanName" else "$parentVirtual/$cleanName"
            val target = toPhysicalFile(targetVirtual)
            require(!target.exists()) { "Un élément porte déjà ce nom" }
            check(source.renameTo(target)) { "Échec du renommage" }
            bumpRevision()
            targetVirtual
        }
    }

    suspend fun copyNode(sourceVirtual: String, destDirVirtual: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val source = toPhysicalFile(sourceVirtual)
            val destDir = toPhysicalFile(destDirVirtual)
            require(source.exists()) { "Source introuvable" }
            require(destDir.isDirectory) { "La destination doit être un dossier" }
            var target = File(destDir, source.name)
            if (target.exists()) {
                val base = source.nameWithoutExtension
                val ext = if (source.extension.isNotEmpty()) ".${source.extension}" else ""
                target = File(destDir, "${base}_copie$ext")
            }
            if (source.isDirectory) {
                source.copyRecursively(target, overwrite = false)
            } else {
                source.copyTo(target, overwrite = false)
            }
            bumpRevision()
        }
    }

    suspend fun moveNode(sourceVirtual: String, destVirtual: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val source = toPhysicalFile(sourceVirtual)
            val dest = toPhysicalFile(destVirtual)
            require(source.exists()) { "Source introuvable" }
            val target = if (dest.isDirectory) File(dest, source.name) else dest
            target.parentFile?.mkdirs()
            if (!source.renameTo(target)) {
                if (source.isDirectory) {
                    source.copyRecursively(target, overwrite = true)
                    source.deleteRecursively()
                } else {
                    source.copyTo(target, overwrite = true)
                    source.delete()
                }
            }
            bumpRevision()
        }
    }

    suspend fun deleteNode(virtualPath: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(virtualPath != "/" && virtualPath != "/home") {
                "Suppression d'un répertoire système critique bloquée"
            }
            val target = toPhysicalFile(virtualPath)
            require(target.exists()) { "Élément introuvable : $virtualPath" }
            val deleted = if (target.isDirectory) target.deleteRecursively() else target.delete()
            check(deleted) { "Échec de suppression : $virtualPath" }
            bumpRevision()
        }
    }

    suspend fun compressToZip(sourceVirtualPath: String, destZipVirtualPath: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val source = toPhysicalFile(sourceVirtualPath)
                val destZip = toPhysicalFile(destZipVirtualPath)
                require(source.exists()) { "Source introuvable : $sourceVirtualPath" }
                destZip.parentFile?.mkdirs()
                ZipOutputStream(FileOutputStream(destZip)).use { zos ->
                    if (source.isDirectory) {
                        source.walkTopDown().forEach { file ->
                            if (file.isFile) {
                                val entryName = source.name + "/" + file.relativeTo(source).path.replace(File.separatorChar, '/')
                                zos.putNextEntry(ZipEntry(entryName))
                                FileInputStream(file).use { it.copyTo(zos) }
                                zos.closeEntry()
                            }
                        }
                    } else {
                        zos.putNextEntry(ZipEntry(source.name))
                        FileInputStream(source).use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
                bumpRevision()
            }
        }

    suspend fun extractZip(zipVirtualPath: String, destDirVirtualPath: String): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val zipFile = toPhysicalFile(zipVirtualPath)
                val destDir = toPhysicalFile(destDirVirtualPath)
                require(zipFile.exists() && zipFile.isFile) { "Archive introuvable : $zipVirtualPath" }
                destDir.mkdirs()
                val canonicalDest = destDir.canonicalPath
                var count = 0
                ZipInputStream(FileInputStream(zipFile)).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val outFile = File(destDir, entry.name)
                        require(outFile.canonicalPath.startsWith("$canonicalDest${File.separator}")) {
                            "Entrée d'archive invalide : ${entry.name}"
                        }
                        if (entry.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                            count++
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
                bumpRevision()
                count
            }
        }

    suspend fun getDirectorySizeBytes(virtualPath: String): Long = withContext(Dispatchers.IO) {
        runCatching {
            val dir = toPhysicalFile(virtualPath)
            if (!dir.exists()) 0L
            else dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }.getOrDefault(0L)
    }

    suspend fun searchNodes(startVirtualPath: String, query: String): List<LinuxFileNode> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext emptyList()
            val start = toPhysicalFile(startVirtualPath)
            if (!start.exists()) return@withContext emptyList()
            val needle = query.lowercase()
            val results = mutableListOf<LinuxFileNode>()
            start.walkTopDown()
                .maxDepth(6)
                .filter { it != rootDir && it.name.lowercase().contains(needle) }
                .take(80)
                .forEach { file ->
                    val rel = file.relativeTo(rootDir).path.replace(File.separatorChar, '/')
                    results.add(toNode(file, "/$rel"))
                }
            results
        }

    private fun toNode(file: File, virtualPath: String): LinuxFileNode {
        val perms = if (file.isDirectory) {
            "drwxr-xr-x"
        } else if (file.name.endsWith(".sh")) {
            "-rwxr-xr-x"
        } else {
            "-rw-r--r--"
        }
        return LinuxFileNode(
            name = file.name.ifEmpty { "/" },
            virtualPath = virtualPath,
            isDirectory = file.isDirectory,
            sizeBytes = if (file.isDirectory) (file.listFiles()?.size?.toLong() ?: 0L) else file.length(),
            lastModifiedMs = file.lastModified(),
            permissions = perms
        )
    }

    fun notifyExternalChange() {
        bumpRevision()
    }

    private fun bumpRevision() {
        _fsRevision.value = _fsRevision.value + 1L
    }

    companion object {
        fun sanitizeUsername(username: String): String {
            val cleaned = username.lowercase().replace(Regex("[^a-z0-9_-]"), "")
            return cleaned.ifBlank { ShellIdentity.DEFAULT_USERNAME }
        }
    }
}
