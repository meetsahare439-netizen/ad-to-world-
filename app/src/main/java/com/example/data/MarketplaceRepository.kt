package com.example.data

import com.example.data.model.AdCategory
import com.example.data.model.Bookmark
import com.example.data.model.Listing
import com.example.data.model.ListingStatus
import com.example.data.model.Review
import com.example.data.model.UserProfile
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.math.roundToInt

class MarketplaceRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
) {
    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        check(!uid.isNullOrBlank()) { "User must be signed in with Google before accessing Firestore." }
        return uid
    }

    suspend fun ensureUserProfile(user: FirebaseUser): Result<Unit> {
        val path = "users/${user.uid}"
        return try {
            val uid = requireUserId()
            check(uid == user.uid) { "Authenticated user mismatch." }
            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            val displayName = (user.displayName?.takeIf { it.isNotBlank() } ?: "Local Neighbor").take(80)
            val photoUrl = user.photoUrl?.toString()?.take(500)
            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName,
                    "photoUrl" to photoUrl,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                docRef.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "displayName" to displayName,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (photoUrl != null) {
                    updates["photoUrl"] = photoUrl
                }
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> {
        require(userId.isNotBlank()) { "User ID must not be blank." }
        val path = "users/$userId"
        return db.collection("users").document(userId)
            .snapshots()
            .map { snapshot ->
                if (!snapshot.exists()) null
                else snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                logStreamErrorIfActive(error, OperationType.GET, path, userId)
                throw error
            }
    }

    suspend fun updateUserCity(userId: String, city: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Refusing cross-user profile update." }
            val trimmedCity = city.trim()
            require(trimmedCity.length <= 80) { "City name must be 80 characters or fewer." }
            db.collection("users").document(uid).update(
                mapOf(
                    "city" to trimmedCity,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeActiveListings(currentUserId: String): Flow<List<Listing>> {
        val path = "listings"
        return db.collection("listings")
            .whereEqualTo("status", ListingStatus.ACTIVE.wireValue)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(Listing::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                logStreamErrorIfActive(error, OperationType.LIST, path, currentUserId)
                throw error
            }
    }

    fun observeOwnerListings(ownerId: String): Flow<List<Listing>> {
        require(ownerId.isNotBlank()) { "Owner ID must not be blank." }
        val path = "listings"
        return db.collection("listings")
            .whereEqualTo("ownerId", ownerId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(Listing::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                logStreamErrorIfActive(error, OperationType.LIST, path, ownerId)
                throw error
            }
    }

    fun observeListing(listingId: String, currentUserId: String): Flow<Listing?> {
        require(listingId.isNotBlank()) { "Listing ID must not be blank." }
        val path = "listings/$listingId"
        return db.collection("listings").document(listingId)
            .snapshots()
            .map { snapshot ->
                if (!snapshot.exists()) null
                else snapshot.toObject(Listing::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                logStreamErrorIfActive(error, OperationType.GET, path, currentUserId)
                throw error
            }
    }

    fun observeReviews(listingId: String, currentUserId: String): Flow<List<Review>> {
        require(listingId.isNotBlank()) { "Listing ID must not be blank." }
        val path = "listings/$listingId/reviews"
        return db.collection("listings").document(listingId).collection("reviews")
            .whereEqualTo("visibility", "public")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(Review::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                logStreamErrorIfActive(error, OperationType.LIST, path, currentUserId)
                throw error
            }
    }

    fun observeBookmarkIds(userId: String): Flow<Set<String>> {
        require(userId.isNotBlank()) { "User ID must not be blank." }
        val path = "users/$userId/bookmarks"
        return db.collection("users").document(userId).collection("bookmarks")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(Bookmark::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .map { it.listingId }
                    .toSet()
            }
            .catch { error ->
                logStreamErrorIfActive(error, OperationType.LIST, path, userId)
                throw error
            }
    }

    suspend fun toggleBookmark(userId: String, listingId: String, currentlyBookmarked: Boolean): Result<Unit> {
        val path = "users/$userId/bookmarks/$listingId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Refusing cross-user bookmark write." }
            require(listingId.isNotBlank()) { "Listing ID cannot be blank." }
            val docRef = db.collection("users").document(uid).collection("bookmarks").document(listingId)
            if (currentlyBookmarked) {
                docRef.delete().await()
            } else {
                docRef.set(
                    mapOf(
                        "listingId" to listingId,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun createListing(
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
        videoChunks: List<String> = emptyList(),
        videoDurationMs: Long = 0L,
    ): Result<String> {
        var docPath = "listings"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim()
            val cleanDesc = description.trim()
            val cleanPrice = priceLabel.trim()
            val cleanArea = areaName.trim()
            val cleanOwner = ownerName.trim().ifBlank { "Local Advertiser" }.take(80)
            val cleanContact = contactInfo?.trim()?.takeIf { it.isNotEmpty() }

            require(cleanTitle.length in 3..80) { "Title must be between 3 and 80 characters." }
            require(cleanDesc.length in 10..800) { "Description must be between 10 and 800 characters." }
            require(cleanPrice.length in 1..40) { "Price or rate label must be 1 to 40 characters." }
            require(cleanArea.length in 2..80) { "Neighborhood or area must be 2 to 80 characters." }
            require(cleanContact == null || cleanContact.length <= 80) { "Contact info must be 80 characters or fewer." }
            require(latitude in -90.0..90.0 && longitude in -180.0..180.0) { "Invalid map coordinates." }
            require(imageBase64 == null || imageBase64.length <= 250_000) { "Selected image is too large." }
            require(videoChunks.size <= 6) { "Video exceeds maximum 6-chunk upload limit." }
            require(videoDurationMs in 0L..15_000L) { "Video duration must be 15 seconds or shorter." }
            videoChunks.forEach { chunk ->
                require(chunk.length in 1..450_000) { "Video chunk exceeds maximum allowed size." }
            }

            val docRef = db.collection("listings").document()
            docPath = docRef.path
            val payload = mapOf(
                "ownerId" to uid,
                "ownerName" to cleanOwner,
                "title" to cleanTitle,
                "description" to cleanDesc,
                "category" to category.wireValue,
                "priceLabel" to cleanPrice,
                "areaName" to cleanArea,
                "contactInfo" to cleanContact,
                "latitude" to latitude,
                "longitude" to longitude,
                "imageBase64" to imageBase64,
                "hasVideo" to false,
                "videoDurationMs" to 0L,
                "videoChunkCount" to 0,
                "status" to ListingStatus.ACTIVE.wireValue,
                "ratingSum" to 0L,
                "ratingCount" to 0L,
                "averageRating" to 0.0,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }

            docRef.set(payload).await()

            if (videoChunks.isNotEmpty()) {
                try {
                    writeMediaChunks(docRef.id, uid, videoChunks)
                    docRef.update(
                        mapOf(
                            "hasVideo" to true,
                            "videoDurationMs" to videoDurationMs,
                            "videoChunkCount" to videoChunks.size,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                } catch (chunkErr: Exception) {
                    runCatching { clearMediaChunks(docRef.id, uid) }
                    throw chunkErr
                }
            }

            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateListing(
        listingId: String,
        title: String,
        description: String,
        category: AdCategory,
        priceLabel: String,
        areaName: String,
        contactInfo: String?,
        latitude: Double,
        longitude: Double,
        imageBase64: String?,
        newVideoChunks: List<String>? = null,
        newVideoDurationMs: Long = 0L,
        removeExistingVideo: Boolean = false,
    ): Result<Unit> {
        val docPath = "listings/$listingId"
        return try {
            val uid = requireUserId()
            require(listingId.isNotBlank()) { "Listing ID cannot be blank." }
            val cleanTitle = title.trim()
            val cleanDesc = description.trim()
            val cleanPrice = priceLabel.trim()
            val cleanArea = areaName.trim()
            val cleanContact = contactInfo?.trim()?.takeIf { it.isNotEmpty() }

            require(cleanTitle.length in 3..80) { "Title must be between 3 and 80 characters." }
            require(cleanDesc.length in 10..800) { "Description must be between 10 and 800 characters." }
            require(cleanPrice.length in 1..30) { "Price or rate label must be 1 to 30 characters." }
            require(cleanArea.length in 2..60) { "Neighborhood or area must be 2 to 60 characters." }
            require(cleanContact == null || (cleanContact.length <= 60 && cleanContact.matches(Regex("^[a-zA-Z0-9_\\+\\-\\.\\ \\(\\)]+$")))) {
                "Contact info contains unsupported characters."
            }
            require(latitude in -90.0..90.0 && longitude in -180.0..180.0) { "Invalid map coordinates." }
            require(imageBase64 == null || imageBase64.length <= 250_000) { "Selected image is too large." }

            if (newVideoChunks != null) {
                require(newVideoChunks.size in 1..6) { "Video must be 1 to 6 chunks." }
                require(newVideoDurationMs in 1L..15_000L) { "Video duration must be 15 seconds or shorter." }
                newVideoChunks.forEach { chunk ->
                    require(chunk.length in 1..450_000) { "Video chunk exceeds maximum allowed size." }
                }
            }

            val updates = mutableMapOf<String, Any>(
                "title" to cleanTitle,
                "description" to cleanDesc,
                "category" to category.wireValue,
                "priceLabel" to cleanPrice,
                "areaName" to cleanArea,
                "latitude" to latitude,
                "longitude" to longitude,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (cleanContact != null) {
                updates["contactInfo"] = cleanContact
            } else {
                updates["contactInfo"] = FieldValue.delete()
            }
            if (imageBase64 != null) {
                updates["imageBase64"] = imageBase64
            } else {
                updates["imageBase64"] = FieldValue.delete()
            }

            when {
                newVideoChunks != null -> {
                    clearMediaChunks(listingId, uid)
                    writeMediaChunks(listingId, uid, newVideoChunks)
                    updates["hasVideo"] = true
                    updates["videoDurationMs"] = newVideoDurationMs
                    updates["videoChunkCount"] = newVideoChunks.size
                }
                removeExistingVideo -> {
                    clearMediaChunks(listingId, uid)
                    updates["hasVideo"] = false
                    updates["videoDurationMs"] = 0L
                    updates["videoChunkCount"] = 0
                }
            }

            db.collection("listings").document(listingId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun setListingStatus(listingId: String, status: ListingStatus): Result<Unit> {
        val docPath = "listings/$listingId"
        return try {
            requireUserId()
            require(listingId.isNotBlank()) { "Listing ID cannot be blank." }
            db.collection("listings").document(listingId).update(
                mapOf(
                    "status" to status.wireValue,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteListing(listingId: String): Result<Unit> {
        val docPath = "listings/$listingId"
        return try {
            val uid = requireUserId()
            require(listingId.isNotBlank()) { "Listing ID cannot be blank." }
            runCatching { clearMediaChunks(listingId, uid) }
            db.collection("listings").document(listingId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun fetchListingVideoChunks(listingId: String): Result<List<com.example.data.model.MediaChunk>> {
        val path = "listings/$listingId/media"
        return try {
            requireUserId()
            require(listingId.isNotBlank()) { "Listing ID cannot be blank." }
            val snapshot = db.collection("listings")
                .document(listingId)
                .collection("media")
                .whereEqualTo("visibility", "public")
                .get()
                .await()
            val chunks = snapshot.toObjects(
                com.example.data.model.MediaChunk::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            ).sortedBy { it.chunkIndex }
            Result.success(chunks)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    private suspend fun writeMediaChunks(
        listingId: String,
        ownerId: String,
        chunks: List<String>,
    ) {
        val mediaRef = db.collection("listings").document(listingId).collection("media")
        val batch = db.batch()
        chunks.forEachIndexed { index, dataBase64 ->
            val chunkDoc = mediaRef.document("chunk_$index")
            batch.set(
                chunkDoc,
                mapOf(
                    "listingId" to listingId,
                    "ownerId" to ownerId,
                    "chunkIndex" to index.toLong(),
                    "dataBase64" to dataBase64,
                    "visibility" to "public",
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )
        }
        batch.commit().await()
    }

    private suspend fun clearMediaChunks(
        listingId: String,
        ownerId: String,
    ) {
        val existing = db.collection("listings")
            .document(listingId)
            .collection("media")
            .whereEqualTo("ownerId", ownerId)
            .get()
            .await()
        if (existing.isEmpty) return
        val batch = db.batch()
        existing.documents.forEach { doc ->
            batch.delete(doc.reference)
        }
        batch.commit().await()
    }

    suspend fun submitReview(
        listingId: String,
        authorName: String,
        rating: Int,
        comment: String,
    ): Result<Unit> {
        val path = "listings/$listingId/reviews/${auth.currentUser?.uid ?: "unknown"}"
        return try {
            val uid = requireUserId()
            require(listingId.isNotBlank()) { "Listing ID cannot be blank." }
            require(rating in 1..5) { "Rating must be between 1 and 5 stars." }
            val cleanComment = comment.trim()
            require(cleanComment.length in 3..500) { "Review comment must be between 3 and 500 characters." }
            val cleanAuthor = authorName.trim().ifBlank { "Verified Neighbor" }.take(80)

            val listingRef = db.collection("listings").document(listingId)
            val reviewRef = listingRef.collection("reviews").document(uid)

            db.runTransaction { transaction ->
                val listingSnap = transaction.get(listingRef)
                check(listingSnap.exists()) { "Listing no longer exists." }
                val ownerId = listingSnap.getString("ownerId").orEmpty()
                check(ownerId != uid) { "You cannot review your own advertisement." }

                val existingReview = transaction.get(reviewRef)
                val oldSum = listingSnap.getLong("ratingSum") ?: 0L
                val oldCount = listingSnap.getLong("ratingCount") ?: 0L

                if (existingReview.exists()) {
                    val prevRating = existingReview.getLong("rating") ?: 0L
                    val newSum = (oldSum - prevRating + rating.toLong()).coerceAtLeast(0L)
                    val newAvg = if (oldCount > 0L) ((newSum.toDouble() / oldCount) * 10.0).roundToInt() / 10.0 else 0.0

                    transaction.update(
                        reviewRef,
                        mapOf(
                            "authorName" to cleanAuthor,
                            "rating" to rating.toLong(),
                            "comment" to cleanComment,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                    transaction.update(
                        listingRef,
                        mapOf(
                            "ratingSum" to newSum,
                            "ratingCount" to oldCount,
                            "averageRating" to newAvg,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                } else {
                    val newCount = oldCount + 1L
                    val newSum = oldSum + rating.toLong()
                    val newAvg = ((newSum.toDouble() / newCount) * 10.0).roundToInt() / 10.0

                    transaction.set(
                        reviewRef,
                        mapOf(
                            "listingId" to listingId,
                            "authorId" to uid,
                            "authorName" to cleanAuthor,
                            "rating" to rating.toLong(),
                            "comment" to cleanComment,
                            "visibility" to "public",
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                    transaction.update(
                        listingRef,
                        mapOf(
                            "ratingSum" to newSum,
                            "ratingCount" to newCount,
                            "averageRating" to newAvg,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteReview(listingId: String): Result<Unit> {
        val path = "listings/$listingId/reviews/${auth.currentUser?.uid ?: "unknown"}"
        return try {
            val uid = requireUserId()
            require(listingId.isNotBlank()) { "Listing ID cannot be blank." }
            val listingRef = db.collection("listings").document(listingId)
            val reviewRef = listingRef.collection("reviews").document(uid)

            db.runTransaction { transaction ->
                val listingSnap = transaction.get(listingRef)
                val reviewSnap = transaction.get(reviewRef)
                if (!listingSnap.exists() || !reviewSnap.exists()) return@runTransaction

                val oldRating = reviewSnap.getLong("rating") ?: 0L
                val oldSum = listingSnap.getLong("ratingSum") ?: 0L
                val oldCount = listingSnap.getLong("ratingCount") ?: 0L
                val newCount = (oldCount - 1L).coerceAtLeast(0L)
                val newSum = (oldSum - oldRating).coerceAtLeast(0L)
                val newAvg = if (newCount > 0L) ((newSum.toDouble() / newCount) * 10.0).roundToInt() / 10.0 else 0.0

                transaction.delete(reviewRef)
                transaction.update(
                    listingRef,
                    mapOf(
                        "ratingSum" to newSum,
                        "ratingCount" to newCount,
                        "averageRating" to newAvg,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun logStreamErrorIfActive(
        error: Throwable,
        operationType: OperationType,
        path: String,
        expectedUid: String,
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }
}
