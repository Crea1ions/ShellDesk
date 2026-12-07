package com.example.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SaveAs
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.MintMonoFontFamily
import com.example.ui.viewmodel.DesktopUiState
import com.example.ui.viewmodel.DesktopViewModel

@Composable
fun TextEditorApp(
    uiState: DesktopUiState,
    viewModel: DesktopViewModel
) {
    var showSaveAsDialog by remember { mutableStateOf(false) }
    val lineCount = remember(uiState.editorContent) {
        uiState.editorContent.lines().size.coerceAtLeast(1)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Editor toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = uiState.editorFilePath.substringAfterLast('/') + if (uiState.editorDirty) " •" else "",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = uiState.editorFilePath,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = { viewModel.newEditorDocument() }) {
                Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = "Nouveau document")
            }
            IconButton(
                onClick = { viewModel.saveEditorFile() },
                modifier = Modifier.testTag("editor_save_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Save,
                    contentDescription = "Enregistrer",
                    tint = if (uiState.editorDirty) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(onClick = { showSaveAsDialog = true }) {
                Icon(Icons.Rounded.SaveAs, contentDescription = "Enregistrer sous")
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

        // Code / Text Canvas with Line Numbers
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 10.dp)
        ) {
            Column(
                modifier = Modifier
                    .width(44.dp)
                    .padding(end = 8.dp),
                horizontalAlignment = Alignment.End
            ) {
                for (lineNum in 1..lineCount) {
                    Text(
                        text = lineNum.toString(),
                        style = TextStyle(
                            fontFamily = MintMonoFontFamily,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        )
                    )
                }
            }

            BasicTextField(
                value = uiState.editorContent,
                onValueChange = { viewModel.updateEditorContent(it) },
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                textStyle = TextStyle(
                    fontFamily = MintMonoFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp)
                    .testTag("editor_text_field")
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

        // Status bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Lignes : $lineCount • Caractères : ${uiState.editorContent.length}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "UTF-8 • Éditeur de texte",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }

    if (showSaveAsDialog) {
        var customPath by remember { mutableStateOf(uiState.editorFilePath) }
        AlertDialog(
            onDismissRequest = { showSaveAsDialog = false },
            title = { Text("Enregistrer sous") },
            text = {
                OutlinedTextField(
                    value = customPath,
                    onValueChange = { customPath = it },
                    label = { Text("Chemin Linux") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.saveEditorFile(customPath)
                    showSaveAsDialog = false
                }) { Text("Enregistrer") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveAsDialog = false }) { Text("Annuler") }
            }
        )
    }
}
