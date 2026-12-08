package com.example.domain

import java.io.File

data class ElfInfo(
    val bits: Int,
    val machine: Int,
    val interpreter: String?
) {
    val archName: String
        get() = when (machine) {
            183 -> "aarch64"
            62 -> "x86_64"
            40 -> "arm"
            3 -> "x86"
            else -> "machine $machine"
        }

    /** Debian / generic Linux binaries load through a glibc loader at an absolute FHS path. */
    val usesGlibc: Boolean get() = interpreter?.contains("ld-linux") == true || interpreter?.startsWith("/lib") == true

    /** Android's own linker: the binary was built for bionic. */
    val usesBionic: Boolean get() = interpreter?.contains("/linker") == true
}

/** Minimal ELF header reader, used only to explain why an extracted binary cannot run. */
object ElfInspector {
    private const val PT_INTERP = 3L
    private const val HEAD_BYTES = 8192

    fun parse(file: File): ElfInfo? = runCatching {
        file.inputStream().use { input ->
            val buf = ByteArray(HEAD_BYTES)
            val n = input.read(buf)
            if (n <= 0) null else parse(buf.copyOf(n))
        }
    }.getOrNull()

    fun parse(b: ByteArray): ElfInfo? {
        if (b.size < 20 || b[0] != 0x7F.toByte() || b[1] != 'E'.code.toByte() || b[2] != 'L'.code.toByte() || b[3] != 'F'.code.toByte()) return null
        val bits = when (b[4].toInt()) { 1 -> 32; 2 -> 64; else -> return null }
        val little = when (b[5].toInt()) { 1 -> true; 2 -> false; else -> return null }
        fun u(offset: Int, size: Int): Long {
            if (offset < 0 || offset + size > b.size) return -1L
            var v = 0L
            for (i in 0 until size) {
                val byte = (b[if (little) offset + size - 1 - i else offset + i].toLong()) and 0xFF
                v = (v shl 8) or byte
            }
            return v
        }
        val machine = u(0x12, 2).toInt()
        val phoff = if (bits == 64) u(0x20, 8) else u(0x1C, 4)
        val phentsize = if (bits == 64) u(0x36, 2) else u(0x2A, 2)
        val phnum = if (bits == 64) u(0x38, 2) else u(0x2C, 2)
        var interpreter: String? = null
        if (phoff > 0 && phentsize > 0 && phnum in 1..64) {
            for (i in 0 until phnum.toInt()) {
                val ph = (phoff + i * phentsize).toInt()
                if (u(ph, 4) != PT_INTERP) continue
                val off = if (bits == 64) u(ph + 8, 8) else u(ph + 4, 4)
                val size = if (bits == 64) u(ph + 32, 8) else u(ph + 16, 4)
                if (off >= 0 && size > 0 && off + size <= b.size) {
                    interpreter = String(b, off.toInt(), size.toInt(), Charsets.UTF_8).trimEnd('\u0000')
                }
                break
            }
        }
        return ElfInfo(bits, machine, interpreter)
    }

    /**
     * User-facing explanation. Two independent barriers exist, and fixing the first one would not
     * make the binary run: Android forbids execve() from app data (SELinux, target >= 29), and
     * Debian binaries are built for glibc while Android only provides bionic.
     */
    fun explain(command: String, path: String, info: ElfInfo, deviceAbis: List<String>): String {
        val lines = mutableListOf<String>()
        lines += "$command : exécution impossible (ELF ${info.bits}-bit ${info.archName}${info.interpreter?.let { ", chargeur $it" } ?: ""})."
        lines += "  1. Android interdit execve() sur les fichiers du dossier de données de l'application (SELinux, cible ≥ 29) : $path"
        when {
            info.usesGlibc ->
                lines += "  2. Ce binaire vise glibc / Debian ; Android fournit bionic, il ne démarrerait pas même sans cette restriction."
            info.usesBionic ->
                lines += "  2. Ce binaire vise bionic (Android) : seule la restriction ci-dessus l'empêche de démarrer."
        }
        val deviceArch = deviceAbis.firstOrNull()?.let { abiToMachine(it) }
        if (deviceArch != null && info.archName != deviceArch) {
            lines += "  3. Architecture incompatible : appareil ${deviceAbis.first()}, binaire ${info.archName}."
        }
        lines += "Outils utilisables : voir « which <commande> » ; commandes système, outils intégrés (git, rg, curl, jq, sqlite3…) et scripts."
        return lines.joinToString("\n")
    }

    private fun abiToMachine(abi: String): String? = when (abi) {
        "arm64-v8a" -> "aarch64"
        "x86_64" -> "x86_64"
        "armeabi-v7a", "armeabi" -> "arm"
        "x86" -> "x86"
        else -> null
    }
}
