package com.telefam.forrum.data.profile

import com.squareup.moshi.JsonClass
import com.telefam.forrum.data.contacts.ContactUser
import com.telefam.forrum.data.contacts.RelationshipState
import java.util.Locale

enum class SocialListType(val wireValue: String, val label: String) {
    FOLLOWERS("followers", "Followers"),
    FOLLOWING("following", "Following"),
    SUBSCRIBERS("subscribers", "Subscribers")
}

enum class ProfileContentTab(val wireValue: String, val label: String) {
    POSTS("posts", "Posts"),
    REELS("reels", "Reels"),
    REPOST("repost", "Repost")
}

enum class ReportReason(val wireValue: String, val label: String) {
    IMPERSONATION("IMPERSONATION", "Impersonation"),
    HARASSMENT("HARASSMENT", "Harassment"),
    SPAM("SPAM", "Spam"),
    INAPPROPRIATE_CONTENT("INAPPROPRIATE_CONTENT", "Inappropriate Content"),
    SCAM("SCAM", "Scam"),
    OTHER("OTHER", "Other")
}

@JsonClass(generateAdapter = true)
data class CachedBackgroundRef(
    val id: String,
    val url: String,
    val expiresAtEpochSec: Long,
    val sortOrder: Int,
    val localBlobKey: String? = null
)

@JsonClass(generateAdapter = true)
data class VisitedUserProfile(
    val userId: String,
    val displayName: String,
    val username: String,
    val bio: String = "",
    val avatarUrl: String? = null,
    val avatarExpiresAtEpochSec: Long? = null,
    val localAvatarBlobKey: String? = null,
    val isVerified: Boolean = false,
    val followersCount: Long = 0L,
    val followingCount: Long = 0L,
    val subscribersCount: Long = 0L,
    val relationship: String = RelationshipState.NONE.wireValue,
    val nickname: String? = null,
    val isBlockedByViewer: Boolean = false,
    val isBlockedByTarget: Boolean = false,
    val backgroundPhotos: List<CachedBackgroundRef> = emptyList(),
    val updatedAtEpochMs: Long = 0L
) {
    val effectiveDisplayName: String
        get() = nickname?.takeIf { it.isNotBlank() } ?: displayName

    val relationshipState: RelationshipState
        get() = RelationshipState.fromWire(relationship)

    val initialLetter: String
        get() = (effectiveDisplayName.trim().firstOrNull() ?: username.trim().firstOrNull() ?: '?')
            .uppercaseChar()
            .toString()

    val hasValidProfileLink: Boolean
        get() = UserProfileValidator.isValidUsername(username)

    fun profileLink(): String? {
        val clean = username.trim().lowercase(Locale.ROOT)
        return if (UserProfileValidator.isValidUsername(clean)) "https://telefam.app/@$clean" else null
    }
}

@JsonClass(generateAdapter = true)
data class PendingSocialSafetyMutation(
    val id: String,
    val targetUserId: String,
    val type: String,
    val value: String = "",
    val createdAtEpochMs: Long
) {
    companion object {
        const val TYPE_NICKNAME_SET = "NICKNAME_SET"
        const val TYPE_NICKNAME_CLEAR = "NICKNAME_CLEAR"
        const val TYPE_BLOCK = "BLOCK"
        const val TYPE_UNBLOCK = "UNBLOCK"
    }
}

@JsonClass(generateAdapter = true)
data class VisitedProfilesCachePayload(
    val ownerUserId: String,
    val profiles: List<VisitedUserProfile> = emptyList(),
    val pendingMutations: List<PendingSocialSafetyMutation> = emptyList()
)

data class UserProfileRoute(
    val userId: String? = null,
    val username: String? = null,
    val seedDisplayName: String = "",
    val seedAvatarUrl: String? = null,
    val seedNickname: String? = null
) {
    fun matches(other: UserProfileRoute): Boolean {
        if (!userId.isNullOrBlank() && !other.userId.isNullOrBlank()) {
            return userId == other.userId
        }
        if (!username.isNullOrBlank() && !other.username.isNullOrBlank()) {
            return username.equals(other.username, ignoreCase = true)
        }
        return false
    }
}

