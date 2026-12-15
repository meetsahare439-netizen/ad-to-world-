package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.model.Listing
import com.example.data.model.Review
import com.example.data.model.UiState
import com.example.ui.components.ListingVisualImage
import com.example.ui.components.RatingPill
import com.example.ui.theme.StarAmber
import com.example.util.MapsConfig
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState
import java.io.File
import java.util.Locale

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListingDetailScreen(
    listingState: UiState<Listing?>,
    reviewsState: UiState<List<Review>>,
    videoFileState: UiState<File?>,
    currentUserId: String,
    currentUserName: String,
    isBookmarked: Boolean,
    isSubmittingReview: Boolean,
    onBack: () -> Unit,
    onToggleBookmark: () -> Unit,
    onEditListing: (Listing) -> Unit,
    onRetryLoadVideo: () -> Unit,
    onSubmitReview: (Int, String, () -> Unit) -> Unit,
    onDeleteReview: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showReviewSheet by remember { mutableStateOf(false) }

    val reviews = (reviewsState as? UiState.Success)?.data.orEmpty()
    val myExistingReview = remember(reviews, currentUserId) {
        reviews.firstOrNull { it.authorId == currentUserId }
    }

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier.fillMaxSize(),
    ) {
        when (listingState) {
            is UiState.Loading -> {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
            is UiState.Error -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                ) {
                    Text(
                        text = listingState.message,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(onClick = onBack) { Text("Back") }
                }
            }
            is UiState.Success -> {
                val listing = listingState.data
                if (listing == null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                    ) {
                        Text("This advertisement is no longer available.", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(onClick = onBack) { Text("Go Back") }
                    }
                } else {
                    val isOwner = listing.ownerId == currentUserId
                    val category = listing.resolvedCategory

                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 48.dp),
                        modifier = Modifier
                            .widthIn(max = 720.dp)
                            .fillMaxSize(),
                    ) {
                        item(key = "hero") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(290.dp),
                            ) {
                                val loadedVideoFile = (videoFileState as? UiState.Success)?.data
                                if (listing.hasVideo && loadedVideoFile != null) {
                                    ListingVideoHeroPlayer(
                                        videoFile = loadedVideoFile,
                                        durationMs = listing.videoDurationMs,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    ListingVisualImage(
                                        imageBase64 = listing.imageBase64,
                                        category = category,
                                        contentDescription = listing.title,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    if (listing.hasVideo) {
                                        when (videoFileState) {
                                            is UiState.Loading -> {
                                                Surface(
                                                    shape = RoundedCornerShape(50),
                                                    color = Color.Black.copy(alpha = 0.7f),
                                                    modifier = Modifier
                                                        .align(Alignment.BottomStart)
                                                        .padding(16.dp),
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                                    ) {
                                                        CircularProgressIndicator(
                                                            color = Color.White,
                                                            strokeWidth = 2.dp,
                                                            modifier = Modifier.size(14.dp),
                                                        )
                                                        Spacer(modifier = Modifier.width(8.dp))
                                                        Text(
                                                            text = "Loading video clip…",
                                                            style = MaterialTheme.typography.labelMedium,
                                                            color = Color.White,
                                                        )
                                                    }
                                                }
                                            }
                                            is UiState.Error -> {
                                                Surface(
                                                    onClick = onRetryLoadVideo,
                                                    shape = RoundedCornerShape(50),
                                                    color = Color.Black.copy(alpha = 0.75f),
                                                    modifier = Modifier
                                                        .align(Alignment.BottomStart)
                                                        .padding(16.dp)
                                                        .testTag("retry_video_button"),
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Refresh,
                                                            contentDescription = null,
                                                            tint = Color.White,
                                                            modifier = Modifier.size(16.dp),
                                                        )
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text(
                                                            text = "Retry video",
                                                            style = MaterialTheme.typography.labelMedium,
                                                            color = Color.White,
                                                        )
                                                    }
                                                }
                                            }
                                            is UiState.Success -> Unit
                                        }
                                    }
                                }

                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .statusBarsPadding()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                ) {
                                    IconButton(
                                        onClick = onBack,
                                        modifier = Modifier.testTag("detail_back_button"),
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                            shadowElevation = 4.dp,
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                                contentDescription = "Back",
                                                modifier = Modifier.padding(10.dp),
                                            )
                                        }
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (isOwner) {
                                            IconButton(
                                                onClick = { onEditListing(listing) },
                                                modifier = Modifier.testTag("detail_edit_button"),
                                            ) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                                    shadowElevation = 4.dp,
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Edit,
                                                        contentDescription = "Edit ad",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.padding(10.dp),
                                                    )
                                                }
                                            }
                                        }
                                        IconButton(
                                            onClick = onToggleBookmark,
                                            modifier = Modifier.testTag("detail_bookmark_button"),
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                                shadowElevation = 4.dp,
                                            ) {
                                                Icon(
                                                    imageVector = if (isBookmarked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                                    contentDescription = "Bookmark listing",
                                                    tint = if (isBookmarked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.padding(10.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "info_card") {
                            Surface(
                                shape = RoundedCornerShape(28.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                                tonalElevation = 4.dp,
                                shadowElevation = 8.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                    modifier = Modifier.padding(20.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = category.accentColor.copy(alpha = 0.14f),
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            ) {
                                                Icon(
                                                    imageVector = category.icon,
                                                    contentDescription = null,
                                                    tint = category.accentColor,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = category.displayName,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = category.accentColor,
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = MaterialTheme.colorScheme.primary,
                                        ) {
                                            Text(
                                                text = listing.priceLabel,
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            )
                                        }
                                    }

                                    Text(
                                        text = listing.title,
                                        style = MaterialTheme.typography.headlineSmall,
                                    )

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        RatingPill(
                                            averageRating = listing.averageRating,
                                            ratingCount = listing.ratingCount,
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Rounded.LocationOn,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = listing.areaName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }

                                    Text(
                                        text = listing.description,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )

                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(14.dp),
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                modifier = Modifier.size(40.dp),
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Person,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Posted by ${listing.ownerName}",
                                                    style = MaterialTheme.typography.titleSmall,
                                                )
                                                Text(
                                                    text = listing.contactInfo ?: "No public phone listed",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            if (!listing.contactInfo.isNullOrBlank()) {
                                                Button(
                                                    onClick = {
                                                        val contact = listing.contactInfo
                                                        val digits = contact.filter { it.isDigit() || it == '+' }
                                                        if (digits.length >= 6) {
                                                            runCatching {
                                                                context.startActivity(
                                                                    Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits"))
                                                                )
                                                            }.onFailure {
                                                                clipboard.setText(AnnotatedString(contact))
                                                                onShowMessage("Contact copied: $contact")
                                                            }
                                                        } else {
                                                            clipboard.setText(AnnotatedString(contact))
                                                            onShowMessage("Contact copied: $contact")
                                                        }
                                                    },
                                                    shape = RoundedCornerShape(14.dp),
                                                    modifier = Modifier.testTag("contact_seller_button"),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Call,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text("Contact")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "location_card") {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                                tonalElevation = 4.dp,
                                shadowElevation = 6.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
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
                                        Column {
                                            Text("Location", style = MaterialTheme.typography.titleMedium)
                                            Text(
                                                text = listing.areaName,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                val uri = Uri.parse(
                                                    "geo:${listing.latitude},${listing.longitude}?q=${listing.latitude},${listing.longitude}(${Uri.encode(listing.title)})"
                                                )
                                                runCatching {
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                                }.onFailure {
                                                    onShowMessage("No map app installed to open directions.")
                                                }
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Directions,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Directions")
                                        }
                                    }

                                    val hasMapsKey = remember(context) { MapsConfig.hasValidMapsKey(context) }

                                    if (hasMapsKey) {
                                        val pinPos = LatLng(listing.latitude, listing.longitude)
                                        val cameraState = rememberCameraPositionState {
                                            position = CameraPosition.fromLatLngZoom(pinPos, 14f)
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(170.dp)
                                                .clip(RoundedCornerShape(18.dp)),
                                        ) {
                                            GoogleMap(
                                                modifier = Modifier.fillMaxSize(),
                                                cameraPositionState = cameraState,
                                                uiSettings = MapUiSettings(
                                                    scrollGesturesEnabled = false,
                                                    zoomGesturesEnabled = false,
                                                    zoomControlsEnabled = false,
                                                ),
                                            ) {
                                                Marker(
                                                    state = MarkerState(position = pinPos),
                                                    title = listing.title,
                                                )
                                            }
                                        }
                                    } else {
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text(
                                                text = "Pinned at ${String.format(Locale.US, "%.4f, %.4f", listing.latitude, listing.longitude)} — add MAPS_API_KEY in Secrets to preview map tiles here.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(14.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "reviews_header") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 16.dp),
                            ) {
                                Column {
                                    Text(
                                        text = "Ratings & Reviews",
                                        style = MaterialTheme.typography.titleLarge,
                                    )
                                    Text(
                                        text = if (listing.ratingCount > 0) {
                                            "${String.format(Locale.US, "%.1f", listing.averageRating)} average from ${listing.ratingCount} reviews"
                                        } else {
                                            "No reviews yet"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                if (!isOwner) {
                                    Button(
                                        onClick = { showReviewSheet = true },
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.testTag("write_review_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.RateReview,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (myExistingReview == null) "Rate Ad" else "Edit Review")
                                    }
                                }
                            }
                        }

                        if (reviews.isEmpty()) {
                            item(key = "empty_reviews") {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                ) {
                                    Text(
                                        text = if (isOwner) {
                                            "Customer ratings and reviews will appear here."
                                        } else {
                                            "Be the first neighbor to rate and review this listing."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(20.dp),
                                    )
                                }
                            }
                        } else {
                            items(reviews, key = { it.id }) { review ->
                                ReviewCard(
                                    review = review,
                                    isAuthor = review.authorId == currentUserId,
                                    onDelete = onDeleteReview,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }

                    if (showReviewSheet) {
                        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                        ModalBottomSheet(
                            onDismissRequest = { showReviewSheet = false },
                            sheetState = sheetState,
                        ) {
                            ReviewEditorSheet(
                                initialRating = (myExistingReview?.rating ?: 5L).toInt().coerceIn(1, 5),
                                initialComment = myExistingReview?.comment.orEmpty(),
                                isSubmitting = isSubmittingReview,
                                onSubmit = { rating, comment ->
                                    onSubmitReview(rating, comment) {
                                        showReviewSheet = false
                                    }
                                },
                                onCancel = { showReviewSheet = false },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewCard(
    review: Review,
    isAuthor: Boolean,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        tonalElevation = 3.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isAuthor) "${review.authorName} (You)" else review.authorName,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        repeat(5) { idx ->
                            Icon(
                                imageVector = if (idx < review.rating) Icons.Rounded.Star else Icons.Outlined.StarOutline,
                                contentDescription = null,
                                tint = StarAmber,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
                if (isAuthor) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("delete_review_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete my review",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            Text(
                text = review.comment,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ReviewEditorSheet(
    initialRating: Int,
    initialComment: String,
    isSubmitting: Boolean,
    onSubmit: (Int, String) -> Unit,
    onCancel: () -> Unit,
) {
    var rating by remember { mutableIntStateOf(initialRating) }
    var comment by remember { mutableStateOf(initialComment) }
    var validationError by remember { mutableStateOf<String?>(null) }

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
    ) {
        Text("Share Your Experience", style = MaterialTheme.typography.headlineSmall)

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (star in 1..5) {
                Icon(
                    imageVector = if (star <= rating) Icons.Rounded.Star else Icons.Outlined.StarOutline,
                    contentDescription = "$star stars",
                    tint = StarAmber,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable { rating = star }
                        .padding(4.dp)
                        .testTag("review_star_$star"),
                )
            }
        }

        OutlinedTextField(
            value = comment,
            onValueChange = {
                comment = it.take(500)
                validationError = null
            },
            label = { Text("Your review (3–500 characters)") },
            minLines = 3,
            maxLines = 5,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("review_comment_input"),
        )

        if (validationError != null) {
            Text(
                text = validationError.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Row(
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.fillMaxWidth(),
        ) {
            TextButton(onClick = onCancel, enabled = !isSubmitting) {
                Text("Cancel")
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = {
                    val trimmed = comment.trim()
                    if (trimmed.length < 3) {
                        validationError = "Please write at least 3 characters."
                    } else {
                        onSubmit(rating, trimmed)
                    }
                },
                enabled = !isSubmitting,
                modifier = Modifier.testTag("submit_review_button"),
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text("Submit Review")
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun ListingVideoHeroPlayer(
    videoFile: File,
    durationMs: Long,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var isPlaying by remember(videoFile) { mutableStateOf(true) }
    var isMuted by remember(videoFile) { mutableStateOf(true) }

    val exoPlayer = remember(videoFile.absolutePath) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(videoFile)))
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 0f
            playWhenReady = true
            prepare()
        }
    }

    LaunchedEffect(isPlaying, exoPlayer) {
        if (isPlaying) exoPlayer.play() else exoPlayer.pause()
    }

    LaunchedEffect(isMuted, exoPlayer) {
        exoPlayer.volume = if (isMuted) 0f else 1f
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer.release()
        }
    }

    Box(modifier = modifier.background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    player = exoPlayer
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                }
            },
            update = { view ->
                if (view.player !== exoPlayer) {
                    view.player = exoPlayer
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(14.dp),
        ) {
            IconButton(
                onClick = { isPlaying = !isPlaying },
                modifier = Modifier.testTag("detail_video_play_button"),
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.65f),
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause ad video" else "Play ad video",
                        tint = Color.White,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
            IconButton(
                onClick = { isMuted = !isMuted },
                modifier = Modifier.testTag("detail_video_mute_button"),
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.65f),
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = if (isMuted) "Unmute ad video" else "Mute ad video",
                        tint = Color.White,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
        }

        val secs = ((durationMs + 500L) / 1000L).coerceAtLeast(1L)
        Surface(
            shape = RoundedCornerShape(50),
            color = Color.Black.copy(alpha = 0.65f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
        ) {
            Text(
                text = "Video · ${secs}s",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}
