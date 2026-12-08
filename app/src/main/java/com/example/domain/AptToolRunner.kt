package com.example.domain

import android.os.Build
import com.example.data.runtime.ShellIdentity
import com.example.data.runtime.DebianRootfsRepository
import com.example.data.runtime.MintRepository
import com.example.data.runtime.RealAptEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import com.github.luben.zstd.ZstdInputStream
import com.github.luben.zstd.ZstdOutputStream
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZInputStream
import org.tukaani.xz.XZOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ToolExecutionResult(
    val exitCode: Int,
    val stdout: String = "",
    val stderr: String = ""
)

class AptToolRunner(private val repository: MintRepository) {

    private val gitRunner = GitCliRunner(repository)
    val devToolsRunner = DevToolsRunner(repository)

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun supports(commandName: String): Boolean =
        commandName in SUPPORTED_COMMANDS || devToolsRunner.supports(commandName)

    suspend fun isCommandInstalled(commandName: String): Boolean = withContext(Dispatchers.IO) {
        if (commandName in BUILTIN_PREINSTALLED_COMMANDS) return@withContext true
        val mintRoot = repository.rootfs.physicalRootPath
        val binCandidates = listOf(
            File("$mintRoot/usr/local/bin/$commandName"),
            File("$mintRoot/usr/bin/$commandName"),
            File("$mintRoot/bin/$commandName"),
            File("$mintRoot/usr/sbin/$commandName"),
            File("$mintRoot/sbin/$commandName")
        )
        if (binCandidates.any { it.exists() }) return@withContext true

        val mappedPackage = COMMAND_TO_PACKAGE[commandName] ?: commandName
        val pkg = repository.getPackage(mappedPackage) ?: repository.getPackage(commandName)
        if (pkg?.installed == true) return@withContext true

        val listFile = File("$mintRoot/var/lib/dpkg/info/$mappedPackage.list")
        listFile.exists()
    }

    suspend fun execute(
        commandName: String,
        args: List<String>,
        cwd: File,
        stdinText: String,
        username: String
    ): ToolExecutionResult = withContext(Dispatchers.IO) {
        if (devToolsRunner.supports(commandName)) {
            return@withContext devToolsRunner.execute(commandName, args, cwd, stdinText, username)
        }
        when (commandName) {
            "git" -> gitRunner.execute(args, cwd, username)
            "tree" -> runTree(args, cwd, username)
            "curl" -> runCurl(args, cwd, stdinText, username)
            "wget" -> runWget(args, cwd, username)
            "file" -> runFile(args, cwd, username)
            "jq" -> runJq(args, cwd, stdinText, username)
            "unzip" -> runUnzip(args, cwd, username)
            "zip" -> runZip(args, cwd, username)
            "xz", "unxz" -> runXz(commandName == "unxz", args, cwd, username)
            "zstd", "unzstd" -> runZstd(commandName == "unzstd", args, cwd, username)
            "neofetch", "fastfetch", "screenfetch" -> runNeofetch(username)
            "which" -> runWhich(args)
            "whoami" -> ToolExecutionResult(0, "$username\n")
            "hostname" -> runHostname()
            "free" -> runFree(args)
            "uptime" -> runUptime()
            else -> ToolExecutionResult(127, stderr = "sh: $commandName: commande non prise en charge\n")
        }
    }

