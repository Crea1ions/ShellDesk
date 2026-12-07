package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AptPackageEntity
import com.example.data.db.MintDatabase
import com.example.data.runtime.DebianRootfsRepository
import com.example.data.runtime.MintRepository
import com.example.data.runtime.SystemTelemetryProvider
import com.example.domain.ShellEngine
import com.example.domain.ShellSessionCallbacks
import com.example.model.TerminalLine
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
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
}
