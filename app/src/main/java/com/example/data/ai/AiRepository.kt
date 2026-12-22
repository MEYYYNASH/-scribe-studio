package com.example.data.ai

import com.example.data.model.TranscriptSegment
import com.example.data.model.TranscriptionLanguageMode
import com.example.data.model.TranscriptionOutput
import java.io.File

interface AiRepository {
    val isPlaceholderMode: Boolean
    val aiNoticeMessage: String

    suspend fun transcribeAudio(
        sessionId: String,
        audioFile: File?,
        fileName: String,
        durationMs: Long,
        languageMode: TranscriptionLanguageMode,
        enableDiarization: Boolean,
        liveDraftText: String? = null
    ): Result<TranscriptionOutput>

    suspend fun summarizeTranscript(
        segments: List<TranscriptSegment>,
        language: String
    ): Result<String>

    suspend fun translateTranscript(
        segments: List<TranscriptSegment>,
        targetLanguage: String
    ): Result<List<String>>

    suspend fun cleanupTranscript(
        segments: List<TranscriptSegment>
    ): Result<List<String>>
}
