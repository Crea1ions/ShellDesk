package com.example.ui.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.DesktopWindow
import com.example.model.MintAppId
import com.example.model.showInLauncher
import com.example.model.WindowStateMode
import com.example.model.supportsMultipleWindows
import com.example.ui.components.badgeColor
import com.example.ui.components.desktopContextClickable
import com.example.ui.components.icon
import com.example.ui.theme.ShellTheme
import com.example.ui.viewmodel.DesktopUiState

/**
 * Fixed vertical sidebar:
 * 1. Top: Workspace switcher (1, 2, 3, 4)
 * 2. Upper-middle (responsive): Open tabs/windows accumulating cleanly
 * 3. Lower section: User-pinned Launcher shortcuts ONLY (managed via right-click / long-press on sidebar)
 * 4. Bottom: Main navigation Menu button
 */
@Composable
fun UnifiedWorkspaceSidebar(
    uiState: DesktopUiState,
    onSwitchWorkspace: (Int) -> Unit,
    onSelectWindow: (DesktopWindow) -> Unit,
    onCloseWindow: (String) -> Unit,
    onMoveWindowToWorkspace: (String, Int) -> Unit,
    onOpenApp: (MintAppId) -> Unit,
    onOpenNewWindow: (MintAppId) -> Unit = onOpenApp,
    onTogglePinApp: (MintAppId) -> Unit,
    onToggleMenu: () -> Unit = {}
) {
    val tokens = ShellTheme.tokens
    val isDark = tokens.isDark
    val isCompactScreen = uiState.availableWidthDp < 600f
    val sidebarWidth = if (isCompactScreen) 50.dp else 56.dp
    val outerPadStart = if (isCompactScreen) 5.dp else 7.dp
    val outerPadVertical = if (isCompactScreen) 5.dp else 7.dp
    val glassShape = RoundedCornerShape(16.dp)

    val wsWindows = remember(uiState.windows, uiState.currentWorkspace) {
        uiState.windows.filter { it.workspace == uiState.currentWorkspace }
    }
    val pinnedApps = remember(uiState.activeProfile.pinnedAppsCsv) {
        uiState.activeProfile.pinnedAppsCsv.split(',')
            .mapNotNull { name -> MintAppId.entries.firstOrNull { it.name == name } }
            .filter { it.showInLauncher }
    }
    val pinnedSet = remember(pinnedApps) { pinnedApps.map { it.name }.toSet() }

    var showSidebarContextMenu by remember { mutableStateOf(false) }
    var showShortcutPicker by remember { mutableStateOf(false) }

    val primaryColor = MaterialTheme.colorScheme.primary
    val baseSurface = MaterialTheme.colorScheme.surfaceContainerLow
    val elevatedSurface = MaterialTheme.colorScheme.surfaceContainerHigh
    val baseGlassGradient = remember(isDark, baseSurface, elevatedSurface) {
        if (isDark) {
            Brush.verticalGradient(
                colors = listOf(
                    elevatedSurface.copy(alpha = 0.88f),
                    baseSurface.copy(alpha = 0.86f),
                    baseSurface.copy(alpha = 0.90f)
                )
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.93f),
                    baseSurface.copy(alpha = 0.90f),
                    Color.White.copy(alpha = 0.92f)
                )
            )
        }
    }
    val specularSheen = remember(isDark) {
        Brush.linearGradient(
            colors = if (isDark) {
                listOf(
                    Color.White.copy(alpha = 0.08f),
                    Color.White.copy(alpha = 0.02f),
                    Color.Transparent,
                    Color.White.copy(alpha = 0.03f)
                )
            } else {
                listOf(
                    Color.White.copy(alpha = 0.35f),
                    Color.White.copy(alpha = 0.08f),
                    Color.Transparent,
                    Color.White.copy(alpha = 0.18f)
                )
            },
            start = Offset.Zero,
            end = Offset(180f, 900f)
        )
    }
    val glassRimBrush = remember(isDark, tokens.hairlineBorder) {
        Brush.linearGradient(
            colors = if (isDark) {
                listOf(
                    Color.White.copy(alpha = 0.18f),
                    tokens.hairlineBorder,
                    tokens.hairlineBorder,
                    Color.White.copy(alpha = 0.12f)
                )
            } else {
                listOf(
                    Color.White.copy(alpha = 0.85f),
                    tokens.hairlineBorder,
                    tokens.hairlineBorder,
                    Color.White.copy(alpha = 0.65f)
                )
            }
        )
    }
    val glassDividerColor = tokens.hairlineBorder

    Box(
        modifier = Modifier
            .padding(start = outerPadStart, top = outerPadVertical, bottom = outerPadVertical)
            .width(sidebarWidth)
            .fillMaxHeight()
            .shadow(
                elevation = 10.dp,
                shape = glassShape,
                ambientColor = Color.Black.copy(alpha = if (isDark) 0.45f else 0.14f),
                spotColor = Color.Black.copy(alpha = if (isDark) 0.45f else 0.14f)
            )
            .clip(glassShape)
            .background(baseGlassGradient)
            .background(specularSheen)
            .drawBehind {
                drawLine(
                    color = Color.White.copy(alpha = if (isDark) 0.14f else 0.72f),
                    start = Offset(14f, 1.2f),
                    end = Offset(size.width - 14f, 1.2f),
                    strokeWidth = 1.2f
                )
            }
            .border(width = 0.85.dp, brush = glassRimBrush, shape = glassShape)
            .testTag("desktop_navigation_sidebar")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .desktopContextClickable(
                    onClick = {},
                    onContextMenu = { showSidebarContextMenu = true }
                )
                .padding(vertical = 8.dp, horizontal = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1. TOP: Virtual Workspaces Switcher (1, 2, 3, 4)
            SidebarWorkspaceSwitcher(
                currentWorkspace = uiState.currentWorkspace,
                windows = uiState.windows,
                isDark = isDark,
                onSwitchWorkspace = onSwitchWorkspace
            )

            HorizontalDivider(
                thickness = 0.75.dp,
                color = glassDividerColor,
                modifier = Modifier.padding(vertical = 8.dp)
            )

            // 2. UPPER-MIDDLE (Responsive): Open Tabs / Windows
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                wsWindows.forEach { win ->
                    key(win.id) {
                        SidebarOpenTabItem(
                            window = win,
                            isFocused = win.id == uiState.activeWindowId && win.stateMode != WindowStateMode.MINIMIZED,
                            isMinimized = win.stateMode == WindowStateMode.MINIMIZED,
                            isPinned = pinnedSet.contains(win.appId.name),
                            isDark = isDark,
                            onSelect = { onSelectWindow(win) },
                            onClose = { onCloseWindow(win.id) },
                            onOpenNewWindow = { onOpenNewWindow(win.appId) },
                            onTogglePin = { onTogglePinApp(win.appId) },
                            onMoveToWorkspace = { ws -> onMoveWindowToWorkspace(win.id, ws) }
                        )
                    }
                }
            }

            // 3. LOWER SECTION: User Launcher Shortcuts ONLY
            if (pinnedApps.isNotEmpty()) {
                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = glassDividerColor,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    pinnedApps.forEach { appId ->
                        val isActive = wsWindows.any {
                            it.appId == appId && it.id == uiState.activeWindowId && it.stateMode != WindowStateMode.MINIMIZED
                        }
                        SidebarShortcutItem(
                            appId = appId,
                            isActive = isActive,
                            isDark = isDark,
                            onOpen = { onOpenApp(appId) },
                            onOpenNewWindow = { onOpenNewWindow(appId) },
                            onUnpin = { onTogglePinApp(appId) },
                            onAddShortcut = { showShortcutPicker = true }
                        )
                    }
                }
            }

            // 4. BOTTOM: Main Navigation Menu Button (Liquid Glass capsule)
            HorizontalDivider(
                thickness = 0.75.dp,
                color = glassDividerColor,
                modifier = Modifier.padding(vertical = 6.dp)
            )
            Surface(
                onClick = onToggleMenu,
                shape = RoundedCornerShape(11.dp),
                color = if (uiState.isMenuOpen) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.92f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.65f else 0.78f)
                },
                border = BorderStroke(
                    width = 0.75.dp,
                    color = if (uiState.isMenuOpen) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        tokens.hairlineBorder
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .testTag("menu_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Apps,
                        contentDescription = "Menu de navigation",
                        tint = if (uiState.isMenuOpen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Sidebar Context Menu (mouse right-click OR touch long-press anywhere on sidebar)
            DropdownMenu(
                expanded = showSidebarContextMenu,
                onDismissRequest = { showSidebarContextMenu = false }
            ) {
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.Rounded.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    text = { Text("Ajouter un raccourci (Lanceur)") },
                    onClick = { showSidebarContextMenu = false; showShortcutPicker = true }
                )
            }
        }
    }

    if (showShortcutPicker) {
        LauncherShortcutPickerDialog(
            pinnedSet = pinnedSet,
            onTogglePin = onTogglePinApp,
            onDismiss = { showShortcutPicker = false }
        )
    }
}

