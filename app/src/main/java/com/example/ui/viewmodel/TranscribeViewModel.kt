package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiRepository
import com.example.data.ai.PlaceholderAiRepository
import com.example.data.audio.AudioImportHelper
import com.example.data.audio.AudioRecorderController
import com.example.data.audio.RecordingState
import com.example.data.local.ScribeDatabase
import com.example.data.local.ScribeRepository
import com.example.data.model.BatchQueueItem
import com.example.data.model.RecordingSession
import com.example.data.model.SessionStatus
import com.example.data.model.TranscriptionLanguageMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class TranscribeUiState(
    val selectedLanguage: TranscriptionLanguageMode = TranscriptionLanguageMode.AUTO,
    val enableDiarization: Boolean = true,
    val enableWordTimestamps: Boolean = true,
    val enableLiveTranscription: Boolean = true,
    val isProcessing: Boolean = false,
    val processingLabel: String = "",
    val batchItems: List<BatchQueueItem> = emptyList(),
    val errorMessage: String? = null
)

class TranscribeViewModel @JvmOverloads constructor(
    application: Application
) : AndroidViewModel(application) {

    private val repository = ScribeRepository(ScribeDatabase.getInstance(application).scribeDao())
    private val aiRepository: AiRepository = PlaceholderAiRepository()
    private val recorderController = AudioRecorderController(application, viewModelScope)

    val recordingState: StateFlow<RecordingState> = recorderController.state
    val aiNoticeMessage: String = aiRepository.aiNoticeMessage

    private val _uiState = MutableStateFlow(TranscribeUiState())
    val uiState: StateFlow<TranscribeUiState> = _uiState.asStateFlow()

    fun setLanguageMode(mode: TranscriptionLanguageMode) {
        _uiState.value = _uiState.value.copy(selectedLanguage = mode)
    }

    fun setDiarization(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(enableDiarization = enabled)
    }

    fun setWordTimestamps(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(enableWordTimestamps = enabled)
    }

    fun setLiveTranscription(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(enableLiveTranscription = enabled)
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
        recorderController.clearError()
    }

    fun startRecording() {
        val current = _uiState.value
        recorderController.startRecording(
            enableLiveTranscription = current.enableLiveTranscription,
            languageTag = current.selectedLanguage.code
        )
    }

    fun pauseRecording() = recorderController.pauseRecording()

    fun resumeRecording() = recorderController.resumeRecording()

    fun stopAndTranscribeRecording(onSessionReady: (String) -> Unit) {
        val liveText = buildString {
            val st = recorderController.state.value
            append(st.liveTranscript)
            if (st.partialTranscript.isNotBlank()) {
                if (isNotEmpty()) append(" ")
                append(st.partialTranscript)
            }
        }.trim()
        val elapsedMs = recorderController.state.value.elapsedMs
        val recordedFile = recorderController.stopRecording()

        if (recordedFile == null) {
            _uiState.value = _uiState.value.copy(
                errorMessage = "Recording file was empty. Please try speaking into the microphone."
            )
            return
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isProcessing = true,
                processingLabel = "Analyzing recorded audio & diarizing speakers..."
            )
            try {
                val durationMs = withContext(Dispatchers.IO) {
                    AudioImportHelper.extractDurationMs(recordedFile).coerceAtLeast(elapsedMs)
                }
                val peaks = withContext(Dispatchers.IO) {
                    AudioImportHelper.extractWaveformPeaks(recordedFile)
                }
                val sessionId = createAndSaveSession(
                    file = recordedFile,
                    displayName = recordedFile.name,
                    mimeType = "audio/mp4",
                    durationMs = durationMs,
                    peaks = peaks,
                    liveDraftText = liveText.ifBlank { null }
                )
                recorderController.reset()
                onSessionReady(sessionId)
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    errorMessage = e.localizedMessage ?: "Failed to transcribe recording."
                )
            } finally {
                _uiState.value = _uiState.value.copy(isProcessing = false, processingLabel = "")
            }
        }
    }

    fun importAndTranscribeUris(uris: List<Uri>, onLastSessionReady: (String) -> Unit) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isProcessing = true,
                errorMessage = null,
                batchItems = emptyList()
            )
            var lastCreatedId: String? = null

            try {
                val context = getApplication<Application>()
                for ((index, uri) in uris.withIndex()) {
                    _uiState.value = _uiState.value.copy(
                        processingLabel = "Importing & transcribing file ${index + 1} of ${uris.size}..."
                    )
                    val imported = AudioImportHelper.importFromUri(context, uri)
                    imported.onSuccess { meta ->
                        val item = BatchQueueItem(
                            fileName = meta.originalName,
                            filePath = meta.file.absolutePath,
                            mimeType = meta.mimeType,
                            fileSizeBytes = meta.sizeBytes,
                            durationMs = meta.durationMs,
                            status = SessionStatus.PROCESSING
                        )
                        _uiState.value = _uiState.value.copy(batchItems = _uiState.value.batchItems + item)
                        val sessionId = createAndSaveSession(
                            file = meta.file,
                            displayName = meta.originalName,
                            mimeType = meta.mimeType,
                            durationMs = meta.durationMs,
                            peaks = meta.waveformPeaks
                        )
                        lastCreatedId = sessionId
                        _uiState.value = _uiState.value.copy(
                            batchItems = _uiState.value.batchItems.map {
                                if (it.id == item.id) it.copy(status = SessionStatus.COMPLETED) else it
                            }
                        )
                    }.onFailure { err ->
                        val failedItem = BatchQueueItem(
                            fileName = uri.lastPathSegment ?: "audio_file",
                            filePath = "",
                            mimeType = "",
                            fileSizeBytes = 0L,
                            durationMs = 0L,
                            status = SessionStatus.FAILED,
                            errorMessage = err.localizedMessage
                        )
                        _uiState.value = _uiState.value.copy(
                            batchItems = _uiState.value.batchItems + failedItem,
                            errorMessage = err.localizedMessage ?: "Audio import failed."
                        )
                    }
                }
                if (uris.size == 1 && lastCreatedId != null) {
                    onLastSessionReady(lastCreatedId!!)
                }
            } finally {
                _uiState.value = _uiState.value.copy(isProcessing = false, processingLabel = "")
            }
        }
    }

    private suspend fun createAndSaveSession(
        file: File,
        displayName: String,
        mimeType: String,
        durationMs: Long,
        peaks: List<Float>,
        liveDraftText: String? = null
    ): String {
        val sessionId = UUID.randomUUID().toString()
        val cfg = _uiState.value
        val output = aiRepository.transcribeAudio(
            sessionId = sessionId,
            audioFile = file,
            fileName = displayName,
            durationMs = durationMs,
            languageMode = cfg.selectedLanguage,
            enableDiarization = cfg.enableDiarization,
            liveDraftText = liveDraftText
        ).getOrThrow()

        val finalSegments = if (cfg.enableWordTimestamps) {
            output.segments
        } else {
            output.segments.map { it.copy(words = emptyList()) }
        }

        val cleanTitle = displayName.substringBeforeLast('.').replace('_', ' ').ifBlank { "Untitled Recording" }
        val session = RecordingSession(
            id = sessionId,
            title = cleanTitle,
            fileName = displayName,
            audioFilePath = file.absolutePath,
            mimeType = mimeType,
            fileSizeBytes = file.length(),
            durationMs = durationMs,
            detectedLanguage = output.detectedLanguage,
            wordCount = 0,
            speakerCount = finalSegments.map { it.speaker }.distinct().size,
            status = SessionStatus.COMPLETED,
            summary = output.summary,
            waveformPeaks = peaks
        )
        repository.saveSessionWithSegments(session, finalSegments)
        return sessionId
    }

    override fun onCleared() {
        super.onCleared()
        recorderController.reset()
    }
}
