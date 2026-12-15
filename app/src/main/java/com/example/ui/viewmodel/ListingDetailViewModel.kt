package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.MarketplaceRepository
import com.example.data.model.Listing
import com.example.data.model.Review
import com.example.data.model.UiState
import com.example.util.MediaProcessingUtil
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class ListingDetailViewModel(
    private val repository: MarketplaceRepository,
    private val appContext: Context,
    val listingId: String,
    val currentUserId: String,
) : ViewModel() {

    private val _isSubmittingReview = MutableStateFlow(false)
    val isSubmittingReview: StateFlow<Boolean> = _isSubmittingReview.asStateFlow()

    private val _videoFileState = MutableStateFlow<UiState<File?>>(UiState.Success(null))
    val videoFileState: StateFlow<UiState<File?>> = _videoFileState.asStateFlow()

    private var loadedVideoSignature: String? = null

    val listingState: StateFlow<UiState<Listing?>> = repository.observeListing(listingId, currentUserId)
        .map<Listing?, UiState<Listing?>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapFirestoreOrRethrow(error)
            Log.w(TAG, "Error observing listing detail", root)
            emit(UiState.Error(root.localizedMessage ?: "Unable to load advertisement details."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading,
        )

    val reviewsState: StateFlow<UiState<List<Review>>> = repository.observeReviews(listingId, currentUserId)
        .map<List<Review>, UiState<List<Review>>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapFirestoreOrRethrow(error)
            Log.w(TAG, "Error observing reviews", root)
            emit(UiState.Error(root.localizedMessage ?: "Unable to load reviews."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading,
        )

    init {
        viewModelScope.launch {
            listingState.collectLatest { state ->
                val listing = (state as? UiState.Success)?.data
                if (listing == null || !listing.hasVideo || listing.videoChunkCount <= 0) {
                    loadedVideoSignature = null
                    _videoFileState.value = UiState.Success(null)
                } else {
                    val signature = "${listing.id}:${listing.videoChunkCount}:${listing.videoDurationMs}:${listing.updatedAt?.seconds ?: 0L}"
                    if (loadedVideoSignature != signature) {
                        loadVideoInternal(signature)
                    }
                }
            }
        }
    }

    fun retryLoadVideo() {
        val listing = (listingState.value as? UiState.Success)?.data ?: return
        if (!listing.hasVideo || listing.videoChunkCount <= 0) return
        val signature = "${listing.id}:${listing.videoChunkCount}:${listing.videoDurationMs}:${listing.updatedAt?.seconds ?: 0L}"
        viewModelScope.launch {
            loadVideoInternal(signature)
        }
    }

    private suspend fun loadVideoInternal(signature: String) {
        _videoFileState.value = UiState.Loading
        val chunksResult = repository.fetchListingVideoChunks(listingId)
        val chunks = chunksResult.getOrElse { err ->
            _videoFileState.value = UiState.Error(err.localizedMessage ?: "Unable to load video clip.")
            return
        }
        if (chunks.isEmpty()) {
            _videoFileState.value = UiState.Success(null)
            return
        }
        MediaProcessingUtil.assembleChunksToCacheFile(appContext, listingId, chunks)
            .onSuccess { file ->
                loadedVideoSignature = signature
                _videoFileState.value = UiState.Success(file)
            }
            .onFailure { err ->
                _videoFileState.value = UiState.Error(err.localizedMessage ?: "Unable to decode video clip.")
            }
    }

    fun submitReview(
        authorName: String,
        rating: Int,
        comment: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
    ) {
        viewModelScope.launch {
            _isSubmittingReview.value = true
            repository.submitReview(listingId, authorName, rating, comment)
                .also { _isSubmittingReview.value = false }
                .onSuccess { onSuccess() }
                .onFailure { onError(it.localizedMessage ?: "Could not submit review.") }
        }
    }

    fun deleteMyReview(onSuccess: () -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            _isSubmittingReview.value = true
            repository.deleteReview(listingId)
                .also { _isSubmittingReview.value = false }
                .onSuccess { onSuccess() }
                .onFailure { onError(it.localizedMessage ?: "Could not remove review.") }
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
        const val TAG = "ListingDetailVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