    // --- tree ---
    private suspend fun runTree(args: List<String>, cwd: File, username: String): ToolExecutionResult {
        var showHidden = false
        var dirsOnly = false
        var fullPath = false
        var showSize = false
        var humanSize = false
        var showPerms = false
        var noReport = false
        var dirsFirst = false
        var maxDepth = Int.MAX_VALUE
        val targetArgs = mutableListOf<String>()

        var i = 0
        while (i < args.size) {
            val arg = args[i]
            when {
                arg == "--help" -> return ToolExecutionResult(
                    0,
                    "usage: tree [-adfhpCs] [-L level] [--noreport] [--dirsfirst] [--version] [directory ...]\n"
                )
                arg == "--version" -> {
                    val ver = repository.getPackage("tree")?.installedVersion ?: "2.1.0"
                    return ToolExecutionResult(0, "tree v$ver (ShellDesk • rootfs)\n")
                }
                arg == "--noreport" -> noReport = true
                arg == "--dirsfirst" -> dirsFirst = true
                arg == "-L" -> {
                    val next = args.getOrNull(i + 1)?.toIntOrNull()
                        ?: return ToolExecutionResult(1, stderr = "tree: Invalid level, must be greater than 0.\n")
                    if (next <= 0) return ToolExecutionResult(1, stderr = "tree: Invalid level, must be greater than 0.\n")
                    maxDepth = next
                    i++
                }
                arg.startsWith("-L") && arg.length > 2 -> {
                    val lvl = arg.substring(2).toIntOrNull()
                        ?: return ToolExecutionResult(1, stderr = "tree: Invalid level.\n")
                    if (lvl <= 0) return ToolExecutionResult(1, stderr = "tree: Invalid level.\n")
                    maxDepth = lvl
                }
                arg.startsWith("-") && arg.length > 1 && !arg.startsWith("--") -> {
                    arg.substring(1).forEach { ch ->
                        when (ch) {
                            'a' -> showHidden = true
                            'd' -> dirsOnly = true
                            'f' -> fullPath = true
                            's' -> showSize = true
                            'h' -> {
                                showSize = true
                                humanSize = true
                            }
                            'p' -> showPerms = true
                            'C' -> Unit // plain text terminal doesn't render raw ANSI color codes
                            else -> return ToolExecutionResult(1, stderr = "tree: option invalide -- '$ch'\n")
                        }
                    }
                }
                else -> targetArgs += arg
            }
            i++
        }

        val roots = if (targetArgs.isEmpty()) listOf(".") else targetArgs
        val out = StringBuilder()
        val err = StringBuilder()
        var dirCount = 0
        var fileCount = 0
        var exitCode = 0

        for (targetStr in roots) {
            val targetFile = resolvePath(targetStr, cwd, username)
            if (!targetFile.exists()) {
                out.append(targetStr).append("  [error opening dir]\n")
                err.append("tree: '$targetStr': Aucun fichier ou dossier de ce type\n")
                exitCode = 2
                continue
            }
            out.append(targetStr).append('\n')
            if (!targetFile.isDirectory) {
                continue
            }

            val visitedDirs = HashSet<String>()
            runCatching { visitedDirs.add(targetFile.canonicalPath) }

            fun walk(dir: File, prefix: String, relPrefix: String, depth: Int) {
                if (depth > maxDepth) return
                val rawChildren = dir.listFiles()?.toList().orEmpty()
                    .filter { showHidden || !it.name.startsWith(".") }
                    .filter { !dirsOnly || it.isDirectory }
                val sorted = if (dirsFirst) {
                    rawChildren.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
                } else {
                    rawChildren.sortedBy { it.name.lowercase(Locale.ROOT) }
                }

                sorted.forEachIndexed { idx, child ->
                    val isLast = idx == sorted.lastIndex
                    val connector = if (isLast) "└── " else "├── "
                    val childRel = if (relPrefix == ".") "./${child.name}" else "${relPrefix.trimEnd('/')}/${child.name}"
                    val displayName = if (fullPath) childRel else child.name

                    val meta = buildString {
                        if (showPerms || showSize) {
                            append('[')
                            if (showPerms) {
                                val typeChar = if (child.isDirectory) 'd' else '-'
                                val r = if (child.canRead()) 'r' else '-'
                                val w = if (child.canWrite()) 'w' else '-'
                                val x = if (child.canExecute()) 'x' else '-'
                                append("$typeChar$r$w$x$r-$x$r-$x")
                            }
                            if (showSize) {
                                if (showPerms) append(' ')
                                val len = if (child.isDirectory) 4096L else child.length()
                                append(if (humanSize) formatHumanBytes(len) else len.toString().padStart(8))
                            }
                            append("]  ")
                        }
                    }

                    out.append(prefix).append(connector).append(meta).append(displayName).append('\n')

                    if (child.isDirectory) {
                        dirCount++
                        val canEnter = runCatching {
                            val canon = child.canonicalPath
                            val isSymlinkLoop = child.canonicalPath != child.absolutePath && !visitedDirs.add(canon)
                            !isSymlinkLoop && visitedDirs.add(canon)
                        }.getOrDefault(false)
                        if (canEnter && depth < maxDepth) {
                            val nextPrefix = prefix + if (isLast) "    " else "│   "
                            walk(child, nextPrefix, childRel, depth + 1)
                        }
                    } else {
                        fileCount++
                    }
                }
            }

            walk(targetFile, "", targetStr, 1)
        }

        if (!noReport) {
            out.append('\n')
            val dirWord = if (dirCount == 1) "directory" else "directories"
            if (dirsOnly) {
                out.append("$dirCount $dirWord\n")
            } else {
                val fileWord = if (fileCount == 1) "file" else "files"
                out.append("$dirCount $dirWord, $fileCount $fileWord\n")
            }
        }

        return ToolExecutionResult(exitCode, stdout = out.toString(), stderr = err.toString())
    }

