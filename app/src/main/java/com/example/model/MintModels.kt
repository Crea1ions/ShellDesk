package com.example.model

import androidx.compose.ui.graphics.Color

enum class DisplayMode(val labelFr: String) {
    AUTO("Automatique"),
    SMARTPHONE("Ergonomie compacte"),
    TABLET("Ergonomie tablette"),
    PC("Ergonomie bureau / moniteur")
}

enum class ResolvedDisplayMode(val labelFr: String) {
    SMARTPHONE("Bureau compact"),
    TABLET("Bureau tablette"),
    PC("Bureau étendu")
}

enum class ExecutionBackend(val id: String, val label: String, val descriptionFr: String) {
    PROOT("proot", "Natif Android + JVM (Défaut)", "Shell /system/bin/sh, outils Kotlin/JVM et moteur IA NDK conformes Play."),
    TAWCROOT("tawcroot", "Hybride SSH / VNC (Hôte Linux)", "Déporte les vrais logiciels desktop sur un PC ou serveur Linux via SSH/VNC."),
    AVF("avf", "AVF (Virtualisation matérielle)", "Profil préparé pour appareils supportant Android Virtualization Framework.")
}

enum class DesktopEnvironment(val id: String, val label: String, val compositorLabel: String, val descriptionFr: String) {
    CINNAMON("cinnamon", "Bureau Classique (ShellDesk)", "Compose M3", "Bureau complet avec barre des tâches, menu d'applications et fenêtres."),
    XFCE_LABWC("xfce_labwc", "Mode Compact (Minimal)", "Compose M3", "Disposition épurée et rapide optimisée pour petits écrans.")
}

enum class PanelPosition(val id: String, val labelFr: String) {
    BOTTOM("bottom", "En bas (Classique)"),
    TOP("top", "En haut")
}

enum class MintAccent(val id: String, val labelFr: String, val primary: Color, val primaryDark: Color) {
    MINT_GREEN("mint_green", "Vert Émeraude", Color(0xFF87CF3E), Color(0xFF5EA529)),
    TEAL("teal", "Sarcelle", Color(0xFF2EC4B6), Color(0xFF1F9D91)),
    BLUE("blue", "Bleu Océan", Color(0xFF4EA8DE), Color(0xFF2B7CB3)),
    AMBER("amber", "Ambre Doré", Color(0xFFF4A261), Color(0xFFD17B38)),
    CORAL("coral", "Corail", Color(0xFFE76F51), Color(0xFFC44D31))
}

enum class WallpaperPreset(val id: String, val labelFr: String) {
    MINT_SILK_DARK("mint_silk", "Soie Sombre"),
    EMERALD_AURORA("emerald_aurora", "Aurore Boréale"),
    OBSIDIAN_GRID("obsidian_grid", "Grille Anthracite")
}

enum class CompatibilityTier(val id: String, val labelFr: String, val detailFr: String) {
    NATIVE_ARM64("arm64", "ARM64 Natif", "Compatible directement via dépôts Debian ARM64 ou Flatpak aarch64."),
    NEEDS_ADAPTATION("adapted", "Adaptation requise", "Nécessite couche de compatibilité (XWayland / Box64 / Wine) ou réglages."),
    INCOMPATIBLE("incompatible", "Incompatible", "Logiciel x86 propriétaire ou pilote noyau non supporté en espace utilisateur.")
}

enum class PackageSource(val id: String, val labelFr: String) {
    DEBIAN_APT("apt", "Dépôt Debian"),
    FLATPAK("flatpak", "Flatpak (Flathub)"),
    LOCAL_DEB("deb", "Paquet .deb manuel")
}

enum class MintAppId(
    val titleFr: String,
    val subtitleFr: String,
    val categoryFr: String,
    val testTag: String
) {
    TERMINAL("Terminal", "Ligne de commande locale", "Système", "app_terminal"),
    FILES("Fichiers", "Explorateur & archives", "Accessoires", "app_files"),
    EDITOR("Éditeur de texte", "Notes et documents texte", "Bureautique", "app_editor"),
    CODE_IDE("Éditeur de code", "Projets, recherche rg & Git", "Développement", "app_code_ide"),
    IMAGE_VIEWER("Visionneuse d'images", "Aperçu des images (lecture seule)", "Graphisme", "app_image_viewer"),
    OLLAMA_CODEX("Client IA / LLM", "Modèle local GGUF & API Ollama", "Développement", "app_ollama_codex"),
    REMOTE_DESKTOP("Bureau distant", "SSH, VNC & code-server", "Internet", "app_remote_desktop"),
    BROWSER("Navigateur Web", "Navigation WebView intégrée", "Internet", "app_browser"),
    SOFTWARE("Logithèque", "Index Debian .deb & outils", "Système", "app_software"),
    UPDATES("Mises à jour", "Suivi des archives APT", "Administration", "app_updates"),
    MONITOR("Moniteur système", "Processus, CPU et mémoire", "Administration", "app_monitor"),
    ADMIN("Administration", "Stockage, Réseau, Périphériques", "Administration", "app_admin"),
    SETTINGS("Paramètres", "Personnalisation & Connectivité", "Préférences", "app_settings"),
    USERS("Utilisateurs", "Comptes et mots de passe", "Administration", "app_users"),
    DISPLAY("Écrans", "Résolution, échelle et sorties", "Préférences", "app_display")
}

