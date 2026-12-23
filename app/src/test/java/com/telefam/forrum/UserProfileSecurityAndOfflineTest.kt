package com.telefam.forrum

import android.content.Context
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.telefam.forrum.data.profile.PendingSocialSafetyMutation
import com.telefam.forrum.data.profile.UserProfileLocalStore
import com.telefam.forrum.data.profile.UserProfileRoute
import com.telefam.forrum.data.profile.UserProfileValidator
import com.telefam.forrum.data.profile.VisitedUserProfile
import com.telefam.forrum.data.security.TelefamKeystoreCipher
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UserProfileSecurityAndOfflineTest {

    private class FakeCipher(var failDecrypt: Boolean = false) : TelefamKeystoreCipher() {
        override fun encrypt(plaintext: String): String =
            Base64.encodeToString(plaintext.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

        override fun decrypt(payload: String): String? {
            if (failDecrypt) return null
            return runCatching {
                String(Base64.decode(payload, Base64.NO_WRAP), Charsets.UTF_8)
            }.getOrNull()
        }

        override fun deleteKey() = Unit
    }

    @Test
    fun validatorSanitizesNicknameDetailsAndUsernames() {
        val rawNick = "  \u202E<script>  Collins   Rono\u0000\u2066  " + "x".repeat(60)
        val cleanNick = UserProfileValidator.sanitizeNickname(rawNick)
        assertFalse(cleanNick.contains('<'))
        assertFalse(cleanNick.contains('>'))
        assertFalse(cleanNick.contains('\u202E'))
        assertFalse(cleanNick.contains('\u0000'))
        assertFalse(cleanNick.contains('\u2066'))
        assertTrue(cleanNick.length <= UserProfileValidator.MAX_NICKNAME_LENGTH)
        assertTrue(cleanNick.startsWith("script Collins Rono"))

        val longDetails = "Line 1\r\nLine 2\u0007\u202E " + "a".repeat(600)
        val cleanDetails = UserProfileValidator.sanitizeReportDetails(longDetails)
        assertTrue(cleanDetails.startsWith("Line 1\nLine 2 "))
        assertFalse(cleanDetails.contains('\u0007'))
        assertFalse(cleanDetails.contains('\u202E'))
        assertEquals(UserProfileValidator.MAX_REPORT_DETAILS_LENGTH, cleanDetails.length)

        assertTrue(UserProfileValidator.isValidUsername("@Collins_Rono.1"))
        assertFalse(UserProfileValidator.isValidUsername("ab"))
        assertFalse(UserProfileValidator.isValidUsername("bad user!"))
        assertFalse(UserProfileValidator.isValidUsername("../admin"))

        assertEquals("0", UserProfileValidator.formatCompactCount(-5))
        assertEquals("999", UserProfileValidator.formatCompactCount(999))
        assertEquals("1K", UserProfileValidator.formatCompactCount(1_000))
        assertEquals("1.5K", UserProfileValidator.formatCompactCount(1_500))
        assertEquals("12K", UserProfileValidator.formatCompactCount(12_340))
        assertEquals("2M", UserProfileValidator.formatCompactCount(2_000_000))
        assertEquals("2.4M", UserProfileValidator.formatCompactCount(2_400_000))
    }

    @Test
    fun routeGuardPreventsSelfAndDuplicateLoops() {
        val stack = listOf(
            UserProfileRoute(userId = "u-1", username = "amina"),
            UserProfileRoute(userId = "u-2", username = "brian")
        )

        assertFalse(
            UserProfileValidator.shouldPushRoute(
                currentStack = stack,
                ownerUserId = "owner-1",
                ownerUsername = "owner_handle",
                candidate = UserProfileRoute(userId = "owner-1", username = "other")
            )
        )
        assertFalse(
            UserProfileValidator.shouldPushRoute(
                currentStack = stack,
                ownerUserId = "owner-1",
                ownerUsername = "owner_handle",
                candidate = UserProfileRoute(username = "OWNER_HANDLE")
            )
        )
        assertFalse(
            UserProfileValidator.shouldPushRoute(
                currentStack = stack,
                ownerUserId = "owner-1",
                ownerUsername = "owner_handle",
                candidate = UserProfileRoute(userId = "u-2", username = "brian")
            )
        )
        assertTrue(
            UserProfileValidator.shouldPushRoute(
                currentStack = stack,
                ownerUserId = "owner-1",
                ownerUsername = "owner_handle",
                candidate = UserProfileRoute(userId = "u-3", username = "collins")
            )
        )
    }

    @Test
    fun localStoreEnforcesLruCapOwnerIsolationAndDecryptFailureRecovery() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cipher = FakeCipher()
        val store = UserProfileLocalStore(context, cipher = cipher)
        store.clearAll()

        val total = UserProfileLocalStore.MAX_CACHED_PROFILES + 5
        for (i in 1..total) {
            val uid = "user-$i"
            val blobKey = "avatar_$uid.jpg"
            assertTrue(store.saveEncryptedBlob("owner-a", blobKey, byteArrayOf(1, 2, i.toByte())))
            store.upsertProfile(
                "owner-a",
                VisitedUserProfile(
                    userId = uid,
                    displayName = "User $i",
                    username = "user_$i",
                    localAvatarBlobKey = blobKey
                )
            )
            // Keep monotonic timestamps so LRU eviction order is deterministic.
            Thread.sleep(2)
        }

        val retained = store.readPayload("owner-a")?.profiles.orEmpty()
        assertEquals(UserProfileLocalStore.MAX_CACHED_PROFILES, retained.size)
        assertNull(store.getProfile("owner-a", "user-1"))
        assertNull(store.readEncryptedBlob("owner-a", "avatar_user-1.jpg"))
        assertNotNull(store.getProfile("owner-a", "user-$total"))
        assertNotNull(store.getProfileByUsername("owner-a", "@USER_$total"))

        // Partitioned strictly by ownerUserId
        assertNull(store.getProfile("owner-b", "user-$total"))

        // Reject path traversal blob keys
        assertFalse(store.saveEncryptedBlob("owner-a", "../evil.jpg", byteArrayOf(9, 9)))
        assertNull(store.readEncryptedBlob("owner-a", "../evil.jpg"))

        // Valid encrypted blob round-trip
        val payload = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        assertTrue(store.saveEncryptedBlob("owner-a", "bg_valid.jpg", payload))
        assertArrayEquals(payload, store.readEncryptedBlob("owner-a", "bg_valid.jpg"))

        // Corrupted/unreadable cipher state safely clears entry instead of throwing
        cipher.failDecrypt = true
        assertNull(store.readPayload("owner-a"))
        cipher.failDecrypt = false
        assertNull(store.readPayload("owner-a"))
    }

    @Test
    fun pendingSocialSafetyOutboxDeduplicatesByTargetAndCategory() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = UserProfileLocalStore(context, cipher = FakeCipher())
        store.clearAll()

        store.enqueueMutation(
            "owner-a",
            PendingSocialSafetyMutation("n1", "t-1", PendingSocialSafetyMutation.TYPE_NICKNAME_SET, "First", 10L)
        )
        store.enqueueMutation(
            "owner-a",
            PendingSocialSafetyMutation("n2", "t-1", PendingSocialSafetyMutation.TYPE_NICKNAME_CLEAR, "", 20L)
        )
        store.enqueueMutation(
            "owner-a",
            PendingSocialSafetyMutation("b1", "t-1", PendingSocialSafetyMutation.TYPE_BLOCK, "", 30L)
        )
        store.enqueueMutation(
            "owner-a",
            PendingSocialSafetyMutation("b2", "t-1", PendingSocialSafetyMutation.TYPE_UNBLOCK, "", 40L)
        )

        val pending = store.pendingMutations("owner-a")
        assertEquals(2, pending.size)
        assertEquals(setOf("n2", "b2"), pending.map { it.id }.toSet())

        store.clearUser("owner-a")
        assertTrue(store.pendingMutations("owner-a").isEmpty())
    }

    @Test
    fun visitedProfileNicknameAndProfileLinkBehavior() {
        val base = VisitedUserProfile(
            userId = "u-10",
            displayName = "Collins Rono",
            username = "collins.rono",
            nickname = "Bestie"
        )
        assertEquals("Bestie", base.effectiveDisplayName)
        assertEquals("B", base.initialLetter)
        assertEquals("https://telefam.app/@collins.rono", base.profileLink())

        val cleared = base.copy(nickname = "   ")
        assertEquals("Collins Rono", cleared.effectiveDisplayName)
        assertEquals("C", cleared.initialLetter)

        val invalidHandle = base.copy(username = "invalid handle!")
        assertNull(invalidHandle.profileLink())
    }
}
