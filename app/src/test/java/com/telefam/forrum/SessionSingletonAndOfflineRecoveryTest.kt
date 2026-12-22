package com.telefam.forrum

import android.content.Context
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.telefam.forrum.data.security.SecureSessionStore
import com.telefam.forrum.data.security.StoredSession
import com.telefam.forrum.data.security.TelefamKeystoreCipher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SessionSingletonAndOfflineRecoveryTest {

    private class FakeCipher : TelefamKeystoreCipher() {
        override fun encrypt(plaintext: String): String =
            Base64.encodeToString(plaintext.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

        override fun decrypt(payload: String): String? = runCatching {
            String(Base64.decode(payload, Base64.NO_WRAP), Charsets.UTF_8)
        }.getOrNull()

        override fun deleteKey() = Unit
    }

    @Test
    fun getInstanceReturnsSharedSingletonAcrossAppComponents() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val first = SecureSessionStore.getInstance(context)
        val second = SecureSessionStore.getInstance(context)
        assertSame(first, second)
    }

    @Test
    fun reloadFromDiskSyncsRotatedRefreshTokenFromAnotherStoreInstance() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storeA = SecureSessionStore(context, cipher = FakeCipher())
        val storeB = SecureSessionStore(context, cipher = FakeCipher())

        val initial = StoredSession(
            userId = "user-123",
            accessToken = "access-1",
            refreshToken = "refresh-1",
            accessExpiresAtEpochSec = 1_900_000_000L,
            authProvider = "phone",
            maskedIdentifier = "+254****123",
            profileCompleted = true
        )
        storeA.saveSession(initial)
        assertEquals("refresh-1", storeB.reloadFromDisk()?.refreshToken)

        // Simulate background worker rotating the token.
        val rotated = initial.copy(accessToken = "access-2", refreshToken = "refresh-2")
        storeB.saveSession(rotated)

        // Foreground reload must pick up the rotated token rather than replaying refresh-1.
        assertEquals("refresh-2", storeA.reloadFromDisk()?.refreshToken)
        assertEquals("refresh-2", storeA.currentSession()?.refreshToken)

        storeA.clearSession()
        assertNull(storeB.reloadFromDisk())
    }

    @Test
    fun saveSessionDoesNotCrashWhenKeystoreThrows() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val brokenCipher = object : TelefamKeystoreCipher() {
            override fun encrypt(plaintext: String): String {
                throw IllegalStateException("Keystore invalidated")
            }
            override fun decrypt(payload: String): String? = null
            override fun deleteKey() = Unit
        }
        val store = SecureSessionStore(context, cipher = brokenCipher)
        val session = StoredSession(
            userId = "user-999",
            accessToken = "access-tmp",
            refreshToken = "refresh-tmp",
            accessExpiresAtEpochSec = 1_900_000_000L,
            authProvider = "google",
            maskedIdentifier = "a***@example.com",
            profileCompleted = false
        )
        store.saveSession(session)
        assertEquals("user-999", store.currentSession()?.userId)
    }
}
