package com.example.data.export

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.model.ExportFormat
import com.example.data.model.RecordingSession
import com.example.data.model.TranscriptSegment
import com.example.data.model.formatDurationHuman
import com.example.data.model.formatTimestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class ExportResult(
    val file: File,
    val contentUri: Uri,
    val format: ExportFormat
)

object TranscriptExporter {

    suspend fun exportSession(
        context: Context,
        session: RecordingSession,
        segments: List<TranscriptSegment>,
        format: ExportFormat
    ): Result<ExportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
            val safeBase = session.title.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "transcript" }
            val outFile = File(exportDir, "${safeBase}.${format.extension}")

            when (format) {
                ExportFormat.TXT -> outFile.writeText(buildTxt(session, segments))
                ExportFormat.SRT -> outFile.writeText(buildSrt(segments))
                ExportFormat.VTT -> outFile.writeText(buildVtt(segments))
                ExportFormat.JSON -> outFile.writeText(buildJson(session, segments))
                ExportFormat.CSV -> outFile.writeText(buildCsv(segments))
                ExportFormat.DOCX -> outFile.writeBytes(buildDocxBytes(session, segments))
                ExportFormat.PDF -> writePdf(outFile, session, segments)
            }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            ExportResult(file = outFile, contentUri = uri, format = format)
        }
    }

    private fun buildTxt(session: RecordingSession, segments: List<TranscriptSegment>): String =
        buildString {
            appendLine("SCRIBE STUDIO — TRANSCRIPT")
            appendLine("Title: ${session.title}")
            appendLine("File: ${session.fileName}")
            appendLine("Language: ${session.detectedLanguage} | Duration: ${formatDurationHuman(session.durationMs)}")
            appendLine("=".repeat(56))
            appendLine()
            if (!session.summary.isNullOrBlank()) {
                appendLine("AI SUMMARY")
                appendLine(session.summary)
                appendLine()
                appendLine("-".repeat(56))
                appendLine()
            }
            segments.forEach { seg ->
                appendLine("[${formatTimestamp(seg.startMs)} - ${formatTimestamp(seg.endMs)}] ${seg.speaker}:")
                appendLine(seg.text)
                if (!seg.translatedText.isNullOrBlank()) {
                    appendLine("  Translation: ${seg.translatedText}")
                }
                appendLine()
            }
        }

    private fun buildSrt(segments: List<TranscriptSegment>): String =
        buildString {
            segments.forEachIndexed { index, seg ->
                appendLine(index + 1)
                appendLine("${formatSrtTime(seg.startMs)} --> ${formatSrtTime(seg.endMs)}")
                appendLine("${seg.speaker}: ${seg.text}")
                appendLine()
            }
        }

    private fun buildVtt(segments: List<TranscriptSegment>): String =
        buildString {
            appendLine("WEBVTT")
            appendLine()
            segments.forEachIndexed { index, seg ->
                appendLine((index + 1).toString())
                appendLine("${formatVttTime(seg.startMs)} --> ${formatVttTime(seg.endMs)}")
                appendLine("<v ${seg.speaker}>${seg.text}")
                appendLine()
            }
        }

    private fun buildJson(session: RecordingSession, segments: List<TranscriptSegment>): String {
        val root = JSONObject().apply {
            put("app", "Scribe Studio")
            put("title", session.title)
            put("fileName", session.fileName)
            put("language", session.detectedLanguage)
            put("durationMs", session.durationMs)
            put("wordCount", session.wordCount)
            put("speakerCount", session.speakerCount)
            put("summary", session.summary ?: JSONObject.NULL)
            put("segments", JSONArray().apply {
                segments.forEach { seg ->
                    put(JSONObject().apply {
                        put("id", seg.id)
                        put("speaker", seg.speaker)
                        put("startMs", seg.startMs)
                        put("endMs", seg.endMs)
                        put("text", seg.text)
                        put("translatedText", seg.translatedText ?: JSONObject.NULL)
                        put("words", JSONArray().apply {
                            seg.words.forEach { w ->
                                put(JSONObject().apply {
                                    put("word", w.word)
                                    put("startMs", w.startMs)
                                    put("endMs", w.endMs)
                                })
                            }
                        })
                    })
                }
            })
        }
        return root.toString(2)
    }

    private fun buildCsv(segments: List<TranscriptSegment>): String =
        buildString {
            appendLine("Index,Speaker,Start,End,StartMs,EndMs,WordCount,Text,Translation")
            segments.forEachIndexed { index, seg ->
                val wc = seg.text.trim().split(Regex("\\s+")).count { it.isNotBlank() }
                appendLine(
                    listOf(
                        (index + 1).toString(),
                        csvEscape(seg.speaker),
                        csvEscape(formatTimestamp(seg.startMs, true)),
                        csvEscape(formatTimestamp(seg.endMs, true)),
                        seg.startMs.toString(),
                        seg.endMs.toString(),
                        wc.toString(),
                        csvEscape(seg.text),
                        csvEscape(seg.translatedText.orEmpty())
                    ).joinToString(",")
                )
            }
        }

    private fun buildDocxBytes(session: RecordingSession, segments: List<TranscriptSegment>): ByteArray {
        val contentTypes = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
              <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
              <Default Extension="xml" ContentType="application/xml"/>
              <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
            </Types>
        """.trimIndent()

        val rels = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
            </Relationships>
        """.trimIndent()

        val paragraphs = buildString {
            append(docxParagraph(session.title, bold = true, sizeHalfPoints = 36))
            append(
                docxParagraph(
                    "File: ${session.fileName}  |  Language: ${session.detectedLanguage}  |  Duration: ${formatDurationHuman(session.durationMs)}",
                    bold = false,
                    sizeHalfPoints = 20
                )
            )
            if (!session.summary.isNullOrBlank()) {
                append(docxParagraph("Summary", bold = true, sizeHalfPoints = 26))
                append(docxParagraph(session.summary, bold = false, sizeHalfPoints = 22))
            }
            append(docxParagraph("Transcript", bold = true, sizeHalfPoints = 26))
            segments.forEach { seg ->
                append(
                    docxParagraph(
                        "[${formatTimestamp(seg.startMs)} - ${formatTimestamp(seg.endMs)}] ${seg.speaker}",
                        bold = true,
                        sizeHalfPoints = 20
                    )
                )
                append(docxParagraph(seg.text, bold = false, sizeHalfPoints = 22))
                if (!seg.translatedText.isNullOrBlank()) {
                    append(docxParagraph("Translation: ${seg.translatedText}", bold = false, sizeHalfPoints = 20))
                }
            }
        }

        val documentXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                $paragraphs
                <w:sectPr/>
              </w:body>
            </w:document>
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("[Content_Types].xml"))
            zos.write(contentTypes.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("_rels/.rels"))
            zos.write(rels.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("word/document.xml"))
            zos.write(documentXml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return baos.toByteArray()
    }

    private fun docxParagraph(text: String, bold: Boolean, sizeHalfPoints: Int): String {
        val escaped = xmlEscape(text)
        val boldTag = if (bold) "<w:b/>" else ""
        return """
            <w:p>
              <w:r>
                <w:rPr>$boldTag<w:sz w:val="$sizeHalfPoints"/></w:rPr>
                <w:t xml:space="preserve">$escaped</w:t>
              </w:r>
            </w:p>
        """.trimIndent()
    }

    private fun writePdf(outFile: File, session: RecordingSession, segments: List<TranscriptSegment>) {
        val pdf = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 44f
        val maxWidth = (pageWidth - margin * 2).toInt()

        val titlePaint = Paint().apply {
            color = Color.parseColor("#111118")
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val metaPaint = Paint().apply {
            color = Color.parseColor("#525266")
            textSize = 10.5f
            isAntiAlias = true
        }
        val speakerPaint = Paint().apply {
            color = Color.parseColor("#6D28D9")
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        val bodyPaint = Paint().apply {
            color = Color.parseColor("#1E1E2A")
            textSize = 11.5f
            isAntiAlias = true
        }

        var pageNumber = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        var canvas: Canvas = page.canvas
        var y = 52f

        fun newPageIfNeeded(neededHeight: Float) {
            if (y + neededHeight > pageHeight - 48f) {
                pdf.finishPage(page)
                pageNumber++
                page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                canvas = page.canvas
                y = 52f
            }
        }

        canvas.drawText("SCRIBE STUDIO", margin, y, speakerPaint)
        y += 22f
        canvas.drawText(session.title, margin, y, titlePaint)
        y += 18f
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(session.createdAt))
        canvas.drawText(
            "${session.detectedLanguage}  •  ${formatDurationHuman(session.durationMs)}  •  ${session.wordCount} words  •  $dateStr",
            margin,
            y,
            metaPaint
        )
        y += 24f

        if (!session.summary.isNullOrBlank()) {
            canvas.drawText("AI Summary", margin, y, speakerPaint)
            y += 16f
            wrapText(session.summary, bodyPaint, maxWidth).forEach { line ->
                newPageIfNeeded(16f)
                canvas.drawText(line, margin, y, bodyPaint)
                y += 15f
            }
            y += 12f
        }

        segments.forEach { seg ->
            newPageIfNeeded(38f)
            val header = "${seg.speaker}   [${formatTimestamp(seg.startMs)} - ${formatTimestamp(seg.endMs)}]"
            canvas.drawText(header, margin, y, speakerPaint)
            y += 16f
            wrapText(seg.text, bodyPaint, maxWidth).forEach { line ->
                newPageIfNeeded(16f)
                canvas.drawText(line, margin, y, bodyPaint)
                y += 15f
            }
            if (!seg.translatedText.isNullOrBlank()) {
                wrapText("Translation: ${seg.translatedText}", metaPaint, maxWidth).forEach { line ->
                    newPageIfNeeded(15f)
                    canvas.drawText(line, margin, y, metaPaint)
                    y += 14f
                }
            }
            y += 10f
        }

        pdf.finishPage(page)
        FileOutputStream(outFile).use { fos ->
            pdf.writeTo(fos)
        }
        pdf.close()
    }

    private fun wrapText(text: String, paint: Paint, maxWidthPx: Int): List<String> {
        val lines = mutableListOf<String>()
        text.split("\n").forEach { paragraph ->
            val words = paragraph.split(" ")
            var current = StringBuilder()
            words.forEach { word ->
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(candidate) <= maxWidthPx) {
                    current = StringBuilder(candidate)
                } else {
                    if (current.isNotEmpty()) lines.add(current.toString())
                    current = StringBuilder(word)
                }
            }
            if (current.isNotEmpty()) lines.add(current.toString())
        }
        return lines.ifEmpty { listOf("") }
    }

    private fun formatSrtTime(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val hours = clamped / 3_600_000L
        val mins = (clamped % 3_600_000L) / 60_000L
        val secs = (clamped % 60_000L) / 1000L
        val millis = clamped % 1000L
        return "%02d:%02d:%02d,%03d".format(hours, mins, secs, millis)
    }

    private fun formatVttTime(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val hours = clamped / 3_600_000L
        val mins = (clamped % 3_600_000L) / 60_000L
        val secs = (clamped % 60_000L) / 1000L
        val millis = clamped % 1000L
        return "%02d:%02d:%02d.%03d".format(hours, mins, secs, millis)
    }

    private fun csvEscape(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        return "\"$escaped\""
    }

    private fun xmlEscape(value: String): String =
        value.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
}