@Composable
private fun SidebarWorkspaceSwitcher(
    currentWorkspace: Int,
    windows: List<DesktopWindow>,
    isDark: Boolean,
    onSwitchWorkspace: (Int) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(11.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.52f else 0.70f),
        border = BorderStroke(0.75.dp, ShellTheme.tokens.hairlineBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(3.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            listOf(1 to 2, 3 to 4).forEach { (leftWs, rightWs) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    listOf(leftWs, rightWs).forEach { ws ->
                        val selected = currentWorkspace == ws
                        val hasApps = windows.any { it.workspace == ws }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(22.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary
                                    else Color.Transparent
                                )
                                .clickable { onSwitchWorkspace(ws) }
                                .testTag("workspace_$ws"),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = ws.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (hasApps && !selected) {
                                    Box(
                                        modifier = Modifier
                                            .size(3.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SidebarOpenTabItem(
    window: DesktopWindow,
    isFocused: Boolean,
    isMinimized: Boolean,
    isPinned: Boolean,
    isDark: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onOpenNewWindow: () -> Unit,
    onTogglePin: () -> Unit,
    onMoveToWorkspace: (Int) -> Unit
) {
    var tabContextOpen by remember { mutableStateOf(false) }
    val bgColor by animateColorAsState(
        targetValue = when {
            isFocused -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f)
            isMinimized -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.28f else 0.40f)
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.62f else 0.74f)
        },
        label = "sidebar_tab_bg"
    )
    val tintColor = when {
        isFocused -> MaterialTheme.colorScheme.primary
        isMinimized -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurface
    }
    val itemBorder = when {
        isFocused -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.58f))
        !isMinimized -> BorderStroke(0.65.dp, ShellTheme.tokens.hairlineBorder)
        else -> null
    }

    Box {
        Surface(
            shape = RoundedCornerShape(11.dp),
            color = bgColor,
            border = itemBorder,
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(RoundedCornerShape(11.dp))
                .pointerHoverIcon(PointerIcon.Hand)
                .desktopContextClickable(
                    onClick = onSelect,
                    onContextMenu = { tabContextOpen = true }
                )
                .testTag("window_tab_${window.appId.name.lowercase()}")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(16.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isFocused -> MaterialTheme.colorScheme.primary
                                isMinimized -> Color.Transparent
                                else -> MaterialTheme.colorScheme.outline
                            }
                        )
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = window.appId.icon(),
                    contentDescription = window.title,
                    tint = tintColor,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        DropdownMenu(expanded = tabContextOpen, onDismissRequest = { tabContextOpen = false }) {
            DropdownMenuItem(
                text = { Text(if (isFocused) "Réduire" else "Afficher") },
                onClick = { tabContextOpen = false; onSelect() }
            )
            if (window.appId.supportsMultipleWindows()) {
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    text = { Text("Nouvelle fenêtre") },
                    onClick = { tabContextOpen = false; onOpenNewWindow() }
                )
            }
            if (window.appId.showInLauncher) {
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    text = { Text(if (isPinned) "Retirer du lanceur" else "Épingler au lanceur") },
                    onClick = { tabContextOpen = false; onTogglePin() }
                )
            }
            (1..4).filter { it != window.workspace }.forEach { ws ->
                DropdownMenuItem(
                    text = { Text("Déplacer vers l'espace $ws") },
                    onClick = { tabContextOpen = false; onMoveToWorkspace(ws) }
                )
            }
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp)) },
                text = { Text("Fermer l'onglet", color = MaterialTheme.colorScheme.error) },
                onClick = { tabContextOpen = false; onClose() }
            )
        }
    }
}

