package com.telefam.forrum

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.squareup.moshi.Moshi
import com.telefam.forrum.data.auth.AuthErrorKind
import com.telefam.forrum.data.auth.AuthRepository
import com.telefam.forrum.data.auth.AuthResult
import com.telefam.forrum.data.network.NetworkMonitor
import com.telefam.forrum.data.network.RefreshOutcome
import com.telefam.forrum.data.network.TelefamAuthApi
import com.telefam.forrum.data.security.SecureSessionStore
import com.telefam.forrum.data.security.StoredSession
import com.telefam.forrum.data.security.TelefamKeystoreCipher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.lang.reflect.Proxy
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
class SessionRoutingAndRefreshTest {

    private fun fakeCipher() = object : TelefamKeystoreCipher("test_alias") {
        override fun encrypt(plaintext: String): String =
            Base64.getEncoder().encodeToString(plaintext.toByteArray(Charsets.UTF_8))

        override fun decrypt(payload: String): String? =
            runCatching { String(Base64.getDecoder().decode(payload), Charsets.UTF_8) }.getOrNull()

        override fun deleteKey() = Unit
    }

    private fun fakeApi(): TelefamAuthApi {
        return Proxy.newProxyInstance(
            TelefamAuthApi::class.java.classLoader,
            arrayOf(TelefamAuthApi::class.java)
        ) { _, _, _ -> throw AssertionError("Unexpected network call") } as TelefamAuthApi
    }

    @Test
    fun storedSessionDefaultsLegacyJsonProfileCompletedToFalseAndPreservesTrue() {
        val moshi = Moshi.Builder().build()
        val adapter = moshi.adapter(StoredSession::class.java)

        val legacyJson = """
            {"userId":"u1","accessToken":"a","refreshToken":"r","accessExpiresAtEpochSec":9999999999,"authProvider":"phone","maskedIdentifier":"+254***678"}
        """.trimIndent()
        val legacyParsed = adapter.fromJson(legacyJson)!!
        assertFalse(legacyParsed.profileCompleted)

        val completed = legacyParsed.copy(profileCompleted = true)
        val roundTripped = adapter.fromJson(adapter.toJson(completed))!!
        assertTrue(roundTripped.profileCompleted)
    }

    @Test
    fun refreshPreservesSessionOnTransientErrorAndRevokesOnlyOnExplicitRevocation() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = SecureSessionStore(context, cipher = fakeCipher())
        val expiredSession = StoredSession(
            userId = "u-sync",
            accessToken = "old-access",
            refreshToken = "old-refresh",
            accessExpiresAtEpochSec = 100L, // expired
            authProvider = "phone",
            maskedIdentifier = "+254***111",
            profileCompleted = true
        )
        store.saveSession(expiredSession)

        val onlineMonitor = object : NetworkMonitor(context) {
            override fun checkCurrentlyOnline(): Boolean = true
        }

        // Transient error keeps user signed in.
        val transientRepo = AuthRepository(
            api = fakeApi(),
            sessionStore = store,
            networkMonitor = onlineMonitor,
            singleFlightRefresh = { RefreshOutcome.TransientFailure }
        )
        val transientRes = transientRepo.refreshIfNeeded()
        assertTrue(transientRes is AuthResult.Success)
        assertEquals("u-sync", (transientRes as AuthResult.Success).data?.userId)

        // Fresh token skips refresh call completely.
        val freshSession = expiredSession.copy(accessExpiresAtEpochSec = (System.currentTimeMillis() / 1000L) + 3600L)
        store.saveSession(freshSession)
        var called = false
        val freshRepo = AuthRepository(
            api = fakeApi(),
            sessionStore = store,
            networkMonitor = onlineMonitor,
            singleFlightRefresh = {
                called = true
                RefreshOutcome.Revoked
            }
        )
        val freshRes = freshRepo.refreshIfNeeded()
        assertFalse(called)
        assertTrue(freshRes is AuthResult.Success)

        // Explicit server revocation surfaces SESSION_EXPIRED.
        store.saveSession(expiredSession)
        val revokedRepo = AuthRepository(
            api = fakeApi(),
            sessionStore = store,
            networkMonitor = onlineMonitor,
            singleFlightRefresh = {
                store.clearSession()
                RefreshOutcome.Revoked
            }
        )
        val revokedRes = revokedRepo.refreshIfNeeded()
        assertTrue(revokedRes is AuthResult.Error)
        assertEquals(AuthErrorKind.SESSION_EXPIRED, (revokedRes as AuthResult.Error).kind)
    }

    @Test
    fun offlineRefreshKeepsUserLoggedInWithoutCallingServer() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = SecureSessionStore(context, cipher = fakeCipher())
        val expiredSession = StoredSession(
            userId = "u-offline",
            accessToken = "old-access",
            refreshToken = "old-refresh",
            accessExpiresAtEpochSec = 10L,
            authProvider = "google",
            maskedIdentifier = "a***@gmail.com",
            profileCompleted = true
        )
        store.saveSession(expiredSession)

        val offlineMonitor = object : NetworkMonitor(context) {
            override fun checkCurrentlyOnline(): Boolean = false
        }

        var serverHit = false
        val repo = AuthRepository(
            api = fakeApi(),
            sessionStore = store,
            networkMonitor = offlineMonitor,
            singleFlightRefresh = {
                serverHit = true
                RefreshOutcome.Revoked
            }
        )

        val res = repo.refreshIfNeeded()
        assertFalse(serverHit)
        assertTrue(res is AuthResult.Success)
        assertTrue((res as AuthResult.Success).data?.profileCompleted == true)
    }
}
