package com.example.ui.apps

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.data.db.RemoteHostEntity
import com.example.model.DesktopWindow
import com.example.ui.theme.MintMonoFontFamily
import com.example.ui.theme.MintStatusSuccess
import com.example.ui.theme.TerminalError
import com.example.ui.viewmodel.DesktopUiState
import com.example.ui.viewmodel.DesktopViewModel
import kotlinx.coroutines.launch

@Composable
fun RemoteDesktopApp(
    window: DesktopWindow,
    uiState: DesktopUiState,
    viewModel: DesktopViewModel
) {
    val scope = rememberCoroutineScope()
    val sshManager = viewModel.repository.sshManager
    val vncClient = viewModel.repository.vncClient
    val sshState by sshManager.state.collectAsState()
    val vncState by vncClient.state.collectAsState()

    var activeTab by remember { mutableIntStateOf(0) } // 0 = Hôtes, 1 = Terminal SSH, 2 = Bureau VNC
    var showHostDialog by remember { mutableStateOf(false) }
    var editingHost by remember { mutableStateOf<RemoteHostEntity?>(null) }
    var sshInput by remember { mutableStateOf("") }
    var vncTextInput by remember { mutableStateOf("") }
    var rightClickMode by remember { mutableStateOf(false) }

    LaunchedEffect(window.targetPath) {
        val raw = window.targetPath?.trim().orEmpty()
        if (raw.contains("@")) {
            val u = raw.substringBefore('@')
            val h = raw.substringAfter('@').substringBefore(':')
            val p = raw.substringAfter(':', "22").toIntOrNull() ?: 22
            if (uiState.remoteHosts.none { it.host == h && it.username == u }) {
                editingHost = RemoteHostEntity(name = h, host = h, sshPort = p, username = u)
                showHostDialog = true
            }
        }
    }

    fun connectSsh(host: RemoteHostEntity, switchToTab: Boolean = true) {
        scope.launch {
            viewModel.touchRemoteHost(host)
            val res = sshManager.connect(host)
            if (res.isSuccess && switchToTab) {
                activeTab = 1
            } else if (res.isFailure) {
                viewModel.showSnackbar(res.exceptionOrNull()?.message ?: "Connexion SSH impossible")
            }
        }
    }

    fun connectVnc(host: RemoteHostEntity) {
        scope.launch {
            viewModel.touchRemoteHost(host)
            var targetHost = host.vncHost.ifBlank { host.host }
            var targetPort = host.vncPort
            if (host.useSshTunnelForVnc) {
                if (!sshState.isConnected || sshState.activeHostId != host.id) {
                    val sshRes = sshManager.connect(host)
                    if (sshRes.isFailure) {
                        viewModel.showSnackbar(sshRes.exceptionOrNull()?.message ?: "Tunnel SSH échoué")
                        return@launch
                    }
                }
                val tunRes = sshManager.openVncTunnel(host.vncHost.ifBlank { "127.0.0.1" }, host.vncPort)
                if (tunRes.isFailure) {
                    viewModel.showSnackbar(tunRes.exceptionOrNull()?.message ?: "Ouverture tunnel VNC impossible")
                    return@launch
                }
                targetHost = "127.0.0.1"
                targetPort = tunRes.getOrThrow()
            }
            activeTab = 2
            val res = vncClient.connect(targetHost, targetPort, host.vncPassword)
            if (res.isFailure) {
                viewModel.showSnackbar("VNC : ${res.exceptionOrNull()?.message}")
            }
        }
    }

    fun openCodeServer(host: RemoteHostEntity) {
        scope.launch {
            viewModel.touchRemoteHost(host)
            if (!sshState.isConnected || sshState.activeHostId != host.id) {
                val sshRes = sshManager.connect(host)
                if (sshRes.isFailure) {
                    viewModel.showSnackbar(sshRes.exceptionOrNull()?.message ?: "Connexion SSH impossible")
                    return@launch
                }
            }
            sshManager.openCodeServerTunnel(host.codeServerPort).fold(
                onSuccess = { localPort ->
                    viewModel.openBrowserUrl("http://127.0.0.1:$localPort")
                    viewModel.showSnackbar("Tunnel code-server actif sur http://127.0.0.1:$localPort")
                },
                onFailure = { err ->
                    viewModel.showSnackbar(err.message ?: "Tunnel code-server échoué")
                }
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = activeTab) {
            Tab(selected = activeTab == 0, onClick = { activeTab = 0 }, text = { Text("Hôtes & Tunnels") })
            Tab(selected = activeTab == 1, onClick = { activeTab = 1 }, text = { Text("Terminal SSH") })
            Tab(selected = activeTab == 2, onClick = { activeTab = 2 }, text = { Text("Bureau VNC") })
        }

        when (activeTab) {
            0 -> LazyColumn(
                modifier = Modifier.fillMaxSize().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.CastConnected, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Déport Linux réel (SSH / VNC / code-server)", style = MaterialTheme.typography.titleSmall)
                                }
                                Button(
                                    onClick = {
                                        editingHost = null
                                        showHostDialog = true
                                    },
                                    modifier = Modifier.testTag("add_remote_host_button")
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Ajouter")
                                }
                            }
                            Text(
                                text = "Exécutez de vrais logiciels desktop (VS Code / code-server, GIMP, Firefox, Codex) sur votre PC/VPS Linux et pilotez-les ici via SSH ou VNC RFB chiffré.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (uiState.remoteHosts.isEmpty()) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Rounded.DesktopWindows, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("Aucun hôte Linux configuré", style = MaterialTheme.typography.titleSmall)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Ajoutez l'adresse IP de votre PC Linux, serveur VPS ou conteneur SSH.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(uiState.remoteHosts, key = { it.id }) { host ->
                        RemoteHostCard(
                            host = host,
                            isSshActive = sshState.isConnected && sshState.activeHostId == host.id,
                            onConnectSsh = { connectSsh(host) },
                            onConnectVnc = { connectVnc(host) },
                            onOpenCodeServer = { openCodeServer(host) },
                            onEdit = {
                                editingHost = host
                                showHostDialog = true
                            },
                            onDelete = { viewModel.deleteRemoteHost(host.id) }
                        )
                    }
                }
            }

            1 -> {
                val listState = rememberLazyListState()
                LaunchedEffect(sshState.outputLines.size) {
                    if (sshState.outputLines.isNotEmpty()) {
                        listState.animateScrollToItem(sshState.outputLines.lastIndex)
                    }
                }
                Column(modifier = Modifier.fillMaxSize().background(Color(0xFF0E1116)).padding(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (sshState.isConnected) "SSH connecté : ${sshState.hostLabel}"
                            else if (sshState.isConnecting) "Connexion en cours..."
                            else "SSH déconnecté",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily),
                            color = if (sshState.isConnected) MintStatusSuccess else TerminalError
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = { scope.launch { sshManager.sendControlByte(0x03) } }, enabled = sshState.isConnected) {
                                Text("Ctrl+C")
                            }
                            OutlinedButton(onClick = { sshManager.disconnect() }, enabled = sshState.isConnected) {
                                Text("Fermer")
                            }
                        }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(sshState.outputLines) { line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MintMonoFontFamily),
                                color = Color(0xFFE6EDF3)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = sshInput,
                            onValueChange = { sshInput = it },
                            placeholder = { Text("Commande SSH (ex: code-server --port 8080)") },
                            singleLine = true,
                            enabled = sshState.isConnected,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = {
                                if (sshInput.isNotBlank()) {
                                    val cmd = sshInput
                                    sshInput = ""
                                    scope.launch { sshManager.sendCommandLine(cmd) }
                                }
                            }),
                            modifier = Modifier.weight(1f).testTag("ssh_command_input")
                        )
                        IconButton(
                            onClick = {
                                val cmd = sshInput
                                sshInput = ""
                                scope.launch { sshManager.sendCommandLine(cmd) }
                            },
                            enabled = sshState.isConnected
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Envoyer commande SSH", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            else -> {
                Column(modifier = Modifier.fillMaxSize().background(Color(0xFF0B0E12))) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = vncState.statusText,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily),
                            color = if (vncState.isConnected) MintStatusSuccess else Color(0xFFD0D7DE),
                            modifier = Modifier.weight(1f)
                        )
                        if (vncState.isConnecting) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else if (vncState.isConnected) {
                            IconButton(onClick = { vncClient.disconnect() }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Fermer VNC", tint = TerminalError)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = !rightClickMode,
                            onClick = { rightClickMode = false },
                            label = { Text("Clic gauche") }
                        )
                        FilterChip(
                            selected = rightClickMode,
                            onClick = { rightClickMode = true },
                            label = { Text("Clic droit") }
                        )
                        listOf(
                            "Esc" to 0xFF1B,
                            "Tab" to 0xFF09,
                            "Entrée" to 0xFF0D,
                            "Suppr" to 0xFFFF
                        ).forEach { (label, sym) ->
                            OutlinedButton(
                                onClick = { scope.launch { vncClient.tapKey(sym) } },
                                enabled = vncState.isConnected
                            ) { Text(label) }
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    vncClient.sendKeyEvent(0xFFE3, true)
                                    vncClient.tapKey('c'.code)
                                    vncClient.sendKeyEvent(0xFFE3, false)
                                }
                            },
                            enabled = vncState.isConnected
                        ) { Text("Ctrl+C") }
                    }

                    BoxWithConstraints(
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val fbW = vncState.width
                        val fbH = vncState.height
                        val bmp = vncClient.currentBitmap
                        val rev = vncState.frameRevision
                        if (vncState.isConnected && fbW > 0 && fbH > 0 && bmp != null) {
                            val ratio = fbW.toFloat() / fbH.toFloat()
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(ratio)
                                    .pointerInput(fbW, fbH, rightClickMode) {
                                        detectTapGestures { offset ->
                                            val rx = ((offset.x / size.width) * fbW).toInt()
                                            val ry = ((offset.y / size.height) * fbH).toInt()
                                            val mask = if (rightClickMode) 4 else 1
                                            scope.launch {
                                                vncClient.sendPointerEvent(mask, rx, ry)
                                                vncClient.sendPointerEvent(0, rx, ry)
                                            }
                                        }
                                    }
                                    .pointerInput(fbW, fbH) {
                                        detectDragGestures { change, _ ->
                                            val rx = ((change.position.x / size.width) * fbW).toInt()
                                            val ry = ((change.position.y / size.height) * fbH).toInt()
                                            scope.launch {
                                                vncClient.sendPointerEvent(1, rx, ry)
                                            }
                                        }
                                    }
                            ) {
                                // Reference rev to trigger redraw on each RFB frame update
                                if (rev >= 0L) {
                                    drawImage(
                                        image = bmp.asImageBitmap(),
                                        srcOffset = IntOffset.Zero,
                                        srcSize = IntSize(bmp.width, bmp.height),
                                        dstOffset = IntOffset.Zero,
                                        dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1))
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = vncState.lastError ?: "Connectez un hôte VNC depuis l'onglet Hôtes & Tunnels.",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (vncState.lastError != null) TerminalError else Color(0xFF9EA7B3)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = vncTextInput,
                            onValueChange = { vncTextInput = it },
                            placeholder = { Text("Saisir du texte vers la fenêtre X11...") },
                            singleLine = true,
                            enabled = vncState.isConnected,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val txt = vncTextInput
                                vncTextInput = ""
                                scope.launch { vncClient.sendText(txt) }
                            },
                            enabled = vncState.isConnected && vncTextInput.isNotEmpty()
                        ) { Text("Envoyer") }
                    }
                }
            }
        }
    }

    if (showHostDialog) {
        RemoteHostEditorDialog(
            initial = editingHost,
            sshManager = sshManager,
            onDismiss = { showHostDialog = false },
            onSave = { host ->
                viewModel.saveRemoteHost(host)
                showHostDialog = false
            }
        )
    }
}

@Composable
private fun RemoteHostCard(
    host: RemoteHostEntity,
    isSshActive: Boolean,
    onConnectSsh: () -> Unit,
    onConnectVnc: () -> Unit,
    onOpenCodeServer: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            if (isSshActive) MintStatusSuccess else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(host.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "${host.username}@${host.host}:${host.sshPort} • VNC :${host.vncPort}${if (host.useSshTunnelForVnc) " (tunnel SSH)" else ""}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Modifier ${host.name}")
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Supprimer ${host.name}", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = onConnectSsh, modifier = Modifier.testTag("ssh_connect_${host.id}")) {
                    Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isSshActive) "Shell SSH" else "SSH")
                }
                OutlinedButton(onClick = onConnectVnc, modifier = Modifier.testTag("vnc_connect_${host.id}")) {
                    Icon(Icons.Rounded.DesktopWindows, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Bureau VNC")
                }
                OutlinedButton(onClick = onOpenCodeServer, modifier = Modifier.testTag("codeserver_connect_${host.id}")) {
                    Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("code-server (:${host.codeServerPort})")
                }
            }
        }
    }
}
