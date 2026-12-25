package cz.tevuori.fuckscroll

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusPolicyTest {
    @Test
    fun doesNotBlockBeforeLimit() {
        assertFalse(FocusPolicy.shouldBlock(599_999L, 600_000L, 0L, 100L))
    }

    @Test
    fun blocksAtLimitWithoutPass() {
        assertTrue(FocusPolicy.shouldBlock(600_000L, 600_000L, 0L, 100L))
    }

    @Test
    fun activePassTemporarilyOverridesLimit() {
        assertFalse(FocusPolicy.shouldBlock(900_000L, 600_000L, 200L, 100L))
        assertTrue(FocusPolicy.shouldBlock(900_000L, 600_000L, 100L, 100L))
    }

    @Test
    fun nonPositiveLimitNeverBlocks() {
        assertFalse(FocusPolicy.shouldBlock(900_000L, 0L, 0L, 100L))
    }
}
