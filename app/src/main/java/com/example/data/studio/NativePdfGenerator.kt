package com.example.data.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class PdfTemplateStyle(
    val label: String,
    val primaryHex: Int,
    val accentHex: Int,
    val softTintHex: Int
) {
    EXECUTIVE("Executive Report", 0xFF111827.toInt(), 0xFFD4AF37.toInt(), 0xFFF5F3EC.toInt()),
    PROPOSAL("Business Proposal", 0xFF1E3A8A.toInt(), 0xFF3B82F6.toInt(), 0xFFEFF6FF.toInt()),
    ACADEMIC("Research Brief", 0xFF1F2937.toInt(), 0xFF10B981.toInt(), 0xFFECFDF5.toInt()),
    TECHNICAL("Technical Spec", 0xFF0F172A.toInt(), 0xFF6366F1.toInt(), 0xFFEEF2FF.toInt())
}

data class PdfSectionBlock(
    val heading: String,
    val paragraphs: List<String>,
    val bullets: List<String> = emptyList()
)

data class PdfRoadmapRow(
    val stage: String,
    val deliverables: String,
    val horizon: String
)

data class PdfDocumentDraft(
    val executiveSummary: String,
    val sections: List<PdfSectionBlock>,
    val roadmapRows: List<PdfRoadmapRow> = emptyList()
)

data class GeneratedPdfResult(
    val file: File,
    val pageCount: Int,
    val previewBitmaps: List<Bitmap>,
    val engineLabel: String
)

/**
 * 100% Native On-Device Android PdfDocument Typesetter (zero Gemini, zero quota limits).
 * Organizes user notes and briefs into crisp multi-page A4 PDFs with live page previews.
 */
