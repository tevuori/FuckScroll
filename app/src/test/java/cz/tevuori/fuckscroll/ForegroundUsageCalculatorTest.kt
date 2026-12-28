package cz.tevuori.fuckscroll

import cz.tevuori.fuckscroll.ForegroundUsageCalculator.ACTIVITY_PAUSED
import cz.tevuori.fuckscroll.ForegroundUsageCalculator.ACTIVITY_RESUMED
import cz.tevuori.fuckscroll.ForegroundUsageCalculator.SCREEN_NON_INTERACTIVE
import org.junit.Assert.assertEquals
import org.junit.Test

class ForegroundUsageCalculatorTest {
    private val apps = setOf("app")

    private fun event(type: Int, time: Long, pkg: String = "app", cls: String = "Main") =
        ForegroundEvent(pkg, cls, type, time)

    @Test
    fun sumsResumePausePairs() {
        val events = listOf(
            event(ACTIVITY_RESUMED, 1_000), event(ACTIVITY_PAUSED, 3_000),
            event(ACTIVITY_RESUMED, 5_000), event(ACTIVITY_PAUSED, 6_000),
        )
        assertEquals(3_000L, ForegroundUsageCalculator.totalMillis(events, apps, 0, 10_000))
    }

    @Test
    fun ignoresUnselectedPackages() {
        val events = listOf(event(ACTIVITY_RESUMED, 1_000, pkg = "other"), event(ACTIVITY_PAUSED, 3_000, pkg = "other"))
        assertEquals(0L, ForegroundUsageCalculator.totalMillis(events, apps, 0, 10_000))
    }

    @Test
    fun sessionOpenAcrossMidnightCountsOnlyFromStartOfDay() {
        val events = listOf(event(ACTIVITY_PAUSED, 2_000))
        assertEquals(1_000L, ForegroundUsageCalculator.totalMillis(events, apps, 1_000, 10_000))
    }

    @Test
    fun noEventsAfterMidnightMeansZero() {
        assertEquals(0L, ForegroundUsageCalculator.totalMillis(emptyList(), apps, 1_000, 10_000))
    }

    @Test
    fun openSessionCountsUntilNow() {
        val events = listOf(event(ACTIVITY_RESUMED, 4_000))
        assertEquals(6_000L, ForegroundUsageCalculator.totalMillis(events, apps, 0, 10_000))
    }

    @Test
    fun screenOffClosesSessions() {
        val events = listOf(
            event(ACTIVITY_RESUMED, 1_000),
            event(SCREEN_NON_INTERACTIVE, 2_000, pkg = "android", cls = ""),
            event(ACTIVITY_PAUSED, 2_100),
        )
        assertEquals(1_000L, ForegroundUsageCalculator.totalMillis(events, apps, 0, 10_000))
    }
}
