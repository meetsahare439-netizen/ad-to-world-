package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

enum class CropAspectRatio(val label: String, val ratio: Float?) {
    ORIGINAL("Original", null),
    SQUARE("1:1", 1f),
    FOUR_THREE("4:3", 4f / 3f),
    SIXTEEN_NINE("16:9", 16f / 9f),
}

object ImageCompressor {
    private const val MAX_DIMENSION = 720
    private const val PREVIEW_DIMENSION = 1080
    private const val MAX_BASE64_CHARS = 220_000

    suspend fun compressUriToBase64(context: Context, uri: Uri): Result<String> =
        applyCropAndRotateToBase64(
            context = context,
            uri = uri,
            rotationDegrees = 0,
            aspectRatio = CropAspectRatio.ORIGINAL,
        )

    suspend fun loadPreviewBitmap(context: Context, uri: Uri): Result<Bitmap> = withContext(Dispatchers.IO) {
        try {
            val decoded = decodeOrientedBitmap(context, uri, PREVIEW_DIMENSION)
                ?: return@withContext Result.failure(IllegalArgumentException("Unable to read selected image."))
            Result.success(decoded)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun applyCropAndRotateToBase64(
        context: Context,
        uri: Uri,
        rotationDegrees: Int,
        aspectRatio: CropAspectRatio,
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val baseBitmap = decodeOrientedBitmap(context, uri, MAX_DIMENSION * 2)
                ?: return@withContext Result.failure(IllegalArgumentException("Unable to read selected image."))

            val transformed = transformBitmap(
                source = baseBitmap,
                rotationDegrees = rotationDegrees,
                aspectRatio = aspectRatio,
                maxDimension = MAX_DIMENSION,
            )
            if (transformed !== baseBitmap) {
                baseBitmap.recycle()
            }

            val encoded = encodeBitmapToBase64(transformed)
            transformed.recycle()

            if (encoded.length > MAX_BASE64_CHARS) {
                Result.failure(IllegalStateException("Image is too large even after compression."))
            } else {
                Result.success(encoded)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun encodeBitmapToBase64(bitmap: Bitmap): String {
        val scaled = scaleBitmap(bitmap, MAX_DIMENSION)
        var quality = 78
        var encoded: String
        do {
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            encoded = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            quality -= 10
        } while (encoded.length > MAX_BASE64_CHARS && quality >= 35)
        if (scaled !== bitmap) {
            scaled.recycle()
        }
        return encoded
    }

    fun decodeBase64(base64: String): Bitmap? = try {
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    } catch (_: Exception) {
        null
    }

    fun transformBitmap(
        source: Bitmap,
        rotationDegrees: Int,
        aspectRatio: CropAspectRatio,
        maxDimension: Int = PREVIEW_DIMENSION,
    ): Bitmap {
        val normalizedRotation = ((rotationDegrees % 360) + 360) % 360
        val rotated = if (normalizedRotation != 0) {
            val matrix = Matrix().apply { postRotate(normalizedRotation.toFloat()) }
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        } else {
            source
        }

        val cropped = cropToAspectRatio(rotated, aspectRatio)
        if (cropped !== rotated && rotated !== source) {
            rotated.recycle()
        }

        val scaled = scaleBitmap(cropped, maxDimension)
        if (scaled !== cropped && cropped !== source) {
            cropped.recycle()
        }
        return scaled
    }

    private fun cropToAspectRatio(source: Bitmap, aspectRatio: CropAspectRatio): Bitmap {
        val targetRatio = aspectRatio.ratio ?: return source
        val srcW = source.width
        val srcH = source.height
        if (srcW <= 0 || srcH <= 0) return source
        val srcRatio = srcW.toFloat() / srcH.toFloat()

        val cropW: Int
        val cropH: Int
        if (srcRatio > targetRatio) {
            cropH = srcH
            cropW = (srcH * targetRatio).roundToInt().coerceIn(1, srcW)
        } else {
            cropW = srcW
            cropH = (srcW / targetRatio).roundToInt().coerceIn(1, srcH)
        }
        val left = ((srcW - cropW) / 2).coerceAtLeast(0)
        val top = ((srcH - cropH) / 2).coerceAtLeast(0)
        if (cropW == srcW && cropH == srcH) return source
        return Bitmap.createBitmap(source, left, top, cropW, cropH)
    }

    private fun decodeOrientedBitmap(context: Context, uri: Uri, targetMaxDim: Int): Bitmap? {
        val resolver = context.contentResolver
        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOptions)
        }

        val rawMax = max(boundsOptions.outWidth, boundsOptions.outHeight).coerceAtLeast(1)
        var sampleSize = 1
        while (rawMax / sampleSize > targetMaxDim * 2) {
            sampleSize *= 2
        }

        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: return null

        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return decoded
        }

        val oriented = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (oriented !== decoded) {
            decoded.recycle()
        }
        return oriented
    }

    private fun scaleBitmap(source: Bitmap, maxDim: Int): Bitmap {
        val width = source.width
        val height = source.height
        if (width <= maxDim && height <= maxDim) return source
        val ratio = maxDim.toFloat() / max(width, height).toFloat()
        val newW = (width * ratio).toInt().coerceAtLeast(1)
        val newH = (height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, newW, newH, true)
    }
}
