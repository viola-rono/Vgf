package com.telefam.forrum.data.profile

import com.squareup.moshi.JsonClass
import com.telefam.forrum.data.network.ProfileBackgroundDto
import com.telefam.forrum.data.network.ProfileDto
import java.net.URI
import java.util.Locale
import java.util.UUID

enum class OwnerContentTab {
    POSTS,
    REPOSTS,
    LOCKED,
    SAVED
}

@JsonClass(generateAdapter = true)
data class CachedBackgroundPhoto(
    val id: String,
    val url: String? = null,
    val expiresAtEpochSec: Long = 0L,
    val sortOrder: Int = 0,
    val localKey: String? = null,
    val isPendingUpload: Boolean = false
)

@JsonClass(generateAdapter = true)
data class CachedOwnerProfile(
    val ownerUserId: String,
    val displayName: String,
    val username: String,
    val dateOfBirth: String,
    val gender: String,
    val bio: String,
    val avatarUrl: String? = null,
    val profileCompleted: Boolean = false,
    val isVerified: Boolean = false,
    val followersCount: Long = 0L,
    val followingCount: Long = 0L,
    val backgrounds: List<CachedBackgroundPhoto> = emptyList(),
    val updatedAtEpochMs: Long = 0L
)

@JsonClass(generateAdapter = true)
data class PendingProfileMutation(
    val id: String,
    val type: String, // "UPLOAD_AVATAR", "ADD_BACKGROUND", "DELETE_BACKGROUND", "REORDER_BACKGROUNDS"
    val targetId: String? = null,
    val localBlobKey: String? = null,
    val orderedIds: List<String> = emptyList(),
    val createdAtEpochMs: Long = 0L
)

@JsonClass(generateAdapter = true)
data class OwnerProfileCachePayload(
    val ownerUserId: String,
    val profile: CachedOwnerProfile? = null,
    val pendingMutations: List<PendingProfileMutation> = emptyList()
)

object ProfileSecurityUtil {
    private val usernameSafeRegex = Regex("^[a-zA-Z0-9._]{3,30}$")

    fun isSafeSignedHttpsUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return com.telefam.forrum.data.contacts.ContactsUrlSecurity.isSafeAvatarUrl(
            raw = url.trim(),
            allowHttpInDebug = false
        )
    }

    fun isValidUuid(value: String?): Boolean {
        if (value.isNullOrBlank()) return false
        return runCatching {
            UUID.fromString(value.trim())
            true
        }.getOrDefault(false)
    }

    fun buildShareProfileUrl(username: String): String? {
        val clean = username.trim().removePrefix("@")
        if (!usernameSafeRegex.matches(clean)) return null
        return "https://telefam.app/@$clean"
    }

    fun formatCompactCount(count: Long): String {
        val safe = count.coerceAtLeast(0L)
        return when {
            safe >= 1_000_000_000L -> formatDecimal(safe / 1_000_000_000.0, "B")
            safe >= 1_000_000L -> formatDecimal(safe / 1_000_000.0, "M")
            safe >= 1_000L -> formatDecimal(safe / 1_000.0, "K")
            else -> safe.toString()
        }
    }

    private fun formatDecimal(value: Double, suffix: String): String {
        val formatted = String.format(Locale.US, "%.1f", value)
        return if (formatted.endsWith(".0")) {
            "${formatted.dropLast(2)}$suffix"
        } else {
            "$formatted$suffix"
        }
    }
}

fun ProfileDto.toCachedOwnerProfile(): CachedOwnerProfile {
    return CachedOwnerProfile(
        ownerUserId = userId,
        displayName = displayName.orEmpty(),
        username = username.orEmpty(),
        dateOfBirth = dateOfBirth.orEmpty(),
        gender = gender.orEmpty(),
        bio = bio.orEmpty(),
        avatarUrl = avatarUrl?.takeIf { ProfileSecurityUtil.isSafeSignedHttpsUrl(it) },
        profileCompleted = profileCompleted,
        isVerified = isVerified,
        followersCount = followersCount.coerceAtLeast(0L),
        followingCount = followingCount.coerceAtLeast(0L),
        backgrounds = backgroundPhotos
            .sortedBy { it.sortOrder }
            .take(ProfileRepository.MAX_BACKGROUNDS)
            .map { it.toCachedBackgroundPhoto() },
        updatedAtEpochMs = System.currentTimeMillis()
    )
}

fun ProfileBackgroundDto.toCachedBackgroundPhoto(): CachedBackgroundPhoto {
    return CachedBackgroundPhoto(
        id = id,
        url = url.takeIf { ProfileSecurityUtil.isSafeSignedHttpsUrl(it) },
        expiresAtEpochSec = expiresAtEpochSec,
        sortOrder = sortOrder
    )
}
