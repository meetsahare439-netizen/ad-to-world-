package com.example.data.model

import androidx.annotation.Keep
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AdCategory(
    val wireValue: String,
    val displayName: String,
    val icon: ImageVector,
    val accentColor: Color,
    val markerHue: Float,
) {
    SHOP("shop", "Shops", Icons.Rounded.Storefront, Color(0xFF4F46E5), 240f),
    PLOT("plot", "Plots", Icons.Rounded.Landscape, Color(0xFF059669), 150f),
    FLAT("flat", "Flats", Icons.Rounded.Apartment, Color(0xFF0284C7), 205f),
    FOOD("food", "Food", Icons.Rounded.Restaurant, Color(0xFFFF5A5F), 355f),
    TUITION("tuition", "Tuition", Icons.Rounded.School, Color(0xFF7C3AED), 270f),
    SPORTS("sports", "Sports", Icons.Rounded.SportsSoccer, Color(0xFFEA580C), 25f),
    SERVICE("service", "Services", Icons.Rounded.Build, Color(0xFF0D9488), 175f);

    companion object {
        fun fromRaw(raw: String?): AdCategory =
            entries.firstOrNull { it.wireValue.equals(raw, ignoreCase = true) } ?: SERVICE
    }
}

enum class ListingStatus(val wireValue: String, val label: String) {
    ACTIVE("active", "Active"),
    PAUSED("paused", "Paused");

    companion object {
        fun fromRaw(raw: String?): ListingStatus =
            entries.firstOrNull { it.wireValue.equals(raw, ignoreCase = true) } ?: ACTIVE
    }
}

@Keep
@IgnoreExtraProperties
data class Listing(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val ownerName: String = "",
    val title: String = "",
    val description: String = "",
    val category: String = AdCategory.SERVICE.wireValue,
    val priceLabel: String = "",
    val areaName: String = "",
    val contactInfo: String? = null,
    val latitude: Double = 12.9716,
    val longitude: Double = 77.5946,
    val imageBase64: String? = null,
    val hasVideo: Boolean = false,
    val videoDurationMs: Long = 0L,
    val videoChunkCount: Int = 0,
    val status: String = ListingStatus.ACTIVE.wireValue,
    val ratingSum: Long = 0L,
    val ratingCount: Long = 0L,
    val averageRating: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val resolvedCategory: AdCategory get() = AdCategory.fromRaw(category)
    val resolvedStatus: ListingStatus get() = ListingStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class MediaChunk(
    @DocumentId val id: String = "",
    val listingId: String = "",
    val ownerId: String = "",
    val chunkIndex: Long = 0L,
    val dataBase64: String = "",
    val visibility: String = "public",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Review(
    @DocumentId val id: String = "",
    val listingId: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val rating: Long = 5L,
    val comment: String = "",
    val visibility: String = "public",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val photoUrl: String? = null,
    val city: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Bookmark(
    @DocumentId val id: String = "",
    val listingId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
