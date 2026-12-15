package com.example.ui.media

import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Rotate90DegreesCw
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.util.CropAspectRatio
import com.example.util.ImageCompressor
import com.example.util.MediaProcessingUtil
import com.example.util.ProcessedVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

@Composable
fun PhotoEditorDialog(
    imageUri: Uri,
    onCancel: () -> Unit,
    onApplyBase64: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourceBitmap by remember(imageUri) { mutableStateOf<Bitmap?>(null) }
    var loadError by remember(imageUri) { mutableStateOf<String?>(null) }
    var rotationDegrees by remember(imageUri) { mutableIntStateOf(0) }
    var aspectRatio by remember(imageUri) { mutableStateOf(CropAspectRatio.ORIGINAL) }
    var isExporting by remember { mutableStateOf(false) }

    LaunchedEffect(imageUri) {
        loadError = null
        ImageCompressor.loadPreviewBitmap(context, imageUri)
            .onSuccess { sourceBitmap = it }
            .onFailure { loadError = it.localizedMessage ?: "Failed to load selected photo." }
    }

    val previewBitmap = remember(sourceBitmap, rotationDegrees, aspectRatio) {
        sourceBitmap?.let { src ->
            ImageCompressor.transformBitmap(
                source = src,
                rotationDegrees = rotationDegrees,
                aspectRatio = aspectRatio,
                maxDimension = 900,
            )
        }
    }

    Dialog(
        onDismissRequest = { if (!isExporting) onCancel() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !isExporting,
            dismissOnClickOutside = false,
        ),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    IconButton(
                        onClick = onCancel,
                        enabled = !isExporting,
                        modifier = Modifier.testTag("photo_editor_cancel_button"),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cancel photo edit")
                    }
                    Text(
                        text = "Crop & Rotate Photo",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Button(
                        onClick = {
                            isExporting = true
                            loadError = null
                            scope.launch {
                                ImageCompressor.applyCropAndRotateToBase64(
                                    context = context,
                                    uri = imageUri,
                                    rotationDegrees = rotationDegrees,
                                    aspectRatio = aspectRatio,
                                ).onSuccess { encoded ->
                                    isExporting = false
                                    onApplyBase64(encoded)
                                }.onFailure { err ->
                                    isExporting = false
                                    loadError = err.localizedMessage ?: "Could not export edited photo."
                                }
                            }
                        },
                        enabled = sourceBitmap != null && !isExporting,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("photo_editor_apply_button"),
                    ) {
                        if (isExporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Attach")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                        .padding(16.dp),
                ) {
                    when {
                        loadError != null -> {
                            Text(
                                text = loadError.orEmpty(),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        previewBitmap == null -> {
                            CircularProgressIndicator()
                        }
                        else -> {
                            Image(
                                bitmap = previewBitmap.asImageBitmap(),
                                contentDescription = "Edited photo preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(16.dp))
                                    .border(
                                        width = 2.dp,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                        shape = RoundedCornerShape(16.dp),
                                    ),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(16.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Crop,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Aspect Ratio", style = MaterialTheme.typography.labelLarge)
                            }
                            OutlinedButton(
                                onClick = { rotationDegrees = (rotationDegrees + 90) % 360 },
                                enabled = !isExporting && sourceBitmap != null,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.testTag("photo_editor_rotate_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Rotate90DegreesCw,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Rotate 90°")
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            CropAspectRatio.entries.forEach { ratio ->
                                val selected = ratio == aspectRatio
                                Surface(
                                    onClick = { aspectRatio = ratio },
                                    enabled = !isExporting,
                                    shape = RoundedCornerShape(50),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("photo_editor_ratio_${ratio.name.lowercase()}"),
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(vertical = 10.dp),
                                    ) {
                                        Text(
                                            text = ratio.label,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            ),
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@OptIn(UnstableApi::class)
@Composable
fun VideoEditorDialog(
    videoUri: Uri,
    onCancel: () -> Unit,
    onApplyVideo: (ProcessedVideo) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var totalDurationMs by remember(videoUri) { mutableLongStateOf(5_000L) }
    var isDurationLoaded by remember(videoUri) { mutableStateOf(false) }
    var startMs by remember(videoUri) { mutableLongStateOf(0L) }
    var endMs by remember(videoUri) { mutableLongStateOf(5_000L) }
    var muteAudio by remember(videoUri) { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }
    var isExporting by remember { mutableStateOf(false) }
    var exportProgress by remember { mutableFloatStateOf(0f) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val exoPlayer = remember(videoUri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(videoUri))
            repeatMode = Player.REPEAT_MODE_ONE
            playWhenReady = true
            prepare()
        }
    }

    LaunchedEffect(videoUri) {
        val duration = withContext(Dispatchers.IO) {
            MediaProcessingUtil.getVideoDurationMs(context, videoUri)
        }
        totalDurationMs = duration.coerceAtLeast(MediaProcessingUtil.MIN_CLIP_DURATION_MS)
        startMs = 0L
        endMs = duration.coerceAtMost(MediaProcessingUtil.MAX_CLIP_DURATION_MS)
            .coerceAtLeast(MediaProcessingUtil.MIN_CLIP_DURATION_MS.coerceAtMost(totalDurationMs))
        isDurationLoaded = true
    }

    LaunchedEffect(muteAudio, exoPlayer) {
        exoPlayer.volume = if (muteAudio) 0f else 1f
    }

    LaunchedEffect(isPlaying, isExporting, exoPlayer) {
        if (isExporting) {
            exoPlayer.pause()
        } else if (isPlaying) {
            exoPlayer.play()
        } else {
            exoPlayer.pause()
        }
    }

    LaunchedEffect(exoPlayer, startMs, endMs, isPlaying, isExporting) {
        while (true) {
            if (!isExporting && isPlaying) {
                val pos = exoPlayer.currentPosition
                if (pos < startMs || pos >= endMs) {
                    exoPlayer.seekTo(startMs)
                }
            }
            delay(120L)
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer.release()
        }
    }

    Dialog(
        onDismissRequest = { if (!isExporting) onCancel() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !isExporting,
            dismissOnClickOutside = false,
        ),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    IconButton(
                        onClick = onCancel,
                        enabled = !isExporting,
                        modifier = Modifier.testTag("video_editor_cancel_button"),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cancel video edit")
                    }
                    Text(
                        text = "Trim & Mute Clip",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Button(
                        onClick = {
                            isExporting = true
                            exportProgress = 0f
                            errorMessage = null
                            exoPlayer.pause()
                            scope.launch {
                                MediaProcessingUtil.exportTrimmedVideoWithMedia3(
                                    context = context,
                                    inputUri = videoUri,
                                    startMs = startMs,
                                    endMs = endMs,
                                    muteAudio = muteAudio,
                                    onProgress = { progress -> exportProgress = progress },
                                ).onSuccess { processed ->
                                    isExporting = false
                                    onApplyVideo(processed)
                                }.onFailure { err ->
                                    isExporting = false
                                    errorMessage = err.localizedMessage ?: "Failed to trim and compress video."
                                }
                            }
                        },
                        enabled = isDurationLoaded && !isExporting,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("video_editor_export_button"),
                    ) {
                        if (isExporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Attach")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color.Black),
                ) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                )
                                player = exoPlayer
                                useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            }
                        },
                        update = { view ->
                            if (view.player !== exoPlayer) {
                                view.player = exoPlayer
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )

                    IconButton(
                        onClick = { isPlaying = !isPlaying },
                        enabled = !isExporting,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(12.dp)
                            .testTag("video_editor_play_toggle"),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.6f),
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pause preview" else "Play preview",
                                tint = Color.White,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.Black.copy(alpha = 0.65f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(12.dp),
                    ) {
                        val selectedSec = ((endMs - startMs) / 1000.0)
                        Text(
                            text = String.format(Locale.US, "%.1fs clip (max 10s)", selectedSec),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(16.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Trim Range", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "%.1fs – %.1fs",
                                    startMs / 1000.0,
                                    endMs / 1000.0,
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        val maxRange = totalDurationMs.toFloat()
                            .coerceAtLeast(MediaProcessingUtil.MIN_CLIP_DURATION_MS.toFloat())

                        RangeSlider(
                            value = startMs.toFloat()..endMs.toFloat(),
                            onValueChange = { range ->
                                val minSpan = MediaProcessingUtil.MIN_CLIP_DURATION_MS
                                    .coerceAtMost(totalDurationMs)
                                val maxSpan = MediaProcessingUtil.MAX_CLIP_DURATION_MS
                                    .coerceAtMost(totalDurationMs)

                                var newStart = range.start.roundToLong().coerceIn(0L, totalDurationMs)
                                var newEnd = range.endInclusive.roundToLong().coerceIn(0L, totalDurationMs)

                                if (newEnd - newStart < minSpan) {
                                    if (abs(newStart - startMs) > abs(newEnd - endMs)) {
                                        newStart = (newEnd - minSpan).coerceAtLeast(0L)
                                        newEnd = (newStart + minSpan).coerceAtMost(totalDurationMs)
                                    } else {
                                        newEnd = (newStart + minSpan).coerceAtMost(totalDurationMs)
                                        newStart = (newEnd - minSpan).coerceAtLeast(0L)
                                    }
                                } else if (newEnd - newStart > maxSpan) {
                                    if (abs(newStart - startMs) > abs(newEnd - endMs)) {
                                        newEnd = (newStart + maxSpan).coerceAtMost(totalDurationMs)
                                    } else {
                                        newStart = (newEnd - maxSpan).coerceAtLeast(0L)
                                    }
                                }

                                startMs = newStart
                                endMs = newEnd
                                exoPlayer.seekTo(newStart)
                            },
                            valueRange = 0f..maxRange,
                            enabled = isDurationLoaded && !isExporting && totalDurationMs > MediaProcessingUtil.MIN_CLIP_DURATION_MS,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("video_editor_trim_slider"),
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (muteAudio) {
                                        Icons.AutoMirrored.Rounded.VolumeOff
                                    } else {
                                        Icons.AutoMirrored.Rounded.VolumeUp
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text("Mute Original Audio", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "Smaller upload & quieter feed playback",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Switch(
                                checked = muteAudio,
                                onCheckedChange = { muteAudio = it },
                                enabled = !isExporting,
                                modifier = Modifier.testTag("video_editor_mute_switch"),
                            )
                        }

                        if (isExporting) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                LinearProgressIndicator(
                                    progress = { exportProgress.coerceIn(0.05f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50)),
                                )
                                Text(
                                    text = "Compressing clip (${(exportProgress * 100).toInt()}%)…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        if (errorMessage != null) {
                            Text(
                                text = errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
}
