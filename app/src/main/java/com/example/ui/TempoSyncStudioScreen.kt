package com.example.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.ExportState
import com.example.model.StudioTab
import com.example.model.StudioUiState
import com.example.model.TrackSlot
import com.example.ui.components.GeminiChatDeck
import com.example.ui.components.SpeedCurveDeck
import com.example.ui.components.SplitScreenPreviewCard
import com.example.ui.components.StackedWaveformsDeck
import com.example.ui.components.formatTimecode
import com.example.ui.theme.AiViolet
import com.example.ui.theme.DeckInputBg
import com.example.ui.theme.ElevatedDeck
import com.example.ui.theme.ErrorCrimson
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SuccessEmerald
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TrackACyan
import com.example.ui.theme.TrackBCoral

@Composable
fun TempoSyncStudioScreen(
    viewModel: TempoSyncViewModel
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var pendingPickSlot by remember { mutableStateOf<TrackSlot?>(null) }

    // Zero-permission Android Photo Picker (Play Policy compliant)
    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val slot = pendingPickSlot
        pendingPickSlot = null
        if (uri != null && slot != null) {
            viewModel.loadTrack(slot, uri)
        }
    }

    fun launchPickTrack(slot: TrackSlot) {
        pendingPickSlot = slot
        videoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
        )
    }

    Scaffold(
        containerColor = ObsidianBg,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top Studio Header
            StudioTopHeader(
                state = state,
                onGenerateLocalJam = viewModel::generateLocalTestClips,
                onExportClick = viewModel::exportMashup
            )

            // Optional transient banner
            AnimatedVisibility(visible = state.statusBanner != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ElevatedDeck,
                    border = androidx.compose.foundation.BorderStroke(1.dp, TrackACyan.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = state.statusBanner.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = viewModel::dismissBanner,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Dismiss notice",
                                tint = TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Responsive Adaptive Studio Body (Compact vertical vs Wide two-column)
            BoxWithConstraints(modifier = Modifier.weight(1f)) {
                val isWideScreen = maxWidth >= 720.dp

                if (isWideScreen) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1.15f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SplitScreenPreviewCard(
                                state = state,
                                onAttachTexture = viewModel::attachTextureView,
                                onPickTrack = ::launchPickTrack,
                                onTogglePlayPause = viewModel::togglePlayPause,
                                onRestart = viewModel::restart,
                                onSeekTo = viewModel::seekTo,
                                onSetRotation = viewModel::setRotation,
                                onToggleMute = viewModel::toggleMute
                            )

                            StackedWaveformsDeck(
                                state = state,
                                onNudgeTrackB = viewModel::nudgeTrackB,
                                onResetNudge = viewModel::resetNudge,
                                onSetZoom = viewModel::setWaveformZoom,
                                onSetScrollFraction = viewModel::setWaveformScrollFraction,
                                onSeekTo = viewModel::seekTo
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(0.95f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SpeedCurveDeck(
                                state = state,
                                onUpdateSpeedDot = viewModel::updateSpeedDot,
                                onNudgeSpeedDot = viewModel::nudgeSpeedDot,
                                onResetCurve = viewModel::resetSpeedCurve,
                                onToggleKeepPitch = viewModel::setKeepPitch
                            )

                            GeminiChatDeck(
                                state = state,
                                onSendCommand = viewModel::sendAiCommand
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SplitScreenPreviewCard(
                            state = state,
                            onAttachTexture = viewModel::attachTextureView,
                            onPickTrack = ::launchPickTrack,
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onRestart = viewModel::restart,
                            onSeekTo = viewModel::seekTo,
                            onSetRotation = viewModel::setRotation,
                            onToggleMute = viewModel::toggleMute
                        )

                        // Studio Mode Switcher Tabs
                        StudioDeckTabs(
                            activeTab = state.activeTab,
                            onSelectTab = viewModel::selectTab
                        )

                        when (state.activeTab) {
                            StudioTab.WAVEFORMS -> {
                                StackedWaveformsDeck(
                                    state = state,
                                    onNudgeTrackB = viewModel::nudgeTrackB,
                                    onResetNudge = viewModel::resetNudge,
                                    onSetZoom = viewModel::setWaveformZoom,
                                    onSetScrollFraction = viewModel::setWaveformScrollFraction,
                                    onSeekTo = viewModel::seekTo
                                )
                            }
                            StudioTab.SPEED_CURVE -> {
                                SpeedCurveDeck(
                                    state = state,
                                    onUpdateSpeedDot = viewModel::updateSpeedDot,
                                    onNudgeSpeedDot = viewModel::nudgeSpeedDot,
                                    onResetCurve = viewModel::resetSpeedCurve,
                                    onToggleKeepPitch = viewModel::setKeepPitch
                                )
                            }
                            StudioTab.AI_CHAT -> {
                                GeminiChatDeck(
                                    state = state,
                                    onSendCommand = viewModel::sendAiCommand
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Export Dialog
    ExportStatusDialog(
        exportState = state.exportState,
        onCancel = viewModel::cancelExport,
        onDismiss = viewModel::dismissExportDialog,
        onShareUri = { uri ->
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "video/mp4"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Share TempoSync Mashup"))
        }
    )
}

@Composable
private fun StudioTopHeader(
    state: StudioUiState,
    onGenerateLocalJam: () -> Unit,
    onExportClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "TempoSync",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = ElevatedDeck,
                    border = androidx.compose.foundation.BorderStroke(1.dp, HairlineBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Local on-device media processing",
                            tint = SuccessEmerald,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = "ON-DEVICE",
                            style = MaterialTheme.typography.labelSmall,
                            color = SuccessEmerald
                        )
                    }
                }
            }
            Text(
                text = "Split-Screen Mashup Studio",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!state.trackA.isLoaded || !state.trackB.isLoaded) {
                OutlinedButton(
                    onClick = onGenerateLocalJam,
                    enabled = !state.isGeneratingSamples,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, TrackACyan.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .height(40.dp)
                        .testTag("demo_jam_button")
                ) {
                    if (state.isGeneratingSamples) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            color = TrackACyan,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            tint = TrackACyan,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Demo Jam",
                        style = MaterialTheme.typography.labelMedium,
                        color = TrackACyan
                    )
                }
            }

            val canExport = state.trackA.isLoaded && state.trackB.isLoaded &&
                state.exportState !is ExportState.Exporting
            Button(
                onClick = onExportClick,
                enabled = canExport,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = TrackBCoral,
                    contentColor = ObsidianBg,
                    disabledContainerColor = ElevatedDeck,
                    disabledContentColor = TextSecondary
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .height(40.dp)
                    .testTag("export_mashup_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = "Export MP4 mashup",
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Export",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun StudioDeckTabs(
    activeTab: StudioTab,
    onSelectTab: (StudioTab) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(GraphiteSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        StudioTabPill(
            label = "Waveforms",
            icon = Icons.Default.GraphicEq,
            selected = activeTab == StudioTab.WAVEFORMS,
            accentColor = TrackACyan,
            onClick = { onSelectTab(StudioTab.WAVEFORMS) },
            testTag = "tab_waveforms",
            modifier = Modifier.weight(1f)
        )
        StudioTabPill(
            label = "Speed Curve",
            icon = Icons.Default.Speed,
            selected = activeTab == StudioTab.SPEED_CURVE,
            accentColor = TrackBCoral,
            onClick = { onSelectTab(StudioTab.SPEED_CURVE) },
            testTag = "tab_speed_curve",
            modifier = Modifier.weight(1f)
        )
        StudioTabPill(
            label = "Gemini AI",
            icon = Icons.Default.AutoAwesome,
            selected = activeTab == StudioTab.AI_CHAT,
            accentColor = AiViolet,
            onClick = { onSelectTab(StudioTab.AI_CHAT) },
            testTag = "tab_ai_chat",
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun StudioTabPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = if (selected) accentColor.copy(alpha = 0.18f) else Color.Transparent,
        border = if (selected) {
            androidx.compose.foundation.BorderStroke(1.dp, accentColor.copy(alpha = 0.55f))
        } else null,
        modifier = modifier
            .height(42.dp)
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) accentColor else TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) TextPrimary else TextSecondary
            )
        }
    }
}

@Composable
private fun ExportStatusDialog(
    exportState: ExportState,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    onShareUri: (android.net.Uri) -> Unit
) {
    when (exportState) {
        ExportState.Idle -> Unit
        is ExportState.Exporting -> {
            AlertDialog(
                onDismissRequest = {},
                containerColor = GraphiteSurface,
                title = {
                    Text(
                        text = "Exporting Local MP4",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = exportState.stageLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        LinearProgressIndicator(
                            progress = { exportState.progressPercent / 100f },
                            color = TrackBCoral,
                            trackColor = DeckInputBg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                        Text(
                            text = "${exportState.progressPercent}% • Processing locally on-device",
                            style = MaterialTheme.typography.labelSmall,
                            color = TrackACyan
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = onCancel) {
                        Text("Cancel", color = TrackBCoral)
                    }
                }
            )
        }
        is ExportState.Success -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = GraphiteSurface,
                icon = {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Export succeeded",
                        tint = SuccessEmerald,
                        modifier = Modifier.size(36.dp)
                    )
                },
                title = {
                    Text(
                        text = "Mashup Exported",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "File: ${exportState.file.name}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Duration: ${formatTimecode(exportState.durationMs)} • 1280×720 16:9 Split-Screen",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        if (exportState.gallerySaved) {
                            Text(
                                text = "Saved to Movies/TempoSync on your device.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SuccessEmerald
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { onShareUri(exportState.shareUri) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TrackACyan,
                            contentColor = ObsidianBg
                        ),
                        modifier = Modifier.testTag("share_exported_mp4_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save / Share MP4")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Done", color = TextSecondary)
                    }
                }
            )
        }
        is ExportState.Error -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = GraphiteSurface,
                title = {
                    Text(
                        text = "Export Error",
                        style = MaterialTheme.typography.titleLarge,
                        color = ErrorCrimson
                    )
                },
                text = {
                    Text(
                        text = exportState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                },
                confirmButton = {
                    TextButton(onClick = onDismiss) {
                        Text("OK", color = TrackACyan)
                    }
                }
            )
        }
    }
}
