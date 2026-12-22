package com.example.data.audio

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

private const val TAG = "AudioEngine"
const val MAX_AUDIO_SIZE_BYTES = 100L * 1024L * 1024L // 100 MB
val SUPPORTED_AUDIO_EXTENSIONS = setOf("mp3", "wav", "m4a", "webm", "ogg", "flac")

data class RecordingState(
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val elapsedMs: Long = 0L,
    val liveAmplitudes: List<Float> = emptyList(),
    val liveTranscript: String = "",
    val partialTranscript: String = "",
    val outputFile: File? = null,
    val errorMessage: String? = null
)

data class PlaybackState(
    val isPlaying: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1.0f,
    val volume: Float = 1.0f,
    val isAudioFileAvailable: Boolean = false
)

data class ImportedAudioMetadata(
    val file: File,
    val originalName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val waveformPeaks: List<Float>
)

class AudioRecorderController(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private var recorder: MediaRecorder? = null
    private var meterJob: Job? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var isLiveSttEnabled = false

    private val _state = MutableStateFlow(RecordingState())
    val state: StateFlow<RecordingState> = _state.asStateFlow()

    private val accumulatedLines = mutableListOf<String>()
    private var startTimeMs = 0L
    private var accumulatedDurationMs = 0L

    fun startRecording(enableLiveTranscription: Boolean, languageTag: String) {
        if (_state.value.isRecording) return
        val dir = File(context.filesDir, "recordings").apply { mkdirs() }
        val outFile = File(dir, "rec_${System.currentTimeMillis()}.m4a")
        accumulatedLines.clear()
        accumulatedDurationMs = 0L
        isLiveSttEnabled = enableLiveTranscription

        try {
            val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mediaRecorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(128_000)
                setAudioSamplingRate(44_100)
                setOutputFile(outFile.absolutePath)
                prepare()
                start()
            }
            recorder = mediaRecorder
            startTimeMs = System.currentTimeMillis()
            _state.value = RecordingState(
                isRecording = true,
                isPaused = false,
                elapsedMs = 0L,
                liveAmplitudes = emptyList(),
                outputFile = outFile
            )
            startMetering()
            if (enableLiveTranscription) {
                startLiveSpeechRecognition(languageTag)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start MediaRecorder", e)
            runCatching { recorder?.release() }
            recorder = null
            _state.value = _state.value.copy(
                isRecording = false,
                errorMessage = "Unable to start microphone: ${e.localizedMessage ?: "Hardware unavailable"}"
            )
        }
    }

    fun pauseRecording() {
        val current = _state.value
        if (!current.isRecording || current.isPaused) return
        runCatching {
            recorder?.pause()
            accumulatedDurationMs += (System.currentTimeMillis() - startTimeMs)
            _state.value = current.copy(isPaused = true)
        }.onFailure {
            Log.w(TAG, "Pause unsupported or failed", it)
        }
    }

    fun resumeRecording() {
        val current = _state.value
        if (!current.isRecording || !current.isPaused) return
        runCatching {
            recorder?.resume()
            startTimeMs = System.currentTimeMillis()
            _state.value = current.copy(isPaused = false)
        }.onFailure {
            Log.w(TAG, "Resume unsupported or failed", it)
        }
    }

    fun stopRecording(): File? {
        meterJob?.cancel()
        meterJob = null
        stopLiveSpeechRecognition()

        val current = _state.value
        val finalElapsed = if (current.isPaused) {
            accumulatedDurationMs
        } else {
            accumulatedDurationMs + (System.currentTimeMillis() - startTimeMs)
        }.coerceAtLeast(1000L)

        runCatching {
            recorder?.stop()
        }
        runCatching {
            recorder?.release()
        }
        recorder = null

        val combinedLive = buildString {
            if (accumulatedLines.isNotEmpty()) append(accumulatedLines.joinToString(" "))
            if (current.partialTranscript.isNotBlank()) {
                if (isNotEmpty()) append(" ")
                append(current.partialTranscript)
            }
        }.trim()

        _state.value = current.copy(
            isRecording = false,
            isPaused = false,
            elapsedMs = finalElapsed,
            liveTranscript = combinedLive,
            partialTranscript = ""
        )
        return current.outputFile?.takeIf { it.exists() && it.length() > 0L }
    }

    fun clearError() {
        _state.value = _state.value.copy(errorMessage = null)
    }

    fun reset() {
        if (_state.value.isRecording) stopRecording()
        _state.value = RecordingState()
    }

    private fun startMetering() {
        meterJob?.cancel()
        meterJob = scope.launch {
            while (isActive && _state.value.isRecording) {
                val cur = _state.value
                if (!cur.isPaused) {
                    val amp = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
                    val normalized = (amp / 32767f).coerceIn(0.06f, 1f)
                    val elapsed = accumulatedDurationMs + (System.currentTimeMillis() - startTimeMs)
                    val updatedBars = (cur.liveAmplitudes + normalized).takeLast(72)
                    _state.value = cur.copy(
                        elapsedMs = elapsed,
                        liveAmplitudes = updatedBars
                    )
                }
                delay(70L)
            }
        }
    }

    private fun startLiveSpeechRecognition(languageTag: String) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return
        scope.launch(Dispatchers.Main) {
            runCatching {
                speechRecognizer?.destroy()
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {}
                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() {}
                        override fun onError(error: Int) {
                            if (_state.value.isRecording && !_state.value.isPaused && isLiveSttEnabled) {
                                restartListening(languageTag)
                            }
                        }

                        override fun onResults(results: Bundle?) {
                            val text = results
                                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull()
                                ?.trim()
                            if (!text.isNullOrBlank()) {
                                accumulatedLines.add(text)
                                _state.value = _state.value.copy(
                                    liveTranscript = accumulatedLines.joinToString(" "),
                                    partialTranscript = ""
                                )
                            }
                            if (_state.value.isRecording && !_state.value.isPaused && isLiveSttEnabled) {
                                restartListening(languageTag)
                            }
                        }

                        override fun onPartialResults(partialResults: Bundle?) {
                            val partial = partialResults
                                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull()
                                ?.trim()
                                .orEmpty()
                            _state.value = _state.value.copy(partialTranscript = partial)
                        }

                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                }
                restartListening(languageTag)
            }.onFailure {
                Log.w(TAG, "Live SpeechRecognizer unavailable", it)
            }
        }
    }

    private fun restartListening(languageTag: String) {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            if (languageTag != "auto") {
                val locale = when (languageTag) {
                    "km" -> "km-KH"
                    else -> "en-US"
                }
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)
            }
        }
        runCatching { speechRecognizer?.startListening(intent) }
    }

    private fun stopLiveSpeechRecognition() {
        isLiveSttEnabled = false
        scope.launch(Dispatchers.Main) {
            runCatching { speechRecognizer?.stopListening() }
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
        }
    }
}

