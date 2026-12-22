package com.telefam.forrum.data.auth

import com.squareup.moshi.Moshi
import com.telefam.forrum.data.network.ApiErrorResponse
import com.telefam.forrum.data.network.AuthSessionResponse
import com.telefam.forrum.data.network.GoogleAuthRequest
import com.telefam.forrum.data.network.LogoutRequest
import com.telefam.forrum.data.network.NetworkMonitor
import com.telefam.forrum.data.network.OtpSendRequest
import com.telefam.forrum.data.network.OtpSendResponse
import com.telefam.forrum.data.network.OtpVerifyRequest
import com.telefam.forrum.data.network.RefreshOutcome
import com.telefam.forrum.data.network.TelefamApiClient
import com.telefam.forrum.data.network.TelefamAuthApi
import com.telefam.forrum.data.network.UserSummaryDto
import com.telefam.forrum.data.security.SecureSessionStore
import com.telefam.forrum.data.security.StoredSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.Response
import java.io.IOException
import java.util.UUID

sealed interface AuthResult<out T> {
    data class Success<T>(val data: T) : AuthResult<T>
    data class Error(val kind: AuthErrorKind, val retryAfterSeconds: Int? = null) : AuthResult<Nothing>
}

enum class AuthErrorKind {
    NO_INTERNET,
    INVALID_PHONE,
    INVALID_OTP,
    RATE_LIMITED,
    SESSION_EXPIRED,
    GOOGLE_UNAVAILABLE,
    SERVER_MASKED
}

/**
 * Coordinates auth API calls with offline handling, idempotency keys,
 * encrypted session persistence, and strict release error masking.
 */
