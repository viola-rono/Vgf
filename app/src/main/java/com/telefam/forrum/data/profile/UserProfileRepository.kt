package com.telefam.forrum.data.profile

import com.telefam.forrum.data.contacts.ContactUser
import com.telefam.forrum.data.contacts.ContactsUrlSecurity
import com.telefam.forrum.data.network.NicknameUpdateRequest
import com.telefam.forrum.data.network.PublicProfileDto
import com.telefam.forrum.data.network.ReportUserRequest
import com.telefam.forrum.data.network.TelefamAuthApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

sealed interface UserProfileFetchResult {
    data class Success(val profile: VisitedUserProfile) : UserProfileFetchResult
    data class BlockedByTarget(val targetUserId: String) : UserProfileFetchResult
    data object NotFound : UserProfileFetchResult
    data class Offline(val cached: VisitedUserProfile?) : UserProfileFetchResult
    data class Error(val message: String, val cached: VisitedUserProfile?) : UserProfileFetchResult
}

sealed interface SocialConnectionsResult {
    data class Success(
        val items: List<ContactUser>,
        val nextOffset: Int?,
        val hasMore: Boolean
    ) : SocialConnectionsResult
    data object Unavailable : SocialConnectionsResult
    data object Offline : SocialConnectionsResult
    data class Error(val message: String) : SocialConnectionsResult
}

sealed interface ReportSubmitResult {
    data class Success(val reportId: String, val deduplicated: Boolean) : ReportSubmitResult
    data object Offline : ReportSubmitResult
    data class Error(val message: String) : ReportSubmitResult
}

/**
 * Coordinates visited public profile fetches, encrypted offline caching, social lists,
 * private nicknames, blocking/unblocking, and idempotent safety reporting.
 */
