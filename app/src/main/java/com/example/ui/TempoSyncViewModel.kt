package com.example.ui

import android.app.Application
import android.net.Uri
import android.util.Log
import android.view.TextureView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.GeminiStudioController
import com.example.ai.applyStudioCommandAction
import com.example.media.AudioWaveformExtractor
import com.example.media.DualTrackSyncEngine
import com.example.media.LocalTestClipGenerator
import com.example.media.MashupExporter
import com.example.model.AiControllerState
import com.example.model.ChatMessage
import com.example.model.ExportState
import com.example.model.SpeedCurve
import com.example.model.SpeedDot
import com.example.model.StudioTab
import com.example.model.StudioUiState
import com.example.model.TrackSlot
import com.example.model.normalizeRotationDegrees
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.max

private const val TAG = "TempoSyncViewModel"

class TempoSyncViewModel(application: Application) : AndroidViewModel(application) {

    private val syncEngine = DualTrackSyncEngine(application.applicationContext)
    private val geminiController = GeminiStudioController()

    private val _uiState = MutableStateFlow(
        StudioUiState(
            chatMessages = listOf(
                ChatMessage(
                    id = "welcome",
                    isUser = false,
                    text = "Studio AI ready. Ask me to adjust Track B's 3-dot speed curve, nudge sync in seconds, toggle Keep Pitch, or rotate either deck."
                )
            )
        )
    )
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    private var tickerJob: Job? = null
    private var exportJob: Job? = null
    private val recentAiHistory = mutableListOf<Pair<String, String>>()

    fun attachTextureView(slot: TrackSlot, textureView: TextureView?) {
        when (slot) {
            TrackSlot.TRACK_A -> syncEngine.attachTextureViewA(textureView)
            TrackSlot.TRACK_B -> syncEngine.attachTextureViewB(textureView)
        }
    }

    fun loadTrack(slot: TrackSlot, uri: Uri) {
        pausePlayback()

        when (slot) {
            TrackSlot.TRACK_A -> {
                syncEngine.setTrackAMedia(uri)
                _uiState.update {
                    it.copy(
                        trackA = it.trackA.copy(
                            uri = uri,
                            displayName = "Loading Track A...",
                            isExtractingWaveform = true,
                            waveformError = null
                        ),
                        statusBanner = null
                    )
                }
            }
            TrackSlot.TRACK_B -> {
                syncEngine.setTrackBMedia(uri)
                _uiState.update {
                    it.copy(
                        trackB = it.trackB.copy(
                            uri = uri,
                            displayName = "Loading Track B...",
                            isExtractingWaveform = true,
                            waveformError = null
                        ),
                        statusBanner = null
                    )
                }
            }
        }

        viewModelScope.launch {
            val extracted = AudioWaveformExtractor.extract(getApplication(), uri)
            _uiState.update { state ->
                val updatedA = if (slot == TrackSlot.TRACK_A) {
                    state.trackA.copy(
                        displayName = extracted.displayName,
                        durationMs = extracted.durationMs,
                        videoWidth = extracted.videoWidth,
                        videoHeight = extracted.videoHeight,
                        waveformPeaks = extracted.waveformPeaks,
                        isExtractingWaveform = false,
                        waveformError = if (extracted.hasAudio) null else "No audio stream detected"
                    )
                } else state.trackA

                val updatedB = if (slot == TrackSlot.TRACK_B) {
                    state.trackB.copy(
                        displayName = extracted.displayName,
                        durationMs = extracted.durationMs,
                        videoWidth = extracted.videoWidth,
                        videoHeight = extracted.videoHeight,
                        waveformPeaks = extracted.waveformPeaks,
                        isExtractingWaveform = false,
                        waveformError = if (extracted.hasAudio) null else "No audio stream detected"
                    )
                } else state.trackB

                val masterDur = max(updatedA.durationMs, updatedB.durationMs)
                state.copy(
                    trackA = updatedA,
                    trackB = updatedB,
                    masterDurationMs = masterDur,
                    currentPositionMs = 0L
                )
            }
            val current = _uiState.value
            syncEngine.seekTo(
                anchorPosMs = 0L,
                nudgeOffsetMs = current.nudgeOffsetMs,
                speedCurve = current.speedCurve,
                keepPitch = current.keepPitch,
                resumeAfterSeek = false
            )
        }
    }

