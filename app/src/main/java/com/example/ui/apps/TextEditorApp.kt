package com.example.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.DesktopWindow
import com.example.ui.components.ShellToolbarAction
import com.example.ui.components.ShellWindowToolbar
import com.example.ui.theme.MintMonoFontFamily
import com.example.ui.theme.ShellTheme
import com.example.ui.viewmodel.DesktopUiState
import com.example.ui.viewmodel.DesktopViewModel

@Composable
fun TextEditorApp(
    uiState: DesktopUiState,
    viewModel: DesktopViewModel,
    window: DesktopWindow? = null
) {
    val windowId = window?.id
    val edState = if (windowId != null) uiState.editorStateFor(windowId) else uiState.editorStateFor("default")
    val tokens = ShellTheme.tokens
    var showSaveAsDialog by remember { mutableStateOf(false) }
    val lineCount = remember(edState.content) {
        edState.content.lines().size.coerceAtLeast(1)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.codeSurface)
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown && keyEvent.isCtrlPressed && keyEvent.key == Key.S) {
                    viewModel.saveEditorFile(windowId = windowId)
                    true
                } else false
            }
    ) {
        ShellWindowToolbar(
            centerContent = {
                Column(modifier = Modifier.padding(horizontal = 4.dp)) {
                    Text(
                        text = edState.filePath.substringAfterLast('/') + if (edState.dirty) " •" else "",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = edState.filePath,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            actions = listOf(
                ShellToolbarAction(
                    icon = Icons.Rounded.Save,
                    label = "Enregistrer",
                    onClick = { viewModel.saveEditorFile(windowId = windowId) },
                    highlighted = edState.dirty,
                    tint = if (edState.dirty) MaterialTheme.colorScheme.primary else null,
                    testTag = "editor_save_button",
                    showInCompact = true
                ),
                ShellToolbarAction(
                    icon = Icons.AutoMirrored.Rounded.NoteAdd,
                    label = "Nouveau document",
                    onClick = { viewModel.newEditorDocument(windowId = windowId) },
                    showInCompact = false
                ),
                ShellToolbarAction(
                    icon = Icons.Rounded.SaveAs,
                    label = "Enregistrer sous…",
                    onClick = { showSaveAsDialog = true },
                    showInCompact = false
                )
            )
        )

        // Text Canvas with aligned Line Numbers + horizontal scroll for long lines
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            Column(
                modifier = Modifier
                    .width(42.dp)
                    .background(tokens.codeGutterSurface)
                    .padding(vertical = 10.dp, horizontal = 8.dp),
                horizontalAlignment = Alignment.End
            ) {
                for (lineNum in 1..lineCount) {
                    Text(
                        text = lineNum.toString(),
                        style = TextStyle(
                            fontFamily = MintMonoFontFamily,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            color = tokens.codeMutedText
                        )
                    )
                }
            }

            BasicTextField(
                value = edState.content,
                onValueChange = { viewModel.updateEditorContent(it, windowId = windowId) },
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                textStyle = TextStyle(
                    fontFamily = MintMonoFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = tokens.codeText
                ),
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("editor_text_field")
            )
        }

        HorizontalDivider(thickness = 0.75.dp, color = tokens.hairlineBorder)

        // Status bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(tokens.toolbarSurface)
                .padding(horizontal = 12.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Lignes : $lineCount • ${edState.content.length} car.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "UTF-8",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }

    if (showSaveAsDialog) {
        var customPath by remember(edState.filePath) { mutableStateOf(edState.filePath) }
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
                    viewModel.saveEditorFile(customPath, windowId = windowId)
                    showSaveAsDialog = false
                }) { Text("Enregistrer") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveAsDialog = false }) { Text("Annuler") }
            }
        )
    }
}
