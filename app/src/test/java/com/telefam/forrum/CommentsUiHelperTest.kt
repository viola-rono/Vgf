package com.telefam.forrum

import com.telefam.forrum.data.comments.CommentItemDto
import com.telefam.forrum.data.comments.CommentUiItem
import com.telefam.forrum.data.comments.CommentsUiHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentsUiHelperTest {

    private fun sampleComment(
        id: String,
        authorId: String = "u1",
        isFollowing: Boolean = false,
        isPinned: Boolean = false,
        previewReplies: List<CommentItemDto> = emptyList()
    ) = CommentItemDto(
        id = id,
        postId = "p1",
        authorUserId = authorId,
        authorDisplayName = "User",
        authorUsername = "user",
        isFollowingAuthor = isFollowing,
        isPinned = isPinned,
        previewReplies = previewReplies
    )

    @Test
    fun formatRelativeTime_formatsCompactUnits() {
        val now = 1_000_000_000L
        assertEquals("now", CommentsUiHelper.formatRelativeTime(now - 10_000L, now))
        assertEquals("5m", CommentsUiHelper.formatRelativeTime(now - 5 * 60_000L, now))
        assertEquals("2h", CommentsUiHelper.formatRelativeTime(now - 2 * 3_600_000L, now))
        assertEquals("3d", CommentsUiHelper.formatRelativeTime(now - 3 * 86_400_000L, now))
    }

    @Test
    fun isLongComment_detectsCharAndLineThresholds() {
        assertFalse(CommentsUiHelper.isLongComment("Short comment"))
        assertTrue(CommentsUiHelper.isLongComment("a".repeat(CommentsUiHelper.LONG_COMMENT_CHAR_LIMIT + 1)))
        assertTrue(CommentsUiHelper.isLongComment("1\n2\n3\n4\n5"))
    }

    @Test
    fun applyFollowUpdate_updatesRootsAndNestedReplies() {
        val list = listOf(
            CommentUiItem(
                dto = sampleComment(
                    id = "c1",
                    authorId = "alice",
                    isFollowing = false,
                    previewReplies = listOf(sampleComment(id = "r1", authorId = "alice", isFollowing = false))
                )
            )
        )
        val updated = CommentsUiHelper.applyFollowUpdate(list, "alice", true)
        assertTrue(updated.first().dto.isFollowingAuthor)
        assertTrue(updated.first().dto.previewReplies.first().isFollowingAuthor)
    }

    @Test
    fun applyPinSwap_keepsExactlyOnePinAtTop() {
        val list = listOf(
            CommentUiItem(dto = sampleComment(id = "c1", isPinned = true)),
            CommentUiItem(dto = sampleComment(id = "c2", isPinned = false))
        )
        val swapped = CommentsUiHelper.applyPinSwap(list, "c2", pinned = true)
        assertEquals("c2", swapped.first().dto.id)
        assertTrue(swapped.first().dto.isPinned)
        assertFalse(swapped.last().dto.isPinned)
    }

    @Test
    fun removeCommentCascade_removesParentOrNestedReply() {
        val list = listOf(
            CommentUiItem(
                dto = sampleComment(
                    id = "c1",
                    previewReplies = listOf(
                        sampleComment(id = "r1"),
                        sampleComment(id = "r2")
                    )
                )
            )
        )
        val afterReplyDel = CommentsUiHelper.removeCommentCascade(list, "r1")
        assertEquals(1, afterReplyDel.first().dto.previewReplies.size)
        val afterRootDel = CommentsUiHelper.removeCommentCascade(afterReplyDel, "c1")
        assertTrue(afterRootDel.isEmpty())
    }
}
