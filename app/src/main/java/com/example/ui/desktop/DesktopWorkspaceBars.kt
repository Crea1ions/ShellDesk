package com.example.ui.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.DesktopWindow
import com.example.model.MintAppId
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
    onTogglePinApp: (MintAppId) -> Unit
) {
    val tokens = ShellTheme.tokens
    val isCompactScreen = uiState.availableWidthDp < 600f
    val sidebarWidth = if (isCompactScreen) 50.dp else 58.dp
    val wsWindows = remember(uiState.windows, uiState.currentWorkspace) {
        uiState.windows.filter { it.workspace == uiState.currentWorkspace }
    }
    val pinnedApps = remember(uiState.activeProfile.pinnedAppsCsv) {
        uiState.activeProfile.pinnedAppsCsv.split(',')
            .mapNotNull { name -> MintAppId.entries.firstOrNull { it.name == name } }
    }
    val pinnedSet = remember(pinnedApps) { pinnedApps.map { it.name }.toSet() }

    var showSidebarContextMenu by remember { mutableStateOf(false) }
    var showShortcutPicker by remember { mutableStateOf(false) }

    Surface(
        color = tokens.sidebarSurface,
        tonalElevation = 4.dp,
        modifier = Modifier
            .width(sidebarWidth)
            .fillMaxHeight()
            .testTag("desktop_navigation_sidebar")
    ) {
        Row(modifier = Modifier.fillMaxHeight()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .desktopContextClickable(
                        onClick = {},
                        onContextMenu = { showSidebarContextMenu = true }
                    )
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 1. TOP: Virtual Workspaces Switcher (1, 2, 3, 4)
                SidebarWorkspaceSwitcher(
                    currentWorkspace = uiState.currentWorkspace,
                    windows = uiState.windows,
                    onSwitchWorkspace = onSwitchWorkspace
                )

                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = tokens.hairlineBorder,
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
                        color = tokens.hairlineBorder,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp)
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
                                onOpen = { onOpenApp(appId) },
                                onOpenNewWindow = { onOpenNewWindow(appId) },
                                onUnpin = { onTogglePinApp(appId) },
                                onAddShortcut = { showShortcutPicker = true }
                            )
                        }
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
            VerticalDivider(thickness = 0.75.dp, color = tokens.hairlineBorder)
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
    onSwitchWorkspace: (Int) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onOpenNewWindow: () -> Unit,
    onTogglePin: () -> Unit,
    onMoveToWorkspace: (Int) -> Unit
) {
    var tabContextOpen by remember { mutableStateOf(false) }
    val bgColor by animateColorAsState(
        targetValue = when {
            isFocused -> MaterialTheme.colorScheme.primaryContainer
            isMinimized -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
        },
        label = "sidebar_tab_bg"
    )
    val tintColor = when {
        isFocused -> MaterialTheme.colorScheme.primary
        isMinimized -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurface
    }

    Box {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = bgColor,
            border = if (isFocused) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)) else null,
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(RoundedCornerShape(10.dp))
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
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(18.dp)) },
                text = { Text(if (isPinned) "Retirer du lanceur" else "Épingler au lanceur") },
                onClick = { tabContextOpen = false; onTogglePin() }
            )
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
    onOpen: () -> Unit,
    onOpenNewWindow: () -> Unit,
    onUnpin: () -> Unit,
    onAddShortcut: () -> Unit
) {
    var shortcutMenuOpen by remember { mutableStateOf(false) }

    Box {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) else Color.Transparent,
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(RoundedCornerShape(10.dp))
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
                items(MintAppId.entries, key = { it.name }) { app ->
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

/**
 * Discreet bottom utility bar:
 * - Main Navigation Menu button anchored on the far left
 * - Virtual keyboard, notifications, system monitor, lock, show desktop on the right
 * (No sidebar hide/expand buttons, no clock/Wi-Fi redundancy, no workspace selector)
 */
@Composable
fun DiscreetBottomBar(
    uiState: DesktopUiState,
    onToggleMenu: () -> Unit,
    onToggleSidebar: () -> Unit = {},
    onToggleKeyboard: () -> Unit,
    onToggleNotifications: () -> Unit,
    onOpenMonitor: () -> Unit,
    onLockSession: () -> Unit,
    onShowDesktop: () -> Unit
) {
    val tokens = ShellTheme.tokens
    val barHeight = if (uiState.activeProfile.panelCompact) 36.dp else 40.dp
    val contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    val unreadNotifs = uiState.notifications.count { it.unread }

    Surface(
        color = tokens.sidebarSurface,
        tonalElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .height(barHeight)
            .testTag("discreet_bottom_bar")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(thickness = 0.75.dp, color = tokens.hairlineBorder)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Far-left: General Navigation Menu Button (icon-only)
                Surface(
                    onClick = onToggleMenu,
                    shape = RoundedCornerShape(8.dp),
                    color = if (uiState.isMenuOpen) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                    },
                    modifier = Modifier
                        .size(width = 34.dp, height = 28.dp)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .testTag("menu_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Apps,
                            contentDescription = "Menu de navigation",
                            tint = if (uiState.isMenuOpen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                // Discreet Sidebar Collapse/Expand button
                DiscreetBarIconButton(
                    icon = Icons.Rounded.ViewSidebar,
                    contentDescription = if (uiState.isSidebarVisible) "Masquer la barre latérale" else "Afficher la barre latérale",
                    highlighted = uiState.isSidebarVisible,
                    testTag = "sidebar_toggle_button",
                    onClick = onToggleSidebar
                )

                Spacer(modifier = Modifier.weight(1f))

                // Virtual Keyboard
                DiscreetBarIconButton(
                    icon = Icons.Rounded.Keyboard,
                    contentDescription = "Clavier virtuel",
                    highlighted = uiState.isVirtualKeyboardVisible,
                    testTag = "virtual_keyboard_toggle",
                    onClick = onToggleKeyboard
                )

                // Notifications
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(onClick = onToggleNotifications)
                        .testTag("notifications_button"),
                    contentAlignment = Alignment.Center
                ) {
                    BadgedBox(
                        badge = {
                            if (unreadNotifs > 0) {
                                Badge(containerColor = MaterialTheme.colorScheme.primary) {
                                    Text(unreadNotifs.toString(), color = MaterialTheme.colorScheme.onPrimary)
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Notifications,
                            contentDescription = "Notifications",
                            tint = if (uiState.isNotificationCenterOpen) MaterialTheme.colorScheme.primary else contentColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // System Monitor
                DiscreetBarIconButton(
                    icon = Icons.Rounded.MonitorHeart,
                    contentDescription = "Moniteur système",
                    highlighted = false,
                    testTag = "bottom_monitor_button",
                    onClick = onOpenMonitor
                )

                // Lock Session
                DiscreetBarIconButton(
                    icon = Icons.Rounded.Lock,
                    contentDescription = "Verrouiller la session",
                    highlighted = false,
                    testTag = "bottom_lock_button",
                    onClick = onLockSession
                )

                Spacer(modifier = Modifier.width(2.dp))

                // Show Desktop sliver
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .fillMaxHeight()
                        .padding(vertical = 6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(MaterialTheme.colorScheme.outline)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(onClick = onShowDesktop)
                        .testTag("show_desktop_button")
                )
            }
        }
    }
}

@Composable
private fun DiscreetBarIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    highlighted: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
    }
}
