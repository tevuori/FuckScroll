package cz.tevuori.fuckscroll.blocker

import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.tevuori.fuckscroll.AppSettings
import cz.tevuori.fuckscroll.NegotiationRequest
import cz.tevuori.fuckscroll.NegotiationResult
import cz.tevuori.fuckscroll.Negotiator
import cz.tevuori.fuckscroll.R
import java.lang.ref.WeakReference
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

/**
 * Full-screen Check In shown by [BlockerAccessibilityService]. A regular activity (instead of an
 * accessibility overlay) keeps the notification shade, the keyboard and the Back key working.
 */
class CheckInActivity : ComponentActivity() {
    private lateinit var settings: AppSettings
    private var blockedPackage by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        settings = AppSettings(this)
        if (!readBlockedPackage(intent)) return
        current = WeakReference(this)
        onBackPressedDispatcher.addCallback(this) { goHome() }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                key(blockedPackage) { CheckInScreen(blockedPackage) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readBlockedPackage(intent)
    }

    override fun onStop() {
        super.onStop()
        // Leaving for another app resets the Check In; turning the screen off does not.
        val interactive = (getSystemService(POWER_SERVICE) as PowerManager).isInteractive
        if (!isChangingConfigurations && interactive) close()
    }

    override fun onDestroy() {
        if (current?.get() === this) {
            current = null
            activePackage = null
        }
        super.onDestroy()
    }

    private fun readBlockedPackage(intent: Intent?): Boolean {
        val packageName = intent?.getStringExtra(EXTRA_PACKAGE)
        if (packageName.isNullOrEmpty()) {
            finish()
            return false
        }
        blockedPackage = packageName
        activePackage = packageName
        return true
    }

    private fun close() {
        if (current?.get() === this) activePackage = null
        finish()
    }

    private fun goHome() {
        startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        close()
    }

    private fun appLabel(packageName: String): String = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault(packageName)

    private fun grant(packageName: String, pass: PendingPass) {
        settings.grantPass(packageName, System.currentTimeMillis() + pass.minutes * 60_000L)
        settings.recordGrant(
            minutes = pass.minutes,
            normalizedReason = pass.normalizedReason,
            logEntry = "${LocalTime.now().format(TIME_FORMAT)} · +${pass.minutes} min · ${pass.logReason}",
        )
        close()
    }

