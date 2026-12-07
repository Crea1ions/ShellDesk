package com.example.data.runtime

import com.example.model.DesktopEnvironment
import com.example.model.ExecutionBackend

/**
 * Contrats d'abstraction alignés sur l'Architecture de référence V1 :
 * - Moteur d'exécution : PRoot (ou alternatives tawcroot / AVF)
 * - Affichage : Smithay + Wayland + compatibilité XWayland
 * - Audio : PipeWire
 * - Rootfs : Debian ARM64
 */
interface ExecutionDriver {
    val backend: ExecutionBackend
    fun statusSummary(): String
    fun isNativeLibraryLoaded(): Boolean
}

interface WaylandSurfaceHost {
    val compositorName: String
    val xWaylandActive: Boolean
    fun describeSession(environment: DesktopEnvironment): String
}

interface PipeWireAudioBridge {
    val isActive: Boolean
    fun describeSink(): String
}

interface RootfsManager {
    val distributionName: String
    val architecture: String
    fun getRootfsVirtualPath(): String
}

class LocalDebianRuntimeDriver(
    override val backend: ExecutionBackend,
    override val xWaylandActive: Boolean,
    override val isActive: Boolean,
    private val rootDirPath: String
) : ExecutionDriver, WaylandSurfaceHost, PipeWireAudioBridge, RootfsManager {

    override val compositorName: String = "Compose M3 Desktop"
    override val distributionName: String = "ShellDesk Workspace — Android ARM64"
    override val architecture: String = "aarch64"

    override fun isNativeLibraryLoaded(): Boolean = false

    override fun statusSummary(): String = when (backend) {
        ExecutionBackend.PROOT -> "Natif Android + JVM (conforme Play)"
        ExecutionBackend.TAWCROOT -> "Hybride SSH / VNC (hôte Linux)"
        ExecutionBackend.AVF -> "AVF (mode d'architecture virtualisation prêt)"
    }

    override fun describeSession(environment: DesktopEnvironment): String {
        val x11Status = if (xWaylandActive) "XWayland actif" else "Wayland pur"
        return "${environment.label} • ${environment.compositorLabel} • $x11Status"
    }

    override fun describeSink(): String {
        return if (isActive) {
            "PipeWire 1.2.4 → Pont Audio Android (48 kHz / Stéréo)"
        } else {
            "PipeWire en pause"
        }
    }

    override fun getRootfsVirtualPath(): String = rootDirPath
}
