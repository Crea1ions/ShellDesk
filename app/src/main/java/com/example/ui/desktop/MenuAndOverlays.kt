package com.example.ui.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.KeyboardHide
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.DesktopEnvironment
import com.example.model.MintAppId
import com.example.model.showInLauncher
import com.example.ui.components.badgeColor
import com.example.ui.components.icon
import com.example.ui.theme.MintMonoFontFamily
import com.example.ui.theme.ShellElevation
import com.example.ui.theme.ShellRadius
import com.example.ui.theme.ShellTheme
import com.example.ui.viewmodel.DesktopUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CinnamonMenuOverlay(
    uiState: DesktopUiState,
    desktopEnvironment: DesktopEnvironment,
    onSearchChange: (String) -> Unit,
    onCategorySelect: (String) -> Unit,
    onOpenApp: (MintAppId) -> Unit,
    onTogglePin: (MintAppId) -> Unit,
    onLock: () -> Unit,
    onCloseMenu: () -> Unit
) {
    val pinnedSet = remember(uiState.activeProfile.pinnedAppsCsv) {
        uiState.activeProfile.pinnedAppsCsv.split(',').filter { it.isNotBlank() }.toSet()
    }
    val query = uiState.menuSearchQuery.trim().lowercase()
    val filteredApps = remember(query) {
        MintAppId.entries.filter { app ->
            app.showInLauncher && (query.isEmpty() ||
                app.titleFr.lowercase().contains(query) ||
                app.subtitleFr.lowercase().contains(query) ||
                app.categoryFr.lowercase().contains(query))
        }
    }

    val tokens = ShellTheme.tokens
    Surface(
        shape = RoundedCornerShape(ShellRadius.lg),
        color = tokens.overlaySurface,
        tonalElevation = 10.dp,
        shadowElevation = ShellElevation.overlay,
        border = ShellTheme.hairlineBorder(),
        modifier = Modifier
            .widthIn(min = 270.dp, max = 350.dp)
            .fillMaxWidth(0.90f)
            .heightIn(max = 460.dp)
            .testTag("navigation_dropdown_menu")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Top: Username only (no lock, no close 'X')
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = uiState.activeProfile.fullName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(thickness = 0.75.dp, color = tokens.hairlineBorder)
            Spacer(modifier = Modifier.height(8.dp))

            // Middle: Apps list
            LazyColumn(
                modifier = Modifier.weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(filteredApps, key = { it.name }) { app ->
                    val isPinned = pinnedSet.contains(app.name)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(ShellRadius.sm))
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { onOpenApp(app) }
                            .padding(horizontal = 6.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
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
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.titleFr, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = app.subtitleFr,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { onTogglePin(app) }, modifier = Modifier.size(34.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = if (isPinned) "Retirer du lanceur" else "Ajouter au lanceur",
                                tint = if (isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(8.dp))

            // Bottom: Search bar
            OutlinedTextField(
                value = uiState.menuSearchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Rechercher une application…", style = MaterialTheme.typography.bodySmall) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                shape = RoundedCornerShape(11.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("menu_search_input")
            )
        }
    }
}

@Composable
fun NotificationCenterOverlay(
    uiState: DesktopUiState,
    onClearAll: () -> Unit,
    onClose: () -> Unit
) {
    val fmt = remember { SimpleDateFormat("HH:mm", Locale.FRENCH) }
    val tokens = ShellTheme.tokens
    Surface(
        shape = RoundedCornerShape(ShellRadius.lg),
        color = tokens.overlaySurface,
        tonalElevation = 10.dp,
        shadowElevation = ShellElevation.overlay,
        border = ShellTheme.hairlineBorder(),
        modifier = Modifier
            .widthIn(max = 360.dp)
            .fillMaxWidth(0.92f)
            .heightIn(max = 420.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Notifications", style = MaterialTheme.typography.titleMedium)
                }
                Row {
                    if (uiState.notifications.isNotEmpty()) {
                        IconButton(onClick = onClearAll) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = "Tout effacer")
                        }
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Rounded.Close, contentDescription = "Fermer")
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            Spacer(modifier = Modifier.height(8.dp))
            if (uiState.notifications.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text("Aucune notification récente", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(uiState.notifications, key = { it.id }) { notif ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(notif.title, style = MaterialTheme.typography.titleSmall)
                                    Text(fmt.format(Date(notif.timestampMs)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(notif.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OnDemandLinuxKeyboard(
    onKeyPress: (String) -> Unit,
    onOpenTerminal: () -> Unit,
    onHide: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 12.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Clavier virtuel Linux (Ctrl / Alt / Flèches)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onOpenTerminal) {
                        Text("Ouvrir Terminal")
                    }
                    IconButton(onClick = onHide, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.KeyboardHide, contentDescription = "Masquer le clavier")
                    }
                }
            }
            val rows = listOf(
                listOf("ESC", "TAB", "CTRL", "ALT", "SUPER", "↑", "↓", "←", "→"),
                listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "/", "-"),
                listOf("a", "z", "e", "r", "t", "y", "u", "i", "o", "p", "|", "~")
            )
            rows.forEach { rowKeys ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    rowKeys.forEach { keyLabel ->
                        Surface(
                            onClick = { onKeyPress(keyLabel) },
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.height(34.dp)
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = keyLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MintMonoFontFamily),
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LockScreenOverlay(
    uiState: DesktopUiState,
    onUnlock: (String) -> Unit,
    onSwitchUser: (Int) -> Unit
) {
    var passwordInput by remember { mutableStateOf("") }
    val requiresPassword = uiState.activeProfile.password.isNotEmpty()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.88f))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Laptop, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(uiState.activeProfile.fullName, style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "@${uiState.activeProfile.username} • Session verrouillée",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(16.dp))
                if (requiresPassword) {
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        label = { Text("Mot de passe") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        isError = uiState.lockError != null,
                        modifier = Modifier.fillMaxWidth()
                    )
                    uiState.lockError?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }
                Button(
                    onClick = { onUnlock(passwordInput); passwordInput = "" },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("unlock_button")
                ) {
                    Text("Déverrouiller le bureau")
                }

                if (uiState.profiles.size > 1) {
                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Changer d'utilisateur", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(8.dp))
                    uiState.profiles.filter { it.id != uiState.activeProfile.id }.forEach { profile ->
                        Surface(
                            onClick = { onSwitchUser(profile.id); passwordInput = "" },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(profile.fullName, style = MaterialTheme.typography.titleSmall)
                                    Text("@${profile.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
