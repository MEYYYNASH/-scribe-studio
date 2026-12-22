package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.model.RecordingSession
import com.example.data.model.SessionStatus
import com.example.data.model.TranscriptSegment
import com.example.data.model.WordTiming
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val fileName: String,
    val audioFilePath: String?,
    val mimeType: String,
    val fileSizeBytes: Long,
    val durationMs: Long,
    val detectedLanguage: String,
    val wordCount: Int,
    val speakerCount: Int,
    val status: String,
    val summary: String?,
    val waveformPeaksJson: String,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(
    tableName = "segments",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class SegmentEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val speaker: String,
    val text: String,
    val translatedText: String?,
    val startMs: Long,
    val endMs: Long,
    val wordsJson: String,
    val orderIndex: Int
)

fun SessionEntity.toDomain(): RecordingSession {
    val peaks = runCatching {
        val arr = JSONArray(waveformPeaksJson)
        (0 until arr.length()).map { arr.getDouble(it).toFloat() }
    }.getOrDefault(emptyList())

    val sessionStatus = SessionStatus.entries.firstOrNull { it.name == status } ?: SessionStatus.COMPLETED

    return RecordingSession(
        id = id,
        title = title,
        fileName = fileName,
        audioFilePath = audioFilePath,
        mimeType = mimeType,
        fileSizeBytes = fileSizeBytes,
        durationMs = durationMs,
        detectedLanguage = detectedLanguage,
        wordCount = wordCount,
        speakerCount = speakerCount,
        status = sessionStatus,
        summary = summary,
        waveformPeaks = peaks,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}

fun RecordingSession.toEntity(): SessionEntity {
    val arr = JSONArray()
    waveformPeaks.forEach { arr.put(it.toDouble()) }
    return SessionEntity(
        id = id,
        title = title,
        fileName = fileName,
        audioFilePath = audioFilePath,
        mimeType = mimeType,
        fileSizeBytes = fileSizeBytes,
        durationMs = durationMs,
        detectedLanguage = detectedLanguage,
        wordCount = wordCount,
        speakerCount = speakerCount,
        status = status.name,
        summary = summary,
        waveformPeaksJson = arr.toString(),
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}

fun SegmentEntity.toDomain(): TranscriptSegment {
    val wordsList = runCatching {
        val arr = JSONArray(wordsJson)
        (0 until arr.length()).map { i ->
            val obj = arr.getJSONObject(i)
            WordTiming(
                word = obj.getString("w"),
                startMs = obj.getLong("s"),
                endMs = obj.getLong("e")
            )
        }
    }.getOrDefault(emptyList())

    return TranscriptSegment(
        id = id,
        sessionId = sessionId,
        speaker = speaker,
        text = text,
        translatedText = translatedText,
        startMs = startMs,
        endMs = endMs,
        words = wordsList,
        orderIndex = orderIndex
    )
}

fun TranscriptSegment.toEntity(): SegmentEntity {
    val arr = JSONArray()
    words.forEach { w ->
        arr.put(
            JSONObject().apply {
                put("w", w.word)
                put("s", w.startMs)
                put("e", w.endMs)
            }
        )
    }
    return SegmentEntity(
        id = id,
        sessionId = sessionId,
        speaker = speaker,
        text = text,
        translatedText = translatedText,
        startMs = startMs,
        endMs = endMs,
        wordsJson = arr.toString(),
        orderIndex = orderIndex
    )
}
