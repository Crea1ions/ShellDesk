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
import com.example.data.runtime.ShellIdentity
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
import com.example.model.FileOpenResolver
import com.example.model.FileOpenTarget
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
import com.example.model.minWindowHeightDp
import com.example.model.minWindowWidthDp
import com.example.model.supportsMultipleWindows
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

data class FileManagerWindowState(
    val currentPath: String = "/home/mint",
    val nodes: List<LinuxFileNode> = emptyList(),
    val showHiddenFiles: Boolean = false,
    val gridView: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<LinuxFileNode> = emptyList(),
    val isSearchActive: Boolean = false
)

data class EditorWindowState(
    val filePath: String = "/home/mint/Documents/Guide_ShellDesk.md",
    val content: String = "",
    val dirty: Boolean = false
)

data class CodeTab(
    val virtualPath: String,
    val title: String,
    val content: String,
    val dirty: Boolean = false
)

/** Code editor state lives here (not in the composition) so open tabs and unsaved edits survive recreation. */
data class CodeEditorWindowState(
    val tabs: List<CodeTab> = emptyList(),
    val activePath: String? = null,
    val workspacePath: String? = null,
    // Last window.openRequestId already applied, to avoid re-opening the target after the UI is recreated.
    val handledOpenRequest: Int = -1
)

data class TerminalWindowState(
    val lines: List<TerminalLine> = emptyList(),
    val cwd: String = "/home/mint",
    val isSessionActive: Boolean = false,
    val isBusy: Boolean = false,
    val exitCode: Int = 0
)

/** What to do once every window with unsaved changes has been resolved. */
sealed interface UnsavedFollowUp {
    data object None : UnsavedFollowUp
    data object ExitApp : UnsavedFollowUp
    data class SwitchUser(val profileId: Int) : UnsavedFollowUp
}

data class UnsavedClosePrompt(val windowId: String, val followUp: UnsavedFollowUp = UnsavedFollowUp.None)

enum class UnsavedCloseDecision { SAVE, DISCARD, CANCEL }

data class DesktopUiState(
    val isReady: Boolean = false,
    val isLocked: Boolean = false,
    val lockError: String? = null,
    val activeProfile: UserProfileEntity = UserProfileEntity(
        id = 1,
        username = ShellIdentity.DEFAULT_USERNAME,
        fullName = "Utilisateur ShellDesk"
    ),
    // True until the first-run wizard creates the initial profile (the username is chosen there).
    val needsProfileSetup: Boolean = false,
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
    val stageWidthDp: Float = 342f,
    val stageHeightDp: Float = 740f,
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
    // Real Terminal state (active/default + per-window map)
    val terminalLines: List<TerminalLine> = emptyList(),
    val terminalCwd: String = "/home/mint",
    val terminalPhysicalHome: String = "",
    val terminalHistory: List<String> = emptyList(),
    val isTerminalSessionActive: Boolean = false,
    val isTerminalBusy: Boolean = false,
    val terminalExitCode: Int = 0,
    val terminalWindowStates: Map<String, TerminalWindowState> = emptyMap(),
    // File manager state (active/default + per-window map)
    val fileBrowserPath: String = "/home/mint",
    val fileNodes: List<LinuxFileNode> = emptyList(),
    val showHiddenFiles: Boolean = false,
    val fileGridView: Boolean = false,
    val fileSearchQuery: String = "",
    val fileSearchResults: List<LinuxFileNode> = emptyList(),
    val fileWindowStates: Map<String, FileManagerWindowState> = emptyMap(),
    val clipboardPath: String? = null,
    val clipboardIsCut: Boolean = false,
    // Text editor state (active/default + per-window map)
    val editorFilePath: String = "/home/mint/Documents/Guide_ShellDesk.md",
    val editorContent: String = "",
    val editorDirty: Boolean = false,
    val editorWindowStates: Map<String, EditorWindowState> = emptyMap(),
    val codeWindowStates: Map<String, CodeEditorWindowState> = emptyMap(),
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
    val snackbarMessage: String? = null,
    val unsavedClosePrompt: UnsavedClosePrompt? = null,
    val exitRequested: Boolean = false
) {
    fun fileStateFor(windowId: String): FileManagerWindowState {
        return fileWindowStates[windowId] ?: FileManagerWindowState(
            currentPath = fileBrowserPath,
            nodes = fileNodes,
            showHiddenFiles = showHiddenFiles,
            gridView = fileGridView,
            searchQuery = fileSearchQuery,
            searchResults = fileSearchResults,
            isSearchActive = fileSearchQuery.isNotBlank()
        )
    }

    fun codeStateFor(windowId: String): CodeEditorWindowState = codeWindowStates[windowId] ?: CodeEditorWindowState()

    fun editorStateFor(windowId: String): EditorWindowState {
        return editorWindowStates[windowId] ?: EditorWindowState(
            filePath = editorFilePath,
            content = editorContent,
            dirty = editorDirty
        )
    }

    fun terminalStateFor(windowId: String): TerminalWindowState {
        return terminalWindowStates[windowId] ?: TerminalWindowState(
            lines = terminalLines,
            cwd = terminalCwd,
            isSessionActive = isTerminalSessionActive,
            isBusy = isTerminalBusy,
            exitCode = terminalExitCode
        )
    }
}

object DesktopWindowManager {

    data class TransitionResult(
        val windows: List<DesktopWindow>,
        val activeWindowId: String?,
        val nextZIndex: Int
    )

    fun clampWindowToStage(
        window: DesktopWindow,
        stageWidthDp: Float,
        stageHeightDp: Float
    ): DesktopWindow {
        if (window.stateMode != WindowStateMode.NORMAL) return window
        val maxW = (stageWidthDp - 4f).coerceAtLeast(180f)
        val maxH = (stageHeightDp - 4f).coerceAtLeast(140f)
        val minW = window.minWidthDp.coerceAtMost(maxW)
        val minH = window.minHeightDp.coerceAtMost(maxH)
        val w = window.widthDp.coerceIn(minW, maxW)
        val h = window.heightDp.coerceIn(minH, maxH)
        val x = window.xDp.coerceIn(0f, (stageWidthDp - w).coerceAtLeast(0f))
        val y = window.yDp.coerceIn(0f, (stageHeightDp - h).coerceAtLeast(0f))
        return window.copy(xDp = x, yDp = y, widthDp = w, heightDp = h)
    }

    fun selectOrToggleWindow(
        windows: List<DesktopWindow>,
        activeWindowId: String?,
        currentWorkspace: Int,
        windowId: String,
        currentZSeed: Int,
        isCompactViewport: Boolean
    ): TransitionResult {
        val target = windows.firstOrNull { it.id == windowId }
            ?: return TransitionResult(windows, activeWindowId, currentZSeed)
        return if (target.id == activeWindowId && target.stateMode != WindowStateMode.MINIMIZED) {
            minimizeWindow(windows, currentWorkspace, windowId, currentZSeed)
        } else {
            focusWindow(windows, activeWindowId, windowId, currentZSeed, isCompactViewport)
        }
    }

