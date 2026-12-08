package com.example.ui.desktop

import android.app.Activity
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowColumn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.DesktopEnvironment
import com.example.model.LinuxFileNode
import com.example.model.MintAppId
import com.example.model.WallpaperPreset
import com.example.model.WindowStateMode
import com.example.ui.apps.AppWindowContent
import com.example.ui.components.desktopContextClickable
import com.example.ui.theme.ShellTheme
import com.example.ui.viewmodel.DesktopUiState
import com.example.ui.viewmodel.DesktopViewModel
import com.example.ui.viewmodel.UnsavedCloseDecision

@Composable
fun MintDesktopRoot(
    uiState: DesktopUiState,
    viewModel: DesktopViewModel
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val activeDesktopEnv = DesktopEnvironment.entries.firstOrNull {
        it.id == uiState.stackConfig.desktopEnvironmentId
    } ?: DesktopEnvironment.CINNAMON

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissSnackbar()
        }
    }

    BackHandler(
        enabled = uiState.stackConfig.hasCompletedSetup &&
            (uiState.isMenuOpen || uiState.isNotificationCenterOpen || uiState.isVirtualKeyboardVisible ||
                uiState.activeWindowId != null || viewModel.hasUnsavedEditorChanges())
    ) {
        when {
            uiState.isMenuOpen -> viewModel.toggleMenu(false)
            uiState.isNotificationCenterOpen -> viewModel.toggleNotificationCenter(false)
            uiState.isVirtualKeyboardVisible -> viewModel.toggleVirtualKeyboard(false)
            uiState.activeWindowId != null -> viewModel.minimizeWindow(uiState.activeWindowId)
            else -> viewModel.requestExitApp()
        }
    }

    val context = LocalContext.current
    LaunchedEffect(uiState.exitRequested) {
        if (uiState.exitRequested) {
            viewModel.consumeExitRequest()
            generateSequence(context) { (it as? ContextWrapper)?.baseContext }
                .filterIsInstance<Activity>().firstOrNull()?.finish()
        }
    }

    uiState.unsavedClosePrompt?.let { prompt ->
        val fileName = uiState.editorWindowStates[prompt.windowId]?.filePath?.substringAfterLast('/').orEmpty()
        UnsavedChangesDialog(
            fileName = fileName,
            onDecision = { viewModel.resolveUnsavedClose(it) }
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown || uiState.isLocked || !uiState.stackConfig.hasCompletedSetup) {
                    return@onPreviewKeyEvent false
                }
                val ctrl = keyEvent.isCtrlPressed
                val alt = keyEvent.isAltPressed
                val meta = keyEvent.isMetaPressed
                when {
                    alt && keyEvent.key == Key.Tab -> {
                        viewModel.cycleActiveWindow()
                        true
                    }
                    ctrl && keyEvent.key == Key.W -> {
                        viewModel.requestCloseActiveWindow()
                        true
                    }
                    ctrl && keyEvent.key == Key.M -> {
                        viewModel.minimizeActiveWindow()
                        true
                    }
                    ctrl && keyEvent.key == Key.F -> {
                        val activeWin = uiState.windows.firstOrNull { it.id == uiState.activeWindowId }
                        if (activeWin?.appId == MintAppId.FILES) {
                            viewModel.setFileSearchActive(true, windowId = activeWin.id)
                            true
                        } else false
                    }
                    ctrl && keyEvent.key == Key.S -> {
                        val activeWin = uiState.windows.firstOrNull { it.id == uiState.activeWindowId }
                        if (activeWin?.appId == MintAppId.EDITOR) {
                            viewModel.saveEditorFile(windowId = activeWin.id)
                            true
                        } else false
                    }
                    (ctrl || meta) && keyEvent.key == Key.One -> { viewModel.switchWorkspace(1); true }
                    (ctrl || meta) && keyEvent.key == Key.Two -> { viewModel.switchWorkspace(2); true }
                    (ctrl || meta) && keyEvent.key == Key.Three -> { viewModel.switchWorkspace(3); true }
                    (ctrl || meta) && keyEvent.key == Key.Four -> { viewModel.switchWorkspace(4); true }
                    keyEvent.key == Key.Escape -> {
                        when {
                            uiState.isMenuOpen -> { viewModel.toggleMenu(false); true }
                            uiState.isNotificationCenterOpen -> { viewModel.toggleNotificationCenter(false); true }
                            else -> false
                        }
                    }
                    else -> false
                }
            }
    ) {
        val widthDp = maxWidth.value
        val heightDp = maxHeight.value
        LaunchedEffect(widthDp, heightDp) {
            viewModel.updateAvailableViewport(widthDp, heightDp)
        }

        // 1. Wallpaper background
        DesktopWallpaperLayer(
            wallpaperId = uiState.activeProfile.wallpaperId,
            darkTheme = uiState.activeProfile.darkTheme,
            primaryAccent = MaterialTheme.colorScheme.primary
        )

        // 2. Unified Workspace Shell: Fixed Sidebar (with bottom Menu button) + Stage
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                UnifiedWorkspaceSidebar(
                    uiState = uiState,
                    onSwitchWorkspace = { viewModel.switchWorkspace(it) },
                    onSelectWindow = { win -> viewModel.selectOrToggleWindow(win.id) },
                    onCloseWindow = { viewModel.requestCloseWindow(it) },
                    onMoveWindowToWorkspace = { id, ws -> viewModel.moveWindowToWorkspace(id, ws) },
                    onOpenApp = { viewModel.openApp(it) },
                    onOpenNewWindow = { viewModel.openNewWindow(it) },
                    onTogglePinApp = { viewModel.togglePinApp(it) },
                    onToggleMenu = { viewModel.toggleMenu() }
                )

                val stageInset = if (uiState.availableWidthDp < 600f) 5.dp else 7.dp
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(stageInset)
                ) {
                    val stageWidthDp = maxWidth.value
                    val stageHeightDp = maxHeight.value

                    LaunchedEffect(stageWidthDp, stageHeightDp) {
                        viewModel.updateStageViewport(stageWidthDp, stageHeightDp)
                    }

                    ClassicLinuxDesktopIcons(
                        uiState = uiState,
                        onOpenApp = { viewModel.openApp(it) },
                        onOpenDesktopNode = { node ->
                            if (node.isDirectory) viewModel.openApp(MintAppId.FILES, node.virtualPath)
                            else viewModel.openFileInEditor(node.virtualPath)
                        },
                        onRenameDesktopNode = { node, newName ->
                            viewModel.renameFileNode(node.virtualPath, newName)
                        },
                        onCopyDesktopNode = { node ->
                            viewModel.copyToClipboard(node.virtualPath, isCut = false)
                        },
                        onDeleteDesktopNode = { node ->
                            viewModel.deleteFileNode(node.virtualPath)
                        },
                        onCreateDesktopFolder = { name ->
                            viewModel.createFolder(name, "/home/${uiState.activeProfile.username}/Bureau")
                        },
                        onCreateDesktopFile = { name ->
                            viewModel.createDocument(name, "/home/${uiState.activeProfile.username}/Bureau")
                        },
                        onOpenTerminalHere = {
                            viewModel.openTerminalAt("/home/${uiState.activeProfile.username}/Bureau")
                        },
                        onDismissMenus = {
                            viewModel.toggleMenu(false)
                            viewModel.toggleNotificationCenter(false)
                        }
                    )

                    val visibleWindows = uiState.windows
                        .filter { it.workspace == uiState.currentWorkspace && it.stateMode != WindowStateMode.MINIMIZED }

                    // Dedicated window stage container so window zIndex only orders windows relative to each other
                    Box(modifier = Modifier.fillMaxSize()) {
                        visibleWindows.forEach { window ->
                            key(window.id) {
                                FloatingDesktopWindowCard(
                                    window = window,
                                    isActive = window.id == uiState.activeWindowId,
                                    desktopEnvironment = activeDesktopEnv,
                                    stageWidthDp = stageWidthDp,
                                    stageHeightDp = stageHeightDp,
                                    onFocus = { viewModel.focusWindow(window.id) },
                                    onMinimize = { viewModel.minimizeWindow(window.id) },
                                    onToggleMaximize = { viewModel.toggleMaximizeWindow(window.id) },
                                    onClose = { viewModel.requestCloseWindow(window.id) },
                                    onMoveToWorkspace = { ws -> viewModel.moveWindowToWorkspace(window.id, ws) },
                                    onDrag = { dx, dy -> viewModel.moveWindow(window.id, dx, dy) },
                                    onResizeDirectional = { dl, dt, dr, db ->
                                        viewModel.resizeWindowDirectional(window.id, dl, dt, dr, db)
                                    }
                                ) {
                                    AppWindowContent(window = window, uiState = uiState, viewModel = viewModel)
                                }
                            }
                        }
                    }

                    // Minimalist stylish dropdown menu anchored beside the bottom-left Menu button
                    androidx.compose.animation.AnimatedVisibility(
                        visible = uiState.isMenuOpen,
                        enter = fadeIn() + scaleIn(initialScale = 0.96f) + slideInVertically(
                            initialOffsetY = { it / 6 },
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                        ),
                        exit = fadeOut() + scaleOut(targetScale = 0.96f),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 2.dp, bottom = 0.dp, end = 6.dp, top = 6.dp)
                    ) {
                        CinnamonMenuOverlay(
                            uiState = uiState,
                            desktopEnvironment = activeDesktopEnv,
                            onSearchChange = { viewModel.updateMenuSearch(it) },
                            onCategorySelect = { viewModel.updateMenuCategory(it) },
                            onOpenApp = { viewModel.openApp(it) },
                            onTogglePin = { viewModel.togglePinApp(it) },
                            onLock = { viewModel.lockSession() },
                            onCloseMenu = { viewModel.toggleMenu(false) }
                        )
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = uiState.isNotificationCenterOpen,
                        enter = fadeIn() + scaleIn(initialScale = 0.96f) + slideInVertically(initialOffsetY = { it / 6 }),
                        exit = fadeOut() + scaleOut(targetScale = 0.96f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
                    ) {
                        NotificationCenterOverlay(
                            uiState = uiState,
                            onClearAll = { viewModel.clearNotifications() },
                            onClose = { viewModel.toggleNotificationCenter(false) }
                        )
                    }

                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 8.dp, end = 12.dp, start = 12.dp)
                    ) { data ->
                        Snackbar(
                            snackbarData = data,
                            shape = RoundedCornerShape(10.dp),
                            containerColor = ShellTheme.tokens.overlaySurface,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            AnimatedVisibility(visible = uiState.isVirtualKeyboardVisible) {
                OnDemandLinuxKeyboard(
                    onKeyPress = { viewModel.injectVirtualKey(it) },
                    onOpenTerminal = { viewModel.openApp(MintAppId.TERMINAL) },
                    onHide = { viewModel.toggleVirtualKeyboard(false) }
                )
            }
        }

        // 3. First-Run Setup Wizard before entering the desktop on initial launch
        AnimatedVisibility(
            visible = !uiState.stackConfig.hasCompletedSetup,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            FirstRunSetupOverlay(
                uiState = uiState,
                onPreviewTheme = { dark, accent, wp, scale ->
                    viewModel.updateThemePreferences(
                        darkTheme = dark,
                        accent = accent,
                        wallpaper = wp,
                        uiScale = scale
                    )
                },
                onFinishSetup = { name, dark, accent, wp, panelPosition, sidebar, scale ->
                    viewModel.completeFirstRunSetup(
                        fullName = name,
                        darkTheme = dark,
                        accent = accent,
                        wallpaper = wp,
                        panelPosition = panelPosition,
                        showSidebarByDefault = sidebar,
                        uiScale = scale
                    )
                },
                onSkip = { viewModel.skipFirstRunSetup() }
            )
        }

        // 4. Lock Screen Overlay
        AnimatedVisibility(
            visible = uiState.isLocked && uiState.stackConfig.hasCompletedSetup,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            LockScreenOverlay(
                uiState = uiState,
                onUnlock = { viewModel.unlockSession(it) },
                onSwitchUser = { viewModel.switchUser(it) }
            )
        }
    }
}

