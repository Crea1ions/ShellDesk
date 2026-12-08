package com.example.data.runtime

import com.example.data.db.AptPackageEntity
import com.example.data.db.LinuxServiceEntity
import com.example.data.db.LocalLlmModelEntity
import com.example.data.db.MintDatabase
import com.example.data.db.RemoteHostEntity
import com.example.data.db.StackConfigEntity
import com.example.data.db.TerminalHistoryEntity
import com.example.data.db.UserProfileEntity
import com.example.domain.LocalLlmEngine
import com.example.domain.SshSessionManager
import com.example.domain.VncRfbClient
import com.example.model.DesktopEnvironment
import com.example.model.DisplayMode
import com.example.model.ExecutionBackend
import com.example.model.ExternalDisplayInfo
import com.example.model.InputPeripheralInfo
import com.example.model.NetworkStatusInfo
import com.example.model.SystemTelemetry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import java.io.File

class MintRepository(
    private val db: MintDatabase,
    val rootfs: DebianRootfsRepository,
    val telemetryProvider: SystemTelemetryProvider
) {
    private val userDao = db.userProfileDao()
    private val aptDao = db.aptPackageDao()
    private val serviceDao = db.linuxServiceDao()
    private val historyDao = db.terminalHistoryDao()
    private val stackDao = db.stackConfigDao()
    private val localModelDao = db.localLlmModelDao()
    private val remoteHostDao = db.remoteHostDao()

    val aptEngine = RealAptEngine(db, rootfs)
    val localLlmEngine = LocalLlmEngine(rootfs.appContext, localModelDao)
    val sshManager = SshSessionManager(rootfs.appContext)
    val vncClient = VncRfbClient()

    val profiles: Flow<List<UserProfileEntity>> = userDao.observeProfiles()
    val activeProfile: Flow<UserProfileEntity?> = userDao.observeActiveProfile()
    val installedPackages: Flow<List<AptPackageEntity>> = aptDao.observeInstalledPackages()
    val upgradablePackages: Flow<List<AptPackageEntity>> = aptDao.observeUpgradablePackages()
    val totalPackageCount: Flow<Int> = aptDao.observeTotalCount()
    val installedPackageCount: Flow<Int> = aptDao.observeInstalledCount()
    val topSections: Flow<List<String>> = aptDao.observeTopSections()
    val aptSyncStatus: StateFlow<AptSyncStatus> = aptEngine.syncStatus

    val services: Flow<List<LinuxServiceEntity>> = serviceDao.observeServices()
    val stackConfig: Flow<StackConfigEntity> = stackDao.observeConfig().map { it ?: StackConfigEntity() }
    val displays: Flow<List<ExternalDisplayInfo>> = telemetryProvider.observeDisplays()
    val localModels: Flow<List<LocalLlmModelEntity>> = localModelDao.observeModels()
    val remoteHosts: Flow<List<RemoteHostEntity>> = remoteHostDao.observeHosts()

    suspend fun initializeIfNeeded() {
        // No profile is created here: the first-run wizard asks for the username first.
        if (userDao.getAllOnce().isNotEmpty() && userDao.getActiveProfileOnce() == null) {
            val first = userDao.getAllOnce().first()
            userDao.setActiveProfile(first.id)
        }

        if (serviceDao.getAllOnce().isEmpty()) {
            serviceDao.insertAll(MintDatabase.defaultServices)
        }

        if (stackDao.getConfigOnce() == null) {
            stackDao.saveConfig(StackConfigEntity())
        }

        localModelDao.insertAllIgnore(MintDatabase.defaultLocalModels)

        val activeUser = userDao.getActiveProfileOnce()?.username
        if (activeUser != null) rootfs.ensureDebianBaseInitialized(activeUser) else rootfs.ensureSystemBaseInitialized()
    }

    suspend fun hasProfiles(): Boolean = userDao.getAllOnce().isNotEmpty()

    /** Creates the very first profile (and only then its home directory) from the first-run wizard. */
    suspend fun createInitialProfile(
        username: String,
        fullName: String,
        darkTheme: Boolean,
        accentId: String,
        wallpaperId: String,
        panelPosition: String,
        uiScale: Float
    ): Result<UserProfileEntity> {
        if (userDao.getAllOnce().isNotEmpty()) {
            return Result.failure(IllegalStateException("Un profil existe déjà"))
        }
        ShellIdentity.validateUsername(username)?.let {
            return Result.failure(IllegalArgumentException(it.messageFr))
        }
        val entity = UserProfileEntity(
            username = username,
            fullName = fullName.trim().take(ShellIdentity.MAX_FULL_NAME_LENGTH).ifEmpty { "Utilisateur ShellDesk" },
            darkTheme = darkTheme,
            accentId = accentId,
            wallpaperId = wallpaperId,
            panelPosition = panelPosition,
            uiScale = uiScale,
            isActive = true
        )
        val id = userDao.insertProfile(entity).toInt()
        rootfs.ensureUserHomeInitialized(username)
        return Result.success(entity.copy(id = id))
    }

    suspend fun updateFullName(profileId: Int, fullName: String): Result<Unit> {
        val clean = fullName.trim()
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Le nom affiché ne peut pas être vide"))
        if (clean.length > ShellIdentity.MAX_FULL_NAME_LENGTH) {
            return Result.failure(IllegalArgumentException("${ShellIdentity.MAX_FULL_NAME_LENGTH} caractères maximum"))
        }
        val target = userDao.getAllOnce().firstOrNull { it.id == profileId }
            ?: return Result.failure(IllegalArgumentException("Profil introuvable"))
        userDao.updateProfile(target.copy(fullName = clean))
        return Result.success(Unit)
    }

    fun observeCatalogFiltered(
        query: String,
        section: String,
        onlyInstalled: Boolean,
        onlyCompatible: Boolean = true,
        limit: Int = 120
    ): Flow<List<AptPackageEntity>> = aptDao.observeCatalogFiltered(
        query = query,
        section = section,
        onlyInstalled = onlyInstalled,
        onlyCompatible = onlyCompatible,
        compatiblePackages = com.example.domain.AptToolRunner.TERMINAL_SUPPORTED_PACKAGES.toList(),
        limit = limit
    )

    suspend fun syncAptRepositories(onLog: suspend (String) -> Unit = {}): Result<Int> {
        return aptEngine.syncRepositories(onLog)
    }

    suspend fun installAptPackage(
        packageName: String,
        onLog: suspend (String) -> Unit = {}
    ): Result<AptPackageEntity> {
        return aptEngine.installPackage(packageName, resolveDeps = true, onLog = onLog)
    }

    suspend fun removeAptPackage(
        packageName: String,
        onLog: suspend (String) -> Unit = {}
    ): Result<Unit> {
        return aptEngine.removePackage(packageName, onLog = onLog)
    }

    suspend fun upgradeAllAptPackages(onLog: suspend (String) -> Unit = {}): Result<Int> {
        return aptEngine.upgradeAll(onLog)
    }

    suspend fun installCustomDebFromFile(
        virtualPath: String,
        onLog: suspend (String) -> Unit = {}
    ): Result<AptPackageEntity> {
        val physical = resolvePhysicalFile(virtualPath)
            ?: return Result.failure(IllegalArgumentException("Chemin invalide : $virtualPath"))
        return aptEngine.installLocalDeb(physical, onLog)
    }

    fun resolvePhysicalFile(pathOrVirtual: String): File? {
        val raw = pathOrVirtual.trim()
        if (raw.isEmpty()) return null
        val root = File(rootfs.physicalRootPath)
        val direct = File(raw)
        if (direct.exists()) return direct
        val inRoot = File(root, raw.trimStart('/'))
        return inRoot
    }

    suspend fun getPackage(packageName: String): AptPackageEntity? = aptDao.getPackage(packageName)
    suspend fun searchPackagesOnce(query: String, limit: Int = 50): List<AptPackageEntity> = aptDao.searchOnce(query, limit)
    suspend fun listPackagesOnce(onlyInstalled: Boolean, onlyUpgradable: Boolean): List<AptPackageEntity> {
        return when {
            onlyUpgradable -> aptDao.getUpgradableOnce()
            onlyInstalled -> aptDao.getInstalledOnce()
            else -> aptDao.listOnce(150)
        }
    }
    suspend fun getInstalledPackagesOnce(): List<AptPackageEntity> = aptDao.getInstalledOnce()
    suspend fun countCatalogPackagesOnce(): Int = aptDao.countAllOnce()

    suspend fun createUserProfile(
        username: String,
        fullName: String,
        role: String,
        password: String,
        avatarIndex: Int
    ): Result<UserProfileEntity> {
        val existing = userDao.getAllOnce()
        ShellIdentity.validateUsername(username, existing.map { it.username })?.let {
            return Result.failure(IllegalArgumentException(it.messageFr))
        }
        val entity = UserProfileEntity(
            username = username,
            fullName = fullName.trim().take(ShellIdentity.MAX_FULL_NAME_LENGTH).ifEmpty { username.replaceFirstChar { it.uppercase() } },
            role = role,
            password = password,
            avatarIndex = avatarIndex,
            isActive = false
        )
        val id = userDao.insertProfile(entity).toInt()
        rootfs.ensureUserHomeInitialized(username)
        return Result.success(entity.copy(id = id))
    }

    suspend fun switchUserProfile(profileId: Int): UserProfileEntity? {
        userDao.setActiveProfile(profileId)
        val active = userDao.getActiveProfileOnce()
        if (active != null) {
            rootfs.ensureUserHomeInitialized(active.username)
        }
        return active
    }

    suspend fun deleteUserProfile(profileId: Int): Result<Unit> {
        val all = userDao.getAllOnce()
        if (all.size <= 1) {
            return Result.failure(IllegalStateException("Impossible de supprimer le dernier profil actif"))
        }
        val target = all.firstOrNull { it.id == profileId } ?: return Result.failure(IllegalArgumentException("Profil introuvable"))
        if (target.isActive) {
            val next = all.first { it.id != profileId }
            userDao.setActiveProfile(next.id)
            rootfs.ensureUserHomeInitialized(next.username)
        }
        userDao.deleteProfile(profileId)
        return Result.success(Unit)
    }

    suspend fun updateProfilePreferences(profile: UserProfileEntity) {
        userDao.updateProfile(profile)
    }

    suspend fun getServicesOnce(): List<LinuxServiceEntity> = serviceDao.getAllOnce()

    suspend fun setServiceActive(serviceName: String, active: Boolean) {
        serviceDao.setServiceActive(serviceName, active)
        when (serviceName) {
            "xwayland" -> updateStackConfig(xWaylandEnabled = active)
            "pipewire" -> updateStackConfig(pipeWireEnabled = active)
            "flatpak-daemon" -> updateStackConfig(flatpakEnabled = active)
        }
    }

    suspend fun recordTerminalCommand(username: String, command: String) {
        if (command.isNotBlank()) {
            historyDao.insertCommand(TerminalHistoryEntity(username = username, command = command))
        }
    }

    suspend fun getTerminalHistory(username: String): List<String> = historyDao.getRecentCommands(username).reversed()

    suspend fun clearTerminalHistory(username: String) = historyDao.clearHistory(username)

    suspend fun updateStackConfig(
        backend: ExecutionBackend? = null,
        desktop: DesktopEnvironment? = null,
        xWaylandEnabled: Boolean? = null,
        pipeWireEnabled: Boolean? = null,
        flatpakEnabled: Boolean? = null,
        preferredDisplayMode: DisplayMode? = null,
        hasCompletedSetup: Boolean? = null,
        showSidebarByDefault: Boolean? = null
    ) {
        val current = stackDao.getConfigOnce() ?: StackConfigEntity()
        val updated = current.copy(
            executionBackendId = backend?.id ?: current.executionBackendId,
            desktopEnvironmentId = desktop?.id ?: current.desktopEnvironmentId,
            xWaylandEnabled = xWaylandEnabled ?: current.xWaylandEnabled,
            pipeWireEnabled = pipeWireEnabled ?: current.pipeWireEnabled,
            flatpakEnabled = flatpakEnabled ?: current.flatpakEnabled,
            preferredDisplayMode = preferredDisplayMode?.name ?: current.preferredDisplayMode,
            hasCompletedSetup = hasCompletedSetup ?: current.hasCompletedSetup,
            showSidebarByDefault = showSidebarByDefault ?: current.showSidebarByDefault
        )
        stackDao.saveConfig(updated)
    }

    fun getRuntimeDriver(config: StackConfigEntity): LocalDebianRuntimeDriver {
        val backend = ExecutionBackend.entries.firstOrNull { it.id == config.executionBackendId } ?: ExecutionBackend.PROOT
        return LocalDebianRuntimeDriver(
            backend = backend,
            xWaylandActive = config.xWaylandEnabled,
            isActive = config.pipeWireEnabled,
            rootDirPath = rootfs.physicalRootPath
        )
    }

    fun readTelemetry(openWindowCount: Int): SystemTelemetry = telemetryProvider.readTelemetry(openWindowCount)
    fun readNetworkStatus(): NetworkStatusInfo = telemetryProvider.readNetworkStatus()
    fun readInputPeripherals(): List<InputPeripheralInfo> = telemetryProvider.readInputPeripherals()
    fun readRealProcesses(): List<String> = telemetryProvider.readRealProcesses()

    suspend fun saveRemoteHost(host: RemoteHostEntity): Long = remoteHostDao.upsert(host)
    suspend fun deleteRemoteHost(id: Int) = remoteHostDao.deleteById(id)
    suspend fun touchRemoteHostConnected(host: RemoteHostEntity) {
        remoteHostDao.upsert(host.copy(lastConnectedAtMs = System.currentTimeMillis()))
    }
}
