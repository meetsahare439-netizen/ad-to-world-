package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.MarketplaceRepository
import com.example.data.model.AdCategory
import com.example.data.model.Listing
import com.example.data.model.ListingStatus
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class ListingSort(val label: String) {
    NEWEST("Newest"),
    TOP_RATED("Top Rated"),
}

class MarketplaceViewModel(
    private val repository: MarketplaceRepository,
    val currentUserId: String,
) : ViewModel() {

    private val _selectedCategory = MutableStateFlow<AdCategory?>(null)
    val selectedCategory: StateFlow<AdCategory?> = _selectedCategory.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _sortMode = MutableStateFlow(ListingSort.NEWEST)
    val sortMode: StateFlow<ListingSort> = _sortMode.asStateFlow()

    private val _isSavingAd = MutableStateFlow(false)
    val isSavingAd: StateFlow<Boolean> = _isSavingAd.asStateFlow()

    val userProfile: StateFlow<UserProfile?> = repository.observeUserProfile(currentUserId)
        .catch { error ->
            unwrapFirestoreOrRethrow(error)
            emit(null)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = null,
        )

    val activeListingsState: StateFlow<UiState<List<Listing>>> = repository.observeActiveListings(currentUserId)
        .map<List<Listing>, UiState<List<Listing>>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapFirestoreOrRethrow(error)
            Log.w(TAG, "Error observing active listings", root)
            emit(UiState.Error(root.localizedMessage ?: "Unable to load local listings."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading,
        )

    val filteredListingsState: StateFlow<UiState<List<Listing>>> = combine(
        activeListingsState,
        selectedCategory,
        searchQuery,
        sortMode,
    ) { state, category, query, sort ->
        when (state) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> state
            is UiState.Success -> {
                val trimmed = query.trim().lowercase()
                val filtered = state.data.filter { listing ->
                    val categoryMatches = category == null || listing.resolvedCategory == category
                    val queryMatches = trimmed.isEmpty() ||
                        listing.title.lowercase().contains(trimmed) ||
                        listing.description.lowercase().contains(trimmed) ||
                        listing.areaName.lowercase().contains(trimmed) ||
                        listing.resolvedCategory.displayName.lowercase().contains(trimmed)
                    categoryMatches && queryMatches
                }
                val sorted = when (sort) {
                    ListingSort.NEWEST -> filtered
                    ListingSort.TOP_RATED -> filtered.sortedWith(
                        compareByDescending<Listing> { it.averageRating }
                            .thenByDescending { it.ratingCount }
                    )
                }
                UiState.Success(sorted)
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading,
    )

    val ownerListingsState: StateFlow<UiState<List<Listing>>> = repository.observeOwnerListings(currentUserId)
        .map<List<Listing>, UiState<List<Listing>>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapFirestoreOrRethrow(error)
            Log.w(TAG, "Error observing owner listings", root)
            emit(UiState.Error(root.localizedMessage ?: "Unable to load your advertisements."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading,
        )

    val bookmarkIds: StateFlow<Set<String>> = repository.observeBookmarkIds(currentUserId)
        .catch { error ->
            unwrapFirestoreOrRethrow(error)
            emit(emptySet())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptySet(),
        )

    fun syncSignedInProfile(user: FirebaseUser) {
        viewModelScope.launch {
            repository.ensureUserProfile(user)
        }
    }

    fun selectCategory(category: AdCategory?) {
        _selectedCategory.value = if (_selectedCategory.value == category) null else category
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun toggleSortMode() {
        _sortMode.value = if (_sortMode.value == ListingSort.NEWEST) ListingSort.TOP_RATED else ListingSort.NEWEST
    }

    fun resetDiscoveryFilters() {
        _selectedCategory.value = null
        _searchQuery.value = ""
        _sortMode.value = ListingSort.NEWEST
    }

    fun toggleBookmark(listingId: String, onError: (String) -> Unit) {
        val currentlyBookmarked = bookmarkIds.value.contains(listingId)
        viewModelScope.launch {
            repository.toggleBookmark(currentUserId, listingId, currentlyBookmarked)
                .onFailure { onError(it.localizedMessage ?: "Could not update bookmark.") }
        }
    }

    fun saveListing(
        editingListingId: String?,
        ownerName: String,
        title: String,
        description: String,
        category: AdCategory,
        priceLabel: String,
        areaName: String,
        contactInfo: String?,
        latitude: Double,
        longitude: Double,
        imageBase64: String?,
        videoChunks: List<String>? = null,
        videoDurationMs: Long = 0L,
        removeExistingVideo: Boolean = false,
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
    ) {
        viewModelScope.launch {
            _isSavingAd.value = true
            val result = if (editingListingId == null) {
                repository.createListing(
                    ownerName = ownerName,
                    title = title,
                    description = description,
                    category = category,
                    priceLabel = priceLabel,
                    areaName = areaName,
                    contactInfo = contactInfo,
                    latitude = latitude,
                    longitude = longitude,
                    imageBase64 = imageBase64,
                    videoChunks = videoChunks.orEmpty(),
                    videoDurationMs = videoDurationMs,
                ).map { Unit }
            } else {
                repository.updateListing(
                    listingId = editingListingId,
                    title = title,
                    description = description,
                    category = category,
                    priceLabel = priceLabel,
                    areaName = areaName,
                    contactInfo = contactInfo,
                    latitude = latitude,
                    longitude = longitude,
                    imageBase64 = imageBase64,
                    newVideoChunks = videoChunks,
                    newVideoDurationMs = videoDurationMs,
                    removeExistingVideo = removeExistingVideo,
                )
            }
            _isSavingAd.value = false
            result
                .onSuccess { onSuccess() }
                .onFailure { onError(it.localizedMessage ?: "Could not publish advertisement.") }
        }
    }

    fun toggleListingStatus(listing: Listing, onError: (String) -> Unit) {
        val nextStatus = if (listing.resolvedStatus == ListingStatus.ACTIVE) {
            ListingStatus.PAUSED
        } else {
            ListingStatus.ACTIVE
        }
        viewModelScope.launch {
            repository.setListingStatus(listing.id, nextStatus)
                .onFailure { onError(it.localizedMessage ?: "Could not update ad visibility.") }
        }
    }

    fun deleteListing(listingId: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            repository.deleteListing(listingId)
                .onSuccess { onSuccess() }
                .onFailure { onError(it.localizedMessage ?: "Could not delete advertisement.") }
        }
    }

    fun updateCity(city: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            repository.updateUserCity(currentUserId, city)
                .onSuccess { onSuccess() }
                .onFailure { onError(it.localizedMessage ?: "Could not update city.") }
        }
    }

    private fun unwrapFirestoreOrRethrow(error: Throwable): Throwable {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        return firestoreError ?: error
    }

    private companion object {
        const val TAG = "MarketplaceVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
