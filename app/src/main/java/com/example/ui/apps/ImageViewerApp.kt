package com.example.ui.apps

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.DesktopWindow
import com.example.ui.components.ShellToolbarAction
import com.example.ui.components.ShellWindowToolbar
import com.example.ui.theme.MintMonoFontFamily
import com.example.ui.theme.ShellTheme
import com.example.ui.viewmodel.DesktopUiState
import com.example.ui.viewmodel.DesktopViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

private const val MAX_DECODED_SIDE_PX = 2048
private const val MIN_ZOOM = 1f
private const val MAX_ZOOM = 8f

private sealed interface ViewerImage {
    data object None : ViewerImage
    data class Loaded(val bitmap: Bitmap, val widthPx: Int, val heightPx: Int, val sizeBytes: Long) : ViewerImage
    data class Failed(val message: String) : ViewerImage
}

/** Read-only image viewer: opens PNG/JPG/WEBP/BMP from the Linux workspace, with zoom and pan. */
@Composable
fun ImageViewerApp(
    window: DesktopWindow,
    uiState: DesktopUiState,
    viewModel: DesktopViewModel
) {
    val tokens = ShellTheme.tokens
    var image by remember { mutableStateOf<ViewerImage>(ViewerImage.None) }
    var zoom by remember { mutableFloatStateOf(MIN_ZOOM) }
    var pan by remember { mutableStateOf(Offset.Zero) }

    fun resetView() {
        zoom = MIN_ZOOM
        pan = Offset.Zero
    }

    LaunchedEffect(window.targetPath, window.openRequestId) {
        val path = window.targetPath
        resetView()
        if (path.isNullOrBlank()) {
            image = ViewerImage.None
            return@LaunchedEffect
        }
        val file = viewModel.repository.resolvePhysicalFile(path)
        image = withContext(Dispatchers.IO) {
            if (file == null || !file.isFile) return@withContext ViewerImage.Failed("Image introuvable : $path")
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return@withContext ViewerImage.Failed("Format d'image non supporté : ${file.name}")
            }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_DECODED_SIDE_PX) sample *= 2
            val decoded = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return@withContext ViewerImage.Failed("Impossible de lire l'image : ${file.name}")
            ViewerImage.Loaded(decoded, bounds.outWidth, bounds.outHeight, file.length())
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(tokens.codeSurface)) {
        ShellWindowToolbar(
            centerContent = {
                Text(
                    text = window.targetPath?.substringAfterLast('/') ?: "Aucune image",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            },
            actions = listOf(
                ShellToolbarAction(
                    icon = Icons.Rounded.ZoomOut,
                    label = "Zoom arrière",
                    onClick = { zoom = (zoom / 1.5f).coerceAtLeast(MIN_ZOOM); if (zoom == MIN_ZOOM) pan = Offset.Zero },
                    enabled = image is ViewerImage.Loaded && zoom > MIN_ZOOM,
                    testTag = "viewer_zoom_out",
                    showInCompact = true
                ),
                ShellToolbarAction(
                    icon = Icons.Rounded.ZoomIn,
                    label = "Zoom avant",
                    onClick = { zoom = (zoom * 1.5f).coerceAtMost(MAX_ZOOM) },
                    enabled = image is ViewerImage.Loaded && zoom < MAX_ZOOM,
                    testTag = "viewer_zoom_in",
                    showInCompact = true
                ),
                ShellToolbarAction(
                    icon = Icons.Rounded.FitScreen,
                    label = "Ajuster à la fenêtre",
                    onClick = { resetView() },
                    enabled = image is ViewerImage.Loaded && (zoom != MIN_ZOOM || pan != Offset.Zero),
                    testTag = "viewer_fit",
                    showInCompact = false
                )
            )
        )

        Box(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            when (val current = image) {
                ViewerImage.None -> ViewerMessage("Aucune image ouverte", "Ouvrez une image depuis le gestionnaire de fichiers.")
                is ViewerImage.Failed -> ViewerMessage("Impossible d'afficher l'image", current.message)
                is ViewerImage.Loaded -> Image(
                    bitmap = current.bitmap.asImageBitmap(),
                    contentDescription = window.targetPath,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTransformGestures { _, panChange, zoomChange, _ ->
                                zoom = (zoom * zoomChange).coerceIn(MIN_ZOOM, MAX_ZOOM)
                                pan = if (zoom == MIN_ZOOM) Offset.Zero else pan + panChange
                            }
                        }
                        .graphicsLayer(
                            scaleX = zoom,
                            scaleY = zoom,
                            translationX = pan.x,
                            translationY = pan.y
                        )
                        .testTag("viewer_image")
                )
            }
        }

        HorizontalDivider(thickness = 0.75.dp, color = tokens.hairlineBorder)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(tokens.toolbarSurface)
                .padding(horizontal = 12.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val loaded = image as? ViewerImage.Loaded
            Text(
                text = loaded?.let { "${it.widthPx} × ${it.heightPx} px • ${formatSize(it.sizeBytes)}" } ?: "—",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Lecture seule • ${(zoom * 100).toInt()} %",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun ViewerMessage(title: String, detail: String) {
    Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = ShellTheme.tokens.codeText)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = ShellTheme.tokens.codeMutedText)
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1_048_576 -> String.format(Locale.US, "%.1f Mo", bytes / 1_048_576.0)
    bytes >= 1024 -> String.format(Locale.US, "%.0f Ko", bytes / 1024.0)
    else -> "$bytes o"
}
