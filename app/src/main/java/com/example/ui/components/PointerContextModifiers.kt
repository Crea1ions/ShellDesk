package com.example.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * Unified mouse right-click and touch long-press trigger for desktop/file-manager interactions.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.desktopContextClickable(
    onClick: () -> Unit,
    onContextMenu: () -> Unit
): Modifier = composed {
    val haptics = LocalHapticFeedback.current
    val currentOnContextMenu by rememberUpdatedState(onContextMenu)
    this
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                        event.changes.forEach { it.consume() }
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        currentOnContextMenu()
                    }
                }
            }
        }
        .combinedClickable(
            onClick = onClick,
            onLongClick = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                currentOnContextMenu()
            }
        )
}
