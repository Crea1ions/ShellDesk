package com.example

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * C7 / P0 : sonde d'exécution depuis le domaine SELinux réel de l'app (pas run-as).
 * Mesure uniquement : aucune assertion sur les hypothèses, tout est journalisé sous le tag C7PROBE.
 *   adb logcat -c
 *   adb shell am instrument -w -e class com.example.ExecutionProbeTest com.shelldesk.desktop.test/androidx.test.runner.AndroidJUnitRunner
 *   adb logcat -d -s C7PROBE
 */
@RunWith(AndroidJUnit4::class)
class ExecutionProbeTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val probeDir = File(context.filesDir, "c7probe").apply { mkdirs() }

    private fun log(label: String, value: String) = Log.i(TAG, "$label | $value")

    private fun exec(vararg cmd: String): String = try {
        val p = ProcessBuilder(*cmd).directory(probeDir).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText().trim().take(400).replace('\n', ' ')
        if (!p.waitFor(10, TimeUnit.SECONDS)) { p.destroyForcibly(); "TIMEOUT" }
        else "exit=${p.exitValue()} out=$out"
    } catch (e: Exception) {
        "EXEC_FAIL ${e.javaClass.simpleName}: ${e.message}"
    }

    @Test fun p0_1_selinuxContext() {
        log("app.context", File("/proc/self/attr/current").readText().trim('\u0000', '\n', ' '))
        log("child.id", exec("/system/bin/sh", "-c", "id; cat /proc/self/attr/current"))
        log("sdk", "device=${android.os.Build.VERSION.SDK_INT} target=${context.applicationInfo.targetSdkVersion}")
    }

    @Test fun p0_2_binaryCopiedIntoFilesDir() {
        val copy = File(probeDir, "toybox")
        File("/system/bin/toybox").copyTo(copy, overwrite = true)
        log("copy.setExecutable", copy.setExecutable(true, true).toString())
        log("system.reference", exec("/system/bin/toybox", "echo", "system-ok"))
        log("linker64.reference", exec("/system/bin/linker64", "/system/bin/toybox", "echo", "linker-system-ok"))
        log("copy.direct", exec(copy.absolutePath, "echo", "direct-ok"))
        log("copy.viaShell", exec("/system/bin/sh", "-c", "${copy.absolutePath} echo shell-ok"))
        log("copy.viaLinker64", exec("/system/bin/linker64", copy.absolutePath, "echo", "linker-ok"))
    }

    @Test fun p0_3_scriptInFilesDir() {
        val script = File(probeDir, "hello.sh")
        script.writeText("#!/system/bin/sh\necho script-ok\n")
        script.setExecutable(true, true)
        log("script.direct", exec(script.absolutePath))
        log("script.viaSh", exec("/system/bin/sh", script.absolutePath))
    }

    @Test fun p0_4_nativeLibraryDir() {
        val dir = File(context.applicationInfo.nativeLibraryDir)
        log("nativeLibraryDir", "${dir.absolutePath} exists=${dir.exists()}")
        val files = dir.listFiles().orEmpty()
        if (files.isEmpty()) log("nativeLib", "aucun fichier sur disque")
        files.forEach { log("nativeLib", "${it.name} size=${it.length()} canExec=${it.canExecute()}") }
        log("sourceDir", context.applicationInfo.sourceDir)
    }

    @Test fun p1_bundledExecutableInNativeLibraryDir() {
        val exe = File(context.applicationInfo.nativeLibraryDir, "libc7hello.so")
        log("p1.file", "exists=${exe.exists()} size=${exe.length()} canExec=${exe.canExecute()}")
        log("p1.label", exec("/system/bin/ls", "-Z", exe.absolutePath))
        log("p1.direct", exec(exe.absolutePath, "arg1"))
        log("p1.viaShell", exec("/system/bin/sh", "-c", "${exe.absolutePath} arg1"))
        log("p0.label.filesDir", exec("/system/bin/ls", "-Zd", probeDir.absolutePath))
    }

    companion object { private const val TAG = "C7PROBE" }
}
