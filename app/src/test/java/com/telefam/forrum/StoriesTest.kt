package com.telefam.forrum

import com.telefam.forrum.data.stories.StoryCatalog
import com.telefam.forrum.data.stories.StoryFeedRanker
import com.telefam.forrum.data.stories.StoryGroupModel
import com.telefam.forrum.data.stories.StoryItemModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoriesTest {

    private fun sampleItem(
        id: String,
        storyId: String = "s1",
        sortOrder: Int = 0,
        mediaKind: String = "PHOTO",
        width: Int = 1080,
        height: Int = 1350,
        durationMs: Long = 5_000L,
        trimStartMs: Long = 0L,
        trimEndMs: Long = 0L,
        isViewed: Boolean = false
    ) = StoryItemModel(
        id = id,
        storyId = storyId,
        sortOrder = sortOrder,
        mediaKind = mediaKind,
        naturalWidth = width,
        naturalHeight = height,
        durationMs = durationMs,
        trimStartMs = trimStartMs,
        trimEndMs = trimEndMs,
        isViewed = isViewed
    )

    private fun sampleGroup(
        storyId: String,
        ownerId: String,
        isOwner: Boolean = false,
        isMutualFriend: Boolean = false,
        isFollowing: Boolean = false,
        createdAt: Long = 100L,
        items: List<StoryItemModel>
    ) = StoryGroupModel(
        storyId = storyId,
        ownerId = ownerId,
        ownerDisplayName = ownerId,
        ownerUsername = ownerId,
        isOwner = isOwner,
        isMutualFriend = isMutualFriend,
        isFollowing = isFollowing,
        visibility = "PUBLIC",
        expiresHours = 24,
        status = "ACTIVE",
        aiLabeled = false,
        createdAtEpochMs = createdAt,
        expiresAtEpochMs = createdAt + 86_400_000L,
        allViewed = items.all { it.isViewed },
        firstUnseenIndex = items.indexOfFirst { !it.isViewed }.takeIf { it >= 0 } ?: 0,
        items = items
    )

    @Test
    fun `owner card always ranks first and seen non-owner stories leave primary home rail`() {
        val publicUnseen = sampleGroup("pub", "u1", createdAt = 500L, items = listOf(sampleItem("i1", "pub")))
        val followingUnseen = sampleGroup("fol", "u2", isFollowing = true, createdAt = 300L, items = listOf(sampleItem("i2", "fol")))
        val friendUnseen = sampleGroup("fr", "u3", isMutualFriend = true, isFollowing = true, createdAt = 100L, items = listOf(sampleItem("i3", "fr")))
        val friendSeen = sampleGroup("seen", "u4", isMutualFriend = true, isFollowing = true, createdAt = 999L, items = listOf(sampleItem("i4", "seen", isViewed = true)))
        val owner = sampleGroup("me", "owner", isOwner = true, createdAt = 50L, items = listOf(sampleItem("i0", "me", isViewed = true)))

        val ranked = StoryFeedRanker.rankForHome(
            listOf(publicUnseen, friendSeen, followingUnseen, owner, friendUnseen),
            includeSeen = false
        )

        assertEquals(listOf("me", "fr", "fol", "pub"), ranked.map { it.storyId })
    }

    @Test
    fun `previewItem and nextUnseenStartIndex advance to next unseen slide`() {
        val group = sampleGroup(
            storyId = "multi",
            ownerId = "u9",
            items = listOf(
                sampleItem("a", sortOrder = 0, isViewed = true),
                sampleItem("b", sortOrder = 1, isViewed = false),
                sampleItem("c", sortOrder = 2, isViewed = false)
            )
        )

        assertEquals("b", group.previewItem?.id)
        assertEquals(1, group.nextUnseenStartIndex)
        assertTrue(group.hasUnseen)

        val fullyViewed = group.copy(items = group.items.map { it.copy(isViewed = true) })
        assertFalse(fullyViewed.hasUnseen)
        assertEquals("a", fullyViewed.previewItem?.id)
        assertEquals(0, fullyViewed.nextUnseenStartIndex)
    }

    @Test
    fun `catalog enforces expiration options 10 text backgrounds and overlay scale bounds`() {
        assertEquals(listOf(6, 12, 24), StoryCatalog.EXPIRATION_HOURS_OPTIONS)
        assertEquals(10, StoryCatalog.TEXT_BACKGROUNDS.size)
        assertEquals("crimson", StoryCatalog.TEXT_BACKGROUNDS.first().id)
        assertEquals(10, StoryCatalog.MAX_PHOTOS)
        assertEquals(StoryCatalog.MIN_OVERLAY_SCALE, StoryCatalog.clampOverlayScale(0.1f))
        assertEquals(StoryCatalog.MAX_OVERLAY_SCALE, StoryCatalog.clampOverlayScale(9.5f))
        assertEquals(1.4f, StoryCatalog.clampOverlayScale(1.4f))
    }

    @Test
    fun `https link validation accepts only https URLs with hosts`() {
        assertTrue(StoryCatalog.isValidHttpsLink("https://telefam.app/stories"))
        assertFalse(StoryCatalog.isValidHttpsLink("http://telefam.app/insecure"))
        assertFalse(StoryCatalog.isValidHttpsLink("javascript:alert(1)"))
        assertFalse(StoryCatalog.isValidHttpsLink("not-a-url"))
        assertFalse(StoryCatalog.isValidHttpsLink(""))
    }

    @Test
    fun `item aspect ratio and playback duration clamp to natural bounds`() {
        val landscape = sampleItem("l", width = 1920, height = 1080)
        assertEquals(1920f / 1080f, landscape.aspectRatio, 0.01f)

        val extremeTall = sampleItem("t", width = 100, height = 1000)
        assertEquals(0.42f, extremeTall.aspectRatio, 0.001f)

        val longVideo = sampleItem(
            "v",
            mediaKind = "VIDEO",
            durationMs = 300_000L,
            trimStartMs = 0L,
            trimEndMs = 240_000L
        )
        assertEquals(120_000L, longVideo.effectivePlaybackDurationMs)

        val trimmedVideo = sampleItem(
            "vt",
            mediaKind = "VIDEO",
            durationMs = 60_000L,
            trimStartMs = 10_000L,
            trimEndMs = 28_000L
        )
        assertEquals(18_000L, trimmedVideo.effectivePlaybackDurationMs)
    }

    @Test
    fun `moderation warning and removal expose plain language notices without risk score`() {
        val passed = sampleGroup("p1", "u1", isOwner = true, items = listOf(sampleItem("ip1")))
        assertFalse(passed.isFlagged)
        assertFalse(passed.isRemovedByModeration)
        assertFalse(passed.hasModerationWarning)

        val flagged = passed.copy(
            storyId = "f1",
            moderationStatus = "FLAGGED",
            moderationReason = "Flagged for possible violations",
            moderationCategories = listOf("violence")
        )
        assertTrue(flagged.isFlagged)
        assertFalse(flagged.isRemovedByModeration)
        assertTrue(flagged.hasModerationWarning)
        assertEquals("Content warning", flagged.plainModerationTitle)
        assertEquals("Flagged for possible violations", flagged.plainModerationNotice)

        val removedVideo = passed.copy(
            storyId = "r1",
            moderationStatus = "REJECTED",
            moderationReason = null,
            moderationCategories = listOf("violence/graphic"),
            appealStatus = "PENDING",
            items = listOf(sampleItem("rv1", "r1", mediaKind = "VIDEO"))
        )
        assertFalse(removedVideo.isFlagged)
        assertTrue(removedVideo.isRemovedByModeration)
        assertTrue(removedVideo.hasModerationWarning)
        assertEquals("Video removed", removedVideo.plainModerationTitle)
        assertEquals("Video removed because of violations", removedVideo.plainModerationNotice)
        assertEquals("PENDING", removedVideo.appealStatus)
    }

    @Test
    fun `optimistic local owner story ranks first while uploading and keeps video thumbnail null`() {
        val other = sampleGroup("other", "u2", isMutualFriend = true, createdAt = 999L, items = listOf(sampleItem("io", "other")))
        val optimisticVideo = sampleGroup(
            storyId = "local_tag1",
            ownerId = "owner",
            isOwner = true,
            createdAt = 100L,
            items = listOf(sampleItem("local_tag1_0", "local_tag1", mediaKind = "VIDEO"))
        ).copy(isLocalOptimistic = true, status = "UPLOADING")

        val ranked = StoryFeedRanker.rankForHome(listOf(other, optimisticVideo), includeSeen = false)
        assertEquals("local_tag1", ranked.first().storyId)
        assertTrue(ranked.first().isLocalOptimistic)
        assertEquals(null, ranked.first().previewItem?.thumbnailUrl)
    }
}
