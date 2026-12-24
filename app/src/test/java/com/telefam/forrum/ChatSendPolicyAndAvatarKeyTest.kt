package com.telefam.forrum

import com.telefam.forrum.data.chat.ChatSendOutcome
import com.telefam.forrum.data.chat.ChatSendPolicy
import com.telefam.forrum.data.profile.OwnerProfileLocalStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatSendPolicyAndAvatarKeyTest {

    @Test
    fun transientHttpErrorsQueueBeforeFailing() {
        assertEquals(ChatSendOutcome.QUEUE_OFFLINE, ChatSendPolicy.classifyHttpStatus(429, 1))
        assertEquals(ChatSendOutcome.QUEUE_OFFLINE, ChatSendPolicy.classifyHttpStatus(503, 2))
        assertEquals(ChatSendOutcome.FAIL_PERMANENT, ChatSendPolicy.classifyHttpStatus(503, 3))
    }

    @Test
    fun nonRetryableErrorsFailImmediately() {
        assertEquals(ChatSendOutcome.FAIL_PERMANENT, ChatSendPolicy.classifyHttpStatus(400, 1))
        assertEquals(ChatSendOutcome.FAIL_PERMANENT, ChatSendPolicy.classifyHttpStatus(403, 1))
        assertEquals(ChatSendOutcome.FAIL_PERMANENT, ChatSendPolicy.classifyHttpStatus(404, 1))
        assertEquals(ChatSendOutcome.FAIL_PERMANENT, ChatSendPolicy.classifyHttpStatus(500, 1))
    }

    @Test
    fun missingRecipientKeysRetryOnceThenFail() {
        assertEquals(ChatSendOutcome.QUEUE_OFFLINE, ChatSendPolicy.classifyMissingRecipientKeys(1))
        assertEquals(ChatSendOutcome.FAIL_PERMANENT, ChatSendPolicy.classifyMissingRecipientKeys(2))
    }

    @Test
    fun avatarObjectKeyIgnoresSignedQueryAndDetectsNewAvatar() {
        val urlA1 = "https://api.example.com/v1/profile/avatar/11111111-1111-1111-1111-111111111111.jpg?exp=100&sig=abc"
        val urlA2 = "https://api.example.com/v1/profile/avatar/11111111-1111-1111-1111-111111111111.jpg?exp=200&sig=def"
        val urlB = "https://api.example.com/v1/profile/avatar/22222222-2222-2222-2222-222222222222.jpg?exp=200&sig=ghi"

        assertEquals(
            OwnerProfileLocalStore.avatarObjectKey(urlA1),
            OwnerProfileLocalStore.avatarObjectKey(urlA2)
        )
        assertNotEquals(
            OwnerProfileLocalStore.avatarObjectKey(urlA1),
            OwnerProfileLocalStore.avatarObjectKey(urlB)
        )
        assertNull(OwnerProfileLocalStore.avatarObjectKey(null))
        assertNull(OwnerProfileLocalStore.avatarObjectKey(""))
    }
}
