package cz.tevuori.fuckscroll

import android.app.usage.UsageStatsManager
import android.content.Context
import java.util.Calendar

class UsageReader(context: Context) {
    private val usageStatsManager =
        context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager

    fun todayUsageMillis(packageNames: Set<String>, nowMillis: Long = System.currentTimeMillis()): Long {
        if (packageNames.isEmpty()) return 0L

        val startOfDay = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        return usageStatsManager
            .queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startOfDay, nowMillis)
            .asSequence()
            .filter { it.packageName in packageNames }
            .sumOf { it.totalTimeInForeground }
    }
}
