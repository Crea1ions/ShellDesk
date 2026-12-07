package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalShellWindowMetrics
import com.example.ui.theme.MintMonoFontFamily
import com.example.ui.theme.ShellMotion
import com.example.ui.theme.ShellRadius
import com.example.ui.theme.ShellTheme

data class ShellToolbarAction(
    val icon: ImageVector,
    val label: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val highlighted: Boolean = false,
    val tint: Color? = null,
    val testTag: String? = null,
    val showInCompact: Boolean = false
)

@Composable
fun ShellIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    tint: Color? = null
) {
    val effectiveTint = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f)
        tint != null -> tint
        highlighted -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = modifier
            .size(32.dp)
            .clip(RoundedCornerShape(ShellRadius.sm))
            .background(
                if (highlighted && enabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                else Color.Transparent
            )
            .then(
                if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick)
                else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = effectiveTint,
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * Responsive window toolbar: keeps primary actions visible and automatically collapses
 * secondary actions into an overflow menu when window width is COMPACT (< 420dp).
 */
@Composable
fun ShellWindowToolbar(
    modifier: Modifier = Modifier,
    leadingContent: @Composable RowScope.() -> Unit = {},
    centerContent: @Composable RowScope.() -> Unit = {},
    actions: List<ShellToolbarAction> = emptyList()
) {
    val tokens = ShellTheme.tokens
    val metrics = LocalShellWindowMetrics.current
    var overflowExpanded by remember { mutableStateOf(false) }

    val inlineActions = if (metrics.isCompact) {
        actions.filter { it.showInCompact }
    } else {
        actions
    }
    val overflowActions = if (metrics.isCompact) {
        actions.filterNot { it.showInCompact }
    } else {
        emptyList()
    }

    Column(modifier = modifier.fillMaxWidth().background(tokens.toolbarSurface)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            leadingContent()
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                centerContent()
            }
            inlineActions.forEach { action ->
                ShellIconButton(
                    icon = action.icon,
                    contentDescription = action.label,
                    onClick = action.onClick,
                    enabled = action.enabled,
                    highlighted = action.highlighted,
                    tint = action.tint,
                    modifier = if (action.testTag != null) Modifier.testTag(action.testTag) else Modifier
                )
            }
            if (overflowActions.isNotEmpty()) {
                Box {
                    ShellIconButton(
                        icon = Icons.Rounded.MoreVert,
                        contentDescription = "Plus d'actions",
                        onClick = { overflowExpanded = true },
                        modifier = Modifier.testTag("toolbar_overflow_button")
                    )
                    DropdownMenu(
                        expanded = overflowExpanded,
                        onDismissRequest = { overflowExpanded = false }
                    ) {
                        overflowActions.forEach { action ->
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = action.icon,
                                        contentDescription = null,
                                        tint = action.tint ?: MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                text = { Text(action.label) },
                                enabled = action.enabled,
                                onClick = {
                                    overflowExpanded = false
                                    action.onClick()
                                },
                                modifier = if (action.testTag != null) Modifier.testTag(action.testTag) else Modifier
                            )
                        }
                    }
                }
            }
        }
        HorizontalDivider(thickness = 0.75.dp, color = tokens.hairlineBorder)
    }
}

@Composable
fun ShellSectionCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    accentBorder: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val tokens = ShellTheme.tokens
    val metrics = LocalShellWindowMetrics.current
    val pad = if (metrics.isCompact) 11.dp else 14.dp

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ShellRadius.md),
        color = tokens.cardSurface,
        border = if (accentBorder) ShellTheme.accentBorder() else ShellTheme.hairlineBorder()
    ) {
        Column(modifier = Modifier.padding(pad)) {
            if (title != null || trailing != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        if (title != null) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (subtitle != null) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (trailing != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        trailing()
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
            content()
        }
    }
}

/**
 * macOS-inspired segmented tab bar with adaptive horizontal scroll on tight widths.
 */
@Composable
fun ShellSegmentedTabs(
    tabs: List<Pair<String, ImageVector?>>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String? = null
) {
    val tokens = ShellTheme.tokens
    val metrics = LocalShellWindowMetrics.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = tokens.toolbarSurface
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEachIndexed { idx, (label, icon) ->
                    val selected = idx == selectedIndex
                    val bgColor by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        animationSpec = tween(durationMillis = ShellMotion.fastMs),
                        label = "seg_tab_bg"
                    )
                    val borderColor = if (selected) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.50f)
                    } else {
                        tokens.hairlineBorder
                    }
                    val contentColor = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    Surface(
                        onClick = { onSelect(idx) },
                        shape = RoundedCornerShape(ShellRadius.sm),
                        color = bgColor,
                        border = BorderStroke(0.75.dp, borderColor),
                        modifier = Modifier
                            .pointerHoverIcon(PointerIcon.Hand)
                            .then(
                                if (testTagPrefix != null) Modifier.testTag("${testTagPrefix}_$idx") else Modifier
                            )
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                horizontal = if (metrics.isCompact) 9.dp else 11.dp,
                                vertical = 6.dp
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            if (icon != null) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = contentColor,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = contentColor,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 0.75.dp, color = tokens.hairlineBorder)
        }
    }
}

@Composable
fun ShellBadge(
    text: String,
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(ShellRadius.xs),
        color = color.copy(alpha = 0.15f),
        border = BorderStroke(0.5.dp, color.copy(alpha = 0.30f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun ShellStatusBanner(
    icon: ImageVector,
    text: String,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ShellRadius.sm),
        color = accentColor.copy(alpha = 0.12f),
        border = BorderStroke(0.75.dp, accentColor.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(17.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (trailing != null) {
                Spacer(modifier = Modifier.width(8.dp))
                trailing()
            }
        }
    }
}

@Composable
fun ShellEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(
                shape = RoundedCornerShape(ShellRadius.lg),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
            if (subtitle != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Button(onClick = onAction) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
fun ShellInfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val metrics = LocalShellWindowMetrics.current
    if (metrics.isCompact && value.length > 20) {
        Column(modifier = modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MintMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    } else {
        Row(
            modifier = modifier.fillMaxWidth().padding(vertical = 3.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 10.dp)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MintMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
    }
}
