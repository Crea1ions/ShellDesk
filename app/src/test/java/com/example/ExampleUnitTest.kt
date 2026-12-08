package com.example

import com.example.data.runtime.DebianRootfsRepository
import com.example.data.runtime.LocalDebianRuntimeDriver
import com.example.data.runtime.RealAptEngine
import com.example.model.DesktopEnvironment
import com.example.model.ExecutionBackend
import com.example.model.PanelPosition
import com.example.model.supportsMultipleWindows
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import com.example.data.runtime.ShellIdentity.UsernameError
import com.example.domain.SyntaxKind
import com.example.domain.ToolSource
import com.example.model.FileOpenTarget
import com.example.model.showInLauncher
import com.example.model.supportsMultipleWindows
import org.junit.Test
import java.io.ByteArrayInputStream

class ExampleUnitTest {

    @Test
    fun `username sanitization preserves safe linux identifier`() {
        assertEquals("mint", DebianRootfsRepository.sanitizeUsername(""))
        assertEquals("alex_dev-1", DebianRootfsRepository.sanitizeUsername("Alex_Dev-1!@#"))
    }

    @Test
    fun `username validation refuses instead of rewriting and builds one shared prompt`() {
        val v = com.example.data.runtime.ShellIdentity::validateUsername
        assertEquals(null, v("mint", emptyList()))
        assertEquals(null, v("dev_user-2", emptyList()))
        assertEquals(UsernameError.EMPTY, v("", emptyList()))
        assertEquals(UsernameError.INVALID_START, v("1abc", emptyList()))
        assertEquals(UsernameError.INVALID_START, v("Alice", emptyList()))
        assertEquals(UsernameError.INVALID_CHARS, v("dev user", emptyList()))
        assertEquals(UsernameError.INVALID_CHARS, v("aliCe", emptyList()))
        assertEquals(UsernameError.TOO_LONG, v("a".repeat(33), emptyList()))
        assertEquals(UsernameError.RESERVED, v("root", emptyList()))
        assertEquals(UsernameError.TAKEN, v("mint", listOf("mint")))
        assertEquals("shelldesk@alice:~$ ", com.example.data.runtime.ShellIdentity.prompt("alice", "~"))
        assertEquals("alice@shelldesk.local", com.example.data.runtime.ShellIdentity.gitEmail("alice"))
    }

    @Test
    fun `file open resolver sends text and code files to the text editor and only special types elsewhere`() {
        val r = com.example.model.FileOpenResolver::resolve
        assertEquals(FileOpenTarget.DIRECTORY, r("Projets", true))
        assertEquals(FileOpenTarget.TEXT_EDITOR, r("notes.txt", false))
        assertEquals(FileOpenTarget.TEXT_EDITOR, r("README.md", false))
        assertEquals(FileOpenTarget.TEXT_EDITOR, r("main.kt", false))
        assertEquals(FileOpenTarget.TEXT_EDITOR, r("Makefile", false))
        assertEquals(FileOpenTarget.IMAGE, r("Photo.JPG", false))
        assertEquals(FileOpenTarget.ZIP_ARCHIVE, r("a.ZIP", false))
        assertEquals(FileOpenTarget.DEB_PACKAGE, r("tool_1.0_arm64.deb", false))
    }

    @Test
    fun `only the text editor and the image viewer are hidden from the launcher and it stays a registered multi-window app`() {
        val hidden = com.example.model.MintAppId.entries.filter { !it.showInLauncher }
        assertEquals(listOf(com.example.model.MintAppId.EDITOR, com.example.model.MintAppId.IMAGE_VIEWER), hidden)
        assertTrue(com.example.model.MintAppId.CODE_IDE.showInLauncher)
        assertTrue(com.example.model.MintAppId.EDITOR.supportsMultipleWindows())
    }