    @Composable
    private fun CheckInScreen(packageName: String) {
        val focusManager = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        val stats = remember { settings.negotiationStats() }
        val quickPassLog = stringResource(R.string.check_in_quick_pass_log)
        var reason by rememberSaveable { mutableStateOf("") }
        var minutesText by rememberSaveable { mutableStateOf(DEFAULT_REQUEST_MINUTES.toString()) }
        var verdict by remember { mutableStateOf<NegotiationResult?>(null) }
        var pending by remember { mutableStateOf<PendingPass?>(null) }
        var remainingSeconds by remember { mutableIntStateOf(0) }

        LaunchedEffect(pending) {
            val pass = pending ?: return@LaunchedEffect
            while (true) {
                val remaining = pass.deadlineElapsed - SystemClock.elapsedRealtime()
                if (remaining <= 0) break
                remainingSeconds = ((remaining + 999) / 1_000).toInt()
                delay(minOf(remaining, 250L))
            }
            grant(packageName, pass)
        }

        fun hideKeyboard() {
            keyboard?.hide()
            focusManager.clearFocus()
        }

        fun startPass(pass: PendingPass) {
            hideKeyboard()
            pending = pass
        }

        val waitingText = stringResource(R.string.check_in_waiting, remainingSeconds)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0D1420))
                .systemBarsPadding()
                .imePadding()
                .pointerInput(Unit) { detectTapGestures { hideKeyboard() } }
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(R.string.check_in_label),
                color = Color(0xFF97B9FF),
                fontSize = 14.sp,
                letterSpacing = 1.7.sp,
            )
            Text(
                stringResource(R.string.check_in_question),
                color = Color.White,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Text(
                buildString {
                    append(stringResource(R.string.check_in_app_limit, appLabel(packageName)))
                    append(" ")
                    append(stringResource(R.string.check_in_message))
                    if (stats.extraMinutes > 0) {
                        append("\n")
                        append(stringResource(R.string.check_in_extra_today, stats.extraMinutes))
                    }
                },
                color = Color(0xFFC4CDDC),
                fontSize = 16.sp,
                textAlign = TextAlign.Center,
            )

            OutlinedTextField(
                value = reason,
                onValueChange = { reason = it },
                label = { Text(stringResource(R.string.check_in_reason_hint)) },
                enabled = pending == null,
                minLines = 2,
                maxLines = 4,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = minutesText,
                onValueChange = { input -> if (input.length <= 3 && input.all(Char::isDigit)) minutesText = input },
                label = { Text(stringResource(R.string.check_in_minutes_hint)) },
                enabled = pending == null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { hideKeyboard() }),
                modifier = Modifier.fillMaxWidth(),
            )

            Button(
                onClick = {
                    hideKeyboard()
                    val current = settings.negotiationStats()
                    verdict = Negotiator.evaluate(
                        NegotiationRequest(
                            reason = reason,
                            requestedMinutes = minutesText.toIntOrNull() ?: DEFAULT_REQUEST_MINUTES,
                            attemptsToday = current.attempts,
                            grantsToday = current.grants,
                            extraMinutesToday = current.extraMinutes,
                            previousReasonsToday = current.reasons,
                        ),
                    )
                    settings.recordAttempt()
                },
                enabled = pending == null,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.check_in_negotiate)) }

            verdict?.let { result ->
                Text(result.message, color = Color(0xFFFFD68C), fontSize = 16.sp, textAlign = TextAlign.Center)
                if (result is NegotiationResult.Offer) {
                    val isPending = pending?.minutes == result.minutes && pending?.normalizedReason != null
                    Button(
                        onClick = {
                            startPass(
                                PendingPass(
                                    deadlineElapsed = SystemClock.elapsedRealtime() + result.waitSeconds * 1_000L,
                                    minutes = result.minutes,
                                    normalizedReason = Negotiator.normalize(reason),
                                    logReason = reason.trim().replace('\n', ' '),
                                ),
                            )
                        },
                        enabled = pending == null,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (isPending) waitingText
                            else stringResource(R.string.check_in_accept, result.minutes, result.waitSeconds),
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = ::goHome,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) { Text(stringResource(R.string.check_in_hold)) }

            val quickPending = pending != null && pending?.normalizedReason == null
            TextButton(
                onClick = {
                    startPass(
                        PendingPass(
                            deadlineElapsed = SystemClock.elapsedRealtime() + QUICK_PASS_WAIT_MILLIS,
                            minutes = QUICK_PASS_MINUTES,
                            normalizedReason = null,
                            logReason = quickPassLog,
                        ),
                    )
                },
                enabled = pending == null,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (quickPending) waitingText else stringResource(R.string.check_in_pass)) }
        }
    }

    private data class PendingPass(
        val deadlineElapsed: Long,
        val minutes: Int,
        val normalizedReason: String?,
        val logReason: String,
    )

    companion object {
        const val EXTRA_PACKAGE = "cz.tevuori.fuckscroll.extra.PACKAGE"

        /** Package the visible Check In is guarding, or null when none is shown. */
        @Volatile
        var activePackage: String? = null
            private set

        private var current: WeakReference<CheckInActivity>? = null

        fun dismiss() {
            current?.get()?.close()
        }

        private const val QUICK_PASS_WAIT_MILLIS = 30_000L
        private const val QUICK_PASS_MINUTES = 10
        private const val DEFAULT_REQUEST_MINUTES = 10
        private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")
    }
}
