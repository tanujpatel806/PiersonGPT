package com.example.ui.screens.plugins

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.data.plugins.CanvasBackdrop
import com.example.data.plugins.CanvasExportHelper
import com.example.data.plugins.CanvasStroke
import com.example.data.plugins.CanvasTool
import com.example.data.plugins.NormalizedPoint
import com.example.data.studio.FileShareHelper
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.CobaltElectric
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.ObsidianVoid
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

private val CanvasSwatches = listOf(
    Color(0xFFE5C168), // Champagne Gold
    Color(0xFF4F9CFF), // Electric Cobalt
    Color(0xFF22C55E), // Emerald
    Color(0xFFF43F5E), // Rose
    Color(0xFFFFFFFF), // Pure White
    Color(0xFFA855F7), // Violet
    Color(0xFFF97316), // Amber Orange
    Color(0xFF111827)  // Ink Dark
)

@Composable
fun CanvasPluginPanel(
    onStatusMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeTool by remember { mutableStateOf(CanvasTool.BRUSH) }
    var activeColorArgb by remember { mutableIntStateOf(CanvasSwatches.first().toArgb()) }
    var brushSizePx by remember { mutableFloatStateOf(10f) }
    var backdrop by remember { mutableStateOf(CanvasBackdrop.OBSIDIAN) }
    var showGrid by remember { mutableStateOf(true) }

    var strokes by remember { mutableStateOf<List<CanvasStroke>>(emptyList()) }
    var redoStack by remember { mutableStateOf<List<CanvasStroke>>(emptyList()) }
    var activeStroke by remember { mutableStateOf<CanvasStroke?>(null) }
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    var exportedFile by remember { mutableStateOf<File?>(null) }
    var isExporting by remember { mutableStateOf(false) }

    val latestTool by rememberUpdatedState(activeTool)
    val latestColorArgb by rememberUpdatedState(activeColorArgb)
    val latestBrushSize by rememberUpdatedState(brushSizePx)
    val latestCanvasSize by rememberUpdatedState(canvasSize)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Header & Quick Undo / Redo / Grid / Clear Controls
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Interactive Canvas", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "Sketch, diagram & export 1440×1080 PNG",
                            style = MaterialTheme.typography.labelSmall,
                            color = ChampagneGold
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                if (strokes.isNotEmpty()) {
                                    redoStack = redoStack + strokes.last()
                                    strokes = strokes.dropLast(1)
                                }
                            },
                            enabled = strokes.isNotEmpty(),
                            modifier = Modifier.testTag("canvas_undo_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo stroke")
                        }
                        IconButton(
                            onClick = {
                                if (redoStack.isNotEmpty()) {
                                    strokes = strokes + redoStack.last()
                                    redoStack = redoStack.dropLast(1)
                                }
                            },
                            enabled = redoStack.isNotEmpty(),
                            modifier = Modifier.testTag("canvas_redo_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo stroke")
                        }
                        IconButton(
                            onClick = { showGrid = !showGrid },
                            modifier = Modifier.testTag("canvas_grid_toggle")
                        ) {
                            Icon(
                                Icons.Rounded.GridOn,
                                contentDescription = "Toggle grid",
                                tint = if (showGrid) ChampagneGold else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = {
                                strokes = emptyList()
                                redoStack = emptyList()
                                activeStroke = null
                                exportedFile = null
                            },
                            enabled = strokes.isNotEmpty(),
                            modifier = Modifier.testTag("canvas_clear_button")
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear canvas")
                        }
                    }
                }

                // Tool Picker Row
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    CanvasTool.entries.forEach { tool ->
                        val icon = when (tool) {
                            CanvasTool.BRUSH -> Icons.Rounded.Brush
                            CanvasTool.LINE -> Icons.Rounded.ShowChart
                            CanvasTool.RECTANGLE -> Icons.Rounded.CropSquare
                            CanvasTool.CIRCLE -> Icons.Rounded.RadioButtonUnchecked
                            CanvasTool.ERASER -> Icons.Rounded.DeleteSweep
                        }
                        FilterChip(
                            selected = activeTool == tool,
                            onClick = { activeTool = tool },
                            leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(tool.label, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ChampagneGold.copy(alpha = 0.22f),
                                selectedLabelColor = ChampagneGold,
                                selectedLeadingIconColor = ChampagneGold
                            ),
                            modifier = Modifier.testTag("canvas_tool_${tool.name.lowercase()}")
                        )
                    }
                }

                // Backdrop Switcher Row
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Surface:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    CanvasBackdrop.entries.forEach { bg ->
                        FilterChip(
                            selected = backdrop == bg,
                            onClick = { backdrop = bg },
                            label = { Text(bg.label, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CobaltElectric.copy(alpha = 0.22f),
                                selectedLabelColor = CobaltElectric
                            )
                        )
                    }
                }
            }
        }

        // 2. Interactive Drawing Surface (consumes drag gestures so scrolling doesn't interrupt drawing)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color(backdrop.bgArgb),
            border = BorderStroke(1.5.dp, ChampagneGold.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp)
                .clip(RoundedCornerShape(18.dp))
                .testTag("interactive_drawing_canvas")
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
                    .onSizeChanged { canvasSize = it }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                val w = latestCanvasSize.width.coerceAtLeast(1).toFloat()
                                val h = latestCanvasSize.height.coerceAtLeast(1).toFloat()
                                val minDim = min(w, h)
                                val pt = NormalizedPoint(
                                    x = (offset.x / w).coerceIn(0f, 1f),
                                    y = (offset.y / h).coerceIn(0f, 1f)
                                )
                                activeStroke = CanvasStroke(
                                    tool = latestTool,
                                    colorArgb = latestColorArgb,
                                    strokeWidthRatio = (latestBrushSize / minDim).coerceIn(0.005f, 0.12f),
                                    points = listOf(pt)
                                )
                                redoStack = emptyList()
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val current = activeStroke ?: return@detectDragGestures
                                val w = latestCanvasSize.width.coerceAtLeast(1).toFloat()
                                val h = latestCanvasSize.height.coerceAtLeast(1).toFloat()
                                val pt = NormalizedPoint(
                                    x = (change.position.x / w).coerceIn(0f, 1f),
                                    y = (change.position.y / h).coerceIn(0f, 1f)
                                )
                                activeStroke = when (current.tool) {
                                    CanvasTool.BRUSH, CanvasTool.ERASER -> current.copy(points = current.points + pt)
                                    CanvasTool.LINE, CanvasTool.RECTANGLE, CanvasTool.CIRCLE -> {
                                        current.copy(points = listOf(current.points.first(), pt))
                                    }
                                }
                            },
                            onDragEnd = {
                                activeStroke?.let { finished ->
                                    strokes = strokes + finished
                                }
                                activeStroke = null
                            },
                            onDragCancel = {
                                activeStroke = null
                            }
                        )
                    }
            ) {
                drawRect(color = Color(backdrop.bgArgb))

                if (showGrid) {
                    val gridColor = Color(backdrop.gridArgb)
                    val step = min(size.width, size.height) / 10f
                    var gx = step
                    while (gx < size.width) {
                        drawLine(gridColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
                        gx += step
                    }
                    var gy = step
                    while (gy < size.height) {
                        drawLine(gridColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
                        gy += step
                    }
                }

                strokes.forEach { drawCanvasStroke(it, backdrop) }
                activeStroke?.let { drawCanvasStroke(it, backdrop) }
            }
        }

        // 3. Color Swatches, Stroke Width & Export Controls
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CanvasSwatches.forEach { swatch ->
                        val selected = activeColorArgb == swatch.toArgb() && activeTool != CanvasTool.ERASER
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(swatch)
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) ChampagneGold else Color.Gray.copy(alpha = 0.5f),
                                    shape = CircleShape
                                )
                                .clickable {
                                    activeColorArgb = swatch.toArgb()
                                    if (activeTool == CanvasTool.ERASER) activeTool = CanvasTool.BRUSH
                                }
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Size ${brushSizePx.toInt()}px",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(68.dp)
                    )
                    Slider(
                        value = brushSizePx,
                        onValueChange = { brushSizePx = it },
                        valueRange = 3f..30f,
                        colors = SliderDefaults.colors(
                            thumbColor = ChampagneGold,
                            activeTrackColor = ChampagneGold
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }

                Button(
                    onClick = {
                        if (isExporting) return@Button
                        isExporting = true
                        scope.launch {
                            val res = CanvasExportHelper.exportToPng(
                                context = context.applicationContext,
                                strokes = strokes,
                                backdrop = backdrop,
                                showGrid = showGrid
                            )
                            isExporting = false
                            res.onSuccess { file ->
                                exportedFile = file
                                onStatusMessage("Canvas exported to PNG (${file.name}).")
                            }.onFailure { err ->
                                onStatusMessage(err.localizedMessage ?: "Failed to export canvas.")
                            }
                        }
                    },
                    enabled = strokes.isNotEmpty() && !isExporting,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ChampagneGold,
                        contentColor = ObsidianVoid
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("canvas_export_png_button")
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isExporting) "Exporting High-Res PNG…" else "Export Canvas as PNG")
                }

                exportedFile?.let { file ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = { FileShareHelper.openFile(context, file, "image/png") },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open PNG")
                        }
                        Button(
                            onClick = { FileShareHelper.shareFile(context, file, "image/png", "PiersonGPT Canvas") },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldVerified,
                                contentColor = ObsidianVoid
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share PNG")
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawCanvasStroke(
    stroke: CanvasStroke,
    backdrop: CanvasBackdrop
) {
    if (stroke.points.isEmpty()) return
    val w = size.width
    val h = size.height
    val minDim = min(w, h)
    val color = if (stroke.tool == CanvasTool.ERASER) Color(backdrop.bgArgb) else Color(stroke.colorArgb)
    val widthPx = (stroke.strokeWidthRatio * minDim).coerceAtLeast(2.5f)
    val style = Stroke(width = widthPx, cap = StrokeCap.Round, join = StrokeJoin.Round)

    when (stroke.tool) {
        CanvasTool.BRUSH, CanvasTool.ERASER -> {
            if (stroke.points.size == 1) {
                val p = stroke.points.first()
                drawCircle(color = color, radius = widthPx / 2f, center = Offset(p.x * w, p.y * h))
            } else {
                val path = Path()
                val first = stroke.points.first()
                path.moveTo(first.x * w, first.y * h)
                for (i in 1 until stroke.points.size) {
                    val prev = stroke.points[i - 1]
                    val curr = stroke.points[i]
                    val midX = ((prev.x + curr.x) * 0.5f) * w
                    val midY = ((prev.y + curr.y) * 0.5f) * h
                    path.quadraticTo(prev.x * w, prev.y * h, midX, midY)
                }
                val last = stroke.points.last()
                path.lineTo(last.x * w, last.y * h)
                drawPath(path = path, color = color, style = style)
            }
        }

        CanvasTool.LINE -> {
            val a = stroke.points.first()
            val b = stroke.points.last()
            drawLine(
                color = color,
                start = Offset(a.x * w, a.y * h),
                end = Offset(b.x * w, b.y * h),
                strokeWidth = widthPx,
                cap = StrokeCap.Round
            )
        }

        CanvasTool.RECTANGLE -> {
            val a = stroke.points.first()
            val b = stroke.points.last()
            val left = min(a.x, b.x) * w
            val top = min(a.y, b.y) * h
            val rectW = (max(a.x, b.x) - min(a.x, b.x)) * w
            val rectH = (max(a.y, b.y) - min(a.y, b.y)) * h
            drawRoundRect(
                color = color,
                topLeft = Offset(left, top),
                size = Size(rectW, rectH),
                cornerRadius = CornerRadius(10f, 10f),
                style = style
            )
        }

        CanvasTool.CIRCLE -> {
            val a = stroke.points.first()
            val b = stroke.points.last()
            val cx = a.x * w
            val cy = a.y * h
            val radius = hypot((b.x - a.x) * w, (b.y - a.y) * h)
            drawCircle(
                color = color,
                radius = radius,
                center = Offset(cx, cy),
                style = style
            )
        }
    }
}
