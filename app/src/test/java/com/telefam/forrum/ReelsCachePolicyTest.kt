package com.telefam.forrum

import com.telefam.forrum.data.reels.ReelsCachePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReelsCachePolicyTest {

    @Test
    fun computeAdaptiveBudgetBytes_clampsTo100MbWhenUnknownOrLowSpace() {
        assertEquals(ReelsCachePolicy.MIN_CACHE_BYTES, ReelsCachePolicy.computeAdaptiveBudgetBytes(0L))
        assertEquals(ReelsCachePolicy.MIN_CACHE_BYTES, ReelsCachePolicy.computeAdaptiveBudgetBytes(-1024L))
        // 500 MB free -> 5% is 25 MB, clamped up to 100 MB floor
        assertEquals(
            ReelsCachePolicy.MIN_CACHE_BYTES,
            ReelsCachePolicy.computeAdaptiveBudgetBytes(500L * 1024L * 1024L)
        )
    }

    @Test
    fun computeAdaptiveBudgetBytes_scalesProportionallyInMiddleRange() {
        val threeGb = 3L * 1024L * 1024L * 1024L
        val expected = (threeGb * 0.05).toLong()
        assertEquals(expected, ReelsCachePolicy.computeAdaptiveBudgetBytes(threeGb))
    }

    @Test
    fun computeAdaptiveBudgetBytes_clampsTo250MbWhenHighSpace() {
        val twentyGb = 20L * 1024L * 1024L * 1024L
        assertEquals(
            ReelsCachePolicy.MAX_CACHE_BYTES,
            ReelsCachePolicy.computeAdaptiveBudgetBytes(twentyGb)
        )
    }

    @Test
    fun formatCompactCount_formatsThousandsAndMillionsCleanly() {
        assertEquals("0", ReelsCachePolicy.formatCompactCount(-5L))
        assertEquals("0", ReelsCachePolicy.formatCompactCount(0L))
        assertEquals("213", ReelsCachePolicy.formatCompactCount(213L))
        assertEquals("1K", ReelsCachePolicy.formatCompactCount(1_000L))
        assertEquals("4.7K", ReelsCachePolicy.formatCompactCount(4_700L))
        assertEquals("32K", ReelsCachePolicy.formatCompactCount(32_000L))
        assertEquals("1M", ReelsCachePolicy.formatCompactCount(1_000_000L))
        assertEquals("1.3M", ReelsCachePolicy.formatCompactCount(1_250_000L))
    }

    @Test
    fun selectPreloadSlice_returnsNextFiveWindowWithinBounds() {
        assertTrue(ReelsCachePolicy.selectPreloadSlice(totalSize = 0, currentIndex = 0).isEmpty())
        assertEquals(1..5, ReelsCachePolicy.selectPreloadSlice(totalSize = 10, currentIndex = 0))
        assertEquals(8..9, ReelsCachePolicy.selectPreloadSlice(totalSize = 10, currentIndex = 7))
        assertTrue(ReelsCachePolicy.selectPreloadSlice(totalSize = 10, currentIndex = 9).isEmpty())
        assertTrue(ReelsCachePolicy.selectPreloadSlice(totalSize = 10, currentIndex = 12).isEmpty())
    }
}
