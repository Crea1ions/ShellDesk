package com.example.ui.apps

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TabletMac
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import com.example.data.db.UserProfileEntity
import com.example.data.runtime.ShellIdentity
import com.example.ui.components.SystemUsernameField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.model.DesktopEnvironment
import com.example.model.DisplayMode
import com.example.model.ExecutionBackend
import com.example.model.MintAccent
import com.example.model.WallpaperPreset
import com.example.ui.components.ShellBadge
import com.example.ui.components.ShellSectionCard
import com.example.ui.theme.LocalShellWindowMetrics
import com.example.ui.theme.MintMonoFontFamily
import com.example.ui.theme.ShellRadius
import com.example.ui.viewmodel.DesktopUiState
import com.example.ui.viewmodel.DesktopViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsApp(
    uiState: DesktopUiState,
    viewModel: DesktopViewModel
) {
    val profile = uiState.activeProfile
    val currentBackend = ExecutionBackend.entries.firstOrNull { it.id == uiState.stackConfig.executionBackendId } ?: ExecutionBackend.PROOT
    val currentDesktop = DesktopEnvironment.entries.firstOrNull { it.id == uiState.stackConfig.desktopEnvironmentId } ?: DesktopEnvironment.CINNAMON
    val metrics = LocalShellWindowMetrics.current

    LazyColumn(
        contentPadding = PaddingValues(if (metrics.isCompact) 10.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            ShellSectionCard(title = "Apparence, Thème & Fonds d'écran") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Thème sombre ShellDesk", style = MaterialTheme.typography.titleSmall)
                        Text("Interface sombre par défaut à contraste élevé", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = profile.darkTheme,
                        onCheckedChange = { viewModel.updateThemePreferences(darkTheme = it) },
                        modifier = Modifier.testTag("settings_dark_theme_switch")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text("Couleur d'accentuation", style = MaterialTheme.typography.labelMedium)
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MintAccent.entries.forEach { accent ->
                        val selected = profile.accentId == accent.id
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(accent.primary)
                                .clickable { viewModel.updateThemePreferences(accent = accent) }
                                .testTag("accent_${accent.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(Icons.Rounded.Check, contentDescription = accent.labelFr, tint = MaterialTheme.colorScheme.background)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text("Fond d'écran du bureau", style = MaterialTheme.typography.labelMedium)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WallpaperPreset.entries.forEach { wp ->
                        val selected = profile.wallpaperId == wp.id
                        Surface(
                            onClick = { viewModel.updateThemePreferences(wallpaper = wp) },
                            shape = RoundedCornerShape(ShellRadius.sm),
                            color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant,
                            border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null
                        ) {
                            Text(wp.labelFr, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp))
                        }
                    }
                }
            }
        }

        // Personalization of Desktop
        item {
            ShellSectionCard(title = "Bureau") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Afficher les éléments du dossier ~/Bureau", style = MaterialTheme.typography.titleSmall)
                        Text("Le bureau reste vierge tant que vous n'y placez pas de fichiers", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = profile.showDesktopIcons, onCheckedChange = { viewModel.updateThemePreferences(showDesktopIcons = it) })
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { viewModel.reopenFirstRunSetup() },
                    modifier = Modifier.fillMaxWidth().testTag("settings_reopen_setup_button")
                ) {
                    Text("Relancer l'assistant de configuration initiale")
                }
            }
        }

        // Workspace & Remote Stack Configuration
        item {
            ShellSectionCard(title = "Environnement de travail & Connectivité") {
                Text("Disposition du bureau", style = MaterialTheme.typography.labelMedium)
                DesktopEnvironment.entries.forEach { env ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { viewModel.updateRuntimeStack(desktop = env) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = currentDesktop == env, onClick = { viewModel.updateRuntimeStack(desktop = env) })
                        Column {
                            Text(env.label, style = MaterialTheme.typography.titleSmall)
                            Text(env.descriptionFr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text("Profil d'exécution ShellDesk (Conforme Google Play)", style = MaterialTheme.typography.labelMedium)
                ExecutionBackend.entries.forEach { backend ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { viewModel.updateRuntimeStack(backend = backend) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = currentBackend == backend, onClick = { viewModel.updateRuntimeStack(backend = backend) })
                        Column {
                            Text(backend.label, style = MaterialTheme.typography.titleSmall)
                            Text(backend.descriptionFr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        item {
            ShellSectionCard(title = "Terminal & Système") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Barre de touches virtuelles Terminal", style = MaterialTheme.typography.titleSmall)
                        Text("Affiche TAB, flèches et symboles POSIX au-dessus du clavier", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = profile.showVirtualKeys, onCheckedChange = { viewModel.updateThemePreferences(showVirtualKeys = it) })
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "ShellDesk v2.0 • Android NDK + SSH/VNC + Outils JVM",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UsersManagerApp(
    uiState: DesktopUiState,
    viewModel: DesktopViewModel
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<UserProfileEntity?>(null) }
    val metrics = LocalShellWindowMetrics.current

    Column(modifier = Modifier.fillMaxSize().padding(if (metrics.isCompact) 10.dp else 14.dp)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.padding(end = 8.dp)) {
                Text("Gestion des utilisateurs", style = MaterialTheme.typography.titleMedium)
                Text("Comptes locaux et mots de passe", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = { showCreateDialog = true }, modifier = Modifier.testTag("add_user_button")) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Ajouter")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(uiState.profiles, key = { it.id }) { profile ->
                val isCurrent = profile.id == uiState.activeProfile.id
                ShellSectionCard(accentBorder = isCurrent) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(profile.fullName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "@${profile.username} • ${if (profile.password.isEmpty()) "Sans mot de passe" else "Protégé"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { editingProfile = profile }, modifier = Modifier.testTag("edit_user_${profile.username}")) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Modifier le nom affiché")
                            }
                            if (isCurrent) {
                                ShellBadge(text = "Actif", color = MaterialTheme.colorScheme.primary)
                            } else {
                                OutlinedButton(onClick = { viewModel.switchUser(profile.id) }) {
                                    Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Ouvrir")
                                }
                                if (uiState.profiles.size > 1) {
                                    IconButton(onClick = { viewModel.deleteUser(profile.id) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Supprimer", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingProfile?.let { profile ->
        EditFullNameDialog(
            profile = profile,
            onDismiss = { editingProfile = null },
            onSave = {
                viewModel.renameFullName(profile.id, it)
                editingProfile = null
            }
        )
    }

    if (showCreateDialog) {
        var username by remember { mutableStateOf("") }
        var fullName by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        var confirmPassword by remember { mutableStateOf("") }
        var showPassword by remember { mutableStateOf(false) }
        var showConfirmPassword by remember { mutableStateOf(false) }
        val passwordsMismatch = confirmPassword.isNotEmpty() && confirmPassword != password
        val usernameProblem = ShellIdentity.validateUsername(username, uiState.profiles.map { it.username })
        val canCreate = usernameProblem == null && password == confirmPassword

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Nouveau compte ShellDesk") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(
                        value = fullName,
                        onValueChange = { fullName = it.take(ShellIdentity.MAX_FULL_NAME_LENGTH) },
                        label = { Text("Nom affiché") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    SystemUsernameField(
                        username = username,
                        onUsernameChange = { username = it },
                        error = if (username.isEmpty()) null else usernameProblem,
                        readOnly = false,
                        testTag = "new_user_username"
                    )
                    PasswordField(
                        value = password,
                        onValueChange = { password = it },
                        label = "Mot de passe (optionnel)",
                        visible = showPassword,
                        onToggleVisible = { showPassword = !showPassword },
                        testTag = "new_user_password"
                    )
                    PasswordField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it },
                        label = "Confirmer le mot de passe",
                        visible = showConfirmPassword,
                        onToggleVisible = { showConfirmPassword = !showConfirmPassword },
                        isError = passwordsMismatch,
                        errorText = "Les mots de passe ne correspondent pas",
                        testTag = "new_user_password_confirm"
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.createUser(
                            username = username,
                            fullName = fullName,
                            role = "Standard",
                            password = password,
                            avatarIndex = 0
                        )
                        showCreateDialog = false
                    },
                    enabled = canCreate
                ) { Text("Créer") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Annuler") } }
        )
    }
}

@Composable
private fun EditFullNameDialog(
    profile: UserProfileEntity,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var fullName by remember(profile.id) { mutableStateOf(profile.fullName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Modifier le compte") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it.take(ShellIdentity.MAX_FULL_NAME_LENGTH) },
                    label = { Text("Nom affiché") },
                    isError = fullName.isBlank(),
                    supportingText = { Text(if (fullName.isBlank()) "Le nom affiché ne peut pas être vide" else "Modifiable à tout moment") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("edit_fullname_input")
                )
                SystemUsernameField(
                    username = profile.username,
                    onUsernameChange = {},
                    error = null,
                    readOnly = true,
                    testTag = "edit_username_readonly"
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(fullName) }, enabled = fullName.isNotBlank()) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}

@Composable
private fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    visible: Boolean,
    onToggleVisible: () -> Unit,
    testTag: String,
    isError: Boolean = false,
    errorText: String? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = onToggleVisible) {
                Icon(
                    imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (visible) "Masquer le mot de passe" else "Afficher le mot de passe"
                )
            }
        },
        isError = isError,
        supportingText = if (isError && errorText != null) ({ Text(errorText) }) else null,
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag(testTag)
    )
}

@Composable
fun DisplayManagerApp(
    uiState: DesktopUiState,
    viewModel: DesktopViewModel
) {
    val preferred = DisplayMode.entries.firstOrNull { it.name == uiState.stackConfig.preferredDisplayMode } ?: DisplayMode.AUTO
    val metrics = LocalShellWindowMetrics.current

    LazyColumn(
        contentPadding = PaddingValues(if (metrics.isCompact) 10.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            ShellSectionCard(title = "Ergonomie & Résolution du bureau") {
                Text(
                    text = "Profil actif : ${uiState.resolvedDisplayMode.labelFr} (${uiState.availableWidthDp.toInt()} × ${uiState.availableHeightDp.toInt()} dp)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                DisplayMode.entries.forEach { mode ->
                    val icon = when (mode) {
                        DisplayMode.AUTO -> Icons.Rounded.DesktopWindows
                        DisplayMode.SMARTPHONE -> Icons.Rounded.Smartphone
                        DisplayMode.TABLET -> Icons.Rounded.TabletMac
                        DisplayMode.PC -> Icons.Rounded.DesktopWindows
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { viewModel.setDisplayMode(mode) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = preferred == mode, onClick = { viewModel.setDisplayMode(mode) })
                        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(mode.labelFr, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }

        item {
            ShellSectionCard(title = "Mise à l'échelle de l'interface") {
                Text("Facteur d'échelle : ${(uiState.activeProfile.uiScale * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = uiState.activeProfile.uiScale,
                    onValueChange = { viewModel.updateThemePreferences(uiScale = it) },
                    valueRange = 0.80f..1.25f
                )
            }
        }

        item {
            ShellSectionCard(title = "Sorties vidéo détectées (Android DisplayManager)") {
                uiState.connectedDisplays.forEach { disp ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(disp.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${disp.widthPx} × ${disp.heightPx} px • ${disp.refreshRate.toInt()} Hz",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MintMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        ShellBadge(
                            text = if (disp.isPrimary) "Principal" else "Externe",
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
