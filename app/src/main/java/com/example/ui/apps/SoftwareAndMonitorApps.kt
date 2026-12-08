package com.example.ui.apps

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.IntegrationInstructions
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.AptPackageEntity
import com.example.data.runtime.RealAptEngine
import com.example.domain.AptToolRunner
import com.example.model.DesktopEnvironment
import com.example.model.MintAppId
import com.example.ui.components.ShellBadge
import com.example.ui.components.ShellEmptyState
import com.example.ui.components.ShellSectionCard
import com.example.ui.components.ShellStatusBanner
import com.example.ui.components.packageCategoryIcon
import com.example.ui.theme.LocalShellWindowMetrics
import com.example.ui.theme.MintMonoFontFamily
import com.example.ui.theme.MintStatusSuccess
import com.example.ui.theme.ShellRadius
import com.example.ui.theme.ShellTheme
import com.example.ui.theme.TerminalError
import com.example.ui.theme.TerminalWarning
import com.example.ui.viewmodel.DesktopUiState
import com.example.ui.viewmodel.DesktopViewModel
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SoftwareManagerApp(
    uiState: DesktopUiState,
    viewModel: DesktopViewModel
) {
    var showDebDialog by remember { mutableStateOf(false) }
    var inspectFilesPkg by remember { mutableStateOf<AptPackageEntity?>(null) }
    var pendingIncompatiblePkg by remember { mutableStateOf<AptPackageEntity?>(null) }

    val filter = uiState.softwareFilter
    val sync = uiState.aptSyncStatus
    val metrics = LocalShellWindowMetrics.current
    val tokens = ShellTheme.tokens
    val sections = remember(uiState.softwareSections) {
        listOf("Toutes") + uiState.softwareSections
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(color = tokens.toolbarSurface, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(if (metrics.isCompact) 10.dp else 12.dp)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.padding(end = 8.dp)) {
                        Text("Logithèque & Outils ShellDesk", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${uiState.totalCatalogPackages} paquets Debian • ${uiState.installedPackageCount} .deb extrait(s)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = { viewModel.syncAptRepositories() },
                            enabled = !sync.isSyncing
                        ) {
                            Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (sync.isSyncing) "Sync..." else "apt update")
                        }
                        OutlinedButton(onClick = { showDebDialog = true }) {
                            Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(".deb")
                        }
                    }
                }

                if (sync.isSyncing) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    if (sync.progressLabel.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = sync.progressLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                } else if (sync.lastError != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    ShellStatusBanner(
                        icon = Icons.Rounded.Warning,
                        text = "Erreur dépôt : ${sync.lastError}",
                        accentColor = TerminalError
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text("Outils intégrés (Prêts sur Android SELinux)", style = MaterialTheme.typography.labelSmall, color = MintStatusSuccess)
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IntegratedSuitePill(
                        title = "Éditeur de code",
                        subtitle = "Projets, rg & Git",
                        icon = Icons.Rounded.IntegrationInstructions,
                        onOpen = { viewModel.openApp(MintAppId.CODE_IDE) }
                    )
                    IntegratedSuitePill(
                        title = "Éditeur d'images",
                        subtitle = "Dessin & filtres",
                        icon = Icons.Rounded.Brush,
                        onOpen = { viewModel.openApp(MintAppId.IMAGE_EDITOR) }
                    )
                    IntegratedSuitePill(
                        title = "Client IA / LLM",
                        subtitle = "Local LFM3 1.7B & API",
                        icon = Icons.Rounded.Hub,
                        onOpen = { viewModel.openApp(MintAppId.OLLAMA_CODEX) }
                    )
                    IntegratedSuitePill(
                        title = "Bureau distant",
                        subtitle = "SSH, VNC & code-server",
                        icon = Icons.Rounded.CastConnected,
                        onOpen = { viewModel.openApp(MintAppId.REMOTE_DESKTOP) }
                    )
                    IntegratedSuitePill(
                        title = "Outils CLI Dev",
                        subtitle = "rg, diff, sqlite3, xxd, ss, nc",
                        icon = Icons.Rounded.Terminal,
                        onOpen = {
                            viewModel.openApp(MintAppId.TERMINAL)
                            viewModel.runTerminalCommand("rg --help | head -n 5")
                        }
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = filter.query,
                    onValueChange = { viewModel.updateSoftwareFilter(query = it) },
                    placeholder = { Text("Rechercher APT (ripgrep, git, curl, sqlite3, jq…)") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(ShellRadius.sm),
                    modifier = Modifier.fillMaxWidth().testTag("software_search_input")
                )

                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = !filter.onlyInstalled && filter.onlyCompatible,
                        onClick = { viewModel.updateSoftwareFilter(onlyInstalled = false, onlyCompatible = true) },
                        label = { Text("Compatibles Terminal") }
                    )
                    FilterChip(
                        selected = filter.onlyInstalled,
                        onClick = { viewModel.updateSoftwareFilter(onlyInstalled = true, onlyCompatible = false) },
                        label = { Text("Installés (${uiState.installedPackageCount})") }
                    )
                    FilterChip(
                        selected = !filter.onlyInstalled && !filter.onlyCompatible,
                        onClick = { viewModel.updateSoftwareFilter(onlyInstalled = false, onlyCompatible = false) },
                        label = { Text("Tout Debian (Avancé)") }
                    )
                    sections.forEach { sec ->
                        FilterChip(
                            selected = filter.section == sec,
                            onClick = { viewModel.updateSoftwareFilter(section = sec) },
                            label = { Text(sec) }
                        )
                    }
                }

                if (!filter.onlyCompatible && !filter.onlyInstalled) {
                    Spacer(modifier = Modifier.height(6.dp))
                    ShellStatusBanner(
                        icon = Icons.Rounded.Warning,
                        text = "Mode Avancé : les paquets GUI ELF externes s'extraient dans mint_root mais Android SELinux bloque leur exécution directe. Préférez les outils intégrés ci-dessus.",
                        accentColor = TerminalWarning
                    )
                }
            }
        }

        HorizontalDivider(thickness = 0.75.dp, color = tokens.hairlineBorder)

        if (uiState.totalCatalogPackages == 0 && !sync.isSyncing) {
            ShellEmptyState(
                icon = Icons.Rounded.CloudSync,
                title = "Index APT local vide",
                subtitle = "Téléchargez la liste des paquets Debian Bookworm ARM64 depuis deb.debian.org.",
                actionLabel = "Synchroniser deb.debian.org",
                onAction = { viewModel.syncAptRepositories() },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(if (metrics.isCompact) 10.dp else 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(uiState.aptPackages, key = { it.packageName }) { pkg ->
                    val isTerminalCompatible = pkg.packageName in AptToolRunner.TERMINAL_SUPPORTED_PACKAGES || pkg.architecture == "all"
                    AptPackageCard(
                        pkg = pkg,
                        isTerminalCompatible = isTerminalCompatible,
                        onToggleInstall = {
                            if (!pkg.installed && !isTerminalCompatible) {
                                pendingIncompatiblePkg = pkg
                            } else {
                                viewModel.togglePackageInstalled(pkg)
                            }
                        },
                        onInspectFiles = { inspectFilesPkg = pkg }
                    )
                }
            }
        }
    }

    pendingIncompatiblePkg?.let { targetPkg ->
        AlertDialog(
            onDismissRequest = { pendingIncompatiblePkg = null },
            title = { Text("Extraction .deb seule (SELinux)") },
            text = {
                Text(
                    "Le paquet Debian '${targetPkg.packageName}' contient des binaires ELF externes bloqués par Android SELinux (app_data_file W^X).\n\n" +
                        "Voulez-vous quand même télécharger et extraire ses fichiers dans mint_root pour inspection ?",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.togglePackageInstalled(targetPkg)
                    pendingIncompatiblePkg = null
                }) { Text("Extraire (.deb)") }
            },
            dismissButton = {
                TextButton(onClick = { pendingIncompatiblePkg = null }) { Text("Annuler") }
            }
        )
    }

    if (showDebDialog) {
        var debPath by remember { mutableStateOf("/home/${uiState.activeProfile.username}/Téléchargements/") }
        AlertDialog(
            onDismissRequest = { showDebDialog = false },
            title = { Text("Installer un paquet .deb local") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Chemin du fichier .deb (format ar + tar) dans votre système Linux :", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = debPath, onValueChange = { debPath = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.installDebFromPath(debPath); showDebDialog = false }) { Text("Installer (dpkg -i)") }
            },
            dismissButton = {
                TextButton(onClick = { showDebDialog = false }) { Text("Annuler") }
            }
        )
    }

    inspectFilesPkg?.let { pkg ->
        val files = remember(pkg.packageName) { viewModel.readInstalledFilesList(pkg.packageName) }
        AlertDialog(
            onDismissRequest = { inspectFilesPkg = null },
            title = { Text("Fichiers extraits — ${pkg.packageName}") },
            text = {
                if (files.isEmpty()) {
                    Text("Aucun fichier répertorié dans /var/lib/dpkg/info/${pkg.packageName}.list", style = MaterialTheme.typography.bodySmall)
                } else {
                    LazyColumn(modifier = Modifier.height(260.dp)) {
                        items(files.take(200)) { path ->
                            Text(path, style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectFilesPkg = null }) { Text("Fermer") }
            }
        )
    }
}

@Composable
private fun IntegratedSuitePill(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onOpen: () -> Unit
) {
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AptPackageCard(
    pkg: AptPackageEntity,
    isTerminalCompatible: Boolean,
    onToggleInstall: () -> Unit,
    onInspectFiles: () -> Unit
) {
    val archColor = if (pkg.architecture == "arm64" || pkg.architecture == "all") MintStatusSuccess else TerminalWarning

    ShellSectionCard(accentBorder = pkg.installed) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(ShellRadius.sm)),
                contentAlignment = Alignment.Center
            ) {
                Icon(packageCategoryIcon(pkg.section), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(pkg.packageName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (pkg.installed) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = "Installé", tint = MintStatusSuccess, modifier = Modifier.size(16.dp))
                    }
                    ShellBadge(
                        text = if (isTerminalCompatible) "Terminal OK" else "Extraction SELinux",
                        color = if (isTerminalCompatible) MaterialTheme.colorScheme.primary else TerminalWarning
                    )
                    ShellBadge(
                        text = "${pkg.architecture}/${pkg.repoComponent}",
                        color = archColor
                    )
                }
                Text(
                    text = "${pkg.version} • ${pkg.section} • ${RealAptEngine.formatBytes(pkg.downloadSizeBytes)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (pkg.description.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = pkg.description.lineSequence().firstOrNull().orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (pkg.depends.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Dépendances : ${pkg.depends}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (pkg.installed) {
                OutlinedButton(onClick = onInspectFiles) {
                    Icon(Icons.AutoMirrored.Rounded.List, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Fichiers (${pkg.installedFilesCount})")
                }
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onToggleInstall,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Retirer")
                }
            } else {
                Button(
                    onClick = onToggleInstall,
                    modifier = Modifier.testTag("install_${pkg.packageName}")
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isTerminalCompatible) "Installer (.deb)" else "Extraire (.deb)")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UpdatesManagerApp(
    uiState: DesktopUiState,
    viewModel: DesktopViewModel
) {
    val upgradable = uiState.upgradablePackages
    val metrics = LocalShellWindowMetrics.current

    Column(modifier = Modifier.fillMaxSize().padding(if (metrics.isCompact) 10.dp else 14.dp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.padding(end = 8.dp)) {
                Text("Mises à jour (APT)", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = if (upgradable.isEmpty()) "Tous les paquets .deb installés sont à jour"
                    else "${upgradable.size} mise(s) à jour Debian ARM64 disponible(s)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { viewModel.syncAptRepositories() },
                    enabled = !uiState.aptSyncStatus.isSyncing
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Vérifier")
                }
                if (upgradable.isNotEmpty()) {
                    Button(onClick = { viewModel.applyAllUpdates() }) {
                        Icon(Icons.Rounded.SystemUpdateAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Tout installer")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (upgradable.isEmpty()) {
            ShellEmptyState(
                icon = Icons.Rounded.CheckCircle,
                title = "Tout est à jour",
                subtitle = "${uiState.installedPackageCount} paquet(s) installé(s) suivis via deb.debian.org.",
                modifier = Modifier.fillMaxSize()
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(upgradable, key = { it.packageName }) { pkg ->
                    ShellSectionCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pkg.packageName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${pkg.installedVersion ?: "?"} → ${pkg.version}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(onClick = { viewModel.applyPackageUpdate(pkg) }) {
                                Text("Mettre à jour")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SystemMonitorApp(
    uiState: DesktopUiState,
    viewModel: DesktopViewModel
) {
    val tel = uiState.telemetry
    val ramProgress = (tel.usedRamMb.toFloat() / tel.totalRamMb.toFloat()).coerceIn(0f, 1f)
    val storageProgress = (tel.usedStorageGb / tel.totalStorageGb).coerceIn(0f, 1f)
    val de = DesktopEnvironment.entries.firstOrNull { it.id == uiState.stackConfig.desktopEnvironmentId } ?: DesktopEnvironment.CINNAMON
    val metrics = LocalShellWindowMetrics.current

    LazyColumn(
        contentPadding = PaddingValues(if (metrics.isCompact) 10.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item { Text("Ressources matérielles (/proc & noyau)", style = MaterialTheme.typography.titleMedium) }

        item {
            ShellSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("CPU (${tel.cpuCores} cœurs ${tel.kernelArch})", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("${tel.cpuUsagePercent}%", style = MaterialTheme.typography.titleMedium.copy(fontFamily = MintMonoFontFamily), color = MaterialTheme.colorScheme.primary)
                }
                Spacer(modifier = Modifier.height(10.dp))
                val primaryColor = MaterialTheme.colorScheme.primary
                Canvas(
                    modifier = Modifier.fillMaxWidth().height(72.dp).background(MaterialTheme.colorScheme.background, RoundedCornerShape(ShellRadius.sm))
                ) {
                    val pts = uiState.telemetryHistory
                    if (pts.size >= 2) {
                        val stepX = size.width / (pts.size - 1).coerceAtLeast(1)
                        val path = Path()
                        pts.forEachIndexed { idx, value ->
                            val x = idx * stepX
                            val y = size.height - ((value.coerceIn(0, 100) / 100f) * (size.height - 12f)) - 6f
                            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path = path, color = primaryColor, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
                        val fillPath = Path().apply {
                            addPath(path)
                            lineTo(size.width, size.height)
                            lineTo(0f, size.height)
                            close()
                        }
                        drawPath(path = fillPath, brush = Brush.verticalGradient(colors = listOf(primaryColor.copy(alpha = 0.28f), primaryColor.copy(alpha = 0.02f))))
                    }
                    drawLine(color = primaryColor.copy(alpha = 0.15f), start = Offset(0f, size.height * 0.5f), end = Offset(size.width, size.height * 0.5f))
                }
            }
        }

        item {
            @Composable
            fun RamCard(modifier: Modifier = Modifier) {
                ShellSectionCard(modifier = modifier) {
                    Text("Mémoire RAM", style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(progress = { ramProgress }, modifier = Modifier.fillMaxWidth().height(8.dp))
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("${tel.usedRamMb} / ${tel.totalRamMb} Mo", style = MaterialTheme.typography.bodySmall.copy(fontFamily = MintMonoFontFamily), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            @Composable
            fun StorageCard(modifier: Modifier = Modifier) {
                ShellSectionCard(modifier = modifier) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Storage, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Stockage", style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(progress = { storageProgress }, modifier = Modifier.fillMaxWidth().height(8.dp))
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(String.format(Locale.US, "%.1f / %.1f Go", tel.usedStorageGb, tel.totalStorageGb), style = MaterialTheme.typography.bodySmall.copy(fontFamily = MintMonoFontFamily), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (metrics.isCompact) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    RamCard()
                    StorageCard()
                }
            } else {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RamCard(modifier = Modifier.weight(1f))
                    StorageCard(modifier = Modifier.weight(1f))
                }
            }
        }

        item {
            ShellSectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Session : ${de.label} • ${uiState.stackConfig.executionBackendId.uppercase()}", style = MaterialTheme.typography.titleSmall)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text("• Shell : /system/bin/sh • Paquets installés : ${uiState.installedPackageCount}", style = MaterialTheme.typography.bodySmall)
            }
        }

        item { Text("Fenêtres ouvertes (${uiState.windows.size})", style = MaterialTheme.typography.titleMedium) }

        items(uiState.windows, key = { it.id }) { win ->
            ShellSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(win.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                        Text(
                            text = "Bureau ${win.workspace} • ${win.stateMode.name} • ${win.appId.name.lowercase()}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(onClick = { viewModel.focusWindow(win.id) }) { Text("Afficher") }
                    IconButton(onClick = { viewModel.requestCloseWindow(win.id) }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Terminer ${win.title}", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        if (uiState.realProcesses.isNotEmpty()) {
            item { Text("Processus noyau (/system/bin/ps)", style = MaterialTheme.typography.titleMedium) }
            items(uiState.realProcesses) { procLine ->
                Text(
                    text = procLine,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
