package com.telefam.forrum

import androidx.compose.ui.graphics.Color
import com.telefam.forrum.ui.theme.ChatThemeId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatThemeTest {

    @Test
    fun fromStorageKey_resolvesKnownThemesAndFallsBackToClassic() {
        assertEquals(ChatThemeId.CLASSIC, ChatThemeId.fromStorageKey("classic"))
        assertEquals(ChatThemeId.EMBER, ChatThemeId.fromStorageKey("EMBER"))
        assertEquals(ChatThemeId.ROSE, ChatThemeId.fromStorageKey("rose"))
        assertEquals(ChatThemeId.AURORA, ChatThemeId.fromStorageKey("aurora"))
        assertEquals(ChatThemeId.CLASSIC, ChatThemeId.fromStorageKey(null))
        assertEquals(ChatThemeId.CLASSIC, ChatThemeId.fromStorageKey("unknown_theme"))
    }

    @Test
    fun eachThemeHasFourDistinctStopsAndAdaptsLightAndDark() {
        ChatThemeId.entries.forEach { theme ->
            val light = theme.colors(isDark = false)
            val dark = theme.colors(isDark = true)
            assertEquals(4, light.scrollStops.size)
            assertEquals(4, dark.scrollStops.size)
            assertNotEquals("Light/dark incoming surface should adapt for $theme", light.incomingSurface, dark.incomingSurface)
            assertNotEquals("Light/dark incoming text should adapt for $theme", light.incomingText, dark.incomingText)
        }

        val accents = ChatThemeId.entries.map { it.colors(isDark = true).accent }.toSet()
        assertEquals(ChatThemeId.entries.size, accents.size)
    }

    @Test
    fun darkHueInvertAppliesOnlyToAuroraInDarkMode() {
        ChatThemeId.entries.forEach { theme ->
            assertFalse("$theme light must not hue-invert", theme.needsDarkHueInvert(isDark = false))
            if (theme == ChatThemeId.AURORA) {
                assertTrue("Aurora dark must use hue-preserving inversion", theme.needsDarkHueInvert(isDark = true))
            } else {
                assertFalse("$theme dark must use dedicated dark bitmap", theme.needsDarkHueInvert(isDark = true))
            }
        }
    }

    @Test
    fun scrollColorClampsAndInterpolatesAcrossStops() {
        val emberDark = ChatThemeId.EMBER.colors(isDark = true)
        assertEquals(emberDark.scrollStops.first(), emberDark.scrollColor(-0.5f))
        assertEquals(emberDark.scrollStops.first(), emberDark.scrollColor(0f))
        assertEquals(emberDark.scrollStops.last(), emberDark.scrollColor(1f))
        assertEquals(emberDark.scrollStops.last(), emberDark.scrollColor(1.7f))

        val mid = emberDark.scrollColor(0.5f)
        assertTrue(mid != Color.Transparent)
        assertNotEquals(emberDark.scrollStops.first(), mid)
        assertNotEquals(emberDark.scrollStops.last(), mid)
    }
}
