package com.example.ui.apps

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.db.LocalLlmModelEntity
import com.example.data.runtime.RealAptEngine
import com.example.domain.LocalLlmEngine
import com.example.ui.theme.MintMonoFontFamily
import com.example.ui.theme.MintStatusSuccess
import com.example.ui.theme.TerminalError
import com.example.ui.theme.TerminalWarning
import com.example.ui.viewmodel.DesktopUiState
import com.example.ui.viewmodel.DesktopViewModel

@Composable
fun LocalLlmModelsTab(
    uiState: DesktopUiState,
    viewModel: DesktopViewModel,
    onOpenChatWithLocal: () -> Unit
) {
    val status = uiState.localLlmStatus
    val ram = uiState.deviceRamInfo
    val arm64Ok = LocalLlmEngine.isArm64Supported()

    val ggufPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importLocalGguf(uri)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Moteur local llama.cpp (GGUF)", style = MaterialTheme.typography.titleSmall)
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (arm64Ok) MintStatusSuccess.copy(alpha = 0.16f) else TerminalWarning.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = if (arm64Ok) "arm64-v8a prêt" else "ABI non-ARM64",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (arm64Ok) MintStatusSuccess else TerminalWarning,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    val ramUsed = (ram.totalMb - ram.availableMb).coerceAtLeast(0L)
                    val ramRatio = (ramUsed.toFloat() / ram.totalMb.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(progress = { ramRatio }, modifier = Modifier.fillMaxWidth().height(6.dp))
                    Text(
                        text = "RAM libre : ${ram.availableMb} Mo / ${ram.totalMb} Mo • Actif : ${status.loadedModelName ?: "aucun modèle chargé"}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (!arm64Ok) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Warning, contentDescription = null, tint = TerminalWarning, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "L'exécution native GGUF nécessite un appareil ARM64. Sur émulateur x86_64, utilisez l'onglet Serveur Ollama / API.",
                                style = MaterialTheme.typography.labelSmall,
                                color = TerminalWarning
                            )
                        }
                    }

                    status.lastError?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = TerminalError)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { ggufPicker.launch(arrayOf("*/*")) },
                            modifier = Modifier.testTag("import_gguf_button")
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Importer un .gguf")
                        }
                        if (status.loadedModelId != null) {
                            Button(
                                onClick = onOpenChatWithLocal,
                                modifier = Modifier.testTag("open_local_llm_chat")
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Discuter")
                            }
                        }
                    }
                }
            }
        }

        item {
            Text("Modèles locaux compatibles (LFM3 / GGUF)", style = MaterialTheme.typography.titleSmall)
        }

        items(uiState.localModels, key = { it.id }) { model ->
            LocalModelCard(
                model = model,
                isLoaded = status.loadedModelId == model.id,
                isDownloading = status.isDownloadingId == model.id,
                anyDownloading = status.isDownloadingId != null,
                downloadProgress = status.downloadProgress,
                downloadBytesText = status.downloadBytesText,
                availableRamMb = ram.availableMb,
                onDownload = { viewModel.downloadLocalModel(model) },
                onCancelDownload = { viewModel.cancelLocalModelDownload() },
                onLoad = { viewModel.loadLocalModel(model) },
                onUnload = { viewModel.unloadLocalModel() },
                onDelete = { viewModel.deleteModelIfConfirmed(model) }
            )
        }
    }
}

private fun DesktopViewModel.deleteModelIfConfirmed(model: LocalLlmModelEntity) {
    deleteLocalModel(model)
}

@Composable
private fun LocalModelCard(
    model: LocalLlmModelEntity,
    isLoaded: Boolean,
    isDownloading: Boolean,
    anyDownloading: Boolean,
    downloadProgress: Float,
    downloadBytesText: String,
    availableRamMb: Long,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onLoad: () -> Unit,
    onUnload: () -> Unit,
    onDelete: () -> Unit
) {
    val sizeLabel = RealAptEngine.formatBytes(model.expectedSizeBytes)
    val ramWarning = availableRamMb < (model.minRamMb / 2L)

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            if (isLoaded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(model.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        if (isLoaded) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(Icons.Rounded.CheckCircle, contentDescription = "Chargé en RAM", tint = MintStatusSuccess, modifier = Modifier.size(16.dp))
                        }
                    }
                    Text(
                        text = "${model.family} • ${model.quantization} • $sizeLabel • RAM rec. ${model.minRamMb} Mo",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (model.isDownloaded) MintStatusSuccess.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = if (model.isDownloaded) "Sur appareil" else "À télécharger",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (model.isDownloaded) MintStatusSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (ramWarning) {
                Text(
                    text = "Avertissement : RAM libre (${availableRamMb} Mo) juste pour ce modèle.",
                    style = MaterialTheme.typography.labelSmall,
                    color = TerminalWarning
                )
            }

            if (isDownloading) {
                LinearProgressIndicator(progress = { downloadProgress }, modifier = Modifier.fillMaxWidth())
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(downloadBytesText, style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily))
                    OutlinedButton(onClick = onCancelDownload) {
                        Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Annuler")
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!model.isDownloaded) {
                        Button(
                            onClick = onDownload,
                            enabled = !anyDownloading,
                            modifier = Modifier.testTag("download_model_${model.id}")
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Télécharger ($sizeLabel)")
                        }
                    } else {
                        OutlinedButton(
                            onClick = onDelete,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Supprimer")
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        if (isLoaded) {
                            OutlinedButton(onClick = onUnload, modifier = Modifier.testTag("unload_model_${model.id}")) {
                                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Décharger")
                            }
                        } else {
                            Button(onClick = onLoad, modifier = Modifier.testTag("load_model_${model.id}")) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Charger en RAM")
                            }
                        }
                    }
                }
            }
        }
    }
}
