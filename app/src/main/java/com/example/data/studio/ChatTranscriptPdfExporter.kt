package com.example.data.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.data.search.GoogleAnswerSource
import com.example.data.storage.SavedChatTurn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExportedChatPdfResult(
    val file: File,
    val title: String,
    val pageCount: Int,
    val exchangeCount: Int,
    val isSingleResponse: Boolean,
    val fileSizeBytes: Long,
    val previewBitmaps: List<Bitmap>
)

/**
 * Native on-device A4 PDF exporter for PiersonGPT chat transcripts and individual bot responses.
 * Uses Android's built-in PdfDocument API and app-private storage (zero storage permissions).
 */
object ChatTranscriptPdfExporter {
    private const val PAGE_WIDTH = 595 // A4 points (72 dpi)
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_X = 42f
    private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN_X * 2)

    private const val OBSIDIAN_PRIMARY = 0xFF111827.toInt()
    private const val CHAMPAGNE_GOLD = 0xFFD4AF37.toInt()
    private const val COBALT_BLUE = 0xFF2563EB.toInt()
    private const val USER_CARD_BG = 0xFFFBF8EE.toInt()
    private const val SOURCE_CARD_BG = 0xFFF3F6FB.toInt()
    private const val TEXT_DARK = 0xFF111827.toInt()
    private const val TEXT_BODY = 0xFF1F2937.toInt()
    private const val TEXT_MUTED = 0xFF6B7280.toInt()
    private const val DIVIDER_LIGHT = 0xFFE5E7EB.toInt()

    suspend fun exportTranscript(
        context: Context,
        title: String,
        turns: List<SavedChatTurn>,
        exportedBy: String,
        isSingleResponse: Boolean = false
    ): ExportedChatPdfResult = withContext(Dispatchers.IO) {
        require(turns.isNotEmpty()) { "No chat messages available to export." }

        val cleanTitle = title.trim().ifBlank {
            turns.first().query.take(64).ifBlank { "PiersonGPT Chat Transcript" }
        }
        val cleanAuthor = exportedBy.trim().ifBlank { "PiersonGPT Member" }
        val exportedAtStr = SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.US).format(Date())
        val turnTimeFormat = SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.US)

        val pdfDocument = PdfDocument()

        val headerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = OBSIDIAN_PRIMARY }
        val goldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CHAMPAGNE_GOLD }
        val cobaltPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COBALT_BLUE }
        val userCardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = USER_CARD_BG }
        val sourceCardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SOURCE_CARD_BG }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = DIVIDER_LIGHT
            strokeWidth = 1f
        }

        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = CHAMPAGNE_GOLD
            textSize = 9.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.14f
        }
        val coverTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 20f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val coverMetaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(225, 232, 238, 248)
            textSize = 10f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val turnHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_MUTED
            textSize = 9f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val roleLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = OBSIDIAN_PRIMARY
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val botModePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COBALT_BLUE
            textSize = 8.8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val questionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_DARK
            textSize = 11f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_BODY
            textSize = 10.6f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val sourceTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_DARK
            textSize = 9.4f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val sourceUrlPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COBALT_BLUE
            textSize = 8.4f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEXT_MUTED
            textSize = 8.8f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }

        var pageNumber = 1
        var currentPage = pdfDocument.startPage(
            PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
        )
        var canvas = currentPage.canvas
        var y = 0f

        fun drawFooter(c: Canvas, pageNum: Int) {
            c.drawLine(MARGIN_X, PAGE_HEIGHT - 40f, PAGE_WIDTH - MARGIN_X, PAGE_HEIGHT - 40f, dividerPaint)
            c.drawText("PiersonGPT · Exported Chat Transcript", MARGIN_X, PAGE_HEIGHT - 24f, footerPaint)
            val pg = "Page $pageNum"
            c.drawText(pg, PAGE_WIDTH - MARGIN_X - footerPaint.measureText(pg), PAGE_HEIGHT - 24f, footerPaint)
        }

        fun startNextPage() {
            drawFooter(canvas, pageNumber)
            pdfDocument.finishPage(currentPage)
            pageNumber += 1
            currentPage = pdfDocument.startPage(
                PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            )
            canvas = currentPage.canvas
            canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 32f, headerBgPaint)
            canvas.drawRect(0f, 32f, PAGE_WIDTH.toFloat(), 35f, goldPaint)
            val runningTitle = if (cleanTitle.length > 64) cleanTitle.take(61) + "…" else cleanTitle
            canvas.drawText(runningTitle, MARGIN_X, 21f, coverMetaPaint)
            y = 58f
        }

        fun ensureSpace(neededHeight: Float) {
            if (y + neededHeight > PAGE_HEIGHT - 56f) {
                startNextPage()
            }
        }

        // --- Page 1 Cover Banner ---
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 138f, headerBgPaint)
        canvas.drawRect(0f, 138f, PAGE_WIDTH.toFloat(), 143f, goldPaint)

        val headerBadge = if (isSingleResponse) {
            "PIERSONGPT · RESPONSE EXPORT"
        } else {
            "PIERSONGPT · CHAT TRANSCRIPT"
        }
        canvas.drawText(headerBadge, MARGIN_X, 36f, badgePaint)

        var titleY = 66f
        wrapLines(cleanTitle, coverTitlePaint, CONTENT_WIDTH).take(2).forEach { line ->
            canvas.drawText(line, MARGIN_X, titleY, coverTitlePaint)
            titleY += 25f
        }

        val exchangeLabel = if (turns.size == 1) "1 exchange" else "${turns.size} exchanges"
        canvas.drawText(
            "Prepared for $cleanAuthor  ·  $exportedAtStr  ·  $exchangeLabel",
            MARGIN_X,
            122f,
            coverMetaPaint
        )

        y = 166f

        // --- Render Each Q&A Exchange ---
        turns.forEachIndexed { index, turn ->
            ensureSpace(88f)

            val turnTime = if (turn.timestampMs > 0L) {
                turnTimeFormat.format(Date(turn.timestampMs))
            } else {
                exportedAtStr
            }
            val exchangeHeading = if (isSingleResponse) {
                "SAVED RESPONSE  ·  $turnTime"
            } else {
                String.format(Locale.US, "EXCHANGE %02d  ·  %s", index + 1, turnTime)
            }
            canvas.drawText(exchangeHeading, MARGIN_X, y, turnHeaderPaint)
            y += 10f

            // User Question Card
            val qLines = wrapLines(turn.query.ifBlank { "(Empty prompt)" }, questionPaint, CONTENT_WIDTH - 28f)
            val qBoxHeight = 28f + (qLines.size * 15.5f)
            ensureSpace(qBoxHeight + 16f)
            val qRect = RectF(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y + qBoxHeight)
            canvas.drawRoundRect(qRect, 8f, 8f, userCardPaint)
            canvas.drawRect(MARGIN_X, y, MARGIN_X + 4f, y + qBoxHeight, goldPaint)
            canvas.drawText("YOU", MARGIN_X + 14f, y + 17f, roleLabelPaint)
            var qy = y + 34f
            qLines.forEach { line ->
                canvas.drawText(line, MARGIN_X + 14f, qy, questionPaint)
                qy += 15.5f
            }
            y += qBoxHeight + 16f

            // PiersonGPT Bot Answer Header
            ensureSpace(34f)
            canvas.drawCircle(MARGIN_X + 4f, y - 3.5f, 4f, cobaltPaint)
            canvas.drawText("PIERSONGPT", MARGIN_X + 14f, y, roleLabelPaint)
            val modeText = turn.answerMode.ifBlank { "Google Engine" }
            val modeX = MARGIN_X + 14f + roleLabelPaint.measureText("PIERSONGPT") + 10f
            canvas.drawText("·  $modeText", modeX, y, botModePaint)
            y += 16f

            // Bot Answer Paragraphs (streams cleanly across page breaks)
            val answerBody = turn.answerText.trim().ifBlank {
                "No synthesized answer text was recorded for this legacy search turn."
            }
            val answerLines = wrapLines(answerBody, bodyPaint, CONTENT_WIDTH - 6f)
            answerLines.forEach { line ->
                if (line.isBlank()) {
                    y += 8f
                } else {
                    ensureSpace(17f)
                    canvas.drawText(line, MARGIN_X + 4f, y, bodyPaint)
                    y += 15.5f
                }
            }
            y += 10f

            // Cited Sources Block
            val sources: List<GoogleAnswerSource> = if (turn.sources.isNotEmpty()) {
                turn.sources
            } else {
                turn.headlines.take(4).map { h ->
                    GoogleAnswerSource(
                        title = h.title,
                        url = h.url,
                        sourceName = h.source,
                        snippet = h.publishedAt
                    )
                }
            }

            if (sources.isNotEmpty()) {
                ensureSpace(46f)
                canvas.drawText("CITED SOURCES (${sources.size})", MARGIN_X + 4f, y, turnHeaderPaint)
                y += 10f

                sources.take(5).forEach { src ->
                    val titleLines = wrapLines("${src.sourceName}: ${src.title}", sourceTitlePaint, CONTENT_WIDTH - 22f).take(2)
                    val urlDisplay = if (src.url.length > 78) src.url.take(75) + "…" else src.url
                    val itemHeight = 12f + (titleLines.size * 13f) + 12f
                    ensureSpace(itemHeight + 6f)
                    val sRect = RectF(MARGIN_X + 4f, y, PAGE_WIDTH - MARGIN_X, y + itemHeight)
                    canvas.drawRoundRect(sRect, 6f, 6f, sourceCardPaint)
                    var sy = y + 14f
                    titleLines.forEach { tLine ->
                        canvas.drawText(tLine, MARGIN_X + 12f, sy, sourceTitlePaint)
                        sy += 13f
                    }
                    canvas.drawText(urlDisplay, MARGIN_X + 12f, sy, sourceUrlPaint)
                    y += itemHeight + 6f
                }
                y += 6f
            }

            // Divider between exchanges
            if (index < turns.lastIndex) {
                ensureSpace(22f)
                canvas.drawLine(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y, dividerPaint)
                y += 18f
            }
        }

        drawFooter(canvas, pageNumber)
        pdfDocument.finishPage(currentPage)

        val outDir = File(context.filesDir, "creations/pdfs").apply { mkdirs() }
        val safeSlug = cleanTitle.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(28)
            .ifBlank { "chat_transcript" }
        val prefix = if (isSingleResponse) "piersongpt_response" else "piersongpt_chat"
        val outFile = File(outDir, "${prefix}_${safeSlug}_${System.currentTimeMillis()}.pdf")

        FileOutputStream(outFile).use { stream ->
            pdfDocument.writeTo(stream)
        }
        pdfDocument.close()

        val previews = NativePdfGenerator.renderPdfPreviewBitmaps(outFile, maxPages = 6)

        ExportedChatPdfResult(
            file = outFile,
            title = cleanTitle,
            pageCount = pageNumber,
            exchangeCount = turns.size,
            isSingleResponse = isSingleResponse,
            fileSizeBytes = outFile.length(),
            previewBitmaps = previews
        )
    }

    private fun wrapLines(text: String, paint: Paint, maxWidth: Float): List<String> {
        val result = mutableListOf<String>()
        text.replace("\r\n", "\n").split("\n").forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                result.add("")
                return@forEach
            }
            val words = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
            val current = StringBuilder()
            words.forEach { word ->
                // Break ultra-long tokens (like long URLs) safely within maxWidth
                if (paint.measureText(word) > maxWidth) {
                    if (current.isNotEmpty()) {
                        result.add(current.toString())
                        current.clear()
                    }
                    var chunkStart = 0
                    while (chunkStart < word.length) {
                        val count = paint.breakText(word, chunkStart, word.length, true, maxWidth, null)
                            .coerceAtLeast(1)
                        result.add(word.substring(chunkStart, chunkStart + count))
                        chunkStart += count
                    }
                } else {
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
            }
            if (current.isNotEmpty()) result.add(current.toString())
        }
        return result
    }
}
