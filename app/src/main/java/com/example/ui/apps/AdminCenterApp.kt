package com.example.ui.apps

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.DesktopEnvironment
import com.example.model.MintAppId
import com.example.ui.theme.MintMonoFontFamily
import com.example.ui.theme.MintStatusSuccess
import com.example.ui.viewmodel.DesktopUiState
import com.example.ui.viewmodel.DesktopViewModel
import java.util.Locale

@Composable
fun AdminCenterApp(
    uiState: DesktopUiState,
    viewModel: DesktopViewModel
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf(
        "Stockage" to Icons.Rounded.Storage,
        "Système" to Icons.Rounded.Info,
        "Périphériques" to Icons.Rounded.Usb,
        "Réseau" to Icons.Rounded.Lan,
        "Services" to Icons.Rounded.Dns
    )

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabs.forEachIndexed { idx, (label, icon) ->
                FilterChip(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(label) },
                    modifier = Modifier.testTag("admin_tab_$idx")
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

        when (selectedTab) {
            0 -> StorageAdminTab(uiState = uiState, onOpenFiles = { viewModel.openApp(MintAppId.FILES, "/") })
            1 -> SystemInfoAdminTab(uiState = uiState)
            2 -> PeripheralsAdminTab(uiState = uiState)
            3 -> NetworkAdminTab(uiState = uiState, onOpenTerminalIp = {
                viewModel.openApp(MintAppId.TERMINAL)
                viewModel.runTerminalCommand("ip addr")
            })
            4 -> ServicesAdminTab(uiState = uiState, onToggleService = { viewModel.toggleService(it) })
        }
    }
}

@Composable
private fun StorageAdminTab(
    uiState: DesktopUiState,
    onOpenFiles: () -> Unit
) {
    val tel = uiState.telemetry
    val progress = (tel.usedStorageGb / tel.totalStorageGb).coerceIn(0f, 1f)
    val homeKb = (uiState.homeStorageBytes / 1024f).coerceAtLeast(1f)
    val sysKb = (uiState.systemStorageBytes / 1024f).coerceAtLeast(1f)

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            AdminCard(title = "Volume principal (/ — Debian ARM64)") {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(10.dp))
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = String.format(Locale.US, "Utilisé : %.1f Go / %.1f Go (Libre : %.1f Go)", tel.usedStorageGb, tel.totalStorageGb, (tel.totalStorageGb - tel.usedStorageGb).coerceAtLeast(0f)),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = String.format(Locale.US, "• Dossiers utilisateurs (/home) : %.1f Ko", homeKb),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MintMonoFontFamily)
                )
                Text(
                    text = String.format(Locale.US, "• Configuration système (/etc, /var) : %.1f Ko", sysKb),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MintMonoFontFamily)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(onClick = onOpenFiles) {
                    Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Explorer les volumes dans Fichiers")
                }
            }
        }
    }
}

@Composable
private fun SystemInfoAdminTab(uiState: DesktopUiState) {
    val tel = uiState.telemetry
    val de = DesktopEnvironment.entries.firstOrNull { it.id == uiState.stackConfig.desktopEnvironmentId } ?: DesktopEnvironment.CINNAMON
    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            AdminCard(title = "Environnement ShellDesk & Noyau") {
                InfoRow("Application", "ShellDesk v2.0 (Android Compose)")
                InfoRow("Architecture", "ARM64 (${tel.kernelArch})")
                InfoRow("Shell local", "/system/bin/sh + Outils JVM/NDK")
                InfoRow("Disposition", de.label)
                InfoRow("Bureau Linux réel", "Via client SSH / VNC / code-server")
                InfoRow("Politique Android", "Conforme Google Play (SELinux W^X)")
            }
        }
        item {
            AdminCard(title = "Matériel accessible") {
                InfoRow("Appareil hôte", tel.deviceModel)
                InfoRow("Processeur", "${tel.cpuCores} cœurs ARM64")
                InfoRow("Mémoire vive", "${tel.totalRamMb} Mo")
                InfoRow("Écrans connectés", "${uiState.connectedDisplays.size}")
            }
        }
    }
}

@Composable
private fun PeripheralsAdminTab(uiState: DesktopUiState) {
    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Text("Périphériques d'entrée détectés (Clavier, Souris, USB, Tactile)", style = MaterialTheme.typography.titleSmall)
        }
        if (uiState.peripherals.isEmpty()) {
            item {
                Text("Aucun périphérique HID supplémentaire détecté.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            items(uiState.peripherals, key = { "${it.id}_${it.name}" }) { dev ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Keyboard, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(dev.name, style = MaterialTheme.typography.titleSmall)
                            Text(dev.typeFr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = if (dev.isExternal) "Externe USB/BT" else "Intégré",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NetworkAdminTab(
    uiState: DesktopUiState,
    onOpenTerminalIp: () -> Unit
) {
    val net = uiState.networkStatus
    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            AdminCard(title = "État de la connexion") {
                InfoRow("Statut", if (net.connected) "Connecté" else "Hors ligne")
                InfoRow("Type de liaison", net.transportFr)
                InfoRow("Interface Linux", net.interfaceName)
                InfoRow("Adresse IPv4", net.ipAddress)
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(onClick = onOpenTerminalIp) {
                    Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Inspecter avec `ip addr` dans le Terminal")
                }
            }
        }
    }
}

@Composable
private fun ServicesAdminTab(
    uiState: DesktopUiState,
    onToggleService: (com.example.data.db.LinuxServiceEntity) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(uiState.services, key = { it.serviceName }) { svc ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(
                    1.dp,
                    if (svc.active) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                )
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(svc.displayName, style = MaterialTheme.typography.titleSmall)
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (svc.active) MintStatusSuccess.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = if (svc.active) "actif" else "arrêté",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (svc.active) MintStatusSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = "${svc.serviceName}.service — ${svc.descriptionFr}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    if (svc.isEssential && svc.active) {
                        Text("Essentiel", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    } else {
                        OutlinedButton(onClick = { onToggleService(svc) }) {
                            Icon(
                                imageVector = if (svc.active) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (svc.active) "Arrêter" else "Démarrer")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminCard(title: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall.copy(fontFamily = MintMonoFontFamily))
    }
}
