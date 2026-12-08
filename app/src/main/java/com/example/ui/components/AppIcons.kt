package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.IntegrationInstructions
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.model.MintAppId

fun MintAppId.icon(): ImageVector = when (this) {
    MintAppId.TERMINAL -> Icons.Rounded.Terminal
    MintAppId.FILES -> Icons.Rounded.Folder
    MintAppId.EDITOR -> Icons.Rounded.EditNote
    MintAppId.CODE_IDE -> Icons.Rounded.IntegrationInstructions
    MintAppId.IMAGE_VIEWER -> Icons.Rounded.Image
    MintAppId.OLLAMA_CODEX -> Icons.Rounded.Hub
    MintAppId.REMOTE_DESKTOP -> Icons.Rounded.CastConnected
    MintAppId.BROWSER -> Icons.Rounded.Public
    MintAppId.SOFTWARE -> Icons.Rounded.ShoppingBag
    MintAppId.UPDATES -> Icons.Rounded.SystemUpdateAlt
    MintAppId.MONITOR -> Icons.Rounded.MonitorHeart
    MintAppId.ADMIN -> Icons.Rounded.AdminPanelSettings
    MintAppId.SETTINGS -> Icons.Rounded.Settings
    MintAppId.USERS -> Icons.Rounded.ManageAccounts
    MintAppId.DISPLAY -> Icons.Rounded.DesktopWindows
}

fun MintAppId.badgeColor(primaryAccent: Color): Color = when (this) {
    MintAppId.TERMINAL -> Color(0xFF20252B)
    MintAppId.FILES -> primaryAccent
    MintAppId.EDITOR -> Color(0xFF4EA8DE)
    MintAppId.CODE_IDE -> Color(0xFF007ACC)
    MintAppId.IMAGE_VIEWER -> Color(0xFF7C4D3A)
    MintAppId.OLLAMA_CODEX -> Color(0xFF10A37F)
    MintAppId.REMOTE_DESKTOP -> Color(0xFF0EA5E9)
    MintAppId.BROWSER -> Color(0xFFE76F51)
    MintAppId.SOFTWARE -> Color(0xFF5EA529)
    MintAppId.UPDATES -> Color(0xFF2EC4B6)
    MintAppId.MONITOR -> Color(0xFF38B2AC)
    MintAppId.ADMIN -> Color(0xFF6366F1)
    MintAppId.SETTINGS -> Color(0xFF64748B)
    MintAppId.USERS -> Color(0xFFF4A261)
    MintAppId.DISPLAY -> Color(0xFF8B7EE8)
}

fun packageCategoryIcon(category: String): ImageVector = when (category) {
    "Développement", "devel", "python", "vcs" -> Icons.Rounded.Code
    "Graphisme", "graphics" -> Icons.Rounded.Brush
    "Internet", "Communication", "web", "net" -> Icons.Rounded.Public
    "Bureautique", "editors" -> Icons.Rounded.EditNote
    "Système", "admin", "utils" -> Icons.Rounded.Settings
    else -> Icons.Rounded.ShoppingBag
}
