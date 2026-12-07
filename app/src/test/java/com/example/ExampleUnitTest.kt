package com.example

import com.example.data.runtime.DebianRootfsRepository
import com.example.data.runtime.LocalDebianRuntimeDriver
import com.example.data.runtime.RealAptEngine
import com.example.model.DesktopEnvironment
import com.example.model.ExecutionBackend
import com.example.model.PanelPosition
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class ExampleUnitTest {

    @Test
    fun `username sanitization preserves safe linux identifier`() {
        assertEquals("mint", DebianRootfsRepository.sanitizeUsername(""))
        assertEquals("alex_dev-1", DebianRootfsRepository.sanitizeUsername("Alex_Dev-1!@#"))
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
        assertEquals("Éditeur d'images", com.example.model.MintAppId.IMAGE_EDITOR.titleFr)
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
}
