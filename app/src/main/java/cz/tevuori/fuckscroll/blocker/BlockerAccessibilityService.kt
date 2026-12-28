package cz.tevuori.fuckscroll.blocker

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import cz.tevuori.fuckscroll.AppSettings
import cz.tevuori.fuckscroll.FocusPolicy
import cz.tevuori.fuckscroll.NegotiationRequest
import cz.tevuori.fuckscroll.NegotiationResult
import cz.tevuori.fuckscroll.Negotiator
import cz.tevuori.fuckscroll.R
import cz.tevuori.fuckscroll.UsageReader
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class BlockerAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var settings: AppSettings
    private lateinit var usageReader: UsageReader
    private var windowManager: WindowManager? = null
    private var blockerView: View? = null
    private var blockedPackage: String? = null
    private var foregroundPackage: String? = null
    private var passCountdownRunnable: Runnable? = null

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
        if (!::settings.isInitialized) return
        val packageName = event?.packageName?.toString() ?: return
        // Notification shade, heads-up notifications, system dialogs and the keyboard sit on top of
        // the current app without leaving it, so they must not reset the Check In countdown.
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
        removeBlocker()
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
            if (blockedPackage != activePackage) removeBlocker()
            showBlocker(activePackage)
        } else {
            removeBlocker()
        }
    }

    @Suppress("DEPRECATION")
    private fun showBlocker(activePackage: String) {
        if (blockerView != null) return
        val context = this
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(36), dp(28), dp(36))
        }
        val root = ScrollView(context).apply {
            isFillViewport = true
            background = GradientDrawable().apply { setColor(Color.rgb(13, 20, 32)) }
            addView(content)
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

        val stats = settings.negotiationStats()
        content.addView(TextView(context).apply {
            text = buildString {
                append(getString(R.string.check_in_message))
                if (stats.extraMinutes > 0) {
                    append("\n")
                    append(getString(R.string.check_in_extra_today, stats.extraMinutes))
                }
            }
            setTextColor(Color.rgb(196, 205, 220))
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(18))
        }, matchWidth())

        val reason = inputField(getString(R.string.check_in_reason_hint)).apply {
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 2
            maxLines = 4
            gravity = Gravity.TOP
        }
        content.addView(reason, matchWidth().apply { bottomMargin = dp(10) })

        val minutesInput = inputField(getString(R.string.check_in_minutes_hint)).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(DEFAULT_REQUEST_MINUTES.toString())
            maxLines = 1
        }
        content.addView(minutesInput, matchWidth().apply { bottomMargin = dp(10) })

        val verdict = TextView(context).apply {
            setTextColor(Color.rgb(255, 214, 140))
            textSize = 16f
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(0, dp(4), 0, dp(8))
        }
        val acceptButton = Button(context).apply { visibility = View.GONE }
        val negotiateButton = Button(context).apply { text = getString(R.string.check_in_negotiate) }
        val holdButton = Button(context).apply { text = getString(R.string.check_in_hold) }
        val passButton = Button(context).apply { text = getString(R.string.check_in_pass) }
        val countdownButtons = listOf(acceptButton, negotiateButton, passButton)

        negotiateButton.setOnClickListener {
            if (passCountdownRunnable != null) return@setOnClickListener
            val current = settings.negotiationStats()
            val reasonText = reason.text.toString()
            val result = Negotiator.evaluate(
                NegotiationRequest(
                    reason = reasonText,
                    requestedMinutes = minutesInput.text.toString().toIntOrNull() ?: DEFAULT_REQUEST_MINUTES,
                    attemptsToday = current.attempts,
                    grantsToday = current.grants,
                    extraMinutesToday = current.extraMinutes,
                    previousReasonsToday = current.reasons,
                ),
            )
            settings.recordAttempt()
            verdict.text = result.message
            verdict.visibility = View.VISIBLE
            if (result is NegotiationResult.Offer) {
                acceptButton.text = getString(R.string.check_in_accept, result.minutes, result.waitSeconds)
                acceptButton.visibility = View.VISIBLE
                acceptButton.setOnClickListener {
                    if (passCountdownRunnable != null) return@setOnClickListener
                    hideKeyboard(reason)
                    startPassCountdown(
                        activePackage = activePackage,
                        button = acceptButton,
                        buttons = countdownButtons,
                        overlay = root,
                        waitMillis = result.waitSeconds * 1_000L,
                        passMinutes = result.minutes,
                        normalizedReason = Negotiator.normalize(reasonText),
                        logReason = reasonText.trim(),
                    )
                }
            } else {
                acceptButton.visibility = View.GONE
            }
        }

        holdButton.setOnClickListener {
            removeBlocker()
            performGlobalAction(GLOBAL_ACTION_HOME)
        }

        passButton.setOnClickListener {
            if (passCountdownRunnable != null) return@setOnClickListener
            hideKeyboard(reason)
            startPassCountdown(
                activePackage = activePackage,
                button = passButton,
                buttons = countdownButtons,
                overlay = root,
                waitMillis = QUICK_PASS_WAIT_MILLIS,
                passMinutes = QUICK_PASS_MINUTES,
                normalizedReason = null,
                logReason = getString(R.string.check_in_quick_pass_log),
            )
        }

        content.addView(negotiateButton, matchWidth())
        content.addView(verdict, matchWidth())
        content.addView(acceptButton, matchWidth())
        content.addView(holdButton, matchWidth().apply { topMargin = dp(16) })
        content.addView(passButton, matchWidth().apply { topMargin = dp(8) })

        blockerView = root
        blockedPackage = activePackage
        try {
            windowManager?.addView(root, WindowManager.LayoutParams(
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
            blockedPackage = null
            Log.w(TAG, "Unable to display the Check In overlay", error)
        }
    }

    private fun startPassCountdown(
        activePackage: String,
        button: Button,
        buttons: List<Button>,
        overlay: View,
        waitMillis: Long,
        passMinutes: Int,
        normalizedReason: String?,
        logReason: String,
    ) {
        val deadline = SystemClock.elapsedRealtime() + waitMillis
        val originalText = button.text
        buttons.forEach { it.isEnabled = false }
        val countdown = object : Runnable {
            override fun run() {
                if (blockerView !== overlay) {
                    passCountdownRunnable = null
                    return
                }
                if (foregroundPackage != activePackage) {
                    passCountdownRunnable = null
                    buttons.forEach { it.isEnabled = true }
                    button.text = originalText
                    return
                }

                val remainingMillis = deadline - SystemClock.elapsedRealtime()
                val remainingSeconds = ((remainingMillis + 999) / 1_000).toInt()
                if (remainingSeconds <= 0) {
                    passCountdownRunnable = null
                    val now = System.currentTimeMillis()
                    settings.grantPass(activePackage, now + passMinutes * 60_000L)
                    settings.recordGrant(
                        minutes = passMinutes,
                        normalizedReason = normalizedReason,
                        logEntry = "${LocalTime.now().format(TIME_FORMAT)} · +$passMinutes min · $logReason",
                    )
                    removeBlocker()
                    return
                }

                button.text = getString(R.string.check_in_waiting, remainingSeconds)
                handler.postDelayed(this, minOf(1_000L, remainingMillis))
            }
        }
        passCountdownRunnable = countdown
        countdown.run()
    }

    private fun removeBlocker() {
        passCountdownRunnable?.let(handler::removeCallbacks)
        passCountdownRunnable = null
        blockedPackage = null
        val view = blockerView ?: return
        blockerView = null
        try {
            windowManager?.removeView(view)
        } catch (error: IllegalArgumentException) {
            Log.w(TAG, "Check In overlay was already detached", error)
        }
    }

    private fun inputField(hintText: String) = EditText(this).apply {
        hint = hintText
        setHintTextColor(Color.rgb(150, 160, 177))
        setTextColor(Color.WHITE)
        textSize = 16f
        isFocusable = true
        isFocusableInTouchMode = true
        showSoftInputOnFocus = true
        setPadding(dp(14), dp(12), dp(14), dp(12))
        background = roundedBackground(Color.rgb(29, 39, 55), 12)
        setOnClickListener {
            requestFocus()
            post {
                (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                    .showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    private fun hideKeyboard(view: View) {
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(view.windowToken, 0)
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
        private const val QUICK_PASS_WAIT_MILLIS = 30_000L
        private const val QUICK_PASS_MINUTES = 10
        private const val DEFAULT_REQUEST_MINUTES = 10
        private val SYSTEM_OVERLAY_PACKAGES = setOf("com.android.systemui", "android")
        private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")
    }
}
