package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.StudioUiState
import com.example.ui.theme.DeckInputBg
import com.example.ui.theme.ElevatedDeck
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SpeedAmber
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TrackACyan
import com.example.ui.theme.TrackBCoral
import java.util.Locale
import kotlin.math.max

@Composable
fun StackedWaveformsDeck(
    state: StudioUiState,
    onNudgeTrackB: (Long) -> Unit,
    onResetNudge: () -> Unit,
    onSetZoom: (Float) -> Unit,
    onSetScrollFraction: (Float) -> Unit,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = GraphiteSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, HairlineBorder)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header + Zoom Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "STACKED AUDIO WAVEFORMS",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Align snare transients • Drag waveform to pan/scrub",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }

                // Zoom Controls
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(ElevatedDeck)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                        .padding(horizontal = 4.dp)
                ) {
                    IconButton(
                        onClick = { onSetZoom((state.waveformZoom / 1.5f).coerceAtLeast(1f)) },
                        enabled = state.waveformZoom > 1.05f,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(36.dp)
                            .testTag("waveform_zoom_out")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ZoomOut,
                            contentDescription = "Zoom out waveform",
                            tint = if (state.waveformZoom > 1.05f) TextPrimary else TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Text(
                        text = String.format(Locale.US, "%.1fx", state.waveformZoom),
                        style = MaterialTheme.typography.labelSmall,
                        color = TrackACyan,
                        modifier = Modifier
                            .clickable { onSetZoom(1f) }
                            .padding(horizontal = 4.dp)
                            .testTag("waveform_zoom_reset")
                    )

                    IconButton(
                        onClick = { onSetZoom((state.waveformZoom * 1.5f).coerceAtMost(12f)) },
                        enabled = state.waveformZoom < 11.9f,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(36.dp)
                            .testTag("waveform_zoom_in")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ZoomIn,
                            contentDescription = "Zoom in waveform",
                            tint = if (state.waveformZoom < 11.9f) TextPrimary else TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Stacked Track A & Track B Waveforms Canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(172.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DeckInputBg)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            ) {
                val masterDur = state.masterDurationMs.coerceAtLeast(1L)
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(masterDur, state.waveformZoom, state.waveformScrollFraction) {
                            detectTapGestures { offset ->
                                val visibleFraction = 1f / state.waveformZoom
                                val tappedGlobalFrac =
                                    state.waveformScrollFraction + (offset.x / size.width) * visibleFraction
                                onSeekTo((tappedGlobalFrac * masterDur).toLong())
                            }
                        }
                        .pointerInput(state.waveformZoom, state.waveformScrollFraction) {
                            detectHorizontalDragGestures { change, dragAmount ->
                                change.consume()
                                if (state.waveformZoom > 1.01f) {
                                    val visibleFraction = 1f / state.waveformZoom
                                    val deltaFrac = -(dragAmount / size.width) * visibleFraction
                                    onSetScrollFraction(state.waveformScrollFraction + deltaFrac)
                                } else {
                                    val targetFrac = (change.position.x / size.width).coerceIn(0f, 1f)
                                    onSeekTo((targetFrac * masterDur).toLong())
                                }
                            }
                        }
                        .testTag("stacked_waveforms_canvas")
                ) {
                    val w = size.width
                    val h = size.height
                    val halfH = h / 2f
                    val centerAY = halfH * 0.5f
                    val centerBY = halfH + halfH * 0.5f

                    val visibleSpanMs = masterDur.toFloat() / state.waveformZoom
                    val viewStartMs = state.waveformScrollFraction * masterDur.toFloat()
                    val viewEndMs = viewStartMs + visibleSpanMs

                    // Subtle horizontal divider & center lines
                    drawLine(
                        color = HairlineBorder,
                        start = Offset(0f, halfH),
                        end = Offset(w, halfH),
                        strokeWidth = 1.5f
                    )
                    drawLine(
                        color = TrackACyan.copy(alpha = 0.16f),
                        start = Offset(0f, centerAY),
                        end = Offset(w, centerAY),
                        strokeWidth = 1f
                    )
                    drawLine(
                        color = TrackBCoral.copy(alpha = 0.16f),
                        start = Offset(0f, centerBY),
                        end = Offset(w, centerBY),
                        strokeWidth = 1f
                    )

                    // Time grid vertical ticks
                    val tickStepMs = when {
                        visibleSpanMs <= 2_000f -> 100f
                        visibleSpanMs <= 6_000f -> 500f
                        else -> 1_000f
                    }
                    var tickMs = ((viewStartMs / tickStepMs).toInt() + 1) * tickStepMs
                    while (tickMs < viewEndMs) {
                        val x = ((tickMs - viewStartMs) / visibleSpanMs) * w
                        drawLine(
                            color = HairlineBorder.copy(alpha = 0.5f),
                            start = Offset(x, 0f),
                            end = Offset(x, h),
                            strokeWidth = 1f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f))
                        )
                        tickMs += tickStepMs
                    }

                    // Draw Track A Waveform (Anchor at offset = 0)
                    drawTrackWaveform(
                        peaks = state.trackA.waveformPeaks,
                        trackDurationMs = state.trackA.durationMs,
                        trackOffsetMs = 0L,
                        viewStartMs = viewStartMs,
                        visibleSpanMs = visibleSpanMs,
                        centerY = centerAY,
                        maxBarHalfHeight = halfH * 0.42f,
                        baseColor = TrackACyan,
                        transientColor = Color.White,
                        canvasWidth = w
                    )

                    // Draw Track B Waveform (Shifted by nudgeOffsetMs, stretched/compressed visually by avg speed)
                    val avgSpeedB = (state.speedCurve.start + state.speedCurve.middle + state.speedCurve.end) / 3f
                    val effectiveDurB = (state.trackB.durationMs / max(0.25f, avgSpeedB)).toLong()
                    drawTrackWaveform(
                        peaks = state.trackB.waveformPeaks,
                        trackDurationMs = effectiveDurB,
                        trackOffsetMs = state.nudgeOffsetMs,
                        viewStartMs = viewStartMs,
                        visibleSpanMs = visibleSpanMs,
                        centerY = centerBY,
                        maxBarHalfHeight = halfH * 0.42f,
                        baseColor = TrackBCoral,
                        transientColor = SpeedAmber,
                        canvasWidth = w
                    )

                    // Playhead Needle spanning both stacked waveforms
                    val playheadX = ((state.currentPositionMs.toFloat() - viewStartMs) / visibleSpanMs) * w
                    if (playheadX in 0f..w) {
                        drawLine(
                            color = Color.White,
                            start = Offset(playheadX, 0f),
                            end = Offset(playheadX, h),
                            strokeWidth = 2.5f
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 5f,
                            center = Offset(playheadX, 6f)
                        )
                    }
                }

                // Track A / Track B Overlay Labels & Extraction Spinners
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "A · ANCHOR",
                        style = MaterialTheme.typography.labelSmall,
                        color = TrackACyan,
                        modifier = Modifier
                            .background(ObsidianBg.copy(alpha = 0.78f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                    if (state.trackA.isExtractingWaveform) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            color = TrackACyan,
                            strokeWidth = 1.5.dp
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "B · ADJUSTABLE",
                        style = MaterialTheme.typography.labelSmall,
                        color = TrackBCoral,
                        modifier = Modifier
                            .background(ObsidianBg.copy(alpha = 0.78f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                    if (state.trackB.isExtractingWaveform) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            color = TrackBCoral,
                            strokeWidth = 1.5.dp
                        )
                    }
                }
            }

            // 0.01s Precision Nudge Bar for Track B
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ElevatedDeck)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                NudgeChipButton(
                    label = "-0.05s",
                    onClick = { onNudgeTrackB(-50L) },
                    testTag = "nudge_left_005"
                )
                NudgeStepButton(
                    label = "-0.01s",
                    isLeft = true,
                    onClick = { onNudgeTrackB(-10L) },
                    testTag = "nudge_left_001"
                )

                val sign = if (state.nudgeOffsetMs > 0L) "+" else ""
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = DeckInputBg,
                    border = androidx.compose.foundation.BorderStroke(1.dp, TrackBCoral.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .clickable(onClick = onResetNudge)
                        .padding(horizontal = 2.dp)
                        .testTag("nudge_offset_readout")
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "SYNC OFFSET",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                        Text(
                            text = String.format(Locale.US, "%s%.2fs", sign, state.nudgeOffsetMs / 1000.0),
                            style = MaterialTheme.typography.titleMedium,
                            color = TrackBCoral,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                NudgeStepButton(
                    label = "+0.01s",
                    isLeft = false,
                    onClick = { onNudgeTrackB(10L) },
                    testTag = "nudge_right_001"
                )
                NudgeChipButton(
                    label = "+0.05s",
                    onClick = { onNudgeTrackB(50L) },
                    testTag = "nudge_right_005"
                )
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawTrackWaveform(
    peaks: FloatArray,
    trackDurationMs: Long,
    trackOffsetMs: Long,
    viewStartMs: Float,
    visibleSpanMs: Float,
    centerY: Float,
    maxBarHalfHeight: Float,
    baseColor: Color,
    transientColor: Color,
    canvasWidth: Float
) {
    if (peaks.isEmpty() || trackDurationMs <= 0L) return

    val barStepPx = 3.5f
    val barCount = (canvasWidth / barStepPx).toInt().coerceAtLeast(1)

    for (i in 0 until barCount) {
        val x = i * barStepPx
        val tTimelineMs = viewStartMs + (x / canvasWidth) * visibleSpanMs
        val tTrackMs = tTimelineMs - trackOffsetMs
        if (tTrackMs < 0f || tTrackMs > trackDurationMs.toFloat()) continue

        val norm = (tTrackMs / trackDurationMs.toFloat()).coerceIn(0f, 0.9999f)
        val binIdx = (norm * peaks.size).toInt().coerceIn(0, peaks.size - 1)
        val amp = peaks[binIdx].coerceIn(0.03f, 1f)
        val halfLen = amp * maxBarHalfHeight
        val isTransient = amp > 0.72f
        val color = if (isTransient) transientColor else baseColor.copy(alpha = 0.78f)

        drawLine(
            color = color,
            start = Offset(x, centerY - halfLen),
            end = Offset(x, centerY + halfLen),
            strokeWidth = 2.2f
        )
    }
}

@Composable
private fun NudgeStepButton(
    label: String,
    isLeft: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = TrackBCoral.copy(alpha = 0.16f),
        border = androidx.compose.foundation.BorderStroke(1.dp, TrackBCoral.copy(alpha = 0.45f)),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isLeft) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Nudge left $label",
                    tint = TrackBCoral,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
            if (!isLeft) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Nudge right $label",
                    tint = TrackBCoral,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun NudgeChipButton(
    label: String,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = DeckInputBg,
        border = androidx.compose.foundation.BorderStroke(1.dp, HairlineBorder),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
        }
    }
}
