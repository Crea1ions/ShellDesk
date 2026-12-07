package com.example.ui.apps

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Create
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.model.DesktopWindow
import com.example.model.LinuxFileNode
import com.example.ui.components.ShellToolbarAction
import com.example.ui.components.ShellWindowToolbar
import com.example.ui.theme.LocalShellWindowMetrics
import com.example.ui.theme.MintMonoFontFamily
import com.example.ui.theme.ShellRadius
import com.example.ui.theme.ShellTheme
import com.example.ui.viewmodel.DesktopUiState
import com.example.ui.viewmodel.DesktopViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

private enum class GimpTool(val label: String) {
    BRUSH("Pinceau"),
    ERASER("Gomme"),
    LINE("Ligne"),
    RECT("Rectangle"),
    CIRCLE("Cercle"),
    TEXT("Texte")
}

@Composable
fun ImageEditorApp(
    window: DesktopWindow,
    uiState: DesktopUiState,
    viewModel: DesktopViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rootfs = viewModel.repository.rootfs
    val imagesDirVirtual = "/home/${uiState.activeProfile.username}/Images"

    fun createBlankBitmap(w: Int = 800, h: Int = 600, bgColor: Int = android.graphics.Color.WHITE): Bitmap {
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            AndroidCanvas(this).drawColor(bgColor)
        }
    }

    var currentBitmap by remember { mutableStateOf(createBlankBitmap()) }
    var bitmapVersion by remember { mutableIntStateOf(0) }
    val undoStack = remember { mutableStateListOf<Bitmap>() }
    var currentFilePath by remember { mutableStateOf("$imagesDirVirtual/creation_mint.png") }

    var activeTool by remember { mutableStateOf(GimpTool.BRUSH) }
    var brushSizePx by remember { mutableFloatStateOf(10f) }
    var selectedColor by remember { mutableStateOf(Color(0xFF87CF3E)) }
    var canvasViewportSize by remember { mutableStateOf(IntSize(1, 1)) }

    // Live drag preview points in bitmap coords
    var dragStartBmp by remember { mutableStateOf<Offset?>(null) }
    var dragEndBmp by remember { mutableStateOf<Offset?>(null) }
    var lastBrushBmp by remember { mutableStateOf<Offset?>(null) }

    var showFiltersMenu by remember { mutableStateOf(false) }
    var showOpenDialog by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var showTextStampDialog by remember { mutableStateOf(false) }
    var pendingTextPos by remember { mutableStateOf(Offset(100f, 100f)) }
    var imageFilesInHome by remember { mutableStateOf<List<LinuxFileNode>>(emptyList()) }

    fun pushUndoSnapshot() {
        val snap = currentBitmap.copy(Bitmap.Config.ARGB_8888, false)
        undoStack += snap
        if (undoStack.size > 10) {
            undoStack.removeAt(0)
        }
    }

    fun applyBitmapChange(next: Bitmap) {
        currentBitmap = next
        bitmapVersion++
    }

    fun loadBitmapFromFile(vPath: String) {
        scope.launch {
            val file = viewModel.repository.resolvePhysicalFile(vPath)
            if (file == null || !file.exists()) {
                viewModel.showSnackbar("Image introuvable : $vPath")
                return@launch
            }
            val decoded = withContext(Dispatchers.IO) {
                BitmapFactory.decodeFile(file.absolutePath)?.copy(Bitmap.Config.ARGB_8888, true)
            }
            if (decoded != null) {
                pushUndoSnapshot()
                currentFilePath = vPath
                applyBitmapChange(decoded)
                viewModel.showSnackbar("Image ouverte : ${file.name}")
            } else {
                viewModel.showSnackbar("Format d'image non supporté : ${file.name}")
            }
        }
    }

    // Play-compliant zero-permission Android Photo Picker
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val imported = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val opts = BitmapFactory.Options().apply { inMutable = true }
                        BitmapFactory.decodeStream(stream, null, opts)?.let { bmp ->
                            val maxDim = 1400
                            val scale = min(1f, maxDim.toFloat() / max(bmp.width, bmp.height).toFloat())
                            val finalBmp = if (scale < 0.99f) {
                                Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true)
                            } else bmp
                            finalBmp.copy(Bitmap.Config.ARGB_8888, true)
                        }
                    }
                }
                if (imported != null) {
                    pushUndoSnapshot()
                    currentFilePath = "$imagesDirVirtual/import_${System.currentTimeMillis() % 10000}.png"
                    applyBitmapChange(imported)
                    viewModel.showSnackbar("Photo importée (${imported.width}x${imported.height})")
                }
            }
        }
    }

    LaunchedEffect(window.targetPath) {
        val target = window.targetPath
        if (!target.isNullOrBlank()) {
            val lower = target.lowercase()
            if (lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".webp") || lower.endsWith(".bmp")) {
                loadBitmapFromFile(target)
            }
        }
    }

    fun toBitmapOffset(viewPos: Offset): Offset {
        val vw = canvasViewportSize.width.coerceAtLeast(1).toFloat()
        val vh = canvasViewportSize.height.coerceAtLeast(1).toFloat()
        return Offset(
            x = (viewPos.x / vw) * currentBitmap.width,
            y = (viewPos.y / vh) * currentBitmap.height
        )
    }

    fun applyColorMatrixFilter(matrix: ColorMatrix) {
        pushUndoSnapshot()
        val copy = createBlankBitmap(currentBitmap.width, currentBitmap.height, android.graphics.Color.TRANSPARENT)
        val c = AndroidCanvas(copy)
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(matrix) }
        c.drawBitmap(currentBitmap, 0f, 0f, paint)
        applyBitmapChange(copy)
    }

    fun saveBitmapToVirtualPath(vPath: String) {
        scope.launch {
            val dest = viewModel.repository.resolvePhysicalFile(vPath) ?: return@launch
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    dest.parentFile?.mkdirs()
                    val fmt = if (vPath.lowercase().endsWith(".jpg") || vPath.lowercase().endsWith(".jpeg")) {
                        Bitmap.CompressFormat.JPEG
                    } else {
                        Bitmap.CompressFormat.PNG
                    }
                    FileOutputStream(dest).use { fos ->
                        currentBitmap.compress(fmt, 92, fos)
                    }
                    true
                }.getOrDefault(false)
            }
            if (ok) {
                currentFilePath = vPath
                rootfs.notifyExternalChange()
                viewModel.showSnackbar("Image enregistrée : $vPath")
            } else {
                viewModel.showSnackbar("Erreur lors de l'enregistrement de $vPath")
            }
        }
    }

    val palette = listOf(
        MaterialTheme.colorScheme.primary, Color.Black, Color.White, Color(0xFFE76F51),
        Color(0xFF4EA8DE), Color(0xFFF4A261), Color(0xFF9B5DE5), Color(0xFFE63946)
    )
    val tokens = ShellTheme.tokens
    val metrics = LocalShellWindowMetrics.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.codeSurface)
    ) {
        // Unified Responsive Toolbar
        ShellWindowToolbar(
            centerContent = {
                Text(
                    text = currentFilePath.substringAfterLast('/'),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            },
            actions = listOf(
                ShellToolbarAction(
                    icon = Icons.AutoMirrored.Rounded.Undo,
                    label = "Annuler",
                    onClick = {
                        if (undoStack.isNotEmpty()) {
                            val prev = undoStack.removeAt(undoStack.lastIndex)
                            applyBitmapChange(prev)
                        }
                    },
                    enabled = undoStack.isNotEmpty(),
                    showInCompact = true
                ),
                ShellToolbarAction(
                    icon = Icons.Rounded.AutoFixHigh,
                    label = "Filtres",
                    onClick = { showFiltersMenu = true },
                    tint = Color(0xFF4EA8DE),
                    showInCompact = true
                ),
                ShellToolbarAction(
                    icon = Icons.Rounded.Save,
                    label = "Enregistrer PNG/JPG",
                    onClick = { showSaveDialog = true },
                    tint = MaterialTheme.colorScheme.primary,
                    testTag = "gimp_save_button",
                    showInCompact = true
                ),
                ShellToolbarAction(
                    icon = Icons.Rounded.Create,
                    label = "Nouveau canevas",
                    onClick = {
                        pushUndoSnapshot()
                        currentFilePath = "$imagesDirVirtual/nouveau_${System.currentTimeMillis() % 10000}.png"
                        applyBitmapChange(createBlankBitmap())
                    },
                    showInCompact = false
                ),
                ShellToolbarAction(
                    icon = Icons.Rounded.FolderOpen,
                    label = "Ouvrir depuis ~/Images",
                    onClick = {
                        scope.launch {
                            imageFilesInHome = rootfs.listDirectory(imagesDirVirtual, showHidden = false).filter {
                                !it.isDirectory && (it.name.endsWith(".png", true) || it.name.endsWith(".jpg", true) || it.name.endsWith(".jpeg", true) || it.name.endsWith(".webp", true))
                            }
                            showOpenDialog = true
                        }
                    },
                    showInCompact = false
                ),
                ShellToolbarAction(
                    icon = Icons.Rounded.AddPhotoAlternate,
                    label = "Importer une photo",
                    onClick = {
                        photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    tint = MaterialTheme.colorScheme.primary,
                    testTag = "gimp_import_photo_button",
                    showInCompact = false
                ),
                ShellToolbarAction(
                    icon = Icons.Rounded.RotateRight,
                    label = "Pivoter 90°",
                    onClick = {
                        pushUndoSnapshot()
                        val mat = Matrix().apply { postRotate(90f) }
                        val rotated = Bitmap.createBitmap(currentBitmap, 0, 0, currentBitmap.width, currentBitmap.height, mat, true)
                        applyBitmapChange(rotated.copy(Bitmap.Config.ARGB_8888, true))
                    },
                    showInCompact = false
                ),
                ShellToolbarAction(
                    icon = Icons.Rounded.Flip,
                    label = "Miroir horizontal",
                    onClick = {
                        pushUndoSnapshot()
                        val mat = Matrix().apply { preScale(-1f, 1f) }
                        val flipped = Bitmap.createBitmap(currentBitmap, 0, 0, currentBitmap.width, currentBitmap.height, mat, true)
                        applyBitmapChange(flipped.copy(Bitmap.Config.ARGB_8888, true))
                    },
                    showInCompact = false
                )
            )
        )

        Box(modifier = Modifier.fillMaxWidth()) {
            DropdownMenu(expanded = showFiltersMenu, onDismissRequest = { showFiltersMenu = false }) {
                DropdownMenuItem(text = { Text("Niveaux de gris") }, onClick = {
                    showFiltersMenu = false
                    applyColorMatrixFilter(ColorMatrix().apply { setSaturation(0f) })
                })
                DropdownMenuItem(text = { Text("Négatif (Inverser)") }, onClick = {
                    showFiltersMenu = false
                    applyColorMatrixFilter(ColorMatrix(floatArrayOf(
                        -1f, 0f, 0f, 0f, 255f,
                        0f, -1f, 0f, 0f, 255f,
                        0f, 0f, -1f, 0f, 255f,
                        0f, 0f, 0f, 1f, 0f
                    )))
                })
                DropdownMenuItem(text = { Text("Sépia") }, onClick = {
                    showFiltersMenu = false
                    applyColorMatrixFilter(ColorMatrix().apply {
                        setSaturation(0f)
                        postConcat(ColorMatrix().apply { setScale(1f, 0.92f, 0.78f, 1f) })
                    })
                })
                DropdownMenuItem(text = { Text("Rotation 90° droite") }, onClick = {
                    showFiltersMenu = false
                    pushUndoSnapshot()
                    val mat = Matrix().apply { postRotate(90f) }
                    val rotated = Bitmap.createBitmap(currentBitmap, 0, 0, currentBitmap.width, currentBitmap.height, mat, true)
                    applyBitmapChange(rotated.copy(Bitmap.Config.ARGB_8888, true))
                })
                DropdownMenuItem(text = { Text("Miroir horizontal") }, onClick = {
                    showFiltersMenu = false
                    pushUndoSnapshot()
                    val mat = Matrix().apply { preScale(-1f, 1f) }
                    val flipped = Bitmap.createBitmap(currentBitmap, 0, 0, currentBitmap.width, currentBitmap.height, mat, true)
                    applyBitmapChange(flipped.copy(Bitmap.Config.ARGB_8888, true))
                })
            }
        }

        // Tools + Swatches Bar (compacts on tight height)
        Surface(color = tokens.toolbarSurface, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val toolIcons = mapOf(
                        GimpTool.BRUSH to Icons.Rounded.Brush,
                        GimpTool.ERASER to Icons.Rounded.CleaningServices,
                        GimpTool.LINE to Icons.Rounded.ShowChart,
                        GimpTool.RECT to Icons.Rounded.CropSquare,
                        GimpTool.CIRCLE to Icons.Rounded.RadioButtonUnchecked,
                        GimpTool.TEXT to Icons.Rounded.TextFields
                    )
                    GimpTool.entries.forEach { tool ->
                        val selected = activeTool == tool
                        Surface(
                            onClick = { activeTool = tool },
                            shape = RoundedCornerShape(ShellRadius.xs),
                            color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.20f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else tokens.hairlineBorder.let { BorderStroke(0.5.dp, it) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(toolIcons[tool]!!, contentDescription = tool.label, tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(16.dp))
                                if (!metrics.isCompact) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(tool.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    palette.forEach { color ->
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(color)
                                .border(
                                    width = if (selectedColor == color) 2.5.dp else 1.dp,
                                    color = if (selectedColor == color) MaterialTheme.colorScheme.primary else tokens.hairlineBorder,
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = color }
                        )
                    }
                }
                if (!metrics.isTightHeight) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Épaisseur : ${brushSizePx.toInt()} px",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Slider(
                            value = brushSizePx,
                            onValueChange = { brushSizePx = it },
                            valueRange = 2f..42f,
                            modifier = Modifier.weight(1f).height(24.dp)
                        )
                    }
                }
            }
        }

        // Interactive Bitmap Canvas Viewport
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(10.dp),
            contentAlignment = Alignment.Center
        ) {
            val ratio = (currentBitmap.width.toFloat() / currentBitmap.height.coerceAtLeast(1).toFloat()).coerceIn(0.3f, 3.0f)
            val displayBitmap = remember(bitmapVersion, currentBitmap) { currentBitmap.asImageBitmap() }

            Box(
                modifier = Modifier
                    .aspectRatio(ratio)
                    .fillMaxSize()
                    .background(Color.White)
                    .border(1.dp, Color(0xFF555555))
                    .onSizeChanged { canvasViewportSize = it }
                    .pointerInput(activeTool, selectedColor, brushSizePx, currentBitmap) {
                        if (activeTool == GimpTool.TEXT) {
                            detectTapGestures { pos ->
                                pendingTextPos = toBitmapOffset(pos)
                                showTextStampDialog = true
                            }
                        } else {
                            detectDragGestures(
                                onDragStart = { startOffset ->
                                    pushUndoSnapshot()
                                    val bmpPt = toBitmapOffset(startOffset)
                                    dragStartBmp = bmpPt
                                    dragEndBmp = bmpPt
                                    lastBrushBmp = bmpPt
                                    if (activeTool == GimpTool.BRUSH || activeTool == GimpTool.ERASER) {
                                        val next = currentBitmap.copy(Bitmap.Config.ARGB_8888, true)
                                        val c = AndroidCanvas(next)
                                        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                            color = if (activeTool == GimpTool.ERASER) android.graphics.Color.WHITE else selectedColor.toArgb()
                                            style = Paint.Style.FILL
                                        }
                                        c.drawCircle(bmpPt.x, bmpPt.y, brushSizePx / 2f, p)
                                        applyBitmapChange(next)
                                    }
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val bmpPt = toBitmapOffset(change.position)
                                    dragEndBmp = bmpPt
                                    if (activeTool == GimpTool.BRUSH || activeTool == GimpTool.ERASER) {
                                        val prev = lastBrushBmp ?: bmpPt
                                        val next = currentBitmap.copy(Bitmap.Config.ARGB_8888, true)
                                        val c = AndroidCanvas(next)
                                        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                            color = if (activeTool == GimpTool.ERASER) android.graphics.Color.WHITE else selectedColor.toArgb()
                                            strokeWidth = brushSizePx
                                            strokeCap = Paint.Cap.ROUND
                                            style = Paint.Style.STROKE
                                        }
                                        c.drawLine(prev.x, prev.y, bmpPt.x, bmpPt.y, p)
                                        lastBrushBmp = bmpPt
                                        applyBitmapChange(next)
                                    }
                                },
                                onDragEnd = {
                                    val s = dragStartBmp
                                    val e = dragEndBmp
                                    if (s != null && e != null && activeTool in listOf(GimpTool.LINE, GimpTool.RECT, GimpTool.CIRCLE)) {
                                        val next = currentBitmap.copy(Bitmap.Config.ARGB_8888, true)
                                        val c = AndroidCanvas(next)
                                        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                            color = selectedColor.toArgb()
                                            strokeWidth = brushSizePx
                                            strokeCap = Paint.Cap.ROUND
                                            style = Paint.Style.STROKE
                                        }
                                        when (activeTool) {
                                            GimpTool.LINE -> c.drawLine(s.x, s.y, e.x, e.y, p)
                                            GimpTool.RECT -> c.drawRect(min(s.x, e.x), min(s.y, e.y), max(s.x, e.x), max(s.y, e.y), p)
                                            GimpTool.CIRCLE -> {
                                                val r = hypot(e.x - s.x, e.y - s.y)
                                                c.drawCircle(s.x, s.y, r, p)
                                            }
                                            else -> Unit
                                        }
                                        applyBitmapChange(next)
                                    }
                                    dragStartBmp = null
                                    dragEndBmp = null
                                    lastBrushBmp = null
                                },
                                onDragCancel = {
                                    dragStartBmp = null
                                    dragEndBmp = null
                                    lastBrushBmp = null
                                }
                            )
                        }
                    }
            ) {
                Image(
                    bitmap = displayBitmap,
                    contentDescription = "Canevas de dessin",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )
                // Live shape preview overlay
                val s = dragStartBmp
                val e = dragEndBmp
                if (s != null && e != null && activeTool in listOf(GimpTool.LINE, GimpTool.RECT, GimpTool.CIRCLE)) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val sx = (s.x / currentBitmap.width) * size.width
                        val sy = (s.y / currentBitmap.height) * size.height
                        val ex = (e.x / currentBitmap.width) * size.width
                        val ey = (e.y / currentBitmap.height) * size.height
                        val strokePx = (brushSizePx / currentBitmap.width) * size.width
                        when (activeTool) {
                            GimpTool.LINE -> drawLine(selectedColor, Offset(sx, sy), Offset(ex, ey), strokeWidth = strokePx)
                            GimpTool.RECT -> drawRect(
                                color = selectedColor,
                                topLeft = Offset(min(sx, ex), min(sy, ey)),
                                size = androidx.compose.ui.geometry.Size(kotlin.math.abs(ex - sx), kotlin.math.abs(ey - sy)),
                                style = Stroke(width = strokePx)
                            )
                            GimpTool.CIRCLE -> drawCircle(
                                color = selectedColor,
                                radius = hypot(ex - sx, ey - sy),
                                center = Offset(sx, sy),
                                style = Stroke(width = strokePx)
                            )
                            else -> Unit
                        }
                    }
                }
            }
        }

        // Bottom Status Bar
        Surface(color = tokens.toolbarSurface, modifier = Modifier.fillMaxWidth()) {
            Column {
                androidx.compose.material3.HorizontalDivider(thickness = 0.75.dp, color = tokens.hairlineBorder)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = currentFilePath.substringAfterLast('/'),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${currentBitmap.width}×${currentBitmap.height} px • ${activeTool.label}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MintMonoFontFamily),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }

    if (showOpenDialog) {
        AlertDialog(
            onDismissRequest = { showOpenDialog = false },
            title = { Text("Ouvrir depuis ~/Images") },
            text = {
                if (imageFilesInHome.isEmpty()) {
                    Text("Aucune image PNG/JPG dans $imagesDirVirtual.\nUtilisez l'icône verte pour importer une photo Android ou enregistrez votre création.", style = MaterialTheme.typography.bodySmall)
                } else {
                    LazyColumn(modifier = Modifier.height(220.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(imageFilesInHome, key = { it.virtualPath }) { node ->
                            Surface(
                                onClick = {
                                    showOpenDialog = false
                                    loadBitmapFromFile(node.virtualPath)
                                },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(node.name, modifier = Modifier.fillMaxWidth().padding(10.dp), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showOpenDialog = false }) { Text("Fermer") } }
        )
    }

    if (showSaveDialog) {
        var savePath by remember { mutableStateOf(currentFilePath) }
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("Exporter / Enregistrer l'image") },
            text = {
                OutlinedTextField(
                    value = savePath,
                    onValueChange = { savePath = it },
                    label = { Text("Chemin PNG ou JPG") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    showSaveDialog = false
                    saveBitmapToVirtualPath(savePath.trim())
                }) { Text("Enregistrer") }
            },
            dismissButton = { TextButton(onClick = { showSaveDialog = false }) { Text("Annuler") } }
        )
    }

    if (showTextStampDialog) {
        var stampText by remember { mutableStateOf("Mint Dessin") }
        AlertDialog(
            onDismissRequest = { showTextStampDialog = false },
            title = { Text("Ajouter un texte") },
            text = { OutlinedTextField(value = stampText, onValueChange = { stampText = it }, singleLine = true) },
            confirmButton = {
                Button(onClick = {
                    showTextStampDialog = false
                    if (stampText.isNotBlank()) {
                        pushUndoSnapshot()
                        val next = currentBitmap.copy(Bitmap.Config.ARGB_8888, true)
                        val c = AndroidCanvas(next)
                        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = selectedColor.toArgb()
                            textSize = max(24f, brushSizePx * 3.2f)
                            isFakeBoldText = true
                        }
                        c.drawText(stampText, pendingTextPos.x, pendingTextPos.y, p)
                        applyBitmapChange(next)
                    }
                }) { Text("Appliquer") }
            },
            dismissButton = { TextButton(onClick = { showTextStampDialog = false }) { Text("Annuler") } }
        )
    }
}
