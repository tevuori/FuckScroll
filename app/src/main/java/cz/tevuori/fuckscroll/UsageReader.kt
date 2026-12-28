package cz.tevuori.fuckscroll

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import java.util.Calendar

class UsageReader(context: Context) {
    private val usageStatsManager =
        context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager

    fun todayUsageMillis(packageNames: Set<String>, nowMillis: Long = System.currentTimeMillis()): Long {
        if (packageNames.isEmpty()) return 0L

        val startOfDay = startOfDayMillis(nowMillis)
        val events = mutableListOf<ForegroundEvent>()
        val usageEvents = usageStatsManager.queryEvents(startOfDay, nowMillis)
        val event = UsageEvents.Event()
        while (usageEvents.hasNextEvent()) {
            usageEvents.getNextEvent(event)
            val packageName = event.packageName ?: continue
            if (packageName !in packageNames && event.eventType !in DEVICE_EVENTS) continue
            events += ForegroundEvent(packageName, event.className, event.eventType, event.timeStamp)
        }
        return ForegroundUsageCalculator.totalMillis(events, packageNames, startOfDay, nowMillis)
    }

    companion object {
        private val DEVICE_EVENTS = setOf(
            ForegroundUsageCalculator.SCREEN_NON_INTERACTIVE,
            ForegroundUsageCalculator.DEVICE_SHUTDOWN,
        )

        fun startOfDayMillis(nowMillis: Long): Long = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}
