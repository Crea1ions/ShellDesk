package com.example.ui.apps

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.DesktopWindow
import com.example.model.LinuxFileNode
import com.example.model.MintAppId
import com.example.ui.components.ShellBadge
import com.example.ui.components.ShellEmptyState
import com.example.ui.components.ShellIconButton
import com.example.ui.components.ShellToolbarAction
import com.example.ui.components.ShellWindowToolbar
import com.example.ui.components.desktopContextClickable
import com.example.ui.theme.LocalShellWindowMetrics
import com.example.ui.theme.MintMonoFontFamily
import com.example.ui.theme.ShellRadius
import com.example.ui.theme.ShellTheme
import com.example.ui.viewmodel.DesktopUiState
import com.example.ui.viewmodel.DesktopViewModel

@Composable
fun FileManagerApp(
    uiState: DesktopUiState,
    viewModel: DesktopViewModel,
    window: DesktopWindow? = null
) {
    val home = "/home/${uiState.activeProfile.username}"
    val windowId = window?.id
    val winState = if (windowId != null) uiState.fileStateFor(windowId) else uiState.fileStateFor("default")
    val metrics = LocalShellWindowMetrics.current
    val tokens = ShellTheme.tokens
    val isWindowFocused = window == null || uiState.activeWindowId == window.id

    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showBgContextMenu by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<LinuxFileNode?>(null) }
    var moveTarget by remember { mutableStateOf<LinuxFileNode?>(null) }
    var propertiesTarget by remember { mutableStateOf<LinuxFileNode?>(null) }

    val stageFocusRequester = remember { FocusRequester() }
    val searchFocusRequester = remember { FocusRequester() }

    val anyDialogOpen = showNewFolderDialog || showNewFileDialog || renameTarget != null || moveTarget != null || propertiesTarget != null

    LaunchedEffect(winState.isSearchActive) {
        if (winState.isSearchActive) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(isWindowFocused, winState.isSearchActive, anyDialogOpen) {
        if (isWindowFocused && !winState.isSearchActive && !anyDialogOpen) {
            runCatching { stageFocusRequester.requestFocus() }
        }
    }

    val displayedNodes = if (winState.isSearchActive && winState.searchQuery.isNotBlank()) {
        winState.searchResults
    } else {
        winState.nodes
    }

    fun openNodeAction(node: LinuxFileNode) {
        val lower = node.name.lowercase()
        when {
            node.isDirectory -> viewModel.navigateFiles(node.virtualPath, windowId = windowId)
            lower.endsWith(".deb") -> viewModel.installDebFromPath(node.virtualPath)
            lower.endsWith(".zip") -> viewModel.extractZipNode(node.virtualPath)
            lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".webp") || lower.endsWith(".bmp") ->
                viewModel.openApp(MintAppId.IMAGE_EDITOR, node.virtualPath)
            lower.endsWith(".py") || lower.endsWith(".sh") || lower.endsWith(".kt") || lower.endsWith(".rs") ||
                lower.endsWith(".js") || lower.endsWith(".ts") || lower.endsWith(".json") || lower.endsWith(".md") ||
                lower.endsWith(".c") || lower.endsWith(".cpp") || lower.endsWith(".h") || lower.endsWith(".toml") ->
                viewModel.openApp(MintAppId.CODE_IDE, node.virtualPath)
            else -> viewModel.openFileInEditor(node.virtualPath)
        }
    }

    val toolbarActions = buildList {
        add(
            ShellToolbarAction(
                icon = Icons.Rounded.Search,
                label = "Rechercher dans ce dossier (ou tapez au clavier)",
                onClick = {
                    viewModel.setFileSearchActive(!winState.isSearchActive, windowId = windowId)
                },
                highlighted = winState.isSearchActive,
                testTag = "files_search_toggle_button",
                showInCompact = true
            )
        )
        if (uiState.clipboardPath != null) {
            add(
                ShellToolbarAction(
                    icon = Icons.Rounded.ContentPaste,
                    label = "Coller ici",
                    onClick = { viewModel.pasteClipboard(windowId = windowId) },
                    tint = MaterialTheme.colorScheme.primary,
                    testTag = "files_paste_button",
                    showInCompact = true
                )
            )
        }
        add(
            ShellToolbarAction(
                icon = Icons.Rounded.CreateNewFolder,
                label = "Nouveau dossier",
                onClick = { showNewFolderDialog = true },
                testTag = "files_new_folder_button",
                showInCompact = false
            )
        )
        add(
            ShellToolbarAction(
                icon = Icons.AutoMirrored.Rounded.NoteAdd,
                label = "Nouveau fichier",
                onClick = { showNewFileDialog = true },
                testTag = "files_new_file_button",
                showInCompact = false
            )
        )
        add(
            ShellToolbarAction(
                icon = if (winState.showHiddenFiles) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                label = if (winState.showHiddenFiles) "Masquer les fichiers cachés" else "Afficher les fichiers cachés",
                onClick = { viewModel.toggleHiddenFiles(windowId = windowId) },
                highlighted = winState.showHiddenFiles,
                showInCompact = false
            )
        )
        add(
            ShellToolbarAction(
                icon = if (winState.gridView) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                label = if (winState.gridView) "Vue liste" else "Vue grille",
                onClick = { viewModel.toggleFileGridView(windowId = windowId) },
                showInCompact = false
            )
        )
        add(
            ShellToolbarAction(
                icon = Icons.Rounded.Terminal,
                label = "Ouvrir un terminal ici",
                onClick = { viewModel.openTerminalAt(winState.currentPath) },
                tint = MaterialTheme.colorScheme.primary,
                showInCompact = false
            )
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { keyEvent ->
                if (!isWindowFocused || anyDialogOpen || keyEvent.type != KeyEventType.KeyDown) {
                    return@onPreviewKeyEvent false
                }
                if (keyEvent.key == Key.Escape && winState.isSearchActive) {
                    viewModel.setFileSearchActive(false, windowId = windowId)
                    return@onPreviewKeyEvent true
                }
                if (!winState.isSearchActive && !keyEvent.isCtrlPressed && !keyEvent.isAltPressed && !keyEvent.isMetaPressed) {
                    val cp = keyEvent.utf16CodePoint
                    if (cp > 0x20 && !Character.isISOControl(cp) && (Character.isLetterOrDigit(cp) || cp == '.'.code || cp == '-'.code || cp == '_'.code)) {
                        val initial = String(Character.toChars(cp))
                        viewModel.setFileSearchActive(true, initialQuery = initial, windowId = windowId)
                        return@onPreviewKeyEvent true
                    }
                }
                false
            }
    ) {
        // Unified Responsive Navigation & Action Toolbar
        ShellWindowToolbar(
            leadingContent = {
                ShellIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Dossier parent",
                    enabled = winState.currentPath != "/",
                    onClick = { viewModel.navigateFilesUp(windowId = windowId) },
                    modifier = Modifier.testTag("files_up_button")
                )
                ShellIconButton(
                    icon = Icons.Rounded.Home,
                    contentDescription = "Dossier personnel",
                    onClick = { viewModel.navigateFiles(home, windowId = windowId) }
                )
            },
            centerContent = {
                Text(
                    text = winState.currentPath,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MintMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            },
            actions = toolbarActions
        )

        // Contextual Window-Scoped Search Bar (hidden by default; triggered by typing or toolbar button)
        AnimatedVisibility(
            visible = winState.isSearchActive,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(modifier = Modifier.fillMaxWidth().background(tokens.toolbarSurface)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = winState.searchQuery,
                        onValueChange = { viewModel.searchFiles(it, windowId = windowId) },
                        placeholder = {
                            Text(
                                "Rechercher dans ${winState.currentPath.substringAfterLast('/').ifEmpty { "/" }}…",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        trailingIcon = {
                            IconButton(
                                onClick = { viewModel.setFileSearchActive(false, windowId = windowId) },
                                modifier = Modifier.testTag("files_search_close_button")
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Fermer la recherche", modifier = Modifier.size(18.dp))
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(ShellRadius.sm),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(searchFocusRequester)
                            .testTag("files_contextual_search_input")
                    )
                    if (winState.searchQuery.isNotBlank()) {
                        ShellBadge(text = "${winState.searchResults.size}")
                    }
                }
                HorizontalDivider(thickness = 0.75.dp, color = tokens.hairlineBorder)
            }
        }

        // Content stage with background right-click / long-press context menu & keyboard focus target
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .focusRequester(stageFocusRequester)
                .focusable()
                .onKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.Backspace && !winState.isSearchActive) {
                        viewModel.navigateFilesUp(windowId = windowId)
                        true
                    } else false
                }
                .desktopContextClickable(
                    onClick = { runCatching { stageFocusRequester.requestFocus() } },
                    onContextMenu = { showBgContextMenu = true }
                )
                .testTag("files_stage_container")
        ) {
            if (displayedNodes.isEmpty()) {
                ShellEmptyState(
                    icon = if (winState.isSearchActive && winState.searchQuery.isNotBlank()) Icons.Rounded.Search else Icons.Rounded.Folder,
                    title = if (winState.isSearchActive && winState.searchQuery.isNotBlank()) "Aucun fichier trouvé" else "Ce dossier est vide",
                    subtitle = if (winState.isSearchActive && winState.searchQuery.isNotBlank()) {
                        "Aucun résultat pour « ${winState.searchQuery} » dans ce dossier"
                    } else {
                        "Clic droit ou appui long pour créer un élément • Tapez pour rechercher"
                    },
                    actionLabel = if (!winState.isSearchActive) "Créer un document" else "Effacer la recherche",
                    onAction = {
                        if (winState.isSearchActive) viewModel.setFileSearchActive(false, windowId = windowId)
                        else showNewFileDialog = true
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else if (winState.gridView) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = if (metrics.isCompact) 96.dp else 114.dp),
                    contentPadding = PaddingValues(if (metrics.isCompact) 8.dp else 12.dp),
                    verticalArrangement = Arrangement.spacedBy(if (metrics.isCompact) 8.dp else 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (metrics.isCompact) 8.dp else 10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(displayedNodes, key = { it.virtualPath }) { node ->
                        FileGridCard(
                            node = node,
                            onOpen = { openNodeAction(node) },
                            onOpenInTextEditor = { viewModel.openFileInEditor(node.virtualPath) },
                            onOpenInCode = { viewModel.openApp(MintAppId.CODE_IDE, node.virtualPath) },
                            onOpenInTerminal = { viewModel.openTerminalAt(node.virtualPath) },
                            onRename = { renameTarget = node },
                            onCopy = { viewModel.copyToClipboard(node.virtualPath, isCut = false) },
                            onCut = { viewModel.copyToClipboard(node.virtualPath, isCut = true) },
                            onMoveTo = { moveTarget = node },
                            onCompressZip = { viewModel.compressNodeToZip(node.virtualPath) },
                            onExtractZip = { viewModel.extractZipNode(node.virtualPath) },
                            onInstallDeb = { viewModel.installDebFromPath(node.virtualPath) },
                            onProperties = { propertiesTarget = node },
                            onDelete = { viewModel.deleteFileNode(node.virtualPath) }
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(vertical = 6.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(displayedNodes, key = { it.virtualPath }) { node ->
                        FileListRow(
                            node = node,
                            onOpen = { openNodeAction(node) },
                            onOpenInTextEditor = { viewModel.openFileInEditor(node.virtualPath) },
                            onOpenInCode = { viewModel.openApp(MintAppId.CODE_IDE, node.virtualPath) },
                            onOpenInTerminal = { viewModel.openTerminalAt(node.virtualPath) },
                            onRename = { renameTarget = node },
                            onCopy = { viewModel.copyToClipboard(node.virtualPath, isCut = false) },
                            onCut = { viewModel.copyToClipboard(node.virtualPath, isCut = true) },
                            onMoveTo = { moveTarget = node },
                            onCompressZip = { viewModel.compressNodeToZip(node.virtualPath) },
                            onExtractZip = { viewModel.extractZipNode(node.virtualPath) },
                            onInstallDeb = { viewModel.installDebFromPath(node.virtualPath) },
                            onProperties = { propertiesTarget = node },
                            onDelete = { viewModel.deleteFileNode(node.virtualPath) }
                        )
                    }
                }
            }

            DropdownMenu(expanded = showBgContextMenu, onDismissRequest = { showBgContextMenu = false }) {
                DropdownMenuItem(text = { Text("Nouveau dossier") }, onClick = { showBgContextMenu = false; showNewFolderDialog = true })
                DropdownMenuItem(text = { Text("Nouveau document") }, onClick = { showBgContextMenu = false; showNewFileDialog = true })
                if (uiState.clipboardPath != null) {
                    DropdownMenuItem(text = { Text("Coller ici") }, onClick = { showBgContextMenu = false; viewModel.pasteClipboard(windowId = windowId) })
                }
                DropdownMenuItem(text = { Text("Ouvrir un terminal ici") }, onClick = { showBgContextMenu = false; viewModel.openTerminalAt(winState.currentPath) })
            }
        }
    }

    if (showNewFolderDialog) {
        SingleInputDialog("Nouveau dossier", "Nom du dossier", "Nouveau_dossier", { showNewFolderDialog = false }) {
            viewModel.createFolder(it, windowId = windowId)
            showNewFolderDialog = false
        }
    }

    if (showNewFileDialog) {
        SingleInputDialog("Nouveau fichier", "Nom du fichier", "note.txt", { showNewFileDialog = false }) {
            viewModel.createDocument(it, windowId = windowId)
            showNewFileDialog = false
        }
    }

    renameTarget?.let { target ->
        SingleInputDialog("Renommer", "Nouveau nom", target.name, { renameTarget = null }) {
            viewModel.renameFileNode(target.virtualPath, it)
            renameTarget = null
        }
    }

    moveTarget?.let { target ->
        MoveNodeDialog(
            node = target,
            homePath = home,
            onDismiss = { moveTarget = null },
            onConfirmMove = { destDir ->
                viewModel.moveFileNode(target.virtualPath, destDir, windowId = windowId)
                moveTarget = null
            }
        )
    }

    propertiesTarget?.let { target ->
        NodePropertiesDialog(node = target, onDismiss = { propertiesTarget = null })
    }
}

@Composable
private fun FileListRow(
    node: LinuxFileNode,
    onOpen: () -> Unit,
    onOpenInTextEditor: () -> Unit,
    onOpenInCode: () -> Unit,
    onOpenInTerminal: () -> Unit,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onMoveTo: () -> Unit,
    onCompressZip: () -> Unit,
    onExtractZip: () -> Unit,
    onInstallDeb: () -> Unit,
    onProperties: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (menuExpanded) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else Color.Transparent)
            .desktopContextClickable(
                onClick = onOpen,
                onContextMenu = { menuExpanded = true }
            )
            .minimumInteractiveComponentSize()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("file_row_${node.name}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = nodeIcon(node),
            contentDescription = null,
            tint = if (node.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(26.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(node.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = if (node.isDirectory) "${node.sizeBytes} éléments • ${node.permissions}" else "${node.sizeBytes} o • ${node.permissions}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "Options de ${node.name}")
            }
            NodeOptionsMenu(
                node = node,
                expanded = menuExpanded,
                onDismiss = { menuExpanded = false },
                onOpen = onOpen,
                onOpenInTextEditor = onOpenInTextEditor,
                onOpenInCode = onOpenInCode,
                onOpenInTerminal = onOpenInTerminal,
                onRename = onRename,
                onCopy = onCopy,
                onCut = onCut,
                onMoveTo = onMoveTo,
                onCompressZip = onCompressZip,
                onExtractZip = onExtractZip,
                onInstallDeb = onInstallDeb,
                onProperties = onProperties,
                onDelete = onDelete
            )
        }
    }
}

@Composable
private fun FileGridCard(
    node: LinuxFileNode,
    onOpen: () -> Unit,
    onOpenInTextEditor: () -> Unit,
    onOpenInCode: () -> Unit,
    onOpenInTerminal: () -> Unit,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onMoveTo: () -> Unit,
    onCompressZip: () -> Unit,
    onExtractZip: () -> Unit,
    onInstallDeb: () -> Unit,
    onProperties: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (menuExpanded) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.68f),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .desktopContextClickable(
                onClick = onOpen,
                onContextMenu = { menuExpanded = true }
            )
            .testTag("file_grid_${node.name}")
    ) {
        Box(modifier = Modifier.padding(10.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = nodeIcon(node),
                    contentDescription = null,
                    tint = if (node.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(38.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    node.name,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
            Box(modifier = Modifier.align(Alignment.TopEnd)) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Options de ${node.name}",
                    modifier = Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { menuExpanded = true }
                )
                NodeOptionsMenu(
                    node = node,
                    expanded = menuExpanded,
                    onDismiss = { menuExpanded = false },
                    onOpen = onOpen,
                    onOpenInTextEditor = onOpenInTextEditor,
                    onOpenInCode = onOpenInCode,
                    onOpenInTerminal = onOpenInTerminal,
                    onRename = onRename,
                    onCopy = onCopy,
                    onCut = onCut,
                    onMoveTo = onMoveTo,
                    onCompressZip = onCompressZip,
                    onExtractZip = onExtractZip,
                    onInstallDeb = onInstallDeb,
                    onProperties = onProperties,
                    onDelete = onDelete
                )
            }
        }
    }
}

private fun nodeIcon(node: LinuxFileNode) = when {
    node.isDirectory -> Icons.Rounded.Folder
    node.name.endsWith(".zip") -> Icons.Rounded.FolderZip
    node.name.endsWith(".sh") || node.name.endsWith(".py") || node.name.endsWith(".md") || node.name.endsWith(".deb") -> Icons.Rounded.Code
    else -> Icons.Rounded.Description
}
