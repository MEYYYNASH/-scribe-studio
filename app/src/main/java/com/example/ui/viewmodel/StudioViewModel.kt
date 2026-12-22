package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiRepository
import com.example.data.ai.PlaceholderAiRepository
import com.example.data.audio.AudioPlayerController
import com.example.data.audio.PlaybackState
import com.example.data.export.ExportResult
import com.example.data.export.TranscriptExporter
import com.example.data.local.ScribeDatabase
import com.example.data.local.ScribeRepository
import com.example.data.model.ExportFormat
import com.example.data.model.RecordingSession
import com.example.data.model.SpeakerStat
import com.example.data.model.TranscriptSegment
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class StudioUiState(
    val session: RecordingSession? = null,
    val segments: List<TranscriptSegment> = emptyList(),
    val speakerStats: List<SpeakerStat> = emptyList(),
    val searchQuery: String = "",
    val isAiBusy: Boolean = false,
    val aiStatusMessage: String? = null,
    val lastSavedAtMs: Long = 0L,
    val errorMessage: String? = null
)

class StudioViewModel @JvmOverloads constructor(
    application: Application
) : AndroidViewModel(application) {

    private val repository = ScribeRepository(ScribeDatabase.getInstance(application).scribeDao())
    private val aiRepository: AiRepository = PlaceholderAiRepository()
    private val playerController = AudioPlayerController(viewModelScope)

    val playbackState: StateFlow<PlaybackState> = playerController.state
    val aiNoticeMessage: String = aiRepository.aiNoticeMessage

    private val _sessionId = MutableStateFlow<String?>(null)
    private val _searchQuery = MutableStateFlow("")
    private val _isAiBusy = MutableStateFlow(false)
    private val _aiStatusMessage = MutableStateFlow<String?>(null)
    private val _errorMessage = MutableStateFlow<String?>(null)
    private val _lastSavedAtMs = MutableStateFlow(0L)

    private val _exportEvent = MutableSharedFlow<ExportResult>()
    val exportEvent: SharedFlow<ExportResult> = _exportEvent.asSharedFlow()

    private val _sessionState = MutableStateFlow<RecordingSession?>(null)
    private val _segmentsState = MutableStateFlow<List<TranscriptSegment>>(emptyList())

    val uiState: StateFlow<StudioUiState> = combine(
        _sessionState,
        _segmentsState,
        _searchQuery,
        _isAiBusy,
        _aiStatusMessage,
        _lastSavedAtMs,
        _errorMessage
    ) { values ->
        val session = values[0] as RecordingSession?
        @Suppress("UNCHECKED_CAST")
        val segments = values[1] as List<TranscriptSegment>
        val query = values[2] as String
        val busy = values[3] as Boolean
        val status = values[4] as String?
        val savedAt = values[5] as Long
        val error = values[6] as String?

        StudioUiState(
            session = session,
            segments = segments,
            speakerStats = computeSpeakerStats(segments),
            searchQuery = query,
            isAiBusy = busy,
            aiStatusMessage = status,
            lastSavedAtMs = savedAt,
            errorMessage = error
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StudioUiState()
    )

    private var loadedAudioKey: String? = null

    fun loadSession(sessionId: String) {
        if (_sessionId.value == sessionId) return
        _sessionId.value = sessionId
        viewModelScope.launch {
            repository.observeSession(sessionId).collect { session ->
                _sessionState.value = session
                if (session != null) {
                    val audioKey = "${session.id}:${session.audioFilePath}:${session.durationMs}"
                    if (loadedAudioKey != audioKey) {
                        loadedAudioKey = audioKey
                        playerController.load(session.audioFilePath, session.durationMs)
                    }
                }
            }
        }
        viewModelScope.launch {
            repository.observeSegments(sessionId).collect { segments ->
                _segmentsState.value = segments
            }
        }
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun clearMessages() {
        _errorMessage.value = null
        _aiStatusMessage.value = null
    }

    // Playback Controls
    fun togglePlayPause() = playerController.togglePlayPause()
    fun seekTo(ms: Long) = playerController.seekTo(ms)
    fun skipBy(deltaMs: Long) = playerController.skipBy(deltaMs)
    fun setSpeed(speed: Float) = playerController.setSpeed(speed)
    fun setVolume(volume: Float) = playerController.setVolume(volume)

    // Transcript Editing (Auto-saved)
    fun updateTitle(title: String) {
        val sid = _sessionId.value ?: return
        viewModelScope.launch {
            repository.updateSessionTitle(sid, title)
            _lastSavedAtMs.value = System.currentTimeMillis()
        }
    }

    fun updateSegmentText(segmentId: String, newText: String) {
        val sid = _sessionId.value ?: return
        val current = _segmentsState.value
        val updated = current.map { seg ->
            if (seg.id == segmentId) {
                seg.copy(
                    text = newText,
                    words = PlaceholderAiRepository.buildWordTimings(newText, seg.startMs, seg.endMs)
                )
            } else {
                seg
            }
        }
        saveUpdatedSegments(sid, updated)
    }

    fun updateSegmentSpeaker(segmentId: String, newSpeaker: String) {
        val sid = _sessionId.value ?: return
        val updated = _segmentsState.value.map { seg ->
            if (seg.id == segmentId) seg.copy(speaker = newSpeaker.trim().ifBlank { "Speaker 1" }) else seg
        }
        saveUpdatedSegments(sid, updated)
    }

    fun deleteSegment(segmentId: String) {
        val sid = _sessionId.value ?: return
        val updated = _segmentsState.value.filterNot { it.id == segmentId }
        saveUpdatedSegments(sid, updated)
    }

    fun mergeSegmentWithNext(segmentId: String) {
        val sid = _sessionId.value ?: return
        val list = _segmentsState.value.toMutableList()
        val idx = list.indexOfFirst { it.id == segmentId }
        if (idx < 0 || idx >= list.lastIndex) return
        val first = list[idx]
        val second = list[idx + 1]
        val combinedText = "${first.text.trim()} ${second.text.trim()}".trim()
        val merged = first.copy(
            text = combinedText,
            endMs = maxOf(first.endMs, second.endMs),
            translatedText = listOfNotNull(first.translatedText, second.translatedText)
                .takeIf { it.isNotEmpty() }?.joinToString(" "),
            words = PlaceholderAiRepository.buildWordTimings(
                combinedText,
                first.startMs,
                maxOf(first.endMs, second.endMs)
            )
        )
        list[idx] = merged
        list.removeAt(idx + 1)
        saveUpdatedSegments(sid, list)
    }

    private fun saveUpdatedSegments(sessionId: String, updated: List<TranscriptSegment>) {
        _segmentsState.value = updated
        viewModelScope.launch {
            repository.updateSegmentsAndRecalculate(sessionId, updated)
            _lastSavedAtMs.value = System.currentTimeMillis()
        }
    }

    // AI Tools
    fun generateAiSummary() {
        val session = _sessionState.value ?: return
        val segments = _segmentsState.value
        if (segments.isEmpty()) return
        viewModelScope.launch {
            _isAiBusy.value = true
            aiRepository.summarizeTranscript(segments, session.detectedLanguage)
                .onSuccess { summary ->
                    repository.updateSessionSummary(session.id, summary)
                    _aiStatusMessage.value = "AI Summary updated."
                    _lastSavedAtMs.value = System.currentTimeMillis()
                }
                .onFailure {
                    _errorMessage.value = it.localizedMessage ?: "Failed to generate summary."
                }
            _isAiBusy.value = false
        }
    }

    fun translateTranscript(targetLanguage: String) {
        val sid = _sessionId.value ?: return
        val segments = _segmentsState.value
        if (segments.isEmpty()) return
        viewModelScope.launch {
            _isAiBusy.value = true
            aiRepository.translateTranscript(segments, targetLanguage)
                .onSuccess { translations ->
                    val updated = segments.mapIndexed { idx, seg ->
                        seg.copy(translatedText = translations.getOrNull(idx))
                    }
                    saveUpdatedSegments(sid, updated)
                    _aiStatusMessage.value = "Translated ${updated.size} segments to $targetLanguage."
                }
                .onFailure {
                    _errorMessage.value = it.localizedMessage ?: "Translation failed."
                }
            _isAiBusy.value = false
        }
    }

    fun cleanupTranscript() {
        val sid = _sessionId.value ?: return
        val segments = _segmentsState.value
        if (segments.isEmpty()) return
        viewModelScope.launch {
            _isAiBusy.value = true
            aiRepository.cleanupTranscript(segments)
                .onSuccess { cleaned ->
                    val updated = segments.mapIndexed { idx, seg ->
                        val nextText = cleaned.getOrNull(idx) ?: seg.text
                        seg.copy(
                            text = nextText,
                            words = PlaceholderAiRepository.buildWordTimings(nextText, seg.startMs, seg.endMs)
                        )
                    }
                    saveUpdatedSegments(sid, updated)
                    _aiStatusMessage.value = "Punctuation & formatting cleaned up."
                }
                .onFailure {
                    _errorMessage.value = it.localizedMessage ?: "Cleanup failed."
                }
            _isAiBusy.value = false
        }
    }

    fun export(format: ExportFormat) {
        val session = _sessionState.value ?: return
        val segments = _segmentsState.value
        viewModelScope.launch {
            TranscriptExporter.exportSession(
                context = getApplication(),
                session = session,
                segments = segments,
                format = format
            ).onSuccess { result ->
                _exportEvent.emit(result)
            }.onFailure {
                _errorMessage.value = it.localizedMessage ?: "Export failed."
            }
        }
    }

    private fun computeSpeakerStats(segments: List<TranscriptSegment>): List<SpeakerStat> {
        if (segments.isEmpty()) return emptyList()
        val totalDur = segments.sumOf { (it.endMs - it.startMs).coerceAtLeast(1L) }.coerceAtLeast(1L)
        return segments.groupBy { it.speaker }
            .map { (speaker, list) ->
                val dur = list.sumOf { (it.endMs - it.startMs).coerceAtLeast(1L) }
                val words = list.sumOf { seg ->
                    seg.text.trim().split(Regex("\\s+")).count { it.isNotBlank() }
                }
                SpeakerStat(
                    speaker = speaker,
                    durationMs = dur,
                    wordCount = words,
                    percentage = (dur.toFloat() / totalDur.toFloat()).coerceIn(0f, 1f)
                )
            }
            .sortedByDescending { it.durationMs }
    }

    override fun onCleared() {
        super.onCleared()
        playerController.release()
    }
}
