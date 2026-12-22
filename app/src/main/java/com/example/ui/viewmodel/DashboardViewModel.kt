package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiRepository
import com.example.data.ai.PlaceholderAiRepository
import com.example.data.audio.AudioImportHelper
import com.example.data.local.ScribeDatabase
import com.example.data.local.ScribeRepository
import com.example.data.model.RecordingSession
import com.example.data.model.SessionStatus
import com.example.data.model.TranscriptionLanguageMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class DashboardUiState(
    val sessions: List<RecordingSession> = emptyList(),
    val searchQuery: String = "",
    val totalRecordings: Int = 0,
    val totalWords: Int = 0,
    val totalDurationMs: Long = 0L,
    val storageUsageBytes: Long = 0L,
    val isCreatingSample: Boolean = false
)

class DashboardViewModel @JvmOverloads constructor(
    application: Application
) : AndroidViewModel(application) {

    private val repository = ScribeRepository(ScribeDatabase.getInstance(application).scribeDao())
    private val aiRepository: AiRepository = PlaceholderAiRepository()

    private val _searchQuery = MutableStateFlow("")
    private val _storageBytes = MutableStateFlow(0L)
    private val _isCreatingSample = MutableStateFlow(false)

    val isPlaceholderAi: Boolean = aiRepository.isPlaceholderMode
    val aiNoticeMessage: String = aiRepository.aiNoticeMessage

    @OptIn(ExperimentalCoroutinesApi::class)
    private val filteredSessionsFlow = _searchQuery.flatMapLatest { query ->
        repository.searchSessions(query)
    }

    val uiState: StateFlow<DashboardUiState> = combine(
        repository.observeAllSessions(),
        filteredSessionsFlow,
        _searchQuery,
        _storageBytes,
        _isCreatingSample
    ) { allSessions, filteredSessions, query, storage, creatingSample ->
        DashboardUiState(
            sessions = filteredSessions,
            searchQuery = query,
            totalRecordings = allSessions.size,
            totalWords = allSessions.sumOf { it.wordCount },
            totalDurationMs = allSessions.sumOf { it.durationMs },
            storageUsageBytes = storage,
            isCreatingSample = creatingSample
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DashboardUiState()
    )

    init {
        refreshStorageUsage()
    }

    fun refreshStorageUsage() {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                AudioImportHelper.calculateDirectorySizeBytes(getApplication())
            }
            _storageBytes.value = bytes
        }
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun deleteSession(session: RecordingSession) {
        viewModelScope.launch {
            repository.deleteSession(session)
            refreshStorageUsage()
        }
    }

    fun createSampleSession(onCreated: (String) -> Unit) {
        if (_isCreatingSample.value) return
        viewModelScope.launch {
            _isCreatingSample.value = true
            try {
                val context = getApplication<Application>()
                val wavFile = withContext(Dispatchers.IO) {
                    AudioImportHelper.createPlayableDemoWav(context, "khmer_english_review")
                }
                val durationMs = withContext(Dispatchers.IO) {
                    AudioImportHelper.extractDurationMs(wavFile)
                }
                val peaks = withContext(Dispatchers.IO) {
                    AudioImportHelper.extractWaveformPeaks(wavFile)
                }
                val sessionId = UUID.randomUUID().toString()
                val aiResult = aiRepository.transcribeAudio(
                    sessionId = sessionId,
                    audioFile = wavFile,
                    fileName = "Product_Sync_KM_EN.wav",
                    durationMs = durationMs,
                    languageMode = TranscriptionLanguageMode.KHMER_ENGLISH,
                    enableDiarization = true
                )
                aiResult.onSuccess { output ->
                    val session = RecordingSession(
                        id = sessionId,
                        title = "Bilingual Review (KM/EN)",
                        fileName = "Product_Sync_KM_EN.wav",
                        audioFilePath = wavFile.absolutePath,
                        mimeType = "audio/wav",
                        fileSizeBytes = wavFile.length(),
                        durationMs = durationMs,
                        detectedLanguage = output.detectedLanguage,
                        wordCount = 0,
                        speakerCount = 2,
                        status = SessionStatus.COMPLETED,
                        summary = output.summary,
                        waveformPeaks = peaks
                    )
                    repository.saveSessionWithSegments(session, output.segments)
                    refreshStorageUsage()
                    onCreated(sessionId)
                }
            } finally {
                _isCreatingSample.value = false
            }
        }
    }
}
