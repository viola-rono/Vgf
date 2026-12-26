package com.telefam.forrum.data.network

import com.example.BuildConfig
import com.squareup.moshi.Moshi
import com.telefam.forrum.data.security.SecureSessionStore
import com.telefam.forrum.data.security.StoredSession
import okhttp3.Authenticator
import okhttp3.CertificatePinner
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.net.URI
import java.util.concurrent.TimeUnit

sealed interface RefreshOutcome {
    data class Refreshed(val session: StoredSession) : RefreshOutcome
    data object Revoked : RefreshOutcome
    data object TransientFailure : RefreshOutcome
    data object NoSession : RefreshOutcome
}

/**
 * Hardened Retrofit/OkHttp client enforcing TLS, optional SPKI certificate pinning,
 * zero-leakage headers, and process-wide single-flight rotating refresh token authentication.
 */
class TelefamApiClient(
    private val sessionStore: SecureSessionStore,
    private val baseUrl: String = sanitizeBaseUrl(BuildConfig.TELEFAM_API_BASE_URL),
    private val moshi: Moshi = Moshi.Builder().build()
) {
    val apiBaseUrl: String get() = baseUrl
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val refreshRequestAdapter = moshi.adapter(RefreshTokenRequest::class.java)
    private val authSessionAdapter = moshi.adapter(AuthSessionResponse::class.java)

    private val authHeadersInterceptor = Interceptor { chain ->
        val original = chain.request()
        val path = original.url.encodedPath
        val isPublicAuthCall = path.endsWith("/otp/send") ||
            path.endsWith("/otp/verify") ||
            path.endsWith("/google") ||
            path.endsWith("/apple") ||
            path.endsWith("/token/refresh") ||
            path.endsWith("/logout")

        val builder = original.newBuilder()
            .header("Accept", "application/json")
            .header("X-Client-Platform", "android")
            .header("X-App-Version", BuildConfig.VERSION_NAME)
            .header("X-Device-Id", sessionStore.getOrCreateDeviceId())

        if (!isPublicAuthCall) {
            val token = sessionStore.currentSession()?.accessToken
            if (!token.isNullOrBlank()) {
                builder.header("Authorization", "Bearer $token")
            }
        }
        chain.proceed(builder.build())
    }

    private val refreshClient: OkHttpClient by lazy {
        buildBaseClient(includeAuthenticator = false)
    }

    private val tokenAuthenticator = Authenticator { _: Route?, response: Response ->
        if (responseCount(response) >= 2) return@Authenticator null
        val path = response.request.url.encodedPath
        if (path.endsWith("/token/refresh") ||
            path.endsWith("/otp/send") ||
            path.endsWith("/otp/verify") ||
            path.endsWith("/google") ||
            path.endsWith("/apple") ||
            path.endsWith("/logout")
        ) {
            return@Authenticator null
        }

        val failedToken = response.request.header("Authorization")?.removePrefix("Bearer ")?.trim()
        synchronized(processRefreshLock) {
            val latest = sessionStore.reloadFromDisk() ?: return@Authenticator null
            if (!failedToken.isNullOrBlank() && latest.accessToken != failedToken) {
                return@Authenticator response.request.newBuilder()
                    .header("Authorization", "Bearer ${latest.accessToken}")
                    .build()
            }

            val outcome = performBlockingRefreshLocked(latest.refreshToken)
            val refreshed = (outcome as? RefreshOutcome.Refreshed)?.session ?: return@Authenticator null
            return@Authenticator response.request.newBuilder()
                .header("Authorization", "Bearer ${refreshed.accessToken}")
                .build()
        }
    }

    val authApi: TelefamAuthApi by lazy {
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(buildBaseClient(includeAuthenticator = true))
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(TelefamAuthApi::class.java)
    }

    val chatApi: com.telefam.forrum.data.chat.TelefamChatApi by lazy {
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(buildBaseClient(includeAuthenticator = true))
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(com.telefam.forrum.data.chat.TelefamChatApi::class.java)
    }

    val pushApi: com.telefam.forrum.data.push.TelefamPushApi by lazy {
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(buildBaseClient(includeAuthenticator = true))
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(com.telefam.forrum.data.push.TelefamPushApi::class.java)
    }

    val storyApi: com.telefam.forrum.data.stories.TelefamStoryApi by lazy {
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(buildBaseClient(includeAuthenticator = true))
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(com.telefam.forrum.data.stories.TelefamStoryApi::class.java)
    }

    val postApi: com.telefam.forrum.data.posts.TelefamPostApi by lazy {
        val postClient = buildBaseClient(includeAuthenticator = true)
            .newBuilder()
            .writeTimeout(120, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(postClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(com.telefam.forrum.data.posts.TelefamPostApi::class.java)
    }

    val reelsApi: com.telefam.forrum.data.reels.TelefamReelsApi by lazy {
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(buildBaseClient(includeAuthenticator = true))
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(com.telefam.forrum.data.reels.TelefamReelsApi::class.java)
    }

    val commentsApi: com.telefam.forrum.data.comments.TelefamCommentsApi by lazy {
        val commentsClient = buildBaseClient(includeAuthenticator = true)
            .newBuilder()
            .writeTimeout(60, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(commentsClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(com.telefam.forrum.data.comments.TelefamCommentsApi::class.java)
    }

    fun currentAccessToken(): String? = sessionStore.currentSession()?.accessToken

    fun createWebSocketClient(): OkHttpClient =
        buildBaseClient(includeAuthenticator = false)
            .newBuilder()
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(25, TimeUnit.SECONDS)
            .build()

    private fun buildBaseClient(includeAuthenticator: Boolean): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .addInterceptor(authHeadersInterceptor)

        val certPin = BuildConfig.TELEFAM_CERT_PIN_SHA256.trim()
        val host = runCatching { URI(baseUrl).host }.getOrNull()
        if (certPin.startsWith("sha256/") && !host.isNullOrBlank()) {
            val pinner = CertificatePinner.Builder()
                .add(host, certPin)
                .build()
            builder.certificatePinner(pinner)
        }

        if (includeAuthenticator) {
            builder.authenticator(tokenAuthenticator)
        }

        return builder.build()
    }

    /**
     * Single-flight token refresh safe to invoke from UI, reconnect listeners, and WorkManager.
     * Re-checks token expiry inside the lock so concurrent callers never replay a rotated token.
     */
    fun refreshSessionIfNeededBlocking(minRemainingSeconds: Long = 120L): RefreshOutcome {
        synchronized(processRefreshLock) {
            val current = sessionStore.reloadFromDisk() ?: return RefreshOutcome.NoSession
            val nowSec = System.currentTimeMillis() / 1000L
            if (current.accessExpiresAtEpochSec - nowSec > minRemainingSeconds) {
                return RefreshOutcome.Refreshed(current)
            }
            return performBlockingRefreshLocked(current.refreshToken)
        }
    }

    private fun performBlockingRefreshLocked(refreshToken: String): RefreshOutcome {
        return try {
            val payload = refreshRequestAdapter.toJson(RefreshTokenRequest(refreshToken))
            val req = Request.Builder()
                .url("${baseUrl}v1/auth/token/refresh")
                .post(payload.toRequestBody(jsonMediaType))
                .header("Accept", "application/json")
                .header("X-Client-Platform", "android")
                .header("X-App-Version", BuildConfig.VERSION_NAME)
                .header("X-Device-Id", sessionStore.getOrCreateDeviceId())
                .build()

            refreshClient.newCall(req).execute().use { res ->
                when {
                    res.isSuccessful -> {
                        val body = res.body?.string() ?: return RefreshOutcome.TransientFailure
                        val parsed = authSessionAdapter.fromJson(body) ?: return RefreshOutcome.TransientFailure
                        val expiresAt = (System.currentTimeMillis() / 1000L) + parsed.expiresInSeconds
                        val newSession = StoredSession(
                            userId = parsed.user.userId,
                            accessToken = parsed.accessToken,
                            refreshToken = parsed.refreshToken,
                            accessExpiresAtEpochSec = expiresAt,
                            authProvider = parsed.user.authProvider,
                            maskedIdentifier = parsed.user.maskedIdentifier,
                            profileCompleted = parsed.user.profileCompleted
                        )
                        sessionStore.saveSession(newSession)
                        RefreshOutcome.Refreshed(newSession)
                    }
                    res.code == 401 || res.code == 403 -> {
                        // Refresh token explicitly revoked or reused on server; clear session.
                        sessionStore.clearSession()
                        RefreshOutcome.Revoked
                    }
                    else -> RefreshOutcome.TransientFailure
                }
            }
        } catch (_: Throwable) {
            // Preserve local session when offline or facing transient errors.
            RefreshOutcome.TransientFailure
        }
    }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }

    companion object {
        // Shared across OkHttp Authenticator, ViewModel, and WorkManager in the same process.
        private val processRefreshLock = Any()

        fun sanitizeBaseUrl(raw: String): String {
            val trimmed = raw.trim().ifEmpty { "https://api.telefam.app" }
            val withScheme = if (!trimmed.startsWith("https://") && !trimmed.startsWith("http://")) {
                "https://$trimmed"
            } else {
                trimmed
            }
            val safe = if (!BuildConfig.DEBUG && withScheme.startsWith("http://")) {
                withScheme.replaceFirst("http://", "https://")
            } else {
                withScheme
            }
            return if (safe.endsWith("/")) safe else "$safe/"
        }
    }
}