    @Test
    fun `syntax highlighter colors comments strings numbers and keywords per language`() {
        fun kinds(text: String, lang: com.example.domain.CodeLanguage?) =
            com.example.domain.SyntaxHighlighter.highlight(text, lang).map { it.kind to text.substring(it.start, it.end) }

        assertEquals(
            listOf(SyntaxKind.KEYWORD to "val", SyntaxKind.NUMBER to "42", SyntaxKind.STRING to "\"a // b\"", SyntaxKind.COMMENT to "// done"),
            kinds("val x = 42 + \"a // b\" // done", com.example.domain.CodeLanguage.KOTLIN).filter { it.second != "x" }
        )
        assertEquals(
            listOf(SyntaxKind.COMMENT to "/* a\nb */", SyntaxKind.KEYWORD to "fn"),
            kinds("/* a\nb */ fn", com.example.domain.CodeLanguage.RUST)
        )
        // Rust lifetime is not a char literal, a real char literal is.
        assertEquals(listOf(SyntaxKind.KEYWORD to "fn"), kinds("fn f<'a>(x: &'a str)", com.example.domain.CodeLanguage.RUST))
        assertEquals(listOf(SyntaxKind.STRING to "'x'"), kinds("'x'", com.example.domain.CodeLanguage.KOTLIN))
        assertEquals(
            listOf(SyntaxKind.COMMENT to "# note", SyntaxKind.KEYWORD to "def", SyntaxKind.STRING to "\"\"\"doc\n\"\"\""),
            kinds("# note\ndef f():\n    \"\"\"doc\n\"\"\"", com.example.domain.CodeLanguage.PYTHON).filter { it.second != "f" }
        )
        // '#' inside a shell expansion is not a comment; JSON literals are keywords.
        assertEquals(emptyList<Pair<com.example.domain.SyntaxKind, String>>(), kinds("echo \$#", null))
        assertEquals(listOf(SyntaxKind.KEYWORD to "echo"), kinds("echo \$#", com.example.domain.CodeLanguage.SHELL))
        assertEquals(
            listOf(SyntaxKind.STRING to "\"k\"", SyntaxKind.KEYWORD to "true", SyntaxKind.NUMBER to "1.5"),
            kinds("{\"k\": true, \"n\": 1.5}", com.example.domain.CodeLanguage.JSON).filter { it.second != "\"n\"" }
        )
        assertEquals(com.example.domain.CodeLanguage.PYTHON, com.example.domain.CodeLanguage.forFileName("tool.PY"))
        assertEquals(null, com.example.domain.CodeLanguage.forFileName("README.md"))
        assertTrue(
            com.example.domain.SyntaxHighlighter.highlight(
                "val a = 1\n".repeat(com.example.domain.SyntaxHighlighter.MAX_HIGHLIGHT_CHARS), com.example.domain.CodeLanguage.KOTLIN
            ).isEmpty()
        )
    }

    @Test
    fun `tool registry resolves system before jvm before extracted files and lists consistent names`() {
        val base = java.nio.file.Files.createTempDirectory("registry").toFile()
        try {
            val sys = java.io.File(base, "sys").apply { mkdirs() }
            val extracted = java.io.File(base, "mint").apply { mkdirs() }
            java.io.File(sys, "toy").writeText("x")
            java.io.File(extracted, "myscript").writeText("x")
            val registry = com.example.domain.ToolRegistry(
                jvmSupports = { it == "git" || it == "toy" },
                jvmNames = { setOf("git", "toy") },
                systemDirs = listOf(sys.absolutePath),
                mintRootBinDirs = { listOf(extracted.absolutePath) }
            )
            assertEquals(ToolSource.SYSTEM, registry.resolve("toy").source)
            assertEquals(java.io.File(sys, "toy").absolutePath, registry.resolve("toy").path)
            assertEquals(ToolSource.JVM, registry.resolve("/usr/bin/git").source)
            assertEquals(ToolSource.MINT_ROOT, registry.resolve("myscript").source)
            assertEquals(ToolSource.NOT_FOUND, registry.resolve("nothing").source)
            assertEquals(ToolSource.SHELLDESK_APT, registry.resolve("apt").source)
            assertEquals(ToolSource.SHELLDESK_BUILTIN, registry.resolve("exit").source)
            assertEquals(ToolSource.GUI_BRIDGE, registry.resolve("visionneuse").source)
            assertEquals(ToolSource.GUI_BRIDGE, registry.resolve("nano").source)
            assertTrue(registry.isHandledInProcess("git"))
            assertFalse(registry.isHandledInProcess("toy"))
            assertEquals(null, registry.describe("nothing"))
            assertTrue(registry.describe("git")!!.contains("intégrée"))
            val names = registry.commandNames()
            assertTrue(names.containsAll(listOf("toy", "git", "myscript", "apt", "visionneuse", "fichiers")))
            assertFalse("removed image editor alias must not be proposed", "dessin" in names)
        } finally {
            base.deleteRecursively()
        }
    }

