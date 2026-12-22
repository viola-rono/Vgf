package com.telefam.forrum.data.profile

import com.telefam.forrum.data.auth.AuthErrorKind
import com.telefam.forrum.data.auth.AuthResult
import com.telefam.forrum.data.network.AvatarUploadResponse
import com.telefam.forrum.data.network.BackgroundListResponse
import com.telefam.forrum.data.network.NetworkMonitor
import com.telefam.forrum.data.network.ProfileDto
import com.telefam.forrum.data.network.ReorderBackgroundsRequest
import com.telefam.forrum.data.network.TelefamAuthApi
import com.telefam.forrum.data.network.UpdateProfileRequest
import com.telefam.forrum.data.network.UsernameCheckResponse
import kotlinx.coroutines.CancellationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.UUID

sealed interface ProfileSaveResult {
    data class Success(val profile: ProfileDto) : ProfileSaveResult
    data class UsernameConflict(val message: String? = null) : ProfileSaveResult
    data class ValidationFailed(val field: String?) : ProfileSaveResult
    data class Error(val kind: AuthErrorKind) : ProfileSaveResult
}

class ProfileRepository(
    private val api: TelefamAuthApi,
    private val networkMonitor: NetworkMonitor
) {
    suspend fun fetchProfile(): AuthResult<ProfileDto> {
        if (!networkMonitor.checkCurrentlyOnline()) {
            return AuthResult.Error(AuthErrorKind.NO_INTERNET)
        }
        return try {
            val res = api.fetchUserProfile()
            val body = res.body()
            when {
                res.isSuccessful && body != null -> AuthResult.Success(body)
                res.code() == 401 || res.code() == 403 -> AuthResult.Error(AuthErrorKind.SESSION_EXPIRED)
                else -> AuthResult.Error(AuthErrorKind.SERVER_MASKED)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            AuthResult.Error(AuthErrorKind.NO_INTERNET)
        } catch (_: Throwable) {
            AuthResult.Error(AuthErrorKind.SERVER_MASKED)
        }
    }

    suspend fun checkUsername(username: String): AuthResult<UsernameCheckResponse> {
        if (!networkMonitor.checkCurrentlyOnline()) {
            return AuthResult.Error(AuthErrorKind.NO_INTERNET)
        }
        return try {
            val res = api.checkUsernameAvailable(username)
            val body = res.body()
            when {
                res.isSuccessful && body != null -> AuthResult.Success(body)
                res.code() == 401 || res.code() == 403 -> AuthResult.Error(AuthErrorKind.SESSION_EXPIRED)
                else -> AuthResult.Error(AuthErrorKind.SERVER_MASKED)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            AuthResult.Error(AuthErrorKind.NO_INTERNET)
        } catch (_: Throwable) {
            AuthResult.Error(AuthErrorKind.SERVER_MASKED)
        }
    }

    suspend fun saveProfile(request: UpdateProfileRequest): ProfileSaveResult {
        if (!networkMonitor.checkCurrentlyOnline()) {
            return ProfileSaveResult.Error(AuthErrorKind.NO_INTERNET)
        }
        return try {
            val res = api.updateProfile(
                idempotencyKey = UUID.randomUUID().toString(),
                request = request
            )
            val body = res.body()
            when {
                res.isSuccessful && body != null -> ProfileSaveResult.Success(body)
                res.code() == 409 -> ProfileSaveResult.UsernameConflict()
                res.code() == 400 || res.code() == 422 -> ProfileSaveResult.ValidationFailed(null)
                res.code() == 401 || res.code() == 403 -> ProfileSaveResult.Error(AuthErrorKind.SESSION_EXPIRED)
                res.code() == 429 -> ProfileSaveResult.Error(AuthErrorKind.RATE_LIMITED)
                else -> ProfileSaveResult.Error(AuthErrorKind.SERVER_MASKED)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            ProfileSaveResult.Error(AuthErrorKind.NO_INTERNET)
        } catch (_: Throwable) {
            ProfileSaveResult.Error(AuthErrorKind.SERVER_MASKED)
        }
    }

    suspend fun uploadAvatar(sanitizedJpegBytes: ByteArray): AuthResult<AvatarUploadResponse> {
        if (!networkMonitor.checkCurrentlyOnline()) {
            return AuthResult.Error(AuthErrorKind.NO_INTERNET)
        }
        if (sanitizedJpegBytes.isEmpty() || sanitizedJpegBytes.size > 2 * 1024 * 1024) {
            return AuthResult.Error(AuthErrorKind.SERVER_MASKED)
        }
        return try {
            val mediaType = "image/jpeg".toMediaType()
            val bodyPart = sanitizedJpegBytes.toRequestBody(mediaType)
            val part = MultipartBody.Part.createFormData("avatar", "avatar.jpg", bodyPart)
            val res = api.uploadAvatar(
                idempotencyKey = UUID.randomUUID().toString(),
                avatar = part
            )
            val body = res.body()
            when {
                res.isSuccessful && body != null -> AuthResult.Success(body)
                res.code() == 401 || res.code() == 403 -> AuthResult.Error(AuthErrorKind.SESSION_EXPIRED)
                res.code() == 429 -> AuthResult.Error(AuthErrorKind.RATE_LIMITED)
                else -> AuthResult.Error(AuthErrorKind.SERVER_MASKED)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            AuthResult.Error(AuthErrorKind.NO_INTERNET)
        } catch (_: Throwable) {
            AuthResult.Error(AuthErrorKind.SERVER_MASKED)
        }
    }

    suspend fun uploadBackground(sanitizedJpegBytes: ByteArray): AuthResult<BackgroundListResponse> {
        if (!networkMonitor.checkCurrentlyOnline()) {
            return AuthResult.Error(AuthErrorKind.NO_INTERNET)
        }
        if (sanitizedJpegBytes.isEmpty() || sanitizedJpegBytes.size > 4 * 1024 * 1024) {
            return AuthResult.Error(AuthErrorKind.SERVER_MASKED)
        }
        return try {
            val mediaType = "image/jpeg".toMediaType()
            val bodyPart = sanitizedJpegBytes.toRequestBody(mediaType)
            val part = MultipartBody.Part.createFormData("background", "background.jpg", bodyPart)
            val res = api.uploadBackground(
                idempotencyKey = UUID.randomUUID().toString(),
                background = part
            )
            val body = res.body()
            when {
                res.isSuccessful && body != null -> AuthResult.Success(body)
                res.code() == 401 || res.code() == 403 -> AuthResult.Error(AuthErrorKind.SESSION_EXPIRED)
                res.code() == 429 -> AuthResult.Error(AuthErrorKind.RATE_LIMITED)
                else -> AuthResult.Error(AuthErrorKind.SERVER_MASKED)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            AuthResult.Error(AuthErrorKind.NO_INTERNET)
        } catch (_: Throwable) {
            AuthResult.Error(AuthErrorKind.SERVER_MASKED)
        }
    }

    suspend fun deleteBackground(photoId: String): AuthResult<BackgroundListResponse> {
        val validId = runCatching { UUID.fromString(photoId.trim()).toString() }.getOrNull()
            ?: return AuthResult.Error(AuthErrorKind.SERVER_MASKED)
        if (!networkMonitor.checkCurrentlyOnline()) {
            return AuthResult.Error(AuthErrorKind.NO_INTERNET)
        }
        return try {
            val res = api.deleteBackground(validId)
            val body = res.body()
            when {
                res.isSuccessful && body != null -> AuthResult.Success(body)
                res.code() == 401 || res.code() == 403 -> AuthResult.Error(AuthErrorKind.SESSION_EXPIRED)
                res.code() == 429 -> AuthResult.Error(AuthErrorKind.RATE_LIMITED)
                else -> AuthResult.Error(AuthErrorKind.SERVER_MASKED)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            AuthResult.Error(AuthErrorKind.NO_INTERNET)
        } catch (_: Throwable) {
            AuthResult.Error(AuthErrorKind.SERVER_MASKED)
        }
    }

    suspend fun reorderBackgrounds(orderedIds: List<String>): AuthResult<BackgroundListResponse> {
        val validIds = orderedIds.mapNotNull { runCatching { UUID.fromString(it.trim()).toString() }.getOrNull() }
        if (validIds.size != orderedIds.size || validIds.size > MAX_BACKGROUNDS) {
            return AuthResult.Error(AuthErrorKind.SERVER_MASKED)
        }
        if (!networkMonitor.checkCurrentlyOnline()) {
            return AuthResult.Error(AuthErrorKind.NO_INTERNET)
        }
        return try {
            val res = api.reorderBackgrounds(ReorderBackgroundsRequest(validIds))
            val body = res.body()
            when {
                res.isSuccessful && body != null -> AuthResult.Success(body)
                res.code() == 401 || res.code() == 403 -> AuthResult.Error(AuthErrorKind.SESSION_EXPIRED)
                res.code() == 429 -> AuthResult.Error(AuthErrorKind.RATE_LIMITED)
                else -> AuthResult.Error(AuthErrorKind.SERVER_MASKED)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            AuthResult.Error(AuthErrorKind.NO_INTERNET)
        } catch (_: Throwable) {
            AuthResult.Error(AuthErrorKind.SERVER_MASKED)
        }
    }

    companion object {
        const val MAX_BACKGROUNDS = 5
    }
}
