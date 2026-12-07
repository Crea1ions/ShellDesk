package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        UserProfileEntity::class,
        AptPackageEntity::class,
        LinuxServiceEntity::class,
        TerminalHistoryEntity::class,
        StackConfigEntity::class,
        LocalLlmModelEntity::class,
        RemoteHostEntity::class
    ],
    version = 7,
    exportSchema = false
)
abstract class MintDatabase : RoomDatabase() {
    abstract fun userProfileDao(): UserProfileDao
    abstract fun aptPackageDao(): AptPackageDao
    abstract fun linuxServiceDao(): LinuxServiceDao
    abstract fun terminalHistoryDao(): TerminalHistoryDao
    abstract fun stackConfigDao(): StackConfigDao
    abstract fun localLlmModelDao(): LocalLlmModelDao
    abstract fun remoteHostDao(): RemoteHostDao

    companion object {
        @Volatile
        private var INSTANCE: MintDatabase? = null

        fun getInstance(context: Context): MintDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MintDatabase::class.java,
                    "mint_mobile.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }

        val defaultLocalModels: List<LocalLlmModelEntity> = listOf(
            LocalLlmModelEntity(
                id = "lfm3-1.7b-q4_k_m",
                displayName = "LiquidAI LFM3 1.7B (Q4_K_M)",
                family = "LFM3",
                quantization = "Q4_K_M",
                fileName = "LFM3-1.7B-Q4_K_M.gguf",
                downloadUrl = "https://huggingface.co/LiquidAI/LFM3-1.7B-GGUF/resolve/main/LFM3-1.7B-Q4_K_M.gguf",
                expectedSizeBytes = 1_110_000_000L,
                minRamMb = 3200L,
                isPreset = true
            ),
            LocalLlmModelEntity(
                id = "lfm2.5-1.2b-thinking-q4_k_m",
                displayName = "LiquidAI LFM2.5 1.2B Thinking (Q4_K_M)",
                family = "LFM2.5",
                quantization = "Q4_K_M",
                fileName = "LFM2.5-1.2B-Thinking-Q4_K_M.gguf",
                downloadUrl = "https://huggingface.co/LiquidAI/LFM2.5-1.2B-Thinking-GGUF/resolve/main/LFM2.5-1.2B-Thinking-Q4_K_M.gguf",
                expectedSizeBytes = 790_000_000L,
                minRamMb = 2600L,
                isPreset = true
            )
        )

        val defaultServices: List<LinuxServiceEntity> = listOf(
            LinuxServiceEntity(
                serviceName = "compose-desktop",
                displayName = "Gestionnaire de fenêtres Compose",
                descriptionFr = "Compositeur Material 3 natif multi-fenêtres et multi-bureaux.",
                active = true,
                enabledOnBoot = true,
                isEssential = true
            ),
            LinuxServiceEntity(
                serviceName = "android-shell",
                displayName = "Pont Shell & Outils JVM/NDK",
                descriptionFr = "Exécution /system/bin/sh, outils JGit, SQLite, curl et ripgrep.",
                active = true,
                enabledOnBoot = true,
                isEssential = true
            ),
            LinuxServiceEntity(
                serviceName = "ssh-vnc-client",
                displayName = "Client SSH / Tunnel & VNC RFB",
                descriptionFr = "Connexion distante vers Linux (X11/VNC, terminal SSH, code-server).",
                active = true,
                enabledOnBoot = true
            ),
            LinuxServiceEntity(
                serviceName = "local-llm-gguf",
                displayName = "Moteur IA local (llama.cpp GGUF)",
                descriptionFr = "Inférence locale sur appareil pour modèles GGUF (ex: LFM3 1.7B).",
                active = true,
                enabledOnBoot = true
            ),
            LinuxServiceEntity(
                serviceName = "apt-catalog-sync",
                displayName = "Indexation APT (deb.debian.org)",
                descriptionFr = "Synchronisation de l'index Debian ARM64 et extraction .deb.",
                active = true,
                enabledOnBoot = true
            ),
            LinuxServiceEntity(
                serviceName = "network-monitor",
                displayName = "Moniteur réseau & /proc",
                descriptionFr = "Lecture télémétrie CPU, RAM, sockets et écrans externes.",
                active = true,
                enabledOnBoot = true
            )
        )
    }
}
