package com.example.data.ai

import com.example.data.model.TranscriptSegment
import com.example.data.model.TranscriptionLanguageMode
import com.example.data.model.TranscriptionOutput
import com.example.data.model.WordTiming
import kotlinx.coroutines.delay
import java.io.File
import java.util.UUID

/**
 * Sample AI implementation active when Firebase AI Logic is not enabled.
 * Clearly labels AI output as sample placeholder data and honors real audio durations
 * plus any live on-device SpeechRecognizer text captured during recording.
 */
class PlaceholderAiRepository : AiRepository {
    override val isPlaceholderMode: Boolean = true
    override val aiNoticeMessage: String =
        "AI Demo Mode — Live Gemini transcription, Khmer/English translation, and AI summaries require Firebase AI Logic. Showing clearly labeled sample AI output."

    override suspend fun transcribeAudio(
        sessionId: String,
        audioFile: File?,
        fileName: String,
        durationMs: Long,
        languageMode: TranscriptionLanguageMode,
        enableDiarization: Boolean,
        liveDraftText: String?
    ): Result<TranscriptionOutput> {
        delay(650L)
        val totalDuration = durationMs.coerceAtLeast(12_000L)
        val cleanedLive = liveDraftText?.trim().orEmpty()

        val detectedLanguage = when (languageMode) {
            TranscriptionLanguageMode.AUTO -> "Khmer + English"
            TranscriptionLanguageMode.ENGLISH -> "English"
            TranscriptionLanguageMode.KHMER -> "Khmer (ខ្មែរ)"
            TranscriptionLanguageMode.KHMER_ENGLISH -> "Khmer + English"
            TranscriptionLanguageMode.MULTILINGUAL -> "Multilingual (KM/EN)"
        }

        val rawLines: List<Pair<String, String>> = if (cleanedLive.isNotBlank()) {
            val sentences = cleanedLive.split(Regex("(?<=[.!?។])\\s+"))
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .ifEmpty { listOf(cleanedLive) }
            sentences.mapIndexed { index, sentence ->
                val speaker = if (enableDiarization) "Speaker ${(index % 2) + 1}" else "Speaker 1"
                val punctuated = if (sentence.last() in listOf('.', '!', '?', '។')) sentence else "$sentence."
                speaker to punctuated
            }
        } else {
            when (languageMode) {
                TranscriptionLanguageMode.KHMER -> listOf(
                    "Speaker 1" to "[Sample Khmer AI] សួស្តី! សូមស្វាគមន៍មកកាន់កិច្ចប្រជុំប្រចាំសប្តាហ៍របស់ Scribe Studio។",
                    "Speaker 2" to "[Sample Khmer AI] អរគុណ! ថ្ងៃនេះយើងនឹងពិនិត្យមើលការបម្លែងសំឡេង និងការបង្កើតចំណងជើងរង។",
                    "Speaker 1" to "[Sample Khmer AI] ប្រព័ន្ធអាចសម្គាល់អ្នកនិយាយ និងកំណត់ពេលវេលាបានយ៉ាងច្បាស់លាស់។"
                )
                TranscriptionLanguageMode.ENGLISH -> listOf(
                    "Speaker 1" to "[Sample AI] Welcome back to Scribe Studio. Let's review the audio mastering and subtitle cues for \"$fileName\".",
                    "Speaker 2" to "[Sample AI] Sounds great. Speaker diarization and word-level timing markers are aligned to the waveform.",
                    "Speaker 1" to "[Sample AI] Once finalized, we can export directly to SRT, VTT, DOCX, PDF, or JSON."
                )
                else -> listOf(
                    "Speaker 1" to "[Sample Bilingual AI] សួស្តីអ្នកទាំងអស់គ្នា! Welcome to today's Scribe Studio review session.",
                    "Speaker 2" to "[Sample Bilingual AI] Thank you! យើងបានរៀបចំឯកសារសំឡេងសម្រាប់ការបកប្រែភាសាខ្មែរ និងអង់គ្លេសរួចរាល់ហើយ។",
                    "Speaker 1" to "[Sample Bilingual AI] Perfect — click any sentence or word timestamp to jump directly to that moment in the audio."
                )
            }
        }.map { (speaker, text) ->
            if (enableDiarization) speaker to text else "Speaker 1" to text
        }

        val slice = totalDuration / rawLines.size.coerceAtLeast(1)
        val segments = rawLines.mapIndexed { idx, (speaker, text) ->
            val segStart = idx * slice
            val segEnd = if (idx == rawLines.lastIndex) totalDuration else ((idx + 1) * slice) - 180L
            TranscriptSegment(
                id = UUID.randomUUID().toString(),
                sessionId = sessionId,
                speaker = speaker,
                text = text,
                startMs = segStart,
                endMs = segEnd.coerceAtLeast(segStart + 600L),
                words = buildWordTimings(text, segStart, segEnd.coerceAtLeast(segStart + 600L)),
                orderIndex = idx
            )
        }

        val summary = buildString {
            append("[Sample AI Summary — Enable Firebase AI Logic for live Gemini analysis]\n")
            append("• Source: $fileName (${detectedLanguage})\n")
            append("• Key Highlights: Covers audio review, speaker turn-taking across ${segments.map { it.speaker }.distinct().size} speaker(s), and subtitle export readiness.")
        }

        return Result.success(
            TranscriptionOutput(
                detectedLanguage = detectedLanguage,
                segments = segments,
                summary = summary
            )
        )
    }

