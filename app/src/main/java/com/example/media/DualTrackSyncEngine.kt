package com.example.media

import android.content.Context
import android.net.Uri
import android.view.TextureView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.model.SpeedCurve
import kotlin.math.abs

/**
 * Manages two synchronized ExoPlayer instances (Track A Anchor + Track B Adjustable)
 * feeding TextureViews for 16:9 split-screen masking and live mixed audio playback.
 */
class DualTrackSyncEngine(context: Context) {

    private val musicAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    val playerA: ExoPlayer = ExoPlayer.Builder(context).build().apply {
        setAudioAttributes(musicAttributes, /* handleAudioFocus = */ false)
        repeatMode = Player.REPEAT_MODE_OFF
    }

    val playerB: ExoPlayer = ExoPlayer.Builder(context).build().apply {
        setAudioAttributes(musicAttributes, /* handleAudioFocus = */ false)
        repeatMode = Player.REPEAT_MODE_OFF
    }

    private var hasTrackA = false
    private var hasTrackB = false
    private var lastAppliedSpeed = 1.0f
    private var lastKeepPitch = true
    private var volumeA = 1.0f
    private var volumeB = 1.0f

    fun attachTextureViewA(textureView: TextureView?) {
        playerA.setVideoTextureView(textureView)
    }

    fun attachTextureViewB(textureView: TextureView?) {
        playerB.setVideoTextureView(textureView)
    }

    fun setTrackAMedia(uri: Uri?) {
        hasTrackA = uri != null
        if (uri != null) {
            playerA.setMediaItem(MediaItem.fromUri(uri))
            playerA.prepare()
            playerA.playWhenReady = false
        } else {
            playerA.stop()
            playerA.clearMediaItems()
        }
    }

    fun setTrackBMedia(uri: Uri?) {
        hasTrackB = uri != null
        if (uri != null) {
            playerB.setMediaItem(MediaItem.fromUri(uri))
            playerB.prepare()
            playerB.playWhenReady = false
        } else {
            playerB.stop()
            playerB.clearMediaItems()
        }
    }

    fun setVolumes(volA: Float, mutedA: Boolean, volB: Float, mutedB: Boolean) {
        volumeA = if (mutedA) 0f else volA.coerceIn(0f, 1f)
        volumeB = if (mutedB) 0f else volB.coerceIn(0f, 1f)
        playerA.volume = volumeA
        playerB.volume = volumeB
    }

    fun play(
        anchorPosMs: Long,
        nudgeOffsetMs: Long,
        speedCurve: SpeedCurve,
        keepPitch: Boolean
    ) {
        applyTrackBParameters(speedCurve, keepPitch, force = true)

        if (hasTrackA) {
            playerA.seekTo(anchorPosMs.coerceAtLeast(0L))
            playerA.playWhenReady = true
        }
        if (hasTrackB) {
            val targetB = anchorPosMs - nudgeOffsetMs
            if (targetB >= 0L) {
                val durB = playerB.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                if (targetB < durB) {
                    playerB.seekTo(targetB)
                    playerB.volume = volumeB
                    playerB.playWhenReady = true
                } else {
                    playerB.playWhenReady = false
                }
            } else {
                // Waiting for Track A to reach nudgeOffsetMs before Track B starts
                playerB.seekTo(0L)
                playerB.playWhenReady = false
                playerB.volume = 0f
            }
        }
    }

    fun pause() {
        if (hasTrackA) playerA.playWhenReady = false
        if (hasTrackB) playerB.playWhenReady = false
    }

    fun seekTo(
        anchorPosMs: Long,
        nudgeOffsetMs: Long,
        speedCurve: SpeedCurve,
        keepPitch: Boolean,
        resumeAfterSeek: Boolean
    ) {
        if (hasTrackA) {
            val durA = playerA.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
            playerA.seekTo(anchorPosMs.coerceIn(0L, durA))
        }
        if (hasTrackB) {
            val durB = playerB.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
            val targetB = (anchorPosMs - nudgeOffsetMs).coerceIn(0L, durB)
            playerB.seekTo(targetB)
            applyTrackBParameters(speedCurve, keepPitch, force = true)
            if (resumeAfterSeek && (anchorPosMs - nudgeOffsetMs) >= 0L && (anchorPosMs - nudgeOffsetMs) < durB) {
                playerB.volume = volumeB
                playerB.playWhenReady = true
            } else {
                playerB.playWhenReady = false
            }
        }
        if (hasTrackA) {
            playerA.playWhenReady = resumeAfterSeek
        }
    }

    /**
     * Called periodically (~25ms) during active playback to evaluate Track B's 3-dot speed curve,
     * enforce pitch lock, and handle positive nudge start-delays.
     */
    fun tick(
        nudgeOffsetMs: Long,
        speedCurve: SpeedCurve,
        keepPitch: Boolean
    ): TickResult {
        val anchorPos = when {
            hasTrackA -> playerA.currentPosition.coerceAtLeast(0L)
            hasTrackB -> (playerB.currentPosition + nudgeOffsetMs).coerceAtLeast(0L)
            else -> 0L
        }

        val liveSpeed = applyTrackBParameters(speedCurve, keepPitch, force = false)

        if (hasTrackA && hasTrackB && playerA.playWhenReady) {
            val targetB = anchorPos - nudgeOffsetMs
            val durB = playerB.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
            if (targetB < 0L) {
                if (playerB.playWhenReady) playerB.playWhenReady = false
                if (playerB.currentPosition != 0L) playerB.seekTo(0L)
                playerB.volume = 0f
            } else if (targetB < durB) {
                if (!playerB.playWhenReady && playerB.playbackState != Player.STATE_ENDED) {
                    playerB.seekTo(targetB)
                    playerB.volume = volumeB
                    playerB.playWhenReady = true
                } else {
                    playerB.volume = volumeB
                }
            }
        }

        val endedA = !hasTrackA || playerA.playbackState == Player.STATE_ENDED
        val endedB = !hasTrackB || playerB.playbackState == Player.STATE_ENDED
        val stillPlaying = (hasTrackA || hasTrackB) && !(endedA && endedB) &&
            (playerA.playWhenReady || playerB.playWhenReady)

        return TickResult(
            anchorPositionMs = anchorPos,
            liveSpeedB = liveSpeed,
            isPlaying = stillPlaying
        )
    }

    private fun applyTrackBParameters(
        speedCurve: SpeedCurve,
        keepPitch: Boolean,
        force: Boolean
    ): Float {
        if (!hasTrackB) return speedCurve.start
        val durB = playerB.duration.takeIf { it > 0L } ?: 1L
        val posB = playerB.currentPosition.coerceIn(0L, durB)
        val progress = (posB.toFloat() / durB.toFloat()).coerceIn(0f, 1f)
        val targetSpeed = speedCurve.speedAtProgress(progress)

        if (force || abs(targetSpeed - lastAppliedSpeed) >= 0.005f || keepPitch != lastKeepPitch) {
            val pitch = if (keepPitch) 1.0f else targetSpeed
            playerB.playbackParameters = PlaybackParameters(targetSpeed, pitch)
            lastAppliedSpeed = targetSpeed
            lastKeepPitch = keepPitch
        }
        return targetSpeed
    }

    fun release() {
        playerA.release()
        playerB.release()
    }

    data class TickResult(
        val anchorPositionMs: Long,
        val liveSpeedB: Float,
        val isPlaying: Boolean
    )
}