    @Test
    fun `process tree lists descendants deepest first and survives odd process names`() {
        val proc = java.nio.file.Files.createTempDirectory("proc").toFile()
        try {
            fun stat(pid: Int, comm: String, ppid: Int) {
                java.io.File(proc, "$pid").mkdirs()
                java.io.File(proc, "$pid/stat").writeText("$pid ($comm) S $ppid $pid 0 0 -1")
            }
            stat(100, "sh", 1)
            stat(200, "my (weird) name", 100)
            stat(300, "sleep", 200)
            stat(400, "other", 1)
            java.io.File(proc, "self").mkdirs()
            assertEquals(listOf(300, 200), com.example.domain.ProcessTree.descendants(100, proc))
            assertEquals(emptyList<Int>(), com.example.domain.ProcessTree.descendants(300, proc))
        } finally {
            proc.deleteRecursively()
        }
    }

    @Test
    fun `elf inspector explains both barriers for a glibc binary and the architecture mismatch`() {
        val interp = "/lib/ld-linux-aarch64.so.1\u0000".toByteArray()
        val elf = ByteArray(256)
        elf[0] = 0x7F; elf[1] = 'E'.code.toByte(); elf[2] = 'L'.code.toByte(); elf[3] = 'F'.code.toByte()
        elf[4] = 2; elf[5] = 1
        elf[0x12] = 62 // x86_64
        elf[0x20] = 64 // e_phoff
        elf[0x36] = 56 // e_phentsize
        elf[0x38] = 1  // e_phnum
        elf[64] = 3    // PT_INTERP
        elf[64 + 8] = 200.toByte() // p_offset (little endian)
        elf[64 + 32] = interp.size.toByte() // p_filesz
        interp.copyInto(elf, 200)

        val info = com.example.domain.ElfInspector.parse(elf)!!
        assertEquals(64, info.bits)
        assertEquals("x86_64", info.archName)
        assertEquals("/lib/ld-linux-aarch64.so.1", info.interpreter)
        assertTrue(info.usesGlibc)
        assertFalse(info.usesBionic)

        val text = com.example.domain.ElfInspector.explain("tool", "/data/x/tool", info, listOf("arm64-v8a"))
        assertTrue(text.contains("SELinux"))
        assertTrue(text.contains("glibc"))
        assertTrue(text.contains("Architecture incompatible"))
        assertEquals(null, com.example.domain.ElfInspector.parse(ByteArray(32)))
    }

    private class FakePtyPreference(override var experimentalEnabled: Boolean = false) : com.example.domain.pty.PtyPreference

    @Test
    fun `pty availability is probed once, cached, and can be marked failed`() {
        var calls = 0
        val ok = com.example.domain.pty.PtyAvailability { calls++ }
        assertEquals(com.example.domain.pty.PtyStatus.Available, ok.status())
        assertEquals(com.example.domain.pty.PtyStatus.Available, ok.status())
        assertEquals(1, calls)
        ok.markFailed("spawn refused")
        assertEquals(com.example.domain.pty.PtyStatus.Unavailable("spawn refused"), ok.status())

        val missing = com.example.domain.pty.PtyAvailability {
            throw ExceptionInInitializerError(UnsatisfiedLinkError("dlopen failed: library \"libtermux.so\" not found"))
        }
        val status = missing.status() as com.example.domain.pty.PtyStatus.Unavailable
        assertTrue(status.reason, status.reason.startsWith("UnsatisfiedLinkError: dlopen failed"))
    }

    @Test
    fun `terminal backend falls back to line mode unless the pty is enabled and available`() {
        val pref = FakePtyPreference(false)
        var available = true
        val selector = com.example.domain.pty.TerminalBackendSelector(
            pref,
            com.example.domain.pty.PtyAvailability { if (!available) throw UnsatisfiedLinkError("no lib") }
        )
        val line = com.example.domain.pty.TerminalBackendKind.LINE
        val pty = com.example.domain.pty.TerminalBackendKind.PTY

        assertEquals(line, selector.decide().kind) // default: off
        pref.experimentalEnabled = true
        assertEquals(pty, selector.decide().kind)

        available = false
        val unavailable = com.example.domain.pty.TerminalBackendSelector(
            pref,
            com.example.domain.pty.PtyAvailability { throw UnsatisfiedLinkError("no lib") }
        ).decide()
        assertEquals(line, unavailable.kind)
        assertTrue(unavailable.reason.contains("repli sur le mode ligne"))
    }

