package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.Listing
import com.example.data.model.ListingStatus
import com.example.data.model.UiState
import com.example.ui.components.ListingCard
import com.example.ui.components.ListingVisualImage
import com.example.ui.components.RatingPill
import com.example.ui.theme.SuccessEmerald

@Composable
fun MyAdsScreen(
    ownerListingsState: UiState<List<Listing>>,
    activeListingsState: UiState<List<Listing>>,
    bookmarkIds: Set<String>,
    onOpenListing: (String) -> Unit,
    onEditListing: (Listing) -> Unit,
    onToggleStatus: (Listing) -> Unit,
    onDeleteListing: (Listing) -> Unit,
    onToggleBookmark: (String) -> Unit,
    onOpenPostAd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedSegment by remember { mutableIntStateOf(0) }
    var listingPendingDelete by remember { mutableStateOf<Listing?>(null) }

    val savedListings = remember(activeListingsState, bookmarkIds) {
        val active = (activeListingsState as? UiState.Success)?.data.orEmpty()
        active.filter { bookmarkIds.contains(it.id) }
    }

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                Text(
                    text = "Manage Ads",
                    style = MaterialTheme.typography.headlineMedium,
                )
                Button(
                    onClick = onOpenPostAd,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.testTag("my_ads_new_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New Ad")
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                tonalElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            ) {
                Row(modifier = Modifier.padding(4.dp)) {
                    listOf("My Listings", "Saved (${savedListings.size})").forEachIndexed { index, title ->
                        val selected = selectedSegment == index
                        Surface(
                            onClick = { selectedSegment = index },
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("my_ads_segment_$index"),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 10.dp),
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (selectedSegment == 0) {
                when (ownerListingsState) {
                    is UiState.Loading -> {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    is UiState.Error -> {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(24.dp)) {
                            Text(ownerListingsState.message, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    is UiState.Success -> {
                        val myListings = ownerListingsState.data
                        if (myListings.isEmpty()) {
                            EmptyAdsCard(
                                title = "No advertisements yet",
                                subtitle = "Post your shop, flat, plot, tuition, sports club, or local service completely free.",
                                actionLabel = "Create First Ad",
                                onAction = onOpenPostAd,
                            )
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 148.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                items(myListings, key = { it.id }) { listing ->
                                    OwnerAdManageCard(
                                        listing = listing,
                                        onOpen = { onOpenListing(listing.id) },
                                        onEdit = { onEditListing(listing) },
                                        onToggleStatus = { onToggleStatus(listing) },
                                        onDelete = { listingPendingDelete = listing },
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                if (savedListings.isEmpty()) {
                    EmptyAdsCard(
                        title = "No saved ads yet",
                        subtitle = "Tap the heart icon on any listing in Discover to bookmark it here.",
                        actionLabel = null,
                        onAction = {},
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 148.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(savedListings, key = { it.id }) { listing ->
                            ListingCard(
                                listing = listing,
                                isBookmarked = true,
                                onBookmarkClick = { onToggleBookmark(listing.id) },
                                onClick = { onOpenListing(listing.id) },
                            )
                        }
                    }
                }
            }
        }
    }

    val toDelete = listingPendingDelete
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { listingPendingDelete = null },
            title = { Text("Delete Advertisement?") },
            text = { Text("Remove \"${toDelete.title}\" permanently? This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteListing(toDelete)
                        listingPendingDelete = null
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { listingPendingDelete = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun OwnerAdManageCard(
    listing: Listing,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onToggleStatus: () -> Unit,
    onDelete: () -> Unit,
) {
    val isActive = listing.resolvedStatus == ListingStatus.ACTIVE
    val category = listing.resolvedCategory

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
        tonalElevation = 4.dp,
        shadowElevation = 5.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onOpen)
            .testTag("owner_ad_card_${listing.id}"),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(72.dp)) {
                    ListingVisualImage(
                        imageBase64 = listing.imageBase64,
                        category = category,
                        contentDescription = listing.title,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(16.dp)),
                    )
                    if (listing.hasVideo) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.Black.copy(alpha = 0.72f),
                            modifier = Modifier.align(Alignment.Center),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayCircle,
                                contentDescription = "Has video clip",
                                tint = Color.White,
                                modifier = Modifier.padding(4.dp).size(20.dp),
                            )
                        }
                    }
                }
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
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = (if (isActive) SuccessEmerald else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.14f),
                        ) {
                            Text(
                                text = listing.resolvedStatus.label,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (isActive) SuccessEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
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
                    Text(
                        text = "${category.displayName} • ${listing.priceLabel} • ${listing.areaName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                TextButton(onClick = onToggleStatus) {
                    Icon(
                        imageVector = if (isActive) Icons.Rounded.PauseCircleOutline else Icons.Rounded.PlayCircleOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isActive) "Pause Ad" else "Activate Ad")
                }

                Row {
                    IconButton(onClick = onEdit) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit ad",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete ad",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyAdsCard(
    title: String,
    subtitle: String,
    actionLabel: String?,
    onAction: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize().padding(24.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            tonalElevation = 4.dp,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(24.dp),
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (actionLabel != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(onClick = onAction, shape = RoundedCornerShape(16.dp)) {
                        Text(actionLabel)
                    }
                }
            }
        }
    }
}
