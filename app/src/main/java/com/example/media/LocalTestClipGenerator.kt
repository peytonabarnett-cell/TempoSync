package com.example.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private const val TAG = "LocalTestClipGenerator"

data class GeneratedJamPair(
    val trackAUri: Uri,
    val trackBUri: Uri
)

/**
 * Generates two real local H.264/AAC MP4 files on-device (no network) with distinct BPMs,
 * snare drum transients, and visual beat indicators so users can test split-screen sync
 * immediately even if the device gallery is empty.
 */
object LocalTestClipGenerator {

    suspend fun generateLocalJamPair(context: Context): GeneratedJamPair = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "samples").apply { mkdirs() }
        val fileA = File(dir, "TrackA_Anchor_120BPM.mp4")
        val fileB = File(dir, "TrackB_Guitar_122BPM.mp4")

        synthesizeClip(
            outputFile = fileA,
            bpm = 120.0,
            initialOffsetSec = 0.0,
            durationSec = 10.0,
            isAnchorCyan = true
        )
        synthesizeClip(
            outputFile = fileB,
            bpm = 122.45, // ~0.98x matches 120 BPM!
            initialOffsetSec = 0.06,
            durationSec = 10.0,
            isAnchorCyan = false
        )

        GeneratedJamPair(
            trackAUri = Uri.fromFile(fileA),
            trackBUri = Uri.fromFile(fileB)
        )
    }

    private fun synthesizeClip(
        outputFile: File,
        bpm: Double,
        initialOffsetSec: Double,
        durationSec: Double,
        isAnchorCyan: Boolean
    ) {
        if (outputFile.exists()) outputFile.delete()

        val width = 320
        val height = 240
        val fps = 24
        val totalFrames = (durationSec * fps).toInt()
        val sampleRate = 44100
        val totalSamples = (durationSec * sampleRate).toInt()

        val videoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
            )
            setInteger(MediaFormat.KEY_BIT_RATE, 600_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val audioFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }

        val videoCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val audioCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

        try {
            videoCodec.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            videoCodec.start()

            audioCodec.configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            audioCodec.start()

            var videoTrackIndex = -1
            var audioTrackIndex = -1
            var muxerStarted = false

            val videoInfo = MediaCodec.BufferInfo()
            val audioInfo = MediaCodec.BufferInfo()

            var videoFrameIdx = 0
            var videoInputDone = false
            var videoOutputDone = false

            var audioSampleCursor = 0
            var audioInputDone = false
            var audioOutputDone = false

            val beatPeriodSec = 60.0 / bpm
            val rng = Random(if (isAnchorCyan) 101 else 202)
            val yuvBuffer = ByteArray(width * height * 3 / 2)

            while (!videoOutputDone || !audioOutputDone) {
                // 1. Feed video frame
                if (!videoInputDone) {
                    val inIdx = videoCodec.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        if (videoFrameIdx >= totalFrames) {
                            videoCodec.queueInputBuffer(
                                inIdx,
                                0,
                                0,
                                0L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            videoInputDone = true
                        } else {
                            val timeSec = videoFrameIdx.toDouble() / fps
                            val beatPhase = ((timeSec + initialOffsetSec) / beatPeriodSec)
                            val beatFrac = beatPhase - kotlin.math.floor(beatPhase)
                            val beatNum = kotlin.math.floor(beatPhase).toInt() % 4
                            val isSnareBeat = beatNum == 1 || beatNum == 3
                            val pulse = exp(-beatFrac * 7.0).toFloat()

                            val image = runCatching { videoCodec.getInputImage(inIdx) }.getOrNull()
                            val ptsUs = (videoFrameIdx * 1_000_000L) / fps
                            if (image != null) {
                                fillSyntheticImageYuv420(
                                    image = image,
                                    width = width,
                                    height = height,
                                    pulse = pulse,
                                    isSnare = isSnareBeat,
                                    isCyan = isAnchorCyan,
                                    frameProgress = videoFrameIdx.toFloat() / totalFrames
                                )
                                videoCodec.queueInputBuffer(inIdx, 0, yuvBuffer.size, ptsUs, 0)
                            } else {
                                fillSyntheticFrameYuv420(
                                    buffer = yuvBuffer,
                                    width = width,
                                    height = height,
                                    pulse = pulse,
                                    isSnare = isSnareBeat,
                                    isCyan = isAnchorCyan,
                                    frameProgress = videoFrameIdx.toFloat() / totalFrames
                                )
                                val inputBuf = videoCodec.getInputBuffer(inIdx)
                                if (inputBuf != null) {
                                    inputBuf.clear()
                                    val len = minOf(inputBuf.remaining(), yuvBuffer.size)
                                    inputBuf.put(yuvBuffer, 0, len)
                                    videoCodec.queueInputBuffer(inIdx, 0, len, ptsUs, 0)
                                }
                            }
                            videoFrameIdx++
                        }
                    }
                }

                // 2. Feed audio chunk (1024 samples per AAC frame)
                if (!audioInputDone) {
                    val inIdx = audioCodec.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        if (audioSampleCursor >= totalSamples) {
                            audioCodec.queueInputBuffer(
                                inIdx,
                                0,
                                0,
                                0L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            audioInputDone = true
                        } else {
                            val chunkSamples = minOf(1024, totalSamples - audioSampleCursor)
                            val inputBuf = audioCodec.getInputBuffer(inIdx)
                            if (inputBuf != null) {
                                inputBuf.clear()
                                val ptsUs = (audioSampleCursor * 1_000_000L) / sampleRate
                                for (s in 0 until chunkSamples) {
                                    val globalSample = audioSampleCursor + s
                                    val t = globalSample.toDouble() / sampleRate
                                    val sampleFloat = synthesizeAudioSample(
                                        t = t,
                                        beatPeriodSec = beatPeriodSec,
                                        offsetSec = initialOffsetSec,
                                        isAnchor = isAnchorCyan,
                                        rng = rng
                                    )
                                    val pcm = (sampleFloat * 28000f).toInt().coerceIn(-32767, 32767).toShort()
                                    inputBuf.put((pcm.toInt() and 0xFF).toByte())
                                    inputBuf.put(((pcm.toInt() shr 8) and 0xFF).toByte())
                                }
                                audioCodec.queueInputBuffer(inIdx, 0, chunkSamples * 2, ptsUs, 0)
                            }
                            audioSampleCursor += chunkSamples
                        }
                    }
                }

                // 3. Drain video output
                if (!videoOutputDone) {
                    val outIdx = videoCodec.dequeueOutputBuffer(videoInfo, 5_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            videoTrackIndex = muxer.addTrack(videoCodec.outputFormat)
                            if (videoTrackIndex >= 0 && audioTrackIndex >= 0 && !muxerStarted) {
                                muxer.start()
                                muxerStarted = true
                            }
                        }
                        outIdx >= 0 -> {
                            val outBuf = videoCodec.getOutputBuffer(outIdx)
                            if (outBuf != null && videoInfo.size > 0 && (videoInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                if (muxerStarted) {
                                    outBuf.position(videoInfo.offset)
                                    outBuf.limit(videoInfo.offset + videoInfo.size)
                                    muxer.writeSampleData(videoTrackIndex, outBuf, videoInfo)
                                }
                            }
                            videoCodec.releaseOutputBuffer(outIdx, false)
                            if ((videoInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                videoOutputDone = true
                            }
                        }
                    }
                }

                // 4. Drain audio output
                if (!audioOutputDone) {
                    val outIdx = audioCodec.dequeueOutputBuffer(audioInfo, 5_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            audioTrackIndex = muxer.addTrack(audioCodec.outputFormat)
                            if (videoTrackIndex >= 0 && audioTrackIndex >= 0 && !muxerStarted) {
                                muxer.start()
                                muxerStarted = true
                            }
                        }
                        outIdx >= 0 -> {
                            val outBuf = audioCodec.getOutputBuffer(outIdx)
                            if (outBuf != null && audioInfo.size > 0 && (audioInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                if (muxerStarted) {
                                    outBuf.position(audioInfo.offset)
                                    outBuf.limit(audioInfo.offset + audioInfo.size)
                                    muxer.writeSampleData(audioTrackIndex, outBuf, audioInfo)
                                }
                            }
                            audioCodec.releaseOutputBuffer(outIdx, false)
                            if ((audioInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                audioOutputDone = true
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error synthesizing local test clip ${outputFile.name}", e)
            throw e
        } finally {
            runCatching { videoCodec.stop() }
            runCatching { videoCodec.release() }
            runCatching { audioCodec.stop() }
            runCatching { audioCodec.release() }
            runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    private fun synthesizeAudioSample(
        t: Double,
        beatPeriodSec: Double,
        offsetSec: Double,
        isAnchor: Boolean,
        rng: Random
    ): Float {
        val shiftedT = (t - offsetSec).coerceAtLeast(0.0)
        val beatIndex = kotlin.math.floor(shiftedT / beatPeriodSec).toInt()
        val timeInBeat = shiftedT - (beatIndex * beatPeriodSec)
        val beatInBar = beatIndex % 4

        var sample = 0.0

        // Snare spike on beats 1 and 3 (beats 2 and 4 in musicians' counting)
        if (beatInBar == 1 || beatInBar == 3) {
            if (timeInBeat < 0.16) {
                val env = exp(-timeInBeat * 28.0)
                val body = sin(2.0 * PI * 185.0 * timeInBeat) * exp(-timeInBeat * 40.0)
                val noise = (rng.nextDouble() * 2.0 - 1.0) * env
                sample += (noise * 0.72 + body * 0.45)
            }
        } else {
            // Punchy kick on beats 0 and 2
            if (timeInBeat < 0.14) {
                val kickFreq = 55.0 + 90.0 * exp(-timeInBeat * 35.0)
                sample += sin(2.0 * PI * kickFreq * timeInBeat) * exp(-timeInBeat * 18.0) * 0.55
            }
        }

        // Musical tonal layer so Keep Pitch ON vs OFF is unmistakably audible
        if (isAnchor) {
            // Warm bass synth (A minor root progression)
            val rootHz = when ((beatIndex / 4) % 4) {
                0 -> 110.0 // A2
                1 -> 98.0  // G2
                2 -> 87.31 // F2
                else -> 82.41 // E2
            }
            val gate = 0.55 + 0.45 * exp(-timeInBeat * 5.0)
            sample += sin(2.0 * PI * rootHz * t) * 0.25 * gate
        } else {
            // Bright guitar/pluck harmonic chord (A minor / C major)
            val freqs = when ((beatIndex / 4) % 4) {
                0 -> doubleArrayOf(220.0, 261.63, 329.63)
                1 -> doubleArrayOf(196.0, 246.94, 293.66)
                2 -> doubleArrayOf(174.61, 220.0, 261.63)
                else -> doubleArrayOf(164.81, 207.65, 246.94)
            }
            val pluckEnv = exp(-timeInBeat * 4.5)
            var chord = 0.0
            for (f in freqs) {
                chord += sin(2.0 * PI * f * t)
            }
            sample += (chord / freqs.size) * 0.28 * pluckEnv
        }

        return sample.coerceIn(-0.98, 0.98).toFloat()
    }

    private fun fillSyntheticImageYuv420(
        image: android.media.Image,
        width: Int,
        height: Int,
        pulse: Float,
        isSnare: Boolean,
        isCyan: Boolean,
        frameProgress: Float
    ) {
        try {
            val yPlane = image.planes[0]
            val uPlane = image.planes[1]
            val vPlane = image.planes[2]

            val yBuf = yPlane.buffer
            val uBuf = uPlane.buffer
            val vBuf = vPlane.buffer

            val cx = width / 2f
            val cy = height / 2f
            val barX = (frameProgress * width).toInt()
            val ringRadius = 38f + pulse * 32f

            val yRowStride = yPlane.rowStride
            val yPixStride = yPlane.pixelStride
            for (y in 0 until height) {
                for (x in 0 until width) {
                    val dx = x - cx
                    val dy = y - cy
                    val dist = sqrt(dx * dx + dy * dy)
                    val onRing = dist in (ringRadius - 9f)..(ringRadius + 9f)
                    val onSweep = kotlin.math.abs(x - barX) < 3
                    val onCenterDot = dist < (14f + pulse * 10f)
                    val luma = when {
                        onCenterDot && isSnare -> 235
                        onRing -> (140 + (pulse * 95).toInt()).coerceIn(0, 245)
                        onSweep -> 200
                        else -> 24 + ((y * 18) / height)
                    }
                    val idx = y * yRowStride + x * yPixStride
                    if (idx < yBuf.capacity()) {
                        yBuf.put(idx, luma.toByte())
                    }
                }
            }

            val uVal: Byte = if (isCyan) 185.toByte() else 85.toByte()
            val vVal: Byte = if (isCyan) 45.toByte() else 210.toByte()
            val halfW = width / 2
            val halfH = height / 2
            for (y in 0 until halfH) {
                for (x in 0 until halfW) {
                    val uIdx = y * uPlane.rowStride + x * uPlane.pixelStride
                    val vIdx = y * vPlane.rowStride + x * vPlane.pixelStride
                    if (uIdx < uBuf.capacity()) uBuf.put(uIdx, uVal)
                    if (vIdx < vBuf.capacity()) vBuf.put(vIdx, vVal)
                }
            }
        } finally {
            image.close()
        }
    }

    private fun fillSyntheticFrameYuv420(
        buffer: ByteArray,
        width: Int,
        height: Int,
        pulse: Float,
        isSnare: Boolean,
        isCyan: Boolean,
        frameProgress: Float
    ) {
        val ySize = width * height
        val uvSize = ySize / 4
        val cx = width / 2f
        val cy = height / 2f
        val barX = (frameProgress * width).toInt()

        // Base colors in YUV
        val bgY = 24
        val ringRadius = 38f + pulse * 32f

        for (y in 0 until height) {
            for (x in 0 until width) {
                val dx = x - cx
                val dy = y - cy
                val dist = sqrt(dx * dx + dy * dy)
                val onRing = dist in (ringRadius - 9f)..(ringRadius + 9f)
                val onSweep = kotlin.math.abs(x - barX) < 3
                val onCenterDot = dist < (14f + pulse * 10f)

                val luma = when {
                    onCenterDot && isSnare -> 235
                    onRing -> (140 + (pulse * 95).toInt()).coerceIn(0, 245)
                    onSweep -> 200
                    else -> bgY + ((y * 18) / height)
                }
                buffer[y * width + x] = luma.toByte()
            }
        }

        // Subsampled U and V planes (I420 layout)
        val uVal: Byte = if (isCyan) 185.toByte() else 85.toByte()
        val vVal: Byte = if (isCyan) 45.toByte() else 210.toByte()
        for (i in 0 until uvSize) {
            buffer[ySize + i] = uVal
            buffer[ySize + uvSize + i] = vVal
        }
    }
}