    override suspend fun summarizeTranscript(
        segments: List<TranscriptSegment>,
        language: String
    ): Result<String> {
        delay(450L)
        val wordCount = segments.sumOf { it.text.split(Regex("\\s+")).size }
        val speakers = segments.map { it.speaker }.distinct().joinToString(", ")
        val firstSnippet = segments.firstOrNull()?.text?.take(110).orEmpty()
        return Result.success(
            "[Sample AI Summary — Enable Firebase for Gemini]\n" +
                "• Participants: ${speakers.ifBlank { "Speaker 1" }}\n" +
                "• Length: ${segments.size} segments (~$wordCount words, $language)\n" +
                "• Overview: \"$firstSnippet...\"\n" +
                "• Action Items: Review speaker labels, verify timestamps, and export subtitles (SRT/VTT) or documents (DOCX/PDF)."
        )
    }

    override suspend fun translateTranscript(
        segments: List<TranscriptSegment>,
        targetLanguage: String
    ): Result<List<String>> {
        delay(450L)
        val isKhmerTarget = targetLanguage.contains("Khmer", ignoreCase = true) ||
            targetLanguage.contains("km", ignoreCase = true)
        return Result.success(
            segments.mapIndexed { idx, seg ->
                if (isKhmerTarget) {
                    "[Sample KM Translation #${idx + 1}] ការបកប្រែគំរូ៖ ${seg.text.take(80)}"
                } else {
                    "[Sample EN Translation #${idx + 1}] Sample English translation of: ${seg.text.take(80)}"
                }
            }
        )
    }

    override suspend fun cleanupTranscript(
        segments: List<TranscriptSegment>
    ): Result<List<String>> {
        delay(300L)
        return Result.success(
            segments.map { seg ->
                val trimmed = seg.text.trim().replace(Regex("\\s+"), " ")
                if (trimmed.isEmpty()) {
                    trimmed
                } else {
                    val capitalized = trimmed.replaceFirstChar { it.uppercase() }
                    if (capitalized.last() in listOf('.', '!', '?', '។')) capitalized else "$capitalized."
                }
            }
        )
    }

    companion object {
        fun buildWordTimings(text: String, startMs: Long, endMs: Long): List<WordTiming> {
            val tokens = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            if (tokens.isEmpty()) return emptyList()
            val span = (endMs - startMs).coerceAtLeast(tokens.size * 120L)
            val step = span / tokens.size
            return tokens.mapIndexed { i, word ->
                val wStart = startMs + i * step
                val wEnd = if (i == tokens.lastIndex) endMs else (wStart + step - 20L).coerceAtLeast(wStart + 50L)
                WordTiming(word = word, startMs = wStart, endMs = wEnd)
            }
        }
    }
}
