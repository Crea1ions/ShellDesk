package com.example.ui.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Minimize
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.model.DesktopEnvironment
import com.example.model.DesktopWindow
import com.example.model.WindowStateMode
import com.example.ui.components.icon
import kotlin.math.roundToInt

@Composable
fun FloatingDesktopWindowCard(
    window: DesktopWindow,
    isActive: Boolean,
    desktopEnvironment: DesktopEnvironment,
    stageWidthDp: Float,
    stageHeightDp: Float,
    onFocus: () -> Unit,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onClose: () -> Unit,
    onMoveToWorkspace: (Int) -> Unit,
    onDrag: (Float, Float) -> Unit,
    onResize: (Float, Float) -> Unit,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val isMaximized = window.stateMode == WindowStateMode.MAXIMIZED
    val cornerShape = if (isMaximized) RoundedCornerShape(0.dp) else RoundedCornerShape(14.dp)
    val borderColor = if (isActive) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    val effectiveW = window.widthDp.coerceAtMost((stageWidthDp - 4f).coerceAtLeast(220f))
    val effectiveH = window.heightDp.coerceAtMost((stageHeightDp - 4f).coerceAtLeast(140f))
    val effectiveX = window.xDp.coerceIn(0f, (stageWidthDp - effectiveW).coerceAtLeast(0f))
    val effectiveY = window.yDp.coerceIn(0f, (stageHeightDp - effectiveH).coerceAtLeast(0f))

    val containerModifier = if (isMaximized) {
        Modifier.fillMaxSize()
    } else {
        Modifier
            .offset {
                IntOffset(
                    x = with(density) { effectiveX.dp.toPx().roundToInt() },
                    y = with(density) { effectiveY.dp.toPx().roundToInt() }
                )
            }
            .width(effectiveW.dp)
            .height(effectiveH.dp)
    }

    Surface(
        modifier = containerModifier.pointerInput(window.id) {
            detectTapGestures(onPress = { onFocus() })
        },
        shape = cornerShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
        tonalElevation = if (isActive) 8.dp else 2.dp,
        shadowElevation = if (isMaximized) 0.dp else if (isActive) 18.dp else 6.dp,
        border = if (isMaximized) null else BorderStroke(1.dp, borderColor)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                WindowTitleBar(
                    window = window,
                    isActive = isActive,
                    isMaximized = isMaximized,
                    desktopEnvironment = desktopEnvironment,
                    onFocus = onFocus,
                    onMinimize = onMinimize,
                    onToggleMaximize = onToggleMaximize,
                    onClose = onClose,
                    onMoveToWorkspace = onMoveToWorkspace,
                    onDrag = onDrag
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.88f))
                ) {
                    content()
                }
            }

            if (!isMaximized) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(22.dp)
                        .pointerInput(window.id) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                val dW = with(density) { dragAmount.x.toDp().value }
                                val dH = with(density) { dragAmount.y.toDp().value }
                                onResize(dW, dH)
                            }
                        },
                    contentAlignment = Alignment.BottomEnd
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DragHandle,
                        contentDescription = "Redimensionner la fenêtre",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier
                            .padding(2.dp)
                            .size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun WindowTitleBar(
    window: DesktopWindow,
    isActive: Boolean,
    isMaximized: Boolean,
    desktopEnvironment: DesktopEnvironment,
    onFocus: () -> Unit,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onClose: () -> Unit,
    onMoveToWorkspace: (Int) -> Unit,
    onDrag: (Float, Float) -> Unit
) {
    val density = LocalDensity.current
    val headerBg = if (isActive) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    var showWsMenu by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .background(headerBg)
            .then(
                if (!isMaximized) {
                    Modifier.pointerInput(window.id) {
                        detectDragGestures(onDragStart = { onFocus() }) { change, dragAmount ->
                            change.consume()
                            val dx = with(density) { dragAmount.x.toDp().value }
                            val dy = with(density) { dragAmount.y.toDp().value }
                            onDrag(dx, dy)
                        }
                    }
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = window.appId.icon(),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(15.dp)
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = window.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (desktopEnvironment == DesktopEnvironment.XFCE_LABWC) {
                Text(
                    text = "Espace ${window.workspace}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                WindowControlButton(
                    icon = Icons.Rounded.DriveFileMove,
                    contentDescription = "Déplacer vers un bureau virtuel",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    background = MaterialTheme.colorScheme.surfaceVariant,
                    testTag = "window_ws_${window.appId.name.lowercase()}",
                    onClick = { showWsMenu = true }
                )
                DropdownMenu(expanded = showWsMenu, onDismissRequest = { showWsMenu = false }) {
                    (1..4).forEach { ws ->
                        DropdownMenuItem(
                            text = { Text("Bureau virtuel $ws" + if (ws == window.workspace) " (actuel)" else "") },
                            onClick = {
                                showWsMenu = false
                                onMoveToWorkspace(ws)
                            }
                        )
                    }
                }
            }

            WindowControlButton(
                icon = Icons.Rounded.Minimize,
                contentDescription = "Réduire",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                background = MaterialTheme.colorScheme.surfaceVariant,
                testTag = "window_minimize_${window.appId.name.lowercase()}",
                onClick = onMinimize
            )

            WindowControlButton(
                icon = if (isMaximized) Icons.Rounded.CropSquare else Icons.Rounded.OpenInFull,
                contentDescription = if (isMaximized) "Restaurer" else "Maximiser",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                background = MaterialTheme.colorScheme.surfaceVariant,
                testTag = "window_maximize_${window.appId.name.lowercase()}",
                onClick = onToggleMaximize
            )

            WindowControlButton(
                icon = Icons.Rounded.Close,
                contentDescription = "Fermer",
                tint = MaterialTheme.colorScheme.onError,
                background = MaterialTheme.colorScheme.error.copy(alpha = 0.86f),
                testTag = "window_close_${window.appId.name.lowercase()}",
                onClick = onClose
            )
        }
    }
}

@Composable
private fun WindowControlButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    background: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(34.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(background),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}