@Composable
private fun DesktopWallpaperLayer(
    wallpaperId: String,
    darkTheme: Boolean,
    primaryAccent: Color
) {
    val preset = WallpaperPreset.entries.firstOrNull { it.id == wallpaperId } ?: WallpaperPreset.MINT_SILK_DARK
    Box(modifier = Modifier.fillMaxSize()) {
        when (preset) {
            WallpaperPreset.MINT_SILK_DARK -> {
                Image(
                    painter = painterResource(id = R.drawable.img_wallpaper_mint_dark_1796577687853),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            WallpaperPreset.EMERALD_AURORA -> {
                Image(
                    painter = painterResource(id = R.drawable.img_wallpaper_emerald_waves_1796577686858),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            WallpaperPreset.OBSIDIAN_GRID -> {
                val bg = MaterialTheme.colorScheme.background
                val gridColor = primaryAccent.copy(alpha = 0.10f)
                Canvas(modifier = Modifier.fillMaxSize().background(bg)) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(primaryAccent.copy(alpha = 0.18f), Color.Transparent),
                            center = Offset(size.width * 0.75f, size.height * 0.25f),
                            radius = size.maxDimension * 0.7f
                        )
                    )
                    val step = 48.dp.toPx()
                    var x = 0f
                    while (x < size.width) {
                        drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                        x += step
                    }
                    var y = 0f
                    while (y < size.height) {
                        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                        y += step
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (darkTheme) Color.Black.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.10f))
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClassicLinuxDesktopIcons(
    uiState: DesktopUiState,
    onOpenApp: (MintAppId) -> Unit,
    onOpenDesktopNode: (LinuxFileNode) -> Unit,
    onRenameDesktopNode: (LinuxFileNode, String) -> Unit,
    onCopyDesktopNode: (LinuxFileNode) -> Unit,
    onDeleteDesktopNode: (LinuxFileNode) -> Unit,
    onCreateDesktopFolder: (String) -> Unit,
    onCreateDesktopFile: (String) -> Unit,
    onOpenTerminalHere: () -> Unit,
    onDismissMenus: () -> Unit
) {
    var showContextMenu by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showCreateFileDialog by remember { mutableStateOf(false) }
    var renameNode by remember { mutableStateOf<LinuxFileNode?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .desktopContextClickable(
                onClick = onDismissMenus,
                onContextMenu = { showContextMenu = true }
            )
            .padding(14.dp)
            .testTag("desktop_surface_area")
    ) {
        if (uiState.activeProfile.showDesktopIcons && uiState.desktopFiles.isNotEmpty()) {
            FlowColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxHeight()
            ) {
                uiState.desktopFiles.take(16).forEach { node ->
                    var nodeMenuOpen by remember { mutableStateOf(false) }
                    Box {
                        DesktopShortcutIcon(
                            label = node.name,
                            icon = if (node.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                            badgeColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                            iconTint = if (node.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            testTag = "desktop_file_${node.name}",
                            onClick = { onOpenDesktopNode(node) },
                            onContextMenu = { nodeMenuOpen = true }
                        )
                        DropdownMenu(expanded = nodeMenuOpen, onDismissRequest = { nodeMenuOpen = false }) {
                            DropdownMenuItem(text = { Text("Ouvrir") }, onClick = { nodeMenuOpen = false; onOpenDesktopNode(node) })
                            DropdownMenuItem(text = { Text("Renommer") }, onClick = { nodeMenuOpen = false; renameNode = node })
                            DropdownMenuItem(text = { Text("Copier") }, onClick = { nodeMenuOpen = false; onCopyDesktopNode(node) })
                            DropdownMenuItem(
                                text = { Text("Supprimer", color = MaterialTheme.colorScheme.error) },
                                onClick = { nodeMenuOpen = false; onDeleteDesktopNode(node) }
                            )
                        }
                    }
                }
            }
        }

        // Blank desktop context menu (mouse right-click OR touch long-press)
        DropdownMenu(expanded = showContextMenu, onDismissRequest = { showContextMenu = false }) {
            DropdownMenuItem(text = { Text("Nouveau dossier") }, onClick = { showContextMenu = false; showCreateFolderDialog = true })
            DropdownMenuItem(text = { Text("Nouveau document") }, onClick = { showContextMenu = false; showCreateFileDialog = true })
            DropdownMenuItem(text = { Text("Ouvrir un terminal ici") }, onClick = { showContextMenu = false; onOpenTerminalHere() })
            DropdownMenuItem(text = { Text("Personnaliser le bureau") }, onClick = { showContextMenu = false; onOpenApp(MintAppId.SETTINGS) })
        }
    }

    if (showCreateFolderDialog) {
        var name by remember { mutableStateOf("Nouveau_dossier") }
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            title = { Text("Nouveau dossier sur le bureau") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { onCreateDesktopFolder(name); showCreateFolderDialog = false }) { Text("Créer") } },
            dismissButton = { TextButton(onClick = { showCreateFolderDialog = false }) { Text("Annuler") } }
        )
    }

    if (showCreateFileDialog) {
        var name by remember { mutableStateOf("note.txt") }
        AlertDialog(
            onDismissRequest = { showCreateFileDialog = false },
            title = { Text("Nouveau document sur le bureau") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { onCreateDesktopFile(name); showCreateFileDialog = false }) { Text("Créer") } },
            dismissButton = { TextButton(onClick = { showCreateFileDialog = false }) { Text("Annuler") } }
        )
    }

    renameNode?.let { target ->
        var newName by remember(target.virtualPath) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameNode = null },
            title = { Text("Renommer") },
            text = { OutlinedTextField(value = newName, onValueChange = { newName = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { onRenameDesktopNode(target, newName); renameNode = null }) { Text("Valider") } },
            dismissButton = { TextButton(onClick = { renameNode = null }) { Text("Annuler") } }
        )
    }
}

@Composable
private fun DesktopShortcutIcon(
    label: String,
    icon: ImageVector,
    badgeColor: Color,
    iconTint: Color,
    testTag: String,
    onClick: () -> Unit,
    onContextMenu: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(84.dp)
            .clip(RoundedCornerShape(10.dp))
            .desktopContextClickable(onClick = onClick, onContextMenu = onContextMenu)
            .minimumInteractiveComponentSize()
            .padding(vertical = 6.dp, horizontal = 4.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = badgeColor,
            shadowElevation = 4.dp,
            modifier = Modifier.size(46.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = label, tint = iconTint, modifier = Modifier.size(24.dp))
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = Color.White,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(5.dp))
                .padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UnsavedChangesDialog(
    fileName: String,
    onDecision: (UnsavedCloseDecision) -> Unit
) {
    AlertDialog(
        onDismissRequest = { onDecision(UnsavedCloseDecision.CANCEL) },
        title = { Text("Enregistrer les modifications ?") },
        text = { Text("« $fileName » contient des modifications non enregistrées.") },
        confirmButton = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(onClick = { onDecision(UnsavedCloseDecision.CANCEL) }) { Text("Annuler") }
                TextButton(onClick = { onDecision(UnsavedCloseDecision.DISCARD) }) {
                    Text("Ne pas enregistrer", color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = { onDecision(UnsavedCloseDecision.SAVE) }) { Text("Enregistrer") }
            }
        }
    )
}
