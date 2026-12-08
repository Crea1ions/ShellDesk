package com.example.ui.desktop

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.MintAccent
import com.example.model.PanelPosition
import com.example.model.WallpaperPreset
import com.example.data.runtime.ShellIdentity
import com.example.ui.components.SystemUsernameField
import com.example.ui.viewmodel.DesktopUiState

@Composable
fun FirstRunSetupOverlay(
    uiState: DesktopUiState,
    onPreviewTheme: (darkTheme: Boolean, accent: MintAccent, wallpaper: WallpaperPreset, uiScale: Float) -> Unit,
    onFinishSetup: (
        username: String,
        fullName: String,
        darkTheme: Boolean,
        accent: MintAccent,
        wallpaper: WallpaperPreset,
        panelPosition: PanelPosition,
        showSidebarByDefault: Boolean,
        uiScale: Float
    ) -> Unit,
    onSkip: () -> Unit
) {
    var step by remember { mutableIntStateOf(0) }
    var fullName by remember(uiState.activeProfile.id) { mutableStateOf(uiState.activeProfile.fullName) }
    // Editable only while no profile exists; read-only when the wizard is reopened afterwards.
    val usernameEditable = uiState.needsProfileSetup
    var username by remember(usernameEditable) {
        mutableStateOf(if (usernameEditable) "" else uiState.activeProfile.username)
    }
    var usernameTouched by remember { mutableStateOf(false) }
    val usernameProblem = if (usernameEditable) ShellIdentity.validateUsername(username) else null
    var darkTheme by remember(uiState.activeProfile.id) { mutableStateOf(uiState.activeProfile.darkTheme) }
    var selectedAccent by remember(uiState.activeProfile.id) {
        mutableStateOf(MintAccent.entries.firstOrNull { it.id == uiState.activeProfile.accentId } ?: MintAccent.MINT_GREEN)
    }
    var selectedWallpaper by remember(uiState.activeProfile.id) {
        mutableStateOf(WallpaperPreset.entries.firstOrNull { it.id == uiState.activeProfile.wallpaperId } ?: WallpaperPreset.MINT_SILK_DARK)
    }
    var panelPosition by remember(uiState.activeProfile.id) {
        mutableStateOf(PanelPosition.entries.firstOrNull { it.id == uiState.activeProfile.panelPosition } ?: PanelPosition.TOP)
    }
    var showSidebar by remember(uiState.stackConfig.id) { mutableStateOf(uiState.stackConfig.showSidebarByDefault) }
    var uiScale by remember(uiState.activeProfile.id) { mutableFloatStateOf(uiState.activeProfile.uiScale) }

    BackHandler(enabled = step > 0) {
        step -= 1
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            tonalElevation = 12.dp,
            shadowElevation = 24.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 22.dp, vertical = 20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Header & Progress Dots
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = when (step) {
                                        0 -> Icons.Rounded.AutoAwesome
                                        1 -> Icons.Rounded.Palette
                                        2 -> Icons.Rounded.ViewSidebar
                                        else -> Icons.Rounded.DesktopWindows
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Configuration ShellDesk",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Étape ${step + 1} sur 4",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    TextButton(
                        onClick = onSkip,
                        modifier = Modifier.testTag("setup_skip_button")
                    ) {
                        Text("Passer")
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Clean segmented step indicator
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    (0..3).forEach { idx ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(
                                    if (idx <= step) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                AnimatedContent(
                    targetState = step,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "setup_step_content"
                ) { currentStep ->
                    when (currentStep) {
                        0 -> SetupWelcomeAndProfileStep(
                            fullName = fullName,
                            username = username,
                            usernameEditable = usernameEditable,
                            usernameError = if (usernameTouched || username.isNotEmpty()) usernameProblem else null,
                            onNameChange = { fullName = it.take(ShellIdentity.MAX_FULL_NAME_LENGTH) },
                            onUsernameChange = {
                                usernameTouched = true
                                username = it
                            }
                        )
                        1 -> SetupAppearanceStep(
                            darkTheme = darkTheme,
                            selectedAccent = selectedAccent,
                            selectedWallpaper = selectedWallpaper,
                            onDarkThemeChange = {
                                darkTheme = it
                                onPreviewTheme(it, selectedAccent, selectedWallpaper, uiScale)
                            },
                            onAccentSelect = {
                                selectedAccent = it
                                onPreviewTheme(darkTheme, it, selectedWallpaper, uiScale)
                            },
                            onWallpaperSelect = {
                                selectedWallpaper = it
                                onPreviewTheme(darkTheme, selectedAccent, it, uiScale)
                            }
                        )
                        2 -> SetupWorkspaceStep(
                            showSidebar = showSidebar,
                            panelPosition = panelPosition,
                            uiScale = uiScale,
                            onShowSidebarChange = { showSidebar = it },
                            onPanelPositionChange = { panelPosition = it },
                            onUiScaleChange = {
                                uiScale = it
                                onPreviewTheme(darkTheme, selectedAccent, selectedWallpaper, it)
                            }
                        )
                        else -> SetupReadySummaryStep(
                            fullName = fullName.ifBlank { uiState.activeProfile.fullName },
                            username = username,
                            darkTheme = darkTheme,
                            accent = selectedAccent,
                            wallpaper = selectedWallpaper,
                            showSidebar = showSidebar,
                            panelPosition = panelPosition
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(14.dp))

                // Footer Navigation
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (step > 0) {
                        OutlinedButton(
                            onClick = { step -= 1 },
                            modifier = Modifier.height(48.dp).testTag("setup_prev_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Précédent")
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    if (step < 3) {
                        Button(
                            onClick = {
                                usernameTouched = true
                                step += 1
                            },
                            enabled = step != 0 || usernameProblem == null,
                            modifier = Modifier.height(48.dp).testTag("setup_next_button")
                        ) {
                            Text("Continuer")
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    } else {
                        Button(
                            onClick = {
                                onFinishSetup(
                                    username,
                                    fullName,
                                    darkTheme,
                                    selectedAccent,
                                    selectedWallpaper,
                                    panelPosition,
                                    showSidebar,
                                    uiScale
                                )
                            },
                            enabled = usernameProblem == null,
                            modifier = Modifier.height(48.dp).testTag("setup_finish_button")
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Accéder au bureau")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupWelcomeAndProfileStep(
    fullName: String,
    username: String,
    usernameEditable: Boolean,
    usernameError: ShellIdentity.UsernameError?,
    onNameChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "Bienvenue dans votre espace de travail",
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            text = "Personnalisez votre environnement en quelques instants. Vous pourrez ajuster tous ces réglages à tout moment depuis les Paramètres.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedTextField(
            value = fullName,
            onValueChange = onNameChange,
            label = { Text("Nom affiché") },
            leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
            supportingText = { Text("Libre et modifiable à tout moment") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("setup_fullname_input")
        )

        SystemUsernameField(
            username = username,
            onUsernameChange = onUsernameChange,
            error = usernameError,
            readOnly = !usernameEditable,
            testTag = "setup_username_input"
        )

        SetupFeatureRow(
            icon = Icons.Rounded.DesktopWindows,
            title = "Bureau vierge & modulable",
            subtitle = "Un espace épuré sans raccourcis imposés, organisé selon vos habitudes."
        )
        SetupFeatureRow(
            icon = Icons.Rounded.FolderOpen,
            title = "Gestionnaire de fichiers complet",
            subtitle = "Clic droit souris ou appui long tactile pour renommer, copier, déplacer et archiver."
        )
        SetupFeatureRow(
            icon = Icons.Rounded.Terminal,
            title = "Outils de développement intégrés",
            subtitle = "Terminal shell, éditeur de code, bureau distant SSH/VNC et assistant IA local."
        )
    }
}

@Composable
private fun SetupAppearanceStep(
    darkTheme: Boolean,
    selectedAccent: MintAccent,
    selectedWallpaper: WallpaperPreset,
    onDarkThemeChange: (Boolean) -> Unit,
    onAccentSelect: (MintAccent) -> Unit,
    onWallpaperSelect: (WallpaperPreset) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Apparence et atmosphère", style = MaterialTheme.typography.headlineSmall)
        Text(
            text = "Choisissez le style visuel qui correspond le mieux à votre confort de lecture.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ThemeModeCard(
                label = "Mode sombre",
                icon = Icons.Rounded.DarkMode,
                selected = darkTheme,
                onClick = { onDarkThemeChange(true) },
                modifier = Modifier.weight(1f).testTag("setup_theme_dark")
            )
            ThemeModeCard(
                label = "Mode clair",
                icon = Icons.Rounded.LightMode,
                selected = !darkTheme,
                onClick = { onDarkThemeChange(false) },
                modifier = Modifier.weight(1f).testTag("setup_theme_light")
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Couleur d'accentuation", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MintAccent.entries.forEach { accent ->
                    val selected = accent == selectedAccent
                    Surface(
                        onClick = { onAccentSelect(accent) },
                        shape = CircleShape,
                        color = accent.primary,
                        border = if (selected) BorderStroke(2.5.dp, MaterialTheme.colorScheme.onSurface) else null,
                        modifier = Modifier.size(44.dp).testTag("setup_accent_${accent.id}")
                    ) {
                        if (selected) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Check, contentDescription = accent.labelFr, tint = Color(0xFF0E1807))
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Fond d'écran", style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WallpaperPreset.entries.forEach { wp ->
                    val selected = wp == selectedWallpaper
                    Surface(
                        onClick = { onWallpaperSelect(wp) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                            Text(
                                text = wp.labelFr,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupWorkspaceStep(
    showSidebar: Boolean,
    panelPosition: PanelPosition,
    uiScale: Float,
    onShowSidebarChange: (Boolean) -> Unit,
    onPanelPositionChange: (PanelPosition) -> Unit,
    onUiScaleChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Organisation du bureau", style = MaterialTheme.typography.headlineSmall)
        Text(
            text = "Ajustez la disposition des barres de navigation et la densité de l'affichage.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text("Barre latérale fixe", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Affiche les bureaux (1 à 4), vos onglets ouverts, vos raccourcis Lanceur et le bouton Menu tout en bas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Confort d'affichage", style = MaterialTheme.typography.titleSmall)
                Text(
                    "${(uiScale * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Slider(
                value = uiScale,
                onValueChange = onUiScaleChange,
                valueRange = 0.85f..1.20f
            )
        }
    }
}

@Composable
private fun SetupReadySummaryStep(
    fullName: String,
    username: String,
    darkTheme: Boolean,
    accent: MintAccent,
    wallpaper: WallpaperPreset,
    showSidebar: Boolean,
    panelPosition: PanelPosition
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Votre environnement est prêt", style = MaterialTheme.typography.headlineSmall)
        Text(
            text = "Voici un aperçu de votre configuration. Le bureau reste vierge par défaut pour vous laisser une page blanche propre.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SummaryLine("Session", fullName)
                SummaryLine("Identifiant", ShellIdentity.promptLabel(username))
                SummaryLine("Thème", if (darkTheme) "Sombre (${accent.labelFr})" else "Clair (${accent.labelFr})")
                SummaryLine("Fond d'écran", wallpaper.labelFr)
                SummaryLine("Barre latérale", "Fixe (bureaux 1–4, onglets, lanceur & Menu)")
                SummaryLine("Bureau initial", "Vierge et minimaliste")
            }
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ThemeModeCard(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier.height(64.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun SetupFeatureRow(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
