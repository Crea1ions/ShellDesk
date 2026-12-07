package com.example.ui.desktop

import android.os.Build
import android.view.PointerIcon as AndroidPointerIcon
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.HorizontalRule
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.model.DesktopEnvironment
import com.example.model.DesktopWindow
import com.example.model.WindowStateMode
import com.example.ui.components.icon
import com.example.ui.theme.LocalShellWindowMetrics
import com.example.ui.theme.ShellElevation
import com.example.ui.theme.ShellMotion
import com.example.ui.theme.ShellRadius
import com.example.ui.theme.ShellTheme
import com.example.ui.theme.ShellWindowMetrics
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
    onResizeDirectional: (Float, Float, Float, Float) -> Unit,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val context = LocalContext.current
    val tokens = ShellTheme.tokens
    val isMaximized = window.stateMode == WindowStateMode.MAXIMIZED

    val cornerRadius by animateDpAsState(
        targetValue = if (isMaximized) 0.dp else ShellRadius.window,
        animationSpec = tween(durationMillis = ShellMotion.fastMs),
        label = "window_corner"
    )
    val shadowElevation by animateDpAsState(
        targetValue = when {
            isMaximized -> ShellElevation.none
            isActive -> ShellElevation.windowActive
            else -> ShellElevation.windowInactive
        },
        animationSpec = tween(durationMillis = ShellMotion.fastMs),
        label = "window_shadow"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
        } else {
            tokens.hairlineBorder
        },
        animationSpec = tween(durationMillis = ShellMotion.fastMs),
        label = "window_border"
    )

    val maxW = (stageWidthDp - 4f).coerceAtLeast(180f)
    val maxH = (stageHeightDp - 4f).coerceAtLeast(140f)
    val effectiveW = window.widthDp.coerceIn(window.minWidthDp.coerceAtMost(maxW), maxW)
    val effectiveH = window.heightDp.coerceIn(window.minHeightDp.coerceAtMost(maxH), maxH)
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

    val hResizeIcon = remember(context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            PointerIcon(AndroidPointerIcon.getSystemIcon(context, AndroidPointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW))
        } else PointerIcon.Default
    }
    val vResizeIcon = remember(context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            PointerIcon(AndroidPointerIcon.getSystemIcon(context, AndroidPointerIcon.TYPE_VERTICAL_DOUBLE_ARROW))
        } else PointerIcon.Default
    }
    val nwseResizeIcon = remember(context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            PointerIcon(AndroidPointerIcon.getSystemIcon(context, AndroidPointerIcon.TYPE_TOP_LEFT_DIAGONAL_DOUBLE_ARROW))
        } else PointerIcon.Default
    }
    val neswResizeIcon = remember(context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            PointerIcon(AndroidPointerIcon.getSystemIcon(context, AndroidPointerIcon.TYPE_TOP_RIGHT_DIAGONAL_DOUBLE_ARROW))
        } else PointerIcon.Default
    }

    Surface(
        modifier = Modifier
            .zIndex(window.zIndex.toFloat())
            .then(containerModifier)
            .pointerInput(window.id) {
                detectTapGestures(onPress = { onFocus() })
            }
            .testTag("window_card_${window.appId.name.lowercase()}"),
        shape = RoundedCornerShape(cornerRadius),
        color = tokens.windowSurface,
        tonalElevation = if (isActive) 6.dp else 1.dp,
        shadowElevation = shadowElevation,
        border = if (isMaximized) null else BorderStroke(0.85.dp, borderColor)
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
                HorizontalDivider(thickness = 0.75.dp, color = tokens.hairlineBorder)
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(tokens.windowBodyBackground)
                ) {
                    val bodyMetrics = ShellWindowMetrics(
                        windowId = window.id,
                        widthDp = maxWidth.value,
                        heightDp = maxHeight.value,
                        isMaximized = isMaximized,
                        isFocused = isActive
                    )
                    CompositionLocalProvider(LocalShellWindowMetrics provides bodyMetrics) {
                        content()
                    }
                }
            }

            if (!isMaximized) {
                val edgeThickness = 8.dp
                val cornerSize = 18.dp

                // Top edge
                ResizeHandleZone(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = cornerSize)
                        .height(edgeThickness)
                        .pointerHoverIcon(vResizeIcon),
                    windowId = window.id,
                    onFocus = onFocus
                ) { _, dy -> onResizeDirectional(0f, dy, 0f, 0f) }

                // Bottom edge
                ResizeHandleZone(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = cornerSize)
                        .height(edgeThickness)
                        .pointerHoverIcon(vResizeIcon),
                    windowId = window.id,
                    onFocus = onFocus
                ) { _, dy -> onResizeDirectional(0f, 0f, 0f, dy) }

                // Left edge
                ResizeHandleZone(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .padding(vertical = cornerSize)
                        .width(edgeThickness)
                        .pointerHoverIcon(hResizeIcon),
                    windowId = window.id,
                    onFocus = onFocus
                ) { dx, _ -> onResizeDirectional(dx, 0f, 0f, 0f) }

                // Right edge
                ResizeHandleZone(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .padding(vertical = cornerSize)
                        .width(edgeThickness)
                        .pointerHoverIcon(hResizeIcon),
                    windowId = window.id,
                    onFocus = onFocus
                ) { dx, _ -> onResizeDirectional(0f, 0f, dx, 0f) }

                // Top-Left corner
                ResizeHandleZone(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .size(cornerSize)
                        .pointerHoverIcon(nwseResizeIcon),
                    windowId = window.id,
                    onFocus = onFocus
                ) { dx, dy -> onResizeDirectional(dx, dy, 0f, 0f) }

                // Top-Right corner
                ResizeHandleZone(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(cornerSize)
                        .pointerHoverIcon(neswResizeIcon),
                    windowId = window.id,
                    onFocus = onFocus
                ) { dx, dy -> onResizeDirectional(0f, dy, dx, 0f) }

                // Bottom-Left corner
                ResizeHandleZone(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .size(cornerSize)
                        .pointerHoverIcon(neswResizeIcon),
                    windowId = window.id,
                    onFocus = onFocus
                ) { dx, dy -> onResizeDirectional(dx, 0f, 0f, dy) }

                // Bottom-Right corner
                ResizeHandleZone(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(22.dp)
                        .pointerHoverIcon(nwseResizeIcon),
                    windowId = window.id,
                    onFocus = onFocus
                ) { dx, dy -> onResizeDirectional(0f, 0f, dx, dy) }
            }
        }
    }
}

