package com.example.media

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.FileProvider
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.OverlaySettings
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.model.SpeedCurve
import com.example.model.TrackMediaState
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val TAG = "MashupExporter"

data class ExportCompletedResult(
    val outputFile: File,
    val shareUri: Uri,
    val savedToGallery: Boolean,
    val durationMs: Long
)

object MashupExporter {

    @OptIn(UnstableApi::class)
    suspend fun exportSplitScreenMashup(
        context: Context,
        trackA: TrackMediaState,
        trackB: TrackMediaState,
        nudgeOffsetMs: Long,
        speedCurve: SpeedCurve,
        keepPitch: Boolean,
        onProgress: (Int, String) -> Unit
    ): ExportCompletedResult {
        val uriA = trackA.uri ?: throw IllegalArgumentException("Load Track A before exporting.")
        val uriB = trackB.uri ?: throw IllegalArgumentException("Load Track B before exporting.")

        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val outputFile = File(exportDir, "TempoSync_$stamp.mp4")
        if (outputFile.exists()) outputFile.delete()

        onProgress(2, "Preparing 16:9 split-screen composition...")

        val clipStartA = if (nudgeOffsetMs > 0L) nudgeOffsetMs else 0L
        val clipStartB = if (nudgeOffsetMs < 0L) -nudgeOffsetMs else 0L

        val mediaItemA = MediaItem.Builder()
            .setUri(uriA)
            .apply {
                if (clipStartA > 0L && trackA.durationMs > clipStartA + 200L) {
                    setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(clipStartA)
                            .build()
                    )
                }
            }
            .build()

