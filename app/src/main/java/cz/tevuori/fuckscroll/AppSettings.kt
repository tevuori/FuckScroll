package cz.tevuori.fuckscroll

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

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

    companion object {
        const val DEFAULT_DAILY_LIMIT_MINUTES = 30
        const val MIN_DAILY_LIMIT_MINUTES = 1
        const val MAX_DAILY_LIMIT_MINUTES = 720

        private const val PREFERENCES_NAME = "fuckscroll_settings"
        private const val KEY_SELECTED_PACKAGES = "selected_packages"
        private const val KEY_DAILY_LIMIT_MINUTES = "daily_limit_minutes"
        private const val KEY_PASS_UNTIL_PREFIX = "pass_until_"
    }
}
