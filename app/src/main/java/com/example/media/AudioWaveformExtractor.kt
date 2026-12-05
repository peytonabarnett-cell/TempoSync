package com.example.media

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private const val TAG = "AudioWaveformExtractor"

data class ExtractedTrackData(
    val displayName: String,
    val durationMs: Long,
    val videoWidth: Int,
    val videoHeight: Int,
    val waveformPeaks: FloatArray,
    val hasAudio: Boolean
)

object AudioWaveformExtractor {

    /**
     * Extracts metadata and high-resolution peak amplitude bins (for snare transient visibility)
     * strictly locally on-device using MediaExtractor + MediaCodec.
     */
    suspend fun extract(
        context: Context,
        uri: Uri,
        targetBinsCount: Int = 900
    ): ExtractedTrackData = withContext(Dispatchers.IO) {
        val displayName = resolveDisplayName(context, uri)
        val meta = readVideoMetadata(context, uri)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null

        try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    break
                }
            }

            if (audioTrackIndex < 0 || audioFormat == null) {
                return@withContext ExtractedTrackData(
                    displayName = displayName,
                    durationMs = meta.durationMs,
                    videoWidth = meta.width,
                    videoHeight = meta.height,
                    waveformPeaks = FloatArray(targetBinsCount) { 0f },
                    hasAudio = false
                )
            }

            extractor.selectTrack(audioTrackIndex)
            val mime = audioFormat.getString(MediaFormat.KEY_MIME)!!
            val durationUs = when {
                audioFormat.containsKey(MediaFormat.KEY_DURATION) ->
                    audioFormat.getLong(MediaFormat.KEY_DURATION)
                meta.durationMs > 0L -> meta.durationMs * 1000L
                else -> 10_000_000L
            }
            val effectiveDurationMs = max(meta.durationMs, durationUs / 1000L).coerceAtLeast(100L)

            val bins = FloatArray(targetBinsCount)
            var sampleRate = audioFormat.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, 44100)
            var channelCount = audioFormat.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, 1)
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(audioFormat, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val totalSamplesEstimate = (effectiveDurationMs / 1000.0 * sampleRate).coerceAtLeast(1.0)
            var decodedFramesCount = 0L

            while (!outputDone && isActive) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000L)
                    if (inIndex >= 0) {
                        val inputBuffer = codec.getInputBuffer(inIndex)
                        if (inputBuffer != null) {
                            val sampleSize = extractor.readSampleData(inputBuffer, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(
                                    inIndex,
                                    0,
                                    0,
                                    0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                val pts = extractor.sampleTime.coerceAtLeast(0L)
                                codec.queueInputBuffer(inIndex, 0, sampleSize, pts, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        sampleRate = outFmt.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, sampleRate)
                        channelCount = outFmt.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, channelCount)
                        pcmEncoding = outFmt.getIntegerOrDefault(
                            MediaFormat.KEY_PCM_ENCODING,
                            AudioFormat.ENCODING_PCM_16BIT
                        )
                    }
                    outIndex >= 0 -> {
                        val outBuffer = codec.getOutputBuffer(outIndex)
                        if (outBuffer != null && bufferInfo.size > 0) {
                            outBuffer.position(bufferInfo.offset)
                            outBuffer.limit(bufferInfo.offset + bufferInfo.size)

                            val ptsUs = if (bufferInfo.presentationTimeUs > 0L) {
                                bufferInfo.presentationTimeUs
                            } else {
                                (decodedFramesCount * 1_000_000L) / max(1, sampleRate)
                            }

                            val startFraction = (ptsUs.toDouble() / (effectiveDurationMs * 1000.0))
                                .coerceIn(0.0, 0.9999)

                            if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                                val floats = outBuffer.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                                val frameCount = floats.remaining() / max(1, channelCount)
                                val framesPerBin = max(1.0, totalSamplesEstimate / targetBinsCount)
                                for (f in 0 until frameCount) {
                                    var framePeak = 0f
                                    for (c in 0 until channelCount) {
                                        val v = abs(floats.get()).coerceIn(0f, 1f)
                                        if (v > framePeak) framePeak = v
                                    }
                                    val bin = ((startFraction * targetBinsCount) + (f / framesPerBin))
                                        .toInt()
                                        .coerceIn(0, targetBinsCount - 1)
                                    if (framePeak > bins[bin]) {
                                        bins[bin] = framePeak
                                    }
                                }
                                decodedFramesCount += frameCount
                            } else {
                                val shorts = outBuffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                val frameCount = shorts.remaining() / max(1, channelCount)
                                val framesPerBin = max(1.0, totalSamplesEstimate / targetBinsCount)
                                for (f in 0 until frameCount) {
                                    var framePeak = 0f
                                    for (c in 0 until channelCount) {
                                        val v = abs(shorts.get().toInt() / 32768f).coerceIn(0f, 1f)
                                        if (v > framePeak) framePeak = v
                                    }
                                    val bin = ((startFraction * targetBinsCount) + (f / framesPerBin))
                                        .toInt()
                                        .coerceIn(0, targetBinsCount - 1)
                                    if (framePeak > bins[bin]) {
                                        bins[bin] = framePeak
                                    }
                                }
                                decodedFramesCount += frameCount
                            }
                        }

                        codec.releaseOutputBuffer(outIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            // Normalize subtly if quiet so snare drum spikes remain clear without clipping
            val maxPeak = bins.maxOrNull() ?: 0f
            if (maxPeak > 0.01f && maxPeak < 0.85f) {
                val gain = min(3.5f, 0.92f / maxPeak)
                for (i in bins.indices) {
                    bins[i] = (bins[i] * gain).coerceIn(0f, 1f)
                }
            }

            ExtractedTrackData(
                displayName = displayName,
                durationMs = effectiveDurationMs,
                videoWidth = meta.width,
                videoHeight = meta.height,
                waveformPeaks = bins,
                hasAudio = true
            )
        } catch (e: Exception) {
            Log.e(TAG, "Waveform extraction failed for $uri", e)
            ExtractedTrackData(
                displayName = displayName,
                durationMs = meta.durationMs,
                videoWidth = meta.width,
                videoHeight = meta.height,
                waveformPeaks = FloatArray(targetBinsCount) { 0f },
                hasAudio = false
            )
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private data class VideoMeta(val durationMs: Long, val width: Int, val height: Int)

    private fun readVideoMetadata(context: Context, uri: Uri): VideoMeta {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_DURATION
            )?.toLongOrNull() ?: 0L
            val width = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH
            )?.toIntOrNull() ?: 1280
            val height = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT
            )?.toIntOrNull() ?: 720
            VideoMeta(durationMs, width, height)
        } catch (e: Exception) {
            Log.w(TAG, "Metadata read fallback for $uri", e)
            VideoMeta(0L, 1280, 720)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        if (uri.scheme == "file") {
            return uri.lastPathSegment ?: "Local Video.mp4"
        }
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull() ?: uri.lastPathSegment ?: "Selected Video"
    }

    private fun MediaFormat.getIntegerOrDefault(key: String, defaultValue: Int): Int =
        if (containsKey(key)) getInteger(key) else defaultValue
}