@Composable
private fun ResizeHandleZone(
    modifier: Modifier,
    windowId: String,
    onFocus: () -> Unit,
    onDeltaDp: (Float, Float) -> Unit
) {
    val density = LocalDensity.current
    Box(
        modifier = modifier.pointerInput(windowId) {
            detectDragGestures(onDragStart = { onFocus() }) { change, dragAmount ->
                change.consume()
                val dx = with(density) { dragAmount.x.toDp().value }
                val dy = with(density) { dragAmount.y.toDp().value }
                onDeltaDp(dx, dy)
            }
        }
    )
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
    val tokens = ShellTheme.tokens
    val headerBg by animateColorAsState(
        targetValue = if (isActive) tokens.windowTitleBarActive else tokens.windowTitleBarInactive,
        animationSpec = tween(durationMillis = ShellMotion.fastMs),
        label = "titlebar_bg"
    )
    var showWsMenu by remember { mutableStateOf(false) }

    val controlsHoverSource = remember { MutableInteractionSource() }
    val controlsHovered by controlsHoverSource.collectIsHoveredAsState()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .background(headerBg)
            .pointerInput(window.id, isMaximized) {
                detectTapGestures(
                    onPress = { onFocus() },
                    onDoubleTap = { onToggleMaximize() }
                )
            }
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
        // Left: macOS-inspired Traffic Light Controls (Close / Minimize / Maximize-Restore)
        Row(
            modifier = Modifier.hoverable(controlsHoverSource),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TrafficLightButton(
                dotColor = if (isActive || controlsHovered) tokens.trafficClose else tokens.trafficInactive,
                glyph = Icons.Rounded.Close,
                glyphVisible = controlsHovered || isActive,
                contentDescription = "Fermer",
                testTag = "window_close_${window.appId.name.lowercase()}",
                onClick = onClose
            )
            TrafficLightButton(
                dotColor = if (isActive || controlsHovered) tokens.trafficMinimize else tokens.trafficInactive,
                glyph = Icons.Rounded.HorizontalRule,
                glyphVisible = controlsHovered,
                contentDescription = "Réduire",
                testTag = "window_minimize_${window.appId.name.lowercase()}",
                onClick = onMinimize
            )
            TrafficLightButton(
                dotColor = if (isActive || controlsHovered) tokens.trafficMaximize else tokens.trafficInactive,
                glyph = if (isMaximized) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                glyphVisible = controlsHovered,
                contentDescription = if (isMaximized) "Restaurer" else "Maximiser",
                testTag = "window_maximize_${window.appId.name.lowercase()}",
                onClick = onToggleMaximize
            )
        }

        // Center: App icon + centered title
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = window.appId.icon(),
                contentDescription = null,
                tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = window.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                color = if (isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (desktopEnvironment == DesktopEnvironment.XFCE_LABWC) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "E${window.workspace}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Right: Discreet workspace mover (balanced width with left controls)
        Box(
            modifier = Modifier.width(56.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable { showWsMenu = true }
                    .testTag("window_ws_${window.appId.name.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.DriveFileMove,
                    contentDescription = "Déplacer vers un bureau virtuel",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (isActive) 0.85f else 0.55f),
                    modifier = Modifier.size(15.dp)
                )
            }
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
    }
}

@Composable
private fun TrafficLightButton(
    dotColor: Color,
    glyph: ImageVector,
    glyphVisible: Boolean,
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit
) {
    val animatedColor by animateColorAsState(
        targetValue = dotColor,
        animationSpec = tween(durationMillis = ShellMotion.fastMs),
        label = "traffic_dot"
    )
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(13.dp)
                .clip(CircleShape)
                .background(animatedColor),
            contentAlignment = Alignment.Center
        ) {
            if (glyphVisible) {
                Icon(
                    imageVector = glyph,
                    contentDescription = contentDescription,
                    tint = Color(0xFF1A1A1A).copy(alpha = 0.78f),
                    modifier = Modifier.size(9.dp)
                )
            }
        }
    }
}