class AuthRepository(
    private val api: TelefamAuthApi,
    private val sessionStore: SecureSessionStore,
    private val networkMonitor: NetworkMonitor,
    private val singleFlightRefresh: () -> RefreshOutcome = { RefreshOutcome.TransientFailure },
    moshi: Moshi = Moshi.Builder().build()
) {
    private val errorAdapter = moshi.adapter(ApiErrorResponse::class.java)

    suspend fun sendOtp(phoneE164: String, countryIso: String): AuthResult<OtpSendResponse> {
        if (!networkMonitor.checkCurrentlyOnline()) {
            return AuthResult.Error(AuthErrorKind.NO_INTERNET)
        }
        return safeApiCall {
            api.sendOtp(
                idempotencyKey = UUID.randomUUID().toString(),
                request = OtpSendRequest(phoneE164 = phoneE164, countryIso = countryIso)
            )
        }
    }

    suspend fun verifyOtp(
        challengeId: String,
        phoneE164: String,
        code: String
    ): AuthResult<StoredSession> {
        if (!networkMonitor.checkCurrentlyOnline()) {
            return AuthResult.Error(AuthErrorKind.NO_INTERNET)
        }
        return when (val result = safeApiCall {
            api.verifyOtp(
                idempotencyKey = UUID.randomUUID().toString(),
                request = OtpVerifyRequest(
                    challengeId = challengeId,
                    phoneE164 = phoneE164,
                    code = code
                )
            )
        }) {
            is AuthResult.Success -> AuthResult.Success(persistSession(result.data))
            is AuthResult.Error -> result
        }
    }

    suspend fun authenticateWithGoogle(idToken: String, nonce: String): AuthResult<StoredSession> {
        if (!networkMonitor.checkCurrentlyOnline()) {
            return AuthResult.Error(AuthErrorKind.NO_INTERNET)
        }
        return when (val result = safeApiCall {
            api.authenticateWithGoogle(
                idempotencyKey = UUID.randomUUID().toString(),
                request = GoogleAuthRequest(idToken = idToken, nonce = nonce)
            )
        }) {
            is AuthResult.Success -> AuthResult.Success(persistSession(result.data))
            is AuthResult.Error -> result
        }
    }

    suspend fun refreshIfNeeded(): AuthResult<StoredSession?> {
        val current = sessionStore.currentSession() ?: return AuthResult.Success(null)
        val nowSec = System.currentTimeMillis() / 1000L
        if (current.accessExpiresAtEpochSec - nowSec > 120L) {
            return AuthResult.Success(current)
        }
        if (!networkMonitor.checkCurrentlyOnline()) {
            // Keep the user logged in while offline until connectivity returns.
            return AuthResult.Success(current)
        }
        return when (val outcome = withContext(Dispatchers.IO) { singleFlightRefresh() }) {
            is RefreshOutcome.Refreshed -> AuthResult.Success(outcome.session)
            RefreshOutcome.Revoked -> AuthResult.Error(AuthErrorKind.SESSION_EXPIRED)
            RefreshOutcome.NoSession -> AuthResult.Success(null)
            // Transient or offline failure preserves existing encrypted session.
            RefreshOutcome.TransientFailure -> AuthResult.Success(current)
        }
    }

    suspend fun fetchProfile(): AuthResult<UserSummaryDto> {
        if (!networkMonitor.checkCurrentlyOnline()) {
            return AuthResult.Error(AuthErrorKind.NO_INTERNET)
        }
        return safeApiCall { api.getProfile() }
    }

    suspend fun logout() {
        val current = sessionStore.currentSession()
        if (current != null && networkMonitor.checkCurrentlyOnline()) {
            runCatching { api.logout(LogoutRequest(refreshToken = current.refreshToken)) }
        }
        sessionStore.clearSession()
    }

    private fun persistSession(response: AuthSessionResponse): StoredSession {
        val expiresAt = (System.currentTimeMillis() / 1000L) + response.expiresInSeconds
        val stored = StoredSession(
            userId = response.user.userId,
            accessToken = response.accessToken,
            refreshToken = response.refreshToken,
            accessExpiresAtEpochSec = expiresAt,
            authProvider = response.user.authProvider,
            maskedIdentifier = response.user.maskedIdentifier,
            profileCompleted = response.user.profileCompleted
        )
        sessionStore.saveSession(stored)
        return stored
    }

    private suspend fun <T> safeApiCall(block: suspend () -> Response<T>): AuthResult<T> {
        return try {
            val response = block()
            if (response.isSuccessful) {
                val body = response.body()
                if (body != null) {
                    AuthResult.Success(body)
                } else {
                    AuthResult.Error(AuthErrorKind.SERVER_MASKED)
                }
            } else {
                mapHttpError(response)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            AuthResult.Error(AuthErrorKind.NO_INTERNET)
        } catch (_: Throwable) {
            // Never expose raw server, JSON, or runtime exception details to the UI.
            AuthResult.Error(AuthErrorKind.SERVER_MASKED)
        }
    }

    private fun <T> mapHttpError(response: Response<T>): AuthResult.Error {
        val parsed = runCatching {
            response.errorBody()?.string()?.let { errorAdapter.fromJson(it) }
        }.getOrNull()

        return when (response.code()) {
            400, 422 -> when (parsed?.errorCode) {
                "INVALID_PHONE" -> AuthResult.Error(AuthErrorKind.INVALID_PHONE)
                "INVALID_OTP", "OTP_EXPIRED", "OTP_ATTEMPTS_EXCEEDED" ->
                    AuthResult.Error(AuthErrorKind.INVALID_OTP)
                else -> AuthResult.Error(AuthErrorKind.SERVER_MASKED)
            }
            401, 403 -> AuthResult.Error(AuthErrorKind.SESSION_EXPIRED)
            429 -> AuthResult.Error(
                kind = AuthErrorKind.RATE_LIMITED,
                retryAfterSeconds = parsed?.retryAfterSeconds
                    ?: response.headers()["Retry-After"]?.toIntOrNull()
            )
            else -> AuthResult.Error(AuthErrorKind.SERVER_MASKED)
        }
    }
}
