package com.example.ui.apps

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.db.RemoteHostEntity
import com.example.domain.SshSessionManager
import com.example.ui.theme.MintMonoFontFamily
import kotlinx.coroutines.launch

@Composable
fun RemoteHostEditorDialog(
    initial: RemoteHostEntity?,
    sshManager: SshSessionManager,
    onDismiss: () -> Unit,
    onSave: (RemoteHostEntity) -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(initial?.name ?: "PC Linux") }
    var host by remember { mutableStateOf(initial?.host ?: "") }
    var sshPortStr by remember { mutableStateOf((initial?.sshPort ?: 22).toString()) }
    var username by remember { mutableStateOf(initial?.username ?: "ubuntu") }
    var authType by remember { mutableStateOf(initial?.authType ?: "password") }
    var password by remember { mutableStateOf(initial?.password ?: "") }
    var keyPath by remember { mutableStateOf(initial?.privateKeyPath ?: "") }
    var keyPassphrase by remember { mutableStateOf(initial?.privateKeyPassphrase ?: "") }
    var vncHost by remember { mutableStateOf(initial?.vncHost ?: "127.0.0.1") }
    var vncPortStr by remember { mutableStateOf((initial?.vncPort ?: 5900).toString()) }
    var vncPassword by remember { mutableStateOf(initial?.vncPassword ?: "") }
    var useSshTunnel by remember { mutableStateOf(initial?.useSshTunnelForVnc ?: true) }
    var codeServerPortStr by remember { mutableStateOf((initial?.codeServerPort ?: 8080).toString()) }
    var keyImportMsg by remember { mutableStateOf<String?>(null) }

    val keyPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                sshManager.importPrivateKeyFromUri(uri).fold(
                    onSuccess = { path ->
                        keyPath = path
                        keyImportMsg = "Clé importée : ${path.substringAfterLast('/')}"
                    },
                    onFailure = { err ->
                        keyImportMsg = err.message
                    }
                )
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Nouvel hôte SSH / VNC" else "Modifier l'hôte") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nom du profil (ex: Workstation)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("IP / Hôte (ex: 192.168.1.25)") },
                        singleLine = true,
                        modifier = Modifier.weight(2f)
                    )
                    OutlinedTextField(
                        value = sshPortStr,
                        onValueChange = { sshPortStr = it.filter(Char::isDigit) },
                        label = { Text("SSH") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Utilisateur Linux") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = authType == "password",
                        onClick = { authType = "password" },
                        label = { Text("Mot de passe") }
                    )
                    FilterChip(
                        selected = authType == "key",
                        onClick = { authType = "key" },
                        label = { Text("Clé privée SSH") }
                    )
                }
                if (authType == "password") {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Mot de passe SSH") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    OutlinedButton(
                        onClick = { keyPicker.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (keyPath.isBlank()) "Importer clé privée (id_ed25519 / .pem)" else keyPath.substringAfterLast('/'))
                    }
                    keyImportMsg?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily))
                    }
                    OutlinedTextField(
                        value = keyPassphrase,
                        onValueChange = { keyPassphrase = it },
                        label = { Text("Passphrase clé (si protégée)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text("Affichage VNC (X11 / Wayland) & code-server", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = vncHost,
                        onValueChange = { vncHost = it },
                        label = { Text("Hôte VNC") },
                        singleLine = true,
                        modifier = Modifier.weight(2f)
                    )
                    OutlinedTextField(
                        value = vncPortStr,
                        onValueChange = { vncPortStr = it.filter(Char::isDigit) },
                        label = { Text("Port VNC") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = vncPassword,
                    onValueChange = { vncPassword = it },
                    label = { Text("Mot de passe VNC (optionnel)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Tunneler VNC via SSH", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = useSshTunnel, onCheckedChange = { useSshTunnel = it })
                }
                OutlinedTextField(
                    value = codeServerPortStr,
                    onValueChange = { codeServerPortStr = it.filter(Char::isDigit) },
                    label = { Text("Port code-server distant (défaut 8080)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (host.isNotBlank() && username.isNotBlank()) {
                        onSave(
                            RemoteHostEntity(
                                id = initial?.id ?: 0,
                                name = name.trim().ifEmpty { host.trim() },
                                host = host.trim(),
                                sshPort = sshPortStr.toIntOrNull()?.coerceIn(1, 65535) ?: 22,
                                username = username.trim(),
                                authType = authType,
                                password = password,
                                privateKeyPath = keyPath,
                                privateKeyPassphrase = keyPassphrase,
                                vncHost = vncHost.trim().ifEmpty { "127.0.0.1" },
                                vncPort = vncPortStr.toIntOrNull()?.coerceIn(1, 65535) ?: 5900,
                                vncPassword = vncPassword,
                                useSshTunnelForVnc = useSshTunnel,
                                codeServerPort = codeServerPortStr.toIntOrNull()?.coerceIn(1, 65535) ?: 8080,
                                lastConnectedAtMs = initial?.lastConnectedAtMs ?: 0L
                            )
                        )
                    }
                },
                enabled = host.isNotBlank() && username.isNotBlank()
            ) {
                Text("Enregistrer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        }
    )
}