    // --- curl ---
    private suspend fun runCurl(
        args: List<String>,
        cwd: File,
        stdinText: String,
        username: String
    ): ToolExecutionResult {
        if (args.isEmpty()) {
            return ToolExecutionResult(2, stderr = "curl: essayez 'curl --help' pour plus d'informations\n")
        }

        var method: String? = null
        val headers = mutableListOf<Pair<String, String>>()
        var bodyData: String? = null
        var headOnly = false
        var includeHeaders = false
        var silent = false
        var showError = false
        var verbose = false
        var failOnHttpError = false
        var followRedirects = true
        var outputPath: String? = null
        var remoteName = false
        var userAgent = "curl/7.88.1 (ShellDesk; Android aarch64)"
        var basicAuth: String? = null
        var urlArg: String? = null

        var i = 0
        while (i < args.size) {
            val arg = args[i]
            when {
                arg == "-h" || arg == "--help" -> return ToolExecutionResult(
                    0,
                    "Usage: curl [options...] <url>\n" +
                        " -d, --data <data>     HTTP POST data\n" +
                        " -f, --fail            Fail fast on HTTP errors\n" +
                        " -H, --header <header> Pass custom header(s) to server\n" +
                        " -I, --head            Show document info only\n" +
                        " -i, --include         Include response headers in output\n" +
                        " -L, --location        Follow redirects\n" +
                        " -o, --output <file>   Write to file instead of stdout\n" +
                        " -O, --remote-name     Write output to file named as remote file\n" +
                        " -s, --silent          Silent mode\n" +
                        " -S, --show-error      Show error even when -s is used\n" +
                        " -u, --user <user:pw>  Server user and password\n" +
                        " -A, --user-agent <ua> Send User-Agent\n" +
                        " -v, --verbose         Make the operation more talkative\n" +
                        " -X, --request <cmd>   Specify request method\n"
                )
                arg == "-V" || arg == "--version" -> {
                    val ver = repository.getPackage("curl")?.installedVersion ?: "7.88.1"
                    return ToolExecutionResult(
                        0,
                        "curl $ver (aarch64-unknown-linux-gnu) OkHttp/Android\nProtocols: http https\n"
                    )
                }
                arg == "-X" || arg == "--request" -> {
                    method = args.getOrNull(++i)?.uppercase(Locale.ROOT)
                        ?: return ToolExecutionResult(2, stderr = "curl: option $arg requiert un paramètre\n")
                }
                arg.startsWith("-X") && arg.length > 2 -> method = arg.substring(2).uppercase(Locale.ROOT)
                arg == "-H" || arg == "--header" -> {
                    val h = args.getOrNull(++i)
                        ?: return ToolExecutionResult(2, stderr = "curl: option $arg requiert un paramètre\n")
                    val colon = h.indexOf(':')
                    if (colon > 0) {
                        headers += h.substring(0, colon).trim() to h.substring(colon + 1).trim()
                    }
                }
                arg == "-d" || arg == "--data" || arg == "--data-raw" || arg == "--data-binary" -> {
                    val raw = args.getOrNull(++i)
                        ?: return ToolExecutionResult(2, stderr = "curl: option $arg requiert un paramètre\n")
                    bodyData = if (raw == "@-") stdinText else if (raw.startsWith("@")) {
                        val f = resolvePath(raw.removePrefix("@"), cwd, username)
                        if (!f.exists()) return ToolExecutionResult(26, stderr = "curl: impossible de lire $raw\n")
                        f.readText()
                    } else raw
                }
                arg == "-o" || arg == "--output" -> {
                    outputPath = args.getOrNull(++i)
                        ?: return ToolExecutionResult(2, stderr = "curl: option $arg requiert un nom de fichier\n")
                }
                arg.startsWith("-o") && arg.length > 2 -> outputPath = arg.substring(2)
                arg == "-A" || arg == "--user-agent" -> {
                    userAgent = args.getOrNull(++i)
                        ?: return ToolExecutionResult(2, stderr = "curl: option $arg requiert un paramètre\n")
                }
                arg == "-u" || arg == "--user" -> {
                    basicAuth = args.getOrNull(++i)
                        ?: return ToolExecutionResult(2, stderr = "curl: option $arg requiert un paramètre\n")
                }
                arg == "--head" -> headOnly = true
                arg == "--include" -> includeHeaders = true
                arg == "--location" -> followRedirects = true
                arg == "--silent" -> silent = true
                arg == "--show-error" -> showError = true
                arg == "--verbose" -> verbose = true
                arg == "--fail" -> failOnHttpError = true
                arg == "--remote-name" -> remoteName = true
                arg == "--insecure" || arg == "--compressed" -> Unit
                arg.startsWith("-") && arg.length > 1 && !arg.startsWith("--") -> {
                    arg.substring(1).forEach { ch ->
                        when (ch) {
                            'I' -> headOnly = true
                            'i' -> includeHeaders = true
                            'L' -> followRedirects = true
                            's' -> silent = true
                            'S' -> showError = true
                            'v' -> verbose = true
                            'f' -> failOnHttpError = true
                            'O' -> remoteName = true
                            'k' -> Unit
                            else -> return ToolExecutionResult(2, stderr = "curl: option inconnue -$ch\n")
                        }
                    }
                }
                !arg.startsWith("-") -> urlArg = arg
                else -> return ToolExecutionResult(2, stderr = "curl: option inconnue $arg\n")
            }
            i++
        }

        val rawUrl = urlArg ?: return ToolExecutionResult(3, stderr = "curl: aucune URL spécifiée\n")
        val normalizedUrl = if (rawUrl.startsWith("http://", ignoreCase = true) || rawUrl.startsWith("https://", ignoreCase = true)) {
            rawUrl
        } else {
            "https://$rawUrl"
        }

        val finalMethod = when {
            headOnly -> "HEAD"
            method != null -> method
            bodyData != null -> "POST"
            else -> "GET"
        }

        val reqBuilder = try {
            Request.Builder().url(normalizedUrl)
        } catch (t: Throwable) {
            return ToolExecutionResult(3, stderr = "curl: (3) URL malformée: $rawUrl\n")
        }

        reqBuilder.header("User-Agent", userAgent)
        headers.forEach { (k, v) -> reqBuilder.addHeader(k, v) }
        basicAuth?.let { auth ->
            val u = auth.substringBefore(':')
            val p = if (auth.contains(':')) auth.substringAfter(':') else ""
            reqBuilder.header("Authorization", Credentials.basic(u, p))
        }

        val contentType = headers.firstOrNull { it.first.equals("Content-Type", ignoreCase = true) }?.second
            ?: "application/x-www-form-urlencoded"
        val reqBody = when {
            finalMethod == "GET" || finalMethod == "HEAD" -> null
            bodyData != null -> bodyData.toRequestBody(contentType.toMediaTypeOrNull())
            finalMethod == "POST" || finalMethod == "PUT" || finalMethod == "PATCH" ->
                ByteArray(0).toRequestBody(null)
            else -> null
        }
        reqBuilder.method(finalMethod, reqBody)

        val effectiveClient = if (followRedirects) {
            httpClient
        } else {
            httpClient.newBuilder().followRedirects(false).followSslRedirects(false).build()
        }

        val stdoutBuf = StringBuilder()
        val stderrBuf = StringBuilder()

        return try {
            val request = reqBuilder.build()
            if (verbose) {
                stderrBuf.append("> ${request.method} ${request.url.encodedPath} HTTP/1.1\n")
                stderrBuf.append("> Host: ${request.url.host}\n")
                request.headers.forEach { (k, v) -> stderrBuf.append("> $k: $v\n") }
                stderrBuf.append(">\n")
            }

            effectiveClient.newCall(request).execute().use { resp ->
                if (verbose) {
                    stderrBuf.append("< HTTP/1.1 ${resp.code} ${resp.message}\n")
                    resp.headers.forEach { (k, v) -> stderrBuf.append("< $k: $v\n") }
                    stderrBuf.append("<\n")
                }

                if (failOnHttpError && !resp.isSuccessful) {
                    if (!silent || showError) {
                        stderrBuf.append("curl: (22) The requested URL returned error: ${resp.code} ${resp.message}\n")
                    }
                    return ToolExecutionResult(22, stdout = stdoutBuf.toString(), stderr = stderrBuf.toString())
                }

                if (headOnly || includeHeaders) {
                    stdoutBuf.append("HTTP/1.1 ${resp.code} ${resp.message}\n")
                    resp.headers.forEach { (k, v) -> stdoutBuf.append("$k: $v\n") }
                    stdoutBuf.append('\n')
                }

                if (!headOnly) {
                    val bytes = resp.body?.bytes() ?: ByteArray(0)
                    val targetOutFile = when {
                        outputPath != null -> resolvePath(outputPath, cwd, username)
                        remoteName -> {
                            val name = request.url.pathSegments.lastOrNull()?.takeIf { it.isNotBlank() } ?: "index.html"
                            File(cwd, name)
                        }
                        else -> null
                    }

                    if (targetOutFile != null) {
                        targetOutFile.parentFile?.mkdirs()
                        FileOutputStream(targetOutFile).use { it.write(bytes) }
                        repository.rootfs.notifyExternalChange()
                        if (!silent) {
                            stderrBuf.append("Enregistré dans ${targetOutFile.name} (${RealAptEngine.formatBytes(bytes.size.toLong())})\n")
                        }
                    } else {
                        val hasBinary = bytes.take(512).any { b ->
                            val v = b.toInt() and 0xFF
                            v == 0 || (v < 0x20 && v != 9 && v != 10 && v != 13)
                        }
                        if (hasBinary) {
                            stderrBuf.append("curl: sortie binaire (${bytes.size} octets) — utilisez '-o fichier' ou '-O' pour enregistrer.\n")
                            return ToolExecutionResult(0, stdout = stdoutBuf.toString(), stderr = stderrBuf.toString())
                        } else {
                            val text = bytes.toString(Charsets.UTF_8)
                            stdoutBuf.append(text)
                            if (text.isNotEmpty() && !text.endsWith('\n')) stdoutBuf.append('\n')
                        }
                    }
                }
                ToolExecutionResult(0, stdout = stdoutBuf.toString(), stderr = stderrBuf.toString())
            }
        } catch (t: java.net.UnknownHostException) {
            if (!silent || showError) stderrBuf.append("curl: (6) Could not resolve host: ${t.message}\n")
            ToolExecutionResult(6, stderr = stderrBuf.toString())
        } catch (t: Throwable) {
            if (!silent || showError) stderrBuf.append("curl: (7) ${t.message ?: t.javaClass.simpleName}\n")
            ToolExecutionResult(7, stderr = stderrBuf.toString())
        }
    }

