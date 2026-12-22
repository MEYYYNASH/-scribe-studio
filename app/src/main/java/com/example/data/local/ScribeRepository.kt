package com.example.data.local

import com.example.data.model.RecordingSession
import com.example.data.model.TranscriptSegment
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File

class ScribeRepository(private val dao: ScribeDao) {

    fun observeAllSessions(): Flow<List<RecordingSession>> =
        dao.observeAllSessions().map { list -> list.map { it.toDomain() } }

    fun observeSession(sessionId: String): Flow<RecordingSession?> =
        dao.observeSession(sessionId).map { it?.toDomain() }

    fun observeSegments(sessionId: String): Flow<List<TranscriptSegment>> =
        dao.observeSegments(sessionId).map { list -> list.map { it.toDomain() } }

    fun searchSessions(query: String): Flow<List<RecordingSession>> {
        val trimmed = query.trim()
        return if (trimmed.isEmpty()) {
            observeAllSessions()
        } else {
            dao.searchSessions(trimmed).map { list -> list.map { it.toDomain() } }
        }
    }

    suspend fun saveSessionWithSegments(
        session: RecordingSession,
        segments: List<TranscriptSegment>
    ) {
        val normalized = normalizeSessionStats(session, segments)
        dao.replaceSessionAndSegments(
            session = normalized.toEntity(),
            segments = segments.mapIndexed { idx, seg ->
                seg.copy(sessionId = normalized.id, orderIndex = idx).toEntity()
            }
        )
    }

    suspend fun updateSegmentsAndRecalculate(
        sessionId: String,
        segments: List<TranscriptSegment>,
        summaryOverride: String? = null
    ) {
        val existing = dao.getSession(sessionId)?.toDomain() ?: return
        val updatedSession = normalizeSessionStats(
            existing.copy(
                summary = summaryOverride ?: existing.summary,
                updatedAt = System.currentTimeMillis()
            ),
            segments
        )
        dao.replaceSessionAndSegments(
            session = updatedSession.toEntity(),
            segments = segments.mapIndexed { idx, seg ->
                seg.copy(sessionId = sessionId, orderIndex = idx).toEntity()
            }
        )
    }

    suspend fun updateSessionSummary(sessionId: String, summary: String) {
        val existing = dao.getSession(sessionId)?.toDomain() ?: return
        dao.upsertSession(
            existing.copy(summary = summary, updatedAt = System.currentTimeMillis()).toEntity()
        )
    }

    suspend fun updateSessionTitle(sessionId: String, title: String) {
        val existing = dao.getSession(sessionId)?.toDomain() ?: return
        dao.upsertSession(
            existing.copy(title = title.trim().ifBlank { existing.fileName }, updatedAt = System.currentTimeMillis())
                .toEntity()
        )
    }

    suspend fun deleteSession(session: RecordingSession) {
        session.audioFilePath?.let { path ->
            runCatching { File(path).delete() }
        }
        dao.deleteSession(session.id)
    }

    private fun normalizeSessionStats(
        session: RecordingSession,
        segments: List<TranscriptSegment>
    ): RecordingSession {
        val words = segments.sumOf { seg ->
            seg.text.trim().split(Regex("\\s+")).count { it.isNotBlank() }
        }
        val speakers = segments.map { it.speaker.trim() }.filter { it.isNotBlank() }.distinct().size
        return session.copy(
            wordCount = words,
            speakerCount = speakers.coerceAtLeast(if (segments.isEmpty()) 0 else 1)
        )
    }
}
