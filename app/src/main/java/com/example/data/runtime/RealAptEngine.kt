package com.example.data.runtime

import android.system.Os
import androidx.room.withTransaction
import com.example.data.db.AptPackageEntity
import com.example.data.db.MintDatabase
import com.github.luben.zstd.ZstdInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.ar.ArArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

data class AptSyncStatus(
    val isSyncing: Boolean = false,
    val progressLabel: String = "",
    val lastError: String? = null,
    val lastSyncedAtMs: Long? = null
)

class RealAptEngine(
    private val db: MintDatabase,
    private val rootfs: DebianRootfsRepository
) {
    private val aptDao = db.aptPackageDao()

    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _syncStatus = MutableStateFlow(AptSyncStatus())
    val syncStatus: StateFlow<AptSyncStatus> = _syncStatus.asStateFlow()

    private data class RepoTarget(
        val component: String,
        val suite: String,
        val url: String,
        val listFileName: String
    )

    private val repoTargets = listOf(
        RepoTarget(
            component = "main",
            suite = "bookworm",
            url = "$DEBIAN_MIRROR/dists/bookworm/main/binary-arm64/Packages.gz",
            listFileName = "deb.debian.org_debian_dists_bookworm_main_binary-arm64_Packages"
        ),
        RepoTarget(
            component = "contrib",
            suite = "bookworm",
            url = "$DEBIAN_MIRROR/dists/bookworm/contrib/binary-arm64/Packages.gz",
            listFileName = "deb.debian.org_debian_dists_bookworm_contrib_binary-arm64_Packages"
        ),
        RepoTarget(
            component = "non-free",
            suite = "bookworm",
            url = "$DEBIAN_MIRROR/dists/bookworm/non-free/binary-arm64/Packages.gz",
            listFileName = "deb.debian.org_debian_dists_bookworm_non-free_binary-arm64_Packages"
        ),
        RepoTarget(
            component = "updates",
            suite = "bookworm-updates",
            url = "$DEBIAN_MIRROR/dists/bookworm-updates/main/binary-arm64/Packages.gz",
            listFileName = "deb.debian.org_debian_dists_bookworm-updates_main_binary-arm64_Packages"
        )
    )

    suspend fun syncRepositories(
        onLog: suspend (String) -> Unit = {}
    ): Result<Int> = withContext(Dispatchers.IO) {
        if (_syncStatus.value.isSyncing) {
            return@withContext Result.failure(IllegalStateException("Synchronisation APT déjà en cours"))
        }
        _syncStatus.value = AptSyncStatus(isSyncing = true, progressLabel = "Connexion à deb.debian.org...")

        try {
            val installedByName = aptDao.getInstalledOnce().associateBy { it.packageName }
            val listsDir = File(rootfs.physicalRootPath, "var/lib/apt/lists").apply { mkdirs() }
            var totalIndexed = 0

            val parsedPackages = mutableMapOf<String, AptPackageEntity>()

            for ((idx, target) in repoTargets.withIndex()) {
                val label = "Téléchargement ${target.suite}/${target.component} [arm64]..."
                _syncStatus.value = _syncStatus.value.copy(progressLabel = label)
                onLog("Réception :${idx + 1} ${target.url}")

                val req = Request.Builder().url(target.url).header("User-Agent", "MintMobile-APT/1.0").build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val errMsg = "HTTP ${resp.code} ${resp.message} sur ${target.url}"
                        onLog("Err:${idx + 1} $errMsg")
                        if (target.component == "main") {
                            throw IllegalStateException(errMsg)
                        }
                        return@use
                    }
                    val body = resp.body ?: throw IllegalStateException("Réponse vide pour ${target.url}")
                    val tempGz = File(listsDir, "${target.listFileName}.gz.tmp")
                    body.byteStream().use { input ->
                        FileOutputStream(tempGz).use { output ->
                            input.copyTo(output)
                        }
                    }
                    val kb = (tempGz.length() / 1024L).coerceAtLeast(1L)
                    onLog("Atteint :${idx + 1} ${target.suite}/${target.component} arm64 Packages [$kb ko]")
                    _syncStatus.value = _syncStatus.value.copy(
                        progressLabel = "Indexation ${target.suite}/${target.component} ($kb ko)..."
                    )

                    GZIPInputStream(BufferedInputStream(FileInputStream(tempGz))).use { gz ->
                        parsePackagesStream(gz, target.component, installedByName) { batch ->
                            batch.forEach { pkg ->
                                parsedPackages[pkg.packageName] = pkg
                            }
                        }
                    }
                    tempGz.renameTo(File(listsDir, "${target.listFileName}.gz"))
                }
            }

            onLog("Lecture des listes de paquets... (${parsedPackages.size} paquets)")
            _syncStatus.value = _syncStatus.value.copy(
                progressLabel = "Enregistrement SQLite de ${parsedPackages.size} paquets..."
            )

            val allList = parsedPackages.values.toList()
            db.withTransaction {
                aptDao.clearNonInstalledCatalog()
                allList.chunked(800).forEach { chunk ->
                    aptDao.insertAll(chunk)
                }
            }
            totalIndexed = allList.size
            val upgradable = aptDao.getUpgradableOnce().size
            onLog("Lecture des informations d'état... Fait")
            onLog("$totalIndexed paquets Debian Bookworm ARM64 indexés. $upgradable mise(s) à jour disponible(s).")

            _syncStatus.value = AptSyncStatus(
                isSyncing = false,
                progressLabel = "$totalIndexed paquets indexés",
                lastError = null,
                lastSyncedAtMs = System.currentTimeMillis()
            )
            rootfs.notifyExternalChange()
            Result.success(totalIndexed)
        } catch (t: Throwable) {
            val msg = t.message ?: t.javaClass.simpleName
            onLog("E: Échec de synchronisation APT : $msg")
            _syncStatus.value = _syncStatus.value.copy(
                isSyncing = false,
                progressLabel = "",
                lastError = msg
            )
            Result.failure(t)
        }
    }

    suspend fun installPackage(
        packageName: String,
        resolveDeps: Boolean = true,
        visited: MutableSet<String> = mutableSetOf(),
        onLog: suspend (String) -> Unit = {}
    ): Result<AptPackageEntity> = withContext(Dispatchers.IO) {
        if (!visited.add(packageName)) {
            val existing = aptDao.getPackage(packageName)
            return@withContext if (existing != null) Result.success(existing)
            else Result.failure(IllegalStateException("Dépendance circulaire sur $packageName"))
        }

        val pkg = aptDao.getPackage(packageName)
            ?: return@withContext Result.failure(IllegalStateException("E: Impossible de trouver le paquet $packageName (lancez 'apt update')"))

        if (pkg.installed && pkg.installedVersion == pkg.version) {
            onLog("$packageName est déjà la version la plus récente (${pkg.version}).")
            return@withContext Result.success(pkg)
        }

        if (pkg.filename.isBlank()) {
            return@withContext Result.failure(IllegalStateException("E: Le paquet $packageName n'a pas d'URL .deb dans les dépôts"))
        }

        if (resolveDeps && pkg.depends.isNotBlank()) {
            val missingQueue = ArrayDeque<String>()
            val queuedNames = mutableSetOf(packageName)
            parsePrimaryDependencies(pkg.depends).forEach { dep ->
                if (queuedNames.add(dep)) missingQueue.addLast(dep)
            }
            val resolvedToInstall = mutableListOf<String>()
            while (missingQueue.isNotEmpty() && resolvedToInstall.size < 25) {
                val depName = missingQueue.removeFirst()
                if (visited.contains(depName)) continue
                val depPkg = aptDao.getPackage(depName) ?: continue
                if (!depPkg.installed && depPkg.filename.isNotBlank()) {
                    resolvedToInstall += depName
                    parsePrimaryDependencies(depPkg.depends).forEach { transitive ->
                        if (queuedNames.add(transitive)) missingQueue.addLast(transitive)
                    }
                }
            }
            if (resolvedToInstall.isNotEmpty()) {
                onLog("Paquets supplémentaires installés (dépendances : ${resolvedToInstall.size}) : ${resolvedToInstall.joinToString(" ")}")
                for (dep in resolvedToInstall) {
                    installPackage(dep, resolveDeps = false, visited = visited, onLog = onLog)
                }
            }
        }

        val debUrl = "$DEBIAN_MIRROR/${pkg.filename}"
        val archivesDir = File(rootfs.physicalRootPath, "var/cache/apt/archives").apply { mkdirs() }
        val localDeb = File(archivesDir, pkg.filename.substringAfterLast('/'))

        onLog("Réception de:$debUrl [${formatBytes(pkg.downloadSizeBytes)}]")
        val req = Request.Builder().url(debUrl).header("User-Agent", "MintMobile-APT/1.0").build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                return@withContext Result.failure(IllegalStateException("E: Erreur HTTP ${resp.code} lors du téléchargement de $debUrl"))
            }
            val body = resp.body ?: return@withContext Result.failure(IllegalStateException("E: Corps HTTP vide"))
            body.byteStream().use { input ->
                FileOutputStream(localDeb).use { output ->
                    input.copyTo(output)
                }
            }
        }

        if (pkg.sha256.isNotBlank()) {
            val actualHash = sha256Hex(localDeb)
            if (!actualHash.equals(pkg.sha256, ignoreCase = true)) {
                localDeb.delete()
                return@withContext Result.failure(
                    IllegalStateException("E: Somme de contrôle SHA256 invalide pour ${localDeb.name} (attendu ${pkg.sha256.take(12)}, reçu ${actualHash.take(12)})")
                )
            }
            onLog("Vérification SHA256 OK (${actualHash.take(12)}...)")
        }

        installDebFile(localDeb, pkg, onLog)
    }

    suspend fun installLocalDeb(
        debFile: File,
        onLog: suspend (String) -> Unit = {}
    ): Result<AptPackageEntity> = withContext(Dispatchers.IO) {
        if (!debFile.exists() || !debFile.isFile) {
            return@withContext Result.failure(IllegalArgumentException("dpkg: fichier introuvable : ${debFile.absolutePath}"))
        }
        installDebFile(debFile, existingPkg = null, onLog = onLog)
    }

    private suspend fun installDebFile(
        debFile: File,
        existingPkg: AptPackageEntity?,
        onLog: suspend (String) -> Unit
    ): Result<AptPackageEntity> {
        return runCatching {
            var controlText = ""
            val extractedPaths = mutableListOf<String>()
            val rootFile = File(rootfs.physicalRootPath)
            val canonicalRoot = rootFile.canonicalPath

            ArArchiveInputStream(BufferedInputStream(FileInputStream(debFile))).use { ar ->
                var arEntry = ar.nextEntry
                while (arEntry != null) {
                    val entryName = arEntry.name.trim()
                    when {
                        entryName.startsWith("control.tar") -> {
                            val bytes = ar.readBytes()
                            controlText = extractControlText(entryName, bytes)
                        }
                        entryName.startsWith("data.tar") -> {
                            val bytes = ar.readBytes()
                            onLog("Dépaquetage de ${debFile.name}...")
                            extractDataTar(entryName, bytes, rootFile, canonicalRoot, extractedPaths)
                        }
                    }
                    arEntry = ar.nextEntry
                }
            }

            val controlFields = parseControlFields(controlText)
            val pkgName = controlFields["package"] ?: existingPkg?.packageName
                ?: debFile.name.substringBefore('_').substringBefore(".deb").lowercase()
            val version = controlFields["version"] ?: existingPkg?.version ?: "1.0"
            val arch = controlFields["architecture"] ?: existingPkg?.architecture ?: "arm64"
            val section = controlFields["section"] ?: existingPkg?.section ?: "utils"
            val desc = controlFields["description"] ?: existingPkg?.description ?: "Paquet Debian installé localement"
            val maintainer = controlFields["maintainer"] ?: existingPkg?.maintainer ?: ""
            val depends = controlFields["depends"] ?: existingPkg?.depends ?: ""
            val installedSizeKb = controlFields["installed-size"]?.toLongOrNull() ?: existingPkg?.installedSizeKb ?: (debFile.length() / 1024L)

            val infoDir = File(rootFile, "var/lib/dpkg/info").apply { mkdirs() }
            File(infoDir, "$pkgName.list").writeText(extractedPaths.joinToString("\n"))
            if (controlText.isNotBlank()) {
                File(infoDir, "$pkgName.control").writeText(controlText)
            }

            val updatedEntity = AptPackageEntity(
                packageName = pkgName,
                version = existingPkg?.version ?: version,
                architecture = arch,
                section = section,
                description = desc,
                maintainer = maintainer,
                installedSizeKb = installedSizeKb,
                downloadSizeBytes = existingPkg?.downloadSizeBytes ?: debFile.length(),
                filename = existingPkg?.filename ?: "",
                sha256 = existingPkg?.sha256 ?: sha256Hex(debFile),
                depends = depends,
                repoComponent = existingPkg?.repoComponent ?: "local-deb",
                installed = true,
                installedVersion = version,
                installedFilesCount = extractedPaths.size,
                updatedAtMs = System.currentTimeMillis()
            )
            aptDao.insertOne(updatedEntity)
            rebuildDpkgStatusFile()
            rootfs.notifyExternalChange()

            onLog("Paramétrage de $pkgName ($version) [${extractedPaths.size} fichier(s) extraits]...")
            updatedEntity
        }
    }

    suspend fun removePackage(
        packageName: String,
        onLog: suspend (String) -> Unit = {}
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val pkg = aptDao.getPackage(packageName)
                ?: throw IllegalArgumentException("E: Paquet '$packageName' introuvable")
            if (!pkg.installed) {
                throw IllegalStateException("Le paquet '$packageName' n'est pas installé")
            }

            val rootFile = File(rootfs.physicalRootPath)
            val listFile = File(rootFile, "var/lib/dpkg/info/$packageName.list")
            var removedCount = 0
            if (listFile.exists()) {
                val paths = listFile.readLines().filter { it.isNotBlank() }.sortedByDescending { it.length }
                for (relPath in paths) {
                    val target = File(rootFile, relPath.trimStart('/'))
                    if (target.exists() && target.isFile) {
                        if (target.delete()) removedCount++
                    }
                }
                listFile.delete()
            }
            File(rootFile, "var/lib/dpkg/info/$packageName.control").delete()

            aptDao.updateInstallState(
                name = packageName,
                installed = false,
                installedVersion = null,
                filesCount = 0
            )
            rebuildDpkgStatusFile()
            rootfs.notifyExternalChange()
            onLog("Suppression de $packageName ($removedCount fichier(s) supprimé(s)).")
        }
    }

    suspend fun upgradeAll(onLog: suspend (String) -> Unit = {}): Result<Int> = withContext(Dispatchers.IO) {
        val upgradable = aptDao.getUpgradableOnce()
        if (upgradable.isEmpty()) {
            onLog("0 mis à jour, 0 nouvellement installés, 0 à enlever.")
            return@withContext Result.success(0)
        }
        var upgraded = 0
        for (pkg in upgradable) {
            val res = installPackage(pkg.packageName, resolveDeps = true, onLog = onLog)
            if (res.isSuccess) upgraded++
        }
        Result.success(upgraded)
    }

    private suspend fun rebuildDpkgStatusFile() {
        val installed = aptDao.getInstalledOnce()
        val sb = StringBuilder()
        for (pkg in installed) {
            sb.append("Package: ").append(pkg.packageName).append('\n')
            sb.append("Status: install ok installed\n")
            sb.append("Architecture: ").append(pkg.architecture).append('\n')
            sb.append("Version: ").append(pkg.installedVersion ?: pkg.version).append('\n')
            if (pkg.maintainer.isNotBlank()) sb.append("Maintainer: ").append(pkg.maintainer).append('\n')
            if (pkg.depends.isNotBlank()) sb.append("Depends: ").append(pkg.depends).append('\n')
            sb.append("Description: ").append(pkg.description.lineSequence().firstOrNull() ?: pkg.packageName).append("\n\n")
        }
        File(rootfs.physicalRootPath, "var/lib/dpkg/status").writeText(sb.toString())
    }

    private fun openTarStreamForEntry(entryName: String, rawBytes: ByteArray): TarArchiveInputStream {
        val bais = ByteArrayInputStream(rawBytes)
        val decompressed: InputStream = when {
            entryName.endsWith(".gz") -> GzipCompressorInputStream(bais)
            entryName.endsWith(".xz") -> XZCompressorInputStream(bais)
            entryName.endsWith(".zst") -> ZstdInputStream(bais)
            else -> bais
        }
        return TarArchiveInputStream(BufferedInputStream(decompressed))
    }

    private fun extractControlText(entryName: String, bytes: ByteArray): String {
        openTarStreamForEntry(entryName, bytes).use { tar ->
            var entry: TarArchiveEntry? = tar.nextEntry
            while (entry != null) {
                val clean = entry.name.trimStart('.', '/')
                if (clean == "control" && !entry.isDirectory) {
                    return tar.readBytes().toString(Charsets.UTF_8)
                }
                entry = tar.nextEntry
            }
        }
        return ""
    }

    private fun extractDataTar(
        entryName: String,
        bytes: ByteArray,
        rootFile: File,
        canonicalRoot: String,
        extractedPaths: MutableList<String>
    ) {
        val pendingSymlinks = mutableListOf<Pair<File, String>>()
        openTarStreamForEntry(entryName, bytes).use { tar ->
            var entry: TarArchiveEntry? = tar.nextEntry
            while (entry != null) {
                val rel = entry.name.trimStart('.', '/')
                if (rel.isNotEmpty()) {
                    val outFile = File(rootFile, rel)
                    val canonicalTarget = outFile.canonicalPath
                    if (canonicalTarget == canonicalRoot || canonicalTarget.startsWith("$canonicalRoot${File.separator}")) {
                        when {
                            entry.isDirectory -> {
                                outFile.mkdirs()
                            }
                            entry.isSymbolicLink -> {
                                outFile.parentFile?.mkdirs()
                                pendingSymlinks += outFile to entry.linkName
                                extractedPaths += "/$rel"
                            }
                            entry.isLink -> {
                                outFile.parentFile?.mkdirs()
                                val target = File(rootFile, entry.linkName.trimStart('.', '/'))
                                if (target.exists() && target.isFile) {
                                    target.copyTo(outFile, overwrite = true)
                                    extractedPaths += "/$rel"
                                }
                            }
                            else -> {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos ->
                                    tar.copyTo(fos)
                                }
                                if ((entry.mode and 0b001001001) != 0) {
                                    outFile.setExecutable(true, false)
                                }
                                extractedPaths += "/$rel"
                            }
                        }
                    }
                }
                entry = tar.nextEntry
            }
        }

        // Resolve symlinks after regular files are written
        for ((linkFile, linkTarget) in pendingSymlinks) {
            runCatching {
                if (linkFile.exists()) linkFile.delete()
                val effectiveTarget = if (linkTarget.startsWith("/")) {
                    File(rootFile, linkTarget.trimStart('/')).absolutePath
                } else {
                    linkTarget
                }
                Os.symlink(effectiveTarget, linkFile.absolutePath)
            }.onFailure {
                // Fallback if symlink fails in unit tests or restricted FS
                val resolvedTarget = if (linkTarget.startsWith("/")) {
                    File(rootFile, linkTarget.trimStart('/'))
                } else {
                    File(linkFile.parentFile, linkTarget)
                }
                if (resolvedTarget.exists() && resolvedTarget.isFile) {
                    runCatching { resolvedTarget.copyTo(linkFile, overwrite = true) }
                }
            }
        }
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            val buf = ByteArray(8192)
            var read = fis.read(buf)
            while (read != -1) {
                digest.update(buf, 0, read)
                read = fis.read(buf)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val DEBIAN_MIRROR = "https://deb.debian.org/debian"

        suspend fun parsePackagesStream(
            input: InputStream,
            repoComponent: String,
            installedMap: Map<String, AptPackageEntity>,
            onBatch: suspend (List<AptPackageEntity>) -> Unit
        ): Int {
            val reader = BufferedReader(InputStreamReader(input, Charsets.UTF_8))
            val batch = ArrayList<AptPackageEntity>(1000)
            val fields = HashMap<String, String>(16)
            var currentKey: String? = null
            val currentVal = StringBuilder()
            var total = 0

            suspend fun flushStanza() {
                currentKey?.let { key ->
                    fields[key] = currentVal.toString().trim()
                }
                currentKey = null
                currentVal.clear()

                val pkgName = fields["package"]
                val version = fields["version"]
                if (!pkgName.isNullOrBlank() && !version.isNullOrBlank()) {
                    val existing = installedMap[pkgName]
                    val entity = AptPackageEntity(
                        packageName = pkgName,
                        version = version,
                        architecture = fields["architecture"] ?: "arm64",
                        section = fields["section"]?.substringAfterLast('/') ?: "utils",
                        description = fields["description"] ?: "",
                        maintainer = fields["maintainer"] ?: "",
                        installedSizeKb = fields["installed-size"]?.toLongOrNull() ?: 0L,
                        downloadSizeBytes = fields["size"]?.toLongOrNull() ?: 0L,
                        filename = fields["filename"] ?: "",
                        sha256 = fields["sha256"] ?: "",
                        depends = fields["depends"] ?: "",
                        repoComponent = repoComponent,
                        installed = existing?.installed ?: false,
                        installedVersion = existing?.installedVersion,
                        installedFilesCount = existing?.installedFilesCount ?: 0
                    )
                    batch += entity
                    total++
                    if (batch.size >= 800) {
                        onBatch(batch.toList())
                        batch.clear()
                    }
                }
                fields.clear()
            }

            var line = reader.readLine()
            while (line != null) {
                if (line.isBlank()) {
                    flushStanza()
                } else if (line.startsWith(" ") || line.startsWith("\t")) {
                    if (currentKey != null) {
                        val trimmedCont = if (line.trim() == ".") "" else line.trim()
                        currentVal.append('\n').append(trimmedCont)
                    }
                } else {
                    currentKey?.let { key ->
                        fields[key] = currentVal.toString().trim()
                    }
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        currentKey = line.substring(0, colon).trim().lowercase()
                        currentVal.clear()
                        currentVal.append(line.substring(colon + 1).trim())
                    } else {
                        currentKey = null
                        currentVal.clear()
                    }
                }
                line = reader.readLine()
            }
            if (fields.isNotEmpty() || currentKey != null) {
                flushStanza()
            }
            if (batch.isNotEmpty()) {
                onBatch(batch.toList())
                batch.clear()
            }
            return total
        }

        fun parseControlFields(controlText: String): Map<String, String> {
            val map = HashMap<String, String>()
            var key: String? = null
            val sb = StringBuilder()
            for (line in controlText.lines()) {
                if (line.isBlank()) continue
                if (line.startsWith(" ") || line.startsWith("\t")) {
                    if (key != null) sb.append('\n').append(line.trim())
                } else {
                    key?.let { map[it] = sb.toString().trim() }
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        key = line.substring(0, colon).trim().lowercase()
                        sb.clear()
                        sb.append(line.substring(colon + 1).trim())
                    }
                }
            }
            key?.let { map[it] = sb.toString().trim() }
            return map
        }

        fun parsePrimaryDependencies(dependsField: String): List<String> {
            if (dependsField.isBlank()) return emptyList()
            return dependsField.split(',')
                .mapNotNull { clause ->
                    val firstAlt = clause.split('|').firstOrNull()?.trim() ?: return@mapNotNull null
                    val pkg = firstAlt.substringBefore('(').substringBefore(':').trim()
                    pkg.takeIf { it.isNotEmpty() }
                }
                .distinct()
        }

        fun formatBytes(bytes: Long): String {
            return when {
                bytes >= 1024 * 1024 -> "%.1f Mo".format(bytes / (1024.0 * 1024.0))
                bytes >= 1024 -> "%.1f ko".format(bytes / 1024.0)
                else -> "$bytes o"
            }
        }
    }
}
