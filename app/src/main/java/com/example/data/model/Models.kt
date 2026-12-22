package com.example.data.model

import java.util.UUID

enum class TranscriptionLanguageMode(val label: String, val code: String) {
    AUTO("Auto-Detect", "auto"),
    ENGLISH("English", "en"),
    KHMER("Khmer (ខ្មែរ)", "km"),
    KHMER_ENGLISH("Khmer + English", "km-en"),
    MULTILINGUAL("Multilingual", "multi")
}

enum class SessionStatus(val label: String) {
    COMPLETED("Completed"),
    PROCESSING("Processing"),
    DRAFT("Draft"),
    FAILED("Failed")
}

enum class ExportFormat(
    val extension: String,
    val mimeType: String,
    val title: String,
    val subtitle: String
) {
    TXT("txt", "text/plain", "Plain Text", "Speaker-labeled transcript"),
    DOCX(
        "docx",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "Word Document",
        "Formatted .docx document"
    ),
    PDF("pdf", "application/pdf", "Printable PDF", "Studio-styled transcript report"),
    SRT("srt", "application/x-subrip", "SubRip Subtitles", "Video subtitle timecodes"),
    VTT("vtt", "text/vtt", "WebVTT Subtitles", "Web video captions"),
    JSON("json", "application/json", "Structured JSON", "Includes word-level timings"),
    CSV("csv", "text/csv", "Spreadsheet CSV", "Speaker & timestamp table")
}

data class WordTiming(
    val word: String,
    val startMs: Long,
    val endMs: Long
)

data class TranscriptSegment(
    val id: String = UUID.randomUUID().toString(),
    val sessionId: String,
    val speaker: String,
    val text: String,
    val translatedText: String? = null,
    val startMs: Long,
    val endMs: Long,
    val words: List<WordTiming> = emptyList(),
    val orderIndex: Int = 0
)

data class RecordingSession(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val fileName: String,
    val audioFilePath: String?,
    val mimeType: String,
    val fileSizeBytes: Long,
    val durationMs: Long,
    val detectedLanguage: String,
    val wordCount: Int,
    val speakerCount: Int,
    val status: SessionStatus,
    val summary: String? = null,
    val waveformPeaks: List<Float> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class SpeakerStat(
    val speaker: String,
    val durationMs: Long,
    val wordCount: Int,
    val percentage: Float
)

data class BatchQueueItem(
    val id: String = UUID.randomUUID().toString(),
    val fileName: String,
    val filePath: String,
    val mimeType: String,
    val fileSizeBytes: Long,
    val durationMs: Long,
    val status: SessionStatus = SessionStatus.PROCESSING,
    val errorMessage: String? = null
)

data class TranscriptionOutput(
    val detectedLanguage: String,
    val segments: List<TranscriptSegment>,
    val summary: String
)

fun formatTimestamp(ms: Long, includeMillis: Boolean = false): String {
    val clamped = ms.coerceAtLeast(0L)
    val totalSeconds = clamped / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    val millis = clamped % 1000L
    return if (hours > 0) {
        if (includeMillis) {
            "%02d:%02d:%02d.%03d".format(hours, minutes, seconds, millis)
        } else {
            "%02d:%02d:%02d".format(hours, minutes, seconds)
        }
    } else {
        if (includeMillis) {
            "%02d:%02d.%03d".format(minutes, seconds, millis)
        } else {
            "%02d:%02d".format(minutes, seconds)
        }
    }
}

fun formatDurationHuman(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return when {
        hours > 0 -> "${hours}h ${minutes}m"
        minutes > 0 -> "${minutes}m ${seconds}s"
        else -> "${seconds}s"
    }
}

fun formatFileSize(bytes: Long): String {
    return when {
        bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> "%.1f KB".format(bytes / 1024.0)
        else -> "$bytes B"
    }
}