object NativePdfGenerator {
    private const val PAGE_WIDTH = 595 // A4 points (72 dpi)
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_X = 44f
    private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN_X * 2)

    suspend fun generatePdf(
        context: Context,
        title: String,
        topicPrompt: String,
        authorName: String,
        template: PdfTemplateStyle,
        targetPages: Int = 3
    ): GeneratedPdfResult = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim().ifBlank { "PiersonGPT Document" }
        val cleanBrief = topicPrompt.trim().ifBlank { cleanTitle }
        val draft = buildNativeDraft(cleanTitle, cleanBrief, template, targetPages)
        renderPdf(
            context = context,
            title = cleanTitle,
            topicPrompt = cleanBrief,
            authorName = authorName,
            template = template,
            draft = draft
        )
    }

    private fun buildNativeDraft(
        title: String,
        brief: String,
        template: PdfTemplateStyle,
        targetPages: Int
    ): PdfDocumentDraft {
        val rawPoints = brief
            .split(Regex("[\\n;]+"))
            .map { it.trim().trimStart('-', '*', '•', ' ') }
            .filter { it.isNotBlank() }
            .ifEmpty { listOf(brief) }

        val summary = buildString {
            append("This ${template.label.lowercase(Locale.US)} documents \"$title\". ")
            append(rawPoints.first().take(240))
            if (!rawPoints.first().endsWith(".")) append(".")
        }

        val sections = mutableListOf<PdfSectionBlock>()
        sections.add(
            PdfSectionBlock(
                heading = "Overview & Core Objectives",
                paragraphs = listOf(
                    "Prepared using the ${template.label} framework to provide a structured reference for \"$title\".",
                    rawPoints.take(2).joinToString(" ")
                ),
                bullets = rawPoints.take(4)
            )
        )

        if (rawPoints.size > 2) {
            val remaining = rawPoints.drop(2)
            sections.add(
                PdfSectionBlock(
                    heading = "Key Findings & Detailed Notes",
                    paragraphs = listOf(
                        "The notes below consolidate the primary points captured in the brief for immediate review and execution."
                    ),
                    bullets = remaining.take(5)
                )
            )
        } else {
            sections.add(
                PdfSectionBlock(
                    heading = "Scope & Operational Structure",
                    paragraphs = listOf(
                        "Key parameters and structural pillars derived from the brief for \"$title\"."
                    ),
                    bullets = listOf(
                        "Primary Focus: ${rawPoints.first().take(120)}",
                        "Document Format: ${template.label} (A4 print-ready layout)",
                        "Execution Alignment: Structured milestones & measurable outcomes"
                    )
                )
            )
        }

        if (targetPages >= 3) {
            sections.add(
                PdfSectionBlock(
                    heading = "Execution Checklist & Next Steps",
                    paragraphs = listOf(
                        "Actionable sequence for stakeholders reviewing \"$title\" to move from planning into delivery."
                    ),
                    bullets = listOf(
                        "Validate core assumptions and stakeholder ownership",
                        "Review key deliverables against timeline checkpoints",
                        "Track progress metrics and circulate final revisions"
                    )
                )
            )
        }

        val roadmap = listOf(
            PdfRoadmapRow("Phase 1 · Alignment", "Finalize scope and review \"$title\" objectives", "Week 1"),
            PdfRoadmapRow("Phase 2 · Execution", "Deliver primary milestones and document checkpoints", "Weeks 2–4"),
            PdfRoadmapRow("Phase 3 · Review", "Measure outcomes, refine, and distribute final sign-off", "Week 5+")
        )

        return PdfDocumentDraft(
            executiveSummary = summary,
            sections = sections,
            roadmapRows = roadmap
        )
    }

    private fun renderPdf(
        context: Context,
        title: String,
        topicPrompt: String,
        authorName: String,
        template: PdfTemplateStyle,
        draft: PdfDocumentDraft
    ): GeneratedPdfResult {
        val cleanTitle = title.trim().ifBlank { "PiersonGPT Document" }
        val cleanSummary = draft.executiveSummary.trim().ifBlank { topicPrompt.trim().ifBlank { cleanTitle } }
        val cleanAuthor = authorName.trim().ifBlank { "PiersonGPT Studio" }
        val dateStr = SimpleDateFormat("MMMM dd, yyyy", Locale.US).format(Date())

        val sections = draft.sections
        val pdfDocument = PdfDocument()

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 23f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(225, 240, 244, 250)
            textSize = 11f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = template.primaryHex
            textSize = 14.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1F2937.toInt()
            textSize = 10.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val boldBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF111827.toInt()
            textSize = 10.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF6B7280.toInt()
            textSize = 9f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        val headerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = template.primaryHex }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = template.accentHex }
        val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = template.softTintHex }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE5E7EB.toInt()
            strokeWidth = 1f
        }

        var pageNumber = 1
        var currentPage = pdfDocument.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
        var canvas = currentPage.canvas
        var y = 0f

        fun drawFooter(c: Canvas, pageNum: Int) {
            c.drawLine(MARGIN_X, PAGE_HEIGHT - 42f, PAGE_WIDTH - MARGIN_X, PAGE_HEIGHT - 42f, dividerPaint)
            c.drawText("On-Device PDF Engine · PiersonGPT ${template.label}", MARGIN_X, PAGE_HEIGHT - 26f, metaPaint)
            val pgText = "Page $pageNum"
            c.drawText(pgText, PAGE_WIDTH - MARGIN_X - metaPaint.measureText(pgText), PAGE_HEIGHT - 26f, metaPaint)
        }

        fun startNextPage() {
            drawFooter(canvas, pageNumber)
            pdfDocument.finishPage(currentPage)
            pageNumber += 1
            currentPage = pdfDocument.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
            canvas = currentPage.canvas
            canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 34f, headerBgPaint)
            canvas.drawRect(0f, 34f, PAGE_WIDTH.toFloat(), 37f, accentPaint)
            val runningTitle = if (cleanTitle.length > 62) cleanTitle.take(59) + "…" else cleanTitle
            canvas.drawText(runningTitle, MARGIN_X, 22f, subtitlePaint)
            y = 60f
        }

        fun ensureSpace(neededHeight: Float) {
            if (y + neededHeight > PAGE_HEIGHT - 58f) {
                startNextPage()
            }
        }

        // --- PAGE 1 COVER HEADER ---
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 156f, headerBgPaint)
        canvas.drawRect(0f, 156f, PAGE_WIDTH.toFloat(), 162f, accentPaint)

        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = template.accentHex
            textSize = 9.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.14f
        }
        canvas.drawText("PIERSONGPT · ${template.label.uppercase()}", MARGIN_X, 42f, badgePaint)

        var titleY = 74f
        wrapLines(cleanTitle, titlePaint, CONTENT_WIDTH).take(2).forEach { line ->
            canvas.drawText(line, MARGIN_X, titleY, titlePaint)
            titleY += 28f
        }
        canvas.drawText("Prepared by $cleanAuthor  ·  $dateStr", MARGIN_X, 138f, subtitlePaint)

        // Executive Snapshot Strip
        y = 182f
        val summaryLines = wrapLines(cleanSummary, bodyPaint, CONTENT_WIDTH - 28f).take(4)
        val boxHeight = (36f + summaryLines.size * 15f).coerceAtLeast(62f)
        val boxRect = RectF(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y + boxHeight)
        canvas.drawRoundRect(boxRect, 8f, 8f, tintPaint)
        canvas.drawRect(MARGIN_X, y, MARGIN_X + 4f, y + boxHeight, accentPaint)
        canvas.drawText("EXECUTIVE SUMMARY", MARGIN_X + 16f, y + 20f, boldBodyPaint)
        var briefY = y + 37f
        summaryLines.forEach { line ->
            canvas.drawText(line, MARGIN_X + 16f, briefY, bodyPaint)
            briefY += 15f
        }
        y += boxHeight + 20f

        // Render structured sections
        sections.forEachIndexed { idx, section ->
            ensureSpace(58f)
            val pillRect = RectF(MARGIN_X, y - 13f, MARGIN_X + 24f, y + 4f)
            canvas.drawRoundRect(pillRect, 4f, 4f, accentPaint)
            val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 9.5f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            canvas.drawText(String.format(Locale.US, "%02d", idx + 1), MARGIN_X + 6f, y - 1f, numPaint)
            canvas.drawText(section.heading, MARGIN_X + 32f, y, headingPaint)
            y += 10f
            canvas.drawLine(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y, dividerPaint)
            y += 18f

            section.paragraphs.forEach { para ->
                val lines = wrapLines(para, bodyPaint, CONTENT_WIDTH)
                lines.forEach { line ->
                    ensureSpace(18f)
                    canvas.drawText(line, MARGIN_X, y, bodyPaint)
                    y += 15.5f
                }
                y += 7f
            }

            if (section.bullets.isNotEmpty()) {
                section.bullets.forEach { bullet ->
                    val bLines = wrapLines(bullet, bodyPaint, CONTENT_WIDTH - 18f)
                    ensureSpace(bLines.size * 15.5f + 6f)
                    canvas.drawCircle(MARGIN_X + 6f, y - 3.5f, 2.5f, accentPaint)
                    bLines.forEach { line ->
                        canvas.drawText(line, MARGIN_X + 18f, y, bodyPaint)
                        y += 15.5f
                    }
                    y += 4f
                }
                y += 6f
            }
            y += 8f
        }

        // Delivery Matrix Table
        if (draft.roadmapRows.isNotEmpty()) {
            ensureSpace(140f)
            canvas.drawText("DELIVERY & IMPLEMENTATION MATRIX", MARGIN_X, y, headingPaint)
            y += 12f
            val col1 = MARGIN_X
            val col2 = MARGIN_X + 135f
            val col3 = PAGE_WIDTH - MARGIN_X - 78f

            canvas.drawRect(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y + 24f, headerBgPaint)
            val thPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 9.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            canvas.drawText("STAGE", col1 + 8f, y + 16f, thPaint)
            canvas.drawText("KEY DELIVERABLES", col2 + 8f, y + 16f, thPaint)
            canvas.drawText("HORIZON", col3 + 8f, y + 16f, thPaint)
            y += 24f

            draft.roadmapRows.take(5).forEachIndexed { rIdx, row ->
                val delivLines = wrapLines(row.deliverables, bodyPaint, (col3 - col2 - 14f).coerceAtLeast(120f)).take(2)
                val rowHeight = if (delivLines.size > 1) 38f else 28f
                ensureSpace(rowHeight + 10f)
                val rowRect = RectF(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y + rowHeight)
                if (rIdx % 2 == 0) canvas.drawRect(rowRect, tintPaint)
                canvas.drawLine(MARGIN_X, y + rowHeight, PAGE_WIDTH - MARGIN_X, y + rowHeight, dividerPaint)
                canvas.drawText(row.stage.take(22), col1 + 8f, y + 18f, boldBodyPaint)
                var dy = y + 18f
                delivLines.forEach { dLine ->
                    canvas.drawText(dLine, col2 + 8f, dy, bodyPaint)
                    dy += 14f
                }
                canvas.drawText(row.horizon.take(12), col3 + 8f, y + 18f, metaPaint)
                y += rowHeight
            }
        }

        drawFooter(canvas, pageNumber)
        pdfDocument.finishPage(currentPage)

        val outDir = File(context.filesDir, "creations/pdfs").apply { mkdirs() }
        val safeFileName = cleanTitle.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(28)
            .ifBlank { "document" }
        val file = File(outDir, "piersongpt_${safeFileName}_${System.currentTimeMillis()}.pdf")

        FileOutputStream(file).use { out ->
            pdfDocument.writeTo(out)
        }
        pdfDocument.close()

        val previews = renderPdfPreviewBitmaps(file, maxPages = 4)
        return GeneratedPdfResult(
            file = file,
            pageCount = pageNumber,
            previewBitmaps = previews,
            engineLabel = "On-Device A4 PDF (${template.label})"
        )
    }

    fun renderPdfPreviewBitmaps(file: File, maxPages: Int = 4): List<Bitmap> {
        if (!file.exists()) return emptyList()
        val result = mutableListOf<Bitmap>()
        try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val count = minOf(renderer.pageCount, maxPages)
                    for (i in 0 until count) {
                        renderer.openPage(i).use { page ->
                            val bmp = Bitmap.createBitmap(
                                page.width * 2,
                                page.height * 2,
                                Bitmap.Config.ARGB_8888
                            )
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            result.add(bmp)
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Return whatever pages rendered cleanly
        }
        return result
    }

    private fun wrapLines(text: String, paint: Paint, maxWidth: Float): List<String> {
        val result = mutableListOf<String>()
        text.split("\n").forEach { rawLine ->
            val words = rawLine.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) {
                result.add("")
            } else {
                val current = StringBuilder()
                words.forEach { word ->
                    val candidate = if (current.isEmpty()) word else "$current $word"
                    if (paint.measureText(candidate) <= maxWidth) {
                        if (current.isNotEmpty()) current.append(' ')
                        current.append(word)
                    } else {
                        if (current.isNotEmpty()) result.add(current.toString())
                        current.clear()
                        current.append(word)
                    }
                }
                if (current.isNotEmpty()) result.add(current.toString())
            }
        }
        return result
    }
}
