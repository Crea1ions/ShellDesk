package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.db.AptPackageEntity
import com.example.data.db.LinuxServiceEntity
import com.example.data.db.LocalLlmModelEntity
import com.example.data.db.MintDatabase
import com.example.data.db.RemoteHostEntity
import com.example.data.db.StackConfigEntity
import com.example.data.db.UserProfileEntity
import com.example.data.runtime.AptSyncStatus
import com.example.data.runtime.DebianRootfsRepository
import com.example.data.runtime.MintRepository
import com.example.data.runtime.SystemTelemetryProvider
import com.example.domain.DeviceRamInfo
import com.example.domain.LocalLlmStatus
import com.example.domain.ShellEngine
import com.example.domain.ShellSessionCallbacks
import com.example.model.DesktopEnvironment
import com.example.model.DesktopNotification
import com.example.model.DesktopWindow
import com.example.model.DisplayMode
import com.example.model.ExecutionBackend
import com.example.model.ExternalDisplayInfo
import com.example.model.InputPeripheralInfo
import com.example.model.LinuxFileNode
import com.example.model.MintAccent
import com.example.model.MintAppId
import com.example.model.NetworkStatusInfo
import com.example.model.PanelPosition
import com.example.model.ResolvedDisplayMode
import com.example.model.SystemTelemetry
import com.example.model.TerminalLine
import com.example.model.TerminalLineType
import com.example.model.WallpaperPreset
import com.example.model.WindowStateMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

data class SoftwareFilterState(
    val query: String = "",
    val section: String = "Toutes",
    val onlyInstalled: Boolean = false,
    val onlyCompatible: Boolean = true
)

