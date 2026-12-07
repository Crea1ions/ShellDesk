package com.example.ui.apps

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InstallDesktop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import com.example.model.LinuxFileNode
import com.example.ui.theme.MintMonoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun NodeOptionsMenu(
    node: LinuxFileNode,
    expanded: Boolean,
    onDismiss: () -> Unit,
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
    val lowerName = node.name.lowercase()
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp)) },
            text = { Text("Ouvrir") },
            onClick = { onDismiss(); onOpen() }
        )

        if (node.isDirectory) {
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(18.dp)) },
                text = { Text("Ouvrir dans un terminal") },
                onClick = { onDismiss(); onOpenInTerminal() }
            )
        } else {
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(18.dp)) },
                text = { Text("Éditeur de texte") },
                onClick = { onDismiss(); onOpenInTextEditor() }
            )
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(18.dp)) },
                text = { Text("Éditeur de code") },
                onClick = { onDismiss(); onOpenInCode() }
            )
        }

        if (lowerName.endsWith(".deb")) {
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Rounded.InstallDesktop, contentDescription = null, modifier = Modifier.size(18.dp)) },
                text = { Text("Installer le paquet .deb") },
                onClick = { onDismiss(); onInstallDeb() }
            )
        }
        if (lowerName.endsWith(".zip")) {
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Rounded.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp)) },
                text = { Text("Extraire ici") },
                onClick = { onDismiss(); onExtractZip() }
            )
        } else {
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Rounded.Archive, contentDescription = null, modifier = Modifier.size(18.dp)) },
                text = { Text("Compresser en .zip") },
                onClick = { onDismiss(); onCompressZip() }
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        DropdownMenuItem(
            leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null, modifier = Modifier.size(18.dp)) },
            text = { Text("Renommer") },
            onClick = { onDismiss(); onRename() }
        )
        DropdownMenuItem(
            leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp)) },
            text = { Text("Copier") },
            onClick = { onDismiss(); onCopy() }
        )
        DropdownMenuItem(
            leadingIcon = { Icon(Icons.Rounded.ContentCut, contentDescription = null, modifier = Modifier.size(18.dp)) },
            text = { Text("Couper") },
            onClick = { onDismiss(); onCut() }
        )
        DropdownMenuItem(
            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null, modifier = Modifier.size(18.dp)) },
            text = { Text("Déplacer vers…") },
            onClick = { onDismiss(); onMoveTo() }
        )

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        DropdownMenuItem(
            leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(18.dp)) },
            text = { Text("Propriétés") },
            onClick = { onDismiss(); onProperties() }
        )
        DropdownMenuItem(
            leadingIcon = {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
            },
            text = { Text("Supprimer", color = MaterialTheme.colorScheme.error) },
            onClick = { onDismiss(); onDelete() }
        )
    }
}

@Composable
fun SingleInputDialog(
    title: String,
    label: String,
    initialValue: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(value) }) { Text("Valider") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}

@Composable
fun MoveNodeDialog(
    node: LinuxFileNode,
    homePath: String,
    onDismiss: () -> Unit,
    onConfirmMove: (String) -> Unit
) {
    var targetDir by remember(node.virtualPath) { mutableStateOf("$homePath/Documents") }
    val presets = listOf(
        "Personnel" to homePath,
        "Bureau" to "$homePath/Bureau",
        "Documents" to "$homePath/Documents",
        "Projets" to "$homePath/Projets",
        "Téléchargements" to "$homePath/Téléchargements"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Déplacer « ${node.name} »") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Choisissez un dossier de destination :", style = MaterialTheme.typography.bodySmall)
                presets.forEach { (label, path) ->
                    val selected = targetDir == path
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth().clickable { targetDir = path }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(label, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                OutlinedTextField(
                    value = targetDir,
                    onValueChange = { targetDir = it },
                    label = { Text("Chemin cible") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = { TextButton(onClick = { onConfirmMove(targetDir) }) { Text("Déplacer") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}

@Composable
fun NodePropertiesDialog(
    node: LinuxFileNode,
    onDismiss: () -> Unit
) {
    val fmt = remember { SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.FRENCH) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Propriétés — ${node.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Chemin : ${node.virtualPath}", style = MaterialTheme.typography.bodySmall)
                Text("Type : ${if (node.isDirectory) "Répertoire" else "Fichier"}", style = MaterialTheme.typography.bodySmall)
                Text(
                    "Permissions : ${node.permissions}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MintMonoFontFamily)
                )
                Text(
                    text = if (node.isDirectory) "Contenu : ${node.sizeBytes} élément(s)" else "Taille : ${node.sizeBytes} octets",
                    style = MaterialTheme.typography.bodySmall
                )
                Text("Modifié : ${fmt.format(Date(node.lastModifiedMs))}", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } }
    )
}
