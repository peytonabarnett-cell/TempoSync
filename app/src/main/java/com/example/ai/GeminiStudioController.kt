package com.example.ai

import android.util.Log
import com.example.model.SpeedCurve
import com.example.model.StudioUiState
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Locale

private const val TAG = "GeminiStudioController"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class StudioCommandAction(
    val reply: String,
    val setStartSpeed: Float? = null,
    val setMiddleSpeed: Float? = null,
    val setEndSpeed: Float? = null,
    val deltaStartSpeed: Float? = null,
    val deltaMiddleSpeed: Float? = null,
    val deltaEndSpeed: Float? = null,
    val setNudgeSeconds: Float? = null,
    val deltaNudgeSeconds: Float? = null,
    val keepPitch: Boolean? = null,
    val trackARotation: Int? = null,
    val trackBRotation: Int? = null,
    val playbackAction: String = "NONE",
    val resetAll: Boolean = false
)

class GeminiStudioController {

    private val commandSchema = Schema.obj(
        properties = mapOf(
            "reply" to Schema.string(
                description = "Friendly, concise studio engineer confirmation explaining the adjustments made."
            ),
            "setStartSpeed" to Schema.double(
                description = "Absolute speed for Track B Start dot (0.50 to 1.50).",
                nullable = true
            ),
            "setMiddleSpeed" to Schema.double(
                description = "Absolute speed for Track B Middle dot (0.50 to 1.50).",
                nullable = true
            ),
            "setEndSpeed" to Schema.double(
                description = "Absolute speed for Track B End dot (0.50 to 1.50).",
                nullable = true
            ),
            "deltaStartSpeed" to Schema.double(
                description = "Relative change to Start dot speed (e.g. +0.01 or -0.02).",
                nullable = true
            ),
            "deltaMiddleSpeed" to Schema.double(
                description = "Relative change to Middle dot speed (e.g. +0.01 or -0.02).",
                nullable = true
            ),
            "deltaEndSpeed" to Schema.double(
                description = "Relative change to End dot speed (e.g. +0.01 or -0.02).",
                nullable = true
            ),
            "setNudgeSeconds" to Schema.double(
                description = "Absolute Track B sync offset in seconds (negative shifts Track B left/earlier).",
                nullable = true
            ),
            "deltaNudgeSeconds" to Schema.double(
                description = "Relative shift to Track B sync offset in seconds. Left = negative (e.g. -0.05), Right = positive (e.g. +0.05).",
                nullable = true
            ),
            "keepPitch" to Schema.boolean(
                description = "Set Track B Keep Pitch mode true (in tune) or false (varispeed).",
                nullable = true
            ),
            "trackARotation" to Schema.integer(
                description = "Track A rotation in degrees: 0, 90, -90, or 180.",
                nullable = true
            ),
            "trackBRotation" to Schema.integer(
                description = "Track B rotation in degrees: 0, 90, -90, or 180.",
                nullable = true
            ),
            "playbackAction" to Schema.enumeration(
                values = listOf("NONE", "PLAY", "PAUSE", "TOGGLE", "RESTART"),
                description = "Optional transport playback action."
            ),
            "resetAll" to Schema.boolean(
                description = "If true, resets speed curve to 1.00x, nudge to 0.00s, Keep Pitch to true, and rotations to 0.",
                nullable = true
            )
        ),
        optionalProperties = listOf(
            "setStartSpeed",
            "setMiddleSpeed",
            "setEndSpeed",
            "deltaStartSpeed",
            "deltaMiddleSpeed",
            "deltaEndSpeed",
            "setNudgeSeconds",
            "deltaNudgeSeconds",
            "keepPitch",
            "trackARotation",
            "trackBRotation",
            "resetAll"
        )
    )

