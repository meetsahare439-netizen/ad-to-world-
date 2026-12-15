package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.model.AdCategory
import com.example.data.model.Listing
import com.example.ui.components.ListingVisualImage
import com.example.ui.media.CameraCaptureMode
import com.example.ui.media.CameraStudioDialog
import com.example.ui.media.PhotoEditorDialog
import com.example.ui.media.VideoEditorDialog
import com.example.util.MapsConfig
import com.google.android.gms.location.LocationServices
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PostAdSheetContent(
    editingListing: Listing?,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (
        title: String,
        description: String,
        category: AdCategory,
        priceLabel: String,
        areaName: String,
        contactInfo: String?,
        latitude: Double,
        longitude: Double,
        imageBase64: String?,
        videoChunks: List<String>?,
        videoDurationMs: Long,
        removeExistingVideo: Boolean,
    ) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var title by remember(editingListing) { mutableStateOf(editingListing?.title.orEmpty()) }
    var description by remember(editingListing) { mutableStateOf(editingListing?.description.orEmpty()) }
    var category by remember(editingListing) { mutableStateOf(editingListing?.resolvedCategory ?: AdCategory.SHOP) }
    var priceLabel by remember(editingListing) { mutableStateOf(editingListing?.priceLabel.orEmpty()) }
    var areaName by remember(editingListing) { mutableStateOf(editingListing?.areaName.orEmpty()) }
    var contactInfo by remember(editingListing) { mutableStateOf(editingListing?.contactInfo.orEmpty()) }
    var latitude by remember(editingListing) { mutableDoubleStateOf(editingListing?.latitude ?: 12.9716) }
    var longitude by remember(editingListing) { mutableDoubleStateOf(editingListing?.longitude ?: 77.5946) }

    var imageBase64 by remember(editingListing) { mutableStateOf(editingListing?.imageBase64) }
    var attachedVideoChunks by remember(editingListing) { mutableStateOf<List<String>?>(null) }
    var attachedVideoDurationMs by remember(editingListing) {
        mutableLongStateOf(editingListing?.videoDurationMs ?: 0L)
    }
    var removeExistingVideo by remember(editingListing) { mutableStateOf(false) }

    var lastSourcePhotoUri by remember(editingListing) { mutableStateOf<Uri?>(null) }
    var lastSourceVideoUri by remember(editingListing) { mutableStateOf<Uri?>(null) }
    var pendingPhotoEditUri by remember { mutableStateOf<Uri?>(null) }
    var pendingVideoEditUri by remember { mutableStateOf<Uri?>(null) }
    var cameraLaunchMode by remember { mutableStateOf<CameraCaptureMode?>(null) }

    var errorText by remember { mutableStateOf<String?>(null) }

    val hasMapsKey = remember(context) { MapsConfig.hasValidMapsKey(context) }

    val cameraState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(LatLng(latitude, longitude), 13.5f)
    }

    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            errorText = null
            val mime = context.contentResolver.getType(uri).orEmpty()
            if (mime.startsWith("video/", ignoreCase = true)) {
                lastSourceVideoUri = uri
                pendingVideoEditUri = uri
            } else {
                lastSourcePhotoUri = uri
                pendingPhotoEditUri = uri
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun applyDeviceLocation() {
        val client = LocationServices.getFusedLocationProviderClient(context)
        client.lastLocation.addOnSuccessListener { loc ->
            if (loc != null) {
                latitude = loc.latitude
                longitude = loc.longitude
                if (hasMapsKey) {
                    scope.launch {
                        cameraState.animate(
                            CameraUpdateFactory.newLatLngZoom(LatLng(latitude, longitude), 14f)
                        )
                    }
                }
            }
        }
    }

    val locationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) applyDeviceLocation()
    }

    val hasExistingSavedVideo = editingListing?.hasVideo == true && !removeExistingVideo && attachedVideoChunks == null
    val hasActiveVideo = attachedVideoChunks != null || hasExistingSavedVideo

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
    ) {
        Text(
            text = if (editingListing == null) "Create Post" else "Edit Post",
            style = MaterialTheme.typography.headlineSmall,
        )

        Text("Category", style = MaterialTheme.typography.labelLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AdCategory.entries.forEach { cat ->
                val selected = cat == category
                Surface(
                    onClick = { category = cat },
                    shape = RoundedCornerShape(50),
                    color = if (selected) cat.accentColor else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.testTag("post_category_${cat.wireValue}"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            imageVector = cat.icon,
                            contentDescription = null,
                            tint = if (selected) Color.White else cat.accentColor,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = cat.displayName,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Photo & Video Studio Section
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(modifier = Modifier.size(68.dp)) {
                        ListingVisualImage(
                            imageBase64 = imageBase64,
                            category = category,
                            contentDescription = "Listing media preview",
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(16.dp)),
                        )
                        if (hasActiveVideo) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.Black.copy(alpha = 0.7f),
                                modifier = Modifier.align(Alignment.Center),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayCircle,
                                    contentDescription = "Video clip attached",
                                    tint = Color.White,
                                    modifier = Modifier.padding(4.dp).size(22.dp),
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                hasActiveVideo -> {
                                    val secs = ((attachedVideoDurationMs + 500L) / 1000L).coerceAtLeast(1L)
                                    "Video clip ready (${secs}s)"
                                }
                                imageBase64 != null -> "Photo ready"
                                else -> "Photo or 10s Video (Optional)"
                            },
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = when {
                                hasActiveVideo -> "Poster frame & compressed MP4 attached"
                                imageBase64 != null -> "Cropped & optimized for fast browsing"
                                else -> "Pick from gallery or record a short showcase clip"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (imageBase64 != null || hasActiveVideo) {
                        val canReEditPhoto = !hasActiveVideo && lastSourcePhotoUri != null
                        val canReEditVideo = hasActiveVideo && lastSourceVideoUri != null
                        if (canReEditPhoto || canReEditVideo) {
                            IconButton(
                                onClick = {
                                    if (canReEditVideo) pendingVideoEditUri = lastSourceVideoUri
                                    else if (canReEditPhoto) pendingPhotoEditUri = lastSourcePhotoUri
                                },
                                enabled = !isSaving,
                                modifier = Modifier.testTag("reedit_ad_media_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Re-edit attached media",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                imageBase64 = null
                                attachedVideoChunks = null
                                attachedVideoDurationMs = 0L
                                lastSourcePhotoUri = null
                                lastSourceVideoUri = null
                                if (editingListing?.hasVideo == true) {
                                    removeExistingVideo = true
                                }
                            },
                            enabled = !isSaving,
                            modifier = Modifier.testTag("remove_ad_media_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Remove media",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OutlinedButton(
                        onClick = { cameraLaunchMode = CameraCaptureMode.PHOTO },
                        enabled = !isSaving,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).testTag("camera_photo_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoCamera,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Picture", maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = { cameraLaunchMode = CameraCaptureMode.VIDEO },
                        enabled = !isSaving,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).testTag("record_ad_video_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Video", maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = {
                            mediaPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                            )
                        },
                        enabled = !isSaving,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).testTag("pick_ad_media_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Gallery", maxLines = 1)
                    }
                }
            }
        }

        OutlinedTextField(
            value = title,
            onValueChange = { title = it.take(80); errorText = null },
            label = { Text("Ad Headline (3–80 chars)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("post_title_input"),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = priceLabel,
                onValueChange = { priceLabel = it.take(40); errorText = null },
                label = { Text("Price / Fee (e.g. Free, $20/hr)") },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("post_price_input"),
            )
            OutlinedTextField(
                value = areaName,
                onValueChange = { areaName = it.take(80); errorText = null },
                label = { Text("Neighborhood / Area") },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("post_area_input"),
            )
        }

        OutlinedTextField(
            value = description,
            onValueChange = { description = it.take(800); errorText = null },
            label = { Text("Description (10–800 chars)") },
            minLines = 3,
            maxLines = 5,
            modifier = Modifier.fillMaxWidth().testTag("post_description_input"),
        )

        OutlinedTextField(
            value = contactInfo,
            onValueChange = { contactInfo = it.take(80); errorText = null },
            label = { Text("Public Contact Phone or Handle (Optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("post_contact_input"),
        )

        // Pin Location Section
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                Text("Map Pin Location", style = MaterialTheme.typography.labelLarge)
                Text(
                    text = String.format(Locale.US, "%.4f, %.4f", latitude, longitude),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(
                onClick = {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) applyDeviceLocation()
                    else locationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                }
            ) {
                Icon(
                    imageVector = Icons.Rounded.MyLocation,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Use My Area")
            }
        }

        if (hasMapsKey) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(RoundedCornerShape(18.dp)),
            ) {
                GoogleMap(
                    modifier = Modifier.fillMaxSize(),
                    cameraPositionState = cameraState,
                    uiSettings = MapUiSettings(zoomControlsEnabled = false),
                    onMapClick = { latLng ->
                        latitude = latLng.latitude
                        longitude = latLng.longitude
                    },
                ) {
                    Marker(
                        state = MarkerState(position = LatLng(latitude, longitude)),
                        title = title.ifBlank { "Ad Pin" },
                    )
                }
            }
        }

        if (errorText != null) {
            Text(
                text = errorText.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Row(
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.fillMaxWidth(),
        ) {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("Cancel")
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = {
                    when {
                        title.trim().length < 3 -> errorText = "Headline must be at least 3 characters."
                        priceLabel.trim().isEmpty() -> errorText = "Please enter a price, rate, or 'Free'."
                        areaName.trim().length < 2 -> errorText = "Please enter your neighborhood or area."
                        description.trim().length < 10 -> errorText = "Description must be at least 10 characters."
                        else -> {
                            onSubmit(
                                title,
                                description,
                                category,
                                priceLabel,
                                areaName,
                                contactInfo.takeIf { it.isNotBlank() },
                                latitude,
                                longitude,
                                imageBase64,
                                attachedVideoChunks,
                                attachedVideoDurationMs,
                                removeExistingVideo,
                            )
                        }
                    }
                },
                enabled = !isSaving,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.testTag("publish_ad_button"),
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Publishing…")
                } else {
                    Text(if (editingListing == null) "Publish Free Ad" else "Save Changes")
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }

    cameraLaunchMode?.let { mode ->
        CameraStudioDialog(
            initialMode = mode,
            onDismiss = { cameraLaunchMode = null },
            onPhotoCaptured = { capturedUri ->
                cameraLaunchMode = null
                lastSourcePhotoUri = capturedUri
                pendingPhotoEditUri = capturedUri
            },
            onVideoRecorded = { recordedUri ->
                cameraLaunchMode = null
                lastSourceVideoUri = recordedUri
                pendingVideoEditUri = recordedUri
            },
        )
    }

    pendingPhotoEditUri?.let { photoUri ->
        PhotoEditorDialog(
            imageUri = photoUri,
            onCancel = { pendingPhotoEditUri = null },
            onApplyBase64 = { encoded ->
                pendingPhotoEditUri = null
                imageBase64 = encoded
                attachedVideoChunks = null
                attachedVideoDurationMs = 0L
                if (editingListing?.hasVideo == true) {
                    removeExistingVideo = true
                }
            },
        )
    }

    pendingVideoEditUri?.let { videoUri ->
        VideoEditorDialog(
            videoUri = videoUri,
            onCancel = { pendingVideoEditUri = null },
            onApplyVideo = { processed ->
                pendingVideoEditUri = null
                attachedVideoChunks = processed.chunks
                attachedVideoDurationMs = processed.durationMs
                removeExistingVideo = false
                if (!processed.posterBase64.isNullOrBlank()) {
                    imageBase64 = processed.posterBase64
                }
                processed.file.delete()
            },
        )
    }
}