    fun focusWindow(
        windows: List<DesktopWindow>,
        activeWindowId: String?,
        windowId: String,
        currentZSeed: Int,
        isCompactViewport: Boolean
    ): TransitionResult {
        val targetWin = windows.firstOrNull { it.id == windowId }
            ?: return TransitionResult(windows, activeWindowId, currentZSeed)
        val maxZ = windows.maxOfOrNull { it.zIndex } ?: currentZSeed
        val elevatedZ = maxZ.coerceAtLeast(currentZSeed) + 1

        val updated = windows.map { w ->
            if (w.id == windowId) {
                val restoredMode = if (w.stateMode == WindowStateMode.MINIMIZED) {
                    if (w.wasMaximizedBeforeMinimize || isCompactViewport) {
                        WindowStateMode.MAXIMIZED
                    } else {
                        WindowStateMode.NORMAL
                    }
                } else {
                    w.stateMode
                }
                w.copy(
                    zIndex = elevatedZ,
                    stateMode = restoredMode,
                    wasMaximizedBeforeMinimize = false
                )
            } else w
        }
        return TransitionResult(updated, windowId, elevatedZ)
    }

    fun minimizeWindow(
        windows: List<DesktopWindow>,
        currentWorkspace: Int,
        windowId: String,
        currentZSeed: Int
    ): TransitionResult {
        val updated = windows.map { w ->
            if (w.id == windowId) {
                w.copy(
                    stateMode = WindowStateMode.MINIMIZED,
                    wasMaximizedBeforeMinimize = w.stateMode == WindowStateMode.MAXIMIZED
                )
            } else w
        }
        val nextActive = updated
            .filter { it.workspace == currentWorkspace && it.stateMode != WindowStateMode.MINIMIZED }
            .maxByOrNull { it.zIndex }?.id
        return TransitionResult(updated, nextActive, currentZSeed)
    }

