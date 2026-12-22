package com.telefam.forrum

import android.content.Context
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.telefam.forrum.data.contacts.ContactUser
import com.telefam.forrum.data.contacts.ContactsLocalStore
import com.telefam.forrum.data.contacts.ContactsRepository
import com.telefam.forrum.data.contacts.ContactsSort
import com.telefam.forrum.data.contacts.ContactsTab
import com.telefam.forrum.data.contacts.ContactsUrlSecurity
import com.telefam.forrum.data.contacts.FollowAction
import com.telefam.forrum.data.contacts.PendingFollowMutation
import com.telefam.forrum.data.contacts.RelationshipState
import com.telefam.forrum.data.security.TelefamKeystoreCipher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ContactsOfflineAndSecurityTest {

    private class FakeCipher : TelefamKeystoreCipher() {
        override fun encrypt(plaintext: String): String =
            Base64.encodeToString(plaintext.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

        override fun decrypt(payload: String): String? = runCatching {
            String(Base64.decode(payload, Base64.NO_WRAP), Charsets.UTF_8)
        }.getOrNull()

        override fun deleteKey() = Unit
    }

    @Test
    fun signedAvatarUrlSecurityBlocksUnsafeSchemesAndInternalHosts() {
        assertTrue(ContactsUrlSecurity.isSafeAvatarUrl("https://api.telefam.app/v1/profile/avatar/abc.jpg?exp=9999999999&sig=xyz"))
        assertFalse(ContactsUrlSecurity.isSafeAvatarUrl("http://api.telefam.app/avatar.jpg", allowHttpInDebug = false))
        assertFalse(ContactsUrlSecurity.isSafeAvatarUrl("javascript:alert(1)"))
        assertFalse(ContactsUrlSecurity.isSafeAvatarUrl("file:///etc/passwd"))
        assertFalse(ContactsUrlSecurity.isSafeAvatarUrl("https://localhost/avatar.jpg"))
        assertFalse(ContactsUrlSecurity.isSafeAvatarUrl("https://127.0.0.1/avatar.jpg"))
        assertFalse(ContactsUrlSecurity.isSafeAvatarUrl("https://169.254.169.254/latest/meta-data"))
        assertFalse(ContactsUrlSecurity.isSafeAvatarUrl("https://10.0.0.5/avatar.jpg"))
        assertFalse(ContactsUrlSecurity.isSafeAvatarUrl("https://192.168.1.1/avatar.jpg"))
        assertFalse(ContactsUrlSecurity.isSafeAvatarUrl("https://172.16.4.2/avatar.jpg"))
        assertFalse(ContactsUrlSecurity.isSafeAvatarUrl("https://0.0.0.0/avatar.jpg"))
        assertFalse(ContactsUrlSecurity.isSafeAvatarUrl("https://[::1]/avatar.jpg"))
        assertTrue(ContactsUrlSecurity.isSafeAvatarUrl("https://172.32.0.1/avatar.jpg"))
    }

    @Test
    fun expiredSignedAvatarUrlFallsBackSafelyToNull() {
        val now = 1_750_000_000L
        val valid = ContactUser(
            userId = "u1",
            displayName = "Alex",
            username = "alex",
            avatarUrl = "https://api.telefam.app/v1/profile/avatar/11111111-1111-1111-1111-111111111111.jpg?exp=${now + 300}&sig=abc",
            avatarExpiresAtEpochSec = now + 300
        )
        val expired = valid.copy(avatarExpiresAtEpochSec = now - 10)
        assertNotNull(valid.usableSignedAvatarUrl(nowEpochSec = now))
        assertNull(expired.usableSignedAvatarUrl(nowEpochSec = now))
    }

    @Test
    fun relationshipOptimisticTransitionsMatchFollowBackAndFriendsFlow() {
        assertEquals(FollowAction.FOLLOW, RelationshipState.NONE.nextAction())
        assertEquals(RelationshipState.FOLLOWING, RelationshipState.NONE.applyOptimistic(FollowAction.FOLLOW))
        assertEquals(FollowAction.FOLLOW, RelationshipState.FOLLOW_BACK.nextAction())
        assertEquals(RelationshipState.FRIENDS, RelationshipState.FOLLOW_BACK.applyOptimistic(FollowAction.FOLLOW))
        assertEquals(FollowAction.UNFOLLOW, RelationshipState.FRIENDS.nextAction())
        assertEquals(RelationshipState.FOLLOW_BACK, RelationshipState.FRIENDS.applyOptimistic(FollowAction.UNFOLLOW))
        assertEquals(RelationshipState.NONE, RelationshipState.FOLLOWING.applyOptimistic(FollowAction.UNFOLLOW))
    }

    @Test
    fun contactsLocalStoreIsolatesUsersAndDeduplicatesOutboxMutations() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ContactsLocalStore(context, cipher = FakeCipher())
        store.clearAll()

        val uA = ContactUser("target-1", "Amina", "amina", relationship = "follow_back", isNearby = true)
        store.saveUsers("owner-a", listOf(uA))

        assertEquals(1, store.read("owner-a")?.items?.size)
        assertNull(store.read("owner-b"))

        store.enqueueFollowMutation(
            ownerUserId = "owner-a",
            mutation = PendingFollowMutation("idem-1", "target-1", "follow", 100L),
            optimisticRelationship = RelationshipState.FRIENDS
        )
        store.enqueueFollowMutation(
            ownerUserId = "owner-a",
            mutation = PendingFollowMutation("idem-2", "target-1", "unfollow", 200L),
            optimisticRelationship = RelationshipState.FOLLOW_BACK
        )

        val pending = store.pendingMutations("owner-a")
        assertEquals(1, pending.size)
        assertEquals("idem-2", pending.first().idempotencyKey)
        assertEquals("follow_back", store.read("owner-a")?.items?.first()?.relationship)

        store.removePendingMutation("owner-a", "idem-2", RelationshipState.FRIENDS, "target-1")
        assertTrue(store.pendingMutations("owner-a").isEmpty())
        assertEquals("friends", store.read("owner-a")?.items?.first()?.relationship)
    }

    @Test
    fun localFilterAndSortRespectsTabsSearchPrefixAndNearbyPriority() {
        val items = listOf(
            ContactUser("1", "Zara", "zara_dev", relationship = "none", isNearby = false),
            ContactUser("2", "Brian", "brian_ke", relationship = "follow_back", isNearby = true),
            ContactUser("3", "Amara", "amara", relationship = "friends", isNearby = false),
            ContactUser("4", "David", "david", relationship = "following", isNearby = true)
        )

        assertEquals(listOf("2", "3"), ContactsRepository.filterAndSortLocally(items, ContactsTab.FOLLOWERS, ContactsSort.DEFAULT, "").map { it.userId })
        assertEquals(listOf("3", "4"), ContactsRepository.filterAndSortLocally(items, ContactsTab.FOLLOWING, ContactsSort.DEFAULT, "").map { it.userId })
        assertTrue(ContactsRepository.filterAndSortLocally(items, ContactsTab.GROUPS, ContactsSort.DEFAULT, "").isEmpty())
        assertEquals(listOf("2"), ContactsRepository.filterAndSortLocally(items, ContactsTab.ALL, ContactsSort.DEFAULT, "@brian").map { it.userId })
        assertEquals(listOf("2", "4", "3", "1"), ContactsRepository.filterAndSortLocally(items, ContactsTab.ALL, ContactsSort.NEARBY, "").map { it.userId })
        assertEquals(listOf("3", "2", "4", "1"), ContactsRepository.filterAndSortLocally(items, ContactsTab.ALL, ContactsSort.NAME, "").map { it.userId })
    }
}