    @Test
    fun `pty command runner wraps commands and parses the completion marker`() {
        val runner = com.example.domain.pty.PtyCommandRunner
        val script = runner.wrap("echo hi")
        assertTrue(script.startsWith("echo hi\n"))
        assertTrue(script.contains(runner.MARKER))

        assertEquals(null, runner.parse("hello\nwor"))
        assertEquals(null, runner.parse("${runner.MARKER}x"))
        val done = runner.parse("hello\nworld\n\n${runner.MARKER}3\n[Process completed (code 3) - press Enter]")!!
        assertEquals(listOf("hello", "world"), done.output)
        assertEquals(3, done.exitCode)
        assertFalse(done.timedOut)

        val noOutput = runner.parse("\n${runner.MARKER}0")!!
        assertEquals(emptyList<String>(), noOutput.output)
        assertEquals(0, noOutput.exitCode)

        val exited = runner.parseWithoutMarker("bye\n[Process completed (code 7) - press Enter]", 7, timedOut = false)
        assertEquals(listOf("bye"), exited.output)
        assertEquals(7, exited.exitCode)
        assertTrue(runner.parseWithoutMarker("partial", null, timedOut = true).timedOut)
    }

    @Test
    fun `pty environment adds terminal variables and the shelldesk prompt`() {
        val env = com.example.domain.pty.PtyEnvironment.build(mapOf("HOME" to "/h", "TERM" to "dumb"), "alice")
        assertEquals("/h", env["HOME"])
        assertEquals("xterm-256color", env["TERM"])
        assertEquals("truecolor", env["COLORTERM"])
        assertEquals("shelldesk@alice:\\w\\$ ", env["PS1"])
    }

    @Test
    fun `runtime driver describes V1 stack accurately`() {
        val driver = LocalDebianRuntimeDriver(
            backend = ExecutionBackend.PROOT,
            xWaylandActive = true,
            isActive = true,
            rootDirPath = "/data/user/0/app/files/mint_root"
        )
        assertEquals("aarch64", driver.architecture)
        assertTrue(driver.statusSummary().contains("Natif Android"))
        assertTrue(driver.describeSession(DesktopEnvironment.CINNAMON).contains("XWayland actif"))
        assertTrue(driver.describeSink().contains("PipeWire"))
        assertFalse(driver.isNativeLibraryLoaded())
        assertEquals(listOf("bottom", "top"), PanelPosition.entries.map { it.id })
    }

    @Test
    fun `parsePackagesStream parses real Debian Packages stanza format`() = runBlocking {
        val samplePackages = """
            Package: curl
            Version: 7.88.1-10+deb12u8
            Architecture: arm64
            Maintainer: Alessandro Ghedini <ghedo@debian.org>
            Installed-Size: 412
            Depends: libc6 (>= 2.34), libcurl4 (= 7.88.1-10+deb12u8), zlib1g (>= 1:1.1.4)
            Section: web
            Filename: pool/main/c/curl/curl_7.88.1-10+deb12u8_arm64.deb
            Size: 304212
            SHA256: abcdef1234567890
            Description: command line tool for transferring data with URL syntax
             curl is a command line tool for transferring data with URLs.
             .
             Supports HTTP, HTTPS, FTP and more.

            Package: neofetch
            Version: 7.1.0-4
            Architecture: all
            Section: utils
            Filename: pool/main/n/neofetch/neofetch_7.1.0-4_all.deb
            Size: 77524
            Description: Shows Linux System Info with Distribution Logo

        """.trimIndent()

        val parsed = mutableListOf<com.example.data.db.AptPackageEntity>()
        val count = RealAptEngine.parsePackagesStream(
            input = ByteArrayInputStream(samplePackages.toByteArray()),
            repoComponent = "main",
            installedMap = emptyMap()
        ) { batch ->
            parsed += batch
        }

        assertEquals(2, count)
        val curl = parsed[0]
        assertEquals("curl", curl.packageName)
        assertEquals("7.88.1-10+deb12u8", curl.version)
        assertEquals("arm64", curl.architecture)
        assertEquals("web", curl.section)
        assertEquals(412L, curl.installedSizeKb)
        assertEquals(304212L, curl.downloadSizeBytes)
        assertEquals("pool/main/c/curl/curl_7.88.1-10+deb12u8_arm64.deb", curl.filename)
        assertEquals("abcdef1234567890", curl.sha256)
        assertTrue(curl.description.contains("Supports HTTP, HTTPS"))

        val deps = RealAptEngine.parsePrimaryDependencies(curl.depends)
        assertEquals(listOf("libc6", "libcurl4", "zlib1g"), deps)

        val neofetch = parsed[1]
        assertEquals("all", neofetch.architecture)
        assertEquals("utils", neofetch.section)
    }

