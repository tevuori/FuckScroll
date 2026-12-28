package cz.tevuori.fuckscroll

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import java.time.LocalDate

class AppSettings(context: Context) {
    private val preferences: SharedPreferences =
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun selectedPackages(): Set<String> =
        preferences.getStringSet(KEY_SELECTED_PACKAGES, emptySet())?.toSet() ?: emptySet()

    fun setPackageSelected(packageName: String, selected: Boolean) {
        val selectedPackages = selectedPackages().toMutableSet()
        if (selected) {
            selectedPackages.add(packageName)
        } else {
            selectedPackages.remove(packageName)
        }
        preferences.edit { putStringSet(KEY_SELECTED_PACKAGES, selectedPackages) }
    }

    fun dailyLimitMinutes(): Int =
        preferences.getInt(KEY_DAILY_LIMIT_MINUTES, DEFAULT_DAILY_LIMIT_MINUTES)

    fun setDailyLimitMinutes(minutes: Int) {
        preferences.edit {
            putInt(KEY_DAILY_LIMIT_MINUTES, minutes.coerceIn(MIN_DAILY_LIMIT_MINUTES, MAX_DAILY_LIMIT_MINUTES))
        }
    }

    fun passUntilMillis(packageName: String): Long =
        preferences.getLong("$KEY_PASS_UNTIL_PREFIX$packageName", 0L)

    fun grantPass(packageName: String, untilMillis: Long) {
        preferences.edit { putLong("$KEY_PASS_UNTIL_PREFIX$packageName", untilMillis) }
    }

    fun negotiationStats(today: String = todayKey()): NegotiationStats {
        if (preferences.getString(KEY_STATS_DAY, null) != today) return NegotiationStats()
        return NegotiationStats(
            attempts = preferences.getInt(KEY_STATS_ATTEMPTS, 0),
            grants = preferences.getInt(KEY_STATS_GRANTS, 0),
            extraMinutes = preferences.getInt(KEY_STATS_EXTRA_MINUTES, 0),
            reasons = preferences.getStringSet(KEY_STATS_REASONS, emptySet())?.toSet() ?: emptySet(),
            log = preferences.getString(KEY_STATS_LOG, "").orEmpty().lines().filter { it.isNotBlank() },
        )
    }

    fun recordAttempt() {
        val stats = negotiationStats()
        saveStats(stats.copy(attempts = stats.attempts + 1))
    }

    fun recordGrant(minutes: Int, normalizedReason: String?, logEntry: String) {
        val stats = negotiationStats()
        saveStats(
            stats.copy(
                grants = stats.grants + 1,
                extraMinutes = stats.extraMinutes + minutes,
                reasons = stats.reasons + listOfNotNull(normalizedReason),
                log = stats.log + logEntry.replace('\n', ' '),
            ),
        )
    }

    private fun saveStats(stats: NegotiationStats) {
        preferences.edit {
            putString(KEY_STATS_DAY, todayKey())
            putInt(KEY_STATS_ATTEMPTS, stats.attempts)
            putInt(KEY_STATS_GRANTS, stats.grants)
            putInt(KEY_STATS_EXTRA_MINUTES, stats.extraMinutes)
            putStringSet(KEY_STATS_REASONS, stats.reasons)
            putString(KEY_STATS_LOG, stats.log.joinToString("\n"))
        }
    }

    companion object {
        fun todayKey(): String = LocalDate.now().toString()

        const val DEFAULT_DAILY_LIMIT_MINUTES = 30
        const val MIN_DAILY_LIMIT_MINUTES = 1
        const val MAX_DAILY_LIMIT_MINUTES = 720

        private const val PREFERENCES_NAME = "fuckscroll_settings"
        private const val KEY_SELECTED_PACKAGES = "selected_packages"
        private const val KEY_DAILY_LIMIT_MINUTES = "daily_limit_minutes"
        private const val KEY_PASS_UNTIL_PREFIX = "pass_until_"
        private const val KEY_STATS_DAY = "negotiation_day"
        private const val KEY_STATS_ATTEMPTS = "negotiation_attempts"
        private const val KEY_STATS_GRANTS = "negotiation_grants"
        private const val KEY_STATS_EXTRA_MINUTES = "negotiation_extra_minutes"
        private const val KEY_STATS_REASONS = "negotiation_reasons"
        private const val KEY_STATS_LOG = "negotiation_log"
    }
}

data class NegotiationStats(
    val attempts: Int = 0,
    val grants: Int = 0,
    val extraMinutes: Int = 0,
    val reasons: Set<String> = emptySet(),
    val log: List<String> = emptyList(),
)
