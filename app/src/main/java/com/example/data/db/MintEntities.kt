package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "user_profiles")
data class UserProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val username: String,
    val fullName: String,
    val role: String = "Administrateur",
    val password: String = "",
    val avatarIndex: Int = 0,
    val darkTheme: Boolean = true,
    val accentId: String = "mint_green",
    val wallpaperId: String = "mint_silk",
    val panelPosition: String = "bottom",
    val panelCompact: Boolean = false,
    val showDesktopIcons: Boolean = true,
    val showVirtualKeys: Boolean = true,
    val uiScale: Float = 1.0f,
    val pinnedAppsCsv: String = "TERMINAL,FILES,CODE_IDE,REMOTE_DESKTOP,OLLAMA_CODEX,BROWSER,SOFTWARE,SETTINGS",
    val isActive: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "apt_packages")
data class AptPackageEntity(
    @PrimaryKey val packageName: String,
    val version: String,
    val architecture: String = "arm64",
    val section: String = "utils",
    val description: String = "",
    val maintainer: String = "",
    val installedSizeKb: Long = 0L,
    val downloadSizeBytes: Long = 0L,
    val filename: String = "",
    val sha256: String = "",
    val depends: String = "",
    val repoComponent: String = "main",
    val installed: Boolean = false,
    val installedVersion: String? = null,
    val installedFilesCount: Int = 0,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "linux_services")
data class LinuxServiceEntity(
    @PrimaryKey val serviceName: String,
    val displayName: String,
    val descriptionFr: String,
    val active: Boolean,
    val enabledOnBoot: Boolean = true,
    val isEssential: Boolean = false
)

@Entity(tableName = "terminal_history")
data class TerminalHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val username: String,
    val command: String,
    val executedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "stack_config")
data class StackConfigEntity(
    @PrimaryKey val id: Int = 1,
    val executionBackendId: String = "proot",
    val desktopEnvironmentId: String = "cinnamon",
    val xWaylandEnabled: Boolean = true,
    val pipeWireEnabled: Boolean = true,
    val flatpakEnabled: Boolean = true,
    val preferredDisplayMode: String = "AUTO",
    val hasCompletedSetup: Boolean = false,
    val showSidebarByDefault: Boolean = true
)

@Entity(tableName = "local_llm_models")
data class LocalLlmModelEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val family: String = "LFM3",
    val quantization: String = "Q4_K_M",
    val fileName: String,
    val downloadUrl: String = "",
    val localFilePath: String = "",
    val expectedSizeBytes: Long = 0L,
    val minRamMb: Long = 3072L,
    val downloadedBytes: Long = 0L,
    val isDownloaded: Boolean = false,
    val isPreset: Boolean = true,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "remote_hosts")
data class RemoteHostEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val host: String,
    val sshPort: Int = 22,
    val username: String,
    val authType: String = "password",
    val password: String = "",
    val privateKeyPath: String = "",
    val privateKeyPassphrase: String = "",
    val vncHost: String = "127.0.0.1",
    val vncPort: Int = 5900,
    val vncPassword: String = "",
    val useSshTunnelForVnc: Boolean = true,
    val codeServerPort: Int = 8080,
    val lastConnectedAtMs: Long = 0L
)