/**
 * Whether the app appears in the navigation menu, the launcher shortcut picker and the sidebar launcher.
 * The text editor and the image viewer stay fully registered (routing, windows, file opening) but are
 * reached through file opening / dedicated commands only.
 */
val MintAppId.showInLauncher: Boolean
    get() = this != MintAppId.EDITOR && this != MintAppId.IMAGE_VIEWER

fun MintAppId.supportsMultipleWindows(): Boolean = when (this) {
    MintAppId.FILES, MintAppId.TERMINAL, MintAppId.EDITOR -> true
    else -> false
}

fun MintAppId.minWindowWidthDp(): Float = when (this) {
    MintAppId.TERMINAL -> 260f
    MintAppId.FILES, MintAppId.EDITOR -> 270f
    MintAppId.CODE_IDE, MintAppId.IMAGE_VIEWER -> 290f
    MintAppId.BROWSER, MintAppId.REMOTE_DESKTOP -> 280f
    else -> 260f
}

fun MintAppId.minWindowHeightDp(): Float = when (this) {
    MintAppId.TERMINAL -> 180f
    MintAppId.IMAGE_VIEWER, MintAppId.CODE_IDE -> 240f
    else -> 210f
}

enum class WindowStateMode {
    NORMAL,
    MAXIMIZED,
    MINIMIZED
}

data class DesktopWindow(
    val id: String,
    val appId: MintAppId,
    val title: String,
    val workspace: Int = 1,
    val stateMode: WindowStateMode = WindowStateMode.NORMAL,
    val xDp: Float = 24f,
    val yDp: Float = 24f,
    val widthDp: Float = 540f,
    val heightDp: Float = 400f,
    val zIndex: Int = 1,
    val targetPath: String? = null,
    val minWidthDp: Float = appId.minWindowWidthDp(),
    val minHeightDp: Float = appId.minWindowHeightDp(),
    val wasMaximizedBeforeMinimize: Boolean = false,
    // Bumped each time an already-open window is asked to open a target, so the app can react even to an identical path.
    val openRequestId: Int = 0
)

data class LinuxFileNode(
    val name: String,
    val virtualPath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val permissions: String
)

enum class TerminalLineType {
    PROMPT,
    OUTPUT,
    ERROR,
    INFO,
    HIGHLIGHT
}

data class TerminalLine(
    val id: Long,
    val text: String,
    val type: TerminalLineType = TerminalLineType.OUTPUT
)

data class DesktopNotification(
    val id: String,
    val title: String,
    val body: String,
    val category: String = "Système",
    val timestampMs: Long = System.currentTimeMillis(),
    val unread: Boolean = true
)

data class ExternalDisplayInfo(
    val id: Int,
    val name: String,
    val widthPx: Int,
    val heightPx: Int,
    val refreshRate: Float,
    val isPrimary: Boolean
)

data class InputPeripheralInfo(
    val id: Int,
    val name: String,
    val typeFr: String,
    val isExternal: Boolean
)

data class NetworkStatusInfo(
    val connected: Boolean = false,
    val transportFr: String = "Hors ligne",
    val interfaceName: String = "lo",
    val ipAddress: String = "127.0.0.1"
)

data class SystemTelemetry(
    val cpuCores: Int = 4,
    val cpuUsagePercent: Int = 18,
    val totalRamMb: Long = 4096L,
    val usedRamMb: Long = 1420L,
    val totalStorageGb: Float = 64f,
    val usedStorageGb: Float = 18.4f,
    val batteryPercent: Int = 85,
    val isCharging: Boolean = false,
    val uptimeSeconds: Long = 0L,
    val deviceModel: String = "Android ARM64",
    val kernelArch: String = "aarch64"
)