    // --- wget ---
    private suspend fun runWget(args: List<String>, cwd: File, username: String): ToolExecutionResult {
        if (args.isEmpty() || args.contains("--help") || args.contains("-h")) {
            return ToolExecutionResult(0, "Usage: wget [-q] [-S] [--spider] [-O FILE] [-P DIR] URL\n")
        }
        if (args.contains("--version") || args.contains("-V")) {
            val ver = repository.getPackage("wget")?.installedVersion ?: "1.21.3"
            return ToolExecutionResult(0, "GNU Wget $ver (ShellDesk)\n")
        }

        var quiet = false
        var showHeaders = false
        var spider = false
        var outFileArg: String? = null
        var prefixDirArg: String? = null
        var urlArg: String? = null

        var i = 0
        while (i < args.size) {
            when (val arg = args[i]) {
                "-q", "--quiet" -> quiet = true
                "-S", "--server-response" -> showHeaders = true
                "--spider" -> spider = true
                "-O", "--output-document" -> outFileArg = args.getOrNull(++i)
                "-P", "--directory-prefix" -> prefixDirArg = args.getOrNull(++i)
                else -> if (!arg.startsWith("-")) urlArg = arg
            }
            i++
        }

        val rawUrl = urlArg ?: return ToolExecutionResult(1, stderr = "wget: URL manquante\n")
        val url = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) rawUrl else "https://$rawUrl"