    private val systemPrompt: Content = content {
        text(
            """
            You are TempoSync Studio AI, an expert audio/video mashup assistant embedded inside the TempoSync split-screen mashup app.
            You control Track A (Anchor Track) and Track B (Adjustable Track).
            Interpret the user's natural-language command and output structured JSON matching the response schema.

            Rules for translating commands:
            - Speed dots belong to Track B: Start, Middle, and End (valid range 0.50 to 1.50, 0.01 precision).
            - "Set all three speed dots to 0.98x" -> setStartSpeed=0.98, setMiddleSpeed=0.98, setEndSpeed=0.98.
            - "Speed up the middle dot by 0.01x" -> deltaMiddleSpeed=0.01.
            - "Slow down the end dot by 0.02x" -> deltaEndSpeed=-0.02.
            - "Nudge Track B left by 0.05 seconds" -> deltaNudgeSeconds=-0.05 (left is negative, right is positive).
            - "Nudge Track B right by 0.03s" -> deltaNudgeSeconds=0.03.
            - "Keep pitch on/off" -> keepPitch=true/false.
            - "Rotate Track A 90" or "Rotate Track B -90" -> trackARotation / trackBRotation in {0, 90, -90, 180}.
            - For questions or advice (e.g. how to align snare drums), give helpful studio tips in "reply" and leave parameter fields null and playbackAction="NONE".
            - Always keep "reply" concise, clear, and under 2 sentences.
            """.trimIndent()
        )
    }

    private fun buildGenerationConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = commandSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildGenerationConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildGenerationConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun interpretCommand(
        userMessage: String,
        studioState: StudioUiState,
        recentHistory: List<Pair<String, String>>
    ): StudioCommandAction {
        val stateSnapshot = buildString {
            appendLine("Current Studio State:")
            appendLine(
                String.format(
                    Locale.US,
                    "- Track B Speed Curve: Start=%.2fx, Middle=%.2fx, End=%.2fx",
                    studioState.speedCurve.start,
                    studioState.speedCurve.middle,
                    studioState.speedCurve.end
                )
            )
            appendLine(
                String.format(
                    Locale.US,
                    "- Track B Nudge Sync Offset: %.2f seconds",
                    studioState.nudgeOffsetMs / 1000.0
                )
            )
            appendLine("- Track B Keep Pitch: ${studioState.keepPitch}")
            appendLine("- Track A Rotation: ${studioState.trackA.rotationDegrees} deg, Loaded: ${studioState.trackA.isLoaded}")
            appendLine("- Track B Rotation: ${studioState.trackB.rotationDegrees} deg, Loaded: ${studioState.trackB.isLoaded}")
            appendLine("- Playing: ${studioState.isPlaying}")
            if (recentHistory.isNotEmpty()) {
                appendLine("Recent commands:")
                recentHistory.takeLast(4).forEach { (u, m) ->
                    appendLine("  User: $u -> Studio: $m")
                }
            }
            appendLine("User Command: $userMessage")
        }

        val jsonText = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(stateSnapshot).collect { chunk ->
                val text = chunk.text
                if (!text.isNullOrEmpty()) {
                    buffer.append(text)
                }
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("Gemini returned an empty response.")
        }

        val json = JSONObject(jsonText)
        return StudioCommandAction(
            reply = json.optString("reply", "Updated studio controls."),
            setStartSpeed = json.optNullableFloat("setStartSpeed"),
            setMiddleSpeed = json.optNullableFloat("setMiddleSpeed"),
            setEndSpeed = json.optNullableFloat("setEndSpeed"),
            deltaStartSpeed = json.optNullableFloat("deltaStartSpeed"),
            deltaMiddleSpeed = json.optNullableFloat("deltaMiddleSpeed"),
            deltaEndSpeed = json.optNullableFloat("deltaEndSpeed"),
            setNudgeSeconds = json.optNullableFloat("setNudgeSeconds"),
            deltaNudgeSeconds = json.optNullableFloat("deltaNudgeSeconds"),
            keepPitch = json.optNullableBoolean("keepPitch"),
            trackARotation = json.optNullableInt("trackARotation"),
            trackBRotation = json.optNullableInt("trackBRotation"),
            playbackAction = json.optString("playbackAction", "NONE"),
            resetAll = json.optBoolean("resetAll", false)
        )
    }

