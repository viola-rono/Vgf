package com.telefam.forrum.data.contacts

import com.squareup.moshi.JsonClass
import java.net.URI
import java.util.Locale

enum class ContactsTab(val wireValue: String) {
    ALL("all"),
    FOLLOWERS("followers"),
    FOLLOWING("following"),
    GROUPS("groups"),
    CHANNELS("channels");

    val isComingSoon: Boolean
        get() = this == GROUPS || this == CHANNELS
}

enum class ContactsSort(val wireValue: String) {
    DEFAULT("default"),
    NEARBY("nearby"),
    RECENT("recent"),
    NAME("name")
}

enum class RelationshipState(val wireValue: String) {
    NONE("none"),
    FOLLOWING("following"),
    FOLLOW_BACK("follow_back"),
    FRIENDS("friends");

    /** Returns the next action when tapping the pill button. */
    fun nextAction(): FollowAction = when (this) {
        NONE, FOLLOW_BACK -> FollowAction.FOLLOW
        FOLLOWING, FRIENDS -> FollowAction.UNFOLLOW
    }

    /** Computes the optimistic local state while waiting for server confirmation. */
    fun applyOptimistic(action: FollowAction): RelationshipState = when (action) {
        FollowAction.FOLLOW -> when (this) {
            FOLLOW_BACK, FRIENDS -> FRIENDS
            NONE, FOLLOWING -> FOLLOWING
        }
        FollowAction.UNFOLLOW -> when (this) {
            FRIENDS -> FOLLOW_BACK
            FOLLOWING -> NONE
            NONE, FOLLOW_BACK -> this
        }
    }

    companion object {
        fun fromWire(raw: String?): RelationshipState =
            entries.firstOrNull { it.wireValue == raw?.trim()?.lowercase(Locale.ROOT) } ?: NONE
    }
}

enum class FollowAction(val wireValue: String) {
    FOLLOW("follow"),
    UNFOLLOW("unfollow")
}

@JsonClass(generateAdapter = true)
data class ContactUser(
    val userId: String,
    val displayName: String,
    val username: String,
    val avatarUrl: String? = null,
    val avatarExpiresAtEpochSec: Long? = null,
    val relationship: String = RelationshipState.NONE.wireValue,
    val isNearby: Boolean = false,
    val nickname: String? = null
) {
    val effectiveDisplayName: String
        get() = nickname?.takeIf { it.isNotBlank() } ?: displayName

    val relationshipState: RelationshipState
        get() = RelationshipState.fromWire(relationship)

    val initialLetter: String
        get() = (effectiveDisplayName.trim().firstOrNull() ?: username.trim().firstOrNull() ?: '?')
            .uppercaseChar()
            .toString()

    /**
     * Validates that signed avatar URLs are strictly HTTPS (HTTP allowed only in debug)
     * and not yet expired before handing them to Coil.
     */
    fun usableSignedAvatarUrl(
        nowEpochSec: Long = System.currentTimeMillis() / 1000L,
        allowHttpInDebug: Boolean = false
    ): String? {
        val raw = avatarUrl?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val exp = avatarExpiresAtEpochSec
        if (exp != null && exp <= nowEpochSec + 5L) return null
        return raw.takeIf { ContactsUrlSecurity.isSafeAvatarUrl(it, allowHttpInDebug) }
    }
}

@JsonClass(generateAdapter = true)
data class PendingFollowMutation(
    val idempotencyKey: String,
    val targetUserId: String,
    val action: String,
    val createdAtEpochMs: Long
)

@JsonClass(generateAdapter = true)
data class ContactsCachePayload(
    val ownerUserId: String,
    val updatedAtEpochMs: Long,
    val items: List<ContactUser>,
    val pendingMutations: List<PendingFollowMutation> = emptyList()
)

object ContactsUrlSecurity {
    fun isSafeAvatarUrl(raw: String, allowHttpInDebug: Boolean = false): Boolean {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        val allowedScheme = scheme == "https" || (allowHttpInDebug && scheme == "http")
        if (!allowedScheme) return false
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        if (host.isEmpty()) return false
        // Reject raw IPv4/IPv6 loopback or metadata hosts in release mode.
        if (!allowHttpInDebug) {
            if (isBlockedHost(host)) {
                return false
            }
        }
        return true
    }

    private fun isBlockedHost(host: String): Boolean {
        val clean = host.trim().removePrefix("[").removeSuffix("]")
        if (clean == "localhost" || clean.endsWith(".local") ||
            clean == "0.0.0.0" || clean == "::1" || clean == "::" ||
            clean.startsWith("127.") || clean.startsWith("10.") ||
            clean.startsWith("169.254.") || clean.startsWith("192.168.") ||
            clean.startsWith("fc") || clean.startsWith("fd") || clean.startsWith("fe80:")
        ) {
            return true
        }
        if (clean.startsWith("172.")) {
            val secondOctet = clean.split('.').getOrNull(1)?.toIntOrNull()
            if (secondOctet != null && secondOctet in 16..31) return true
        }
        return false
    }
}
