package com.telefam.forrum.data.push

import android.content.Context
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.telefam.forrum.data.network.TelefamApiClient
import com.telefam.forrum.data.security.SecureSessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Safely manages FCM device token registration and revocation.
 * Degrades cleanly when google-services.json is not yet present on the build.
 */
object PushTokenRegistrar {

    suspend fun registerCurrentTokenIfAvailable(context: Context) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val sessionStore = SecureSessionStore.getInstance(appCtx)
        if (sessionStore.reloadFromDisk() == null) return@withContext
        val isFirebaseInitialized = runCatching { FirebaseApp.getApps(appCtx).isNotEmpty() }.getOrDefault(false)
        if (!isFirebaseInitialized) return@withContext

        runCatching {
            FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                if (token.isNullOrBlank()) return@addOnSuccessListener
                Thread {
                    runCatching {
                        val api = TelefamApiClient(sessionStore).pushApi
                        kotlinx.coroutines.runBlocking {
                            api.registerToken(
                                RegisterPushTokenWireRequest(
                                    platform = "android",
                                    token = token,
                                    sandbox = false,
                                    appVersion = BuildConfig.VERSION_NAME
                                )
                            )
                        }
                    }
                }.start()
            }
        }
    }

    suspend fun uploadToken(context: Context, token: String) = withContext(Dispatchers.IO) {
        if (token.length !in 32..4096) return@withContext
        val appCtx = context.applicationContext
        val sessionStore = SecureSessionStore.getInstance(appCtx)
        if (sessionStore.reloadFromDisk() == null) return@withContext
        runCatching {
            TelefamApiClient(sessionStore).pushApi.registerToken(
                RegisterPushTokenWireRequest(
                    platform = "android",
                    token = token,
                    sandbox = false,
                    appVersion = BuildConfig.VERSION_NAME
                )
            )
        }
    }

    suspend fun revokeCurrentToken(context: Context) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val sessionStore = SecureSessionStore.getInstance(appCtx)
        if (sessionStore.currentSession() == null) return@withContext
        runCatching {
            TelefamApiClient(sessionStore).pushApi.revokeToken()
        }
    }
}