    private fun JSONObject.optNullableFloat(key: String): Float? =
        if (!has(key) || isNull(key)) null else optDouble(key).toFloat()

    private fun JSONObject.optNullableBoolean(key: String): Boolean? =
        if (!has(key) || isNull(key)) null else optBoolean(key)

    private fun JSONObject.optNullableInt(key: String): Int? =
        if (!has(key) || isNull(key)) null else optInt(key)
}

fun applyStudioCommandAction(
    current: StudioUiState,
    action: StudioCommandAction
): Pair<StudioUiState, String?> {
    if (action.resetAll) {
        val next = current.copy(
            speedCurve = SpeedCurve(1.00f, 1.00f, 1.00f),
            nudgeOffsetMs = 0L,
            keepPitch = true,
            trackA = current.trackA.copy(rotationDegrees = 0),
            trackB = current.trackB.copy(rotationDegrees = 0)
        )
        return next to "Reset curve, sync, pitch & rotations"
    }

    val changes = mutableListOf<String>()

    var start = current.speedCurve.start
    var middle = current.speedCurve.middle
    var end = current.speedCurve.end

    action.setStartSpeed?.let { start = SpeedCurve.quantizeSpeed(it) }
    action.deltaStartSpeed?.let { start = SpeedCurve.quantizeSpeed(start + it) }

    action.setMiddleSpeed?.let { middle = SpeedCurve.quantizeSpeed(it) }
    action.deltaMiddleSpeed?.let { middle = SpeedCurve.quantizeSpeed(middle + it) }

    action.setEndSpeed?.let { end = SpeedCurve.quantizeSpeed(it) }
    action.deltaEndSpeed?.let { end = SpeedCurve.quantizeSpeed(end + it) }

    val nextCurve = SpeedCurve(start, middle, end).clamped()
    if (nextCurve != current.speedCurve) {
        changes += String.format(
            Locale.US,
            "Curve %.2fx/%.2fx/%.2fx",
            nextCurve.start,
            nextCurve.middle,
            nextCurve.end
        )
    }

    var nextNudgeMs = current.nudgeOffsetMs
    action.setNudgeSeconds?.let {
        nextNudgeMs = kotlin.math.round(it * 1000.0).toLong().coerceIn(-30_000L, 30_000L)
    }
    action.deltaNudgeSeconds?.let {
        val deltaMs = kotlin.math.round(it * 1000.0).toLong()
        nextNudgeMs = (nextNudgeMs + deltaMs).coerceIn(-30_000L, 30_000L)
    }
    if (nextNudgeMs != current.nudgeOffsetMs) {
        val sign = if (nextNudgeMs >= 0) "+" else ""
        changes += String.format(Locale.US, "Sync %s%.2fs", sign, nextNudgeMs / 1000.0)
    }

    val nextKeepPitch = action.keepPitch ?: current.keepPitch
    if (nextKeepPitch != current.keepPitch) {
        changes += "Keep Pitch ${if (nextKeepPitch) "ON" else "OFF"}"
    }

    val nextRotA = action.trackARotation?.let { com.example.model.normalizeRotationDegrees(it) }
        ?: current.trackA.rotationDegrees
    if (nextRotA != current.trackA.rotationDegrees) {
        changes += "Track A ${nextRotA}°"
    }

    val nextRotB = action.trackBRotation?.let { com.example.model.normalizeRotationDegrees(it) }
        ?: current.trackB.rotationDegrees
    if (nextRotB != current.trackB.rotationDegrees) {
        changes += "Track B ${nextRotB}°"
    }

    val nextState = current.copy(
        speedCurve = nextCurve,
        nudgeOffsetMs = nextNudgeMs,
        keepPitch = nextKeepPitch,
        trackA = current.trackA.copy(rotationDegrees = nextRotA),
        trackB = current.trackB.copy(rotationDegrees = nextRotB)
    )

    val summary = if (changes.isEmpty()) null else changes.joinToString(" • ")
    return nextState to summary
}
