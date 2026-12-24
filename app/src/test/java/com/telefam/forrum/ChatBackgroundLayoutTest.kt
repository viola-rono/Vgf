package com.telefam.forrum

import com.telefam.forrum.ui.components.ChatBackgroundLayoutMath
import com.telefam.forrum.ui.components.ChatBackgroundMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatBackgroundLayoutTest {

    @Test
    fun selectsCropOnPortraitPhonesAndMirrorTileOnWideDisplays() {
        // Portrait phones (16:9, 19.5:9, 20:9, 21:9)
        assertEquals(ChatBackgroundMode.CROP_TO_FILL, ChatBackgroundLayoutMath.selectMode(1080f, 1920f))
        assertEquals(ChatBackgroundMode.CROP_TO_FILL, ChatBackgroundLayoutMath.selectMode(1080f, 2340f))
        assertEquals(ChatBackgroundMode.CROP_TO_FILL, ChatBackgroundLayoutMath.selectMode(1080f, 2400f))
        assertEquals(ChatBackgroundMode.CROP_TO_FILL, ChatBackgroundLayoutMath.selectMode(1080f, 2520f))

        // Foldable square / inner display, iPad 4:3, tablets, landscape
        assertEquals(ChatBackgroundMode.MIRROR_TILE, ChatBackgroundLayoutMath.selectMode(1800f, 2160f))
        assertEquals(ChatBackgroundMode.MIRROR_TILE, ChatBackgroundLayoutMath.selectMode(1536f, 2048f))
        assertEquals(ChatBackgroundMode.MIRROR_TILE, ChatBackgroundLayoutMath.selectMode(2560f, 1600f))
        assertEquals(ChatBackgroundMode.MIRROR_TILE, ChatBackgroundLayoutMath.selectMode(2400f, 1080f))

        // Safe fallback on degenerate dimensions
        assertEquals(ChatBackgroundMode.CROP_TO_FILL, ChatBackgroundLayoutMath.selectMode(0f, 1920f))
        assertEquals(ChatBackgroundMode.CROP_TO_FILL, ChatBackgroundLayoutMath.selectMode(1080f, 0f))
    }

    @Test
    fun cropAndTileScalesPreserveCoverageAndBoundedDensity() {
        val crop = ChatBackgroundLayoutMath.cropScale(841, 1870, 1080f, 2400f)
        assertTrue(crop * 841f >= 1080f - 0.5f)
        assertTrue(crop * 1870f >= 2400f - 0.5f)

        val tile = ChatBackgroundLayoutMath.tileScale(841, 2560f, 2f)
        val expectedWidth = ChatBackgroundLayoutMath.REFERENCE_TILE_WIDTH_DP * 2f
        assertEquals(expectedWidth, tile * 841f, 0.5f)
    }

    @Test
    fun scrimAlphaRespectsThemeAndHighContrast() {
        assertEquals(0.12f, ChatBackgroundLayoutMath.scrimAlpha(isDarkTheme = false, highContrast = false), 0.0001f)
        assertEquals(0.16f, ChatBackgroundLayoutMath.scrimAlpha(isDarkTheme = true, highContrast = false), 0.0001f)
        assertEquals(0.22f, ChatBackgroundLayoutMath.scrimAlpha(isDarkTheme = false, highContrast = true), 0.0001f)
        assertEquals(0.26f, ChatBackgroundLayoutMath.scrimAlpha(isDarkTheme = true, highContrast = true), 0.0001f)
    }
}