class UserProfileRepository(
    private val authApi: TelefamAuthApi,
    private val localStore: UserProfileLocalStore,
    private val allowHttpInDebug: Boolean = false
) {
    private val mediaClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    fun getCachedProfile(ownerUserId: String, route: UserProfileRoute): VisitedUserProfile? {
        if (!route.userId.isNullOrBlank()) {
            localStore.getProfile(ownerUserId, route.userId)?.let { return it }
        }
        if (!route.username.isNullOrBlank()) {
            return localStore.getProfileByUsername(ownerUserId, route.username)
        }
        return null
    }

    suspend fun fetchProfile(
        ownerUserId: String,
        route: UserProfileRoute
    ): UserProfileFetchResult = withContext(Dispatchers.IO) {
        val cached = getCachedProfile(ownerUserId, route)
        try {
            val response = when {
                !route.userId.isNullOrBlank() -> authApi.getUserProfile(route.userId)
                !route.username.isNullOrBlank() -> authApi.getUserProfileByUsername(
                    UserProfileValidator.sanitizeUsernameCandidate(route.username)
                )
                else -> return@withContext UserProfileFetchResult.NotFound
            }

            if (response.isSuccessful) {
                val dto = response.body() ?: return@withContext UserProfileFetchResult.NotFound
                val mapped = mapAndCacheProfile(ownerUserId, dto, cached)
                UserProfileFetchResult.Success(mapped)
            } else {
                when (response.code()) {
                    403 -> {
                        val targetId = route.userId ?: cached?.userId.orEmpty()
                        if (targetId.isNotBlank()) {
                            localStore.upsertProfile(
                                ownerUserId,
                                VisitedUserProfile(
                                    userId = targetId,
                                    displayName = "",
                                    username = route.username.orEmpty(),
                                    isBlockedByTarget = true
                                )
                            )
                        }
                        UserProfileFetchResult.BlockedByTarget(targetId)
                    }
                    404 -> UserProfileFetchResult.NotFound
                    429 -> UserProfileFetchResult.Error("Too many requests.", cached)
                    else -> UserProfileFetchResult.Error("Could not load profile.", cached)
                }
            }
        } catch (_: IOException) {
            UserProfileFetchResult.Offline(cached)
        } catch (_: Exception) {
            UserProfileFetchResult.Error("Could not load profile.", cached)
        }
    }

    suspend fun fetchConnections(
        targetUserId: String,
        type: SocialListType,
        limit: Int = 30,
        offset: Int = 0
    ): SocialConnectionsResult = withContext(Dispatchers.IO) {
        if (type == SocialListType.SUBSCRIBERS) {
            return@withContext SocialConnectionsResult.Success(emptyList(), null, false)
        }
        try {
            val response = authApi.getUserConnections(
                targetUserId = targetUserId,
                type = type.wireValue,
                limit = limit.coerceIn(1, 50),
                offset = offset.coerceAtLeast(0)
            )
            if (response.isSuccessful) {
                val body = response.body()
                val items = body?.items.orEmpty().map { dto ->
                    ContactUser(
                        userId = dto.userId,
                        displayName = dto.displayName,
                        username = dto.username,
                        avatarUrl = dto.avatarUrl,
                        avatarExpiresAtEpochSec = dto.avatarExpiresAtEpochSec,
                        relationship = dto.relationship,
                        isNearby = dto.isNearby,
                        nickname = dto.nickname
                    )
                }
                SocialConnectionsResult.Success(
                    items = items,
                    nextOffset = body?.nextOffset,
                    hasMore = body?.hasMore == true
                )
            } else if (response.code() == 404 || response.code() == 403) {
                SocialConnectionsResult.Unavailable
            } else {
                SocialConnectionsResult.Error("Could not load list.")
            }
        } catch (_: IOException) {
            SocialConnectionsResult.Offline
        } catch (_: Exception) {
            SocialConnectionsResult.Error("Could not load list.")
        }
    }

    suspend fun saveNickname(
        ownerUserId: String,
        targetUserId: String,
        rawNickname: String
    ): Result<String?> = withContext(Dispatchers.IO) {
        val cleaned = UserProfileValidator.sanitizeNickname(rawNickname)
        val isClearing = cleaned.isEmpty()

        // Optimistically update local encrypted cache.
        localStore.updateProfileInPlace(ownerUserId, targetUserId) {
            it.copy(nickname = cleaned.takeIf { n -> n.isNotEmpty() })
        }

        try {
            val response = if (isClearing) {
                authApi.clearUserNickname(targetUserId)
            } else {
                authApi.setUserNickname(targetUserId, NicknameUpdateRequest(cleaned))
            }
            if (response.isSuccessful) {
                val serverNick = response.body()?.nickname?.takeIf { it.isNotBlank() }
                localStore.updateProfileInPlace(ownerUserId, targetUserId) {
                    it.copy(nickname = serverNick)
                }
                Result.success(serverNick)
            } else if (response.code() in 500..599) {
                enqueueNicknameMutation(ownerUserId, targetUserId, cleaned)
                Result.success(cleaned.takeIf { it.isNotEmpty() })
            } else {
                Result.failure(IllegalStateException("Could not save nickname."))
            }
        } catch (_: IOException) {
            enqueueNicknameMutation(ownerUserId, targetUserId, cleaned)
            Result.success(cleaned.takeIf { it.isNotEmpty() })
        }
    }

    suspend fun setBlocked(
        ownerUserId: String,
        targetUserId: String,
        block: Boolean
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        localStore.updateProfileInPlace(ownerUserId, targetUserId) { current ->
            current.copy(
                isBlockedByViewer = block,
                relationship = if (block) "none" else current.relationship,
                followersCount = if (block) 0L else current.followersCount,
                followingCount = if (block) 0L else current.followingCount,
                backgroundPhotos = if (block) emptyList() else current.backgroundPhotos,
                bio = if (block) "" else current.bio
            )
        }
        try {
            val response = if (block) authApi.blockUser(targetUserId) else authApi.unblockUser(targetUserId)
            if (response.isSuccessful) {
                Result.success(response.body()?.blocked ?: block)
            } else if (response.code() in 500..599) {
                enqueueBlockMutation(ownerUserId, targetUserId, block)
                Result.success(block)
            } else {
                Result.failure(IllegalStateException("Action failed."))
            }
        } catch (_: IOException) {
            enqueueBlockMutation(ownerUserId, targetUserId, block)
            Result.success(block)
        }
    }

    suspend fun lookupUsernameExists(rawUsername: String): Boolean? = withContext(Dispatchers.IO) {
        val cleaned = UserProfileValidator.sanitizeUsernameCandidate(rawUsername)
        if (!UserProfileValidator.isValidUsername(cleaned)) return@withContext false
        return@withContext try {
            val response = authApi.lookupUsername(cleaned)
            if (response.isSuccessful) response.body()?.exists else null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun submitReport(
        targetUserId: String,
        reason: ReportReason,
        impersonatedUsername: String?,
        details: String,
        idempotencyKey: String
    ): ReportSubmitResult = withContext(Dispatchers.IO) {
        val sanitizedDetails = UserProfileValidator.sanitizeReportDetails(details)
        val sanitizedImpersonated = if (reason == ReportReason.IMPERSONATION) {
            UserProfileValidator.sanitizeUsernameCandidate(impersonatedUsername.orEmpty())
                .takeIf { UserProfileValidator.isValidUsername(it) }
                ?: return@withContext ReportSubmitResult.Error("Enter a valid @username.")
        } else null

        try {
            val response = authApi.reportUser(
                targetUserId = targetUserId,
                idempotencyKey = idempotencyKey.ifBlank { UUID.randomUUID().toString() },
                request = ReportUserRequest(
                    reason = reason.wireValue,
                    impersonatedUsername = sanitizedImpersonated,
                    details = sanitizedDetails
                )
            )
            if (response.isSuccessful) {
                val body = response.body()
                    ?: return@withContext ReportSubmitResult.Error("Could not submit report.")
                ReportSubmitResult.Success(reportId = body.reportId, deduplicated = body.deduplicated)
            } else {
                val msg = when (response.code()) {
                    429 -> "Too many reports. Try later."
                    404 -> "User unavailable."
                    else -> "Could not submit report."
                }
                ReportSubmitResult.Error(msg)
            }
        } catch (_: IOException) {
            ReportSubmitResult.Offline
        } catch (_: Exception) {
            ReportSubmitResult.Error("Could not submit report.")
        }
    }

    suspend fun flushPendingMutations(ownerUserId: String): Boolean = withContext(Dispatchers.IO) {
        val pending = localStore.pendingMutations(ownerUserId)
        if (pending.isEmpty()) return@withContext true
        var allSucceeded = true
        for (mutation in pending) {
            val ok = try {
                when (mutation.type) {
                    PendingSocialSafetyMutation.TYPE_NICKNAME_SET ->
                        authApi.setUserNickname(mutation.targetUserId, NicknameUpdateRequest(mutation.value)).isSuccessful
                    PendingSocialSafetyMutation.TYPE_NICKNAME_CLEAR ->
                        authApi.clearUserNickname(mutation.targetUserId).isSuccessful
                    PendingSocialSafetyMutation.TYPE_BLOCK ->
                        authApi.blockUser(mutation.targetUserId).isSuccessful
                    PendingSocialSafetyMutation.TYPE_UNBLOCK ->
                        authApi.unblockUser(mutation.targetUserId).isSuccessful
                    else -> true
                }
            } catch (_: IOException) {
                false
            } catch (_: Exception) {
                true // Drop permanently invalid mutation instead of infinite retry loop.
            }
            if (ok) {
                localStore.removeMutation(ownerUserId, mutation.id)
            } else {
                allSucceeded = false
            }
        }
        allSucceeded
    }

    private fun enqueueNicknameMutation(ownerUserId: String, targetUserId: String, cleaned: String) {
        localStore.enqueueMutation(
            ownerUserId,
            PendingSocialSafetyMutation(
                id = UUID.randomUUID().toString(),
                targetUserId = targetUserId,
                type = if (cleaned.isEmpty()) PendingSocialSafetyMutation.TYPE_NICKNAME_CLEAR
                else PendingSocialSafetyMutation.TYPE_NICKNAME_SET,
                value = cleaned,
                createdAtEpochMs = System.currentTimeMillis()
            )
        )
    }

    private fun enqueueBlockMutation(ownerUserId: String, targetUserId: String, block: Boolean) {
        localStore.enqueueMutation(
            ownerUserId,
            PendingSocialSafetyMutation(
                id = UUID.randomUUID().toString(),
                targetUserId = targetUserId,
                type = if (block) PendingSocialSafetyMutation.TYPE_BLOCK
                else PendingSocialSafetyMutation.TYPE_UNBLOCK,
                createdAtEpochMs = System.currentTimeMillis()
            )
        )
    }

    private fun mapAndCacheProfile(
        ownerUserId: String,
        dto: PublicProfileDto,
        existing: VisitedUserProfile?
    ): VisitedUserProfile {
        val safeAvatarUrl = dto.avatarUrl?.takeIf { ContactsUrlSecurity.isSafeAvatarUrl(it, allowHttpInDebug) }
        var avatarBlobKey = existing?.localAvatarBlobKey
        if (safeAvatarUrl != null && (existing?.avatarUrl != safeAvatarUrl || avatarBlobKey == null)) {
            val bytes = downloadSafeBoundedImage(safeAvatarUrl, maxBytes = 2 * 1024 * 1024)
            if (bytes != null) {
                val key = "u_${dto.userId.take(12)}_avatar.enc"
                if (localStore.saveEncryptedBlob(ownerUserId, key, bytes)) {
                    avatarBlobKey = key
                }
            }
        }

        val mappedBackgrounds = if (dto.isBlockedByViewer || dto.isBlockedByTarget) {
            emptyList()
        } else {
            dto.backgroundPhotos.take(5).mapNotNull { bg ->
                val safeUrl = bg.url.takeIf { ContactsUrlSecurity.isSafeAvatarUrl(it, allowHttpInDebug) }
                    ?: return@mapNotNull null
                val oldBg = existing?.backgroundPhotos?.firstOrNull { it.id == bg.id }
                var blobKey = oldBg?.localBlobKey
                if (oldBg?.url != safeUrl || blobKey == null) {
                    val bytes = downloadSafeBoundedImage(safeUrl, maxBytes = 4 * 1024 * 1024)
                    if (bytes != null) {
                        val key = "u_${dto.userId.take(8)}_bg_${bg.id.take(12)}.enc"
                        if (localStore.saveEncryptedBlob(ownerUserId, key, bytes)) {
                            blobKey = key
                        }
                    }
                }
                CachedBackgroundRef(
                    id = bg.id,
                    url = safeUrl,
                    expiresAtEpochSec = bg.expiresAtEpochSec,
                    sortOrder = bg.sortOrder,
                    localBlobKey = blobKey
                )
            }
        }

        val profile = VisitedUserProfile(
            userId = dto.userId,
            displayName = dto.displayName,
            username = dto.username,
            bio = dto.bio,
            avatarUrl = safeAvatarUrl,
            avatarExpiresAtEpochSec = dto.avatarExpiresAtEpochSec,
            localAvatarBlobKey = avatarBlobKey,
            isVerified = dto.isVerified,
            followersCount = dto.followersCount,
            followingCount = dto.followingCount,
            subscribersCount = dto.subscribersCount,
            relationship = dto.relationship,
            nickname = dto.nickname?.takeIf { it.isNotBlank() },
            isBlockedByViewer = dto.isBlockedByViewer,
            isBlockedByTarget = dto.isBlockedByTarget,
            backgroundPhotos = mappedBackgrounds,
            updatedAtEpochMs = System.currentTimeMillis()
        )
        localStore.upsertProfile(ownerUserId, profile)
        return profile
    }

    private fun downloadSafeBoundedImage(url: String, maxBytes: Int): ByteArray? {
        if (!ContactsUrlSecurity.isSafeAvatarUrl(url, allowHttpInDebug)) return null
        return runCatching {
            val req = Request.Builder().url(url).get().build()
            mediaClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body ?: return@use null
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                body.byteStream().use { stream ->
                    while (true) {
                        val read = stream.read(buf)
                        if (read <= 0) break
                        if (out.size() + read > maxBytes) return@use null
                        out.write(buf, 0, read)
                    }
                }
                out.toByteArray().takeIf { it.isNotEmpty() }
            }
        }.getOrNull()
    }
}
