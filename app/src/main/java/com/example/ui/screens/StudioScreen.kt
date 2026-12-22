package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ExportFormat
import com.example.data.model.TranscriptSegment
import com.example.data.model.formatTimestamp
import com.example.ui.components.AiDemoNoticeBanner
import com.example.ui.components.GlassCard
import com.example.ui.theme.NotoSansKhmer
import com.example.ui.theme.SpeakerColors
import com.example.ui.viewmodel.StudioViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioScreen(
    sessionId: String?,
    viewModel: StudioViewModel,
    nestedScrollConnection: NestedScrollConnection,
    onModalVisibilityChange: (Boolean) -> Unit,
    onGoToCreate: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val playback by viewModel.playbackState.collectAsStateWithLifecycle()

    var showExportSheet by remember { mutableStateOf(false) }
    var showTranslateDialog by remember { mutableStateOf(false) }
    var editingSegment by remember { mutableStateOf<TranscriptSegment?>(null) }
    var editingTitle by remember { mutableStateOf(false) }
    var titleDraft by remember { mutableStateOf("") }

    val hasModalOpen = showExportSheet || showTranslateDialog || editingSegment != null || editingTitle

    LaunchedEffect(hasModalOpen) {
        onModalVisibilityChange(hasModalOpen)
    }

    DisposableEffect(Unit) {
        onDispose { onModalVisibilityChange(false) }
    }

    BackHandler(enabled = hasModalOpen || state.searchQuery.isNotBlank()) {
        when {
            showExportSheet -> showExportSheet = false
            showTranslateDialog -> showTranslateDialog = false
            editingSegment != null -> editingSegment = null
            editingTitle -> editingTitle = false
            state.searchQuery.isNotBlank() -> viewModel.onSearchQueryChange("")
        }
    }

    LaunchedEffect(sessionId) {
        if (sessionId != null) {
            viewModel.loadSession(sessionId)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.exportEvent.collect { exported ->
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = exported.format.mimeType
                putExtra(Intent.EXTRA_STREAM, exported.contentUri)
                putExtra(Intent.EXTRA_SUBJECT, exported.file.name)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Export ${exported.format.title}"))
        }
    }

    val session = state.session
    if (sessionId == null || session == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            GlassCard(accentBorder = true) {
                Text(
                    text = "No Active Studio Session",
                    style = MaterialTheme.typography.headlineSmall
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Select a recording from Dashboard or create a new transcription to open the Studio editor.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = onGoToCreate,
                    modifier = Modifier.testTag("studio_go_create_button")
                ) {
                    Text("New Transcription")
                }
            }
        }
        return
    }

    val filteredSegments = remember(state.segments, state.searchQuery) {
        if (state.searchQuery.isBlank()) {
            state.segments
        } else {
            val q = state.searchQuery.trim()
            state.segments.filter {
                it.text.contains(q, ignoreCase = true) ||
                    it.speaker.contains(q, ignoreCase = true) ||
                    (it.translatedText?.contains(q, ignoreCase = true) == true)
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        val isWideScreen = maxWidth >= 720.dp

        if (isWideScreen) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Left Panel: Audio Player + Waveform + Controls + Speaker Stats
                Column(
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StudioHeaderRow(
                        title = session.title,
                        language = session.detectedLanguage,
                        lastSavedAtMs = state.lastSavedAtMs,
                        onEditTitle = {
                            titleDraft = session.title
                            editingTitle = true
                        },
                        onOpenExport = { showExportSheet = true }
                    )
                    StudioPlayerPanel(
                        waveformPeaks = session.waveformPeaks,
                        playbackState = playback,
                        speakerStats = state.speakerStats,
                        compactDefault = false,
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onSeekMs = viewModel::seekTo,
                        onSkipBy = viewModel::skipBy,
                        onSpeedChange = viewModel::setSpeed,
                        onVolumeChange = viewModel::setVolume
                    )
                }

                // Right Panel: AI Tools + Search + Editable Synced Transcript
                Column(
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxHeight()
                ) {
                    StudioTranscriptColumn(
                        sessionSummary = session.summary,
                        segments = filteredSegments,
                        allSegmentIds = state.segments.map { it.id },
                        currentPositionMs = playback.currentPositionMs,
                        searchQuery = state.searchQuery,
                        isAiBusy = state.isAiBusy,
                        aiNoticeMessage = viewModel.aiNoticeMessage,
                        aiStatusMessage = state.aiStatusMessage,
                        nestedScrollConnection = nestedScrollConnection,
                        onSearchChange = viewModel::onSearchQueryChange,
                        onSummarize = viewModel::generateAiSummary,
                        onOpenTranslate = { showTranslateDialog = true },
                        onCleanup = viewModel::cleanupTranscript,
                        onOpenExport = { showExportSheet = true },
                        onSeekToSegment = { viewModel.seekTo(it.startMs) },
                        onEditSegment = { editingSegment = it },
                        onMergeSegment = { viewModel.mergeSegmentWithNext(it.id) },
                        onDeleteSegment = { viewModel.deleteSegment(it.id) }
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StudioHeaderRow(
                    title = session.title,
                    language = session.detectedLanguage,
                    lastSavedAtMs = state.lastSavedAtMs,
                    onEditTitle = {
                        titleDraft = session.title
                        editingTitle = true
                    },
                    onOpenExport = { showExportSheet = true }
                )

                StudioPlayerPanel(
                    waveformPeaks = session.waveformPeaks,
                    playbackState = playback,
                    speakerStats = state.speakerStats,
                    compactDefault = true,
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onSeekMs = viewModel::seekTo,
                    onSkipBy = viewModel::skipBy,
                    onSpeedChange = viewModel::setSpeed,
                    onVolumeChange = viewModel::setVolume
                )

                StudioTranscriptColumn(
                    sessionSummary = session.summary,
                    segments = filteredSegments,
                    allSegmentIds = state.segments.map { it.id },
                    currentPositionMs = playback.currentPositionMs,
                    searchQuery = state.searchQuery,
                    isAiBusy = state.isAiBusy,
                    aiNoticeMessage = viewModel.aiNoticeMessage,
                    aiStatusMessage = state.aiStatusMessage,
                    nestedScrollConnection = nestedScrollConnection,
                    onSearchChange = viewModel::onSearchQueryChange,
                    onSummarize = viewModel::generateAiSummary,
                    onOpenTranslate = { showTranslateDialog = true },
                    onCleanup = viewModel::cleanupTranscript,
                    onOpenExport = { showExportSheet = true },
                    onSeekToSegment = { viewModel.seekTo(it.startMs) },
                    onEditSegment = { editingSegment = it },
                    onMergeSegment = { viewModel.mergeSegmentWithNext(it.id) },
                    onDeleteSegment = { viewModel.deleteSegment(it.id) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // Export Modal Bottom Sheet
    if (showExportSheet) {
        ModalBottomSheet(onDismissRequest = { showExportSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Export Transcript & Subtitles",
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = "Generate real files ready to save or share",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ExportFormat.entries.forEach { format ->
                    GlassCard(
                        onClick = {
                            showExportSheet = false
                            viewModel.export(format)
                        },
                        cornerRadius = 14.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("export_format_${format.extension}")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "${format.name} — ${format.title}",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = format.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(Icons.Filled.IosShare, contentDescription = "Export ${format.name}")
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // Translate Language Dialog (Khmer <-> English)
    if (showTranslateDialog) {
        AlertDialog(
            onDismissRequest = { showTranslateDialog = false },
            title = { Text("Translate Transcript") },
            text = {
                Text("Select the target language for Khmer ↔ English bilingual translation.")
            },
            confirmButton = {
                Button(onClick = {
                    showTranslateDialog = false
                    viewModel.translateTranscript("Khmer (ខ្មែរ)")
                }) {
                    Text("To Khmer (ខ្មែរ)")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = {
                    showTranslateDialog = false
                    viewModel.translateTranscript("English")
                }) {
                    Text("To English")
                }
            }
        )
    }

    // Edit Segment Dialog
    editingSegment?.let { seg ->
        var textDraft by remember(seg.id) { mutableStateOf(seg.text) }
        var speakerDraft by remember(seg.id) { mutableStateOf(seg.speaker) }
        AlertDialog(
            onDismissRequest = { editingSegment = null },
            title = { Text("Edit Segment (${formatTimestamp(seg.startMs)})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = speakerDraft,
                        onValueChange = { speakerDraft = it },
                        label = { Text("Speaker Label") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = textDraft,
                        onValueChange = { textDraft = it },
                        label = { Text("Transcript Text") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateSegmentSpeaker(seg.id, speakerDraft)
                        viewModel.updateSegmentText(seg.id, textDraft)
                        editingSegment = null
                    },
                    modifier = Modifier.testTag("save_segment_edit_button")
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingSegment = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Edit Title Dialog
    if (editingTitle) {
        AlertDialog(
            onDismissRequest = { editingTitle = false },
            title = { Text("Rename Session") },
            text = {
                OutlinedTextField(
                    value = titleDraft,
                    onValueChange = { titleDraft = it },
                    label = { Text("Session Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateTitle(titleDraft)
                    editingTitle = false
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingTitle = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun StudioHeaderRow(
    title: String,
    language: String,
    lastSavedAtMs: Long,
    onEditTitle: () -> Unit,
    onOpenExport: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onEditTitle)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1
            )
            Text(
                text = if (lastSavedAtMs > 0L) "$language • Auto-saved" else language,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }
        Button(
            onClick = onOpenExport,
            modifier = Modifier.testTag("studio_export_button")
        ) {
            Icon(Icons.Filled.IosShare, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Export")
        }
    }
}

@Composable
private fun StudioTranscriptColumn(
    sessionSummary: String?,
    segments: List<TranscriptSegment>,
    allSegmentIds: List<String>,
    currentPositionMs: Long,
    searchQuery: String,
    isAiBusy: Boolean,
    aiNoticeMessage: String,
    aiStatusMessage: String?,
    nestedScrollConnection: NestedScrollConnection,
    onSearchChange: (String) -> Unit,
    onSummarize: () -> Unit,
    onOpenTranslate: () -> Unit,
    onCleanup: () -> Unit,
    onOpenExport: () -> Unit,
    onSeekToSegment: (TranscriptSegment) -> Unit,
    onEditSegment: (TranscriptSegment) -> Unit,
    onMergeSegment: (TranscriptSegment) -> Unit,
    onDeleteSegment: (TranscriptSegment) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("studio_search_input"),
            placeholder = { Text("Search within transcript...") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search transcript") },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp)
        )

        Spacer(modifier = Modifier.height(8.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                AssistChip(
                    onClick = onSummarize,
                    label = { Text("AI Summary") },
                    leadingIcon = { Icon(Icons.Filled.Summarize, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("studio_ai_summary_chip")
                )
            }
            item {
                AssistChip(
                    onClick = onOpenTranslate,
                    label = { Text("Translate KM ↔ EN") },
                    leadingIcon = { Icon(Icons.Filled.Translate, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("studio_translate_chip")
                )
            }
            item {
                AssistChip(
                    onClick = onCleanup,
                    label = { Text("Cleanup") },
                    leadingIcon = { Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("studio_cleanup_chip")
                )
            }
            item {
                AssistChip(
                    onClick = onOpenExport,
                    label = { Text("Subtitles & Docs") },
                    leadingIcon = { Icon(Icons.Filled.IosShare, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
            }
        }

        if (isAiBusy) {
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (!aiStatusMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = aiStatusMessage,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .nestedScroll(nestedScrollConnection),
            contentPadding = PaddingValues(bottom = 148.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                AiDemoNoticeBanner(message = aiNoticeMessage)
            }

            if (!sessionSummary.isNullOrBlank()) {
                item {
                    GlassCard(accentBorder = true, cornerRadius = 18.dp) {
                        Text(
                            text = "AI SUMMARY",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = sessionSummary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            itemsIndexed(segments, key = { _, seg -> seg.id }) { _, seg ->
                val isActiveSegment = currentPositionMs in seg.startMs..seg.endMs
                val speakerNumber = seg.speaker.filter { it.isDigit() }.toIntOrNull()?.minus(1)?.coerceAtLeast(0) ?: 0
                val speakerColor = SpeakerColors[speakerNumber % SpeakerColors.size]
                val canMergeNext = allSegmentIds.indexOf(seg.id).let { it >= 0 && it < allSegmentIds.lastIndex }

                Surface(
                    onClick = { onSeekToSegment(seg) },
                    shape = RoundedCornerShape(18.dp),
                    color = if (isActiveSegment) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.68f)
                    },
                    border = BorderStroke(
                        width = if (isActiveSegment) 1.5.dp else 1.dp,
                        color = if (isActiveSegment) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("segment_card_${seg.id}")
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = speakerColor.copy(alpha = 0.18f)
                                ) {
                                    Text(
                                        text = seg.speaker,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = speakerColor,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Text(
                                    text = "${formatTimestamp(seg.startMs)} → ${formatTimestamp(seg.endMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Row {
                                IconButton(
                                    onClick = { onEditSegment(seg) },
                                    modifier = Modifier.testTag("edit_segment_${seg.id}")
                                ) {
                                    Icon(
                                        Icons.Filled.Edit,
                                        contentDescription = "Edit segment",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                if (canMergeNext) {
                                    IconButton(
                                        onClick = { onMergeSegment(seg) },
                                        modifier = Modifier.testTag("merge_segment_${seg.id}")
                                    ) {
                                        Icon(
                                            Icons.Filled.MergeType,
                                            contentDescription = "Merge with next segment",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onDeleteSegment(seg) },
                                    modifier = Modifier.testTag("delete_segment_${seg.id}")
                                ) {
                                    Icon(
                                        Icons.Filled.DeleteOutline,
                                        contentDescription = "Delete segment",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        val primaryHighlight = MaterialTheme.colorScheme.secondary
                        val activeAnnotated = remember(seg.text, seg.words, currentPositionMs, isActiveSegment) {
                            buildAnnotatedString {
                                if (isActiveSegment && seg.words.isNotEmpty()) {
                                    seg.words.forEachIndexed { idx, w ->
                                        val isCurrentWord = currentPositionMs in w.startMs..w.endMs
                                        if (isCurrentWord) {
                                            withStyle(
                                                SpanStyle(
                                                    color = primaryHighlight,
                                                    fontWeight = FontWeight.Bold,
                                                    background = primaryHighlight.copy(alpha = 0.16f)
                                                )
                                            ) {
                                                append(w.word)
                                            }
                                        } else {
                                            append(w.word)
                                        }
                                        if (idx < seg.words.lastIndex) append(" ")
                                    }
                                } else {
                                    append(seg.text)
                                }
                            }
                        }

                        Text(
                            text = activeAnnotated,
                            style = MaterialTheme.typography.bodyLarge.copy(fontFamily = NotoSansKhmer)
                        )

                        if (!seg.translatedText.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest
                            ) {
                                Text(
                                    text = seg.translatedText,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = NotoSansKhmer),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