    @Test
    fun `parseControlFields extracts deb control metadata`() {
        val control = """
            Package: tree
            Version: 2.1.0-1
            Architecture: arm64
            Installed-Size: 120
            Description: displays an indented directory tree
        """.trimIndent()
        val fields = RealAptEngine.parseControlFields(control)
        assertEquals("tree", fields["package"])
        assertEquals("2.1.0-1", fields["version"])
        assertEquals("arm64", fields["architecture"])
    }

    @Test
    fun `shell tokenizer and pipeline parser handle quotes pipes and redirections`() {
        val env = mapOf("HOME" to "/data/mint/home/mint", "USER" to "mint")
        val tokens = com.example.domain.ShellEngine.tokenizeShellWords(
            "curl -s -H \"Accept: application/json\" 'https://example.com/a|b' \$HOME/out",
            env
        )
        assertEquals(
            listOf("curl", "-s", "-H", "Accept: application/json", "https://example.com/a|b", "/data/mint/home/mint/out"),
            tokens
        )

        val (pipeline, redir) = com.example.domain.ShellEngine.extractTopLevelRedirection(
            "tree -L 2 | grep 'foo>bar' >> out.txt"
        )
        assertEquals("tree -L 2 | grep 'foo>bar'", pipeline)
        assertEquals("out.txt", redir?.targetPath)
        assertTrue(redir?.append == true)

        val stages = com.example.domain.ShellEngine.splitTopLevelStages(pipeline, '|')
        assertEquals(listOf("tree -L 2 ", " grep 'foo>bar'"), stages)

        val stmts = com.example.domain.ShellEngine.splitTopLevelStatements("apt update && tree -L 2; echo 'a;b'")
        assertEquals(3, stmts.size)
        assertEquals("apt update", stmts[0].command)
        assertEquals("&&", stmts[1].operatorBefore)
        assertEquals(";", stmts[2].operatorBefore)
    }

    @Test
    fun `apt tool runner supports tree curl git dev investigation ollama and llm utilities`() {
        val expected = listOf(
            "git", "tree", "curl", "wget", "jq", "file", "unzip", "xz", "zstd",
            "rg", "diff", "xxd", "strings", "sha256sum", "base64", "sqlite3",
            "dig", "nc", "ss", "http", "ollama", "llm", "codex"
        )
        expected.forEach { cmd ->
            assertTrue("Missing command $cmd", cmd in com.example.domain.AptToolRunner.SUPPORTED_COMMANDS)
        }
        assertEquals("Éditeur de code", com.example.model.MintAppId.CODE_IDE.titleFr)
        assertEquals("Visionneuse d'images", com.example.model.MintAppId.IMAGE_VIEWER.titleFr)
        assertEquals("Client IA / LLM", com.example.model.MintAppId.OLLAMA_CODEX.titleFr)
        assertEquals("Navigateur Web", com.example.model.MintAppId.BROWSER.titleFr)
        assertEquals("Éditeur de texte", com.example.model.MintAppId.EDITOR.titleFr)
        assertEquals("Fichiers", com.example.model.MintAppId.FILES.titleFr)
    }

