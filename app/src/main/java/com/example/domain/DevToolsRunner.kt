package com.example.domain

import android.database.sqlite.SQLiteDatabase
import com.example.data.runtime.DebianRootfsRepository
import com.example.data.runtime.MintRepository
import com.example.data.runtime.RealAptEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

data class RgMatch(
    val file: File,
    val relativePath: String,
    val lineNumber: Int,
    val lineText: String
)

data class CodexEndpointConfig(
    val provider: String = "ollama", // "ollama" or "openai"
    val baseUrl: String = "http://127.0.0.1:11434",
    val model: String = "qwen2.5-coder:7b",
    val apiKey: String = ""
)

class DevToolsRunner(private val repository: MintRepository) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun supports(commandName: String): Boolean = commandName in COMMANDS

    suspend fun execute(
        commandName: String,
        args: List<String>,
        cwd: File,
        stdinText: String,
        username: String
    ): ToolExecutionResult = withContext(Dispatchers.IO) {
        when (commandName) {
            "rg", "ripgrep" -> runRipgrep(args, cwd, username)
            "diff" -> runDiff(args, cwd, username)
            "xxd", "hexdump" -> runHexDump(commandName, args, cwd, stdinText, username)
            "strings" -> runStrings(args, cwd, username)
            "sha256sum" -> runDigest("SHA-256", "sha256sum", args, cwd, stdinText, username)
            "sha1sum" -> runDigest("SHA-1", "sha1sum", args, cwd, stdinText, username)
            "md5sum" -> runDigest("MD5", "md5sum", args, cwd, stdinText, username)
            "base64" -> runBase64(args, cwd, stdinText, username)
            "sqlite3" -> runSqlite3(args, cwd, stdinText, username)
            "dig", "nslookup", "host" -> runDnsLookup(commandName, args)
            "nc" -> runNetcat(args)
            "ss", "netstat" -> runSockets(args)
            "http" -> runHttpInspect(args, cwd, username)
            "ollama" -> runOllamaCli(args, username)
            "codex", "llm" -> runCodexCli(args, cwd, username)
            else -> ToolExecutionResult(127, stderr = "sh: $commandName: outil introuvable\n")
        }
    }

    // --- rg / ripgrep ---
    private fun runRipgrep(args: List<String>, cwd: File, username: String): ToolExecutionResult {
        if (args.isEmpty() || args.contains("-h") || args.contains("--help")) {
            return ToolExecutionResult(
                0,
                "Usage: rg [OPTIONS] PATTERN [PATH...]\n" +
                    "  -i, --ignore-case     Recherche insensible à la casse\n" +
                    "  -F, --fixed-strings   Texte littéral (sans regex)\n" +
                    "  -l, --files-with-matches  Afficher uniquement les chemins\n" +
                    "  -c, --count           Compter les correspondances par fichier\n" +
                    "  -g, --glob <pattern>  Filtrer les noms de fichiers (ex: *.kt)\n" +
                    "  -m, --max-count <N>   Limiter par fichier\n"
            )
        }

        var ignoreCase = false
        var fixedStrings = false
        var filesOnly = false
        var countOnly = false
        var globFilter: String? = null
        var maxPerFile = Int.MAX_VALUE
        val positional = mutableListOf<String>()

        var i = 0
        while (i < args.size) {
            val a = args[i]
            when {
                a == "-i" || a == "--ignore-case" -> ignoreCase = true
                a == "-F" || a == "--fixed-strings" -> fixedStrings = true
                a == "-l" || a == "--files-with-matches" -> filesOnly = true
                a == "-c" || a == "--count" -> countOnly = true
                a == "-n" || a == "--line-number" || a == "--color" || a == "--hidden" -> Unit
                a == "-g" || a == "--glob" -> globFilter = args.getOrNull(++i)
                a == "-m" || a == "--max-count" -> maxPerFile = args.getOrNull(++i)?.toIntOrNull() ?: Int.MAX_VALUE
                a.startsWith("-") && a.length > 1 && !a.startsWith("--") -> {
                    a.substring(1).forEach { ch ->
                        when (ch) {
                            'i' -> ignoreCase = true
                            'F' -> fixedStrings = true
                            'l' -> filesOnly = true
                            'c' -> countOnly = true
                            'n' -> Unit
                            else -> return ToolExecutionResult(2, stderr = "rg: option inconnue -$ch\n")
                        }
                    }
                }
                else -> positional += a
            }
            i++
        }

        val pattern = positional.firstOrNull()
            ?: return ToolExecutionResult(2, stderr = "rg: motif manquant\n")
        val targetPaths = if (positional.size > 1) positional.drop(1) else listOf(".")
        val regex = try {
            val opts = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
            if (fixedStrings) Regex(Regex.escape(pattern), opts) else Regex(pattern, opts)
        } catch (t: Throwable) {
            return ToolExecutionResult(2, stderr = "rg: expression régulière invalide: ${t.message}\n")
        }

        val globRegex = globFilter?.let { globToRegex(it) }
        val out = StringBuilder()
        var totalMatches = 0

        for (targetArg in targetPaths) {
            val rootTarget = resolvePath(targetArg, cwd, username)
            if (!rootTarget.exists()) {
                return ToolExecutionResult(2, stderr = "rg: $targetArg: Aucun fichier ou dossier de ce type\n")
            }
            val matches = searchDirectory(
                baseDir = if (rootTarget.isDirectory) rootTarget else (rootTarget.parentFile ?: cwd),
                target = rootTarget,
                regex = regex,
                globRegex = globRegex,
                maxMatchesTotal = 400,
                maxPerFile = maxPerFile
            )
            if (matches.isEmpty()) continue
            totalMatches += matches.size

            when {
                filesOnly -> matches.map { it.relativePath }.distinct().forEach { out.append(it).append('\n') }
                countOnly -> {
                    matches.groupBy { it.relativePath }.forEach { (path, list) ->
                        out.append("$path:${list.size}\n")
                    }
                }
                else -> {
                    matches.forEach { m ->
                        out.append("${m.relativePath}:${m.lineNumber}:${m.lineText}\n")
                    }
                }
            }
        }
        return ToolExecutionResult(if (totalMatches > 0) 0 else 1, stdout = out.toString())
    }

    fun searchDirectory(
        baseDir: File,
        target: File = baseDir,
        regex: Regex,
        globRegex: Regex? = null,
        maxMatchesTotal: Int = 300,
        maxPerFile: Int = 50
    ): List<RgMatch> {
        val results = mutableListOf<RgMatch>()
        val files = if (target.isFile) {
            sequenceOf(target)
        } else {
            target.walkTopDown()
                .onEnter { dir -> dir.name !in SKIPPED_SEARCH_DIRS }
                .filter { it.isFile && it.length() in 1L..2_097_152L }
        }

        for (file in files) {
            if (globRegex != null && !globRegex.matches(file.name)) continue
            if (looksBinary(file)) continue
            val rel = runCatching { file.relativeTo(baseDir).path.replace(File.separatorChar, '/') }.getOrDefault(file.name)
            var countInFile = 0
            runCatching {
                file.bufferedReader(Charsets.UTF_8).use { reader ->
                    var lineNum = 0
                    var line = reader.readLine()
                    while (line != null) {
                        lineNum++
                        if (regex.containsMatchIn(line)) {
                            results += RgMatch(file, rel, lineNum, line)
                            countInFile++
                            if (results.size >= maxMatchesTotal || countInFile >= maxPerFile) break
                        }
                        line = reader.readLine()
                    }
                }
            }
            if (results.size >= maxMatchesTotal) break
        }
        return results
    }

    // --- diff ---
    private fun runDiff(args: List<String>, cwd: File, username: String): ToolExecutionResult {
        if (args.contains("-h") || args.contains("--help")) {
            return ToolExecutionResult(0, "Usage: diff [-u] <fichier1> <fichier2>\n")
        }
        val files = args.filter { !it.startsWith("-") }
        if (files.size < 2) {
            return ToolExecutionResult(2, stderr = "diff: deux fichiers requis\n")
        }
        val f1 = resolvePath(files[0], cwd, username)
        val f2 = resolvePath(files[1], cwd, username)
        if (!f1.exists() || !f1.isFile) return ToolExecutionResult(2, stderr = "diff: ${files[0]}: introuvable\n")
        if (!f2.exists() || !f2.isFile) return ToolExecutionResult(2, stderr = "diff: ${files[1]}: introuvable\n")

        val diffText = computeUnifiedDiff(
            nameA = files[0],
            linesA = f1.readLines(),
            nameB = files[1],
            linesB = f2.readLines()
        )
        return if (diffText.isEmpty()) ToolExecutionResult(0) else ToolExecutionResult(1, stdout = diffText)
    }

    // --- xxd / hexdump ---
    private fun runHexDump(
        cmd: String,
        args: List<String>,
        cwd: File,
        stdinText: String,
        username: String
    ): ToolExecutionResult {
        if (args.contains("-h") || args.contains("--help")) {
            return ToolExecutionResult(0, "Usage: $cmd [-l longueur] [-s décalage] [-p] [fichier]\n")
        }
        var lengthLimit = 4096
        var offset = 0
        var plainHex = false
        var targetArg: String? = null
        var i = 0
        while (i < args.size) {
            when (val a = args[i]) {
                "-l", "-n" -> lengthLimit = args.getOrNull(++i)?.toIntOrNull()?.coerceIn(1, 65536) ?: 4096
                "-s" -> offset = args.getOrNull(++i)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                "-p" -> plainHex = true
                "-C" -> Unit
                else -> if (!a.startsWith("-")) targetArg = a
            }
            i++
        }

        val rawBytes = if (targetArg != null) {
            val file = resolvePath(targetArg, cwd, username)
            if (!file.exists() || !file.isFile) return ToolExecutionResult(1, stderr = "$cmd: $targetArg: introuvable\n")
            FileInputStream(file).use { fis ->
                if (offset > 0) fis.skip(offset.toLong())
                val buf = ByteArray(lengthLimit)
                val read = fis.read(buf)
                if (read > 0) buf.copyOf(read) else ByteArray(0)
            }
        } else {
            val bytes = stdinText.toByteArray(Charsets.UTF_8)
            val from = offset.coerceAtMost(bytes.size)
            val to = (from + lengthLimit).coerceAtMost(bytes.size)
            bytes.copyOfRange(from, to)
        }

        return ToolExecutionResult(0, stdout = formatHexDump(rawBytes, offset, plainHex))
    }

    // --- strings ---
    private fun runStrings(args: List<String>, cwd: File, username: String): ToolExecutionResult {
        if (args.isEmpty() || args.contains("-h") || args.contains("--help")) {
            return ToolExecutionResult(0, "Usage: strings [-n min_len] <fichier...>\n")
        }
        var minLen = 4
        val targets = mutableListOf<String>()
        var i = 0
        while (i < args.size) {
            val a = args[i]
            when {
                a == "-n" -> minLen = args.getOrNull(++i)?.toIntOrNull()?.coerceIn(1, 64) ?: 4
                a.startsWith("-") && a.drop(1).toIntOrNull() != null -> minLen = a.drop(1).toInt().coerceIn(1, 64)
                !a.startsWith("-") -> targets += a
            }
            i++
        }
        if (targets.isEmpty()) return ToolExecutionResult(1, stderr = "strings: fichier requis\n")

        val out = StringBuilder()
        var exit = 0
        for (t in targets) {
            val file = resolvePath(t, cwd, username)
            if (!file.exists() || !file.isFile) {
                out.append("strings: '$t': introuvable\n")
                exit = 1
                continue
            }
            val bytes = FileInputStream(file).use { fis ->
                val cap = file.length().coerceAtMost(2_097_152L).toInt()
                val buf = ByteArray(cap)
                val n = fis.read(buf)
                if (n > 0) buf.copyOf(n) else ByteArray(0)
            }
            extractPrintableStrings(bytes, minLen).take(800).forEach { line ->
                out.append(line).append('\n')
            }
        }
        return ToolExecutionResult(exit, stdout = out.toString())
    }

    // --- sha256sum / sha1sum / md5sum ---
    private fun runDigest(
        algorithm: String,
        cmdName: String,
        args: List<String>,
        cwd: File,
        stdinText: String,
        username: String
    ): ToolExecutionResult {
        val targets = args.filter { !it.startsWith("-") }
        if (targets.isEmpty()) {
            val md = MessageDigest.getInstance(algorithm)
            val hex = md.digest(stdinText.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
            return ToolExecutionResult(0, stdout = "$hex  -\n")
        }

        val out = StringBuilder()
        var exit = 0
        for (arg in targets) {
            val file = resolvePath(arg, cwd, username)
            if (!file.exists() || !file.isFile) {
                out.append("$cmdName: $arg: Aucun fichier\n")
                exit = 1
                continue
            }
            val md = MessageDigest.getInstance(algorithm)
            FileInputStream(file).use { fis ->
                val buf = ByteArray(8192)
                var n = fis.read(buf)
                while (n != -1) {
                    md.update(buf, 0, n)
                    n = fis.read(buf)
                }
            }
            val hex = md.digest().joinToString("") { "%02x".format(it) }
            out.append("$hex  $arg\n")
        }
        return ToolExecutionResult(exit, stdout = out.toString())
    }

    // --- base64 ---
    private fun runBase64(args: List<String>, cwd: File, stdinText: String, username: String): ToolExecutionResult {
        if (args.contains("-h") || args.contains("--help")) {
            return ToolExecutionResult(0, "Usage: base64 [-d|--decode] [fichier]\n")
        }
        val decode = args.contains("-d") || args.contains("--decode")
        val targetArg = args.firstOrNull { !it.startsWith("-") }
        val inputBytes = if (targetArg != null) {
            val file = resolvePath(targetArg, cwd, username)
            if (!file.exists() || !file.isFile) return ToolExecutionResult(1, stderr = "base64: $targetArg: introuvable\n")
            file.readBytes()
        } else {
            stdinText.toByteArray(Charsets.UTF_8)
        }

        return try {
            if (decode) {
                val decoded = decodeBase64(inputBytes.toString(Charsets.UTF_8))
                ToolExecutionResult(0, stdout = decoded.toString(Charsets.UTF_8))
            } else {
                val encoded = encodeBase64(inputBytes)
                ToolExecutionResult(0, stdout = "$encoded\n")
            }
        } catch (t: Throwable) {
            ToolExecutionResult(1, stderr = "base64: entrée invalide (${t.message})\n")
        }
    }

    // --- sqlite3 ---
    private fun runSqlite3(args: List<String>, cwd: File, stdinText: String, username: String): ToolExecutionResult {
        if (args.isEmpty() || args.contains("-h") || args.contains("--help")) {
            return ToolExecutionResult(0, "Usage: sqlite3 <fichier.db> [\"SELECT ...\" | \".tables\" | \".schema\"]\n")
        }
        val dbArg = args.firstOrNull { !it.startsWith("-") }
            ?: return ToolExecutionResult(1, stderr = "sqlite3: base de données requise\n")
        val sqlArg = args.filter { !it.startsWith("-") }.drop(1).joinToString(" ").ifBlank { stdinText.trim() }.ifBlank { ".tables" }
        val dbFile = resolvePath(dbArg, cwd, username)
        val createIfMissing = !sqlArg.startsWith(".") && !sqlArg.trimStart().uppercase(Locale.ROOT).startsWith("SELECT")
        if (!dbFile.exists() && !createIfMissing) {
            return ToolExecutionResult(1, stderr = "sqlite3: impossible d'ouvrir $dbArg\n")
        }

        return try {
            val flags = if (createIfMissing) SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY else SQLiteDatabase.OPEN_READWRITE
            dbFile.parentFile?.mkdirs()
            val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, flags)
            db.use { sqlite ->
                val out = StringBuilder()
                when {
                    sqlArg == ".tables" -> {
                        sqlite.rawQuery("SELECT name FROM sqlite_master WHERE type IN ('table','view') AND name NOT LIKE 'sqlite_%' ORDER BY name", null).use { c ->
                            while (c.moveToNext()) out.append(c.getString(0)).append('\n')
                        }
                    }
                    sqlArg.startsWith(".schema") -> {
                        val tableFilter = sqlArg.removePrefix(".schema").trim()
                        val query = if (tableFilter.isEmpty()) {
                            "SELECT sql FROM sqlite_master WHERE sql IS NOT NULL"
                        } else {
                            "SELECT sql FROM sqlite_master WHERE name = ? AND sql IS NOT NULL"
                        }
                        val bind = if (tableFilter.isEmpty()) null else arrayOf(tableFilter)
                        sqlite.rawQuery(query, bind).use { c ->
                            while (c.moveToNext()) out.append(c.getString(0)).append(";\n")
                        }
                    }
                    else -> {
                        val statements = sqlArg.split(';').map { it.trim() }.filter { it.isNotEmpty() }
                        for (stmt in statements) {
                            val upper = stmt.uppercase(Locale.ROOT)
                            if (upper.startsWith("SELECT") || upper.startsWith("PRAGMA") || upper.startsWith("WITH") || upper.startsWith("EXPLAIN")) {
                                sqlite.rawQuery(stmt, null).use { c ->
                                    out.append(c.columnNames.joinToString("|")).append('\n')
                                    while (c.moveToNext()) {
                                        val row = (0 until c.columnCount).joinToString("|") { col -> c.getString(col) ?: "NULL" }
                                        out.append(row).append('\n')
                                    }
                                }
                            } else {
                                sqlite.execSQL(stmt)
                                out.append("OK: $stmt\n")
                            }
                        }
                    }
                }
                ToolExecutionResult(0, stdout = out.toString())
            }
        } catch (t: Throwable) {
            ToolExecutionResult(1, stderr = "sqlite3: ${t.message}\n")
        }
    }

    // --- dig / nslookup / host ---
    private fun runDnsLookup(cmd: String, args: List<String>): ToolExecutionResult {
        val host = args.firstOrNull { !it.startsWith("-") && !it.startsWith("+") && !it.startsWith("@") }
            ?: return ToolExecutionResult(1, stderr = "Usage: $cmd <nom_de_domaine_ou_ip>\n")
        return try {
            val t0 = System.nanoTime()
            val addrs = InetAddress.getAllByName(host)
            val elapsedMs = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
            val out = StringBuilder()
            out.append("; <<>> $cmd (ShellDesk DNS) <<>> $host\n")
            addrs.forEach { addr ->
                val type = if ((addr.address?.size ?: 4) > 4) "AAAA" else "A"
                out.append(String.format(Locale.US, "%-28s IN  %-5s %s  (PTR: %s)\n", host, type, addr.hostAddress ?: "?", addr.canonicalHostName ?: host))
            }
            out.append(";; Temps de requête : $elapsedMs ms\n")
            ToolExecutionResult(0, stdout = out.toString())
        } catch (t: Throwable) {
            ToolExecutionResult(1, stderr = "$cmd: résolution échouée pour '$host': ${t.message}\n")
        }
    }

    // --- nc ---
    private fun runNetcat(args: List<String>): ToolExecutionResult {
        if (args.contains("-h") || args.contains("--help")) {
            return ToolExecutionResult(0, "Usage: nc [-zv] <hôte> <port>\n")
        }
        val positional = args.filter { !it.startsWith("-") }
        val host = positional.getOrNull(0)
        val port = positional.getOrNull(1)?.toIntOrNull()
        if (host == null || port == null || port !in 1..65535) {
            return ToolExecutionResult(1, stderr = "Usage: nc [-zv] <hôte> <port>\n")
        }
        return try {
            val t0 = System.nanoTime()
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), 4000)
                val ms = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                socket.soTimeout = 600
                val banner = runCatching {
                    val buf = ByteArray(256)
                    val n = socket.getInputStream().read(buf)
                    if (n > 0) String(buf, 0, n, Charsets.UTF_8).trim() else ""
                }.getOrDefault("")
                val info = StringBuilder("Connection to $host $port port [tcp/*] succeeded! ($ms ms)\n")
                if (banner.isNotEmpty()) info.append(banner).append('\n')
                ToolExecutionResult(0, stdout = info.toString())
            }
        } catch (t: Throwable) {
            ToolExecutionResult(1, stderr = "nc: connect to $host port $port (tcp) failed: ${t.message}\n")
        }
    }

    // --- ss / netstat (/proc/net) ---
    private fun runSockets(args: List<String>): ToolExecutionResult {
        val listeningOnly = args.contains("-l") || args.any { it.startsWith("-") && 'l' in it }
        val showTcp = !args.contains("-u") || args.contains("-t") || (!args.any { it.startsWith("-") && 'u' in it })
        val showUdp = args.contains("-u") || args.any { it.startsWith("-") && 'u' in it } || !args.contains("-t")

        val out = StringBuilder()
        out.append(String.format(Locale.US, "%-6s %-13s %-24s %-24s\n", "Netid", "State", "Local Address:Port", "Peer Address:Port"))

        if (showTcp) {
            appendProcNetTable("/proc/net/tcp", "tcp", listeningOnly, out)
            appendProcNetTable("/proc/net/tcp6", "tcp6", listeningOnly, out)
        }
        if (showUdp) {
            appendProcNetTable("/proc/net/udp", "udp", listeningOnly, out)
        }
        return ToolExecutionResult(0, stdout = out.toString())
    }

    private fun appendProcNetTable(path: String, proto: String, listeningOnly: Boolean, out: StringBuilder) {
        val file = File(path)
        if (!file.exists()) return
        runCatching {
            file.readLines().drop(1).forEach { line ->
                val parsed = parseProcNetLine(proto, line) ?: return@forEach
                if (listeningOnly && parsed.state != "LISTEN") return@forEach
                out.append(String.format(Locale.US, "%-6s %-13s %-24s %-24s\n", parsed.proto, parsed.state, parsed.localAddr, parsed.remoteAddr))
            }
        }
    }

    // --- http (OkHttp diagnostic inspector) ---
    private fun runHttpInspect(args: List<String>, cwd: File, username: String): ToolExecutionResult {
        if (args.isEmpty() || args.contains("-h") || args.contains("--help")) {
            return ToolExecutionResult(
                0,
                "Usage: http [GET|POST|PUT|DELETE] <url> [Header:Val] [clé=valeur] [@fichier.json]\n"
            )
        }
        var idx = 0
        val methods = setOf("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS")
        val firstUpper = args[0].uppercase(Locale.ROOT)
        var method = if (firstUpper in methods) {
            idx = 1
            firstUpper
        } else {
            "GET"
        }

        val rawUrl = args.getOrNull(idx++)
            ?: return ToolExecutionResult(1, stderr = "http: URL manquante\n")
        val url = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) rawUrl else "https://$rawUrl"

        val headers = mutableListOf<Pair<String, String>>()
        val jsonBody = JSONObject()
        var rawFileBody: String? = null

        while (idx < args.size) {
            val token = args[idx++]
            when {
                token.startsWith("@") -> {
                    val f = resolvePath(token.removePrefix("@"), cwd, username)
                    if (!f.exists()) return ToolExecutionResult(1, stderr = "http: fichier introuvable : $token\n")
                    rawFileBody = f.readText()
                }
                token.contains("=") && !token.contains(":") -> {
                    val k = token.substringBefore('=')
                    val v = token.substringAfter('=')
                    jsonBody.put(k, v)
                    if (method == "GET") method = "POST"
                }
                token.contains(":") -> {
                    headers += token.substringBefore(':').trim() to token.substringAfter(':').trim()
                }
            }
        }

        return try {
            val reqBuilder = Request.Builder().url(url).header("User-Agent", "ShellDesk-HTTP/2.0")
            headers.forEach { (k, v) -> reqBuilder.addHeader(k, v) }
            val payload = rawFileBody ?: if (jsonBody.length() > 0) jsonBody.toString() else null
            val body = if (method in setOf("POST", "PUT", "PATCH") || payload != null) {
                (payload ?: "").toRequestBody("application/json; charset=utf-8".toMediaType())
            } else {
                null
            }
            reqBuilder.method(method, body)
            val t0 = System.nanoTime()
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val ms = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                val out = StringBuilder()
                out.append("HTTP/${resp.protocol} ${resp.code} ${resp.message} (${ms} ms)\n")
                resp.headers.forEach { (k, v) -> out.append("$k: $v\n") }
                out.append('\n')
                val text = resp.body?.string().orEmpty()
                val formatted = runCatching {
                    when (val tok = JSONTokener(text.trim()).nextValue()) {
                        is JSONObject -> tok.toString(2)
                        is JSONArray -> tok.toString(2)
                        else -> text
                    }
                }.getOrDefault(text)
                out.append(formatted)
                if (!out.endsWith("\n")) out.append('\n')
                ToolExecutionResult(if (resp.isSuccessful) 0 else 1, stdout = out.toString())
            }
        } catch (t: Throwable) {
            ToolExecutionResult(1, stderr = "http: ${t.message}\n")
        }
    }

    // --- ollama CLI + shared helpers ---
    private suspend fun runOllamaCli(args: List<String>, username: String): ToolExecutionResult {
        val homeDir = File(repository.rootfs.physicalRootPath, "home/${DebianRootfsRepository.sanitizeUsername(username)}")
        val sub = args.firstOrNull() ?: "--help"
        return when (sub) {
            "--help", "-h", "help" -> ToolExecutionResult(
                0,
                "Usage: ollama <commande>\n" +
                    "  list | ls               Lister les modèles sur le serveur Ollama configuré\n" +
                    "  ps                      Modèles chargés en mémoire\n" +
                    "  pull <modèle>           Télécharger un modèle via l'API Ollama\n" +
                    "  show <modèle>           Inspecter les métadonnées d'un modèle\n" +
                    "  run <modèle> <prompt>   Exécuter un prompt sur le modèle\n" +
                    "  config [url]            Afficher ou définir l'URL Ollama (ex: http://192.168.1.20:11434)\n"
            )
            "config" -> {
                val newUrl = args.getOrNull(1)?.trim()
                if (newUrl.isNullOrEmpty()) {
                    ToolExecutionResult(0, "OLLAMA_HOST=${loadOllamaUrl(homeDir)}\n")
                } else {
                    val normalized = normalizeBaseUrl(newUrl)
                    saveOllamaUrl(homeDir, normalized)
                    ToolExecutionResult(0, "URL Ollama enregistrée : $normalized\n")
                }
            }
            "list", "ls" -> {
                val url = loadOllamaUrl(homeDir)
                fetchOllamaModels(url).fold(
                    onSuccess = { models ->
                        if (models.isEmpty()) {
                            ToolExecutionResult(0, "Connecté à $url — aucun modèle installé (utilisez 'ollama pull <modèle>').\n")
                        } else {
                            val sb = StringBuilder("MODÈLE                          TAILLE        FAMILLE\n")
                            models.forEach { m ->
                                sb.append(String.format(Locale.US, "%-32s %-13s %s\n", m.name, RealAptEngine.formatBytes(m.sizeBytes), m.family))
                            }
                            ToolExecutionResult(0, sb.toString())
                        }
                    },
                    onFailure = { err ->
                        ToolExecutionResult(
                            1,
                            stderr = "ollama: impossible de joindre $url (${err.message}).\n" +
                                "Astuce : pointez vers un serveur Ollama externe sur votre PC/réseau via 'ollama config http://<IP>:11434' ou l'application Client IA / LLM.\n"
                        )
                    }
                )
            }
            "ps" -> {
                val url = loadOllamaUrl(homeDir)
                queryOllamaPs(url).fold(
                    onSuccess = { ToolExecutionResult(0, it) },
                    onFailure = { ToolExecutionResult(1, stderr = "ollama ps: ${it.message}\n") }
                )
            }
            "pull" -> {
                val model = args.getOrNull(1) ?: return ToolExecutionResult(1, stderr = "Usage: ollama pull <modèle>\n")
                val url = loadOllamaUrl(homeDir)
                pullOllamaModel(url, model).fold(
                    onSuccess = { ToolExecutionResult(0, "$it\n") },
                    onFailure = { ToolExecutionResult(1, stderr = "ollama pull: ${it.message}\n") }
                )
            }
            "show" -> {
                val model = args.getOrNull(1) ?: return ToolExecutionResult(1, stderr = "Usage: ollama show <modèle>\n")
                val url = loadOllamaUrl(homeDir)
                showOllamaModel(url, model).fold(
                    onSuccess = { ToolExecutionResult(0, "$it\n") },
                    onFailure = { ToolExecutionResult(1, stderr = "ollama show: ${it.message}\n") }
                )
            }
            "run" -> {
                val model = args.getOrNull(1) ?: return ToolExecutionResult(1, stderr = "Usage: ollama run <modèle> \"<prompt>\"\n")
                val prompt = args.drop(2).joinToString(" ").trim()
                if (prompt.isEmpty()) {
                    return ToolExecutionResult(1, stderr = "Précisez votre question en argument : ollama run $model \"Explique ce code\"\n")
                }
                val url = loadOllamaUrl(homeDir)
                sendChatPrompt(
                    CodexEndpointConfig(provider = "ollama", baseUrl = url, model = model),
                    prompt
                ).fold(
                    onSuccess = { ToolExecutionResult(0, "$it\n") },
                    onFailure = { ToolExecutionResult(1, stderr = "ollama run: ${it.message}\n") }
                )
            }
            else -> ToolExecutionResult(1, stderr = "ollama: sous-commande inconnue '$sub'. Essayez 'ollama --help'.\n")
        }
    }

    // --- codex / llm CLI ---
    private suspend fun runCodexCli(args: List<String>, cwd: File, username: String): ToolExecutionResult {
        val homeDir = File(repository.rootfs.physicalRootPath, "home/${DebianRootfsRepository.sanitizeUsername(username)}")
        if (args.isEmpty() || args.first() == "--help" || args.first() == "-h") {
            return ToolExecutionResult(
                0,
                "Client IA / LLM CLI (modèle local GGUF LFM3 1.7B via llama.cpp OU serveur Ollama/OpenAI externe)\n" +
                    "Usage:\n" +
                    "  llm status\n" +
                    "  llm config <ollama|openai> <base_url> <modele> [api_key]\n" +
                    "  llm [-f fichier] \"<prompt>\"\n"
            )
        }
        return when (args.first()) {
            "status" -> {
                val cfg = loadCodexConfig(homeDir)
                val local = repository.localLlmEngine.status.value
                val ram = repository.localLlmEngine.readDeviceRamInfo()
                ToolExecutionResult(
                    0,
                    "Moteur local GGUF : ${local.loadedModelName ?: "aucun modèle chargé (utilisez l'app Client IA / LLM)"}\n" +
                        "ABI arm64-v8a     : ${if (LocalLlmEngine.isArm64Supported()) "oui" else "non"}\n" +
                        "RAM libre         : ${ram.availableMb} Mo / ${ram.totalMb} Mo\n" +
                        "API distante      : ${cfg.provider} @ ${cfg.baseUrl} (${cfg.model})\n"
                )
            }
            "config" -> {
                val prov = args.getOrNull(1)?.lowercase(Locale.ROOT).orEmpty()
                val url = args.getOrNull(2)
                val model = args.getOrNull(3)
                val key = args.getOrNull(4).orEmpty()
                if (prov !in listOf("ollama", "openai") || url.isNullOrBlank() || model.isNullOrBlank()) {
                    return ToolExecutionResult(1, stderr = "Usage: llm config <ollama|openai> <base_url> <modele> [api_key]\n")
                }
                val saved = CodexEndpointConfig(prov, normalizeBaseUrl(url), model, key)
                saveCodexConfig(homeDir, saved)
                ToolExecutionResult(0, "Configuration Client IA enregistrée (${saved.provider} @ ${saved.baseUrl}, modèle ${saved.model}).\n")
            }
            else -> {
                var fileCtx: String? = null
                val promptTokens = mutableListOf<String>()
                var i = 0
                while (i < args.size) {
                    if (args[i] == "-f" || args[i] == "--file") {
                        val p = args.getOrNull(++i)
                        if (p != null) {
                            val f = resolvePath(p, cwd, username)
                            if (!f.exists()) return ToolExecutionResult(1, stderr = "llm: fichier contexte introuvable : $p\n")
                            fileCtx = "Fichier `$p`:\n```\n${f.readText().take(12000)}\n```\n\n"
                        }
                    } else {
                        promptTokens += args[i]
                    }
                    i++
                }
                val prompt = promptTokens.joinToString(" ").trim()
                if (prompt.isEmpty()) return ToolExecutionResult(1, stderr = "llm: prompt manquant\n")
                val fullPrompt = fileCtx.orEmpty() + prompt
                if (repository.localLlmEngine.isModelLoaded()) {
                    return repository.localLlmEngine.generateChat(fullPrompt).fold(
                        onSuccess = { res ->
                            ToolExecutionResult(
                                0,
                                "${res.text}\n\n[Local ${repository.localLlmEngine.status.value.loadedModelName ?: "GGUF"} • ${res.tokensGenerated} tokens • ${"%.1f".format(Locale.US, res.tokensPerSecond)} tok/s]\n"
                            )
                        },
                        onFailure = { err ->
                            ToolExecutionResult(1, stderr = "llm local: ${err.message}\n")
                        }
                    )
                }
                val cfg = loadCodexConfig(homeDir)
                sendChatPrompt(cfg, fullPrompt).fold(
                    onSuccess = { ToolExecutionResult(0, "$it\n") },
                    onFailure = { err ->
                        ToolExecutionResult(
                            1,
                            stderr = "llm: échec d'appel vers ${cfg.baseUrl} (${err.message}).\n" +
                                "Astuce : chargez le modèle local LFM3 1.7B dans l'app Client IA / LLM ou configurez une API via 'llm config ...'.\n"
                        )
                    }
                )
            }
        }
    }

    data class OllamaModelInfo(val name: String, val sizeBytes: Long, val family: String)

    suspend fun fetchOllamaModels(baseUrl: String): Result<List<OllamaModelInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = normalizeBaseUrl(baseUrl)
            val req = Request.Builder().url("$clean/api/tags").get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code} ${resp.message}")
                val json = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                val arr = json.optJSONArray("models") ?: JSONArray()
                buildList {
                    for (idx in 0 until arr.length()) {
                        val obj = arr.getJSONObject(idx)
                        val details = obj.optJSONObject("details")
                        add(
                            OllamaModelInfo(
                                name = obj.optString("name", obj.optString("model", "?")),
                                sizeBytes = obj.optLong("size", 0L),
                                family = details?.optString("family", details.optString("parameter_size", "llm")) ?: "llm"
                            )
                        )
                    }
                }
            }
        }
    }

    private suspend fun queryOllamaPs(baseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = normalizeBaseUrl(baseUrl)
            val req = Request.Builder().url("$clean/api/ps").get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                val json = JSONObject(resp.body?.string().orEmpty().ifBlank { "{}" })
                val arr = json.optJSONArray("models") ?: JSONArray()
                if (arr.length() == 0) "Aucun modèle actuellement chargé en VRAM/RAM sur $clean.\n"
                else buildString {
                    append("MODÈLE                          TAILLE VRAM\n")
                    for (idx in 0 until arr.length()) {
                        val m = arr.getJSONObject(idx)
                        append(String.format(Locale.US, "%-32s %s\n", m.optString("name"), RealAptEngine.formatBytes(m.optLong("size", 0L))))
                    }
                }
            }
        }
    }

    suspend fun pullOllamaModel(baseUrl: String, model: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = normalizeBaseUrl(baseUrl)
            val payload = JSONObject().put("name", model).put("stream", false).toString()
            val req = Request.Builder()
                .url("$clean/api/pull")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}: $raw")
                val status = runCatching { JSONObject(raw).optString("status", "success") }.getOrDefault("success")
                "Modèle '$model' synchronisé ($status)"
            }
        }
    }

    private suspend fun showOllamaModel(baseUrl: String, model: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = normalizeBaseUrl(baseUrl)
            val payload = JSONObject().put("name", model).toString()
            val req = Request.Builder()
                .url("$clean/api/show")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}: $raw")
                val obj = JSONObject(raw)
                val details = obj.optJSONObject("details")
                "Modèle: $model\nFamille: ${details?.optString("family") ?: "?"}\nParamètres: ${details?.optString("parameter_size") ?: "?"}\nQuantification: ${details?.optString("quantization_level") ?: "?"}"
            }
        }
    }

    suspend fun sendChatPrompt(config: CodexEndpointConfig, prompt: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = normalizeBaseUrl(config.baseUrl)
            if (config.provider == "openai") {
                val messages = JSONArray().put(
                    JSONObject().put("role", "system").put("content", "Tu es un assistant de développement technique. Réponds de façon concise et directe.")
                ).put(
                    JSONObject().put("role", "user").put("content", prompt)
                )
                val bodyJson = JSONObject()
                    .put("model", config.model)
                    .put("messages", messages)
                    .put("temperature", 0.2)
                val reqBuilder = Request.Builder()
                    .url("$clean/v1/chat/completions")
                    .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                if (config.apiKey.isNotBlank()) {
                    reqBuilder.header("Authorization", "Bearer ${config.apiKey.trim()}")
                }
                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}: ${raw.take(240)}")
                    val obj = JSONObject(raw)
                    obj.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
                }
            } else {
                val messages = JSONArray().put(
                    JSONObject().put("role", "system").put("content", "Tu es un assistant de développement technique intégré à ShellDesk.")
                ).put(
                    JSONObject().put("role", "user").put("content", prompt)
                )
                val bodyJson = JSONObject()
                    .put("model", config.model)
                    .put("messages", messages)
                    .put("stream", false)
                val req = Request.Builder()
                    .url("$clean/api/chat")
                    .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}: ${raw.take(240)}")
                    val obj = JSONObject(raw)
                    obj.optJSONObject("message")?.optString("content")
                        ?: obj.optString("response", raw)
                }
            }
        }
    }

    private fun resolvePath(pathArg: String, cwd: File, username: String): File {
        val mintRoot = repository.rootfs.physicalRootPath
        val homeDir = File(mintRoot, "home/${DebianRootfsRepository.sanitizeUsername(username)}").absolutePath
        val expanded = when {
            pathArg == "~" -> homeDir
            pathArg.startsWith("~/") -> "$homeDir/${pathArg.removePrefix("~/")}"
            else -> pathArg
        }
        val f = File(expanded)
        if (!f.isAbsolute) return File(cwd, expanded).canonicalFile
        if (f.exists()) return f
        val mapped = File(mintRoot, expanded.trimStart('/'))
        return if (mapped.exists() || expanded.startsWith("/home/") || expanded.startsWith("/etc/") ||
            expanded.startsWith("/var/") || expanded.startsWith("/usr/") || expanded == "/"
        ) mapped else f
    }

    private fun looksBinary(file: File): Boolean {
        val buf = ByteArray(256)
        val n = runCatching { FileInputStream(file).use { it.read(buf) } }.getOrDefault(0)
        for (idx in 0 until n) {
            if (buf[idx].toInt() == 0) return true
        }
        return false
    }

    companion object {
        val COMMANDS = setOf(
            "rg", "ripgrep", "diff", "xxd", "hexdump", "strings",
            "sha256sum", "sha1sum", "md5sum", "base64",
            "sqlite3", "dig", "nslookup", "host", "nc", "ss", "netstat", "http",
            "ollama", "codex", "llm"
        )

        private val SKIPPED_SEARCH_DIRS = setOf(".git", "build", ".gradle", "node_modules")

        fun normalizeBaseUrl(url: String): String =
            url.trim().trimEnd('/').let { u ->
                if (u.startsWith("http://") || u.startsWith("https://")) u else "http://$u"
            }

        fun loadOllamaUrl(homeDir: File): String {
            val f = File(homeDir, ".mint_ollama_url")
            return if (f.exists()) f.readText().trim().ifEmpty { "http://127.0.0.1:11434" }
            else "http://127.0.0.1:11434"
        }

        fun saveOllamaUrl(homeDir: File, url: String) {
            homeDir.mkdirs()
            File(homeDir, ".mint_ollama_url").writeText(normalizeBaseUrl(url))
        }

        fun loadCodexConfig(homeDir: File): CodexEndpointConfig {
            val f = File(homeDir, ".mint_codex.json")
            if (!f.exists()) {
                return CodexEndpointConfig(baseUrl = loadOllamaUrl(homeDir))
            }
            return runCatching {
                val obj = JSONObject(f.readText())
                CodexEndpointConfig(
                    provider = obj.optString("provider", "ollama"),
                    baseUrl = obj.optString("baseUrl", loadOllamaUrl(homeDir)),
                    model = obj.optString("model", "qwen2.5-coder:7b"),
                    apiKey = obj.optString("apiKey", "")
                )
            }.getOrDefault(CodexEndpointConfig(baseUrl = loadOllamaUrl(homeDir)))
        }

        fun saveCodexConfig(homeDir: File, cfg: CodexEndpointConfig) {
            homeDir.mkdirs()
            val json = JSONObject()
                .put("provider", cfg.provider)
                .put("baseUrl", normalizeBaseUrl(cfg.baseUrl))
                .put("model", cfg.model)
                .put("apiKey", cfg.apiKey)
            File(homeDir, ".mint_codex.json").writeText(json.toString(2))
        }

        fun globToRegex(glob: String): Regex {
            val sb = StringBuilder("^")
            glob.forEach { ch ->
                when (ch) {
                    '*' -> sb.append(".*")
                    '?' -> sb.append('.')
                    '.', '+', '(', ')', '|', '^', '$', '@', '%', '[', ']', '{', '}', '\\' -> sb.append('\\').append(ch)
                    else -> sb.append(ch)
                }
            }
            sb.append('$')
            return Regex(sb.toString(), RegexOption.IGNORE_CASE)
        }

        fun computeUnifiedDiff(
            nameA: String,
            linesA: List<String>,
            nameB: String,
            linesB: List<String>
        ): String {
            val n = linesA.size
            val m = linesB.size
            if (linesA == linesB) return ""
            // Bounded LCS DP for reasonably sized text files
            if (n > 1500 || m > 1500) {
                return "--- $nameA\n+++ $nameB\n@@ -1,$n +1,$m @@\n(Fichiers volumineux différents : $n vs $m lignes)\n"
            }
            val dp = Array(n + 1) { IntArray(m + 1) }
            for (i in n - 1 downTo 0) {
                for (j in m - 1 downTo 0) {
                    dp[i][j] = if (linesA[i] == linesB[j]) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
                }
            }
            val sb = StringBuilder()
            sb.append("--- ").append(nameA).append('\n')
            sb.append("+++ ").append(nameB).append('\n')
            sb.append("@@ -1,").append(n).append(" +1,").append(m).append(" @@\n")
            var i = 0
            var j = 0
            while (i < n && j < m) {
                if (linesA[i] == linesB[j]) {
                    sb.append(' ').append(linesA[i]).append('\n')
                    i++
                    j++
                } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                    sb.append('-').append(linesA[i]).append('\n')
                    i++
                } else {
                    sb.append('+').append(linesB[j]).append('\n')
                    j++
                }
            }
            while (i < n) sb.append('-').append(linesA[i++]).append('\n')
            while (j < m) sb.append('+').append(linesB[j++]).append('\n')
            return sb.toString()
        }

        fun formatHexDump(bytes: ByteArray, startOffset: Int = 0, plainHex: Boolean = false): String {
            if (plainHex) {
                return bytes.joinToString("") { "%02x".format(it) } + if (bytes.isNotEmpty()) "\n" else ""
            }
            val sb = StringBuilder()
            var i = 0
            while (i < bytes.size) {
                sb.append(String.format(Locale.US, "%08x: ", startOffset + i))
                val ascii = StringBuilder()
                for (col in 0 until 16) {
                    if (i + col < bytes.size) {
                        val b = bytes[i + col].toInt() and 0xFF
                        sb.append(String.format(Locale.US, "%02x", b))
                        ascii.append(if (b in 0x20..0x7E) b.toChar() else '.')
                    } else {
                        sb.append("  ")
                    }
                    if (col % 2 == 1) sb.append(' ')
                }
                sb.append(' ').append(ascii).append('\n')
                i += 16
            }
            return sb.toString()
        }

        fun extractPrintableStrings(bytes: ByteArray, minLen: Int = 4): List<String> {
            val out = mutableListOf<String>()
            val current = StringBuilder()
            for (b in bytes) {
                val c = b.toInt() and 0xFF
                if (c in 0x20..0x7E || c == 9) {
                    current.append(c.toChar())
                } else {
                    if (current.length >= minLen) out += current.toString()
                    current.clear()
                }
            }
            if (current.length >= minLen) out += current.toString()
            return out
        }

        private const val B64_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

        fun encodeBase64(data: ByteArray): String {
            if (data.isEmpty()) return ""
            val sb = StringBuilder(((data.size + 2) / 3) * 4)
            var i = 0
            while (i < data.size) {
                val b0 = data[i].toInt() and 0xFF
                val has1 = i + 1 < data.size
                val has2 = i + 2 < data.size
                val b1 = if (has1) data[i + 1].toInt() and 0xFF else 0
                val b2 = if (has2) data[i + 2].toInt() and 0xFF else 0
                val triplet = (b0 shl 16) or (b1 shl 8) or b2
                sb.append(B64_ALPHABET[(triplet ushr 18) and 0x3F])
                sb.append(B64_ALPHABET[(triplet ushr 12) and 0x3F])
                sb.append(if (has1) B64_ALPHABET[(triplet ushr 6) and 0x3F] else '=')
                sb.append(if (has2) B64_ALPHABET[triplet and 0x3F] else '=')
                i += 3
            }
            return sb.toString()
        }

        fun decodeBase64(text: String): ByteArray {
            val cleaned = text.filter { !it.isWhitespace() }
            if (cleaned.isEmpty()) return ByteArray(0)
            val baos = ByteArrayOutputStream()
            var i = 0
            while (i < cleaned.length) {
                val c0 = B64_ALPHABET.indexOf(cleaned[i])
                val c1 = B64_ALPHABET.indexOf(cleaned.getOrNull(i + 1) ?: 'A')
                val ch2 = cleaned.getOrNull(i + 2) ?: '='
                val ch3 = cleaned.getOrNull(i + 3) ?: '='
                val c2 = if (ch2 == '=') 0 else B64_ALPHABET.indexOf(ch2)
                val c3 = if (ch3 == '=') 0 else B64_ALPHABET.indexOf(ch3)
                require(c0 >= 0 && c1 >= 0 && c2 >= 0 && c3 >= 0) { "Caractère Base64 invalide" }
                val triplet = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
                baos.write((triplet ushr 16) and 0xFF)
                if (ch2 != '=') baos.write((triplet ushr 8) and 0xFF)
                if (ch3 != '=') baos.write(triplet and 0xFF)
                i += 4
            }
            return baos.toByteArray()
        }

        data class ProcNetEntry(val proto: String, val localAddr: String, val remoteAddr: String, val state: String)

        fun parseProcNetLine(proto: String, line: String): ProcNetEntry? {
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size < 4) return null
            val local = decodeProcNetAddr(parts[1]) ?: return null
            val remote = decodeProcNetAddr(parts[2]) ?: return null
            val stateHex = parts[3].uppercase(Locale.ROOT)
            val stateName = when (stateHex) {
                "01" -> "ESTAB"
                "02" -> "SYN-SENT"
                "03" -> "SYN-RECV"
                "04" -> "FIN-WAIT-1"
                "05" -> "FIN-WAIT-2"
                "06" -> "TIME-WAIT"
                "07" -> "CLOSE"
                "08" -> "CLOSE-WAIT"
                "09" -> "LAST-ACK"
                "0A" -> "LISTEN"
                "0B" -> "CLOSING"
                else -> stateHex
            }
            return ProcNetEntry(proto, local, remote, stateName)
        }

        private fun decodeProcNetAddr(hexPair: String): String? {
            val colon = hexPair.indexOf(':')
            if (colon <= 0) return null
            val ipHex = hexPair.substring(0, colon)
            val port = hexPair.substring(colon + 1).toIntOrNull(16) ?: return null
            val ipStr = if (ipHex.length == 8) {
                val v = ipHex.toLongOrNull(16) ?: return null
                "${v and 0xFF}.${(v ushr 8) and 0xFF}.${(v ushr 16) and 0xFF}.${(v ushr 24) and 0xFF}"
            } else if (ipHex.length == 32) {
                if (ipHex == "00000000000000000000000000000000") "[::]" else "[ipv6]"
            } else {
                ipHex
            }
            return "$ipStr:$port"
        }
    }
}
