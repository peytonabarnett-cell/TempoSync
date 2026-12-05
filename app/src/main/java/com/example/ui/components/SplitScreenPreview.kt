package com.example.ui.components

import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.model.StudioUiState
import com.example.model.TrackMediaState
import com.example.model.TrackSlot
import com.example.ui.theme.DeckInputBg
import com.example.ui.theme.ElevatedDeck
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TrackACyan
import com.example.ui.theme.TrackBCoral
import java.util.Locale
import kotlin.math.abs

@Composable
fun SplitScreenPreviewCard(
    state: StudioUiState,
    onAttachTexture: (TrackSlot, TextureView) -> Unit,
    onPickTrack: (TrackSlot) -> Unit,
    onTogglePlayPause: () -> Unit,
    onRestart: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSetRotation: (TrackSlot, Int) -> Unit,
    onToggleMute: (TrackSlot) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = GraphiteSurface,
        tonalElevation = 2.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, HairlineBorder)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            // 16:9 Widescreen Split-Screen Mask Preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ObsidianBg)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    // Left Mask: Track A (Anchor)
                    SplitPaneVideoSurface(
                        slot = TrackSlot.TRACK_A,
                        track = state.trackA,
                        accentColor = TrackACyan,
                        badgeLabel = "A · ${state.trackA.rotationDegrees}°",
                        emptyHint = "Load Track A\n(Anchor)",
                        onAttachTexture = onAttachTexture,
                        onPickTrack = { onPickTrack(TrackSlot.TRACK_A) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )

                    // Glowing Split-Screen Seam Divider
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        TrackACyan.copy(alpha = 0.65f),
                                        Color.White.copy(alpha = 0.85f),
                                        TrackBCoral.copy(alpha = 0.65f)
                                    )
                                )
                            )
                    )

                    // Right Mask: Track B (Adjustable)
                    val speedBadge = String.format(Locale.US, "%.2fx", state.currentLiveSpeedB)
                    SplitPaneVideoSurface(
                        slot = TrackSlot.TRACK_B,
                        track = state.trackB,
                        accentColor = TrackBCoral,
                        badgeLabel = "B · ${state.trackB.rotationDegrees}° · $speedBadge",
                        emptyHint = "Load Track B\n(Adjustable)",
                        onAttachTexture = onAttachTexture,
                        onPickTrack = { onPickTrack(TrackSlot.TRACK_B) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }

                // 16:9 indicator badge top center
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 6.dp),
                    shape = RoundedCornerShape(50),
                    color = ObsidianBg.copy(alpha = 0.72f),
                    border = androidx.compose.foundation.BorderStroke(0.5.dp, HairlineBorder)
                ) {
                    Text(
                        text = "16:9 SPLIT",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Transport + Scrub Timeline Row
            TransportBar(
                isPlaying = state.isPlaying,
                hasMedia = state.trackA.isLoaded || state.trackB.isLoaded,
                positionMs = state.currentPositionMs,
                durationMs = state.masterDurationMs,
                onTogglePlayPause = onTogglePlayPause,
                onRestart = onRestart,
                onSeekTo = onSeekTo
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Independent Rotation & Deck Controls for Track A and Track B
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TrackDeckControlStrip(
                    title = "TRACK A",
                    subtitle = state.trackA.displayName.ifEmpty { "Anchor Video" },
                    accentColor = TrackACyan,
                    rotationDegrees = state.trackA.rotationDegrees,
                    isMuted = state.trackA.isMuted,
                    isLoaded = state.trackA.isLoaded,
                    onPickTrack = { onPickTrack(TrackSlot.TRACK_A) },
                    onSetRotation = { deg -> onSetRotation(TrackSlot.TRACK_A, deg) },
                    onToggleMute = { onToggleMute(TrackSlot.TRACK_A) },
                    testTagPrefix = "track_a",
                    modifier = Modifier.weight(1f)
                )

                TrackDeckControlStrip(
                    title = "TRACK B",
                    subtitle = state.trackB.displayName.ifEmpty { "Adjust Video" },
                    accentColor = TrackBCoral,
                    rotationDegrees = state.trackB.rotationDegrees,
                    isMuted = state.trackB.isMuted,
                    isLoaded = state.trackB.isLoaded,
                    onPickTrack = { onPickTrack(TrackSlot.TRACK_B) },
                    onSetRotation = { deg -> onSetRotation(TrackSlot.TRACK_B, deg) },
                    onToggleMute = { onToggleMute(TrackSlot.TRACK_B) },
                    testTagPrefix = "track_b",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SplitPaneVideoSurface(
    slot: TrackSlot,
    track: TrackMediaState,
    accentColor: Color,
    badgeLabel: String,
    emptyHint: String,
    onAttachTexture: (TrackSlot, TextureView) -> Unit,
    onPickTrack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .clipToBounds()
            .background(DeckInputBg)
    ) {
        val isQuarterTurn = abs(track.rotationDegrees) == 90
        val paneRatio = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else 1f
        val videoRatio = if (track.videoWidth > 0 && track.videoHeight > 0) {
            track.videoWidth.toFloat() / track.videoHeight.toFloat()
        } else {
            16f / 9f
        }
        val fitScale = if (isQuarterTurn) {
            maxOf(paneRatio, 1f / paneRatio).coerceIn(1f, 1.85f)
        } else {
            if (videoRatio < paneRatio) (paneRatio / videoRatio).coerceIn(1f, 1.5f) else 1f
        }

        if (track.isLoaded) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).also { tv ->
                        onAttachTexture(slot, tv)
                    }
                },
                update = { tv ->
                    onAttachTexture(slot, tv)
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        rotationZ = track.rotationDegrees.toFloat()
                        scaleX = fitScale
                        scaleY = fitScale
                    }
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(onClick = onPickTrack)
                    .testTag("empty_${slot.name.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.VideoLibrary,
                        contentDescription = emptyHint,
                        tint = accentColor,
                        modifier = Modifier.size(26.dp)
                    )
                    Text(
                        text = emptyHint,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }

        // Corner HUD Badge
        Surface(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(6.dp),
            shape = RoundedCornerShape(6.dp),
            color = ObsidianBg.copy(alpha = 0.78f),
            border = androidx.compose.foundation.BorderStroke(0.5.dp, accentColor.copy(alpha = 0.6f))
        ) {
            Text(
                text = badgeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = accentColor,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun TransportBar(
    isPlaying: Boolean,
    hasMedia: Boolean,
    positionMs: Long,
    durationMs: Long,
    onTogglePlayPause: () -> Unit,
    onRestart: () -> Unit,
    onSeekTo: (Long) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ElevatedDeck)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilledIconButton(
            onClick = onTogglePlayPause,
            enabled = hasMedia,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = if (isPlaying) TrackBCoral else TrackACyan,
                contentColor = ObsidianBg,
                disabledContainerColor = HairlineBorder,
                disabledContentColor = TextMuted
            ),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(40.dp)
                .testTag("play_pause_button")
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (isPlaying) "Pause dual playback" else "Play dual playback"
            )
        }

        IconButton(
            onClick = onRestart,
            enabled = hasMedia,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("restart_button")
        ) {
            Icon(
                imageVector = Icons.Default.Replay,
                contentDescription = "Restart from beginning",
                tint = if (hasMedia) TextPrimary else TextMuted
            )
        }

        val safeDur = durationMs.coerceAtLeast(1L)
        val fraction = (positionMs.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f)

        Slider(
            value = fraction,
            onValueChange = { nextFrac ->
                onSeekTo((nextFrac * safeDur).toLong())
            },
            enabled = hasMedia,
            colors = SliderDefaults.colors(
                thumbColor = TextPrimary,
                activeTrackColor = TrackACyan,
                inactiveTrackColor = HairlineBorder
            ),
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp)
                .testTag("playback_scrub_slider")
        )

        Text(
            text = "${formatTimecode(positionMs)} / ${formatTimecode(durationMs)}",
            style = MaterialTheme.typography.labelSmall,
            color = TextPrimary,
            modifier = Modifier.padding(end = 4.dp)
        )
    }
}

