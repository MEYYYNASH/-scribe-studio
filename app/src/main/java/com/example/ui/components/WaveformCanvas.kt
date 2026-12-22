package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun InteractiveWaveformCanvas(
    peaks: List<Float>,
    progress: Float,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 74.dp
) {
    val activeStart = MaterialTheme.colorScheme.primary
    val activeEnd = MaterialTheme.colorScheme.secondary
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
    val playheadColor = MaterialTheme.colorScheme.secondary

    val bars = peaks.ifEmpty { List(60) { 0.3f } }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .semantics { contentDescription = "Interactive audio waveform scrubber" }
            .pointerInput(bars.size) {
                detectTapGestures { offset ->
                    val fraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onSeekFraction(fraction)
                }
            }
            .pointerInput(bars.size) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val fraction = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onSeekFraction(fraction)
                }
            }
    ) {
        val count = bars.size
        val slotWidth = size.width / count
        val barWidth = (slotWidth * 0.58f).coerceAtLeast(2.dp.toPx())
        val centerY = size.height / 2f
        val maxBarHeight = size.height * 0.86f
        val clampedProgress = progress.coerceIn(0f, 1f)
        val activeBrush = Brush.verticalGradient(listOf(activeEnd, activeStart))

        bars.forEachIndexed { index, amp ->
            val barFraction = index.toFloat() / count.toFloat()
            val barH = (amp.coerceIn(0.1f, 1f) * maxBarHeight)
            val x = index * slotWidth + (slotWidth - barWidth) / 2f
            val y = centerY - barH / 2f

            if (barFraction <= clampedProgress) {
                drawRoundRect(
                    brush = activeBrush,
                    topLeft = Offset(x, y),
                    size = Size(barWidth, barH),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                )
            } else {
                drawRoundRect(
                    color = inactiveColor,
                    topLeft = Offset(x, y),
                    size = Size(barWidth, barH),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                )
            }
        }

        val playheadX = (clampedProgress * size.width).coerceIn(2f, size.width - 2f)
        drawLine(
            color = playheadColor,
            start = Offset(playheadX, 0f),
            end = Offset(playheadX, size.height),
            strokeWidth = 2.dp.toPx()
        )
    }
}

@Composable
fun MiniWaveformBars(
    peaks: List<Float>,
    modifier: Modifier = Modifier,
    height: Dp = 26.dp
) {
    val barBrush = Brush.horizontalGradient(
        listOf(
            MaterialTheme.colorScheme.primary.copy(alpha = 0.78f),
            MaterialTheme.colorScheme.secondary.copy(alpha = 0.78f)
        )
    )
    val bars = (peaks.ifEmpty { List(36) { 0.35f } }).take(42)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .semantics { contentDescription = "Recording waveform preview" }
    ) {
        val count = bars.size
        val slotWidth = size.width / count
        val barWidth = (slotWidth * 0.52f).coerceAtLeast(1.8.dp.toPx())
        val centerY = size.height / 2f
        val maxH = size.height * 0.9f

        bars.forEachIndexed { idx, amp ->
            val h = amp.coerceIn(0.14f, 1f) * maxH
            val x = idx * slotWidth + (slotWidth - barWidth) / 2f
            val y = centerY - h / 2f
            drawRoundRect(
                brush = barBrush,
                topLeft = Offset(x, y),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
fun LiveRecordingWaveformCanvas(
    amplitudes: List<Float>,
    isRecording: Boolean,
    isPaused: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 96.dp
) {
    val activeBrush = Brush.verticalGradient(
        listOf(
            MaterialTheme.colorScheme.secondary,
            MaterialTheme.colorScheme.primary
        )
    )
    val idleColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .semantics { contentDescription = "Live microphone audio waveform" }
    ) {
        val totalBars = 64
        val slotWidth = size.width / totalBars
        val barWidth = (slotWidth * 0.55f).coerceAtLeast(2.dp.toPx())
        val centerY = size.height / 2f
        val maxH = size.height * 0.88f

        val padded = if (amplitudes.size >= totalBars) {
            amplitudes.takeLast(totalBars)
        } else {
            List(totalBars - amplitudes.size) { 0.08f } + amplitudes
        }

        padded.forEachIndexed { idx, amp ->
            val h = (amp.coerceIn(0.08f, 1f) * maxH)
            val x = idx * slotWidth + (slotWidth - barWidth) / 2f
            val y = centerY - h / 2f
            if (isRecording && !isPaused && idx >= totalBars - amplitudes.size) {
                drawRoundRect(
                    brush = activeBrush,
                    topLeft = Offset(x, y),
                    size = Size(barWidth, h),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                )
            } else {
                drawRoundRect(
                    color = idleColor,
                    topLeft = Offset(x, y),
                    size = Size(barWidth, h),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                )
            }
        }
    }
}
