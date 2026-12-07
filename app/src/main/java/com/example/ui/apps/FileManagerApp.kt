package com.example.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.ViewList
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.LinuxFileNode
import com.example.model.MintAppId
import com.example.ui.components.desktopContextClickable
import com.example.ui.theme.MintMonoFontFamily
import com.example.ui.viewmodel.DesktopUiState
import com.example.ui.viewmodel.DesktopViewModel

@Composable
fun FileManagerApp(
    uiState: DesktopUiState,
    viewModel: DesktopViewModel
) {
    val home = "/home/${uiState.activeProfile.username}"
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showBgContextMenu by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<LinuxFileNode?>(null) }
    var moveTarget by remember { mutableStateOf<LinuxFileNode?>(null) }
    var propertiesTarget by remember { mutableStateOf<LinuxFileNode?>(null) }

    val displayedNodes = if (uiState.fileSearchQuery.isNotBlank()) {
        uiState.fileSearchResults
    } else {
        uiState.fileNodes
    }

    fun openNodeAction(node: LinuxFileNode) {
        val lower = node.name.lowercase()
        when {
            node.isDirectory -> viewModel.navigateFiles(node.virtualPath)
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

    Column(modifier = Modifier.fillMaxSize()) {
        // Navigation & Action Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { viewModel.navigateFilesUp() },
                enabled = uiState.fileBrowserPath != "/",
                modifier = Modifier.testTag("files_up_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Dossier parent")
            }
            IconButton(onClick = { viewModel.navigateFiles(home) }) {
                Icon(Icons.Rounded.Home, contentDescription = "Dossier personnel")
            }
            Text(
                text = uiState.fileBrowserPath,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MintMonoFontFamily),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp)
            )
            if (uiState.clipboardPath != null) {
                IconButton(onClick = { viewModel.pasteClipboard() }, modifier = Modifier.testTag("files_paste_button")) {
                    Icon(Icons.Rounded.ContentPaste, contentDescription = "Coller", tint = MaterialTheme.colorScheme.primary)
                }
            }
            IconButton(onClick = { showNewFolderDialog = true }, modifier = Modifier.testTag("files_new_folder_button")) {
                Icon(Icons.Rounded.CreateNewFolder, contentDescription = "Nouveau dossier")
            }
            IconButton(onClick = { showNewFileDialog = true }, modifier = Modifier.testTag("files_new_file_button")) {
                Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = "Nouveau fichier")
            }
            IconButton(onClick = { viewModel.toggleHiddenFiles() }) {
                Icon(
                    imageVector = if (uiState.showHiddenFiles) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                    contentDescription = "Fichiers cachés"
                )
            }
            IconButton(onClick = { viewModel.toggleFileGridView() }) {
                Icon(
                    imageVector = if (uiState.fileGridView) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                    contentDescription = "Changer la vue"
                )
            }
            IconButton(onClick = { viewModel.openTerminalAt(uiState.fileBrowserPath) }) {
                Icon(Icons.Rounded.Terminal, contentDescription = "Ouvrir un terminal ici", tint = MaterialTheme.colorScheme.primary)
            }
        }

        // Quick-access Places Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                "Personnel" to home,
                "Projets" to "$home/Projets",
                "Bureau" to "$home/Bureau",
                "Documents" to "$home/Documents",
                "Images" to "$home/Images",
                "Téléchargements" to "$home/Téléchargements",
                "Scripts" to "$home/Scripts",
                "/etc" to "/etc",
                "Racine /" to "/"
            ).forEach { (label, path) ->
                val selected = uiState.fileBrowserPath == path
                Surface(
                    onClick = { viewModel.navigateFiles(path) },
                    shape = RoundedCornerShape(8.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        OutlinedTextField(
            value = uiState.fileSearchQuery,
            onValueChange = { viewModel.searchFiles(it) },
            placeholder = { Text("Rechercher dans ${uiState.fileBrowserPath}...") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp)
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Content stage with background right-click / long-press context menu
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .desktopContextClickable(
                    onClick = {},
                    onContextMenu = { showBgContextMenu = true }
                )
        ) {
            if (displayedNodes.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(48.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (uiState.fileSearchQuery.isNotBlank()) "Aucun fichier trouvé" else "Ce dossier est vide",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Clic droit ou appui long pour créer un élément",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        TextButton(onClick = { showNewFileDialog = true }) { Text("Créer un document") }
                    }
                }
            } else if (uiState.fileGridView) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 114.dp),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                    DropdownMenuItem(text = { Text("Coller ici") }, onClick = { showBgContextMenu = false; viewModel.pasteClipboard() })
                }
                DropdownMenuItem(text = { Text("Ouvrir un terminal ici") }, onClick = { showBgContextMenu = false; viewModel.openTerminalAt(uiState.fileBrowserPath) })
            }
        }
    }

    if (showNewFolderDialog) {
        SingleInputDialog("Nouveau dossier", "Nom du dossier", "Nouveau_dossier", { showNewFolderDialog = false }) {
            viewModel.createFolder(it)
            showNewFolderDialog = false
        }
    }

    if (showNewFileDialog) {
        SingleInputDialog("Nouveau fichier", "Nom du fichier", "note.txt", { showNewFileDialog = false }) {
            viewModel.createDocument(it)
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
                viewModel.moveFileNode(target.virtualPath, destDir)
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
