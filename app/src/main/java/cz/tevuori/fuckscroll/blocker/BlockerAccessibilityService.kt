package cz.tevuori.fuckscroll.blocker

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import cz.tevuori.fuckscroll.AppSettings
import cz.tevuori.fuckscroll.FocusPolicy
import cz.tevuori.fuckscroll.UsageReader

class BlockerAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var settings: AppSettings
    private lateinit var usageReader: UsageReader
    private var foregroundPackage: String? = null
    private var lastLaunchElapsed = 0L

    private val monitorForeground = object : Runnable {
        override fun run() {
            evaluateForeground()
            if (foregroundPackage in settings.selectedPackages()) {
                handler.postDelayed(this, CHECK_INTERVAL_MILLIS)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        settings = AppSettings(this)
        usageReader = UsageReader(this)
        serviceInfo = serviceInfo.apply {
            eventTypes =
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOWS_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            packageNames = null
            notificationTimeout = 150L
        }
        handler.removeCallbacks(monitorForeground)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!::settings.isInitialized) return
        val packageName = event?.packageName?.toString() ?: return
        // Notification shade, heads-up notifications, system dialogs, the keyboard and the Check In
        // screen itself sit on top of the current app without leaving it, so they are ignored.
        if (isTransientOverlay(packageName)) return
        foregroundPackage = packageName
        handler.removeCallbacks(monitorForeground)
        if (packageName in settings.selectedPackages()) {
            handler.post(monitorForeground)
        } else {
            evaluateForeground()
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        handler.removeCallbacks(monitorForeground)
        CheckInActivity.dismiss()
        super.onDestroy()
    }

    private fun isTransientOverlay(packageName: String): Boolean {
        if (packageName == this.packageName || packageName in SYSTEM_OVERLAY_PACKAGES) return true
        if (packageName in settings.selectedPackages()) return false
        val inputMethods = (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).enabledInputMethodList
        return inputMethods.any { it.packageName == packageName }
    }

    private fun evaluateForeground() {
        if (!::settings.isInitialized || !::usageReader.isInitialized) return
        val selectedPackages = settings.selectedPackages()
        val activePackage = foregroundPackage
        if (activePackage == null || activePackage !in selectedPackages) {
            CheckInActivity.dismiss()
            return
        }

        val usageMillis = usageReader.todayUsageMillis(selectedPackages)
        val limitMillis = settings.dailyLimitMinutes() * 60_000L
        if (
            FocusPolicy.shouldBlock(
                usedMillis = usageMillis,
                limitMillis = limitMillis,
                passUntilMillis = settings.passUntilMillis(activePackage),
                nowMillis = System.currentTimeMillis(),
            )
        ) {
            showCheckIn(activePackage)
        } else {
            CheckInActivity.dismiss()
        }
    }

    private fun showCheckIn(activePackage: String) {
        if (CheckInActivity.activePackage == activePackage) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastLaunchElapsed < RELAUNCH_GUARD_MILLIS) return
        lastLaunchElapsed = now
        startActivity(
            Intent(this, CheckInActivity::class.java)
                .putExtra(CheckInActivity.EXTRA_PACKAGE, activePackage)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION,
                ),
        )
    }

    companion object {
        private const val CHECK_INTERVAL_MILLIS = 5_000L
        private const val RELAUNCH_GUARD_MILLIS = 1_500L
        private val SYSTEM_OVERLAY_PACKAGES = setOf("com.android.systemui", "android")
    }
}