@Composable
private fun TrackDeckControlStrip(
    title: String,
    subtitle: String,
    accentColor: Color,
    rotationDegrees: Int,
    isMuted: Boolean,
    isLoaded: Boolean,
    onPickTrack: () -> Unit,
    onSetRotation: (Int) -> Unit,
    onToggleMute: () -> Unit,
    testTagPrefix: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(ElevatedDeck)
            .border(1.dp, accentColor.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onToggleMute,
                enabled = isLoaded,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(36.dp)
                    .testTag("${testTagPrefix}_mute_button")
            ) {
                Icon(
                    imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = if (isMuted) "Unmute $title" else "Mute $title",
                    tint = if (isMuted) TrackBCoral else TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Independent Rotation Toggles: 0°, 90°, -90° + Load Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(0, 90, -90).forEach { deg ->
                val selected = rotationDegrees == deg
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (selected) accentColor else DeckInputBg,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (selected) accentColor else HairlineBorder
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clickable { onSetRotation(deg) }
                        .testTag("${testTagPrefix}_rot_${deg}")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "${deg}°",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) ObsidianBg else TextSecondary,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            Button(
                onClick = onPickTrack,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentColor.copy(alpha = 0.16f),
                    contentColor = accentColor
                ),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .height(34.dp)
                    .testTag("${testTagPrefix}_load_button")
            ) {
                Text(
                    text = if (isLoaded) "Swap" else "Load",
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

fun formatTimecode(ms: Long): String {
    val safe = ms.coerceAtLeast(0L)
    val totalSeconds = safe / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    val centis = (safe % 1000L) / 10L
    return String.format(Locale.US, "%02d:%02d.%02d", minutes, seconds, centis)
}