    @Test
    fun `dev tools diff xxd strings base64 and proc net parsing work accurately`() {
        val diff = com.example.domain.DevToolsRunner.computeUnifiedDiff(
            "a.txt", listOf("line1", "line2", "line3"),
            "b.txt", listOf("line1", "line2_edit", "line3", "line4")
        )
        assertTrue(diff.contains("--- a.txt"))
        assertTrue(diff.contains("-line2"))
        assertTrue(diff.contains("+line2_edit"))
        assertTrue(diff.contains("+line4"))

        val hex = com.example.domain.DevToolsRunner.formatHexDump("Mint!".toByteArray())
        assertTrue(hex.contains("4d69 6e74 21"))
        assertTrue(hex.contains("Mint!"))

        val payload = byteArrayOf(0x00, 0x01) + "ELF_HEADER_OK".toByteArray() + byteArrayOf(0x00, 0x02)
        val extracted = com.example.domain.DevToolsRunner.extractPrintableStrings(payload, minLen = 4)
        assertEquals(listOf("ELF_HEADER_OK"), extracted)

        val encoded = com.example.domain.DevToolsRunner.encodeBase64("Linux Mint ARM64".toByteArray())
        assertEquals("TGludXggTWludCBBUk02NA==", encoded)
        assertEquals("Linux Mint ARM64", String(com.example.domain.DevToolsRunner.decodeBase64(encoded)))

        val sock = com.example.domain.DevToolsRunner.parseProcNetLine(
            "tcp",
            "   0: 0100007F:2C56 00000000:0000 0A 00000000:00000000 00:00000000 00000000  1000"
        )
        assertEquals("127.0.0.1:11350", sock?.localAddr)
        assertEquals("LISTEN", sock?.state)

        val glob = com.example.domain.DevToolsRunner.globToRegex("*.py")
        assertTrue(glob.matches("main.py"))
        assertFalse(glob.matches("main.kt"))
    }

    @Test
    fun `gguf header validation vnc des encryption ssh ansi strip and lfm3 preset work accurately`() {
        assertTrue(com.example.domain.LocalLlmEngine.isValidGgufHeader(byteArrayOf(0x47, 0x47, 0x55, 0x46, 0x03, 0x00)))
        assertFalse(com.example.domain.LocalLlmEngine.isValidGgufHeader(byteArrayOf(0x7F, 0x45, 0x4C, 0x46)))
        assertFalse(com.example.domain.LocalLlmEngine.isValidGgufHeader(byteArrayOf(0x47, 0x47)))

        assertEquals(0x80.toByte(), com.example.domain.VncRfbClient.reverseByteBits(0x01.toByte()))
        assertEquals(0x55.toByte(), com.example.domain.VncRfbClient.reverseByteBits(0xAA.toByte()))
        val challenge = ByteArray(16) { it.toByte() }
        val response1 = com.example.domain.VncRfbClient.encryptVncChallenge(challenge, "secret12")
        val response2 = com.example.domain.VncRfbClient.encryptVncChallenge(challenge, "secret12")
        assertEquals(16, response1.size)
        assertTrue(response1.contentEquals(response2))
        assertFalse(response1.contentEquals(challenge))

        assertEquals("mint@linux:~$ ls", com.example.domain.SshSessionManager.stripAnsi("\u001B[32mmint@linux\u001B[0m:~$ ls"))

        assertEquals("Bureau distant", com.example.model.MintAppId.REMOTE_DESKTOP.titleFr)
        val lfm3 = com.example.data.db.MintDatabase.defaultLocalModels.firstOrNull { it.id == "lfm3-1.7b-q4_k_m" }
        assertTrue(lfm3 != null && lfm3.fileName == "LFM3-1.7B-Q4_K_M.gguf")
    }

    @Test
    fun `window model supports multi-instance for core apps and enforces minimum dimensions`() {
        val multi = listOf(
            com.example.model.MintAppId.FILES,
            com.example.model.MintAppId.TERMINAL,
            com.example.model.MintAppId.EDITOR
        )
        multi.forEach { app ->
            assertTrue(app.supportsMultipleWindows())
        }
        assertFalse(com.example.model.MintAppId.SETTINGS.supportsMultipleWindows())
        assertFalse(com.example.model.MintAppId.BROWSER.supportsMultipleWindows())

        com.example.model.MintAppId.entries.forEach { app ->
            val win = com.example.model.DesktopWindow(id = "w-${app.name}", appId = app, title = app.titleFr)
            assertTrue(win.minWidthDp >= 260f)
            assertTrue(win.minHeightDp >= 180f)
        }
    }

