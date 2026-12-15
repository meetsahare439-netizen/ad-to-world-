package com.example.ui.media

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.util.MediaProcessingUtil
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale
import java.util.UUID

enum class CameraCaptureMode(val label: String) {
    PHOTO("Photo"),
    VIDEO("Video (10s)"),
}

@Composable
fun CameraStudioDialog(
    initialMode: CameraCaptureMode,
    onDismiss: () -> Unit,
    onPhotoCaptured: (Uri) -> Unit,
    onVideoRecorded: (Uri) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var captureMode by remember(initialMode) { mutableStateOf(initialMode) }
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var micEnabled by remember { mutableStateOf(true) }
    var isRecording by remember { mutableStateOf(false) }
    var isTakingPhoto by remember { mutableStateOf(false) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        hasCameraPermission = grants[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        hasAudioPermission = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(
                arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
            )
        }
    }

    LaunchedEffect(isRecording) {
        if (isRecording) {
            val start = System.currentTimeMillis()
            while (isRecording) {
                val now = System.currentTimeMillis() - start
                elapsedMs = now.coerceAtMost(MediaProcessingUtil.MAX_CLIP_DURATION_MS)
                if (now >= MediaProcessingUtil.MAX_CLIP_DURATION_MS) {
                    activeRecording?.stop()
                    break
                }
                delay(100L)
            }
        } else {
            elapsedMs = 0L
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { activeRecording?.stop() }
            runCatching { cameraProvider?.unbindAll() }
        }
    }

    fun takePhoto() {
        val capture = imageCapture ?: return
        if (isTakingPhoto) return
        errorMessage = null
        isTakingPhoto = true
        val outputFile = File(context.cacheDir, "cam_img_${UUID.randomUUID()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(outputFile).build()
        val mainExecutor = ContextCompat.getMainExecutor(context)

        capture.takePicture(
            outputOptions,
            mainExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    isTakingPhoto = false
                    onPhotoCaptured(Uri.fromFile(outputFile))
                }

                override fun onError(exception: ImageCaptureException) {
                    isTakingPhoto = false
                    outputFile.delete()
                    errorMessage = exception.localizedMessage ?: "Failed to capture photo. Try again."
                }
            },
        )
    }

    @SuppressLint("MissingPermission")
    fun startRecording() {
        val capture = videoCapture ?: return
        errorMessage = null
        val outputFile = File(context.cacheDir, "cam_${UUID.randomUUID()}.mp4")
        val outputOptions = FileOutputOptions.Builder(outputFile).build()
        val mainExecutor = ContextCompat.getMainExecutor(context)

        var pending = capture.output.prepareRecording(context, outputOptions)
        if (hasAudioPermission && micEnabled) {
            pending = pending.withAudioEnabled()
        }

        isRecording = true
        activeRecording = pending.start(mainExecutor) { event ->
            when (event) {
                is VideoRecordEvent.Finalize -> {
                    isRecording = false
                    activeRecording = null
                    if (event.hasError()) {
                        outputFile.delete()
                        errorMessage = "Recording failed (code ${event.error}). Try again."
                    } else {
                        onVideoRecorded(Uri.fromFile(outputFile))
                    }
                }
            }
        }
    }

    fun stopRecording() {
        activeRecording?.stop()
    }

    Dialog(
        onDismissRequest = {
            if (!isRecording && !isTakingPhoto) onDismiss()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !isRecording && !isTakingPhoto,
            dismissOnClickOutside = false,
        ),
    ) {
        Surface(
            color = Color.Black,
            modifier = Modifier.fillMaxSize(),
        ) {
            if (!hasCameraPermission) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(28.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.padding(24.dp),
                        ) {
                            Icon(
                                imageVector = if (captureMode == CameraCaptureMode.PHOTO) {
                                    Icons.Rounded.PhotoCamera
                                } else {
                                    Icons.Rounded.Videocam
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(44.dp),
                            )
                            Text(
                                text = "Camera Access Needed",
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Text(
                                text = "Allow camera access (and optional microphone for videos) to capture photos or 10-second clips for your ad.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Button(
                                onClick = {
                                    permissionLauncher.launch(
                                        arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                                    )
                                },
                                modifier = Modifier.testTag("camera_grant_permission_button"),
                            ) {
                                Text("Allow Camera")
                            }
                            TextButton(onClick = onDismiss) {
                                Text("Cancel")
                            }
                        }
                    }
                }
            } else {
                val previewView = remember {
                    PreviewView(context).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }
                }

                LaunchedEffect(lensFacing, hasCameraPermission, captureMode) {
                    imageCapture = null
                    videoCapture = null
                    val future = ProcessCameraProvider.getInstance(context)
                    future.addListener({
                        val provider = future.get()
                        cameraProvider = provider
                        val preview = Preview.Builder().build().apply {
                            surfaceProvider = previewView.surfaceProvider
                        }
                        val selector = CameraSelector.Builder()
                            .requireLensFacing(lensFacing)
                            .build()

                        runCatching {
                            provider.unbindAll()
                            if (captureMode == CameraCaptureMode.PHOTO) {
                                val imgCap = ImageCapture.Builder()
                                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                    .build()
                                provider.bindToLifecycle(lifecycleOwner, selector, preview, imgCap)
                                imageCapture = imgCap
                            } else {
                                val recorder = Recorder.Builder()
                                    .setQualitySelector(
                                        QualitySelector.from(
                                            Quality.SD,
                                            FallbackStrategy.higherQualityOrLowerThan(Quality.SD),
                                        )
                                    )
                                    .build()
                                val vidCap = VideoCapture.withOutput(recorder)
                                provider.bindToLifecycle(lifecycleOwner, selector, preview, vidCap)
                                videoCapture = vidCap
                            }
                        }.onFailure { err ->
                            errorMessage = err.localizedMessage ?: "Unable to start camera preview."
                        }
                    }, ContextCompat.getMainExecutor(context))
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    AndroidView(
                        factory = { previewView },
                        modifier = Modifier.fillMaxSize(),
                    )

                    // Top bar
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        IconButton(
                            onClick = { if (!isRecording && !isTakingPhoto) onDismiss() },
                            enabled = !isRecording && !isTakingPhoto,
                            modifier = Modifier.testTag("camera_close_button"),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.55f),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close camera",
                                    tint = Color.White,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }

                        if (captureMode == CameraCaptureMode.VIDEO) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (isRecording) MaterialTheme.colorScheme.secondary else Color.Black.copy(alpha = 0.6f),
                            ) {
                                val sec = (elapsedMs / 1000L).toInt()
                                Text(
                                    text = String.format(Locale.US, "%02ds / 10s", sec),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                )
                            }

                            IconButton(
                                onClick = { micEnabled = !micEnabled },
                                enabled = !isRecording && hasAudioPermission,
                                modifier = Modifier.testTag("camera_mic_button"),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.55f),
                                ) {
                                    Icon(
                                        imageVector = if (hasAudioPermission && micEnabled) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                                        contentDescription = if (hasAudioPermission && micEnabled) "Mute microphone" else "Microphone muted",
                                        tint = if (hasAudioPermission && micEnabled) Color.White else MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.padding(10.dp),
                                    )
                                }
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.Black.copy(alpha = 0.6f),
                            ) {
                                Text(
                                    text = "Camera Photo",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                )
                            }
                            Spacer(modifier = Modifier.size(48.dp))
                        }
                    }

                    // Bottom controls
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.48f))
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 18.dp),
                    ) {
                        // Mode Switcher (Photo / Video)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CameraCaptureMode.entries.forEach { mode ->
                                val selected = captureMode == mode
                                Surface(
                                    onClick = {
                                        if (!isRecording && !isTakingPhoto) {
                                            errorMessage = null
                                            captureMode = mode
                                        }
                                    },
                                    enabled = !isRecording && !isTakingPhoto,
                                    shape = RoundedCornerShape(50),
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.16f),
                                    modifier = Modifier.testTag("camera_mode_${mode.name.lowercase()}"),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (mode == CameraCaptureMode.PHOTO) {
                                                Icons.Rounded.PhotoCamera
                                            } else {
                                                Icons.Rounded.Videocam
                                            },
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = mode.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White,
                                        )
                                    }
                                }
                            }
                        }

                        if (captureMode == CameraCaptureMode.VIDEO && isRecording) {
                            LinearProgressIndicator(
                                progress = { (elapsedMs.toFloat() / MediaProcessingUtil.MAX_CLIP_DURATION_MS).coerceIn(0f, 1f) },
                                color = MaterialTheme.colorScheme.secondary,
                                trackColor = Color.White.copy(alpha = 0.25f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(50)),
                            )
                        } else if (captureMode == CameraCaptureMode.VIDEO && !hasAudioPermission) {
                            Text(
                                text = "Microphone permission not granted — recording video silently.",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.85f),
                                textAlign = TextAlign.Center,
                            )
                        }

                        if (errorMessage != null) {
                            Text(
                                text = errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.errorContainer,
                                textAlign = TextAlign.Center,
                            )
                        }

                        val ready = if (captureMode == CameraCaptureMode.PHOTO) {
                            imageCapture != null && !isTakingPhoto
                        } else {
                            videoCapture != null
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Spacer(modifier = Modifier.width(48.dp))

                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(78.dp)
                                    .clip(CircleShape)
                                    .border(4.dp, Color.White, CircleShape)
                                    .padding(6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (captureMode == CameraCaptureMode.PHOTO) Color.White
                                        else MaterialTheme.colorScheme.secondary
                                    )
                                    .clickable(enabled = ready) {
                                        if (captureMode == CameraCaptureMode.PHOTO) {
                                            takePhoto()
                                        } else {
                                            if (isRecording) stopRecording() else startRecording()
                                        }
                                    }
                                    .testTag("camera_shutter_button"),
                            ) {
                                when {
                                    !ready -> {
                                        CircularProgressIndicator(
                                            color = if (captureMode == CameraCaptureMode.PHOTO) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                Color.White
                                            },
                                            modifier = Modifier.size(26.dp),
                                            strokeWidth = 2.dp,
                                        )
                                    }
                                    captureMode == CameraCaptureMode.VIDEO && isRecording -> {
                                        Icon(
                                            imageVector = Icons.Rounded.Stop,
                                            contentDescription = "Stop recording",
                                            tint = Color.White,
                                            modifier = Modifier.size(34.dp),
                                        )
                                    }
                                    captureMode == CameraCaptureMode.PHOTO -> {
                                        Icon(
                                            imageVector = Icons.Rounded.PhotoCamera,
                                            contentDescription = "Take picture",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(30.dp),
                                        )
                                    }
                                    else -> {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(Color.White.copy(alpha = 0.25f))
                                        )
                                    }
                                }
                            }

                            IconButton(
                                onClick = {
                                    lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                                        CameraSelector.LENS_FACING_FRONT
                                    } else {
                                        CameraSelector.LENS_FACING_BACK
                                    }
                                },
                                enabled = !isRecording && !isTakingPhoto,
                                modifier = Modifier.testTag("camera_flip_button"),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color.White.copy(alpha = 0.2f),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Cameraswitch,
                                        contentDescription = "Switch camera",
                                        tint = Color.White,
                                        modifier = Modifier.padding(12.dp),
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
