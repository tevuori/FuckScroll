package cz.tevuori.fuckscroll.blocker

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import cz.tevuori.fuckscroll.AppSettings
import cz.tevuori.fuckscroll.FocusPolicy
import cz.tevuori.fuckscroll.R
import cz.tevuori.fuckscroll.UsageReader

class BlockerAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var settings: AppSettings
    private lateinit var usageReader: UsageReader
    private var windowManager: WindowManager? = null
    private var blockerView: View? = null
    private var foregroundPackage: String? = null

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
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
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
        val packageName = event?.packageName?.toString() ?: return
        if (packageName == this.packageName) return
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
        removeBlocker()
        super.onDestroy()
    }

    private fun evaluateForeground() {
        if (!::settings.isInitialized || !::usageReader.isInitialized) return
        val selectedPackages = settings.selectedPackages()
        val activePackage = foregroundPackage
        if (activePackage == null || activePackage !in selectedPackages) {
            removeBlocker()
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
            showBlocker()
        } else {
            removeBlocker()
        }
    }

    @Suppress("DEPRECATION")
    private fun showBlocker() {
        if (blockerView != null) return
        val context = this
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(36), dp(28), dp(36))
            background = GradientDrawable().apply {
                setColor(Color.rgb(13, 20, 32))
            }
        }

        content.addView(TextView(context).apply {
            text = getString(R.string.check_in_label)
            setTextColor(Color.rgb(151, 185, 255))
            textSize = 14f
            letterSpacing = 0.12f
            gravity = Gravity.CENTER
        }, matchWidth())

        content.addView(TextView(context).apply {
            text = getString(R.string.check_in_question)
            setTextColor(Color.WHITE)
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, dp(8))
        }, matchWidth())

        content.addView(TextView(context).apply {
            text = getString(R.string.check_in_message)
            setTextColor(Color.rgb(196, 205, 220))
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(18))
        }, matchWidth())

        val reason = EditText(context).apply {
            hint = getString(R.string.check_in_reason_hint)
            setHintTextColor(Color.rgb(150, 160, 177))
            setTextColor(Color.WHITE)
            textSize = 16f
            minLines = 2
            maxLines = 4
            gravity = Gravity.TOP
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = roundedBackground(Color.rgb(29, 39, 55), 12)
        }
        content.addView(reason, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply {
            bottomMargin = dp(18)
        })

        content.addView(Button(context).apply {
            text = getString(R.string.check_in_hold)
            setOnClickListener {
                removeBlocker()
                performGlobalAction(GLOBAL_ACTION_HOME)
            }
        }, matchWidth())

        content.addView(Button(context).apply {
            text = getString(R.string.check_in_pass)
            setOnClickListener {
                val activePackage = foregroundPackage ?: return@setOnClickListener
                settings.grantPass(activePackage, System.currentTimeMillis() + PASS_DURATION_MILLIS)
                removeBlocker()
            }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply {
            topMargin = dp(8)
        })

        blockerView = content
        try {
            windowManager?.addView(content, WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.CENTER
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            })
        } catch (error: WindowManager.BadTokenException) {
            blockerView = null
            Log.w(TAG, "Unable to display the Check In overlay", error)
        }
    }

    private fun removeBlocker() {
        val view = blockerView ?: return
        blockerView = null
        try {
            windowManager?.removeView(view)
        } catch (error: IllegalArgumentException) {
            Log.w(TAG, "Check In overlay was already detached", error)
        }
    }

    private fun roundedBackground(color: Int, radiusDp: Int) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
        }

    private fun matchWidth() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT,
    )

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val TAG = "FuckScrollBlocker"
        private const val CHECK_INTERVAL_MILLIS = 5_000L
        private const val PASS_DURATION_MILLIS = 10 * 60_000L
    }
}
