package com.example.ui.apps

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.runtime.DebianRootfsRepository
import com.example.data.runtime.RealAptEngine
import com.example.domain.DevToolsRunner
import com.example.model.MintAppId
import com.example.ui.components.ShellSectionCard
import com.example.ui.components.ShellSegmentedTabs
import com.example.ui.components.ShellStatusBanner
import com.example.ui.theme.LocalShellWindowMetrics
import com.example.ui.theme.MintMonoFontFamily
import com.example.ui.theme.MintStatusSuccess
import com.example.ui.theme.ShellRadius
import com.example.ui.theme.TerminalError
import com.example.ui.viewmodel.DesktopUiState
import com.example.ui.viewmodel.DesktopViewModel
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

private data class CodexChatMessage(
    val isUser: Boolean,
    val text: String,
    val meta: String? = null,
    val isError: Boolean = false
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OllamaCodexApp(
    uiState: DesktopUiState,
    viewModel: DesktopViewModel
) {
    val scope = rememberCoroutineScope()
    val devTools = remember(viewModel.repository) { DevToolsRunner(viewModel.repository) }
    val safeUser = DebianRootfsRepository.sanitizeUsername(uiState.activeProfile.username)
    val homeDir = remember(safeUser, viewModel.repository.rootfs.physicalRootPath) {
        File(viewModel.repository.rootfs.physicalRootPath, "home/$safeUser")
    }

    var activeTab by remember { mutableIntStateOf(0) } // 0 = Local GGUF, 1 = Ollama API, 2 = Chat
    var ollamaUrl by remember { mutableStateOf(DevToolsRunner.loadOllamaUrl(homeDir)) }
    var ollamaModels by remember { mutableStateOf<List<DevToolsRunner.OllamaModelInfo>>(emptyList()) }
    var ollamaStatus by remember { mutableStateOf("Prêt — renseignez l'URL d'un serveur Ollama sur votre PC ou réseau LAN.") }
    var ollamaError by remember { mutableStateOf<String?>(null) }
    var ollamaBusy by remember { mutableStateOf(false) }
    var pullModelName by remember { mutableStateOf("qwen2.5-coder:3b") }

    var codexConfig by remember { mutableStateOf(DevToolsRunner.loadCodexConfig(homeDir)) }
    var useLocalEngine by remember { mutableStateOf(true) }
    var codexPrompt by remember { mutableStateOf("") }
    var codexContextPath by remember { mutableStateOf("") }
    var codexBusy by remember { mutableStateOf(false) }
    val chatMessages = remember { mutableStateListOf<CodexChatMessage>() }

    fun refreshOllama() {
        scope.launch {
            ollamaBusy = true
            ollamaError = null
            DevToolsRunner.saveOllamaUrl(homeDir, ollamaUrl)
            devTools.fetchOllamaModels(ollamaUrl).fold(
                onSuccess = { list ->
                    ollamaModels = list
                    ollamaStatus = "Connecté à ${DevToolsRunner.normalizeBaseUrl(ollamaUrl)} • ${list.size} modèle(s)"
                },
                onFailure = { err ->
                    ollamaModels = emptyList()
                    ollamaError = "Serveur Ollama inaccessible sur $ollamaUrl (${err.message}).\n" +
                        "Lancez 'ollama serve' sur votre PC (avec OLLAMA_HOST=0.0.0.0) puis saisissez son IP ci-dessus."
                }
            )
            ollamaBusy = false
        }
    }

    LaunchedEffect(safeUser) {
        ollamaUrl = DevToolsRunner.loadOllamaUrl(homeDir)
        codexConfig = DevToolsRunner.loadCodexConfig(homeDir)
    }

    val metrics = LocalShellWindowMetrics.current

    Column(modifier = Modifier.fillMaxSize()) {
        val localName = uiState.localLlmStatus.loadedModelName
        if (!metrics.isTightHeight) {
            Box(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                ShellStatusBanner(
                    icon = Icons.Rounded.Memory,
                    accentColor = MintStatusSuccess,
                    text = if (localName != null) {
                        "Moteur local actif : $localName (hors-ligne via llama.cpp)."
                    } else {
                        "IA Hybride : téléchargez/importez un modèle .gguf en local, ou connectez Ollama / OpenAI."
                    }
                )
            }
        }

        ShellSegmentedTabs(
            tabs = listOf(
                "Local (GGUF)" to Icons.Rounded.Memory,
                "Ollama API" to Icons.Rounded.Hub,
                "Chat" to Icons.Rounded.AutoAwesome
            ),
            selectedIndex = activeTab,
            onSelect = { activeTab = it }
        )

        when (activeTab) {
            0 -> LocalLlmModelsTab(
                uiState = uiState,
                viewModel = viewModel,
                onOpenChatWithLocal = {
                    useLocalEngine = true
                    activeTab = 2
                }
            )

            1 -> LazyColumn(
                modifier = Modifier.fillMaxSize().padding(if (metrics.isCompact) 10.dp else 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    ShellSectionCard(title = "Serveur Ollama REST") {
                        OutlinedTextField(
                            value = ollamaUrl,
                            onValueChange = { ollamaUrl = it },
                            label = { Text("URL serveur Ollama") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("ollama_url_input")
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "Local (127.0.0.1)" to "http://127.0.0.1:11434",
                                "Hôte émulateur (10.0.2.2)" to "http://10.0.2.2:11434"
                            ).forEach { (label, preset) ->
                                FilterChip(
                                    selected = DevToolsRunner.normalizeBaseUrl(ollamaUrl) == preset,
                                    onClick = { ollamaUrl = preset },
                                    label = { Text(label) }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { refreshOllama() }, enabled = !ollamaBusy) {
                                if (ollamaBusy) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Tester (/api/tags)")
                            }
                            OutlinedButton(onClick = {
                                viewModel.openApp(MintAppId.TERMINAL)
                                viewModel.runTerminalCommand("llm status")
                            }) {
                                Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("CLI")
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(ollamaStatus, style = MaterialTheme.typography.bodySmall, color = MintStatusSuccess)
                        ollamaError?.let { err ->
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(err, style = MaterialTheme.typography.bodySmall, color = TerminalError)
                        }
                    }
                }

                item {
                    ShellSectionCard(title = "Télécharger un modèle (ollama pull)") {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = pullModelName,
                                onValueChange = { pullModelName = it },
                                label = { Text("Nom du modèle (ex: qwen2.5-coder:3b)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    scope.launch {
                                        ollamaBusy = true
                                        ollamaError = null
                                        devTools.pullOllamaModel(ollamaUrl, pullModelName.trim()).fold(
                                            onSuccess = { msg ->
                                                viewModel.showSnackbar(msg)
                                                refreshOllama()
                                            },
                                            onFailure = { err ->
                                                ollamaError = "Pull échoué : ${err.message}"
                                                ollamaBusy = false
                                            }
                                        )
                                    }
                                },
                                enabled = !ollamaBusy && pullModelName.isNotBlank()
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Pull")
                            }
                        }
                    }
                }

                if (ollamaModels.isNotEmpty()) {
                    item { Text("Modèles disponibles (${ollamaModels.size})", style = MaterialTheme.typography.titleSmall) }
                    items(ollamaModels, key = { it.name }) { m ->
                        ShellSectionCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(m.name, style = MaterialTheme.typography.titleSmall.copy(fontFamily = MintMonoFontFamily))
                                    Text(
                                        "${RealAptEngine.formatBytes(m.sizeBytes)} • ${m.family}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Button(onClick = {
                                    val updated = codexConfig.copy(provider = "ollama", baseUrl = ollamaUrl, model = m.name)
                                    codexConfig = updated
                                    DevToolsRunner.saveCodexConfig(homeDir, updated)
                                    useLocalEngine = false
                                    activeTab = 2
                                    viewModel.showSnackbar("Assistant configuré sur ${m.name}")
                                }) {
                                    Text("Utiliser")
                                }
                            }
                        }
                    }
                }
            }

            else -> Column(modifier = Modifier.fillMaxSize().padding(if (metrics.isCompact) 8.dp else 10.dp)) {
                ShellSectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = useLocalEngine,
                                onClick = { useLocalEngine = true },
                                label = { Text("Local GGUF (Appareil)") }
                            )
                            FilterChip(
                                selected = !useLocalEngine && codexConfig.provider == "ollama",
                                onClick = {
                                    useLocalEngine = false
                                    codexConfig = codexConfig.copy(provider = "ollama")
                                    DevToolsRunner.saveCodexConfig(homeDir, codexConfig)
                                },
                                label = { Text("Ollama API") }
                            )
                            FilterChip(
                                selected = !useLocalEngine && codexConfig.provider == "openai",
                                onClick = {
                                    useLocalEngine = false
                                    codexConfig = codexConfig.copy(provider = "openai")
                                    DevToolsRunner.saveCodexConfig(homeDir, codexConfig)
                                },
                                label = { Text("OpenAI (/v1)") }
                            )
                        }

                        if (!useLocalEngine) {
                            if (metrics.isCompact) {
                                OutlinedTextField(
                                    value = codexConfig.baseUrl,
                                    onValueChange = {
                                        codexConfig = codexConfig.copy(baseUrl = it)
                                        DevToolsRunner.saveCodexConfig(homeDir, codexConfig)
                                    },
                                    label = { Text("Base URL") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = codexConfig.model,
                                    onValueChange = {
                                        codexConfig = codexConfig.copy(model = it)
                                        DevToolsRunner.saveCodexConfig(homeDir, codexConfig)
                                    },
                                    label = { Text("Modèle") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = codexConfig.baseUrl,
                                        onValueChange = {
                                            codexConfig = codexConfig.copy(baseUrl = it)
                                            DevToolsRunner.saveCodexConfig(homeDir, codexConfig)
                                        },
                                        label = { Text("Base URL") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = codexConfig.model,
                                        onValueChange = {
                                            codexConfig = codexConfig.copy(model = it)
                                            DevToolsRunner.saveCodexConfig(homeDir, codexConfig)
                                        },
                                        label = { Text("Modèle") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            if (codexConfig.provider == "openai") {
                                OutlinedTextField(
                                    value = codexConfig.apiKey,
                                    onValueChange = {
                                        codexConfig = codexConfig.copy(apiKey = it)
                                        DevToolsRunner.saveCodexConfig(homeDir, codexConfig)
                                    },
                                    label = { Text("Clé Bearer (optionnelle)") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else {
                            val activeLocal = uiState.localLlmStatus.loadedModelName
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (activeLocal != null) "Modèle en RAM : $activeLocal" else "Aucun GGUF chargé — sélectionnez LFM3 1.7B dans l'onglet Local.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (activeLocal != null) MintStatusSuccess else TerminalError
                                )
                                if (activeLocal == null) {
                                    OutlinedButton(onClick = { activeTab = 0 }) {
                                        Text("Charger GGUF")
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = codexContextPath,
                            onValueChange = { codexContextPath = it },
                            label = { Text("Fichier contexte optionnel (ex: ~/Projets/demo-mint/main.py)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider()

                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (chatMessages.isEmpty()) {
                        item {
                            Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                                val target = if (useLocalEngine) {
                                    uiState.localLlmStatus.loadedModelName ?: "moteur local GGUF"
                                } else {
                                    "${codexConfig.baseUrl} (${codexConfig.model})"
                                }
                                Text(
                                    text = "Posez une question de code, d'investigation ou d'architecture vers $target.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    items(chatMessages) { msg ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = when {
                                msg.isError -> TerminalError.copy(alpha = 0.14f)
                                msg.isUser -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            SelectionContainer {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (msg.isUser) "Vous" else if (msg.isError) "Erreur" else "Assistant IA",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (msg.isError) TerminalError else MaterialTheme.colorScheme.primary
                                        )
                                        msg.meta?.let { m ->
                                            Text(
                                                text = m,
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = msg.text,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MintMonoFontFamily)
                                    )
                                }
                            }
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = codexPrompt,
                        onValueChange = { codexPrompt = it },
                        placeholder = { Text("Ex: Explique main.py ou génère des tests...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("codex_prompt_input")
                    )
                    IconButton(
                        onClick = {
                            val q = codexPrompt.trim()
                            if (q.isEmpty() || codexBusy) return@IconButton
                            codexPrompt = ""
                            chatMessages += CodexChatMessage(isUser = true, text = q)
                            scope.launch {
                                codexBusy = true
                                val ctxPrefix = if (codexContextPath.isNotBlank()) {
                                    val expanded = codexContextPath.trim().replaceFirst("~", "/home/$safeUser")
                                    val res = viewModel.repository.rootfs.readTextFile(expanded)
                                    if (res.isSuccess) "Contexte `$expanded`:\n```\n${res.getOrThrow().take(12000)}\n```\n\n"
                                    else ""
                                } else ""
                                val fullPrompt = ctxPrefix + q
                                if (useLocalEngine) {
                                    viewModel.repository.localLlmEngine.generateChat(fullPrompt).fold(
                                        onSuccess = { res ->
                                            val meta = "${res.tokensGenerated} tok • ${"%.1f".format(Locale.US, res.tokensPerSecond)} tok/s"
                                            chatMessages += CodexChatMessage(isUser = false, text = res.text, meta = meta)
                                        },
                                        onFailure = { err ->
                                            chatMessages += CodexChatMessage(
                                                isUser = false,
                                                isError = true,
                                                text = err.message ?: "Erreur moteur local GGUF"
                                            )
                                        }
                                    )
                                } else {
                                    devTools.sendChatPrompt(codexConfig, fullPrompt).fold(
                                        onSuccess = { reply ->
                                            chatMessages += CodexChatMessage(isUser = false, text = reply, meta = codexConfig.model)
                                        },
                                        onFailure = { err ->
                                            chatMessages += CodexChatMessage(
                                                isUser = false,
                                                isError = true,
                                                text = "Impossible de joindre ${codexConfig.baseUrl} (${err.message})."
                                            )
                                        }
                                    )
                                }
                                codexBusy = false
                            }
                        },
                        enabled = !codexBusy && codexPrompt.isNotBlank(),
                        modifier = Modifier.testTag("codex_send_button")
                    ) {
                        if (codexBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Envoyer à l'assistant", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}