    fun toggleMaximizeWindow(
        windows: List<DesktopWindow>,
        windowId: String,
        currentZSeed: Int,
        stageWidthDp: Float,
        stageHeightDp: Float
    ): TransitionResult {
        val elevatedZ = (windows.maxOfOrNull { it.zIndex } ?: currentZSeed).coerceAtLeast(currentZSeed) + 1
        val updated = windows.map { w ->
            if (w.id == windowId) {
                val nextMode = if (w.stateMode == WindowStateMode.MAXIMIZED) WindowStateMode.NORMAL else WindowStateMode.MAXIMIZED
                val candidate = w.copy(stateMode = nextMode, zIndex = elevatedZ, wasMaximizedBeforeMinimize = false)
                if (nextMode == WindowStateMode.NORMAL) clampWindowToStage(candidate, stageWidthDp, stageHeightDp)
                else candidate
            } else w
        }
        return TransitionResult(updated, windowId, elevatedZ)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopViewModel(application: Application) : AndroidViewModel(application) {

    private val database = MintDatabase.getInstance(application)
    private val rootfs = DebianRootfsRepository(application)
    private val telemetryProvider = SystemTelemetryProvider(application)
    val repository = MintRepository(database, rootfs, telemetryProvider)
    private val terminalEngines = mutableMapOf<String, ShellEngine>()
    private val terminalWatchersStarted = mutableSetOf<String>()

    private val filterFlow = MutableStateFlow(SoftwareFilterState())

    private val _uiState = MutableStateFlow(DesktopUiState())
    val uiState: StateFlow<DesktopUiState> = _uiState.asStateFlow()

    private var nextZIndex = 10

    init {
        getOrCreateTerminalEngine(DEFAULT_TERMINAL_KEY)
        bootstrap()
    }

    private fun getOrCreateTerminalEngine(windowKey: String): ShellEngine {
        val existing = terminalEngines[windowKey]
        if (existing != null) return existing
        val engine = ShellEngine(repository)
        engine.attachCallbacks(
            ShellSessionCallbacks(
                onAppendLine = { line ->
                    _uiState.update { state ->
                        val prev = state.terminalWindowStates[windowKey] ?: TerminalWindowState(
                            lines = state.terminalLines,
                            cwd = state.terminalCwd
                        )
                        val updatedLines = (prev.lines + line).takeLast(600)
                        val nextMap = state.terminalWindowStates + (windowKey to prev.copy(lines = updatedLines))
                        val isMirror = shouldMirrorTerminal(state, windowKey)
                        state.copy(
                            terminalWindowStates = nextMap,
                            terminalLines = if (isMirror) updatedLines else state.terminalLines
                        )
                    }
                },
                onClearScreen = {
                    _uiState.update { state ->
                        val prev = state.terminalWindowStates[windowKey] ?: TerminalWindowState(cwd = state.terminalCwd)
                        val nextMap = state.terminalWindowStates + (windowKey to prev.copy(lines = emptyList()))
                        val isMirror = shouldMirrorTerminal(state, windowKey)
                        state.copy(
                            terminalWindowStates = nextMap,
                            terminalLines = if (isMirror) emptyList() else state.terminalLines
                        )
                    }
                },
                onCwdChanged = { newCwd ->
                    _uiState.update { state ->
                        val prev = state.terminalWindowStates[windowKey] ?: TerminalWindowState(lines = state.terminalLines)
                        val nextMap = state.terminalWindowStates + (windowKey to prev.copy(cwd = newCwd))
                        val isMirror = shouldMirrorTerminal(state, windowKey)
                        state.copy(
                            terminalWindowStates = nextMap,
                            terminalCwd = if (isMirror) newCwd else state.terminalCwd
                        )
                    }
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
                    if (windowKey == DEFAULT_TERMINAL_KEY) closeTerminalWindows()
                    else closeWindow(windowKey)
                }
            )
        )
        terminalEngines[windowKey] = engine
        if (terminalWatchersStarted.add(windowKey)) {
            viewModelScope.launch {
                engine.isSessionActive.collectLatest { active ->
                    _uiState.update { state ->
                        val prev = state.terminalWindowStates[windowKey] ?: TerminalWindowState(
                            lines = state.terminalLines,
                            cwd = state.terminalCwd
                        )
                        val nextMap = state.terminalWindowStates + (windowKey to prev.copy(isSessionActive = active))
                        val isMirror = shouldMirrorTerminal(state, windowKey)
                        state.copy(
                            terminalWindowStates = nextMap,
                            isTerminalSessionActive = if (isMirror) active else state.isTerminalSessionActive
                        )
                    }
                }
            }
            viewModelScope.launch {
                engine.isCommandRunning.collectLatest { busy ->
                    _uiState.update { state ->
                        val prev = state.terminalWindowStates[windowKey] ?: TerminalWindowState(
                            lines = state.terminalLines,
                            cwd = state.terminalCwd
                        )
                        val nextMap = state.terminalWindowStates + (windowKey to prev.copy(isBusy = busy))
                        val isMirror = shouldMirrorTerminal(state, windowKey)
                        state.copy(
                            terminalWindowStates = nextMap,
                            isTerminalBusy = if (isMirror) busy else state.isTerminalBusy
                        )
                    }
                }
            }
            viewModelScope.launch {
                engine.lastExitCode.collectLatest { code ->
                    _uiState.update { state ->
                        val prev = state.terminalWindowStates[windowKey] ?: TerminalWindowState(
                            lines = state.terminalLines,
                            cwd = state.terminalCwd
                        )
                        val nextMap = state.terminalWindowStates + (windowKey to prev.copy(exitCode = code))
                        val isMirror = shouldMirrorTerminal(state, windowKey)
                        state.copy(
                            terminalWindowStates = nextMap,
                            terminalExitCode = if (isMirror) code else state.terminalExitCode
                        )
                    }
                }
            }
        }
        return engine
    }

    private fun shouldMirrorTerminal(state: DesktopUiState, windowKey: String): Boolean {
        val activeWin = state.windows.firstOrNull { it.id == state.activeWindowId && it.appId == MintAppId.TERMINAL }
        if (activeWin != null) return activeWin.id == windowKey
        val firstTerm = state.windows.firstOrNull { it.appId == MintAppId.TERMINAL }
        return if (firstTerm != null) firstTerm.id == windowKey else windowKey == DEFAULT_TERMINAL_KEY
    }

    private fun resolveTerminalKey(windowId: String?): String {
        if (!windowId.isNullOrBlank()) return windowId
        val state = _uiState.value
        val activeTerm = state.windows.firstOrNull { it.id == state.activeWindowId && it.appId == MintAppId.TERMINAL }
        if (activeTerm != null) return activeTerm.id
        val anyTerm = state.windows.firstOrNull { it.appId == MintAppId.TERMINAL }
        return anyTerm?.id ?: DEFAULT_TERMINAL_KEY
    }

    private fun resolveFileWindowId(windowId: String?): String? {
        if (!windowId.isNullOrBlank()) return windowId
        val state = _uiState.value
        val activeFiles = state.windows.firstOrNull { it.id == state.activeWindowId && it.appId == MintAppId.FILES }
        if (activeFiles != null) return activeFiles.id
        return state.windows.firstOrNull { it.appId == MintAppId.FILES }?.id
    }

    private fun resolveEditorWindowId(windowId: String?): String? {
        if (!windowId.isNullOrBlank()) return windowId
        val state = _uiState.value
        val activeEd = state.windows.firstOrNull { it.id == state.activeWindowId && it.appId == MintAppId.EDITOR }
        if (activeEd != null) return activeEd.id
        return state.windows.firstOrNull { it.appId == MintAppId.EDITOR }?.id
    }

    private fun bootstrap() {
        viewModelScope.launch {
            repository.initializeIfNeeded()
            if (!repository.hasProfiles()) {
                _uiState.update { it.copy(isReady = true, needsProfileSetup = true) }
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
                            _uiState.value.windows.filter { it.appId == MintAppId.TERMINAL }.forEach { win ->
                                getOrCreateTerminalEngine(win.id).startOrResetSession(
                                    username = profile.username,
                                    stackConfig = _uiState.value.stackConfig
                                )
                            }
                        } else if (switchedUser && _uiState.value.activeProfile.username != profile.username) {
                            terminalEngines.values.forEach { it.closeSession() }
                        }

                        _uiState.update { current ->
                            val welcome = buildWelcomeTerminalLines(physicalHome)
                            val updatedTermStates = if (switchedUser) {
                                current.terminalWindowStates.mapValues { (_, ts) ->
                                    ts.copy(lines = welcome, cwd = physicalHome, isBusy = false, exitCode = 0)
                                }
                            } else current.terminalWindowStates
                            val updatedFileStates = if (current.activeProfile.username != profile.username) {
                                current.fileWindowStates.mapValues { (_, fs) ->
                                    fs.copy(currentPath = homePath, searchQuery = "", searchResults = emptyList(), isSearchActive = false)
                                }
                            } else current.fileWindowStates
                            current.copy(
                                isReady = true,
                                needsProfileSetup = false,
                                activeProfile = profile,
                                terminalPhysicalHome = physicalHome,
                                terminalCwd = if (switchedUser) physicalHome else current.terminalCwd,
                                terminalHistory = history,
                                fileBrowserPath = if (current.activeProfile.username != profile.username) homePath else current.fileBrowserPath,
                                terminalLines = if (switchedUser) welcome else current.terminalLines,
                                terminalWindowStates = updatedTermStates,
                                fileWindowStates = updatedFileStates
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
                            isSidebarVisible = true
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

    fun updateStageViewport(widthDp: Float, heightDp: Float) {
        if (widthDp <= 0f || heightDp <= 0f) return
        _uiState.update { state ->
            val clampedWindows = state.windows.map { w ->
                clampWindowToStage(w, widthDp, heightDp)
            }
            state.copy(
                stageWidthDp = widthDp,
                stageHeightDp = heightDp,
                windows = clampedWindows
            )
        }
    }

    private fun clampWindowToStage(
        window: DesktopWindow,
        stageWidthDp: Float,
        stageHeightDp: Float
    ): DesktopWindow = DesktopWindowManager.clampWindowToStage(window, stageWidthDp, stageHeightDp)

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

    fun openNewWindow(appId: MintAppId, targetPath: String? = null) {
        openApp(appId = appId, targetPath = targetPath, forceNewWindow = true)
    }

    fun openApp(appId: MintAppId, targetPath: String? = null, forceNewWindow: Boolean = false) {
        val state = _uiState.value
        val allowNew = appId.supportsMultipleWindows() && (
            forceNewWindow ||
                (targetPath != null && state.windows.any { it.appId == appId })
            )
        val existing = if (allowNew) null else state.windows.firstOrNull { it.appId == appId }

        if (existing != null) {
            if (appId == MintAppId.FILES && targetPath != null) {
                navigateFiles(targetPath, windowId = existing.id)
            }
            if (appId == MintAppId.EDITOR && targetPath != null) {
                openFileInEditor(targetPath, launchWindow = false, windowId = existing.id)
            }
            if (appId == MintAppId.BROWSER && targetPath != null) {
                _uiState.update { it.copy(browserUrl = targetPath) }
            }
            if (appId == MintAppId.TERMINAL) {
                val engine = getOrCreateTerminalEngine(existing.id)
                if (!engine.isSessionAlive()) {
                    val physicalTarget = targetPath?.let { repository.resolvePhysicalFile(it)?.absolutePath }
                    viewModelScope.launch {
                        engine.startOrResetSession(
                            username = state.activeProfile.username,
                            stackConfig = state.stackConfig,
                            initialCwd = physicalTarget
                        )
                    }
                }
            }
            _uiState.update { current ->
                val maxZ = (current.windows.maxOfOrNull { it.zIndex } ?: nextZIndex).coerceAtLeast(nextZIndex)
                nextZIndex = maxZ + 1
                val targetStateMode = if (existing.stateMode == WindowStateMode.MINIMIZED) {
                    if (existing.wasMaximizedBeforeMinimize ||
                        (current.resolvedDisplayMode == ResolvedDisplayMode.SMARTPHONE && current.availableWidthDp < 600f)
                    ) {
                        WindowStateMode.MAXIMIZED
                    } else {
                        WindowStateMode.NORMAL
                    }
                } else existing.stateMode

                current.copy(
                    windows = current.windows.map { w ->
                        if (w.id == existing.id) {
                            w.copy(
                                stateMode = targetStateMode,
                                zIndex = nextZIndex,
                                workspace = current.currentWorkspace,
                                targetPath = targetPath ?: w.targetPath,
                                openRequestId = if (targetPath != null) w.openRequestId + 1 else w.openRequestId,
                                wasMaximizedBeforeMinimize = false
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
        val newWindowId = UUID.randomUUID().toString()
        val stageW = state.stageWidthDp.coerceAtLeast(280f)
        val stageH = state.stageHeightDp.coerceAtLeast(220f)
        val offsetStep = (state.windows.count { it.workspace == state.currentWorkspace } % 5) * 18f
        val desiredW = when (appId) {
            MintAppId.FILES, MintAppId.SOFTWARE, MintAppId.BROWSER, MintAppId.CODE_IDE, MintAppId.IMAGE_VIEWER -> 680f
            MintAppId.TERMINAL, MintAppId.EDITOR, MintAppId.ADMIN, MintAppId.OLLAMA_CODEX, MintAppId.REMOTE_DESKTOP -> 580f
            else -> 520f
        }
        val minW = appId.minWindowWidthDp().coerceAtMost((stageW - 8f).coerceAtLeast(180f))
        val minH = appId.minWindowHeightDp().coerceAtMost((stageH - 8f).coerceAtLeast(140f))
        val defaultW = desiredW.coerceAtMost((stageW - 16f).coerceAtLeast(minW)).coerceAtLeast(minW)
        val defaultH = 460f.coerceAtMost((stageH - 16f).coerceAtLeast(minH)).coerceAtLeast(minH)

        val initX = (14f + offsetStep).coerceIn(4f, (stageW - defaultW - 4f).coerceAtLeast(4f))
        val initY = (14f + offsetStep).coerceIn(4f, (stageH - defaultH - 4f).coerceAtLeast(4f))

        val isCompactViewport = state.resolvedDisplayMode == ResolvedDisplayMode.SMARTPHONE && state.availableWidthDp < 600f
        val initialMode = if (isCompactViewport) WindowStateMode.MAXIMIZED else WindowStateMode.NORMAL

        val newWindow = DesktopWindow(
            id = newWindowId,
            appId = appId,
            title = appId.titleFr,
            workspace = state.currentWorkspace,
            stateMode = initialMode,
            xDp = initX,
            yDp = initY,
            widthDp = defaultW,
            heightDp = defaultH,
            zIndex = nextZIndex,
            targetPath = targetPath,
            minWidthDp = appId.minWindowWidthDp(),
            minHeightDp = appId.minWindowHeightDp()
        )

        if (appId == MintAppId.BROWSER && targetPath != null) {
            _uiState.update { it.copy(browserUrl = targetPath) }
        }

        // Initialize per-window isolated state for multi-instance core apps
        val homePath = "/home/${state.activeProfile.username}"
        val nextFileStates = if (appId == MintAppId.FILES) {
            val initPath = targetPath?.let { rootfs.normalizeVirtualPath(homePath, it, state.activeProfile.username) } ?: homePath
            state.fileWindowStates + (newWindowId to FileManagerWindowState(
                currentPath = initPath,
                showHiddenFiles = state.showHiddenFiles,
                gridView = state.fileGridView
            ))
        } else state.fileWindowStates

        val nextEditorStates = if (appId == MintAppId.EDITOR) {
            val initPath = targetPath ?: state.editorFilePath
            val initContent = if (targetPath == null) state.editorContent else ""
            state.editorWindowStates + (newWindowId to EditorWindowState(
                filePath = initPath,
                content = initContent,
                dirty = false
            ))
        } else state.editorWindowStates

        val nextTermStates = if (appId == MintAppId.TERMINAL) {
            val physicalTarget = targetPath?.let { repository.resolvePhysicalFile(it)?.absolutePath }
            val startCwd = physicalTarget ?: state.terminalPhysicalHome.ifEmpty { state.terminalCwd }
            val welcome = buildWelcomeTerminalLines(startCwd)
            state.terminalWindowStates + (newWindowId to TerminalWindowState(
                lines = welcome,
                cwd = startCwd
            ))
        } else state.terminalWindowStates

        _uiState.update { current ->
            current.copy(
                windows = current.windows + newWindow,
                activeWindowId = newWindow.id,
                isMenuOpen = false,
                isNotificationCenterOpen = false,
                fileWindowStates = nextFileStates,
                editorWindowStates = nextEditorStates,
                terminalWindowStates = nextTermStates
            )
        }

        if (appId == MintAppId.FILES) {
            refreshFilesForWindow(newWindowId)
        }
        if (appId == MintAppId.EDITOR && targetPath != null) {
            openFileInEditor(targetPath, launchWindow = false, windowId = newWindowId)
        }
        if (appId == MintAppId.TERMINAL) {
            val physicalTarget = targetPath?.let { repository.resolvePhysicalFile(it)?.absolutePath }
            val engine = getOrCreateTerminalEngine(newWindowId)
            viewModelScope.launch {
                engine.startOrResetSession(
                    username = state.activeProfile.username,
                    stackConfig = state.stackConfig,
                    initialCwd = physicalTarget
                )
            }
        }
    }

    fun selectOrToggleWindow(windowId: String) {
        val state = _uiState.value
        val target = state.windows.firstOrNull { it.id == windowId } ?: return
        if (target.id == state.activeWindowId && target.stateMode != WindowStateMode.MINIMIZED) {
            minimizeWindow(windowId)
        } else {
            focusWindow(windowId)
        }
    }

    fun focusWindow(windowId: String) {
        _uiState.update { state ->
            val targetWin = state.windows.firstOrNull { it.id == windowId } ?: return@update state
            val maxZ = state.windows.maxOfOrNull { it.zIndex } ?: nextZIndex
            if (state.activeWindowId == windowId &&
                targetWin.stateMode != WindowStateMode.MINIMIZED &&
                targetWin.zIndex == maxZ &&
                !state.isMenuOpen &&
                !state.isNotificationCenterOpen
            ) {
                return@update state
            }
            val isCompactViewport = state.resolvedDisplayMode == ResolvedDisplayMode.SMARTPHONE && state.availableWidthDp < 600f
            val result = DesktopWindowManager.focusWindow(
                windows = state.windows,
                activeWindowId = state.activeWindowId,
                windowId = windowId,
                currentZSeed = nextZIndex,
                isCompactViewport = isCompactViewport
            )
            nextZIndex = result.nextZIndex

            var nextState = state.copy(
                windows = result.windows,
                activeWindowId = result.activeWindowId,
                isMenuOpen = false,
                isNotificationCenterOpen = false
            )
            if (targetWin.appId == MintAppId.FILES) {
                val fs = nextState.fileWindowStates[windowId]
                if (fs != null) {
                    nextState = nextState.copy(
                        fileBrowserPath = fs.currentPath,
                        fileNodes = fs.nodes,
                        showHiddenFiles = fs.showHiddenFiles,
                        fileGridView = fs.gridView,
                        fileSearchQuery = fs.searchQuery,
                        fileSearchResults = fs.searchResults
                    )
                }
            } else if (targetWin.appId == MintAppId.EDITOR) {
                val es = nextState.editorWindowStates[windowId]
                if (es != null) {
                    nextState = nextState.copy(
                        editorFilePath = es.filePath,
                        editorContent = es.content,
                        editorDirty = es.dirty
                    )
                }
            } else if (targetWin.appId == MintAppId.TERMINAL) {
                val ts = nextState.terminalWindowStates[windowId]
                if (ts != null) {
                    nextState = nextState.copy(
                        terminalLines = ts.lines,
                        terminalCwd = ts.cwd,
                        isTerminalSessionActive = ts.isSessionActive,
                        isTerminalBusy = ts.isBusy,
                        terminalExitCode = ts.exitCode
                    )
                }
            }
            nextState
        }
    }

    fun cycleActiveWindow() {
        val state = _uiState.value
        val wsWindows = state.windows
            .filter { it.workspace == state.currentWorkspace }
            .sortedByDescending { it.zIndex }
        if (wsWindows.isEmpty()) return
        val currentIdx = wsWindows.indexOfFirst { it.id == state.activeWindowId }
        val nextWin = if (currentIdx >= 0 && wsWindows.size > 1) {
            wsWindows[(currentIdx + 1) % wsWindows.size]
        } else {
            wsWindows.first()
        }
        focusWindow(nextWin.id)
    }

    fun minimizeActiveWindow() {
        _uiState.value.activeWindowId?.let { minimizeWindow(it) }
    }

    fun toggleMaximizeActiveWindow() {
        _uiState.value.activeWindowId?.let { toggleMaximizeWindow(it) }
    }

    fun minimizeWindow(windowId: String) {
        _uiState.update { state ->
            val result = DesktopWindowManager.minimizeWindow(
                windows = state.windows,
                currentWorkspace = state.currentWorkspace,
                windowId = windowId,
                currentZSeed = nextZIndex
            )
            state.copy(windows = result.windows, activeWindowId = result.activeWindowId)
        }
    }

    fun toggleMaximizeWindow(windowId: String) {
        _uiState.update { state ->
            val result = DesktopWindowManager.toggleMaximizeWindow(
                windows = state.windows,
                windowId = windowId,
                currentZSeed = nextZIndex,
                stageWidthDp = state.stageWidthDp,
                stageHeightDp = state.stageHeightDp
            )
            nextZIndex = result.nextZIndex
            state.copy(
                windows = result.windows,
                activeWindowId = result.activeWindowId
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
            val nextFileStates = state.fileWindowStates - windowId
            val nextEditorStates = state.editorWindowStates - windowId
            val nextCodeStates = state.codeWindowStates - windowId
            val nextTermStates = state.terminalWindowStates - windowId

            if (closingTerminal && remaining.none { it.appId == MintAppId.TERMINAL }) {
                state.copy(
                    windows = remaining,
                    activeWindowId = nextActive,
                    fileWindowStates = nextFileStates,
                    editorWindowStates = nextEditorStates,
                    codeWindowStates = nextCodeStates,
                    terminalWindowStates = nextTermStates,
                    terminalLines = buildWelcomeTerminalLines(physicalHome),
                    terminalCwd = physicalHome.ifEmpty { state.terminalCwd },
                    isTerminalBusy = false,
                    terminalExitCode = 0
                )
            } else {
                state.copy(
                    windows = remaining,
                    activeWindowId = nextActive,
                    fileWindowStates = nextFileStates,
                    editorWindowStates = nextEditorStates,
                    codeWindowStates = nextCodeStates,
                    terminalWindowStates = nextTermStates
                )
            }
        }

        if (closingTerminal) {
            val engine = terminalEngines.remove(windowId)
            terminalWatchersStarted.remove(windowId)
            viewModelScope.launch {
                engine?.closeSession()
                if (_uiState.value.windows.none { it.appId == MintAppId.TERMINAL }) {
                    terminalEngines[DEFAULT_TERMINAL_KEY]?.closeSession()
                }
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
            val maxW = state.stageWidthDp.coerceAtLeast(240f)
            val maxH = state.stageHeightDp.coerceAtLeast(180f)
            state.copy(
                windows = state.windows.map { w ->
                    if (w.id == windowId && w.stateMode == WindowStateMode.NORMAL) {
                        val newX = (w.xDp + deltaXDp).coerceIn(-w.widthDp * 0.4f, (maxW - 88f).coerceAtLeast(0f))
                        val newY = (w.yDp + deltaYDp).coerceIn(0f, (maxH - 48f).coerceAtLeast(0f))
                        w.copy(xDp = newX, yDp = newY)
                    } else w
                }
            )
        }
    }

    fun resizeWindow(windowId: String, deltaWidthDp: Float, deltaHeightDp: Float) {
        resizeWindowDirectional(windowId, 0f, 0f, deltaWidthDp, deltaHeightDp)
    }

    fun resizeWindowDirectional(
        windowId: String,
        deltaLeftDp: Float,
        deltaTopDp: Float,
        deltaRightDp: Float,
        deltaBottomDp: Float
    ) {
        _uiState.update { state ->
            val stageW = state.stageWidthDp.coerceAtLeast(240f)
            val stageH = state.stageHeightDp.coerceAtLeast(180f)
            state.copy(
                windows = state.windows.map { w ->
                    if (w.id == windowId && w.stateMode == WindowStateMode.NORMAL) {
                        val minW = w.minWidthDp.coerceAtMost((stageW - 8f).coerceAtLeast(180f))
                        val minH = w.minHeightDp.coerceAtMost((stageH - 8f).coerceAtLeast(140f))

                        var newX = w.xDp
                        var newY = w.yDp
                        var newW = w.widthDp
                        var newH = w.heightDp

                        if (deltaLeftDp != 0f) {
                            val rightEdge = w.xDp + w.widthDp
                            val candidateX = (w.xDp + deltaLeftDp).coerceIn(0f, (rightEdge - minW).coerceAtLeast(0f))
                            newW = (rightEdge - candidateX).coerceIn(minW, stageW)
                            newX = rightEdge - newW
                        }
                        if (deltaRightDp != 0f) {
                            val maxWFromX = (stageW - newX).coerceAtLeast(minW)
                            newW = (newW + deltaRightDp).coerceIn(minW, maxWFromX)
                        }
                        if (deltaTopDp != 0f) {
                            val bottomEdge = w.yDp + w.heightDp
                            val candidateY = (w.yDp + deltaTopDp).coerceIn(0f, (bottomEdge - minH).coerceAtLeast(0f))
                            newH = (bottomEdge - candidateY).coerceIn(minH, stageH)
                            newY = bottomEdge - newH
                        }
                        if (deltaBottomDp != 0f) {
                            val maxHFromY = (stageH - newY).coerceAtLeast(minH)
                            newH = (newH + deltaBottomDp).coerceIn(minH, maxHFromY)
                        }

                        w.copy(
                            xDp = newX.coerceIn(0f, (stageW - newW).coerceAtLeast(0f)),
                            yDp = newY.coerceIn(0f, (stageH - newH).coerceAtLeast(0f)),
                            widthDp = newW,
                            heightDp = newH
                        )
                    } else w
                }
            )
        }
    }

    // --- Real Terminal Operations ---

    fun runTerminalCommand(command: String, windowId: String? = null) {
        val state = _uiState.value
        val key = resolveTerminalKey(windowId)
        val engine = getOrCreateTerminalEngine(key)
        val termState = state.terminalStateFor(key)
        val username = state.activeProfile.username
        viewModelScope.launch {
            if (!engine.isSessionAlive()) {
                engine.startOrResetSession(
                    username = username,
                    stackConfig = state.stackConfig,
                    initialCwd = termState.cwd
                )
            }
            if (!termState.isBusy && command.isNotBlank() && command.trim() != "clear" && command.trim() != "exit") {
                repository.recordTerminalCommand(username, command.trim())
                _uiState.update { cur ->
                    cur.copy(terminalHistory = (cur.terminalHistory + command.trim()).takeLast(100))
                }
            }
            engine.submitInput(command)
        }
    }

    fun interruptTerminalCommand(windowId: String? = null) {
        val key = resolveTerminalKey(windowId)
        val engine = getOrCreateTerminalEngine(key)
        viewModelScope.launch {
            engine.interruptCurrentCommand()
        }
    }

    suspend fun autocompleteTerminal(input: String, windowId: String? = null): String {
        val key = resolveTerminalKey(windowId)
        return getOrCreateTerminalEngine(key).autocomplete(input)
    }

    // --- File Manager & Desktop Files Operations ---

    /** Opens a file or folder with the app chosen by [FileOpenResolver]; shared by the file manager and the desktop. */
    fun openNode(node: LinuxFileNode, filesWindowId: String? = null) {
        when (FileOpenResolver.resolve(node.name, node.isDirectory)) {
            FileOpenTarget.DIRECTORY ->
                if (filesWindowId != null) navigateFiles(node.virtualPath, windowId = filesWindowId)
                else openApp(MintAppId.FILES, node.virtualPath)
            FileOpenTarget.DEB_PACKAGE -> installDebFromPath(node.virtualPath)
            FileOpenTarget.ZIP_ARCHIVE -> extractZipNode(node.virtualPath)
            FileOpenTarget.IMAGE -> openApp(MintAppId.IMAGE_VIEWER, node.virtualPath)
            FileOpenTarget.TEXT_EDITOR -> openFileInEditor(node.virtualPath)
        }
    }

    fun navigateFiles(virtualPath: String, windowId: String? = null) {
        val targetWid = resolveFileWindowId(windowId)
        val state = _uiState.value
        val basePath = targetWid?.let { state.fileStateFor(it).currentPath } ?: state.fileBrowserPath
        val clean = rootfs.normalizeVirtualPath(basePath, virtualPath, state.activeProfile.username)
        _uiState.update { cur ->
            val nextMap = if (targetWid != null) {
                val prev = cur.fileStateFor(targetWid)
                cur.fileWindowStates + (targetWid to prev.copy(
                    currentPath = clean,
                    searchQuery = "",
                    searchResults = emptyList(),
                    isSearchActive = false
                ))
            } else cur.fileWindowStates
            val mirror = targetWid == null || targetWid == resolveFileWindowId(null)
            cur.copy(
                fileWindowStates = nextMap,
                fileBrowserPath = if (mirror) clean else cur.fileBrowserPath,
                fileSearchQuery = if (mirror) "" else cur.fileSearchQuery,
                fileSearchResults = if (mirror) emptyList() else cur.fileSearchResults
            )
        }
        if (targetWid != null) refreshFilesForWindow(targetWid) else refreshFiles()
    }

    fun navigateFilesUp(windowId: String? = null) {
        val targetWid = resolveFileWindowId(windowId)
        val current = targetWid?.let { _uiState.value.fileStateFor(it).currentPath } ?: _uiState.value.fileBrowserPath
        if (current == "/") return
        val parent = current.substringBeforeLast('/', "").ifEmpty { "/" }
        navigateFiles(parent, windowId = targetWid)
    }

    fun refreshFiles() {
        viewModelScope.launch {
            val state = _uiState.value
            val nodes = rootfs.listDirectory(state.fileBrowserPath, state.showHiddenFiles)
            val updatedMap = state.fileWindowStates.mapValues { (_, fs) ->
                val winNodes = rootfs.listDirectory(fs.currentPath, fs.showHiddenFiles)
                val winSearch = if (fs.searchQuery.isNotBlank()) rootfs.searchNodes(fs.currentPath, fs.searchQuery) else emptyList()
                fs.copy(nodes = winNodes, searchResults = winSearch)
            }
            val desktopNodes = rootfs.listDirectory("/home/${state.activeProfile.username}/Bureau", showHidden = false)
            val homeBytes = rootfs.getDirectorySizeBytes("/home")
            val sysBytes = rootfs.getDirectorySizeBytes("/etc") + rootfs.getDirectorySizeBytes("/var") + rootfs.getDirectorySizeBytes("/usr")
            _uiState.update {
                it.copy(
                    fileNodes = nodes,
                    fileWindowStates = updatedMap,
                    desktopFiles = desktopNodes,
                    homeStorageBytes = homeBytes,
                    systemStorageBytes = sysBytes
                )
            }
        }
    }

    private fun refreshFilesForWindow(windowId: String) {
        viewModelScope.launch {
            val state = _uiState.value
            val fs = state.fileStateFor(windowId)
            val winNodes = rootfs.listDirectory(fs.currentPath, fs.showHiddenFiles)
            val winSearch = if (fs.searchQuery.isNotBlank()) rootfs.searchNodes(fs.currentPath, fs.searchQuery) else emptyList()
            val mirror = windowId == resolveFileWindowId(null)
            _uiState.update { cur ->
                val prev = cur.fileStateFor(windowId)
                cur.copy(
                    fileWindowStates = cur.fileWindowStates + (windowId to prev.copy(nodes = winNodes, searchResults = winSearch)),
                    fileNodes = if (mirror) winNodes else cur.fileNodes,
                    fileSearchResults = if (mirror) winSearch else cur.fileSearchResults
                )
            }
        }
    }

    fun toggleHiddenFiles(windowId: String? = null) {
        val targetWid = resolveFileWindowId(windowId)
        _uiState.update { cur ->
            if (targetWid != null) {
                val prev = cur.fileStateFor(targetWid)
                val nextVal = !prev.showHiddenFiles
                val mirror = targetWid == resolveFileWindowId(null)
                cur.copy(
                    fileWindowStates = cur.fileWindowStates + (targetWid to prev.copy(showHiddenFiles = nextVal)),
                    showHiddenFiles = if (mirror) nextVal else cur.showHiddenFiles
                )
            } else {
                cur.copy(showHiddenFiles = !cur.showHiddenFiles)
            }
        }
        if (targetWid != null) refreshFilesForWindow(targetWid) else refreshFiles()
    }

    fun toggleFileGridView(windowId: String? = null) {
        val targetWid = resolveFileWindowId(windowId)
        _uiState.update { cur ->
            if (targetWid != null) {
                val prev = cur.fileStateFor(targetWid)
                val nextVal = !prev.gridView
                val mirror = targetWid == resolveFileWindowId(null)
                cur.copy(
                    fileWindowStates = cur.fileWindowStates + (targetWid to prev.copy(gridView = nextVal)),
                    fileGridView = if (mirror) nextVal else cur.fileGridView
                )
            } else {
                cur.copy(fileGridView = !cur.fileGridView)
            }
        }
    }

    fun setFileSearchActive(active: Boolean, initialQuery: String? = null, windowId: String? = null) {
        val targetWid = resolveFileWindowId(windowId)
        _uiState.update { cur ->
            if (targetWid != null) {
                val prev = cur.fileStateFor(targetWid)
                val nextQuery = when {
                    !active -> ""
                    initialQuery != null -> initialQuery
                    else -> prev.searchQuery
                }
                val mirror = targetWid == resolveFileWindowId(null)
                cur.copy(
                    fileWindowStates = cur.fileWindowStates + (targetWid to prev.copy(
                        isSearchActive = active,
                        searchQuery = nextQuery,
                        searchResults = if (!active) emptyList() else prev.searchResults
                    )),
                    fileSearchQuery = if (mirror) nextQuery else cur.fileSearchQuery,
                    fileSearchResults = if (mirror && !active) emptyList() else cur.fileSearchResults
                )
            } else {
                cur.copy(
                    fileSearchQuery = if (!active) "" else (initialQuery ?: cur.fileSearchQuery),
                    fileSearchResults = if (!active) emptyList() else cur.fileSearchResults
                )
            }
        }
        if (active && !initialQuery.isNullOrEmpty()) {
            searchFiles(initialQuery, windowId = targetWid)
        }
    }

    fun searchFiles(query: String, windowId: String? = null) {
        val targetWid = resolveFileWindowId(windowId)
        val basePath = targetWid?.let { _uiState.value.fileStateFor(it).currentPath } ?: _uiState.value.fileBrowserPath
        _uiState.update { cur ->
            val mirror = targetWid == null || targetWid == resolveFileWindowId(null)
            val nextMap = if (targetWid != null) {
                val prev = cur.fileStateFor(targetWid)
                cur.fileWindowStates + (targetWid to prev.copy(searchQuery = query, isSearchActive = prev.isSearchActive || query.isNotEmpty()))
            } else cur.fileWindowStates
            cur.copy(
                fileWindowStates = nextMap,
                fileSearchQuery = if (mirror) query else cur.fileSearchQuery
            )
        }
        viewModelScope.launch {
            if (query.isBlank()) {
                _uiState.update { cur ->
                    val mirror = targetWid == null || targetWid == resolveFileWindowId(null)
                    val nextMap = if (targetWid != null) {
                        val prev = cur.fileStateFor(targetWid)
                        cur.fileWindowStates + (targetWid to prev.copy(searchResults = emptyList()))
                    } else cur.fileWindowStates
                    cur.copy(
                        fileWindowStates = nextMap,
                        fileSearchResults = if (mirror) emptyList() else cur.fileSearchResults
                    )
                }
            } else {
                val results = rootfs.searchNodes(basePath, query)
                _uiState.update { cur ->
                    val mirror = targetWid == null || targetWid == resolveFileWindowId(null)
                    val nextMap = if (targetWid != null) {
                        val prev = cur.fileStateFor(targetWid)
                        cur.fileWindowStates + (targetWid to prev.copy(searchResults = results))
                    } else cur.fileWindowStates
                    cur.copy(
                        fileWindowStates = nextMap,
                        fileSearchResults = if (mirror) results else cur.fileSearchResults
                    )
                }
            }
        }
    }

    fun createFolder(name: String, parentDir: String? = null, windowId: String? = null) {
        val clean = name.trim().replace("/", "")
        if (clean.isEmpty()) return
        val targetWid = resolveFileWindowId(windowId)
        val base = parentDir ?: targetWid?.let { _uiState.value.fileStateFor(it).currentPath } ?: _uiState.value.fileBrowserPath
        viewModelScope.launch {
            val path = rootfs.normalizeVirtualPath(base, clean, _uiState.value.activeProfile.username)
            val res = rootfs.createDirectory(path)
            showSnackbar(if (res.isSuccess) "Dossier « $clean » créé" else res.exceptionOrNull()?.message ?: "Erreur")
        }
    }

    fun createDocument(name: String, parentDir: String? = null, windowId: String? = null) {
        val clean = name.trim().replace("/", "")
        if (clean.isEmpty()) return
        val targetWid = resolveFileWindowId(windowId)
        val base = parentDir ?: targetWid?.let { _uiState.value.fileStateFor(it).currentPath } ?: _uiState.value.fileBrowserPath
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

    fun pasteClipboard(windowId: String? = null) {
        val state = _uiState.value
        val src = state.clipboardPath ?: return
        val targetWid = resolveFileWindowId(windowId)
        val destDir = targetWid?.let { state.fileStateFor(it).currentPath } ?: state.fileBrowserPath
        viewModelScope.launch {
            val res = if (state.clipboardIsCut) rootfs.moveNode(src, destDir)
            else rootfs.copyNode(src, destDir)
            if (res.isSuccess && state.clipboardIsCut) {
                _uiState.update { it.copy(clipboardPath = null, clipboardIsCut = false) }
            }
            showSnackbar(if (res.isSuccess) "Élément collé" else res.exceptionOrNull()?.message ?: "Erreur")
        }
    }

    fun moveFileNode(sourceVirtualPath: String, destDirVirtualPath: String, windowId: String? = null) {
        val targetWid = resolveFileWindowId(windowId)
        val basePath = targetWid?.let { _uiState.value.fileStateFor(it).currentPath } ?: _uiState.value.fileBrowserPath
        viewModelScope.launch {
            val cleanDest = rootfs.normalizeVirtualPath(
                basePath,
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
        openApp(MintAppId.TERMINAL, virtualPath)
    }

    // --- Text Editor Operations ---

    fun openFileInEditor(virtualPath: String, launchWindow: Boolean = true, windowId: String? = null) {
        viewModelScope.launch {
            val res = rootfs.readTextFile(virtualPath)
            if (res.isSuccess) {
                val content = res.getOrThrow()
                if (launchWindow) {
                    val state = _uiState.value
                    val alreadyOpen = state.windows.firstOrNull {
                        it.appId == MintAppId.EDITOR && state.editorWindowStates[it.id]?.filePath == virtualPath
                    }
                    if (alreadyOpen != null) {
                        // Never duplicate a file across windows: bring the existing one (with its unsaved edits) forward.
                        if (alreadyOpen.workspace != state.currentWorkspace) switchWorkspace(alreadyOpen.workspace)
                        focusWindow(alreadyOpen.id)
                    } else {
                        // openApp opens a dedicated window and loads the file into it; never overwrite an existing editor window.
                        openApp(MintAppId.EDITOR, virtualPath)
                    }
                    return@launch
                }
                val targetWid = resolveEditorWindowId(windowId)
                _uiState.update { cur ->
                    val nextMap = if (targetWid != null) {
                        cur.editorWindowStates + (targetWid to EditorWindowState(
                            filePath = virtualPath,
                            content = content,
                            dirty = false
                        ))
                    } else cur.editorWindowStates
                    val mirror = targetWid == null || targetWid == resolveEditorWindowId(null)
                    cur.copy(
                        editorWindowStates = nextMap,
                        editorFilePath = if (mirror) virtualPath else cur.editorFilePath,
                        editorContent = if (mirror) content else cur.editorContent,
                        editorDirty = if (mirror) false else cur.editorDirty
                    )
                }
            } else {
                showSnackbar(res.exceptionOrNull()?.message ?: "Impossible d'ouvrir ce fichier")
            }
        }
    }

    /** Atomically updates one code editor window; ignored once the window is closed. */
    fun updateCodeState(windowId: String, transform: (CodeEditorWindowState) -> CodeEditorWindowState) {
        _uiState.update { cur ->
            if (cur.windows.none { it.id == windowId }) return@update cur
            cur.copy(codeWindowStates = cur.codeWindowStates + (windowId to transform(cur.codeStateFor(windowId))))
        }
    }

    fun updateEditorContent(content: String, windowId: String? = null) {
        val targetWid = resolveEditorWindowId(windowId)
        _uiState.update { cur ->
            val nextMap = if (targetWid != null) {
                val prev = cur.editorStateFor(targetWid)
                cur.editorWindowStates + (targetWid to prev.copy(content = content, dirty = true))
            } else cur.editorWindowStates
            val mirror = targetWid == null || targetWid == resolveEditorWindowId(null)
            cur.copy(
                editorWindowStates = nextMap,
                editorContent = if (mirror) content else cur.editorContent,
                editorDirty = if (mirror) true else cur.editorDirty
            )
        }
    }

    fun saveEditorFile(customPath: String? = null, windowId: String? = null) {
        viewModelScope.launch { persistEditorFile(customPath, windowId) }
    }

    private suspend fun persistEditorFile(customPath: String?, windowId: String?): Boolean {
        val state = _uiState.value
        val targetWid = resolveEditorWindowId(windowId)
        val edState = targetWid?.let { state.editorStateFor(it) } ?: EditorWindowState(
            filePath = state.editorFilePath,
            content = state.editorContent,
            dirty = state.editorDirty
        )
        val targetPath = customPath?.takeIf { it.isNotBlank() }?.let {
            rootfs.normalizeVirtualPath("/home/${state.activeProfile.username}/Documents", it, state.activeProfile.username)
        } ?: edState.filePath

        val res = rootfs.writeTextFile(targetPath, edState.content)
        if (res.isSuccess) {
            _uiState.update { cur ->
                val nextMap = if (targetWid != null) {
                    val prev = cur.editorStateFor(targetWid)
                    cur.editorWindowStates + (targetWid to prev.copy(filePath = targetPath, dirty = false))
                } else cur.editorWindowStates
                val mirror = targetWid == null || targetWid == resolveEditorWindowId(null)
                cur.copy(
                    editorWindowStates = nextMap,
                    editorFilePath = if (mirror) targetPath else cur.editorFilePath,
                    editorDirty = if (mirror) false else cur.editorDirty
                )
            }
            showSnackbar("Enregistré : $targetPath")
        } else {
            showSnackbar(res.exceptionOrNull()?.message ?: "Erreur de sauvegarde")
        }
        return res.isSuccess
    }

    // --- Unsaved changes protection ---

    private fun isEditorWindowDirty(windowId: String): Boolean {
        val state = _uiState.value
        val window = state.windows.firstOrNull { it.id == windowId } ?: return false
        return window.appId == MintAppId.EDITOR && state.editorWindowStates[windowId]?.dirty == true
    }

    private fun firstDirtyEditorWindowId(): String? =
        _uiState.value.windows.firstOrNull { isEditorWindowDirty(it.id) }?.id

    /** Closes the window, or asks for confirmation first when it is a text editor with unsaved changes. */
    fun requestCloseWindow(windowId: String) {
        if (isEditorWindowDirty(windowId)) {
            _uiState.update { it.copy(unsavedClosePrompt = UnsavedClosePrompt(windowId)) }
        } else {
            closeWindow(windowId)
        }
    }

    fun requestCloseActiveWindow() {
        _uiState.value.activeWindowId?.let { requestCloseWindow(it) }
    }

    /** Back gesture with no visible window: checks every editor (including minimized ones) before the app exits. */
    fun requestExitApp() {
        runAfterUnsavedCheck(UnsavedFollowUp.ExitApp)
    }

    /** Switching user closes every window, so unsaved editors must be resolved first. */
    fun switchUser(profileId: Int) {
        runAfterUnsavedCheck(UnsavedFollowUp.SwitchUser(profileId))
    }

    private fun runAfterUnsavedCheck(followUp: UnsavedFollowUp) {
        val dirtyId = firstDirtyEditorWindowId()
        if (dirtyId != null) {
            _uiState.update { it.copy(unsavedClosePrompt = UnsavedClosePrompt(dirtyId, followUp)) }
            return
        }
        when (followUp) {
            UnsavedFollowUp.None -> Unit
            UnsavedFollowUp.ExitApp -> _uiState.update { it.copy(exitRequested = true) }
            is UnsavedFollowUp.SwitchUser -> performSwitchUser(followUp.profileId)
        }
    }

    fun hasUnsavedEditorChanges(): Boolean = firstDirtyEditorWindowId() != null

    fun resolveUnsavedClose(decision: UnsavedCloseDecision) {
        val prompt = _uiState.value.unsavedClosePrompt ?: return
        _uiState.update { it.copy(unsavedClosePrompt = null) }
        if (decision == UnsavedCloseDecision.CANCEL) return
        viewModelScope.launch {
            if (decision == UnsavedCloseDecision.SAVE && !persistEditorFile(null, prompt.windowId)) {
                // Keep the window open when saving failed so nothing is lost.
                return@launch
            }
            closeWindow(prompt.windowId)
            // Re-check: other editors may still hold unsaved changes before continuing.
            if (prompt.followUp != UnsavedFollowUp.None) runAfterUnsavedCheck(prompt.followUp)
        }
    }

    fun newEditorDocument(windowId: String? = null) {
        val targetWid = resolveEditorWindowId(windowId)
        val home = "/home/${_uiState.value.activeProfile.username}"
        val freshPath = "$home/Documents/nouveau_document.txt"
        _uiState.update { cur ->
            val nextMap = if (targetWid != null) {
                cur.editorWindowStates + (targetWid to EditorWindowState(filePath = freshPath, content = "", dirty = false))
            } else cur.editorWindowStates
            val mirror = targetWid == null || targetWid == resolveEditorWindowId(null)
            cur.copy(
                editorWindowStates = nextMap,
                editorFilePath = if (mirror) freshPath else cur.editorFilePath,
                editorContent = if (mirror) "" else cur.editorContent,
                editorDirty = if (mirror) false else cur.editorDirty
            )
        }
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
        if (_uiState.value.needsProfileSetup) {
            // No profile exists yet: preview the choices in memory only.
            _uiState.update { it.copy(activeProfile = updated) }
            return
        }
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
        username: String,
        fullName: String,
        darkTheme: Boolean,
        accent: MintAccent,
        wallpaper: WallpaperPreset,
        panelPosition: PanelPosition,
        showSidebarByDefault: Boolean,
        uiScale: Float
    ) {
        val state = _uiState.value
        val current = state.activeProfile
        val cleanName = fullName.trim().ifEmpty { current.fullName }
        val scale = uiScale.coerceIn(0.80f, 1.25f)
        viewModelScope.launch {
            if (state.needsProfileSetup) {
                val created = repository.createInitialProfile(
                    username = username,
                    fullName = cleanName,
                    darkTheme = darkTheme,
                    accentId = accent.id,
                    wallpaperId = wallpaper.id,
                    panelPosition = panelPosition.id,
                    uiScale = scale
                )
                if (created.isFailure) {
                    showSnackbar(created.exceptionOrNull()?.message ?: "Impossible de créer le profil")
                    return@launch
                }
            } else {
                repository.updateProfilePreferences(
                    current.copy(
                        fullName = cleanName,
                        darkTheme = darkTheme,
                        accentId = accent.id,
                        wallpaperId = wallpaper.id,
                        panelPosition = panelPosition.id,
                        showDesktopIcons = true,
                        uiScale = scale
                    )
                )
            }
            repository.updateStackConfig(
                hasCompletedSetup = true,
                showSidebarByDefault = showSidebarByDefault
            )
            _uiState.update { it.copy(isSidebarVisible = showSidebarByDefault) }
            showSnackbar("Bienvenue sur ShellDesk, $cleanName")
        }
    }

    fun skipFirstRunSetup() {
        val state = _uiState.value
        viewModelScope.launch {
            if (state.needsProfileSetup) {
                val p = state.activeProfile
                val created = repository.createInitialProfile(
                    username = ShellIdentity.DEFAULT_USERNAME,
                    fullName = p.fullName,
                    darkTheme = p.darkTheme,
                    accentId = p.accentId,
                    wallpaperId = p.wallpaperId,
                    panelPosition = p.panelPosition,
                    uiScale = p.uiScale
                )
                if (created.isFailure) {
                    showSnackbar(created.exceptionOrNull()?.message ?: "Impossible de créer le profil")
                    return@launch
                }
            }
            repository.updateStackConfig(hasCompletedSetup = true)
        }
    }

    fun renameFullName(profileId: Int, fullName: String) {
        viewModelScope.launch {
            val res = repository.updateFullName(profileId, fullName)
            if (res.isSuccess) showSnackbar("Nom affiché mis à jour")
            else showSnackbar(res.exceptionOrNull()?.message ?: "Impossible de modifier le nom")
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

    private fun performSwitchUser(profileId: Int) {
        viewModelScope.launch {
            val active = repository.switchUserProfile(profileId)
            _uiState.update {
                it.copy(
                    isLocked = false,
                    lockError = null,
                    isMenuOpen = false,
                    isNotificationCenterOpen = false,
                    windows = emptyList(),
                    activeWindowId = null,
                    editorWindowStates = emptyMap(),
                    codeWindowStates = emptyMap()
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

    fun consumeExitRequest() {
        _uiState.update { it.copy(exitRequested = false) }
    }

    fun dismissSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun parseDisplayMode(value: String): DisplayMode {
        return DisplayMode.entries.firstOrNull { it.name == value } ?: DisplayMode.AUTO
    }

    companion object {
        private const val DEFAULT_TERMINAL_KEY = "default"
    }
}