    @Test
    fun `shell window metrics classifies compact medium expanded and tight height accurately`() {
        val compact = com.example.ui.theme.ShellWindowMetrics(windowId = "1", widthDp = 340f, heightDp = 240f)
        assertEquals(com.example.ui.theme.ShellWindowSizeClass.COMPACT, compact.sizeClass)
        assertTrue(compact.isCompact)
        assertTrue(compact.isTightHeight)

        val medium = com.example.ui.theme.ShellWindowMetrics(windowId = "2", widthDp = 500f, heightDp = 420f)
        assertEquals(com.example.ui.theme.ShellWindowSizeClass.MEDIUM, medium.sizeClass)
        assertFalse(medium.isCompact)
        assertFalse(medium.isTightHeight)

        val expanded = com.example.ui.theme.ShellWindowMetrics(windowId = "3", widthDp = 720f, heightDp = 560f)
        assertEquals(com.example.ui.theme.ShellWindowSizeClass.EXPANDED, expanded.sizeClass)
        assertFalse(expanded.isCompactOrMedium)
    }

    @Test
    fun `desktop ui state isolates file search and editor state per window`() {
        val state = com.example.ui.viewmodel.DesktopUiState(
            fileWindowStates = mapOf(
                "win-a" to com.example.ui.viewmodel.FileManagerWindowState(
                    currentPath = "/home/mint/Projets",
                    searchQuery = "main",
                    isSearchActive = true
                ),
                "win-b" to com.example.ui.viewmodel.FileManagerWindowState(
                    currentPath = "/home/mint/Documents",
                    searchQuery = "",
                    isSearchActive = false
                )
            ),
            editorWindowStates = mapOf(
                "ed-1" to com.example.ui.viewmodel.EditorWindowState(filePath = "/home/mint/a.txt", content = "alpha", dirty = true),
                "ed-2" to com.example.ui.viewmodel.EditorWindowState(filePath = "/home/mint/b.txt", content = "beta", dirty = false)
            )
        )

        assertEquals("/home/mint/Projets", state.fileStateFor("win-a").currentPath)
        assertTrue(state.fileStateFor("win-a").isSearchActive)
        assertEquals("main", state.fileStateFor("win-a").searchQuery)

        assertEquals("/home/mint/Documents", state.fileStateFor("win-b").currentPath)
        assertFalse(state.fileStateFor("win-b").isSearchActive)
        assertEquals("", state.fileStateFor("win-b").searchQuery)

        assertEquals("alpha", state.editorStateFor("ed-1").content)
        assertTrue(state.editorStateFor("ed-1").dirty)
        assertEquals("beta", state.editorStateFor("ed-2").content)
        assertFalse(state.editorStateFor("ed-2").dirty)
    }

