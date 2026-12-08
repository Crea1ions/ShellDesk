package com.example.ui.apps

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.CodeLanguage
import com.example.domain.DevToolsRunner
import com.example.domain.GitCliRunner
import com.example.domain.RgMatch
import com.example.domain.SyntaxHighlighter
import com.example.domain.SyntaxKind
import com.example.model.DesktopWindow
import com.example.model.LinuxFileNode
import com.example.model.MintAppId
import com.example.ui.components.ShellIconButton
import com.example.ui.components.ShellSegmentedTabs
import com.example.ui.components.ShellToolbarAction
import com.example.ui.components.ShellWindowToolbar
import com.example.ui.theme.LocalShellWindowMetrics
import com.example.ui.theme.MintMonoFontFamily
import com.example.ui.theme.MintStatusSuccess
import com.example.ui.theme.ShellRadius
import com.example.ui.theme.ShellTheme
import com.example.ui.theme.TerminalCyan
import com.example.ui.theme.TerminalWarning
import com.example.ui.viewmodel.CodeEditorWindowState
import com.example.ui.viewmodel.CodeTab
import com.example.ui.viewmodel.DesktopUiState
import com.example.ui.viewmodel.DesktopViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.reflect.KProperty

/** Property delegate over ViewModel-held state, always reading the freshest value (safe inside suspend closures). */
private class ViewModelBacked<T>(private val read: () -> T, private val write: (T) -> Unit) {
    operator fun getValue(thisRef: Any?, property: KProperty<*>): T = read()
    operator fun setValue(thisRef: Any?, property: KProperty<*>, value: T) = write(value)
}

