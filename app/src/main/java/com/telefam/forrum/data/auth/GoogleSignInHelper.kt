package com.telefam.forrum.data.auth

import android.content.Context
import android.util.Base64
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.BuildConfig
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import java.security.SecureRandom

sealed interface GoogleSignInResult {
    data class Success(val idToken: String, val nonce: String) : GoogleSignInResult
    data object Cancelled : GoogleSignInResult
    data object Unavailable : GoogleSignInResult
    data object NotConfigured : GoogleSignInResult
    data object Failed : GoogleSignInResult
}

/**
 * Integrates Jetpack Credential Manager with cryptographic nonce generation.
 * The returned Google ID token must always be verified server-side by Ktor.
 */
class GoogleSignInHelper(private val webClientId: String = BuildConfig.GOOGLE_WEB_CLIENT_ID) {

    suspend fun requestIdToken(activityContext: Context): GoogleSignInResult {
        if (webClientId.isBlank()) {
            return GoogleSignInResult.NotConfigured
        }

        val nonce = generateSecureNonce()
        return try {
            val credentialManager = CredentialManager.create(activityContext)
            val option = GetSignInWithGoogleOption.Builder(webClientId)
                .setNonce(nonce)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(option)
                .build()

            val response = credentialManager.getCredential(
                request = request,
                context = activityContext
            )
            val credential = response.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleToken = GoogleIdTokenCredential.createFrom(credential.data)
                GoogleSignInResult.Success(idToken = googleToken.idToken, nonce = nonce)
            } else {
                GoogleSignInResult.Failed
            }
        } catch (_: GetCredentialCancellationException) {
            GoogleSignInResult.Cancelled
        } catch (_: NoCredentialException) {
            GoogleSignInResult.Unavailable
        } catch (_: Throwable) {
            GoogleSignInResult.Failed
        }
    }

    private fun generateSecureNonce(): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }
}
