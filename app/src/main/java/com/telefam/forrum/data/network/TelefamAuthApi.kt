package com.telefam.forrum.data.network

import okhttp3.MultipartBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

interface TelefamAuthApi {

    @POST("v1/auth/otp/send")
    suspend fun sendOtp(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: OtpSendRequest
    ): Response<OtpSendResponse>

    @POST("v1/auth/otp/verify")
    suspend fun verifyOtp(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: OtpVerifyRequest
    ): Response<AuthSessionResponse>

    @POST("v1/auth/google")
    suspend fun authenticateWithGoogle(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: GoogleAuthRequest
    ): Response<AuthSessionResponse>

    @POST("v1/auth/token/refresh")
    suspend fun refreshToken(
        @Body request: RefreshTokenRequest
    ): Response<AuthSessionResponse>

    @POST("v1/auth/logout")
    suspend fun logout(
        @Body request: LogoutRequest
    ): Response<Unit>

    @GET("v1/auth/me")
    suspend fun getProfile(): Response<UserSummaryDto>

    @GET("v1/profile")
    suspend fun fetchUserProfile(): Response<ProfileDto>

    @GET("v1/profile/username/check")
    suspend fun checkUsernameAvailable(
        @Query("username") username: String
    ): Response<UsernameCheckResponse>

    @PUT("v1/profile")
    suspend fun updateProfile(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: UpdateProfileRequest
    ): Response<ProfileDto>

    @Multipart
    @POST("v1/profile/avatar")
    suspend fun uploadAvatar(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Part avatar: MultipartBody.Part
    ): Response<AvatarUploadResponse>

    @Multipart
    @POST("v1/profile/backgrounds")
    suspend fun uploadBackground(
        @Header("Idempotency-Key") idempotencyKey: String,
        @Part background: MultipartBody.Part
    ): Response<BackgroundListResponse>

    @PUT("v1/profile/backgrounds/reorder")
    suspend fun reorderBackgrounds(
        @Body request: ReorderBackgroundsRequest
    ): Response<BackgroundListResponse>

    @DELETE("v1/profile/backgrounds/{photoId}")
    suspend fun deleteBackground(
        @Path("photoId") photoId: String
    ): Response<BackgroundListResponse>

    @GET("v1/contacts")
    suspend fun getContacts(
        @Query("tab") tab: String,
        @Query("sort") sort: String,
        @Query("q") query: String? = null,
        @Query("limit") limit: Int = 30,
        @Query("offset") offset: Int = 0,
        @Header("X-Device-Country") countryIso: String? = null,
        @Header("X-Device-Timezone") timezoneId: String? = null,
        @Header("X-Device-Language") languageTag: String? = null
    ): Response<ContactsListResponse>

    @POST("v1/contacts/signals")
    suspend fun updateDiscoverySignals(
        @Body request: DeviceSignalsRequest
    ): Response<Unit>

    @POST("v1/contacts/{targetUserId}/follow")
    suspend fun mutateFollow(
        @Path("targetUserId") targetUserId: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: FollowMutationRequest
    ): Response<FollowMutationResponse>

    @GET("v1/users/{targetUserId}")
    suspend fun getUserProfile(
        @Path("targetUserId") targetUserId: String
    ): Response<PublicProfileDto>

    @GET("v1/users/by-username/{username}")
    suspend fun getUserProfileByUsername(
        @Path("username") username: String
    ): Response<PublicProfileDto>

    @GET("v1/users/{targetUserId}/connections")
    suspend fun getUserConnections(
        @Path("targetUserId") targetUserId: String,
        @Query("type") type: String,
        @Query("limit") limit: Int = 30,
        @Query("offset") offset: Int = 0
    ): Response<ContactsListResponse>

    @PUT("v1/users/{targetUserId}/nickname")
    suspend fun setUserNickname(
        @Path("targetUserId") targetUserId: String,
        @Body request: NicknameUpdateRequest
    ): Response<NicknameUpdateResponse>

    @DELETE("v1/users/{targetUserId}/nickname")
    suspend fun clearUserNickname(
        @Path("targetUserId") targetUserId: String
    ): Response<NicknameUpdateResponse>

    @POST("v1/users/{targetUserId}/block")
    suspend fun blockUser(
        @Path("targetUserId") targetUserId: String
    ): Response<BlockMutationResponse>

    @DELETE("v1/users/{targetUserId}/block")
    suspend fun unblockUser(
        @Path("targetUserId") targetUserId: String
    ): Response<BlockMutationResponse>

    @POST("v1/users/{targetUserId}/report")
    suspend fun reportUser(
        @Path("targetUserId") targetUserId: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: ReportUserRequest
    ): Response<ReportUserResponse>

    @GET("v1/users/lookup/username")
    suspend fun lookupUsername(
        @Query("username") username: String
    ): Response<UsernameLookupResponse>
}