@Composable
fun CodeStudioApp(
    window: DesktopWindow,
    uiState: DesktopUiState,
    viewModel: DesktopViewModel
) {
    val scope = rememberCoroutineScope()
    val rootfs = viewModel.repository.rootfs
    val homeVirtual = "/home/${uiState.activeProfile.username}"
    val defaultWorkspace = "$homeVirtual/Projets/demo"
    val devTools = remember(viewModel.repository) { DevToolsRunner(viewModel.repository) }
    val gitRunner = remember(viewModel.repository) { GitCliRunner(viewModel.repository) }

    val windowId = window.id
    fun codeState() = viewModel.uiState.value.codeStateFor(windowId)
    fun updateCode(transform: (CodeEditorWindowState) -> CodeEditorWindowState) = viewModel.updateCodeState(windowId, transform)

    var workspacePath by ViewModelBacked(
        read = { codeState().workspacePath ?: defaultWorkspace },
        write = { value -> updateCode { it.copy(workspacePath = value) } }
    )
    var explorerPath by remember { mutableStateOf(workspacePath) }
    var explorerNodes by remember { mutableStateOf<List<LinuxFileNode>>(emptyList()) }
    val openTabs = uiState.codeStateFor(windowId).tabs
    var activeTabPath by ViewModelBacked(
        read = { codeState().activePath },
        write = { value -> updateCode { it.copy(activePath = value) } }
    )

    val metrics = LocalShellWindowMetrics.current
    val tokens = ShellTheme.tokens
    var activeSectionTab by remember { mutableIntStateOf(0) } // 0=Editor, 1=Search(rg), 2=Git
    var showExplorerDrawer by remember { mutableStateOf(!metrics.isCompact) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }

    // Search (rg) state
    var rgQuery by remember { mutableStateOf("TODO") }
    var rgIgnoreCase by remember { mutableStateOf(true) }
    var rgMatches by remember { mutableStateOf<List<RgMatch>>(emptyList()) }
    var rgStatus by remember { mutableStateOf("") }

    // Git state
    var gitOutput by remember { mutableStateOf("") }
    var commitMessage by remember { mutableStateOf("Mise à jour projet") }

    suspend fun reloadExplorer(path: String = explorerPath) {
        val nodes = rootfs.listDirectory(path, showHidden = true)
        explorerNodes = nodes
    }

    suspend fun openCodeFile(vPath: String) {
        if (codeState().tabs.any { it.virtualPath == vPath }) {
            activeTabPath = vPath
            activeSectionTab = 0
            return
        }
        val res = rootfs.readTextFile(vPath)
        if (res.isSuccess) {
            val tab = CodeTab(
                virtualPath = vPath,
                title = vPath.substringAfterLast('/'),
                content = res.getOrThrow(),
                dirty = false
            )
            updateCode { it.copy(tabs = it.tabs + tab, activePath = vPath) }
            activeSectionTab = 0
        } else {
            viewModel.showSnackbar(res.exceptionOrNull()?.message ?: "Impossible d'ouvrir $vPath")
        }
    }

    suspend fun refreshGitStatus() {
        val dir = viewModel.repository.resolvePhysicalFile(workspacePath) ?: return
        val statusRes = withContext(Dispatchers.IO) {
            gitRunner.execute(listOf("status", "--short"), dir, uiState.activeProfile.username)
        }
        val logRes = withContext(Dispatchers.IO) {
            gitRunner.execute(listOf("log", "--oneline", "-n", "6"), dir, uiState.activeProfile.username)
        }
        gitOutput = buildString {
            append("=== git status ===\n")
            append((statusRes.stdout + statusRes.stderr).ifBlank { "Arbre propre" })
            append("\n\n=== git log ===\n")
            append((logRes.stdout + logRes.stderr).ifBlank { "(Aucun commit)" })
        }
    }

    LaunchedEffect(window.targetPath, window.openRequestId, uiState.activeProfile.username) {
        // After UI recreation the request was already applied: keep the restored tabs and active file untouched.
        val requested = window.targetPath.takeIf { window.openRequestId != codeState().handledOpenRequest }
        updateCode { it.copy(handledOpenRequest = window.openRequestId) }
        if (requested.isNullOrBlank() && !rootfs.isDirectory(workspacePath)) {
            workspacePath = homeVirtual
            explorerPath = homeVirtual
        }
        if (!requested.isNullOrBlank()) {
            if (rootfs.isDirectory(requested)) {
                workspacePath = requested
                explorerPath = requested
            } else if (rootfs.exists(requested)) {
                val parent = requested.substringBeforeLast('/', defaultWorkspace).ifEmpty { "/" }
                workspacePath = parent
                explorerPath = parent
                openCodeFile(requested)
            }
        }
        reloadExplorer(explorerPath)
        refreshGitStatus()
    }

    val activeTab = openTabs.firstOrNull { it.virtualPath == activeTabPath }

    // Clears the dirty flag only if the tab still holds what was written (typing may continue during the save).
    fun markSaved(path: String, savedContent: String) {
        updateCode { s ->
            s.copy(tabs = s.tabs.map { if (it.virtualPath == path && it.content == savedContent) it.copy(dirty = false) else it })
        }
    }

    fun saveActiveTab() {
        val tab = activeTab ?: return
        scope.launch {
            val res = rootfs.writeTextFile(tab.virtualPath, tab.content)
            if (res.isSuccess) {
                markSaved(tab.virtualPath, tab.content)
                viewModel.showSnackbar("Enregistré : ${tab.title}")
            }
        }
    }

    val ideActions = buildList {
        add(
            ShellToolbarAction(
                icon = Icons.Rounded.Save,
                label = "Enregistrer",
                onClick = { saveActiveTab() },
                enabled = activeTab != null,
                highlighted = activeTab?.dirty == true,
                tint = if (activeTab?.dirty == true) TerminalWarning else null,
                testTag = "ide_save_button",
                showInCompact = true
            )
        )
        if (activeTab != null && (activeTab.title.endsWith(".sh") || activeTab.title.endsWith(".py"))) {
            add(
                ShellToolbarAction(
                    icon = Icons.Rounded.PlayArrow,
                    label = "Exécuter",
                    onClick = {
                        scope.launch {
                            if (activeTab.dirty) {
                                rootfs.writeTextFile(activeTab.virtualPath, activeTab.content)
                                markSaved(activeTab.virtualPath, activeTab.content)
                            }
                            viewModel.openTerminalAt(workspacePath)
                            if (activeTab.title.endsWith(".sh")) {
                                viewModel.runTerminalCommand("sh \"${activeTab.title}\"")
                            } else {
                                viewModel.runTerminalCommand("cat \"${activeTab.title}\"")
                            }
                        }
                    },
                    tint = MintStatusSuccess,
                    showInCompact = true
                )
            )
        }
        add(
            ShellToolbarAction(
                icon = Icons.Rounded.Terminal,
                label = "Ouvrir le terminal ici",
                onClick = { viewModel.openTerminalAt(workspacePath) },
                showInCompact = false
            )
        )
        add(
            ShellToolbarAction(
                icon = Icons.Rounded.AutoAwesome,
                label = "Assistant IA",
                onClick = { viewModel.openApp(MintAppId.OLLAMA_CODEX) },
                tint = MaterialTheme.colorScheme.primary,
                showInCompact = false
            )
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.codeSurface)
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown || !keyEvent.isCtrlPressed) return@onPreviewKeyEvent false
                when (keyEvent.key) {
                    Key.S -> { saveActiveTab(); true }
                    Key.F -> { activeSectionTab = 1; true }
                    else -> false
                }
            }
    ) {
        // Top Workbench Bar
        ShellWindowToolbar(
            leadingContent = {
                ShellIconButton(
                    icon = Icons.Rounded.FolderOpen,
                    contentDescription = "Explorateur",
                    highlighted = showExplorerDrawer,
                    onClick = { showExplorerDrawer = !showExplorerDrawer }
                )
            },
            centerContent = {
                Text(
                    text = workspacePath.removePrefix(homeVirtual).ifEmpty { "~" }.let { "~$it" },
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MintMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            },
            actions = ideActions
        )

        ShellSegmentedTabs(
            tabs = listOf(
                "Éditeur" to Icons.Rounded.Code,
                "Recherche (rg)" to Icons.Rounded.Search,
                "Git (JGit)" to Icons.Rounded.Terminal
            ),
            selectedIndex = activeSectionTab,
            onSelect = { idx ->
                activeSectionTab = idx
                if (idx == 2) scope.launch { refreshGitStatus() }
            }
        )

        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val wideMode = maxWidth >= 520.dp

            @Composable
            fun ExplorerPanel(modifier: Modifier = Modifier) {
                Surface(
                    color = tokens.codeGutterSurface,
                    border = BorderStroke(0.75.dp, tokens.hairlineBorder),
                    modifier = modifier.fillMaxHeight()
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("EXPLORATEUR", style = MaterialTheme.typography.labelSmall, color = tokens.codeMutedText)
                            Row {
                                IconButton(onClick = { showNewFileDialog = true }, modifier = Modifier.size(26.dp)) {
                                    Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = "Nouveau fichier", tint = tokens.codeText, modifier = Modifier.size(15.dp))
                                }
                                IconButton(onClick = { showNewFolderDialog = true }, modifier = Modifier.size(26.dp)) {
                                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = "Nouveau dossier", tint = tokens.codeText, modifier = Modifier.size(15.dp))
                                }
                                IconButton(onClick = { scope.launch { reloadExplorer() } }, modifier = Modifier.size(26.dp)) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Actualiser", tint = tokens.codeText, modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.75.dp, color = tokens.hairlineBorder)
                        if (explorerPath != "/") {
                            Text(
                                text = ".. (parent)",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily),
                                color = TerminalCyan,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val parent = explorerPath.substringBeforeLast('/', "").ifEmpty { "/" }
                                        explorerPath = parent
                                        scope.launch { reloadExplorer(parent) }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                        LazyColumn(modifier = Modifier.weight(1f)) {
                            items(explorerNodes, key = { it.virtualPath }) { node ->
                                val selected = node.virtualPath == activeTabPath
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                            else androidx.compose.ui.graphics.Color.Transparent
                                        )
                                        .clickable {
                                            if (node.isDirectory) {
                                                explorerPath = node.virtualPath
                                                workspacePath = node.virtualPath
                                                scope.launch {
                                                    reloadExplorer(node.virtualPath)
                                                    refreshGitStatus()
                                                }
                                            } else {
                                                scope.launch {
                                                    openCodeFile(node.virtualPath)
                                                    if (!wideMode) showExplorerDrawer = false
                                                }
                                            }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (node.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Code,
                                        contentDescription = null,
                                        tint = if (node.isDirectory) TerminalWarning else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = node.name,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MintMonoFontFamily),
                                        color = tokens.codeText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Box(modifier = Modifier.fillMaxSize()) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (showExplorerDrawer && wideMode && activeSectionTab == 0) {
                        ExplorerPanel(modifier = Modifier.width(200.dp))
                    }

                    // Main Content Area
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        when (activeSectionTab) {
                            0 -> IdeEditorPane(
                                openTabs = openTabs,
                                activeTab = activeTab,
                                onSelectTab = { activeTabPath = it },
                                onCloseTab = { path ->
                                    updateCode { s ->
                                        val remaining = s.tabs.filterNot { it.virtualPath == path }
                                        s.copy(
                                            tabs = remaining,
                                            activePath = if (s.activePath == path) remaining.lastOrNull()?.virtualPath else s.activePath
                                        )
                                    }
                                },
                                onEditContent = { updated ->
                                    updateCode { s ->
                                        s.copy(tabs = s.tabs.map { if (it.virtualPath == s.activePath) it.copy(content = updated, dirty = true) else it })
                                    }
                                },
                                onNewFile = { showNewFileDialog = true },
                                onBrowseFiles = { showExplorerDrawer = true }
                            )

                            1 -> IdeRipgrepPane(
                                query = rgQuery,
                                ignoreCase = rgIgnoreCase,
                                matches = rgMatches,
                                status = rgStatus,
                                onQueryChange = { rgQuery = it },
                                onToggleIgnoreCase = { rgIgnoreCase = !rgIgnoreCase },
                                onRunSearch = {
                                    scope.launch {
                                        val dir = viewModel.repository.resolvePhysicalFile(workspacePath)
                                        if (dir == null || !dir.exists()) {
                                            rgStatus = "Dossier introuvable"
                                            return@launch
                                        }
                                        val regex = runCatching {
                                            val opts = if (rgIgnoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
                                            Regex(rgQuery, opts)
                                        }.getOrElse {
                                            Regex(Regex.escape(rgQuery), RegexOption.IGNORE_CASE)
                                        }
                                        val hits = withContext(Dispatchers.IO) {
                                            devTools.searchDirectory(dir, dir, regex, maxMatchesTotal = 150)
                                        }
                                        rgMatches = hits
                                        rgStatus = "${hits.size} correspondance(s) dans ${workspacePath.substringAfterLast('/')}"
                                    }
                                },
                                onOpenMatch = { match ->
                                    val vPath = "${workspacePath.trimEnd('/')}/${match.relativePath}"
                                    scope.launch { openCodeFile(vPath) }
                                }
                            )

                            2 -> IdeGitPane(
                                workspacePath = workspacePath,
                                commitMessage = commitMessage,
                                gitOutput = gitOutput,
                                onCommitMessageChange = { commitMessage = it },
                                onGitInit = {
                                    scope.launch {
                                        val dir = viewModel.repository.resolvePhysicalFile(workspacePath) ?: return@launch
                                        withContext(Dispatchers.IO) { gitRunner.execute(listOf("init"), dir, uiState.activeProfile.username) }
                                        refreshGitStatus()
                                    }
                                },
                                onGitAddAll = {
                                    scope.launch {
                                        val dir = viewModel.repository.resolvePhysicalFile(workspacePath) ?: return@launch
                                        withContext(Dispatchers.IO) { gitRunner.execute(listOf("add", "."), dir, uiState.activeProfile.username) }
                                        refreshGitStatus()
                                    }
                                },
                                onGitCommit = {
                                    scope.launch {
                                        val dir = viewModel.repository.resolvePhysicalFile(workspacePath) ?: return@launch
                                        val res = withContext(Dispatchers.IO) {
                                            gitRunner.execute(listOf("commit", "-m", commitMessage.ifBlank { "Commit" }), dir, uiState.activeProfile.username)
                                        }
                                        viewModel.showSnackbar((res.stdout + res.stderr).lineSequence().firstOrNull().orEmpty())
                                        refreshGitStatus()
                                    }
                                },
                                onRefresh = { scope.launch { refreshGitStatus() } }
                            )
                        }
                    }
                }

                // Overlay slide-in explorer on narrow windows so it never crushes the editor
                androidx.compose.animation.AnimatedVisibility(
                    visible = showExplorerDrawer && !wideMode && activeSectionTab == 0,
                    enter = fadeIn() + slideInHorizontally(initialOffsetX = { -it }),
                    exit = fadeOut() + slideOutHorizontally(targetOffsetX = { -it }),
                    modifier = Modifier.align(Alignment.CenterStart)
                ) {
                    ExplorerPanel(modifier = Modifier.width(210.dp))
                }
            }
        }
    }

    if (showNewFileDialog) {
        var name by remember { mutableStateOf("script.py") }
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            title = { Text("Nouveau fichier dans ${explorerPath.substringAfterLast('/')}") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Nom du fichier") }) },
            confirmButton = {
                TextButton(onClick = {
                    val clean = name.trim().replace("/", "")
                    if (clean.isNotEmpty()) {
                        val path = "${explorerPath.trimEnd('/')}/$clean"
                        scope.launch {
                            rootfs.createEmptyFile(path)
                            reloadExplorer()
                            openCodeFile(path)
                        }
                    }
                    showNewFileDialog = false
                }) { Text("Créer") }
            },
            dismissButton = { TextButton(onClick = { showNewFileDialog = false }) { Text("Annuler") } }
        )
    }

    if (showNewFolderDialog) {
        var name by remember { mutableStateOf("src") }
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("Nouveau dossier") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Nom du dossier") }) },
            confirmButton = {
                TextButton(onClick = {
                    val clean = name.trim().replace("/", "")
                    if (clean.isNotEmpty()) {
                        val path = "${explorerPath.trimEnd('/')}/$clean"
                        scope.launch {
                            rootfs.createDirectory(path)
                            reloadExplorer()
                        }
                    }
                    showNewFolderDialog = false
                }) { Text("Créer") }
            },
            dismissButton = { TextButton(onClick = { showNewFolderDialog = false }) { Text("Annuler") } }
        )
    }
}

