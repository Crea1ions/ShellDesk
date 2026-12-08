package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AptPackageEntity
import com.example.data.db.MintDatabase
import com.example.data.runtime.DebianRootfsRepository
import com.example.data.runtime.MintRepository
import com.example.data.runtime.SystemTelemetryProvider
import com.example.data.db.StackConfigEntity
import com.example.domain.ProcessSignaler
import com.example.domain.ShellEngine
import com.example.domain.ShellSessionCallbacks
import com.example.model.MintAccent
import com.example.model.MintAppId
import com.example.model.PanelPosition
import com.example.model.WallpaperPreset
import com.example.model.TerminalLine
import com.example.ui.viewmodel.CodeTab
import com.example.ui.viewmodel.DesktopViewModel
import com.example.ui.viewmodel.UnsavedCloseDecision
import com.example.ui.viewmodel.UnsavedFollowUp
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private lateinit var context: Context
    private lateinit var database: MintDatabase
    private lateinit var repository: MintRepository
    private lateinit var shell: ShellEngine

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, MintDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val rootfs = DebianRootfsRepository(context)
        val telemetry = SystemTelemetryProvider(context)
        repository = MintRepository(database, rootfs, telemetry)
        shell = ShellEngine(repository)
        runBlocking { repository.initializeIfNeeded() }
    }

    @After
    fun teardown() {
        database.close()
        java.io.File(repository.rootfs.physicalRootPath).deleteRecursively()
        // The ViewModel uses the process-wide database singleton: keep tests independent.
        runBlocking(kotlinx.coroutines.Dispatchers.IO) { MintDatabase.getInstance(context).clearAllTables() }
    }

    private fun createInitialProfile(username: String = "mint") = runBlocking {
        repository.createInitialProfile(username, "Test", true, "mint_green", "mint_silk", "bottom", 1.0f)
    }

    /** Starts a ViewModel and completes the first-run wizard when it asks for the initial profile. */
    private fun readyViewModel(username: String = "mint"): DesktopViewModel {
        val viewModel = DesktopViewModel(context as android.app.Application)
        awaitCondition { viewModel.uiState.value.isReady }
        if (viewModel.uiState.value.needsProfileSetup) {
            viewModel.completeFirstRunSetup(
                username, "Test", true, MintAccent.MINT_GREEN, WallpaperPreset.MINT_SILK_DARK,
                PanelPosition.BOTTOM, true, 1.0f
            )
            awaitCondition { viewModel.uiState.value.activeProfile.username == username && !viewModel.uiState.value.needsProfileSetup }
        }
        return viewModel
    }

    @Test
    fun `app name matches ShellDesk`() {
        val appName = context.getString(R.string.app_name)
        assertEquals("ShellDesk", appName)
    }

    @Test
    fun `main activity launches without crash`() {
        val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertTrue(!activity.isFinishing)
        controller.pause().stop().destroy()
    }

    @Test
    fun `apt search queries Room catalog cleanly`() = runBlocking {
        database.aptPackageDao().insertOne(
            AptPackageEntity(
                packageName = "neofetch",
                version = "7.1.0-4",
                architecture = "all",
                section = "utils",
                description = "Shows Linux System Info",
                filename = "pool/main/n/neofetch/neofetch_7.1.0-4_all.deb"
            )
        )
        val lines = mutableListOf<TerminalLine>()
        shell.attachCallbacks(
            ShellSessionCallbacks(
                onAppendLine = { lines += it },
                onClearScreen = { lines.clear() },
                onCwdChanged = {},
                onOpenApp = { _, _ -> },
                onClearHistory = {}
            )
        )
        shell.submitInput("apt search neofetch")
        assertTrue(lines.any { it.text.contains("neofetch/main,all") })
    }

    @Test
    fun `desktop Bureau directory is blank by default and setup starts uncompleted`() = runBlocking {
        createInitialProfile("mint").getOrThrow()
        val desktopNodes = repository.rootfs.listDirectory("/home/mint/Bureau", showHidden = true)
        assertTrue("Desktop Bureau should be blank by default", desktopNodes.isEmpty())

        val config = database.stackConfigDao().getConfigOnce()
        assertTrue(config != null)
        assertEquals(false, config!!.hasCompletedSetup)
        assertEquals(true, config.showSidebarByDefault)

        repository.updateStackConfig(hasCompletedSetup = true, showSidebarByDefault = true)
        val updated = database.stackConfigDao().getConfigOnce()
        assertEquals(true, updated!!.hasCompletedSetup)

        val profile = database.userProfileDao().getActiveProfileOnce()
        assertEquals("TERMINAL,FILES,CODE_IDE,REMOTE_DESKTOP,OLLAMA_CODEX,BROWSER,SOFTWARE,SETTINGS", profile!!.pinnedAppsCsv)
    }

    private fun awaitCondition(timeoutMs: Long = 15_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Condition not met within ${timeoutMs}ms" }
            shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
    }

    @Test
    fun `opening a file in the text editor never overwrites unsaved edits of an existing editor window`() = runBlocking {
        val viewModel = readyViewModel()
        viewModel.repository.rootfs.writeTextFile("/home/mint/Documents/a.txt", "alpha")
        viewModel.repository.rootfs.writeTextFile("/home/mint/Documents/b.txt", "beta")

        viewModel.openFileInEditor("/home/mint/Documents/a.txt")
        awaitCondition {
            viewModel.uiState.value.windows.any { it.appId == MintAppId.EDITOR } &&
                viewModel.uiState.value.editorWindowStates.values.any { it.content == "alpha" }
        }
        val first = viewModel.uiState.value.windows.first { it.appId == MintAppId.EDITOR }
        viewModel.updateEditorContent("alpha edited", windowId = first.id)

        viewModel.openFileInEditor("/home/mint/Documents/b.txt")
        awaitCondition {
            viewModel.uiState.value.editorWindowStates.values.any { it.content == "beta" }
        }

        val state = viewModel.uiState.value
        val firstState = state.editorWindowStates.getValue(first.id)
        assertEquals("/home/mint/Documents/a.txt", firstState.filePath)
        assertEquals("alpha edited", firstState.content)
        assertTrue(firstState.dirty)
        assertEquals(2, state.windows.count { it.appId == MintAppId.EDITOR })
    }

    private fun openDirtyEditor(viewModel: DesktopViewModel, path: String): String {
        runBlocking { viewModel.repository.rootfs.writeTextFile(path, "original") }
        viewModel.openFileInEditor(path)
        awaitCondition { viewModel.uiState.value.editorWindowStates.values.any { it.filePath == path && it.content == "original" } }
        val windowId = viewModel.uiState.value.windows.first { it.appId == MintAppId.EDITOR }.id
        viewModel.updateEditorContent("changed", windowId = windowId)
        return windowId
    }

    @Test
    fun `closing a dirty text editor asks first and honors cancel discard and save`() = runBlocking {
        val viewModel = readyViewModel()
        val path = "/home/mint/Documents/close.txt"
        val windowId = openDirtyEditor(viewModel, path)

        viewModel.requestCloseWindow(windowId)
        assertEquals(windowId, viewModel.uiState.value.unsavedClosePrompt?.windowId)
        viewModel.resolveUnsavedClose(UnsavedCloseDecision.CANCEL)
        assertEquals(null, viewModel.uiState.value.unsavedClosePrompt)
        assertEquals("changed", viewModel.uiState.value.editorWindowStates.getValue(windowId).content)

        viewModel.requestCloseWindow(windowId)
        viewModel.resolveUnsavedClose(UnsavedCloseDecision.DISCARD)
        awaitCondition { viewModel.uiState.value.windows.none { it.id == windowId } }
        assertEquals("original", viewModel.repository.rootfs.readTextFile(path).getOrThrow())

        val secondId = openDirtyEditor(viewModel, path)
        viewModel.requestCloseWindow(secondId)
        viewModel.resolveUnsavedClose(UnsavedCloseDecision.SAVE)
        awaitCondition { viewModel.uiState.value.windows.none { it.id == secondId } }
        assertEquals("changed", viewModel.repository.rootfs.readTextFile(path).getOrThrow())
    }

    @Test
    fun `closing a clean text editor needs no confirmation and exit checks minimized dirty editors`() = runBlocking {
        val viewModel = readyViewModel()
        val path = "/home/mint/Documents/exit.txt"
        val windowId = openDirtyEditor(viewModel, path)

        viewModel.minimizeWindow(windowId)
        viewModel.requestExitApp()
        assertTrue(viewModel.uiState.value.unsavedClosePrompt?.followUp == UnsavedFollowUp.ExitApp)
        assertTrue(!viewModel.uiState.value.exitRequested)
        viewModel.resolveUnsavedClose(UnsavedCloseDecision.DISCARD)
        awaitCondition { viewModel.uiState.value.exitRequested }

        viewModel.consumeExitRequest()
        val cleanId = run {
            viewModel.openFileInEditor(path)
            awaitCondition { viewModel.uiState.value.windows.any { it.appId == MintAppId.EDITOR } }
            viewModel.uiState.value.windows.first { it.appId == MintAppId.EDITOR }.id
        }
        awaitCondition { viewModel.uiState.value.editorWindowStates[cleanId]?.content == "original" }
        viewModel.requestCloseWindow(cleanId)
        assertEquals(null, viewModel.uiState.value.unsavedClosePrompt)
        assertTrue(viewModel.uiState.value.windows.none { it.id == cleanId })
    }

    @Test
    fun `switching user asks about every dirty editor and cancel keeps the session`() = runBlocking {
        val viewModel = readyViewModel()
        val firstId = openDirtyEditor(viewModel, "/home/mint/Documents/u1.txt")
        viewModel.openApp(MintAppId.EDITOR, "/home/mint/Documents/u1.txt", forceNewWindow = true)
        awaitCondition { viewModel.uiState.value.windows.count { it.appId == MintAppId.EDITOR } == 2 }
        val secondId = viewModel.uiState.value.windows.first { it.appId == MintAppId.EDITOR && it.id != firstId }.id
        awaitCondition { viewModel.uiState.value.editorWindowStates[secondId]?.content == "original" }
        viewModel.updateEditorContent("second change", windowId = secondId)

        val other = viewModel.repository.createUserProfile("alice", "Alice", "Utilisateur", "", 0).getOrThrow()
        viewModel.switchUser(other.id)
        assertEquals(UnsavedFollowUp.SwitchUser(other.id), viewModel.uiState.value.unsavedClosePrompt?.followUp)
        viewModel.resolveUnsavedClose(UnsavedCloseDecision.CANCEL)
        assertEquals(2, viewModel.uiState.value.windows.size)
        assertEquals("mint", viewModel.uiState.value.activeProfile.username)

        viewModel.switchUser(other.id)
        viewModel.resolveUnsavedClose(UnsavedCloseDecision.DISCARD)
        awaitCondition { viewModel.uiState.value.unsavedClosePrompt != null && viewModel.uiState.value.windows.size == 1 }
        viewModel.resolveUnsavedClose(UnsavedCloseDecision.DISCARD)
        awaitCondition { viewModel.uiState.value.activeProfile.username == "alice" }
        assertTrue(viewModel.uiState.value.windows.isEmpty())
    }

    @Test
    fun `first start creates no profile and no home until the initial profile is created`() = runBlocking {
        assertTrue(!repository.hasProfiles())
        assertTrue(repository.rootfs.listDirectory("/home").isEmpty())

        assertTrue(createInitialProfile("Bad Name").isFailure)
        assertTrue(createInitialProfile("root").isFailure)
        assertTrue(!repository.hasProfiles())

        val created = createInitialProfile("alice").getOrThrow()
        assertEquals("alice", created.username)
        assertTrue(repository.rootfs.exists("/home/alice/Documents"))
        assertTrue(!repository.rootfs.exists("/home/mint"))
        assertEquals("alice", database.userProfileDao().getActiveProfileOnce()!!.username)
        assertTrue(createInitialProfile("bob").isFailure)
    }

    @Test
    fun `wizard completion creates the chosen username and full name stays editable while username does not change`() = runBlocking {
        val viewModel = DesktopViewModel(context as android.app.Application)
        awaitCondition { viewModel.uiState.value.isReady }
        assertTrue(viewModel.uiState.value.needsProfileSetup)

        // Theme previews before the profile exists stay in memory.
        viewModel.updateThemePreferences(darkTheme = false)
        assertEquals(false, viewModel.uiState.value.activeProfile.darkTheme)

        viewModel.completeFirstRunSetup(
            "alice", "Alice Martin", false, MintAccent.TEAL, WallpaperPreset.MINT_SILK_DARK,
            PanelPosition.BOTTOM, true, 1.0f
        )
        awaitCondition { viewModel.uiState.value.activeProfile.username == "alice" && viewModel.uiState.value.stackConfig.hasCompletedSetup }
        val profile = viewModel.uiState.value.activeProfile
        assertEquals("Alice Martin", profile.fullName)
        assertEquals("teal", profile.accentId)
        assertEquals(false, profile.darkTheme)
        assertTrue(!viewModel.uiState.value.needsProfileSetup)
        assertTrue(!viewModel.repository.rootfs.exists("/home/mint"))

        viewModel.renameFullName(profile.id, "Alice M.")
        awaitCondition { viewModel.uiState.value.activeProfile.fullName == "Alice M." }
        assertEquals("alice", viewModel.uiState.value.activeProfile.username)
        viewModel.renameFullName(profile.id, "   ")
        awaitCondition { viewModel.uiState.value.snackbarMessage != null }
        assertEquals("Alice M.", viewModel.uiState.value.activeProfile.fullName)
    }

    @Test
    fun `terminal prompt echo uses the shelldesk identity`() = runBlocking {
        val lines = mutableListOf<TerminalLine>()
        shell.attachCallbacks(
            ShellSessionCallbacks(
                onAppendLine = { lines += it },
                onClearScreen = {},
                onCwdChanged = {},
                onOpenApp = { _, _ -> },
                onClearHistory = {}
            )
        )
        shell.submitInput("whoami")
        assertEquals("shelldesk@mint:/$ whoami", lines.first().text)
    }

    @Test
    fun `new accounts refuse invalid or duplicate identifiers instead of rewriting them`() = runBlocking {
        createInitialProfile("mint").getOrThrow()
        assertTrue(repository.createUserProfile("Dev User", "Dev", "Standard", "", 0).isFailure)
        assertTrue(repository.createUserProfile("mint", "Dup", "Standard", "", 0).isFailure)
        assertTrue(repository.createUserProfile("dev", "Dev", "Standard", "", 0).isSuccess)
    }

    @Test
    fun `opening a code file from the file manager uses the text editor and reopening focuses the same window`() = runBlocking {
        val viewModel = readyViewModel()
        val path = "/home/mint/Documents/script.py"
        viewModel.repository.rootfs.writeTextFile(path, "print(1)")
        val node = viewModel.repository.rootfs.getNode(path)!!

        viewModel.openNode(node)
        awaitCondition { viewModel.uiState.value.editorWindowStates.values.any { it.filePath == path && it.content == "print(1)" } }
        assertTrue(viewModel.uiState.value.windows.none { it.appId == MintAppId.CODE_IDE })
        val editor = viewModel.uiState.value.windows.single { it.appId == MintAppId.EDITOR }
        viewModel.updateEditorContent("print(2)", windowId = editor.id)

        viewModel.minimizeWindow(editor.id)
        viewModel.openNode(node)
        awaitCondition { viewModel.uiState.value.activeWindowId == editor.id }
        assertEquals(1, viewModel.uiState.value.windows.count { it.appId == MintAppId.EDITOR })
        assertEquals("print(2)", viewModel.uiState.value.editorWindowStates.getValue(editor.id).content)
    }

    @Test
    fun `reopening the same target in an open code editor window bumps the open request`() = runBlocking {
        val viewModel = readyViewModel()
        val path = "/home/mint/Documents/same.py"
        viewModel.repository.rootfs.writeTextFile(path, "x = 1")

        viewModel.openApp(MintAppId.CODE_IDE, path)
        val first = viewModel.uiState.value.windows.single { it.appId == MintAppId.CODE_IDE }
        assertEquals(path, first.targetPath)

        viewModel.openApp(MintAppId.CODE_IDE, path)
        val second = viewModel.uiState.value.windows.single { it.appId == MintAppId.CODE_IDE }
        assertEquals(first.openRequestId + 1, second.openRequestId)

        viewModel.openApp(MintAppId.CODE_IDE)
        assertEquals(second.openRequestId, viewModel.uiState.value.windows.single { it.appId == MintAppId.CODE_IDE }.openRequestId)
    }

    @Test
    fun `opening an image from the file manager uses the read-only image viewer`() = runBlocking {
        val viewModel = readyViewModel()
        val path = "/home/mint/Images/photo.png"
        viewModel.repository.rootfs.writeTextFile(path, "not-really-a-png")
        val node = viewModel.repository.rootfs.getNode(path)!!

        viewModel.openNode(node)
        val window = viewModel.uiState.value.windows.single { it.appId == MintAppId.IMAGE_VIEWER }
        assertEquals(path, window.targetPath)
        assertTrue(viewModel.uiState.value.windows.none { it.appId == MintAppId.EDITOR })
    }

    @Test
    fun `code editor tabs live in the view model and are dropped with their window`() = runBlocking {
        val viewModel = readyViewModel()
        viewModel.openApp(MintAppId.CODE_IDE)
        val windowId = viewModel.uiState.value.windows.single { it.appId == MintAppId.CODE_IDE }.id

        val tab = CodeTab("/home/mint/Documents/a.kt", "a.kt", "fun main() {}", dirty = true)
        viewModel.updateCodeState(windowId) { it.copy(tabs = it.tabs + tab, activePath = tab.virtualPath) }
        val restored = viewModel.uiState.value.codeStateFor(windowId)
        assertEquals(listOf(tab), restored.tabs)
        assertEquals(tab.virtualPath, restored.activePath)

        viewModel.closeWindow(windowId)
        assertTrue(viewModel.uiState.value.codeWindowStates.isEmpty())
        viewModel.updateCodeState(windowId) { it.copy(tabs = listOf(tab)) }
        assertTrue(viewModel.uiState.value.codeWindowStates.isEmpty())
    }

    // --- Real shell scenarios (the host /bin/sh stands in for /system/bin/sh) ---

    private val hostSignaler = ProcessSignaler { pid, signal ->
        ProcessBuilder("/bin/sh", "-c", "kill -$signal $pid").start().waitFor()
    }

    private class MemoryPtyPreference(override var experimentalEnabled: Boolean = false) : com.example.domain.pty.PtyPreference

    private fun hostShell(
        lines: MutableList<TerminalLine>,
        pref: com.example.domain.pty.PtyPreference = MemoryPtyPreference(),
        availability: com.example.domain.pty.PtyAvailability = com.example.domain.pty.PtyAvailability { }
    ): ShellEngine {
        val engine = ShellEngine(
            repository, shellPath = "/bin/sh", signaler = hostSignaler,
            ptyPreference = pref, ptyAvailability = availability
        )
        engine.attachCallbacks(
            ShellSessionCallbacks(
                onAppendLine = { synchronized(lines) { lines += it } },
                onClearScreen = {},
                onCwdChanged = {},
                onOpenApp = { _, _ -> },
                onClearHistory = {}
            )
        )
        return engine
    }

    private fun waitUntil(timeoutMs: Long = 15_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Condition not met within ${timeoutMs}ms" }
            Thread.sleep(25)
        }
    }

    private fun texts(lines: MutableList<TerminalLine>) = synchronized(lines) { lines.map { it.text } }

    @Test
    fun `pipeline through an external stage does not deadlock when stderr is larger than the pipe buffer`() {
        val lines = mutableListOf<TerminalLine>()
        val engine = hostShell(lines)
        val script = java.io.File(context.cacheDir, "noisy.sh").apply {
            writeText("i=0\nwhile [ \$i -lt 4000 ]; do echo \"xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx\$i\" >&2; i=\$((i+1)); done\necho finished\n")
        }
        val worker = Thread { runBlocking { engine.submitInput("whoami | /bin/sh ${script.absolutePath}") } }
        worker.start()
        worker.join(30_000)
        assertTrue("pipeline blocked on a full stderr pipe", !worker.isAlive)
        assertTrue(texts(lines).contains("finished"))
        assertEquals(4000, synchronized(lines) { lines.count { it.type == com.example.model.TerminalLineType.ERROR } })
    }

    @Test
    fun `ctrl c stops the running command but keeps the shell session and its variables`() {
        val lines = mutableListOf<TerminalLine>()
        val engine = hostShell(lines)
        runBlocking { engine.startOrResetSession("mint", StackConfigEntity(), null) }

        runBlocking { engine.submitInput("FOO=survives") }
        waitUntil { !engine.isCommandRunning.value }
        runBlocking { engine.submitInput("/bin/sleep 60") }
        waitUntil { engine.isCommandRunning.value }
        Thread.sleep(500) // let `sleep` actually start

        val started = System.currentTimeMillis()
        runBlocking { engine.interruptCurrentCommand() }
        assertTrue("Ctrl+C took too long", System.currentTimeMillis() - started < 10_000)
        assertTrue(!engine.isCommandRunning.value)
        assertTrue(texts(lines).contains("^C"))

        runBlocking { engine.submitInput("echo value=\$FOO") }
        waitUntil { texts(lines).contains("value=survives") }
        runBlocking { engine.closeSession() }
    }

    @Test
    fun `an extracted ELF binary explains why it cannot run and leaves the shell alive`() {
        val lines = mutableListOf<TerminalLine>()
        val engine = hostShell(lines)
        runBlocking { engine.startOrResetSession("mint", StackConfigEntity(), null) }

        val interp = "/lib/ld-linux-aarch64.so.1\u0000".toByteArray()
        val elf = ByteArray(256)
        elf[0] = 0x7F; elf[1] = 'E'.code.toByte(); elf[2] = 'L'.code.toByte(); elf[3] = 'F'.code.toByte()
        elf[4] = 2; elf[5] = 1; elf[0x12] = 183.toByte()
        elf[0x20] = 64; elf[0x36] = 56; elf[0x38] = 1; elf[64] = 3; elf[64 + 8] = 200.toByte(); elf[64 + 32] = interp.size.toByte()
        interp.copyInto(elf, 200)
        val bin = java.io.File(repository.rootfs.physicalRootPath, "usr/bin/fakeelf").apply {
            parentFile?.mkdirs()
            writeBytes(elf)
        }

        runBlocking { engine.submitInput("fakeelf --version") }
        waitUntil { !engine.isCommandRunning.value && texts(lines).any { it.contains("glibc") } }
        val output = texts(lines).joinToString("\n")
        assertTrue(output.contains("SELinux"))
        assertTrue(output.contains("glibc"))
        assertTrue(output.contains(bin.absolutePath))
        assertEquals(126, engine.lastExitCode.value)

        runBlocking { engine.submitInput("echo still-alive") }
        waitUntil { texts(lines).contains("still-alive") }
        runBlocking { engine.closeSession() }
    }

    @Test
    fun `pty is off by default and pty run refuses until it is enabled`() {
        val lines = mutableListOf<TerminalLine>()
        val pref = MemoryPtyPreference()
        val engine = hostShell(lines, pref)
        runBlocking { engine.submitInput("pty status") }
        assertTrue(texts(lines).any { it.contains("désactivé") })
        runBlocking { engine.submitInput("pty run echo should-not-run") }
        assertTrue(texts(lines).any { it.contains("pty on") })
        assertTrue(texts(lines).none { it == "should-not-run" })
        assertEquals(1, engine.lastExitCode.value)

        runBlocking { engine.submitInput("pty on") }
        assertTrue(pref.experimentalEnabled)
        runBlocking { engine.submitInput("pty off") }
        assertTrue(!pref.experimentalEnabled)
    }

    @Test
    fun `pty run falls back to the line mode when the pty is reported unavailable`() {
        val lines = mutableListOf<TerminalLine>()
        val engine = hostShell(
            lines,
            MemoryPtyPreference(true),
            com.example.domain.pty.PtyAvailability { throw UnsatisfiedLinkError("libtermux.so not found") }
        )
        runBlocking { engine.startOrResetSession("mint", StackConfigEntity(), null) }
        runBlocking { engine.submitInput("pty run echo via-line-mode") }
        waitUntil { texts(lines).contains("via-line-mode") }
        assertTrue(texts(lines).any { it.contains("repli sur le mode ligne") })
        runBlocking { engine.closeSession() }
    }

    @Test
    fun `pty run falls back at runtime when the spawn fails and remembers the failure`() {
        val lines = mutableListOf<TerminalLine>()
        // Reported available, but the JVM has no libtermux: starting the session throws, as a SELinux denial would.
        val availability = com.example.domain.pty.PtyAvailability { }
        val engine = hostShell(lines, MemoryPtyPreference(true), availability)
        runBlocking { engine.startOrResetSession("mint", StackConfigEntity(), null) }
        // The PTY session is created on the main looper: keep it running (idle) while the command is submitted.
        val worker = Thread { runBlocking { engine.submitInput("pty run echo after-spawn-failure") } }
        worker.start()
        awaitCondition { texts(lines).contains("after-spawn-failure") }
        worker.join(10_000)
        assertTrue(texts(lines).toString(), texts(lines).any { it.contains("PTY impossible à démarrer") })
        assertTrue(availability.status() is com.example.domain.pty.PtyStatus.Unavailable)
        runBlocking { engine.closeSession() }
    }

    @Test
    fun `the native pty library is not loadable on the host JVM so the shared probe reports unavailable`() {
        assertTrue(com.example.domain.pty.PtyAvailability().status() is com.example.domain.pty.PtyStatus.Unavailable)
    }
}
