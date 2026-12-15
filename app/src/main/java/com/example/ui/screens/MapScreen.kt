package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.model.AdCategory
import com.example.data.model.Listing
import com.example.data.model.UiState
import com.example.ui.components.FloatingCategoryPills
import com.example.ui.components.ListingVisualImage
import com.example.ui.components.RatingPill
import com.example.util.MapsConfig
import com.google.android.gms.location.LocationServices
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState
import kotlinx.coroutines.launch

@Composable
fun MapScreen(
    listingsState: UiState<List<Listing>>,
    selectedCategory: AdCategory?,
    onSelectCategory: (AdCategory?) -> Unit,
    onOpenListing: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listings = (listingsState as? UiState.Success)?.data.orEmpty()
    val hasMapsKey = remember(context) { MapsConfig.hasValidMapsKey(context) }

    var selectedListing by remember { mutableStateOf<Listing?>(null) }
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val initialTarget = remember(listings) {
        listings.firstOrNull()?.let { LatLng(it.latitude, it.longitude) }
            ?: LatLng(12.9716, 77.5946)
    }
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(initialTarget, 12.5f)
    }

    LaunchedEffect(listings, hasMapsKey) {
        if (selectedListing == null && listings.isNotEmpty()) {
            val first = listings.first()
            selectedListing = first
            if (hasMapsKey) {
                cameraPositionState.animate(
                    CameraUpdateFactory.newLatLngZoom(LatLng(first.latitude, first.longitude), 12.5f)
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun centerOnUserLocation() {
        if (!hasMapsKey) {
            onShowMessage("Interactive pin preview active. Add a valid MAPS_API_KEY in Secrets to center live tiles.")
            return
        }
        val client = LocationServices.getFusedLocationProviderClient(context)
        client.lastLocation.addOnSuccessListener { location ->
            if (location != null) {
                scope.launch {
                    cameraPositionState.animate(
                        CameraUpdateFactory.newLatLngZoom(
                            LatLng(location.latitude, location.longitude),
                            13.5f,
                        )
                    )
                }
            } else {
                onShowMessage("Location unavailable right now. Showing local listings.")
            }
        }
    }

    val locationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasLocationPermission = granted
        if (granted) {
            centerOnUserLocation()
        } else {
            onShowMessage("Location permission denied. You can still pan the map freely.")
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (hasMapsKey) {
            GoogleMap(
                modifier = Modifier.fillMaxSize().testTag("google_map_canvas"),
                cameraPositionState = cameraPositionState,
                properties = MapProperties(isMyLocationEnabled = hasLocationPermission),
                uiSettings = MapUiSettings(
                    zoomControlsEnabled = false,
                    myLocationButtonEnabled = false,
                    compassEnabled = true,
                ),
            ) {
                listings.forEach { listing ->
                    val category = listing.resolvedCategory
                    Marker(
                        state = MarkerState(position = LatLng(listing.latitude, listing.longitude)),
                        title = listing.title,
                        snippet = "${listing.priceLabel} • ${listing.areaName}",
                        icon = BitmapDescriptorFactory.defaultMarker(category.markerHue),
                        onClick = {
                            selectedListing = listing
                            scope.launch {
                                cameraPositionState.animate(
                                    CameraUpdateFactory.newLatLngZoom(
                                        LatLng(listing.latitude, listing.longitude),
                                        14.2f,
                                    )
                                )
                            }
                            false
                        },
                    )
                }
            }
        } else {
            FallbackInteractivePinMap(
                listings = listings,
                selectedListing = selectedListing,
                onSelectListing = { selectedListing = it },
                modifier = Modifier.fillMaxSize().testTag("fallback_pin_map"),
            )
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 12.dp),
        ) {
            FloatingCategoryPills(
                selectedCategory = selectedCategory,
                onSelectCategory = onSelectCategory,
            )

            if (!hasMapsKey) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                    tonalElevation = 6.dp,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(14.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.size(38.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Key,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.maps_key_missing_title),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = stringResource(R.string.maps_key_missing_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 104.dp),
        ) {
            SmallFloatingActionButton(
                onClick = {
                    if (hasLocationPermission) {
                        centerOnUserLocation()
                    } else {
                        locationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    }
                },
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                contentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(end = 20.dp)
                    .testTag("map_my_location_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MyLocation,
                    contentDescription = "Center on my location",
                )
            }

            AnimatedVisibility(
                visible = listings.isNotEmpty(),
                enter = fadeIn() + slideInVertically { it / 3 },
            ) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(listings, key = { it.id }) { listing ->
                        val isHighlighted = selectedListing?.id == listing.id
                        MapPreviewCard(
                            listing = listing,
                            highlighted = isHighlighted,
                            onSelectPin = {
                                selectedListing = listing
                                if (hasMapsKey) {
                                    scope.launch {
                                        cameraPositionState.animate(
                                            CameraUpdateFactory.newLatLngZoom(
                                                LatLng(listing.latitude, listing.longitude),
                                                14.2f,
                                            )
                                        )
                                    }
                                }
                            },
                            onOpenDetails = { onOpenListing(listing.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MapPreviewCard(
    listing: Listing,
    highlighted: Boolean,
    onSelectPin: () -> Unit,
    onOpenDetails: () -> Unit,
) {
    val category = listing.resolvedCategory
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        tonalElevation = if (highlighted) 8.dp else 3.dp,
        shadowElevation = if (highlighted) 10.dp else 4.dp,
        modifier = Modifier
            .width(300.dp)
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onSelectPin)
            .testTag("map_preview_card_${listing.id}"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp),
        ) {
            ListingVisualImage(
                imageBase64 = listing.imageBase64,
                category = category,
                contentDescription = listing.title,
                modifier = Modifier
                    .size(76.dp)
                    .clip(RoundedCornerShape(16.dp)),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = category.displayName,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = category.accentColor,
                    )
                    RatingPill(
                        averageRating = listing.averageRating,
                        ratingCount = listing.ratingCount,
                    )
                }
                Text(
                    text = listing.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.LocationOn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "${listing.areaName} • ${listing.priceLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    onClick = onOpenDetails,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp),
                ) {
                    Text(
                        text = "View Ad",
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FallbackInteractivePinMap(
    listings: List<Listing>,
    selectedListing: Listing?,
    onSelectListing: (Listing) -> Unit,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val ringColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)

    BoxWithConstraints(modifier = modifier) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 56.dp.toPx()
            var x = step
            while (x < size.width) {
                drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
                x += step
            }
            var y = step
            while (y < size.height) {
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                y += step
            }
            val center = Offset(size.width / 2f, size.height / 2f)
            listOf(90.dp, 160.dp, 230.dp).forEach { radius ->
                drawCircle(
                    color = ringColor,
                    radius = radius.toPx(),
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }
        }

        val minLat = listings.minOfOrNull { it.latitude } ?: 12.95
        val maxLat = listings.maxOfOrNull { it.latitude } ?: 12.99
        val minLng = listings.minOfOrNull { it.longitude } ?: 77.57
        val maxLng = listings.maxOfOrNull { it.longitude } ?: 77.62
        val latSpan = (maxLat - minLat).takeIf { it > 0.0005 } ?: 0.02
        val lngSpan = (maxLng - minLng).takeIf { it > 0.0005 } ?: 0.02

        listings.forEachIndexed { index, listing ->
            val normX = if (listings.size == 1) 0.5f else ((listing.longitude - minLng) / lngSpan).toFloat().coerceIn(0f, 1f)
            val normY = if (listings.size == 1) 0.48f else (1f - ((listing.latitude - minLat) / latSpan).toFloat()).coerceIn(0f, 1f)
            val jitterX = ((index % 3) - 1) * 0.04f
            val jitterY = (((index + 1) % 3) - 1) * 0.04f
            val px = ((0.18f + normX * 0.64f + jitterX).coerceIn(0.12f, 0.85f) * widthPx).roundToInt()
            val py = ((0.26f + normY * 0.38f + jitterY).coerceIn(0.22f, 0.64f) * heightPx).roundToInt()
            val selected = selectedListing?.id == listing.id
            val cat = listing.resolvedCategory

            Surface(
                onClick = { onSelectListing(listing) },
                shape = RoundedCornerShape(50),
                color = if (selected) cat.accentColor else MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                shadowElevation = if (selected) 10.dp else 4.dp,
                modifier = Modifier
                    .offset { IntOffset(px - 64, py - 24) }
                    .testTag("fallback_pin_${listing.id}"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Icon(
                        imageVector = cat.icon,
                        contentDescription = listing.title,
                        tint = if (selected) Color.White else cat.accentColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = listing.priceLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