@Composable
private fun SidebarShortcutItem(
    appId: MintAppId,
    isActive: Boolean,
    isDark: Boolean,
    onOpen: () -> Unit,
    onOpenNewWindow: () -> Unit,
    onUnpin: () -> Unit,
    onAddShortcut: () -> Unit
) {
    var shortcutMenuOpen by remember { mutableStateOf(false) }

    Box {
        Surface(
            shape = RoundedCornerShape(11.dp),
            color = if (isActive) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.34f else 0.45f)
            },
            border = if (isActive) {
                BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.48f))
            } else {
                BorderStroke(0.5.dp, ShellTheme.tokens.hairlineBorder.copy(alpha = 0.7f))
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .pointerHoverIcon(PointerIcon.Hand)
                .desktopContextClickable(
                    onClick = onOpen,
                    onContextMenu = { shortcutMenuOpen = true }
                )
                .testTag("sidebar_shortcut_${appId.testTag}")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = appId.icon(),
                    contentDescription = appId.titleFr,
                    tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        DropdownMenu(expanded = shortcutMenuOpen, onDismissRequest = { shortcutMenuOpen = false }) {
            DropdownMenuItem(text = { Text("Ouvrir ${appId.titleFr}") }, onClick = { shortcutMenuOpen = false; onOpen() })
            if (appId.supportsMultipleWindows()) {
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    text = { Text("Nouvelle fenêtre") },
                    onClick = { shortcutMenuOpen = false; onOpenNewWindow() }
                )
            }
            DropdownMenuItem(text = { Text("Retirer du lanceur") }, onClick = { shortcutMenuOpen = false; onUnpin() })
            DropdownMenuItem(text = { Text("Ajouter un autre raccourci…") }, onClick = { shortcutMenuOpen = false; onAddShortcut() })
        }
    }
}

@Composable
private fun LauncherShortcutPickerDialog(
    pinnedSet: Set<String>,
    onTogglePin: (MintAppId) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Raccourcis du Lanceur") },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(MintAppId.entries.filter { it.showInLauncher }, key = { it.name }) { app ->
                    val pinned = pinnedSet.contains(app.name)
                    Surface(
                        onClick = { onTogglePin(app) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (pinned) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(app.badgeColor(MaterialTheme.colorScheme.primary)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = app.icon(),
                                    contentDescription = null,
                                    tint = if (app == MintAppId.FILES) Color(0xFF102006) else Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(app.titleFr, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Text(
                                text = if (pinned) "Épinglé" else "Ajouter",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } }
    )
}