        val mediaItemB = MediaItem.Builder()
            .setUri(uriB)
            .apply {
                if (clipStartB > 0L && trackB.durationMs > clipStartB + 200L) {
                    setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(clipStartB)
                            .build()
                    )
                }
            }
            .build()

        val videoEffectsA = buildPaneVideoEffects(trackA.rotationDegrees)
        val audioProcessorsA = buildVolumeProcessors(trackA.volume, trackA.isMuted)

        val videoEffectsB = mutableListOf<Effect>().apply {
            addAll(buildPaneVideoEffects(trackB.rotationDegrees))
        }
        val audioProcessorsB = mutableListOf<AudioProcessor>().apply {
            addAll(buildVolumeProcessors(trackB.volume, trackB.isMuted))
        }

        val durBUs = (trackB.durationMs - clipStartB).coerceAtLeast(1000L) * 1000L
        if (!speedCurve.isUnity()) {
            if (keepPitch) {
                val speedProvider = object : SpeedProvider {
                    override fun getSpeed(timeUs: Long): Float {
                        val t = (timeUs.toFloat() / durBUs.toFloat()).coerceIn(0f, 1f)
                        return speedCurve.speedAtProgress(t)
                    }

                    override fun getNextSpeedChangeTimeUs(timeUs: Long): Long {
                        val stepUs = (durBUs / 24L).coerceAtLeast(50_000L)
                        val next = timeUs + stepUs
                        return if (next >= durBUs) androidx.media3.common.C.TIME_UNSET else next
                    }
                }
                val speedPair = Effects.createExperimentalSpeedChangingEffect(speedProvider)
                audioProcessorsB.add(speedPair.first)
                videoEffectsB.add(speedPair.second)
            } else {
                // Non-pitch-locked varispeed uses average curve speed on audio + video
                val avgSpeed = ((speedCurve.start + speedCurve.middle + speedCurve.end) / 3f)
                    .coerceIn(SpeedCurve.MIN_SPEED, SpeedCurve.MAX_SPEED)
                val sonic = SonicAudioProcessor().apply {
                    setSpeed(avgSpeed)
                    setPitch(avgSpeed)
                }
                audioProcessorsB.add(sonic)
            }
        }

        val editedA = EditedMediaItem.Builder(mediaItemA)
            .setEffects(Effects(audioProcessorsA, videoEffectsA))
            .build()

        val editedB = EditedMediaItem.Builder(mediaItemB)
            .setEffects(Effects(audioProcessorsB, videoEffectsB))
            .build()

        val sequenceA = EditedMediaItemSequence.Builder(editedA).build()
        val sequenceB = EditedMediaItemSequence.Builder(editedB).build()

        val compositorSettings = object : VideoCompositorSettings {
            override fun getOutputSize(inputSizes: List<Size>): Size = Size(1280, 720)

            override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): OverlaySettings {
                val xAnchor = if (inputId == 0) -0.5f else 0.5f
                return StaticOverlaySettings.Builder()
                    .setOverlayFrameAnchor(0f, 0f)
                    .setBackgroundFrameAnchor(xAnchor, 0f)
                    .build()
            }
        }

        val composition = Composition.Builder(sequenceA, sequenceB)
            .setVideoCompositorSettings(compositorSettings)
            .build()

        val result = runTransformer(context, composition, outputFile, onProgress)

        onProgress(98, "Saving to device Movies/TempoSync...")
        val savedToGallery = copyToPublicGallery(context, outputFile)
        val shareUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outputFile
        )

        onProgress(100, "Export ready")
        return ExportCompletedResult(
            outputFile = outputFile,
            shareUri = shareUri,
            savedToGallery = savedToGallery,
            durationMs = result.durationMs
        )
    }

    @OptIn(UnstableApi::class)
    private fun buildPaneVideoEffects(rotationDegrees: Int): List<Effect> {
        val effects = mutableListOf<Effect>()
        if (rotationDegrees != 0) {
            // Compose rotationZ is clockwise; ScaleAndRotateTransformation is counter-clockwise
            effects.add(
                ScaleAndRotateTransformation.Builder()
                    .setRotationDegrees((-rotationDegrees).toFloat())
                    .build()
            )
        }
        effects.add(
            Presentation.createForWidthAndHeight(
                640,
                720,
                Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
            )
        )
        return effects
    }

    @OptIn(UnstableApi::class)
    private fun buildVolumeProcessors(volume: Float, muted: Boolean): List<AudioProcessor> {
        val gain = if (muted) 0f else volume.coerceIn(0f, 1f)
        if (gain >= 0.99f) return emptyList()
        val processor = ChannelMixingAudioProcessor()
        for (ch in 1..2) {
            val matrixValues = FloatArray(ch * ch)
            for (i in 0 until ch) {
                matrixValues[i * ch + i] = gain
            }
            processor.putChannelMixingMatrix(ChannelMixingMatrix(ch, ch, matrixValues))
        }
        return listOf(processor)
    }

    @OptIn(UnstableApi::class)
    private suspend fun runTransformer(
        context: Context,
        composition: Composition,
        outputFile: File,
        onProgress: (Int, String) -> Unit
    ): ExportResult = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont: CancellableContinuation<ExportResult> ->
            val mainHandler = Handler(Looper.getMainLooper())
            val progressHolder = ProgressHolder()
            var transformer: Transformer? = null
            var finished = false

            val pollRunnable = object : Runnable {
                override fun run() {
                    if (finished) return
                    val t = transformer ?: return
                    val state = t.getProgress(progressHolder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        val pct = progressHolder.progress.coerceIn(1, 95)
                        onProgress(pct, "Rendering 16:9 split-screen & audio mix...")
                    }
                    mainHandler.postDelayed(this, 180L)
                }
            }

            val listener = object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    if (finished) return
                    finished = true
                    mainHandler.removeCallbacks(pollRunnable)
                    cont.resume(exportResult)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    if (finished) return
                    finished = true
                    mainHandler.removeCallbacks(pollRunnable)
                    Log.e(TAG, "Transformer export failed", exportException)
                    cont.resumeWithException(exportException)
                }
            }

            transformer = Transformer.Builder(context)
                .addListener(listener)
                .build()

            cont.invokeOnCancellation {
                finished = true
                mainHandler.removeCallbacks(pollRunnable)
                transformer.cancel()
            }

            transformer.start(composition, outputFile.absolutePath)
            mainHandler.postDelayed(pollRunnable, 150L)
        }
    }

    private suspend fun copyToPublicGallery(context: Context, sourceFile: File): Boolean =
        withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext false
            return@withContext runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, sourceFile.name)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(
                        MediaStore.Video.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_MOVIES}/TempoSync"
                    )
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext false

                resolver.openOutputStream(uri)?.use { out ->
                    sourceFile.inputStream().use { input ->
                        input.copyTo(out)
                    }
                }
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                true
            }.onFailure {
                Log.w(TAG, "MediaStore gallery save skipped", it)
            }.getOrDefault(false)
        }
}