@Composable
private fun IdeEditorPane(
    openTabs: List<CodeTab>,
    activeTab: CodeTab?,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onEditContent: (String) -> Unit,
    onNewFile: () -> Unit,
    onBrowseFiles: () -> Unit
) {
    val tokens = ShellTheme.tokens
    Column(modifier = Modifier.fillMaxSize()) {
        if (openTabs.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(tokens.codeChromeSurface)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                openTabs.forEach { tab ->
                    val isSelected = tab.virtualPath == activeTab?.virtualPath
                    Surface(
                        onClick = { onSelectTab(tab.virtualPath) },
                        color = if (isSelected) tokens.codeSurface else tokens.codeChromeSurface,
                        border = if (isSelected) BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)) else null
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (tab.dirty) "● ${tab.title}" else tab.title,
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MintMonoFontFamily),
                                color = if (isSelected) tokens.codeText else tokens.codeMutedText
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Fermer ${tab.title}",
                                tint = tokens.codeMutedText,
                                modifier = Modifier.size(14.dp).clickable { onCloseTab(tab.virtualPath) }
                            )
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 0.75.dp, color = tokens.hairlineBorder)
        }

        if (activeTab == null) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp).testTag("ide_empty_state"),
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Rounded.Code, contentDescription = null, tint = tokens.codeMutedText, modifier = Modifier.size(40.dp))
                Text("Aucun fichier ouvert", style = MaterialTheme.typography.titleMedium, color = tokens.codeText)
                Text(
                    "Ouvrez un fichier depuis l'explorateur ou le gestionnaire de fichiers, ou créez-en un nouveau.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.codeMutedText,
                    textAlign = TextAlign.Center
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onBrowseFiles, modifier = Modifier.testTag("ide_empty_browse")) { Text("Parcourir les fichiers") }
                    TextButton(onClick = onNewFile, modifier = Modifier.testTag("ide_empty_new_file")) { Text("Nouveau fichier") }
                }
            }
        } else {
            val lines = remember(activeTab.content) { activeTab.content.lines() }
            val scrollState = rememberScrollState()
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
            ) {
                Column(
                    modifier = Modifier
                        .background(tokens.codeGutterSurface)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    // One Text for the whole gutter keeps typing cheap on large files.
                    val gutterText = remember(lines.size) { (1..lines.size).joinToString("\n") }
                    Text(
                        text = gutterText,
                        textAlign = TextAlign.End,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = MintMonoFontFamily,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        ),
                        color = tokens.codeMutedText
                    )
                }
                val language = remember(activeTab.title) { CodeLanguage.forFileName(activeTab.title) }
                val colors = remember(tokens.isDark) { syntaxColors(tokens.isDark) }
                val highlighting = remember(language, colors) { SyntaxVisualTransformation(language, colors) }
                BasicTextField(
                    value = activeTab.content,
                    onValueChange = onEditContent,
                    visualTransformation = highlighting,
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = MintMonoFontFamily,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = tokens.codeText
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState())
                        .padding(8.dp)
                        .testTag("ide_code_editor")
                )
            }
            HorizontalDivider(thickness = 0.75.dp, color = tokens.hairlineBorder)
            Surface(color = tokens.toolbarSurface, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        activeTab.virtualPath,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text("${lines.size} lignes • UTF-8", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

private fun syntaxColors(isDark: Boolean): Map<SyntaxKind, Color> = if (isDark) {
    mapOf(
        SyntaxKind.KEYWORD to Color(0xFF569CD6),
        SyntaxKind.STRING to Color(0xFFCE9178),
        SyntaxKind.COMMENT to Color(0xFF6A9955),
        SyntaxKind.NUMBER to Color(0xFFB5CEA8)
    )
} else {
    mapOf(
        SyntaxKind.KEYWORD to Color(0xFF0000FF),
        SyntaxKind.STRING to Color(0xFFA31515),
        SyntaxKind.COMMENT to Color(0xFF008000),
        SyntaxKind.NUMBER to Color(0xFF098658)
    )
}

/** Colors tokens without changing the text, so cursor and selection offsets map one-to-one. */
private class SyntaxVisualTransformation(
    private val language: CodeLanguage?,
    private val colors: Map<SyntaxKind, Color>
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val spans = SyntaxHighlighter.highlight(text.text, language)
        if (spans.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val styled = buildAnnotatedString {
            append(text.text)
            spans.forEach { span ->
                colors[span.kind]?.let { addStyle(SpanStyle(color = it), span.start, span.end) }
            }
        }
        return TransformedText(styled, OffsetMapping.Identity)
    }
}

@Composable
private fun IdeRipgrepPane(
    query: String,
    ignoreCase: Boolean,
    matches: List<RgMatch>,
    status: String,
    onQueryChange: (String) -> Unit,
    onToggleIgnoreCase: () -> Unit,
    onRunSearch: () -> Unit,
    onOpenMatch: (RgMatch) -> Unit
) {
    val tokens = ShellTheme.tokens
    val metrics = LocalShellWindowMetrics.current
    Column(modifier = Modifier.fillMaxSize().padding(10.dp)) {
        if (metrics.isCompact) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    label = { Text("Motif regex / texte (rg)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onToggleIgnoreCase) {
                        Text(if (ignoreCase) "-i ON" else "-i OFF")
                    }
                    Button(onClick = onRunSearch, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Chercher")
                    }
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    label = { Text("Motif regex / texte (rg)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = onToggleIgnoreCase) {
                    Text(if (ignoreCase) "-i ON" else "-i OFF")
                }
                Button(onClick = onRunSearch) {
                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Chercher")
                }
            }
        }
        if (status.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(status, style = MaterialTheme.typography.labelSmall, color = TerminalCyan)
        }
        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(thickness = 0.75.dp, color = tokens.hairlineBorder)
        Spacer(modifier = Modifier.height(6.dp))
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(matches) { m ->
                Surface(
                    onClick = { onOpenMatch(m) },
                    color = tokens.cardSurface,
                    border = ShellTheme.hairlineBorder(),
                    shape = RoundedCornerShape(ShellRadius.sm),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Text(
                            text = "${m.relativePath}:${m.lineNumber}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily, fontWeight = FontWeight.Bold),
                            color = TerminalWarning
                        )
                        Text(
                            text = m.lineText.trim(),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = MintMonoFontFamily),
                            color = tokens.codeText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IdeGitPane(
    workspacePath: String,
    commitMessage: String,
    gitOutput: String,
    onCommitMessageChange: (String) -> Unit,
    onGitInit: () -> Unit,
    onGitAddAll: () -> Unit,
    onGitCommit: () -> Unit,
    onRefresh: () -> Unit
) {
    val tokens = ShellTheme.tokens
    val metrics = LocalShellWindowMetrics.current
    Column(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Dépôt Git (JGit) : $workspacePath",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onGitInit) { Text("git init") }
            OutlinedButton(onClick = onGitAddAll) { Text("git add .") }
            OutlinedButton(onClick = onRefresh) { Text("Actualiser") }
        }
        if (metrics.isCompact) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = commitMessage,
                    onValueChange = onCommitMessageChange,
                    label = { Text("Message de commit") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(onClick = onGitCommit, modifier = Modifier.fillMaxWidth()) { Text("Commit") }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = commitMessage,
                    onValueChange = onCommitMessageChange,
                    label = { Text("Message de commit") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = onGitCommit) { Text("Commit") }
            }
        }
        Surface(
            color = tokens.codeGutterSurface,
            border = ShellTheme.hairlineBorder(),
            shape = RoundedCornerShape(ShellRadius.sm),
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            Text(
                text = gitOutput.ifBlank { "Aucun état Git lu." },
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MintMonoFontFamily),
                color = tokens.codeText,
                modifier = Modifier.padding(10.dp).verticalScroll(rememberScrollState())
            )
        }
    }
}