class AudioPlayerController(
    private val scope: CoroutineScope
) {
    private var mediaPlayer: MediaPlayer? = null
    private var tickerJob: Job? = null
    private var fallbackDurationMs: Long = 0L
    private var usingFallbackClock = false

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    fun load(audioFilePath: String?, knownDurationMs: Long) {
        releasePlayerOnly()
        fallbackDurationMs = knownDurationMs.coerceAtLeast(1000L)
        val file = audioFilePath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }

        if (file == null) {
            usingFallbackClock = true
            _state.value = PlaybackState(
                isPlaying = false,
                currentPositionMs = 0L,
                durationMs = fallbackDurationMs,
                speed = _state.value.speed,
                volume = _state.value.volume,
                isAudioFileAvailable = false
            )
            return
        }

        try {
            val player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                setVolume(_state.value.volume, _state.value.volume)
                setOnCompletionListener {
                    tickerJob?.cancel()
                    _state.value = _state.value.copy(
                        isPlaying = false,
                        currentPositionMs = _state.value.durationMs
                    )
                }
            }
            mediaPlayer = player
            usingFallbackClock = false
            _state.value = PlaybackState(
                isPlaying = false,
                currentPositionMs = 0L,
                durationMs = player.duration.toLong().coerceAtLeast(fallbackDurationMs),
                speed = _state.value.speed,
                volume = _state.value.volume,
                isAudioFileAvailable = true
            )
        } catch (e: Exception) {
            Log.w(TAG, "MediaPlayer failed to load ${file.name}, using virtual playhead", e)
            usingFallbackClock = true
            _state.value = PlaybackState(
                isPlaying = false,
                currentPositionMs = 0L,
                durationMs = fallbackDurationMs,
                speed = _state.value.speed,
                volume = _state.value.volume,
                isAudioFileAvailable = false
            )
        }
    }

    fun togglePlayPause() {
        if (_state.value.isPlaying) pause() else play()
    }

    fun play() {
        if (_state.value.currentPositionMs >= _state.value.durationMs) {
            seekTo(0L)
        }
        if (!usingFallbackClock) {
            runCatching {
                mediaPlayer?.let { mp ->
                    applySpeedToPlayer(mp, _state.value.speed)
                    mp.start()
                }
            }.onFailure {
                usingFallbackClock = true
            }
        }
        _state.value = _state.value.copy(isPlaying = true)
        startTicker()
    }

    fun pause() {
        tickerJob?.cancel()
        if (!usingFallbackClock) {
            runCatching {
                if (mediaPlayer?.isPlaying == true) mediaPlayer?.pause()
            }
        }
        _state.value = _state.value.copy(isPlaying = false)
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceIn(0L, _state.value.durationMs.coerceAtLeast(1L))
        if (!usingFallbackClock) {
            runCatching { mediaPlayer?.seekTo(clamped.toInt()) }
        }
        _state.value = _state.value.copy(currentPositionMs = clamped)
    }

    fun skipBy(deltaMs: Long) {
        seekTo(_state.value.currentPositionMs + deltaMs)
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        if (!usingFallbackClock) {
            mediaPlayer?.let { applySpeedToPlayer(it, clamped) }
        }
        _state.value = _state.value.copy(speed = clamped)
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        if (!usingFallbackClock) {
            runCatching { mediaPlayer?.setVolume(clamped, clamped) }
        }
        _state.value = _state.value.copy(volume = clamped)
    }

    private fun applySpeedToPlayer(mp: MediaPlayer, speed: Float) {
        runCatching {
            val wasPlaying = mp.isPlaying
            mp.playbackParams = mp.playbackParams.setSpeed(speed)
            if (!wasPlaying && mp.isPlaying) {
                mp.pause()
            }
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            var lastTick = System.currentTimeMillis()
            while (isActive && _state.value.isPlaying) {
                delay(50L)
                val now = System.currentTimeMillis()
                val dt = now - lastTick
                lastTick = now

                if (!usingFallbackClock && mediaPlayer != null) {
                    val pos = runCatching { mediaPlayer?.currentPosition?.toLong() ?: 0L }.getOrDefault(0L)
                    val playing = runCatching { mediaPlayer?.isPlaying == true }.getOrDefault(false)
                    _state.value = _state.value.copy(
                        currentPositionMs = pos,
                        isPlaying = playing
                    )
                } else {
                    val nextPos = (_state.value.currentPositionMs + (dt * _state.value.speed).toLong())
                    if (nextPos >= _state.value.durationMs) {
                        _state.value = _state.value.copy(
                            currentPositionMs = _state.value.durationMs,
                            isPlaying = false
                        )
                    } else {
                        _state.value = _state.value.copy(currentPositionMs = nextPos)
                    }
                }
            }
        }
    }

    private fun releasePlayerOnly() {
        tickerJob?.cancel()
        tickerJob = null
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
    }

    fun release() {
        releasePlayerOnly()
    }
}

