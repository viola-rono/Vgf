package com.telefam.forrum.data.push

import com.squareup.moshi.JsonClass
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT

@JsonClass(generateAdapter = true)
data class RegisterPushTokenWireRequest(
    val platform: String = "android",
    val token: String,
    val sandbox: Boolean = false,
    val appVersion: String = ""
)

@JsonClass(generateAdapter = true)
data class NotificationPreferencesWireDto(
    val muted: Boolean = false,
    val showPreview: Boolean = true,
    val soundEnabled: Boolean = true,
    val vibrateEnabled: Boolean = true
)

interface TelefamPushApi {
    @POST("v1/push/tokens")
    suspend fun registerToken(@Body body: RegisterPushTokenWireRequest): Response<Unit>

    @DELETE("v1/push/tokens")
    suspend fun revokeToken(): Response<Unit>

    @GET("v1/push/preferences")
    suspend fun getPreferences(): Response<NotificationPreferencesWireDto>

    @PUT("v1/push/preferences")
    suspend fun updatePreferences(@Body body: NotificationPreferencesWireDto): Response<NotificationPreferencesWireDto>
}