    @Test
    fun `single click tab selection raises window zIndex and activeWindowId immediately across 3 and 5 windows`() {
        fun makeMaximized(id: String, app: com.example.model.MintAppId, z: Int) =
            com.example.model.DesktopWindow(
                id = id,
                appId = app,
                title = app.titleFr,
                workspace = 1,
                stateMode = com.example.model.WindowStateMode.MAXIMIZED,
                zIndex = z
            )

        // Scenario 1-5: 3 maximized windows (portrait smartphone)
        var windows = listOf(
            makeMaximized("w1", com.example.model.MintAppId.TERMINAL, 11),
            makeMaximized("w2", com.example.model.MintAppId.FILES, 12),
            makeMaximized("w3", com.example.model.MintAppId.EDITOR, 13)
        )
        var activeId: String? = "w3"
        var zSeed = 13

        fun assertFront(expectedId: String) {
            assertEquals(expectedId, activeId)
            val topWindow = windows
                .filter { it.stateMode != com.example.model.WindowStateMode.MINIMIZED }
                .maxByOrNull { it.zIndex }
            assertEquals(expectedId, topWindow?.id)
            // Ensure no other visible window shares or exceeds top zIndex
            val expectedZ = topWindow!!.zIndex
            assertTrue(windows.filter { it.id != expectedId }.all { it.zIndex < expectedZ })
        }

        // Click 1st tab -> single click must immediately bring w1 to front
        var res = com.example.ui.viewmodel.DesktopWindowManager.selectOrToggleWindow(
            windows, activeId, 1, "w1", zSeed, isCompactViewport = true
        )
        windows = res.windows; activeId = res.activeWindowId; zSeed = res.nextZIndex
        assertFront("w1")

        // Click 3rd tab -> single click brings w3 to front
        res = com.example.ui.viewmodel.DesktopWindowManager.selectOrToggleWindow(
            windows, activeId, 1, "w3", zSeed, isCompactViewport = true
        )
        windows = res.windows; activeId = res.activeWindowId; zSeed = res.nextZIndex
        assertFront("w3")

        // Click 2nd tab -> single click brings w2 to front
        res = com.example.ui.viewmodel.DesktopWindowManager.selectOrToggleWindow(
            windows, activeId, 1, "w2", zSeed, isCompactViewport = true
        )
        windows = res.windows; activeId = res.activeWindowId; zSeed = res.nextZIndex
        assertFront("w2")

        // Rapid alternating between the 3 windows
        listOf("w1", "w3", "w2", "w1", "w2", "w3").forEach { target ->
            res = com.example.ui.viewmodel.DesktopWindowManager.selectOrToggleWindow(
                windows, activeId, 1, target, zSeed, isCompactViewport = true
            )
            windows = res.windows; activeId = res.activeWindowId; zSeed = res.nextZIndex
            assertFront(target)
        }

        // Scenario 6: 5 open windows
        windows = windows + listOf(
            makeMaximized("w4", com.example.model.MintAppId.BROWSER, zSeed + 1),
            makeMaximized("w5", com.example.model.MintAppId.SETTINGS, zSeed + 2)
        )
        zSeed += 2
        activeId = "w5"
        listOf("w1", "w4", "w2", "w5", "w3").forEach { target ->
            res = com.example.ui.viewmodel.DesktopWindowManager.selectOrToggleWindow(
                windows, activeId, 1, target, zSeed, isCompactViewport = true
            )
            windows = res.windows; activeId = res.activeWindowId; zSeed = res.nextZIndex
            assertFront(target)
        }

        // Scenario 7 & 8: Minimize active window w3 and restore it (portrait MAXIMIZED preserved)
        res = com.example.ui.viewmodel.DesktopWindowManager.selectOrToggleWindow(
            windows, activeId, 1, "w3", zSeed, isCompactViewport = true
        )
        windows = res.windows; activeId = res.activeWindowId; zSeed = res.nextZIndex
        assertEquals(com.example.model.WindowStateMode.MINIMIZED, windows.first { it.id == "w3" }.stateMode)
        assertTrue(windows.first { it.id == "w3" }.wasMaximizedBeforeMinimize)
        assertEquals("w5", activeId)

        // Single click on minimized w3 tab restores it immediately to front and keeps MAXIMIZED state
        res = com.example.ui.viewmodel.DesktopWindowManager.selectOrToggleWindow(
            windows, activeId, 1, "w3", zSeed, isCompactViewport = true
        )
        windows = res.windows; activeId = res.activeWindowId; zSeed = res.nextZIndex
        assertFront("w3")
        assertEquals(com.example.model.WindowStateMode.MAXIMIZED, windows.first { it.id == "w3" }.stateMode)
    }

    @Test
    fun `landscape normal window minimize and restore preserves normal floating mode`() {
        var windows = listOf(
            com.example.model.DesktopWindow(
                id = "land-1",
                appId = com.example.model.MintAppId.FILES,
                title = "Fichiers",
                stateMode = com.example.model.WindowStateMode.NORMAL,
                zIndex = 11
            ),
            com.example.model.DesktopWindow(
                id = "land-2",
                appId = com.example.model.MintAppId.TERMINAL,
                title = "Terminal",
                stateMode = com.example.model.WindowStateMode.NORMAL,
                zIndex = 12
            )
        )
        var activeId: String? = "land-2"
        var zSeed = 12

        // Minimize land-2
        var res = com.example.ui.viewmodel.DesktopWindowManager.selectOrToggleWindow(
            windows, activeId, 1, "land-2", zSeed, isCompactViewport = false
        )
        windows = res.windows; activeId = res.activeWindowId; zSeed = res.nextZIndex
        assertEquals("land-1", activeId)
        assertEquals(com.example.model.WindowStateMode.MINIMIZED, windows.first { it.id == "land-2" }.stateMode)

        // Restore land-2 on single click -> NORMAL mode preserved and zIndex highest
        res = com.example.ui.viewmodel.DesktopWindowManager.selectOrToggleWindow(
            windows, activeId, 1, "land-2", zSeed, isCompactViewport = false
        )
        windows = res.windows; activeId = res.activeWindowId; zSeed = res.nextZIndex
        assertEquals("land-2", activeId)
        assertEquals(com.example.model.WindowStateMode.NORMAL, windows.first { it.id == "land-2" }.stateMode)
        assertTrue(windows.first { it.id == "land-2" }.zIndex > windows.first { it.id == "land-1" }.zIndex)
    }
}