        return try {
            val req = Request.Builder().url(url).header("User-Agent", "Wget/1.21.3 (ShellDesk)").build()
            httpClient.newCall(req).execute().use { resp ->
                val info = StringBuilder()
                if (!quiet) info.append("--  $url\nRequête HTTP transmise, en attente de réponse... ${resp.code} ${resp.message}\n")
                if (showHeaders) {
                    resp.headers.forEach { (k, v) -> info.append("  $k: $v\n") }
                }
                if (!resp.isSuccessful) {
                    return ToolExecutionResult(8, stderr = info.append("ERREUR ${resp.code}: ${resp.message}\n").toString())
                }
                if (spider) {
                    return ToolExecutionResult(0, stderr = info.append("Le fichier distant existe.\n").toString())
                }

                val bytes = resp.body?.bytes() ?: ByteArray(0)
                if (outFileArg == "-") {
                    return ToolExecutionResult(0, stdout = bytes.toString(Charsets.UTF_8), stderr = info.toString())
                }

                val baseDir = prefixDirArg?.let { resolvePath(it, cwd, username) } ?: cwd
                baseDir.mkdirs()
                val targetFile = when {
                    outFileArg != null -> resolvePath(outFileArg, cwd, username)
                    else -> {
                        val lastSeg = req.url.pathSegments.lastOrNull()?.takeIf { it.isNotBlank() } ?: "index.html"
                        File(baseDir, lastSeg)
                    }
                }
                targetFile.parentFile?.mkdirs()
                FileOutputStream(targetFile).use { it.write(bytes) }
                repository.rootfs.notifyExternalChange()
                if (!quiet) {
                    info.append("Sauvegarde en : « ${targetFile.name} » (${RealAptEngine.formatBytes(bytes.size.toLong())})\n")
                }
                ToolExecutionResult(0, stdout = info.toString())
            }
        } catch (t: Throwable) {
            ToolExecutionResult(4, stderr = "wget: ${t.message ?: t.javaClass.simpleName}\n")
        }
    }

    // --- file ---
    private fun runFile(args: List<String>, cwd: File, username: String): ToolExecutionResult {
        val targets = args.filter { !it.startsWith("-") }
        if (targets.isEmpty()) return ToolExecutionResult(1, stderr = "Usage: file <fichier...>\n")

        val out = StringBuilder()
        var exit = 0
        for (arg in targets) {
            val f = resolvePath(arg, cwd, username)
            if (!f.exists()) {
                out.append("$arg: cannot open ($arg: No such file or directory)\n")
                exit = 1
                continue
            }
            val desc = when {
                f.isDirectory -> "directory"
                f.length() == 0L -> "empty"
                else -> detectFileMagic(f)
            }
            out.append("$arg: $desc\n")
        }
        return ToolExecutionResult(exit, stdout = out.toString())
    }

    private fun detectFileMagic(file: File): String {
        val header = ByteArray(512)
        val n = runCatching { FileInputStream(file).use { it.read(header) } }.getOrDefault(0)
        if (n <= 0) return "empty"
        val slice = header.copyOf(n)

        return when {
            n >= 4 && slice[0] == 0x7F.toByte() && slice[1] == 'E'.code.toByte() && slice[2] == 'L'.code.toByte() && slice[3] == 'F'.code.toByte() -> {
                val cls = if (n > 4 && slice[4].toInt() == 2) "64-bit" else "32-bit"
                val machine = if (n >= 20) ((slice[19].toInt() and 0xFF) shl 8) or (slice[18].toInt() and 0xFF) else 0
                val arch = when (machine) {
                    183 -> "ARM aarch64"
                    40 -> "ARM"
                    62 -> "x86-64"
                    else -> "machine $machine"
                }
                "ELF $cls LSB shared object, $arch"
            }
            n >= 8 && String(slice, 0, 7, Charsets.US_ASCII) == "!<arch>" -> "Debian binary package (format 2.0)"
            n >= 2 && slice[0] == '#'.code.toByte() && slice[1] == '!'.code.toByte() -> {
                val firstLine = String(slice, Charsets.UTF_8).lineSequence().firstOrNull().orEmpty()
                "POSIX shell script executable (${firstLine.removePrefix("#!").trim()})"
            }
            n >= 4 && slice[0] == 0x50.toByte() && slice[1] == 0x4B.toByte() && slice[2] == 0x03.toByte() && slice[3] == 0x04.toByte() -> "Zip archive data"
            n >= 2 && slice[0] == 0x1F.toByte() && slice[1] == 0x8B.toByte() -> "gzip compressed data"
            n >= 4 && slice[0] == 0x89.toByte() && slice[1] == 'P'.code.toByte() && slice[2] == 'N'.code.toByte() && slice[3] == 'G'.code.toByte() -> "PNG image data"
            n >= 3 && slice[0] == 0xFF.toByte() && slice[1] == 0xD8.toByte() && slice[2] == 0xFF.toByte() -> "JPEG image data"
            n >= 4 && String(slice, 0, 4, Charsets.US_ASCII) == "%PDF" -> "PDF document"
            else -> {
                val isText = slice.none { b ->
                    val v = b.toInt() and 0xFF
                    v == 0 || (v < 0x20 && v != 9 && v != 10 && v != 13)
                }
                if (isText) {
                    val text = String(slice, Charsets.UTF_8).trimStart()
                    when {
                        text.startsWith("{") || text.startsWith("[") -> "JSON data"
                        text.startsWith("<") -> "XML/HTML document text"
                        else -> "UTF-8 Unicode text"
                    }
                } else {
                    "data"
                }
            }
        }
    }

    // --- jq ---
    private fun runJq(args: List<String>, cwd: File, stdinText: String, username: String): ToolExecutionResult {
        var rawOutput = false
        var compact = false
        val positional = mutableListOf<String>()
        for (arg in args) {
            when (arg) {
                "-r", "--raw-output" -> rawOutput = true
                "-c", "--compact-output" -> compact = true
                "-h", "--help" -> return ToolExecutionResult(0, "Usage: jq [-r] [-c] [FILTER] [FILE]\n")
                else -> if (!arg.startsWith("-")) positional += arg
            }
        }
        val filter = positional.firstOrNull() ?: "."
        val filePath = positional.getOrNull(1)
        val rawJson = if (filePath != null) {
            val f = resolvePath(filePath, cwd, username)
            if (!f.exists()) return ToolExecutionResult(2, stderr = "jq: error: Could not open file $filePath\n")
            f.readText()
        } else {
            stdinText
        }
        if (rawJson.isBlank()) return ToolExecutionResult(0)

        return try {
            val parsed = JSONTokener(rawJson).nextValue()
            val selected = evaluateJqFilter(parsed, filter.trim())
            val outText = formatJqValue(selected, rawOutput, compact)
            ToolExecutionResult(0, stdout = "$outText\n")
        } catch (t: Throwable) {
            ToolExecutionResult(5, stderr = "jq: parse error: ${t.message}\n")
        }
    }

    private fun evaluateJqFilter(root: Any?, filter: String): Any? {
        if (filter == "." || filter.isEmpty()) return root
        if (filter == "keys") {
            return when (root) {
                is JSONObject -> JSONArray(root.keys().asSequence().toList().sorted())
                is JSONArray -> JSONArray((0 until root.length()).toList())
                else -> JSONArray()
            }
        }
        if (filter == "length") {
            return when (root) {
                is JSONObject -> root.length()
                is JSONArray -> root.length()
                is String -> root.length
                else -> 0
            }
        }
        var current: Any? = root
        val segments = filter.removePrefix(".").split('.').filter { it.isNotEmpty() }
        for (seg in segments) {
            val idxMatch = Regex("^(\\w*)\\[(\\d+)\\]$").matchEntire(seg)
            if (idxMatch != null) {
                val key = idxMatch.groupValues[1]
                val idx = idxMatch.groupValues[2].toInt()
                if (key.isNotEmpty() && current is JSONObject) {
                    current = current.opt(key)
                }
                current = if (current is JSONArray && idx in 0 until current.length()) current.get(idx) else JSONObject.NULL
            } else {
                current = if (current is JSONObject && current.has(seg)) current.get(seg) else JSONObject.NULL
            }
        }
        return current
    }

    private fun formatJqValue(value: Any?, raw: Boolean, compact: Boolean): String {
        val indent = if (compact) 0 else 2
        return when (value) {
            null, JSONObject.NULL -> "null"
            is JSONObject -> if (indent == 0) value.toString() else value.toString(indent)
            is JSONArray -> if (indent == 0) value.toString() else value.toString(indent)
            is String -> if (raw) value else JSONObject.quote(value)
            else -> value.toString()
        }
    }

    // --- zip / unzip ---
    private fun runUnzip(args: List<String>, cwd: File, username: String): ToolExecutionResult {
        var listOnly = false
        var destDirArg: String? = null
        var archiveArg: String? = null
        var i = 0
        while (i < args.size) {
            when (val a = args[i]) {
                "-l" -> listOnly = true
                "-d" -> destDirArg = args.getOrNull(++i)
                "-h", "--help" -> return ToolExecutionResult(0, "Usage: unzip [-l] [-d dir] archive.zip\n")
                else -> if (!a.startsWith("-") && archiveArg == null) archiveArg = a
            }
            i++
        }
        val zipPath = archiveArg ?: return ToolExecutionResult(1, stderr = "unzip: archive .zip requise\n")
        val zipFile = resolvePath(zipPath, cwd, username)
        if (!zipFile.exists()) return ToolExecutionResult(9, stderr = "unzip: impossible de trouver $zipPath\n")

        val destDir = destDirArg?.let { resolvePath(it, cwd, username) } ?: cwd
        destDir.mkdirs()
        val canonDest = destDir.canonicalPath
        val out = StringBuilder("Archive:  ${zipFile.name}\n")

        return try {
            ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (listOnly) {
                        out.append(String.format(Locale.US, "%9d  %s\n", entry.size.coerceAtLeast(0), entry.name))
                    } else {
                        val target = File(destDir, entry.name)
                        require(target.canonicalPath.startsWith("$canonDest${File.separator}")) {
                            "Entrée d'archive hors cible : ${entry.name}"
                        }
                        if (entry.isDirectory) {
                            target.mkdirs()
                        } else {
                            target.parentFile?.mkdirs()
                            FileOutputStream(target).use { zis.copyTo(it) }
                            out.append("  inflating: ${entry.name}\n")
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            if (!listOnly) repository.rootfs.notifyExternalChange()
            ToolExecutionResult(0, stdout = out.toString())
        } catch (t: Throwable) {
            ToolExecutionResult(2, stderr = "unzip: ${t.message}\n")
        }
    }

    private fun runZip(args: List<String>, cwd: File, username: String): ToolExecutionResult {
        val positional = args.filter { !it.startsWith("-") }
        if (positional.size < 2) {
            return ToolExecutionResult(1, stderr = "Usage: zip [-r] archive.zip fichiers...\n")
        }
        val archiveFile = resolvePath(positional[0], cwd, username)
        val inputs = positional.drop(1).map { resolvePath(it, cwd, username) }
        val out = StringBuilder()

        return try {
            archiveFile.parentFile?.mkdirs()
            ZipOutputStream(FileOutputStream(archiveFile)).use { zos ->
                for (src in inputs) {
                    if (!src.exists()) continue
                    if (src.isDirectory) {
                        src.walkTopDown().filter { it.isFile }.forEach { f ->
                            val rel = src.name + "/" + f.relativeTo(src).path.replace(File.separatorChar, '/')
                            zos.putNextEntry(ZipEntry(rel))
                            FileInputStream(f).use { it.copyTo(zos) }
                            zos.closeEntry()
                            out.append("  adding: $rel\n")
                        }
                    } else {
                        zos.putNextEntry(ZipEntry(src.name))
                        FileInputStream(src).use { it.copyTo(zos) }
                        zos.closeEntry()
                        out.append("  adding: ${src.name}\n")
                    }
                }
            }
            repository.rootfs.notifyExternalChange()
            ToolExecutionResult(0, stdout = out.toString())
        } catch (t: Throwable) {
            ToolExecutionResult(1, stderr = "zip: ${t.message}\n")
        }
    }

    // --- neofetch / fastfetch ---
    private suspend fun runNeofetch(username: String): ToolExecutionResult {
        val osRelease = File(repository.rootfs.physicalRootPath, "etc/os-release")
            .takeIf { it.exists() }?.readLines().orEmpty()
            .firstOrNull { it.startsWith("PRETTY_NAME=") }
            ?.removePrefix("PRETTY_NAME=")?.trim('"') ?: "ShellDesk Workspace (Debian Bookworm ARM64)"
        val host = File(repository.rootfs.physicalRootPath, "etc/hostname")
            .takeIf { it.exists() }?.readText()?.trim().orEmpty().ifEmpty { "shelldesk" }
        val kernel = System.getProperty("os.version") ?: "Linux"
        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"
        val pkgCount = repository.getInstalledPackagesOnce().size
        val memLines = runCatching { File("/proc/meminfo").readLines() }.getOrDefault(emptyList())
        val totalKb = memLines.firstOrNull { it.startsWith("MemTotal:") }?.replace(Regex("[^0-9]"), "")?.toLongOrNull() ?: 0L
        val availKb = memLines.firstOrNull { it.startsWith("MemAvailable:") }?.replace(Regex("[^0-9]"), "")?.toLongOrNull() ?: 0L
        val usedMb = ((totalKb - availKb).coerceAtLeast(0L)) / 1024L
        val totalMb = totalKb / 1024L

        val out = """
             /////////////                $username@$host
             //  ///////  //              --------------------------
             //  //   //  //              OS: $osRelease
             //  //   //  //              Host: ${Build.MANUFACTURER} ${Build.MODEL} ($abi)
             //  ///////  //              Kernel: $kernel
             //           //              Packages: $pkgCount (dpkg)
              ///////////                 Shell: /system/bin/sh
                                          Memory: ${usedMb}MiB / ${totalMb}MiB
        """.trimIndent() + "\n"
        return ToolExecutionResult(0, stdout = out)
    }

    // --- which / hostname / free / uptime ---
    private fun runWhich(args: List<String>): ToolExecutionResult {
        val targets = args.filter { !it.startsWith("-") }
        if (targets.isEmpty()) return ToolExecutionResult(1)
        val mintRoot = repository.rootfs.physicalRootPath
        val dirs = listOf(
            "$mintRoot/usr/local/bin",
            "$mintRoot/usr/bin",
            "$mintRoot/bin",
            "/system/bin",
            "/system/xbin"
        )
        val out = StringBuilder()
        var allFound = true
        for (cmd in targets) {
            val found = dirs.map { File(it, cmd) }.firstOrNull { it.exists() }
            if (found != null) out.append(found.absolutePath).append('\n')
            else allFound = false
        }
        return ToolExecutionResult(if (allFound) 0 else 1, stdout = out.toString())
    }

    private fun runHostname(): ToolExecutionResult {
        val f = File(repository.rootfs.physicalRootPath, "etc/hostname")
        val name = if (f.exists()) f.readText().trim().ifEmpty { ShellIdentity.PROMPT_HOST } else ShellIdentity.PROMPT_HOST
        return ToolExecutionResult(0, "$name\n")
    }

    private fun runFree(args: List<String>): ToolExecutionResult {
        val human = args.contains("-h")
        val mega = args.contains("-m")
        val lines = runCatching { File("/proc/meminfo").readLines() }.getOrDefault(emptyList())
        fun kb(key: String) = lines.firstOrNull { it.startsWith("$key:") }?.replace(Regex("[^0-9]"), "")?.toLongOrNull() ?: 0L
        val total = kb("MemTotal")
        val free = kb("MemFree")
        val avail = kb("MemAvailable")
        val buffers = kb("Buffers") + kb("Cached")
        val used = (total - avail).coerceAtLeast(0L)
        fun fmt(vKb: Long): String = when {
            human -> formatHumanBytes(vKb * 1024L)
            mega -> (vKb / 1024L).toString()
            else -> vKb.toString()
        }
        val out = String.format(
            Locale.US,
            "               total        used        free  buff/cache   available\nMem:    %12s%12s%12s%12s%12s\n",
            fmt(total), fmt(used), fmt(free), fmt(buffers), fmt(avail)
        )
        return ToolExecutionResult(0, stdout = out)
    }

    private fun runUptime(): ToolExecutionResult {
        val secs = runCatching {
            File("/proc/uptime").readText().trim().split(' ').first().toDouble().toLong()
        }.getOrDefault(0L)
        val h = secs / 3600
        val m = (secs % 3600) / 60
        val load = runCatching {
            File("/proc/loadavg").readText().trim().split(' ').take(3).joinToString(", ")
        }.getOrDefault("0.00, 0.00, 0.00")
        return ToolExecutionResult(0, String.format(Locale.US, " up %dh %02dm, load average: %s\n", h, m, load))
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
        if (!f.isAbsolute) return File(cwd, expanded).canonicalFile
        if (f.exists()) return f

        // Map virtual Linux root paths (/home/..., /etc/..., /usr/..., /var/..., /tmp/...) into mintRoot
        val mintMapped = File(mintRoot, expanded.trimStart('/'))
        return if (mintMapped.exists() || expanded.startsWith("/home/") || expanded.startsWith("/etc/") ||
            expanded.startsWith("/var/") || expanded.startsWith("/usr/") || expanded == "/"
        ) {
            mintMapped
        } else {
            f
        }
    }

    private fun formatHumanBytes(bytes: Long): String {
        return when {
            bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1fG", bytes / (1024.0 * 1024.0 * 1024.0))
            bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1fM", bytes / (1024.0 * 1024.0))
            bytes >= 1024L -> String.format(Locale.US, "%.1fK", bytes / 1024.0)
            else -> "${bytes}B"
        }
    }

    private fun runXz(decompressDefault: Boolean, args: List<String>, cwd: File, username: String): ToolExecutionResult {
        val decompress = decompressDefault || args.contains("-d") || args.contains("--decompress")
        val targetArg = args.firstOrNull { !it.startsWith("-") }
            ?: return ToolExecutionResult(1, stderr = "Usage: ${if (decompress) "unxz" else "xz [-d]"} <fichier>\n")
        val src = resolvePath(targetArg, cwd, username)
        if (!src.exists() || !src.isFile) return ToolExecutionResult(1, stderr = "xz: $targetArg: Aucun fichier\n")
        return try {
            if (decompress) {
                val outName = if (src.name.endsWith(".xz")) src.name.removeSuffix(".xz") else "${src.name}.out"
                val dst = File(src.parentFile, outName)
                XZInputStream(BufferedInputStream(FileInputStream(src))).use { input ->
                    FileOutputStream(dst).use { output -> input.copyTo(output) }
                }
            } else {
                val dst = File(src.parentFile, "${src.name}.xz")
                FileInputStream(src).use { input ->
                    XZOutputStream(FileOutputStream(dst), LZMA2Options()).use { output -> input.copyTo(output) }
                }
            }
            repository.rootfs.notifyExternalChange()
            ToolExecutionResult(0)
        } catch (t: Throwable) {
            ToolExecutionResult(1, stderr = "xz: ${t.message}\n")
        }
    }

    private fun runZstd(decompressDefault: Boolean, args: List<String>, cwd: File, username: String): ToolExecutionResult {
        val decompress = decompressDefault || args.contains("-d") || args.contains("--decompress")
        val targetArg = args.firstOrNull { !it.startsWith("-") }
            ?: return ToolExecutionResult(1, stderr = "Usage: ${if (decompress) "unzstd" else "zstd [-d]"} <fichier>\n")
        val src = resolvePath(targetArg, cwd, username)
        if (!src.exists() || !src.isFile) return ToolExecutionResult(1, stderr = "zstd: $targetArg: Aucun fichier\n")
        return try {
            if (decompress) {
                val outName = if (src.name.endsWith(".zst")) src.name.removeSuffix(".zst") else "${src.name}.out"
                val dst = File(src.parentFile, outName)
                ZstdInputStream(BufferedInputStream(FileInputStream(src))).use { input ->
                    FileOutputStream(dst).use { output -> input.copyTo(output) }
                }
            } else {
                val dst = File(src.parentFile, "${src.name}.zst")
                FileInputStream(src).use { input ->
                    ZstdOutputStream(FileOutputStream(dst)).use { output -> input.copyTo(output) }
                }
            }
            repository.rootfs.notifyExternalChange()
            ToolExecutionResult(0)
        } catch (t: Throwable) {
            ToolExecutionResult(1, stderr = "zstd: ${t.message}\n")
        }
    }

    companion object {
        val BUILTIN_PREINSTALLED_COMMANDS = setOf(
            "git", "tree", "curl", "wget", "file", "jq", "zip", "unzip",
            "xz", "unxz", "zstd", "unzstd", "neofetch", "fastfetch", "screenfetch",
            "which", "whoami", "hostname", "free", "uptime"
        ) + DevToolsRunner.COMMANDS

        val SUPPORTED_COMMANDS = BUILTIN_PREINSTALLED_COMMANDS

        val TERMINAL_SUPPORTED_PACKAGES = setOf(
            "git", "tree", "curl", "wget", "file", "jq", "zip", "unzip",
            "xz-utils", "zstd", "neofetch", "fastfetch", "screenfetch",
            "ripgrep", "diffutils", "xxd", "binutils", "sqlite3",
            "dnsutils", "bind9-dnsutils", "netcat-openbsd", "iproute2", "net-tools", "httpie",
            "debianutils", "procps", "coreutils", "ca-certificates", "lsb-release"
        )

        private val COMMAND_TO_PACKAGE = mapOf(
            "which" to "debianutils",
            "free" to "procps",
            "uptime" to "procps",
            "whoami" to "coreutils",
            "xz" to "xz-utils",
            "unxz" to "xz-utils",
            "unzstd" to "zstd",
            "rg" to "ripgrep",
            "diff" to "diffutils",
            "strings" to "binutils",
            "dig" to "dnsutils",
            "nslookup" to "dnsutils",
            "host" to "dnsutils",
            "nc" to "netcat-openbsd",
            "ss" to "iproute2",
            "netstat" to "net-tools",
            "http" to "httpie"
        )
    }
}
