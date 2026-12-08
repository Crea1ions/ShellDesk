package com.example.domain

import android.system.Os
import java.io.File

/** Linux signal numbers (identical on every Android ABI). */
object ProcessSignals {
    const val SIGINT = 2
    const val SIGKILL = 9
    const val SIGTERM = 15
}

fun interface ProcessSignaler {
    fun send(pid: Int, signal: Int)

    companion object {
        val DEFAULT = ProcessSignaler { pid, signal -> runCatching { Os.kill(pid, signal) } }
    }
}

/** Reads the process hierarchy from /proc, which an app can always do for its own uid. */
object ProcessTree {

    /** All descendants of [rootPid], deepest first, so children are signalled before their parents. */
    fun descendants(rootPid: Int, procRoot: File = File("/proc")): List<Int> {
        val children = HashMap<Int, MutableList<Int>>()
        procRoot.listFiles().orEmpty().forEach { dir ->
            val pid = dir.name.toIntOrNull() ?: return@forEach
            val ppid = parentPid(File(dir, "stat")) ?: return@forEach
            children.getOrPut(ppid) { mutableListOf() }.add(pid)
        }
        val ordered = ArrayList<Int>()
        val queue = ArrayDeque(listOf(rootPid))
        val seen = hashSetOf(rootPid)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            children[current].orEmpty().forEach { child ->
                if (seen.add(child)) {
                    ordered += child
                    queue.addLast(child)
                }
            }
        }
        return ordered.asReversed()
    }

    // "pid (comm) S ppid ...": comm may itself contain spaces and parentheses, so anchor on the last ')'.
    private fun parentPid(stat: File): Int? = runCatching {
        val text = stat.readText()
        text.substring(text.lastIndexOf(')') + 1).trim().split(' ').getOrNull(1)?.toIntOrNull()
    }.getOrNull()
}
