package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.SessionStatus
import com.example.data.model.TranscriptionLanguageMode
import com.example.data.model.formatFileSize
import com.example.data.model.formatTimestamp
import com.example.ui.components.AiDemoNoticeBanner
import com.example.ui.components.GlassCard
import com.example.ui.components.LiveRecordingWaveformCanvas
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.RoseError
import com.example.ui.viewmodel.TranscribeViewModel
import kotlinx.coroutines.flow.Flow

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewTranscriptionScreen(
    viewModel: TranscribeViewModel,
    isUploadMode: Boolean,
    onUploadModeChange: (Boolean) -> Unit,
    primaryActionEvents: Flow<Unit>,
    onSessionCreated: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val recState by viewModel.recordingState.collectAsStateWithLifecycle()

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            viewModel.startRecording()
        }
    }

    val singleAudioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importAndTranscribeUris(listOf(uri), onSessionCreated)
        }
    }

    val batchAudioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importAndTranscribeUris(uris, onSessionCreated)
        }
    }

    LaunchedEffect(primaryActionEvents, isUploadMode, hasMicPermission, recState.isRecording, uiState.isProcessing) {
        primaryActionEvents.collect {
            when {
                recState.isRecording -> viewModel.stopAndTranscribeRecording(onSessionCreated)
                isUploadMode -> if (!uiState.isProcessing) singleAudioPicker.launch(arrayOf("audio/*"))
                else -> if (!uiState.isProcessing) {
                    if (hasMicPermission) {
                        viewModel.startRecording()
                    } else {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
            }
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "recPulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 148.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = Color.Transparent,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                shadowElevation = 10.dp
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    Color(0xFF7B61FF),
                                    Color(0xFFA78BFA),
                                    Color(0xFF67E8F9).copy(alpha = 0.85f)
                                )
                            )
                        )
                        .padding(20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFF111118).copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = "CAPTURE & IMPORT",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF111118),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Text(
                                text = "New Transcription",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF0E0E16)
                            )
                            Text(
                                text = "Mic recording or MP3, WAV, M4A, WebM, OGG, FLAC up to 100 MB",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF1A1A28).copy(alpha = 0.85f)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF111118)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.GraphicEq,
                                contentDescription = "Audio Studio Cover",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
            }
        }

        item {
            AiDemoNoticeBanner(message = viewModel.aiNoticeMessage)
        }

        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = !isUploadMode,
                    onClick = { onUploadModeChange(false) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    modifier = Modifier.testTag("tab_record_audio")
                ) {
                    Icon(Icons.Filled.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Record Mic")
                }
                SegmentedButton(
                    selected = isUploadMode,
                    onClick = { onUploadModeChange(true) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    modifier = Modifier.testTag("tab_upload_audio")
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Import / Batch")
                }
            }
        }

        if (!isUploadMode) {
            item {
                GlassCard(accentBorder = recState.isRecording) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = when {
                                    recState.isRecording && recState.isPaused -> "Recording Paused"
                                    recState.isRecording -> "Capturing Live Audio"
                                    else -> "Studio Microphone Ready"
                                },
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = formatTimestamp(recState.elapsedMs, includeMillis = true),
                                style = MaterialTheme.typography.displaySmall,
                                color = if (recState.isRecording) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }

                        if (!hasMicPermission) {
                            OutlinedButton(
                                onClick = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                modifier = Modifier.testTag("grant_mic_button")
                            ) {
                                Text("Grant Mic")
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    LiveRecordingWaveformCanvas(
                        amplitudes = recState.liveAmplitudes,
                        isRecording = recState.isRecording,
                        isPaused = recState.isPaused
                    )

                    if (uiState.enableLiveTranscription && (recState.liveTranscript.isNotBlank() || recState.partialTranscript.isNotBlank())) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "LIVE SPEECH PREVIEW",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "${recState.liveTranscript} ${recState.partialTranscript}".trim(),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!recState.isRecording) {
                            Surface(
                                onClick = {
                                    if (hasMicPermission) {
                                        viewModel.startRecording()
                                    } else {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                enabled = !uiState.isProcessing,
                                shape = CircleShape,
                                color = Color.Transparent,
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                shadowElevation = 10.dp,
                                modifier = Modifier
                                    .height(54.dp)
                                    .testTag("start_recording_button")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(
                                                    MaterialTheme.colorScheme.primary,
                                                    MaterialTheme.colorScheme.secondary
                                                )
                                            )
                                        )
                                        .padding(horizontal = 24.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Filled.Mic, contentDescription = null, tint = Color.White)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Start Recording",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color.White
                                    )
                                }
                            }
                        } else {
                            OutlinedButton(
                                onClick = {
                                    if (recState.isPaused) viewModel.resumeRecording() else viewModel.pauseRecording()
                                },
                                modifier = Modifier
                                    .height(50.dp)
                                    .testTag("pause_resume_recording_button")
                            ) {
                                Icon(
                                    imageVector = if (recState.isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                    contentDescription = null
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (recState.isPaused) "Resume" else "Pause")
                            }

                            Box(contentAlignment = Alignment.Center) {
                                if (!recState.isPaused) {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .scale(pulseScale)
                                            .clip(CircleShape)
                                            .background(RoseError.copy(alpha = 0.22f))
                                    )
                                }
                                Button(
                                    onClick = { viewModel.stopAndTranscribeRecording(onSessionCreated) },
                                    colors = ButtonDefaults.buttonColors(containerColor = RoseError),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .height(50.dp)
                                        .testTag("stop_transcribe_button")
                                ) {
                                    Icon(Icons.Filled.Stop, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Stop & Transcribe")
                                }
                            }
                        }
                    }
                }
            }
        } else {
            item {
                GlassCard(accentBorder = true) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(62.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f)
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.LibraryMusic,
                                contentDescription = "Import audio",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Text(
                            text = "Upload Audio File or Batch",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Supported: MP3, WAV, M4A, WebM, OGG, FLAC • Maximum 100 MB per file",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { singleAudioPicker.launch(arrayOf("audio/*")) },
                                enabled = !uiState.isProcessing,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pick_single_audio_button")
                            ) {
                                Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Choose File")
                            }
                            OutlinedButton(
                                onClick = { batchAudioPicker.launch(arrayOf("audio/*")) },
                                enabled = !uiState.isProcessing,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pick_batch_audio_button")
                            ) {
                                Icon(Icons.Outlined.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Batch Queue")
                            }
                        }
                    }
                }
            }
        }

        if (uiState.isProcessing || uiState.batchItems.isNotEmpty()) {
            item {
                GlassCard {
                    if (uiState.isProcessing) {
                        Text(
                            text = uiState.processingLabel.ifBlank { "Processing audio..." },
                            style = MaterialTheme.typography.titleSmall
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    uiState.batchItems.forEach { item ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.fileName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                if (item.fileSizeBytes > 0L) {
                                    Text(
                                        text = formatFileSize(item.fileSizeBytes),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (!item.errorMessage.isNullOrBlank()) {
                                    Text(
                                        text = item.errorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = RoseError
                                    )
                                }
                            }
                            Icon(
                                imageVector = if (item.status == SessionStatus.FAILED) Icons.Filled.ErrorOutline else Icons.Filled.CheckCircle,
                                contentDescription = item.status.label,
                                tint = if (item.status == SessionStatus.FAILED) RoseError else EmeraldSuccess
                            )
                        }
                    }
                }
            }
        }

        val activeError = uiState.errorMessage ?: recState.errorMessage
        if (!activeError.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = RoseError.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, RoseError.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = activeError,
                            style = MaterialTheme.typography.bodySmall,
                            color = RoseError,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = viewModel::clearError) {
                            Text("Dismiss")
                        }
                    }
                }
            }
        }

        item {
            GlassCard {
                Text(
                    text = "Recognition & Diarization Options",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Language Mode",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TranscriptionLanguageMode.entries.forEach { mode ->
                        FilterChip(
                            selected = uiState.selectedLanguage == mode,
                            onClick = { viewModel.setLanguageMode(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                OptionToggleRow(
                    title = "Speaker Diarization",
                    subtitle = "Identify Speaker 1, Speaker 2, and speaking durations",
                    checked = uiState.enableDiarization,
                    onCheckedChange = viewModel::setDiarization
                )
                OptionToggleRow(
                    title = "Word-Level Timestamps",
                    subtitle = "Enable per-word highlight sync during playback",
                    checked = uiState.enableWordTimestamps,
                    onCheckedChange = viewModel::setWordTimestamps
                )
                OptionToggleRow(
                    title = "Live Dictation Preview",
                    subtitle = "Stream on-device SpeechRecognizer captions while recording",
                    checked = uiState.enableLiveTranscription,
                    onCheckedChange = viewModel::setLiveTranscription
                )
            }
        }
    }
}

@Composable
private fun OptionToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