    fun generateLocalTestClips() {
        if (_uiState.value.isGeneratingSamples) return
        pausePlayback()
        _uiState.update {
            it.copy(
                isGeneratingSamples = true,
                statusBanner = "Synthesizing local 120 BPM & 122.4 BPM test MP4s on-device..."
            )
        }
        viewModelScope.launch {
            try {
                val pair = LocalTestClipGenerator.generateLocalJamPair(getApplication())
                loadTrack(TrackSlot.TRACK_A, pair.trackAUri)
                loadTrack(TrackSlot.TRACK_B, pair.trackBUri)
                _uiState.update {
                    it.copy(
                        isGeneratingSamples = false,
                        statusBanner = "Local test tracks ready. Try 0.98x speed & -0.06s nudge!"
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to generate local test clips", e)
                _uiState.update {
                    it.copy(
                        isGeneratingSamples = false,
                        statusBanner = "Could not synthesize local clips: ${e.localizedMessage}"
                    )
                }
            }
        }
    }

    fun togglePlayPause() {
        val state = _uiState.value
        if (!state.trackA.isLoaded && !state.trackB.isLoaded) return
        if (state.isPlaying) {
            pausePlayback()
        } else {
            val startPos = if (state.masterDurationMs > 0L &&
                state.currentPositionMs >= state.masterDurationMs - 80L
            ) {
                0L
            } else {
                state.currentPositionMs
            }
            startPlayback(startPos)
        }
    }

    fun restart() {
        val wasPlaying = _uiState.value.isPlaying
        seekTo(0L)
        if (!wasPlaying && (_uiState.value.trackA.isLoaded || _uiState.value.trackB.isLoaded)) {
            startPlayback(0L)
        }
    }

    fun seekTo(positionMs: Long) {
        val state = _uiState.value
        val clamped = positionMs.coerceIn(0L, state.masterDurationMs.coerceAtLeast(0L))
        _uiState.update { it.copy(currentPositionMs = clamped) }
        syncEngine.seekTo(
            anchorPosMs = clamped,
            nudgeOffsetMs = state.nudgeOffsetMs,
            speedCurve = state.speedCurve,
            keepPitch = state.keepPitch,
            resumeAfterSeek = state.isPlaying
        )
    }

    private fun startPlayback(fromMs: Long) {
        val state = _uiState.value
        syncEngine.play(
            anchorPosMs = fromMs,
            nudgeOffsetMs = state.nudgeOffsetMs,
            speedCurve = state.speedCurve,
            keepPitch = state.keepPitch
        )
        _uiState.update { it.copy(isPlaying = true, currentPositionMs = fromMs) }
        startTicker()
    }

    private fun pausePlayback() {
        tickerJob?.cancel()
        tickerJob = null
        syncEngine.pause()
        _uiState.update { it.copy(isPlaying = false) }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch {
            while (isActive) {
                val state = _uiState.value
                val tick = syncEngine.tick(
                    nudgeOffsetMs = state.nudgeOffsetMs,
                    speedCurve = state.speedCurve,
                    keepPitch = state.keepPitch
                )
                if (!tick.isPlaying) {
                    _uiState.update {
                        it.copy(
                            isPlaying = false,
                            currentPositionMs = tick.anchorPositionMs,
                            currentLiveSpeedB = tick.liveSpeedB
                        )
                    }
                    break
                } else {
                    _uiState.update {
                        it.copy(
                            currentPositionMs = tick.anchorPositionMs,
                            currentLiveSpeedB = tick.liveSpeedB
                        )
                    }
                }
                delay(28L)
            }
        }
    }

    fun setRotation(slot: TrackSlot, degrees: Int) {
        val normalized = normalizeRotationDegrees(degrees)
        _uiState.update { state ->
            when (slot) {
                TrackSlot.TRACK_A -> state.copy(trackA = state.trackA.copy(rotationDegrees = normalized))
                TrackSlot.TRACK_B -> state.copy(trackB = state.trackB.copy(rotationDegrees = normalized))
            }
        }
    }

    fun toggleMute(slot: TrackSlot) {
        _uiState.update { state ->
            val next = when (slot) {
                TrackSlot.TRACK_A -> state.copy(trackA = state.trackA.copy(isMuted = !state.trackA.isMuted))
                TrackSlot.TRACK_B -> state.copy(trackB = state.trackB.copy(isMuted = !state.trackB.isMuted))
            }
            syncEngine.setVolumes(
                volA = next.trackA.volume,
                mutedA = next.trackA.isMuted,
                volB = next.trackB.volume,
                mutedB = next.trackB.isMuted
            )
            next
        }
    }

    fun setVolume(slot: TrackSlot, volume: Float) {
        val v = volume.coerceIn(0f, 1f)
        _uiState.update { state ->
            val next = when (slot) {
                TrackSlot.TRACK_A -> state.copy(trackA = state.trackA.copy(volume = v, isMuted = false))
                TrackSlot.TRACK_B -> state.copy(trackB = state.trackB.copy(volume = v, isMuted = false))
            }
            syncEngine.setVolumes(
                volA = next.trackA.volume,
                mutedA = next.trackA.isMuted,
                volB = next.trackB.volume,
                mutedB = next.trackB.isMuted
            )
            next
        }
    }

    fun nudgeTrackB(deltaMs: Long) {
        _uiState.update { state ->
            val nextOffset = (state.nudgeOffsetMs + deltaMs).coerceIn(-30_000L, 30_000L)
            state.copy(nudgeOffsetMs = nextOffset)
        }
        val state = _uiState.value
        syncEngine.seekTo(
            anchorPosMs = state.currentPositionMs,
            nudgeOffsetMs = state.nudgeOffsetMs,
            speedCurve = state.speedCurve,
            keepPitch = state.keepPitch,
            resumeAfterSeek = state.isPlaying
        )
    }

    fun resetNudge() {
        _uiState.update { it.copy(nudgeOffsetMs = 0L) }
        val state = _uiState.value
        syncEngine.seekTo(
            anchorPosMs = state.currentPositionMs,
            nudgeOffsetMs = 0L,
            speedCurve = state.speedCurve,
            keepPitch = state.keepPitch,
            resumeAfterSeek = state.isPlaying
        )
    }

    fun setWaveformZoom(zoom: Float) {
        val clampedZoom = zoom.coerceIn(1f, 12f)
        _uiState.update { state ->
            val maxScroll = (1f - (1f / clampedZoom)).coerceAtLeast(0f)
            state.copy(
                waveformZoom = clampedZoom,
                waveformScrollFraction = state.waveformScrollFraction.coerceIn(0f, maxScroll)
            )
        }
    }

    fun setWaveformScrollFraction(fraction: Float) {
        _uiState.update { state ->
            val maxScroll = (1f - (1f / state.waveformZoom)).coerceAtLeast(0f)
            state.copy(waveformScrollFraction = fraction.coerceIn(0f, maxScroll))
        }
    }

    fun updateSpeedDot(dot: SpeedDot, value: Float) {
        val quantized = SpeedCurve.quantizeSpeed(value)
        _uiState.update { state ->
            val nextCurve = when (dot) {
                SpeedDot.START -> state.speedCurve.copy(start = quantized)
                SpeedDot.MIDDLE -> state.speedCurve.copy(middle = quantized)
                SpeedDot.END -> state.speedCurve.copy(end = quantized)
            }
            state.copy(speedCurve = nextCurve)
        }
        applyLiveTrackBParams()
    }

    fun nudgeSpeedDot(dot: SpeedDot, delta: Float) {
        val cur = _uiState.value.speedCurve
        val currentVal = when (dot) {
            SpeedDot.START -> cur.start
            SpeedDot.MIDDLE -> cur.middle
            SpeedDot.END -> cur.end
        }
        updateSpeedDot(dot, currentVal + delta)
    }

    fun resetSpeedCurve() {
        _uiState.update { it.copy(speedCurve = SpeedCurve(1.00f, 1.00f, 1.00f)) }
        applyLiveTrackBParams()
    }

    fun setKeepPitch(enabled: Boolean) {
        _uiState.update { it.copy(keepPitch = enabled) }
        applyLiveTrackBParams()
    }

    private fun applyLiveTrackBParams() {
        val state = _uiState.value
        val tick = syncEngine.tick(
            nudgeOffsetMs = state.nudgeOffsetMs,
            speedCurve = state.speedCurve,
            keepPitch = state.keepPitch
        )
        _uiState.update { it.copy(currentLiveSpeedB = tick.liveSpeedB) }
    }

    fun selectTab(tab: StudioTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun sendAiCommand(rawText: String) {
        val prompt = rawText.trim()
        if (prompt.isEmpty() || _uiState.value.aiState is AiControllerState.Thinking) return

        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = prompt
        )
        _uiState.update {
            it.copy(
                chatMessages = it.chatMessages + userMsg,
                aiState = AiControllerState.Thinking
            )
        }

        viewModelScope.launch {
            try {
                val snapshot = _uiState.value
                val action = geminiController.interpretCommand(
                    userMessage = prompt,
                    studioState = snapshot,
                    recentHistory = recentAiHistory
                )

                var appliedSummary: String? = null
                var syncChanged = false

                _uiState.update { cur ->
                    val (updated, summary) = applyStudioCommandAction(cur, action)
                    syncChanged = updated.nudgeOffsetMs != cur.nudgeOffsetMs ||
                        updated.speedCurve != cur.speedCurve ||
                        updated.keepPitch != cur.keepPitch
                    appliedSummary = summary
                    val botMsg = ChatMessage(
                        id = UUID.randomUUID().toString(),
                        isUser = false,
                        text = action.reply,
                        appliedSummary = summary
                    )
                    updated.copy(
                        chatMessages = updated.chatMessages + botMsg,
                        aiState = AiControllerState.Idle
                    )
                }

                recentAiHistory.add(prompt to action.reply)

                if (syncChanged) {
                    val latest = _uiState.value
                    syncEngine.seekTo(
                        anchorPosMs = latest.currentPositionMs,
                        nudgeOffsetMs = latest.nudgeOffsetMs,
                        speedCurve = latest.speedCurve,
                        keepPitch = latest.keepPitch,
                        resumeAfterSeek = latest.isPlaying
                    )
                }

                when (action.playbackAction) {
                    "PLAY" -> if (!_uiState.value.isPlaying) togglePlayPause()
                    "PAUSE" -> if (_uiState.value.isPlaying) pausePlayback()
                    "TOGGLE" -> togglePlayPause()
                    "RESTART" -> restart()
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Gemini command timed out", e)
                appendAiError("Gemini request timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini command failed", e)
                appendAiError(e.localizedMessage ?: "Failed to process Gemini command.")
            }
        }
    }

    private fun appendAiError(message: String) {
        val errMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = false,
            text = message,
            isError = true
        )
        _uiState.update {
            it.copy(
                chatMessages = it.chatMessages + errMsg,
                aiState = AiControllerState.Error(message)
            )
        }
    }

    fun exportMashup() {
        val state = _uiState.value
        if (!state.trackA.isLoaded || !state.trackB.isLoaded) {
            _uiState.update {
                it.copy(exportState = ExportState.Error("Load both Track A and Track B before exporting."))
            }
            return
        }
        pausePlayback()
        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            _uiState.update { it.copy(exportState = ExportState.Exporting(0, "Starting local render...")) }
            try {
                val result = MashupExporter.exportSplitScreenMashup(
                    context = getApplication(),
                    trackA = state.trackA,
                    trackB = state.trackB,
                    nudgeOffsetMs = state.nudgeOffsetMs,
                    speedCurve = state.speedCurve,
                    keepPitch = state.keepPitch,
                    onProgress = { pct, stage ->
                        _uiState.update {
                            it.copy(exportState = ExportState.Exporting(pct, stage))
                        }
                    }
                )
                _uiState.update {
                    it.copy(
                        exportState = ExportState.Success(
                            file = result.outputFile,
                            shareUri = result.shareUri,
                            gallerySaved = result.savedToGallery,
                            durationMs = result.durationMs
                        )
                    )
                }
            } catch (e: CancellationException) {
                _uiState.update { it.copy(exportState = ExportState.Idle) }
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Export failed", e)
                _uiState.update {
                    it.copy(
                        exportState = ExportState.Error(
                            e.localizedMessage ?: "Export failed on this device."
                        )
                    )
                }
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
        exportJob = null
        _uiState.update { it.copy(exportState = ExportState.Idle) }
    }

    fun dismissExportDialog() {
        _uiState.update { it.copy(exportState = ExportState.Idle) }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    override fun onCleared() {
        super.onCleared()
        tickerJob?.cancel()
        exportJob?.cancel()
        syncEngine.release()
    }
}
