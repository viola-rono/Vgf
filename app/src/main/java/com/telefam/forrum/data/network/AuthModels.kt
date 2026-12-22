package com.telefam.forrum.data.network

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class OtpSendRequest(
    val phoneE164: String,
    val countryIso: String
)

@JsonClass(generateAdapter = true)
data class OtpSendResponse(
    val challengeId: String,
    val expiresInSeconds: Int,
    val resendAfterSeconds: Int,
    val maskedPhone: String
)

@JsonClass(generateAdapter = true)
data class OtpVerifyRequest(
    val challengeId: String,
    val phoneE164: String,
    val code: String
)

@JsonClass(generateAdapter = true)
data class GoogleAuthRequest(
    val idToken: String,
    val nonce: String
)

@JsonClass(generateAdapter = true)
data class RefreshTokenRequest(
    val refreshToken: String
)

@JsonClass(generateAdapter = true)
data class LogoutRequest(
    val refreshToken: String
)

@JsonClass(generateAdapter = true)
data class UserSummaryDto(
    val userId: String,
    val maskedIdentifier: String,
    val authProvider: String,
    val verified: Boolean,
    val profileCompleted: Boolean = false
)

@JsonClass(generateAdapter = true)
data class ProfileBackgroundDto(
    val id: String,
    val url: String,
    val expiresAtEpochSec: Long,
    val sortOrder: Int
)

@JsonClass(generateAdapter = true)
data class BackgroundListResponse(
    val items: List<ProfileBackgroundDto>
)

@JsonClass(generateAdapter = true)
data class ReorderBackgroundsRequest(
    val orderedIds: List<String>
)

@JsonClass(generateAdapter = true)
data class ProfileDto(
    val userId: String,
    val displayName: String? = null,
    val username: String? = null,
    val dateOfBirth: String? = null,
    val gender: String? = null,
    val bio: String? = null,
    val avatarUrl: String? = null,
    val profileCompleted: Boolean = false,
    val isVerified: Boolean = false,
    val followersCount: Long = 0L,
    val followingCount: Long = 0L,
    val backgroundPhotos: List<ProfileBackgroundDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class UpdateProfileRequest(
    val displayName: String,
    val username: String,
    val dateOfBirth: String,
    val gender: String,
    val bio: String
)

@JsonClass(generateAdapter = true)
data class UsernameCheckResponse(
    val username: String,
    val available: Boolean,
    val reason: String? = null
)

@JsonClass(generateAdapter = true)
data class AvatarUploadResponse(
    val avatarUrl: String,
    val expiresAtEpochSec: Long? = null
)

@JsonClass(generateAdapter = true)
data class ContactItemDto(
    val userId: String,
    val displayName: String,
    val username: String,
    val avatarUrl: String? = null,
    val avatarExpiresAtEpochSec: Long? = null,
    val relationship: String,
    val isNearby: Boolean = false
)

@JsonClass(generateAdapter = true)
data class ContactsListResponse(
    val items: List<ContactItemDto>,
    val nextOffset: Int? = null,
    val hasMore: Boolean = false
)

@JsonClass(generateAdapter = true)
data class DeviceSignalsRequest(
    val countryIso: String? = null,
    val timezoneId: String? = null,
    val languageTag: String? = null
)

@JsonClass(generateAdapter = true)
data class FollowMutationRequest(
    val action: String
)

@JsonClass(generateAdapter = true)
data class FollowMutationResponse(
    val targetUserId: String,
    val relationship: String
)

@JsonClass(generateAdapter = true)
data class AuthSessionResponse(
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Long,
    val user: UserSummaryDto
)

@JsonClass(generateAdapter = true)
data class ApiErrorResponse(
    val errorCode: String? = null,
    val message: String? = null,
    val retryAfterSeconds: Int? = null
)
