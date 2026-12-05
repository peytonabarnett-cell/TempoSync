package com.example.model

import android.net.Uri
import java.io.File
import kotlin.math.roundToInt

enum class TrackSlot {
    TRACK_A,
    TRACK_B
}

enum class SpeedDot {
    START,
    MIDDLE,
    END
}

data class SpeedCurve(
    val start: Float = 1.00f,
    val middle: Float = 1.00f,
    val end: Float = 1.00f
) {
    fun clamped(): SpeedCurve = SpeedCurve(
        start = quantizeSpeed(start),
        middle = quantizeSpeed(middle),
        end = quantizeSpeed(end)
    )

    /**
     * Evaluates instantaneous playback speed at normalized track progress t in [0f, 1f].
     * Piecewise linear interpolation across Start (0.0), Middle (0.5), End (1.0).
     */
    fun speedAtProgress(t: Float): Float {
        val clampedT = t.coerceIn(0f, 1f)
        val raw = if (clampedT <= 0.5f) {
            val localT = clampedT / 0.5f
            start + (middle - start) * localT
        } else {
            val localT = (clampedT - 0.5f) / 0.5f
            middle + (end - middle) * localT
        }
        return raw.coerceIn(MIN_SPEED, MAX_SPEED)
    }

    fun isUnity(): Boolean =
        start == 1.00f && middle == 1.00f && end == 1.00f

    companion object {
        const val MIN_SPEED = 0.50f
        const val MAX_SPEED = 1.50f
        const val STEP = 0.01f

        fun quantizeSpeed(value: Float): Float {
            val clamped = value.coerceIn(MIN_SPEED, MAX_SPEED)
            return (clamped * 100f).roundToInt() / 100f
        }
    }
}

data class TrackMediaState(
    val uri: Uri? = null,
    val displayName: String = "",
    val durationMs: Long = 0L,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val rotationDegrees: Int = 0,
    val volume: Float = 1.0f,
    val isMuted: Boolean = false,
    val waveformPeaks: FloatArray = FloatArray(0),
    val isExtractingWaveform: Boolean = false,
    val waveformError: String? = null
) {
    val isLoaded: Boolean get() = uri != null
}

data class ChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val appliedSummary: String? = null,
    val isError: Boolean = false
)

sealed interface AiControllerState {
    data object Idle : AiControllerState
    data object Thinking : AiControllerState
    data class Error(val message: String) : AiControllerState
}

sealed interface ExportState {
    data object Idle : ExportState
    data class Exporting(val progressPercent: Int, val stageLabel: String) : ExportState
    data class Success(
        val file: File,
        val shareUri: Uri,
        val gallerySaved: Boolean,
        val durationMs: Long
    ) : ExportState
    data class Error(val message: String) : ExportState
}

enum class StudioTab {
    WAVEFORMS,
    SPEED_CURVE,
    AI_CHAT
}

data class StudioUiState(
    val trackA: TrackMediaState = TrackMediaState(),
    val trackB: TrackMediaState = TrackMediaState(),
    val isPlaying: Boolean = false,
    val currentPositionMs: Long = 0L,
    val masterDurationMs: Long = 0L,
    val nudgeOffsetMs: Long = 0L,
    val waveformZoom: Float = 1.0f,
    val waveformScrollFraction: Float = 0f,
    val speedCurve: SpeedCurve = SpeedCurve(),
    val keepPitch: Boolean = true,
    val currentLiveSpeedB: Float = 1.00f,
    val activeTab: StudioTab = StudioTab.WAVEFORMS,
    val chatMessages: List<ChatMessage> = emptyList(),
    val aiState: AiControllerState = AiControllerState.Idle,
    val exportState: ExportState = ExportState.Idle,
    val isGeneratingSamples: Boolean = false,
    val statusBanner: String? = null
)

fun normalizeRotationDegrees(degrees: Int): Int {
    val mod = ((degrees % 360) + 360) % 360
    return when (mod) {
        90 -> 90
        180 -> 180
        270 -> -90
        else -> 0
    }
}
