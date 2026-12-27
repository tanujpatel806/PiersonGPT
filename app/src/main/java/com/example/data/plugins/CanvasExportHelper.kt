package com.example.data.plugins

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

enum class CanvasTool(val label: String) {
    BRUSH("Brush"),
    LINE("Line"),
    RECTANGLE("Rect"),
    CIRCLE("Circle"),
    ERASER("Eraser")
}

enum class CanvasBackdrop(
    val label: String,
    val bgArgb: Int,
    val gridArgb: Int
) {
    OBSIDIAN("Obsidian", 0xFF0E1118.toInt(), 0x26FFFFFF),
    PAPER("Clean White", 0xFFFAF9F6.toInt(), 0x1F1E293B),
    BLUEPRINT("Blueprint", 0xFF0F2547.toInt(), 0x3360A5FA)
}

data class NormalizedPoint(val x: Float, val y: Float)

data class CanvasStroke(
    val tool: CanvasTool,
    val colorArgb: Int,
    val strokeWidthRatio: Float, // relative to canvas min dimension
    val points: List<NormalizedPoint>
)

/**
 * High-resolution PNG exporter for the interactive PiersonGPT Canvas Plugin.
 * Renders all normalized vector strokes, geometric shapes, and optional grid cleanly onto a 1440x1080 PNG.
 */
object CanvasExportHelper {

    suspend fun exportToPng(
        context: Context,
        strokes: List<CanvasStroke>,
        backdrop: CanvasBackdrop,
        showGrid: Boolean,
        width: Int = 1440,
        height: Int = 1080
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val w = width.toFloat()
            val h = height.toFloat()
            val minDim = min(w, h)

            // Backdrop
            canvas.drawColor(backdrop.bgArgb)

            // Optional studio grid
            if (showGrid) {
                val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = backdrop.gridArgb
                    strokeWidth = 2f
                }
                val step = minDim / 12f
                var gx = step
                while (gx < w) {
                    canvas.drawLine(gx, 0f, gx, h, gridPaint)
                    gx += step
                }
                var gy = step
                while (gy < h) {
                    canvas.drawLine(0f, gy, w, gy, gridPaint)
                    gy += step
                }
            }

            // Render every stroke / shape
            strokes.forEach { stroke ->
                if (stroke.points.isEmpty()) return@forEach
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (stroke.tool == CanvasTool.ERASER) backdrop.bgArgb else stroke.colorArgb
                    style = Paint.Style.STROKE
                    strokeWidth = (stroke.strokeWidthRatio * minDim).coerceAtLeast(3f)
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }

                when (stroke.tool) {
                    CanvasTool.BRUSH, CanvasTool.ERASER -> {
                        if (stroke.points.size == 1) {
                            val p = stroke.points.first()
                            paint.style = Paint.Style.FILL
                            canvas.drawCircle(p.x * w, p.y * h, paint.strokeWidth / 2f, paint)
                        } else {
                            val path = Path()
                            val first = stroke.points.first()
                            path.moveTo(first.x * w, first.y * h)
                            for (i in 1 until stroke.points.size) {
                                val prev = stroke.points[i - 1]
                                val curr = stroke.points[i]
                                val midX = ((prev.x + curr.x) * 0.5f) * w
                                val midY = ((prev.y + curr.y) * 0.5f) * h
                                path.quadTo(prev.x * w, prev.y * h, midX, midY)
                            }
                            val last = stroke.points.last()
                            path.lineTo(last.x * w, last.y * h)
                            canvas.drawPath(path, paint)
                        }
                    }

                    CanvasTool.LINE -> {
                        val a = stroke.points.first()
                        val b = stroke.points.last()
                        canvas.drawLine(a.x * w, a.y * h, b.x * w, b.y * h, paint)
                    }

                    CanvasTool.RECTANGLE -> {
                        val a = stroke.points.first()
                        val b = stroke.points.last()
                        val rect = RectF(
                            min(a.x, b.x) * w,
                            min(a.y, b.y) * h,
                            max(a.x, b.x) * w,
                            max(a.y, b.y) * h
                        )
                        canvas.drawRoundRect(rect, 12f, 12f, paint)
                    }

                    CanvasTool.CIRCLE -> {
                        val a = stroke.points.first()
                        val b = stroke.points.last()
                        val cx = a.x * w
                        val cy = a.y * h
                        val r = hypot((b.x - a.x) * w, (b.y - a.y) * h)
                        canvas.drawCircle(cx, cy, r, paint)
                    }
                }
            }

            val outDir = File(context.filesDir, "creations/canvas").apply { mkdirs() }
            val outFile = File(outDir, "piersongpt_canvas_${System.currentTimeMillis()}.png")
            FileOutputStream(outFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 96, out)
            }
            bitmap.recycle()
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
