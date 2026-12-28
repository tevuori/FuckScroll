package cz.tevuori.fuckscroll

data class ForegroundEvent(
    val packageName: String,
    val className: String?,
    val type: Int,
    val timeMillis: Long,
)

/**
 * Sums foreground time from raw usage events clipped to [startMillis, endMillis].
 *
 * Daily `UsageStats` buckets are not aligned to local midnight, so they can still contain
 * yesterday's usage after midnight. Raw events give an exact per-day total.
 */
object ForegroundUsageCalculator {
    const val ACTIVITY_RESUMED = 1
    const val ACTIVITY_PAUSED = 2
    const val SCREEN_NON_INTERACTIVE = 16
    const val DEVICE_SHUTDOWN = 26

    fun totalMillis(
        events: List<ForegroundEvent>,
        packageNames: Set<String>,
        startMillis: Long,
        endMillis: Long,
    ): Long {
        if (endMillis <= startMillis) return 0L
        val openSince = HashMap<Pair<String, String?>, Long>()
        val seen = HashSet<Pair<String, String?>>()
        var total = 0L

        fun close(since: Long, at: Long) {
            total += (at.coerceIn(startMillis, endMillis) - since).coerceAtLeast(0L)
        }

        for (event in events.sortedBy { it.timeMillis }) {
            if (event.timeMillis > endMillis) break
            val key = event.packageName to event.className
            when (event.type) {
                ACTIVITY_RESUMED -> if (event.packageName in packageNames) {
                    seen.add(key)
                    openSince.putIfAbsent(key, event.timeMillis.coerceAtLeast(startMillis))
                }
                ACTIVITY_PAUSED -> if (event.packageName in packageNames) {
                    // A pause without a prior resume means the activity was already open at the start.
                    val since = openSince.remove(key) ?: if (seen.add(key)) startMillis else null
                    seen.add(key)
                    since?.let { close(it, event.timeMillis) }
                }
                SCREEN_NON_INTERACTIVE, DEVICE_SHUTDOWN -> {
                    openSince.values.forEach { close(it, event.timeMillis) }
                    openSince.clear()
                }
            }
        }
        openSince.values.forEach { close(it, endMillis) }
        return total
    }
}
