package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ScribeDao {
    @Query("SELECT * FROM sessions ORDER BY createdAt DESC")
    fun observeAllSessions(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE id = :sessionId LIMIT 1")
    fun observeSession(sessionId: String): Flow<SessionEntity?>

    @Query("SELECT * FROM sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSession(sessionId: String): SessionEntity?

    @Query("SELECT * FROM segments WHERE sessionId = :sessionId ORDER BY orderIndex ASC, startMs ASC")
    fun observeSegments(sessionId: String): Flow<List<SegmentEntity>>

    @Query("SELECT * FROM segments WHERE sessionId = :sessionId ORDER BY orderIndex ASC, startMs ASC")
    suspend fun getSegments(sessionId: String): List<SegmentEntity>

    @Query(
        """
        SELECT DISTINCT s.* FROM sessions s
        LEFT JOIN segments seg ON s.id = seg.sessionId
        WHERE s.title LIKE '%' || :query || '%'
           OR s.fileName LIKE '%' || :query || '%'
           OR seg.text LIKE '%' || :query || '%'
        ORDER BY s.createdAt DESC
        """
    )
    fun searchSessions(query: String): Flow<List<SessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: SessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSegments(segments: List<SegmentEntity>)

    @Query("DELETE FROM segments WHERE sessionId = :sessionId")
    suspend fun deleteSegmentsForSession(sessionId: String)

    @Query("DELETE FROM segments WHERE id = :segmentId")
    suspend fun deleteSegment(segmentId: String)

    @Query("DELETE FROM sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: String)

    @Transaction
    suspend fun replaceSessionAndSegments(session: SessionEntity, segments: List<SegmentEntity>) {
        upsertSession(session)
        deleteSegmentsForSession(session.id)
        upsertSegments(segments)
    }
}