object AudioImportHelper {

    suspend fun importFromUri(context: Context, uri: Uri): Result<ImportedAudioMetadata> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resolver = context.contentResolver
                var displayName = "audio_${System.currentTimeMillis()}.m4a"
                var reportedSize = -1L

                resolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) reportedSize = cursor.getLong(sizeIdx)
                    }
                }

                val ext = displayName.substringAfterLast('.', "").lowercase()
                val mimeType = resolver.getType(uri) ?: "audio/$ext"
                val isAudioExt = ext in SUPPORTED_AUDIO_EXTENSIONS || mimeType.startsWith("audio/")
                require(isAudioExt) {
                    "Unsupported file format \"$displayName\". Use MP3, WAV, M4A, WebM, OGG, or FLAC."
                }
                if (reportedSize > MAX_AUDIO_SIZE_BYTES) {
                    error("File \"$displayName\" exceeds the 100 MB limit.")
                }

                val dir = File(context.filesDir, "recordings").apply { mkdirs() }
                val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                val destFile = File(dir, "${System.currentTimeMillis()}_$safeName")

                resolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(destFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            total += read
                            if (total > MAX_AUDIO_SIZE_BYTES) {
                                destFile.delete()
                                error("File \"$displayName\" exceeds the 100 MB limit.")
                            }
                            output.write(buffer, 0, read)
                        }
                    }
                } ?: error("Unable to open selected audio file.")

                val durationMs = extractDurationMs(destFile)
                val peaks = extractWaveformPeaks(destFile)

                ImportedAudioMetadata(
                    file = destFile,
                    originalName = displayName,
                    mimeType = mimeType,
                    sizeBytes = destFile.length(),
                    durationMs = durationMs,
                    waveformPeaks = peaks
                )
            }
        }

    fun extractDurationMs(file: File): Long {
        return runCatching {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(file.absolutePath)
            val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            retriever.release()
            durationStr?.toLongOrNull()?.coerceAtLeast(1000L) ?: 15_000L
        }.getOrDefault(15_000L)
    }

    fun extractWaveformPeaks(file: File, barCount: Int = 80): List<Float> {
        return runCatching {
            val bytes = file.readBytes()
            if (bytes.size < barCount * 4) {
                return@runCatching generateDefaultPeaks(barCount)
            }
            val startOffset = if (file.extension.equals("wav", true)) 44.coerceAtMost(bytes.size / 2) else 128.coerceAtMost(bytes.size / 4)
            val payloadSize = (bytes.size - startOffset).coerceAtLeast(barCount)
            val chunkSize = (payloadSize / barCount).coerceAtLeast(1)
            val rawPeaks = (0 until barCount).map { idx ->
                val from = startOffset + idx * chunkSize
                val to = (from + chunkSize).coerceAtMost(bytes.size)
                var energy = 0.0
                var samples = 0
                var pos = from
                while (pos < to) {
                    val sample = bytes[pos].toInt()
                    energy += abs(sample)
                    samples++
                    pos += (chunkSize / 32).coerceAtLeast(1)
                }
                if (samples > 0) (energy / samples).toFloat() else 0f
            }
            val maxPeak = rawPeaks.maxOrNull()?.coerceAtLeast(1f) ?: 1f
            rawPeaks.map { (it / maxPeak).coerceIn(0.12f, 1f) }
        }.getOrElse { generateDefaultPeaks(barCount) }
    }

    fun generateDefaultPeaks(barCount: Int = 80): List<Float> {
        return (0 until barCount).map { i ->
            val wave = abs(sin(i * 0.28) * 0.65 + sin(i * 0.71) * 0.35).toFloat()
            wave.coerceIn(0.14f, 0.96f)
        }
    }

    fun createPlayableDemoWav(context: Context, namePrefix: String = "demo_kh_en"): File {
        val dir = File(context.filesDir, "recordings").apply { mkdirs() }
        val file = File(dir, "${namePrefix}_${System.currentTimeMillis()}.wav")
        val sampleRate = 16_000
        val durationSec = 14
        val numSamples = sampleRate * durationSec
        val dataSize = numSamples * 2
        val byteBuffer = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)

        // RIFF WAV header
        byteBuffer.put("RIFF".toByteArray())
        byteBuffer.putInt(36 + dataSize)
        byteBuffer.put("WAVE".toByteArray())
        byteBuffer.put("fmt ".toByteArray())
        byteBuffer.putInt(16)
        byteBuffer.putShort(1) // PCM
        byteBuffer.putShort(1) // Mono
        byteBuffer.putInt(sampleRate)
        byteBuffer.putInt(sampleRate * 2)
        byteBuffer.putShort(2)
        byteBuffer.putShort(16)
        byteBuffer.put("data".toByteArray())
        byteBuffer.putInt(dataSize)

        for (i in 0 until numSamples) {
            val t = i.toDouble() / sampleRate
            // Gentle ambient studio chord cadence so playback is audible & real
            val phraseEnv = (0.35 + 0.65 * abs(sin(t * 1.1))).coerceIn(0.0, 1.0)
            val freq = when (((t / 2.3).toInt()) % 3) {
                0 -> 261.63
                1 -> 329.63
                else -> 392.00
            }
            val sample = (sin(2.0 * Math.PI * freq * t) * 4500.0 * phraseEnv).toInt().toShort()
            byteBuffer.putShort(sample)
        }
        file.writeBytes(byteBuffer.array())
        return file
    }

    fun calculateDirectorySizeBytes(context: Context): Long {
        val recDir = File(context.filesDir, "recordings")
        if (!recDir.exists()) return 0L
        return recDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun totalRecordingRms(samples: List<Float>): Float {
        if (samples.isEmpty()) return 0f
        return sqrt(samples.map { it * it }.average()).toFloat()
    }
}