data class SocialListSheetState(
    val targetUserId: String,
    val targetDisplayName: String,
    val isOwnerProfile: Boolean,
    val activeType: SocialListType = SocialListType.FOLLOWERS,
    val items: List<ContactUser> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val nextOffset: Int = 0,
    val isOffline: Boolean = false,
    val errorMessage: String? = null,
    val pendingFollowIds: Set<String> = emptySet()
)

enum class ReportStep {
    REASON,
    IMPERSONATION_USERNAME,
    DETAILS,
    SUBMITTING,
    SUCCESS,
    OFFLINE
}

data class ReportDialogState(
    val targetUserId: String,
    val targetDisplayName: String,
    val targetUsername: String,
    val step: ReportStep = ReportStep.REASON,
    val selectedReason: ReportReason? = null,
    val impersonatedUsername: String = "",
    val impersonatedLookupExists: Boolean? = null,
    val isCheckingUsername: Boolean = false,
    val details: String = "",
    val idempotencyKey: String = "",
    val reportId: String? = null,
    val errorMessage: String? = null
)

object UserProfileValidator {
    const val MAX_NICKNAME_LENGTH = 40
    const val MAX_REPORT_DETAILS_LENGTH = 500
    private val usernameRegex = Regex("^[a-z0-9._]{3,24}$")
    private val bidiOrControlRegex = Regex("[\\p{Cc}\\p{Cf}\\u202A-\\u202E\\u2066-\\u2069<>]")

    fun sanitizeNickname(raw: String): String {
        return raw
            .replace(bidiOrControlRegex, "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(MAX_NICKNAME_LENGTH)
    }

    fun sanitizeReportDetails(raw: String): String {
        return raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .filter { ch ->
                ch == '\n' || (!ch.isISOControl() &&
                    ch !in '\u202A'..'\u202E' &&
                    ch !in '\u2066'..'\u2069')
            }
            .replace(Regex("\\p{Cf}"), "")
            .take(MAX_REPORT_DETAILS_LENGTH)
    }

    fun sanitizeUsernameCandidate(raw: String): String {
        return raw
            .trim()
            .removePrefix("@")
            .lowercase(Locale.ROOT)
            .replace(bidiOrControlRegex, "")
            .trim()
    }

    fun isValidUsername(raw: String): Boolean = usernameRegex.matches(sanitizeUsernameCandidate(raw))

    fun shouldPushRoute(
        currentStack: List<UserProfileRoute>,
        ownerUserId: String?,
        ownerUsername: String?,
        candidate: UserProfileRoute
    ): Boolean {
        if (!ownerUserId.isNullOrBlank() && candidate.userId == ownerUserId) return false
        if (!ownerUsername.isNullOrBlank() && !candidate.username.isNullOrBlank() &&
            candidate.username.equals(ownerUsername, ignoreCase = true)
        ) {
            return false
        }
        val top = currentStack.lastOrNull()
        if (top != null && top.matches(candidate)) return false
        return true
    }

    fun formatCompactCount(count: Long): String {
        val safe = count.coerceAtLeast(0L)
        return when {
            safe >= 1_000_000L -> {
                val m = safe / 1_000_000.0
                if (m >= 10.0) String.format(Locale.US, "%.0fM", m)
                else {
                    val formatted = String.format(Locale.US, "%.1f", m)
                    if (formatted.endsWith(".0")) "${formatted.dropLast(2)}M" else "${formatted}M"
                }
            }
            safe >= 1_000L -> {
                val k = safe / 1_000.0
                if (k >= 10.0) String.format(Locale.US, "%.0fK", k)
                else {
                    val formatted = String.format(Locale.US, "%.1f", k)
                    if (formatted.endsWith(".0")) "${formatted.dropLast(2)}K" else "${formatted}K"
                }
            }
            else -> safe.toString()
        }
    }
}
