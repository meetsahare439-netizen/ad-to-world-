package com.example.util

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Base64
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.data.model.MediaChunk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume

data class ProcessedVideo(
    val file: File,
    val durationMs: Long,
    val posterBase64: String?,
    val chunks: List<String>,
)

object MediaProcessingUtil {
    const val MAX_CLIP_DURATION_MS = 10_000L
    const val MIN_CLIP_DURATION_MS = 1_000L
    const val MAX_VIDEO_CHUNKS = 6
    const val CHUNK_BASE64_SIZE = 380_000

    suspend fun getVideoDurationMs(context: Context, uri: Uri): Long = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val raw = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            raw?.toLongOrNull()?.coerceAtLeast(MIN_CLIP_DURATION_MS) ?: 5_000L
        } catch (_: Exception) {
            5_000L
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun extractVideoPosterBase64(
        context: Context,
        uri: Uri,
        positionMs: Long = 0L,
    ): String? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val frame = retriever.getFrameAtTime(
                positionMs.coerceAtLeast(0L) * 1000L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
            ) ?: retriever.frameAtTime
            frame?.let {
                val encoded = ImageCompressor.encodeBitmapToBase64(it)
                it.recycle()
                encoded
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    @OptIn(UnstableApi::class)
    suspend fun exportTrimmedVideoWithMedia3(
        context: Context,
        inputUri: Uri,
        startMs: Long,
        endMs: Long,
        muteAudio: Boolean,
        onProgress: (Float) -> Unit,
    ): Result<ProcessedVideo> {
        val clampedStart = startMs.coerceAtLeast(0L)
        val clampedEnd = endMs.coerceAtLeast(clampedStart + MIN_CLIP_DURATION_MS)
        val durationMs = (clampedEnd - clampedStart).coerceAtMost(MAX_CLIP_DURATION_MS)
        val effectiveEnd = clampedStart + durationMs

        val firstPass = transcodeWithHeight(
            context = context,
            inputUri = inputUri,
            startMs = clampedStart,
            endMs = effectiveEnd,
            muteAudio = muteAudio,
            targetHeight = 360,
            onProgress = onProgress,
        )

        val firstFile = firstPass.getOrElse { return Result.failure(it) }
        val firstChunks = splitFileToBase64Chunks(firstFile)
        if (firstChunks.isSuccess) {
            val poster = extractVideoPosterBase64(context, Uri.fromFile(firstFile), 0L)
                ?: extractVideoPosterBase64(context, inputUri, clampedStart)
            return Result.success(
                ProcessedVideo(
                    file = firstFile,
                    durationMs = durationMs,
                    posterBase64 = poster,
                    chunks = firstChunks.getOrThrow(),
                )
            )
        }

        // Retry with 240p if 360p exceeded Firestore's 6-chunk budget
        firstFile.delete()
        val secondPass = transcodeWithHeight(
            context = context,
            inputUri = inputUri,
            startMs = clampedStart,
            endMs = effectiveEnd,
            muteAudio = muteAudio,
            targetHeight = 240,
            onProgress = onProgress,
        )
        val secondFile = secondPass.getOrElse { return Result.failure(it) }
        val secondChunks = splitFileToBase64Chunks(secondFile).getOrElse { err ->
            secondFile.delete()
            return Result.failure(err)
        }
        val poster = extractVideoPosterBase64(context, Uri.fromFile(secondFile), 0L)
            ?: extractVideoPosterBase64(context, inputUri, clampedStart)

        return Result.success(
            ProcessedVideo(
                file = secondFile,
                durationMs = durationMs,
                posterBase64 = poster,
                chunks = secondChunks,
            )
        )
    }

    @OptIn(UnstableApi::class)
    private suspend fun transcodeWithHeight(
        context: Context,
        inputUri: Uri,
        startMs: Long,
        endMs: Long,
        muteAudio: Boolean,
        targetHeight: Int,
        onProgress: (Float) -> Unit,
    ): Result<File> = withContext(Dispatchers.Main) {
        val outputFile = File(context.cacheDir, "ad_clip_${UUID.randomUUID()}.mp4")
        val clipping = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(startMs)
            .setEndPositionMs(endMs)
            .build()

        val mediaItem = MediaItem.Builder()
            .setUri(inputUri)
            .setClippingConfiguration(clipping)
            .build()

        val effects = Effects(
            emptyList(),
            listOf(Presentation.createForHeight(targetHeight)),
        )

        val editedMediaItem = EditedMediaItem.Builder(mediaItem)
            .setRemoveAudio(muteAudio)
            .setEffects(effects)
            .build()

        suspendCancellableCoroutine { continuation ->
            val progressHolder = ProgressHolder()
            var transformer: Transformer? = null

            val pollerJob = launch {
                while (isActive) {
                    delay(150L)
                    val activeTransformer = transformer
                    if (activeTransformer != null) {
                        val state = activeTransformer.getProgress(progressHolder)
                        if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                            onProgress((progressHolder.progress / 100f).coerceIn(0f, 1f))
                        }
                    }
                }
            }

            val builtTransformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .addListener(
                    object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            pollerJob.cancel()
                            onProgress(1f)
                            if (continuation.isActive) {
                                continuation.resume(Result.success(outputFile))
                            }
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException,
                        ) {
                            pollerJob.cancel()
                            outputFile.delete()
                            if (continuation.isActive) {
                                continuation.resume(
                                    Result.failure(
                                        IllegalStateException(
                                            exportException.localizedMessage ?: "Video export failed.",
                                            exportException,
                                        )
                                    )
                                )
                            }
                        }
                    }
                )
                .build()
            transformer = builtTransformer

            continuation.invokeOnCancellation {
                pollerJob.cancel()
                runCatching { builtTransformer.cancel() }
                outputFile.delete()
            }

            try {
                builtTransformer.start(editedMediaItem, outputFile.absolutePath)
            } catch (e: Exception) {
                pollerJob.cancel()
                outputFile.delete()
                if (continuation.isActive) {
                    continuation.resume(Result.failure(e))
                }
            }
        }
    }

    suspend fun splitFileToBase64Chunks(
        file: File,
        chunkSize: Int = CHUNK_BASE64_SIZE,
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        try {
            val bytes = file.readBytes()
            if (bytes.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Recorded or exported video file is empty."))
            }
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            val chunks = encoded.chunked(chunkSize)
            if (chunks.size > MAX_VIDEO_CHUNKS) {
                return@withContext Result.failure(
                    IllegalStateException("Video is too large (${chunks.size} chunks). Please trim to a shorter clip (<= 10s).")
                )
            }
            Result.success(chunks)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun assembleChunksToCacheFile(
        context: Context,
        listingId: String,
        chunks: List<MediaChunk>,
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val sorted = chunks.sortedBy { it.chunkIndex }
            if (sorted.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("No video chunks found."))
            }
            val fullBase64 = buildString {
                sorted.forEach { append(it.dataBase64) }
            }
            val bytes = Base64.decode(fullBase64, Base64.DEFAULT)
            val outFile = File(context.cacheDir, "playback_${listingId}.mp4")
            outFile.writeBytes(bytes)
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