data class DesktopUiState(
    val isReady: Boolean = false,
    val isLocked: Boolean = false,
    val lockError: String? = null,
    val activeProfile: UserProfileEntity = UserProfileEntity(
        id = 1,
        username = "mint",
        fullName = "Utilisateur Mint"
    ),
    val profiles: List<UserProfileEntity> = emptyList(),
    val stackConfig: StackConfigEntity = StackConfigEntity(),
    // Real APT state
    val aptPackages: List<AptPackageEntity> = emptyList(),
    val upgradablePackages: List<AptPackageEntity> = emptyList(),
    val totalCatalogPackages: Int = 0,
    val installedPackageCount: Int = 0,
    val softwareSections: List<String> = emptyList(),
    val softwareFilter: SoftwareFilterState = SoftwareFilterState(),
    val aptSyncStatus: AptSyncStatus = AptSyncStatus(),
    val services: List<LinuxServiceEntity> = emptyList(),
    val connectedDisplays: List<ExternalDisplayInfo> = emptyList(),
    val peripherals: List<InputPeripheralInfo> = emptyList(),
    val networkStatus: NetworkStatusInfo = NetworkStatusInfo(),
    val availableWidthDp: Float = 400f,
    val availableHeightDp: Float = 800f,
    val resolvedDisplayMode: ResolvedDisplayMode = ResolvedDisplayMode.SMARTPHONE,
    val windows: List<DesktopWindow> = emptyList(),
    val activeWindowId: String? = null,
    val currentWorkspace: Int = 1,
    val isMenuOpen: Boolean = false,
    val menuSearchQuery: String = "",
    val menuSelectedCategory: String = "Toutes",
    val isNotificationCenterOpen: Boolean = false,
    val isVirtualKeyboardVisible: Boolean = false,
    val isSidebarVisible: Boolean = true,
    val isSidebarExpanded: Boolean = false,
    val notifications: List<DesktopNotification> = emptyList(),
    val desktopFiles: List<LinuxFileNode> = emptyList(),
    // Real Terminal state
    val terminalLines: List<TerminalLine> = emptyList(),
    val terminalCwd: String = "/home/mint",
    val terminalPhysicalHome: String = "",
    val terminalHistory: List<String> = emptyList(),
    val isTerminalSessionActive: Boolean = false,
    val isTerminalBusy: Boolean = false,
    val terminalExitCode: Int = 0,
    // File manager (Nemo) state
    val fileBrowserPath: String = "/home/mint",
    val fileNodes: List<LinuxFileNode> = emptyList(),
    val showHiddenFiles: Boolean = false,
    val fileGridView: Boolean = false,
    val fileSearchQuery: String = "",
    val fileSearchResults: List<LinuxFileNode> = emptyList(),
    val clipboardPath: String? = null,
    val clipboardIsCut: Boolean = false,
    // Text editor (Xed) state
    val editorFilePath: String = "/home/mint/Documents/Guide_ShellDesk.md",
    val editorContent: String = "",
    val editorDirty: Boolean = false,
    // Browser state
    val browserUrl: String = "about:home",
    // Storage breakdown
    val homeStorageBytes: Long = 0L,
    val systemStorageBytes: Long = 0L,
    // Local GGUF AI Engine & Remote Desktop state
    val localModels: List<LocalLlmModelEntity> = emptyList(),
    val localLlmStatus: LocalLlmStatus = LocalLlmStatus(),
    val deviceRamInfo: DeviceRamInfo = DeviceRamInfo(4096L, 2048L, false),
    val remoteHosts: List<RemoteHostEntity> = emptyList(),
    // System monitor telemetry & real processes
    val telemetry: SystemTelemetry = SystemTelemetry(),
    val telemetryHistory: List<Int> = listOf(10, 12, 11, 14, 13, 12),
    val realProcesses: List<String> = emptyList(),
    val snackbarMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopViewModel(application: Application) : AndroidViewModel(application) {

    private val database = MintDatabase.getInstance(application)
    private val rootfs = DebianRootfsRepository(application)
    private val telemetryProvider = SystemTelemetryProvider(application)
    val repository = MintRepository(database, rootfs, telemetryProvider)
    private val shellEngine = ShellEngine(repository)

    private val filterFlow = MutableStateFlow(SoftwareFilterState())

    private val _uiState = MutableStateFlow(DesktopUiState())
    val uiState: StateFlow<DesktopUiState> = _uiState.asStateFlow()

    private var nextZIndex = 10

    init {
        attachShellCallbacks()
        bootstrap()
    }

    private fun attachShellCallbacks() {
        shellEngine.attachCallbacks(
            ShellSessionCallbacks(
                onAppendLine = { line ->
                    _uiState.update { state ->
                        state.copy(terminalLines = (state.terminalLines + line).takeLast(600))
                    }
                },
                onClearScreen = {
                    _uiState.update { it.copy(terminalLines = emptyList()) }
                },
                onCwdChanged = { newCwd ->
                    _uiState.update { it.copy(terminalCwd = newCwd) }
                },
                onOpenApp = { appId, path ->
                    viewModelScope.launch { openApp(appId, path) }
                },
                onClearHistory = {
                    viewModelScope.launch {
                        repository.clearTerminalHistory(_uiState.value.activeProfile.username)
                        _uiState.update { it.copy(terminalHistory = emptyList()) }
                    }
                },
                onExitTerminal = {
                    closeTerminalWindows()
                }
            )
        )
    }

    private fun bootstrap() {
        viewModelScope.launch {
            repository.initializeIfNeeded()

            launch {
                shellEngine.isSessionActive.collectLatest { active ->
                    _uiState.update { it.copy(isTerminalSessionActive = active) }
                }
            }
            launch {
                shellEngine.isCommandRunning.collectLatest { busy ->
                    _uiState.update { it.copy(isTerminalBusy = busy) }
                }
            }
            launch {
                shellEngine.lastExitCode.collectLatest { code ->
                    _uiState.update { it.copy(terminalExitCode = code) }
                }
            }
            launch {
                repository.aptSyncStatus.collectLatest { sync ->
                    _uiState.update { it.copy(aptSyncStatus = sync) }
                }
            }
            launch {
                repository.totalPackageCount.collectLatest { total ->
                    _uiState.update { it.copy(totalCatalogPackages = total) }
                }
            }
            launch {
                repository.installedPackageCount.collectLatest { installedCount ->
                    _uiState.update { it.copy(installedPackageCount = installedCount) }
                }
            }
            launch {
                repository.upgradablePackages.collectLatest { ups ->
                    _uiState.update { it.copy(upgradablePackages = ups) }
                }
            }
            launch {
                repository.topSections.collectLatest { sections ->
                    _uiState.update { it.copy(softwareSections = sections) }
                }
            }
            launch {
                filterFlow.flatMapLatest { filter ->
                    repository.observeCatalogFiltered(
                        query = filter.query,
                        section = filter.section,
                        onlyInstalled = filter.onlyInstalled,
                        onlyCompatible = filter.onlyCompatible,
                        limit = 120
                    )
                }.collectLatest { pkgs ->
                    _uiState.update { it.copy(aptPackages = pkgs) }
                }
            }
            launch {
                repository.profiles.collectLatest { list ->
                    _uiState.update { it.copy(profiles = list) }
                }
            }
            launch {
                repository.activeProfile.collectLatest { profile ->
                    if (profile != null) {
                        val homePath = "/home/${profile.username}"
                        val physicalHome = File(rootfs.physicalRootPath, "home/${DebianRootfsRepository.sanitizeUsername(profile.username)}").absolutePath
                        val history = repository.getTerminalHistory(profile.username)
                        val switchedUser = _uiState.value.activeProfile.username != profile.username || _uiState.value.terminalLines.isEmpty()

                        if (switchedUser && _uiState.value.windows.any { it.appId == MintAppId.TERMINAL }) {
                            shellEngine.startOrResetSession(
                                username = profile.username,
                                stackConfig = _uiState.value.stackConfig
                            )
                        } else if (switchedUser && _uiState.value.activeProfile.username != profile.username) {
                            shellEngine.closeSession()
                        }

                        _uiState.update { current ->
                            current.copy(
                                isReady = true,
                                activeProfile = profile,
                                terminalPhysicalHome = physicalHome,
                                terminalCwd = if (switchedUser) physicalHome else current.terminalCwd,
                                terminalHistory = history,
                                fileBrowserPath = if (current.activeProfile.username != profile.username) homePath else current.fileBrowserPath,
                                terminalLines = if (switchedUser) buildWelcomeTerminalLines(physicalHome) else current.terminalLines
                            )
                        }
                        refreshFiles()
                        if (!_uiState.value.editorDirty) {
                            openFileInEditor("$homePath/Documents/Guide_ShellDesk.md", launchWindow = false)
                        }
                    }
                }
            }
            launch {
                repository.services.collectLatest { svcs ->
                    _uiState.update { it.copy(services = svcs) }
                }
            }
            launch {
                repository.stackConfig.collectLatest { config ->
                    _uiState.update { state ->
                        val resolved = computeResolvedMode(
                            preferred = parseDisplayMode(config.preferredDisplayMode),
                            widthDp = state.availableWidthDp,
                            displays = state.connectedDisplays
                        )
                        state.copy(
                            stackConfig = config,
                            resolvedDisplayMode = resolved,
                            isSidebarVisible = config.showSidebarByDefault
                        )
                    }
                }
            }
            launch {
                repository.displays.collectLatest { displays ->
                    _uiState.update { state ->
                        val resolved = computeResolvedMode(
                            preferred = parseDisplayMode(state.stackConfig.preferredDisplayMode),
                            widthDp = state.availableWidthDp,
                            displays = displays
                        )
                        state.copy(connectedDisplays = displays, resolvedDisplayMode = resolved)
                    }
                }
            }
            launch {
                rootfs.fsRevision.collectLatest {
                    refreshFiles()
                }
            }

            // Auto-sync real Debian ARM64 repository index on first start if online
            launch {
                val net = repository.readNetworkStatus()
                if (repository.countCatalogPackagesOnce() == 0 && net.connected) {
                    val res = repository.syncAptRepositories()
                    if (res.isSuccess) {
                        pushNotification(
                            title = "Dépôts Debian ARM64 synchronisés",
                            body = "${res.getOrThrow()} paquets indexés depuis deb.debian.org.",
                            category = "Logiciels"
                        )
                    }
                }
            }

            launch {
                repository.localModels.collectLatest { models ->
                    _uiState.update { it.copy(localModels = models) }
                }
            }
            launch {
                repository.localLlmEngine.status.collectLatest { st ->
                    _uiState.update { it.copy(localLlmStatus = st) }
                }
            }
            launch {
                repository.remoteHosts.collectLatest { hosts ->
                    _uiState.update { it.copy(remoteHosts = hosts) }
                }
            }

            launch {
                while (true) {
                    val tel = repository.readTelemetry(_uiState.value.windows.size)
                    val net = repository.readNetworkStatus()
                    val periphs = repository.readInputPeripherals()
                    val procs = repository.readRealProcesses()
                    val ram = repository.localLlmEngine.readDeviceRamInfo()
                    _uiState.update { state ->
                        val updatedHist = (state.telemetryHistory + tel.cpuUsagePercent).takeLast(20)
                        state.copy(
                            telemetry = tel,
                            telemetryHistory = updatedHist,
                            networkStatus = net,
                            peripherals = periphs,
                            realProcesses = procs,
                            deviceRamInfo = ram
                        )
                    }
                    delay(2500L)
                }
            }
        }
    }

    private fun buildWelcomeTerminalLines(physicalHome: String): List<TerminalLine> {
        return listOf(
            TerminalLine(ShellEngine.allocateLineId(), "Shell Linux actif (/system/bin/sh • Noyau Android/Linux)", TerminalLineType.HIGHLIGHT),
            TerminalLine(ShellEngine.allocateLineId(), "HOME=$physicalHome", TerminalLineType.INFO),
            TerminalLine(ShellEngine.allocateLineId(), "Outils intégrés : git, rg, diff, sqlite3, xxd, strings, dig, nc, ss, http, curl, jq, ollama, llm.", TerminalLineType.OUTPUT)
        )
    }

    fun updateAvailableViewport(widthDp: Float, heightDp: Float) {
        _uiState.update { state ->
            val resolved = computeResolvedMode(
                preferred = parseDisplayMode(state.stackConfig.preferredDisplayMode),
                widthDp = widthDp,
                displays = state.connectedDisplays
            )
            state.copy(
                availableWidthDp = widthDp,
                availableHeightDp = heightDp,
                resolvedDisplayMode = resolved
            )
        }
    }

    private fun computeResolvedMode(
        preferred: DisplayMode,
        widthDp: Float,
        displays: List<ExternalDisplayInfo>
    ): ResolvedDisplayMode {
        return when (preferred) {
            DisplayMode.SMARTPHONE -> ResolvedDisplayMode.SMARTPHONE
            DisplayMode.TABLET -> ResolvedDisplayMode.TABLET
            DisplayMode.PC -> ResolvedDisplayMode.PC
            DisplayMode.AUTO -> {
                val hasExternalDisplay = displays.size > 1
                when {
                    hasExternalDisplay || widthDp >= 900f -> ResolvedDisplayMode.PC
                    widthDp >= 600f -> ResolvedDisplayMode.TABLET
                    else -> ResolvedDisplayMode.SMARTPHONE
                }
            }
        }
    }

    fun setDisplayMode(mode: DisplayMode) {
        viewModelScope.launch {
            repository.updateStackConfig(preferredDisplayMode = mode)
            showSnackbar("Ergonomie : ${mode.labelFr}")
        }
    }

    fun toggleMenu(open: Boolean? = null) {
        _uiState.update { state ->
            val next = open ?: !state.isMenuOpen
            state.copy(
                isMenuOpen = next,
                isNotificationCenterOpen = if (next) false else state.isNotificationCenterOpen,
                menuSearchQuery = if (!next) "" else state.menuSearchQuery
            )
        }
    }

    fun updateMenuSearch(query: String) {
        _uiState.update { it.copy(menuSearchQuery = query) }
    }

    fun updateMenuCategory(category: String) {
        _uiState.update { it.copy(menuSelectedCategory = category) }
    }

    fun toggleNotificationCenter(open: Boolean? = null) {
        _uiState.update { state ->
            val next = open ?: !state.isNotificationCenterOpen
            val updatedNotifs = if (next) state.notifications.map { it.copy(unread = false) } else state.notifications
            state.copy(
                isNotificationCenterOpen = next,
                isMenuOpen = if (next) false else state.isMenuOpen,
                notifications = updatedNotifs
            )
        }
    }

    fun clearNotifications() {
        _uiState.update { it.copy(notifications = emptyList()) }
    }

    private fun pushNotification(title: String, body: String, category: String = "Système") {
        val notif = DesktopNotification(
            id = UUID.randomUUID().toString(),
            title = title,
            body = body,
            category = category
        )
        _uiState.update { state ->
            state.copy(notifications = (listOf(notif) + state.notifications).take(25))
        }
    }

    fun toggleVirtualKeyboard(visible: Boolean? = null) {
        _uiState.update { state ->
            state.copy(isVirtualKeyboardVisible = visible ?: !state.isVirtualKeyboardVisible)
        }
    }

    fun injectVirtualKey(keyText: String) {
        if (keyText == "\n") {
            openApp(MintAppId.TERMINAL)
        } else {
            _uiState.update { it.copy(snackbarMessage = "Touche envoyée : $keyText") }
        }
    }

    fun switchWorkspace(workspace: Int) {
        _uiState.update { state ->
            val nextWs = workspace.coerceIn(1, 4)
            val topInWs = state.windows
                .filter { it.workspace == nextWs && it.stateMode != WindowStateMode.MINIMIZED }
                .maxByOrNull { it.zIndex }?.id
            state.copy(
                currentWorkspace = nextWs,
                activeWindowId = topInWs,
                isMenuOpen = false,
                isNotificationCenterOpen = false
            )
        }
    }

    fun moveWindowToWorkspace(windowId: String, workspace: Int) {
        val targetWs = workspace.coerceIn(1, 4)
        _uiState.update { state ->
            state.copy(
                windows = state.windows.map { w ->
                    if (w.id == windowId) w.copy(workspace = targetWs) else w
                },
                currentWorkspace = targetWs
            )
        }
        showSnackbar("Fenêtre déplacée vers l'espace $targetWs")
    }

    fun openApp(appId: MintAppId, targetPath: String? = null) {
        val state = _uiState.value
        if (appId == MintAppId.FILES && targetPath != null) {
            navigateFiles(targetPath)
        }
        if (appId == MintAppId.EDITOR && targetPath != null) {
            openFileInEditor(targetPath, launchWindow = false)
        }
        if (appId == MintAppId.BROWSER && targetPath != null) {
            _uiState.update { it.copy(browserUrl = targetPath) }
        }

        if (appId == MintAppId.TERMINAL && !shellEngine.isSessionAlive()) {
            val physicalTarget = targetPath?.let { repository.resolvePhysicalFile(it)?.absolutePath }
            viewModelScope.launch {
                shellEngine.startOrResetSession(
                    username = state.activeProfile.username,
                    stackConfig = state.stackConfig,
                    initialCwd = physicalTarget
                )
            }
        }

        val existing = state.windows.firstOrNull { it.appId == appId }
        if (existing != null) {
            nextZIndex += 1
            _uiState.update { current ->
                current.copy(
                    windows = current.windows.map { w ->
                        if (w.id == existing.id) {
                            w.copy(
                                stateMode = if (w.stateMode == WindowStateMode.MINIMIZED) WindowStateMode.NORMAL else w.stateMode,
                                zIndex = nextZIndex,
                                workspace = current.currentWorkspace,
                                targetPath = targetPath ?: w.targetPath
                            )
                        } else w
                    },
                    activeWindowId = existing.id,
                    isMenuOpen = false,
                    isNotificationCenterOpen = false
                )
            }
            return
        }

        nextZIndex += 1
        val offsetStep = (state.windows.size % 5) * 18f
        val maxW = (state.availableWidthDp - 16f).coerceAtLeast(280f)
        val maxH = (state.availableHeightDp - 110f).coerceAtLeast(240f)
        val desiredW = when (appId) {
            MintAppId.FILES, MintAppId.SOFTWARE, MintAppId.BROWSER, MintAppId.CODE_IDE, MintAppId.IMAGE_EDITOR -> 640f
            MintAppId.TERMINAL, MintAppId.EDITOR, MintAppId.ADMIN, MintAppId.OLLAMA_CODEX -> 560f
            else -> 520f
        }
        val defaultW = desiredW.coerceAtMost(maxW * 0.94f).coerceAtLeast(280f)
        val defaultH = 440f.coerceAtMost(maxH * 0.84f).coerceAtLeast(240f)

        val initX = (14f + offsetStep).coerceIn(4f, (state.availableWidthDp - defaultW - 4f).coerceAtLeast(4f))
        val initY = (14f + offsetStep).coerceIn(4f, (maxH - defaultH).coerceAtLeast(4f))

        val newWindow = DesktopWindow(
            id = UUID.randomUUID().toString(),
            appId = appId,
            title = appId.titleFr,
            workspace = state.currentWorkspace,
            stateMode = WindowStateMode.NORMAL,
            xDp = initX,
            yDp = initY,
            widthDp = defaultW,
            heightDp = defaultH,
            zIndex = nextZIndex,
            targetPath = targetPath
        )

        _uiState.update { current ->
            current.copy(
                windows = current.windows + newWindow,
                activeWindowId = newWindow.id,
                isMenuOpen = false,
                isNotificationCenterOpen = false
            )
        }
    }

    fun focusWindow(windowId: String) {
        nextZIndex += 1
        _uiState.update { state ->
            state.copy(
                windows = state.windows.map { w ->
                    if (w.id == windowId) {
                        w.copy(
                            zIndex = nextZIndex,
                            stateMode = if (w.stateMode == WindowStateMode.MINIMIZED) WindowStateMode.NORMAL else w.stateMode
                        )
                    } else w
                },
                activeWindowId = windowId,
                isMenuOpen = false,
                isNotificationCenterOpen = false
            )
        }
    }

    fun minimizeWindow(windowId: String) {
        _uiState.update { state ->
            val updated = state.windows.map { w ->
                if (w.id == windowId) w.copy(stateMode = WindowStateMode.MINIMIZED) else w
            }
            val nextActive = updated
                .filter { it.workspace == state.currentWorkspace && it.stateMode != WindowStateMode.MINIMIZED }
                .maxByOrNull { it.zIndex }?.id
            state.copy(windows = updated, activeWindowId = nextActive)
        }
    }

    fun toggleMaximizeWindow(windowId: String) {
        nextZIndex += 1
        _uiState.update { state ->
            state.copy(
                windows = state.windows.map { w ->
                    if (w.id == windowId) {
                        val nextMode = if (w.stateMode == WindowStateMode.MAXIMIZED) WindowStateMode.NORMAL else WindowStateMode.MAXIMIZED
                        w.copy(stateMode = nextMode, zIndex = nextZIndex)
                    } else w
                },
                activeWindowId = windowId
            )
        }
    }

    fun closeWindow(windowId: String) {
        val targetWindow = _uiState.value.windows.firstOrNull { it.id == windowId }
        val closingTerminal = targetWindow?.appId == MintAppId.TERMINAL
        val physicalHome = _uiState.value.terminalPhysicalHome

        _uiState.update { state ->
            val remaining = state.windows.filterNot { it.id == windowId }
            val nextActive = remaining
                .filter { it.workspace == state.currentWorkspace && it.stateMode != WindowStateMode.MINIMIZED }
                .maxByOrNull { it.zIndex }?.id
            if (closingTerminal && remaining.none { it.appId == MintAppId.TERMINAL }) {
                state.copy(
                    windows = remaining,
                    activeWindowId = nextActive,
                    terminalLines = buildWelcomeTerminalLines(physicalHome),
                    terminalCwd = physicalHome.ifEmpty { state.terminalCwd },
                    isTerminalBusy = false,
                    terminalExitCode = 0
                )
            } else {
                state.copy(windows = remaining, activeWindowId = nextActive)
            }
        }

        if (closingTerminal && _uiState.value.windows.none { it.appId == MintAppId.TERMINAL }) {
            viewModelScope.launch {
                shellEngine.closeSession()
            }
        }
    }

    private fun closeTerminalWindows() {
        val terminalIds = _uiState.value.windows.filter { it.appId == MintAppId.TERMINAL }.map { it.id }
        terminalIds.forEach { closeWindow(it) }
    }

    fun showDesktop() {
        _uiState.update { state ->
            state.copy(
                windows = state.windows.map { w ->
                    if (w.workspace == state.currentWorkspace) w.copy(stateMode = WindowStateMode.MINIMIZED) else w
                },
                activeWindowId = null,
                isMenuOpen = false,
                isNotificationCenterOpen = false
            )
        }
    }

    fun moveWindow(windowId: String, deltaXDp: Float, deltaYDp: Float) {
        _uiState.update { state ->
            val maxW = state.availableWidthDp
            val maxH = (state.availableHeightDp - 72f).coerceAtLeast(220f)
            state.copy(
                windows = state.windows.map { w ->
                    if (w.id == windowId && w.stateMode == WindowStateMode.NORMAL) {
                        val newX = (w.xDp + deltaXDp).coerceIn(-w.widthDp * 0.45f, (maxW - 80f).coerceAtLeast(0f))
                        val newY = (w.yDp + deltaYDp).coerceIn(0f, (maxH - 60f).coerceAtLeast(0f))
                        w.copy(xDp = newX, yDp = newY)
                    } else w
                }
            )
        }
    }

    fun resizeWindow(windowId: String, deltaWidthDp: Float, deltaHeightDp: Float) {
        _uiState.update { state ->
            val maxW = (state.availableWidthDp - 8f).coerceAtLeast(260f)
            val maxH = (state.availableHeightDp - 76f).coerceAtLeast(220f)
            state.copy(
                windows = state.windows.map { w ->
                    if (w.id == windowId && w.stateMode == WindowStateMode.NORMAL) {
                        w.copy(
                            widthDp = (w.widthDp + deltaWidthDp).coerceIn(260f, maxW),
                            heightDp = (w.heightDp + deltaHeightDp).coerceIn(200f, maxH)
                        )
                    } else w
                }
            )
        }
    }

    // --- Real Terminal Operations ---

    fun runTerminalCommand(command: String) {
        val state = _uiState.value
        val username = state.activeProfile.username
        viewModelScope.launch {
            if (!shellEngine.isSessionAlive()) {
                shellEngine.startOrResetSession(
                    username = username,
                    stackConfig = state.stackConfig,
                    initialCwd = state.terminalCwd
                )
            }
            if (!state.isTerminalBusy && command.isNotBlank() && command.trim() != "clear" && command.trim() != "exit") {
                repository.recordTerminalCommand(username, command.trim())
                _uiState.update { cur ->
                    cur.copy(terminalHistory = (cur.terminalHistory + command.trim()).takeLast(100))
                }
            }
            shellEngine.submitInput(command)
        }
    }

    fun interruptTerminalCommand() {
        viewModelScope.launch {
            shellEngine.interruptCurrentCommand()
        }
    }

    suspend fun autocompleteTerminal(input: String): String {
        return shellEngine.autocomplete(input)
    }

    // --- File Manager (Nemo) & Desktop Files Operations ---

    fun navigateFiles(virtualPath: String) {
        val clean = rootfs.normalizeVirtualPath(_uiState.value.fileBrowserPath, virtualPath, _uiState.value.activeProfile.username)
        _uiState.update { it.copy(fileBrowserPath = clean, fileSearchQuery = "", fileSearchResults = emptyList()) }
        refreshFiles()
    }

    fun navigateFilesUp() {
        val current = _uiState.value.fileBrowserPath
        if (current == "/") return
        val parent = current.substringBeforeLast('/', "").ifEmpty { "/" }
        navigateFiles(parent)
    }

    fun refreshFiles() {
        viewModelScope.launch {
            val state = _uiState.value
            val nodes = rootfs.listDirectory(state.fileBrowserPath, state.showHiddenFiles)
            val desktopNodes = rootfs.listDirectory("/home/${state.activeProfile.username}/Bureau", showHidden = false)
            val homeBytes = rootfs.getDirectorySizeBytes("/home")
            val sysBytes = rootfs.getDirectorySizeBytes("/etc") + rootfs.getDirectorySizeBytes("/var") + rootfs.getDirectorySizeBytes("/usr")
            _uiState.update {
                it.copy(
                    fileNodes = nodes,
                    desktopFiles = desktopNodes,
                    homeStorageBytes = homeBytes,
                    systemStorageBytes = sysBytes
                )
            }
        }
    }

    fun toggleHiddenFiles() {
        _uiState.update { it.copy(showHiddenFiles = !it.showHiddenFiles) }
        refreshFiles()
    }

    fun toggleFileGridView() {
        _uiState.update { it.copy(fileGridView = !it.fileGridView) }
    }

    fun searchFiles(query: String) {
        _uiState.update { it.copy(fileSearchQuery = query) }
        viewModelScope.launch {
            if (query.isBlank()) {
                _uiState.update { it.copy(fileSearchResults = emptyList()) }
            } else {
                val results = rootfs.searchNodes(_uiState.value.fileBrowserPath, query)
                _uiState.update { it.copy(fileSearchResults = results) }
            }
        }
    }

    fun createFolder(name: String, parentDir: String? = null) {
        val clean = name.trim().replace("/", "")
        if (clean.isEmpty()) return
        val base = parentDir ?: _uiState.value.fileBrowserPath
        viewModelScope.launch {
            val path = rootfs.normalizeVirtualPath(base, clean, _uiState.value.activeProfile.username)
            val res = rootfs.createDirectory(path)
            showSnackbar(if (res.isSuccess) "Dossier « $clean » créé" else res.exceptionOrNull()?.message ?: "Erreur")
        }
    }

    fun createDocument(name: String, parentDir: String? = null) {
        val clean = name.trim().replace("/", "")
        if (clean.isEmpty()) return
        val base = parentDir ?: _uiState.value.fileBrowserPath
        viewModelScope.launch {
            val path = rootfs.normalizeVirtualPath(base, clean, _uiState.value.activeProfile.username)
            val res = rootfs.createEmptyFile(path)
            showSnackbar(if (res.isSuccess) "Fichier « $clean » créé" else res.exceptionOrNull()?.message ?: "Erreur")
        }
    }

    fun renameFileNode(virtualPath: String, newName: String) {
        viewModelScope.launch {
            val res = rootfs.renameNode(virtualPath, newName)
            showSnackbar(if (res.isSuccess) "Élément renommé" else res.exceptionOrNull()?.message ?: "Erreur")
        }
    }

    fun deleteFileNode(virtualPath: String) {
        viewModelScope.launch {
            val res = rootfs.deleteNode(virtualPath)
            showSnackbar(if (res.isSuccess) "Élément supprimé" else res.exceptionOrNull()?.message ?: "Erreur")
        }
    }

    fun copyToClipboard(virtualPath: String, isCut: Boolean) {
        _uiState.update { it.copy(clipboardPath = virtualPath, clipboardIsCut = isCut) }
        showSnackbar(if (isCut) "Coupé dans le presse-papiers" else "Copié dans le presse-papiers")
    }

    fun pasteClipboard() {
        val state = _uiState.value
        val src = state.clipboardPath ?: return
        viewModelScope.launch {
            val res = if (state.clipboardIsCut) rootfs.moveNode(src, state.fileBrowserPath)
            else rootfs.copyNode(src, state.fileBrowserPath)
            if (res.isSuccess && state.clipboardIsCut) {
                _uiState.update { it.copy(clipboardPath = null, clipboardIsCut = false) }
            }
            showSnackbar(if (res.isSuccess) "Élément collé" else res.exceptionOrNull()?.message ?: "Erreur")
        }
    }

    fun moveFileNode(sourceVirtualPath: String, destDirVirtualPath: String) {
        viewModelScope.launch {
            val cleanDest = rootfs.normalizeVirtualPath(
                _uiState.value.fileBrowserPath,
                destDirVirtualPath,
                _uiState.value.activeProfile.username
            )
            val res = rootfs.moveNode(sourceVirtualPath, cleanDest)
            showSnackbar(
                if (res.isSuccess) "Élément déplacé vers $cleanDest"
                else res.exceptionOrNull()?.message ?: "Erreur lors du déplacement"
            )
        }
    }

    fun compressNodeToZip(virtualPath: String) {
        viewModelScope.launch {
            val destZip = "$virtualPath.zip"
            val res = rootfs.compressToZip(virtualPath, destZip)
            showSnackbar(if (res.isSuccess) "Archive créée : ${destZip.substringAfterLast('/')}" else res.exceptionOrNull()?.message ?: "Erreur ZIP")
        }
    }

    fun extractZipNode(zipVirtualPath: String) {
        viewModelScope.launch {
            val destDir = zipVirtualPath.substringBeforeLast('/', "").ifEmpty { "/" }
            val res = rootfs.extractZip(zipVirtualPath, destDir)
            showSnackbar(if (res.isSuccess) "${res.getOrThrow()} fichier(s) extrait(s)" else res.exceptionOrNull()?.message ?: "Erreur extraction")
        }
    }

    fun installDebFromPath(virtualPath: String) {
        viewModelScope.launch {
            val res = repository.installCustomDebFromFile(virtualPath)
            if (res.isSuccess) {
                val pkg = res.getOrThrow()
                pushNotification("Paquet .deb installé", "${pkg.packageName} (${pkg.version}) — ${pkg.installedFilesCount} fichier(s).", "Logiciels")
                showSnackbar("Paquet .deb installé : ${pkg.packageName}")
            } else {
                showSnackbar(res.exceptionOrNull()?.message ?: "Échec d'installation .deb")
            }
        }
    }

    fun openTerminalAt(virtualPath: String) {
        val physicalTarget = repository.resolvePhysicalFile(virtualPath)?.absolutePath
        viewModelScope.launch {
            shellEngine.startOrResetSession(
                username = _uiState.value.activeProfile.username,
                stackConfig = _uiState.value.stackConfig,
                initialCwd = physicalTarget
            )
            openApp(MintAppId.TERMINAL, virtualPath)
        }
    }

    // --- Text Editor (Xed) Operations ---

    fun openFileInEditor(virtualPath: String, launchWindow: Boolean = true) {
        viewModelScope.launch {
            val res = rootfs.readTextFile(virtualPath)
            if (res.isSuccess) {
                _uiState.update {
                    it.copy(
                        editorFilePath = virtualPath,
                        editorContent = res.getOrThrow(),
                        editorDirty = false
                    )
                }
                if (launchWindow) openApp(MintAppId.EDITOR, virtualPath)
            } else {
                showSnackbar(res.exceptionOrNull()?.message ?: "Impossible d'ouvrir ce fichier")
            }
        }
    }

    fun updateEditorContent(content: String) {
        _uiState.update { it.copy(editorContent = content, editorDirty = true) }
    }

    fun saveEditorFile(customPath: String? = null) {
        val state = _uiState.value
        val targetPath = customPath?.takeIf { it.isNotBlank() }?.let {
            rootfs.normalizeVirtualPath("/home/${state.activeProfile.username}/Documents", it, state.activeProfile.username)
        } ?: state.editorFilePath

        viewModelScope.launch {
            val res = rootfs.writeTextFile(targetPath, state.editorContent)
            if (res.isSuccess) {
                _uiState.update { it.copy(editorFilePath = targetPath, editorDirty = false) }
                showSnackbar("Enregistré : $targetPath")
            } else {
                showSnackbar(res.exceptionOrNull()?.message ?: "Erreur de sauvegarde")
            }
        }
    }

    fun newEditorDocument() {
        val home = "/home/${_uiState.value.activeProfile.username}"
        _uiState.update { it.copy(editorFilePath = "$home/Documents/nouveau_document.txt", editorContent = "", editorDirty = false) }
    }

    // --- Browser Operations ---

    fun navigateBrowser(url: String) {
        _uiState.update { it.copy(browserUrl = url.trim().ifEmpty { "about:home" }) }
    }

    // --- Real Debian APT Software Manager & Updates ---

    fun updateSoftwareFilter(
        query: String? = null,
        section: String? = null,
        onlyInstalled: Boolean? = null,
        onlyCompatible: Boolean? = null
    ) {
        val next = SoftwareFilterState(
            query = query ?: filterFlow.value.query,
            section = section ?: filterFlow.value.section,
            onlyInstalled = onlyInstalled ?: filterFlow.value.onlyInstalled,
            onlyCompatible = onlyCompatible ?: filterFlow.value.onlyCompatible
        )
        filterFlow.value = next
        _uiState.update { it.copy(softwareFilter = next) }
    }

    fun syncAptRepositories() {
        viewModelScope.launch {
            val res = repository.syncAptRepositories()
            if (res.isSuccess) {
                val count = res.getOrThrow()
                pushNotification("Dépôts Debian ARM64 à jour", "$count paquets indexés depuis deb.debian.org.", "Logiciels")
                showSnackbar("$count paquets Debian ARM64 synchronisés")
            } else {
                showSnackbar("Erreur APT : ${res.exceptionOrNull()?.message}")
            }
        }
    }

    fun togglePackageInstalled(pkg: AptPackageEntity) {
        viewModelScope.launch {
            if (pkg.installed) {
                val res = repository.removeAptPackage(pkg.packageName)
                if (res.isSuccess) {
                    pushNotification("Paquet supprimé", "${pkg.packageName} retiré proprement.", "Logiciels")
                    showSnackbar("${pkg.packageName} retiré")
                } else {
                    showSnackbar(res.exceptionOrNull()?.message ?: "Erreur de suppression")
                }
            } else {
                showSnackbar("Téléchargement de ${pkg.packageName}...")
                val res = repository.installAptPackage(pkg.packageName)
                if (res.isSuccess) {
                    val updated = res.getOrThrow()
                    pushNotification(
                        title = "${updated.packageName} installé",
                        body = "Version ${updated.version} • ${updated.installedFilesCount} fichier(s) extraits.",
                        category = "Logiciels"
                    )
                    showSnackbar("${updated.packageName} installé (${updated.installedFilesCount} fichiers)")
                } else {
                    showSnackbar(res.exceptionOrNull()?.message ?: "Échec d'installation")
                }
            }
        }
    }

    fun applyPackageUpdate(pkg: AptPackageEntity) {
        viewModelScope.launch {
            val res = repository.installAptPackage(pkg.packageName)
            if (res.isSuccess) {
                pushNotification("Mise à jour appliquée", "${pkg.packageName} -> ${pkg.version}.", "Mises à jour")
                showSnackbar("${pkg.packageName} mis à jour")
            } else {
                showSnackbar(res.exceptionOrNull()?.message ?: "Échec de mise à jour")
            }
        }
    }

    fun applyAllUpdates() {
        viewModelScope.launch {
            val res = repository.upgradeAllAptPackages()
            if (res.isSuccess) {
                val count = res.getOrThrow()
                pushNotification("Mises à jour terminées", "$count paquet(s) Debian mis à jour.", "Mises à jour")
                showSnackbar("$count paquet(s) mis à jour")
            } else {
                showSnackbar(res.exceptionOrNull()?.message ?: "Échec des mises à jour")
            }
        }
    }

    fun readInstalledFilesList(packageName: String): List<String> {
        val file = File(rootfs.physicalRootPath, "var/lib/dpkg/info/$packageName.list")
        return if (file.exists()) file.readLines().filter { it.isNotBlank() } else emptyList()
    }

    fun toggleService(service: LinuxServiceEntity) {
        if (service.isEssential && service.active) {
            showSnackbar("Service essentiel (${service.serviceName}) protégé")
            return
        }
        viewModelScope.launch {
            val next = !service.active
            repository.setServiceActive(service.serviceName, next)
            val msg = if (next) "Service ${service.serviceName} démarré" else "Service ${service.serviceName} arrêté"
            pushNotification("Services système", msg, "Administration")
            showSnackbar(msg)
        }
    }

    // --- Customization, Panel & V1 Stack Operations ---

    fun togglePinApp(appId: MintAppId) {
        val current = _uiState.value.activeProfile
        val list = current.pinnedAppsCsv.split(',').filter { it.isNotBlank() }.toMutableList()
        if (list.contains(appId.name)) list.remove(appId.name) else list.add(appId.name)
        viewModelScope.launch {
            repository.updateProfilePreferences(current.copy(pinnedAppsCsv = list.joinToString(",")))
        }
    }

    fun updateThemePreferences(
        darkTheme: Boolean? = null,
        accent: MintAccent? = null,
        wallpaper: WallpaperPreset? = null,
        panelPosition: PanelPosition? = null,
        panelCompact: Boolean? = null,
        showDesktopIcons: Boolean? = null,
        showVirtualKeys: Boolean? = null,
        uiScale: Float? = null
    ) {
        val current = _uiState.value.activeProfile
        val updated = current.copy(
            darkTheme = darkTheme ?: current.darkTheme,
            accentId = accent?.id ?: current.accentId,
            wallpaperId = wallpaper?.id ?: current.wallpaperId,
            panelPosition = panelPosition?.id ?: current.panelPosition,
            panelCompact = panelCompact ?: current.panelCompact,
            showDesktopIcons = showDesktopIcons ?: current.showDesktopIcons,
            showVirtualKeys = showVirtualKeys ?: current.showVirtualKeys,
            uiScale = uiScale ?: current.uiScale
        )
        viewModelScope.launch {
            repository.updateProfilePreferences(updated)
        }
    }

    fun updateRuntimeStack(
        backend: ExecutionBackend? = null,
        desktop: DesktopEnvironment? = null,
        xWaylandEnabled: Boolean? = null,
        pipeWireEnabled: Boolean? = null,
        flatpakEnabled: Boolean? = null
    ) {
        viewModelScope.launch {
            repository.updateStackConfig(
                backend = backend,
                desktop = desktop,
                xWaylandEnabled = xWaylandEnabled,
                pipeWireEnabled = pipeWireEnabled,
                flatpakEnabled = flatpakEnabled
            )
            val msg = when {
                desktop != null -> "Disposition bureau : ${desktop.label}"
                backend != null -> "Mode d'exécution : ${backend.label}"
                xWaylandEnabled != null -> if (xWaylandEnabled) "Pont tunnel / affichage actif" else "Pont tunnel / affichage en pause"
                pipeWireEnabled != null -> if (pipeWireEnabled) "Audio média actif" else "Audio média en pause"
                flatpakEnabled != null -> if (flatpakEnabled) "Outils complémentaires activés" else "Outils complémentaires désactivés"
                else -> "Configuration ShellDesk mise à jour"
            }
            showSnackbar(msg)
        }
    }

    fun toggleSidebarVisible(visible: Boolean? = null) {
        val next = visible ?: !_uiState.value.isSidebarVisible
        _uiState.update { it.copy(isSidebarVisible = next) }
        viewModelScope.launch {
            repository.updateStackConfig(showSidebarByDefault = next)
        }
    }

    fun toggleSidebarExpanded(expanded: Boolean? = null) {
        _uiState.update { it.copy(isSidebarExpanded = expanded ?: !it.isSidebarExpanded) }
    }

    fun completeFirstRunSetup(
        fullName: String,
        darkTheme: Boolean,
        accent: MintAccent,
        wallpaper: WallpaperPreset,
        panelPosition: PanelPosition,
        showSidebarByDefault: Boolean,
        uiScale: Float
    ) {
        val current = _uiState.value.activeProfile
        val cleanName = fullName.trim().ifEmpty { current.fullName }
        val updatedProfile = current.copy(
            fullName = cleanName,
            darkTheme = darkTheme,
            accentId = accent.id,
            wallpaperId = wallpaper.id,
            panelPosition = panelPosition.id,
            showDesktopIcons = true,
            uiScale = uiScale.coerceIn(0.80f, 1.25f)
        )
        viewModelScope.launch {
            repository.updateProfilePreferences(updatedProfile)
            repository.updateStackConfig(
                hasCompletedSetup = true,
                showSidebarByDefault = showSidebarByDefault
            )
            _uiState.update { it.copy(isSidebarVisible = showSidebarByDefault) }
            showSnackbar("Bienvenue sur ShellDesk, $cleanName")
        }
    }

    fun skipFirstRunSetup() {
        viewModelScope.launch {
            repository.updateStackConfig(hasCompletedSetup = true)
        }
    }

    fun reopenFirstRunSetup() {
        viewModelScope.launch {
            repository.updateStackConfig(hasCompletedSetup = false)
            _uiState.update { it.copy(isMenuOpen = false, isNotificationCenterOpen = false) }
        }
    }

    // --- User Profiles & Lock Screen Operations ---

    fun lockSession() {
        _uiState.update { it.copy(isLocked = true, lockError = null, isMenuOpen = false, isNotificationCenterOpen = false) }
    }

    fun unlockSession(enteredPassword: String = "") {
        val expected = _uiState.value.activeProfile.password
        if (expected.isNotEmpty() && enteredPassword != expected) {
            _uiState.update { it.copy(lockError = "Mot de passe incorrect") }
        } else {
            _uiState.update { it.copy(isLocked = false, lockError = null) }
        }
    }

    fun switchUser(profileId: Int) {
        viewModelScope.launch {
            val active = repository.switchUserProfile(profileId)
            _uiState.update {
                it.copy(
                    isLocked = false,
                    lockError = null,
                    isMenuOpen = false,
                    isNotificationCenterOpen = false,
                    windows = emptyList(),
                    activeWindowId = null
                )
            }
            if (active != null) {
                pushNotification("Session utilisateur", "Connecté en tant que ${active.fullName} (@${active.username}).", "Utilisateurs")
                showSnackbar("Session ouverte : ${active.fullName}")
            }
        }
    }

    fun createUser(username: String, fullName: String, role: String, password: String, avatarIndex: Int) {
        viewModelScope.launch {
            val res = repository.createUserProfile(username, fullName, role, password, avatarIndex)
            if (res.isSuccess) showSnackbar("Profil « ${res.getOrThrow().username} » créé")
            else showSnackbar(res.exceptionOrNull()?.message ?: "Impossible de créer le profil")
        }
    }

    fun deleteUser(profileId: Int) {
        viewModelScope.launch {
            val res = repository.deleteUserProfile(profileId)
            showSnackbar(if (res.isSuccess) "Profil supprimé" else res.exceptionOrNull()?.message ?: "Erreur")
        }
    }

    // --- Local GGUF AI Engine Operations ---

    fun downloadLocalModel(model: LocalLlmModelEntity) {
        viewModelScope.launch {
            showSnackbar("Téléchargement de ${model.displayName}...")
            val res = repository.localLlmEngine.downloadModel(model)
            if (res.isSuccess) {
                pushNotification("Modèle IA prêt", "${model.displayName} téléchargé localement.", "IA Locale")
                showSnackbar("${model.displayName} téléchargé")
            } else {
                showSnackbar(res.exceptionOrNull()?.message ?: "Téléchargement interrompu")
            }
        }
    }

    fun cancelLocalModelDownload() {
        repository.localLlmEngine.cancelDownload()
        showSnackbar("Téléchargement annulé")
    }

    fun importLocalGguf(uri: Uri) {
        viewModelScope.launch {
            val res = repository.localLlmEngine.importGgufFromUri(uri)
            if (res.isSuccess) {
                val m = res.getOrThrow()
                showSnackbar("Modèle importé : ${m.displayName}")
            } else {
                showSnackbar(res.exceptionOrNull()?.message ?: "Import .gguf refusé")
            }
        }
    }

    fun loadLocalModel(model: LocalLlmModelEntity) {
        viewModelScope.launch {
            showSnackbar("Chargement de ${model.displayName} en RAM...")
            val res = repository.localLlmEngine.loadModel(model)
            showSnackbar(res.getOrElse { it.message ?: "Impossible de charger le modèle" })
        }
    }

    fun unloadLocalModel() {
        viewModelScope.launch {
            repository.localLlmEngine.unloadModel()
            showSnackbar("Modèle déchargé de la RAM")
        }
    }

    fun deleteLocalModel(model: LocalLlmModelEntity) {
        viewModelScope.launch {
            repository.localLlmEngine.deleteModel(model)
            showSnackbar("Modèle supprimé du stockage local")
        }
    }

    // --- Remote Hosts (SSH / VNC / code-server) ---

    fun saveRemoteHost(host: RemoteHostEntity) {
        viewModelScope.launch {
            repository.saveRemoteHost(host)
            showSnackbar("Hôte enregistré : ${host.name}")
        }
    }

    fun deleteRemoteHost(id: Int) {
        viewModelScope.launch {
            repository.deleteRemoteHost(id)
            showSnackbar("Profil hôte supprimé")
        }
    }

    fun touchRemoteHost(host: RemoteHostEntity) {
        viewModelScope.launch {
            repository.touchRemoteHostConnected(host)
        }
    }

    fun openBrowserUrl(url: String) {
        _uiState.update { it.copy(browserUrl = url) }
        openApp(MintAppId.BROWSER, url)
    }

    fun showSnackbar(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    fun dismissSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun parseDisplayMode(value: String): DisplayMode {
        return DisplayMode.entries.firstOrNull { it.name == value } ?: DisplayMode.AUTO
    }
}
