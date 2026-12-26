package com.focusstudy.app.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import com.focusstudy.app.FocusStudyApp
import com.focusstudy.app.data.BlockedAppRule
import java.time.LocalDate

/**
 * Privacy-minimal AccessibilityService for student focus blocking AND local screen-time fallback.
 *
 * Only listens to TYPE_WINDOW_STATE_CHANGED events and has canRetrieveWindowContent="false",
 * so it can never inspect typed text, passwords, messages, or screen content.
 *
 * Hardening:
 * - Uses monotonic SystemClock.elapsedRealtime() so changing the device clock cannot bypass limits.
 * - Uses synchronized session flushing to prevent race-condition double counting.
 * - Caches blocked app rules briefly in memory to avoid SQLite main-thread ANR/DoS under rapid app switching.
 * - Uses exact OS role resolution (default launcher/dialer/IME) via ScreenTimeTracker.isProtectedSystemApp.
 */
class FocusBlockerService : AccessibilityService() {

    private var lastBlockedPkg: String? = null
    private var lastBlockedElapsedMs: Long = 0L

    private val flushLock = Any()
    private var cachedRules: Map<String, BlockedAppRule> = emptyMap()
    private var rulesCachedAtElapsedMs: Long = 0L

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF, Intent.ACTION_SHUTDOWN -> {
                    flushActiveSession()
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SHUTDOWN)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(screenReceiver, filter)
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg.length > 255) return

        val app = application as? FocusStudyApp ?: return

        // Update local foreground usage tracker (ignore system UI noise)
        if (pkg != currentForegroundPackage && pkg != "com.android.systemui") {
            flushActiveSession()
            if (!isIgnoredForUsage(pkg)) {
                synchronized(flushLock) {
                    currentForegroundPackage = pkg
                    currentForegroundSinceElapsedMs = SystemClock.elapsedRealtime()
                }
            }
        }

        // Never block ourselves, exact system roles (default launcher/dialer/IME), or Settings
        if (pkg == packageName || ScreenTimeTracker.isProtectedSystemApp(this, pkg)) return

        val rule = getCachedRule(app, pkg) ?: return

        val focusState = FocusSessionManager.state.value
        val emergencyUnlocked = FocusSessionManager.isEmergencyUnlocked()

        var blockReason: String? = null
        if (focusState.isActive && !focusState.isPaused && !emergencyUnlocked && rule.isBlockedDuringFocus) {
            blockReason = REASON_FOCUS
        } else if (
            app.prefs.isAppLimitBlockingEnabled() &&
            !emergencyUnlocked &&
            rule.dailyLimitMinutes > 0
        ) {
            val usedToday = ScreenTimeTracker.getUsageMinutesForPackageToday(this, pkg, app.database)
            if (usedToday >= rule.dailyLimitMinutes) {
                blockReason = "You reached your ${rule.dailyLimitMinutes} min daily limit for ${rule.appName}."
            }
        }

        if (blockReason == null) return

        // Debounce repeated window change events using monotonic clock
        val nowElapsed = SystemClock.elapsedRealtime()
        if (pkg == lastBlockedPkg && nowElapsed - lastBlockedElapsedMs < 1500L) return
        lastBlockedPkg = pkg
        lastBlockedElapsedMs = nowElapsed

        FocusSessionManager.recordBlockedAttempt(pkg)

        val blockIntent = Intent(this, BlockedAppActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(BlockedAppActivity.EXTRA_APP_NAME, rule.appName.take(60))
            putExtra(BlockedAppActivity.EXTRA_PACKAGE_NAME, pkg)
            putExtra(BlockedAppActivity.EXTRA_REASON, blockReason.take(200))
        }
        startActivity(blockIntent)
    }

    override fun onInterrupt() {
        flushActiveSession()
    }

    override fun onDestroy() {
        flushActiveSession()
        runCatching { unregisterReceiver(screenReceiver) }
        super.onDestroy()
    }

    private fun getCachedRule(app: FocusStudyApp, pkg: String): BlockedAppRule? {
        val now = SystemClock.elapsedRealtime()
        if (cachedRules.isEmpty() || now - rulesCachedAtElapsedMs > RULES_CACHE_TTL_MS) {
            cachedRules = runCatching {
                app.database.getBlockedApps().associateBy { it.packageName }
            }.getOrDefault(cachedRules)
            rulesCachedAtElapsedMs = now
        }
        return cachedRules[pkg]
    }

    private fun flushActiveSession() {
        val pkg: String?
        val sinceElapsed: Long
        synchronized(flushLock) {
            pkg = currentForegroundPackage
            sinceElapsed = currentForegroundSinceElapsedMs
            currentForegroundPackage = null
            currentForegroundSinceElapsedMs = 0L
        }

        if (pkg.isNullOrBlank() || sinceElapsed <= 0L) return
        val elapsedSec = ((SystemClock.elapsedRealtime() - sinceElapsed) / 1000L)
            .coerceIn(0L, MAX_SEGMENT_SECONDS)
        if (elapsedSec < 2L) return

        val app = application as? FocusStudyApp ?: return
        val epochDay = LocalDate.now().toEpochDay()
        runCatching {
            app.database.addAppUsageSeconds(epochDay, pkg, elapsedSec)
        }
    }

    private fun isIgnoredForUsage(pkg: String): Boolean {
        return pkg == "android" ||
            pkg == "com.android.systemui" ||
            ScreenTimeTracker.isProtectedSystemApp(this, pkg)
    }

    companion object {
        const val REASON_FOCUS = "FOCUS_SESSION"
        private const val MAX_SEGMENT_SECONDS = 4 * 60 * 60L
        private const val RULES_CACHE_TTL_MS = 3_000L

        @Volatile
        var currentForegroundPackage: String? = null
            private set

        @Volatile
        var currentForegroundSinceElapsedMs: Long = 0L
            private set
    }
}
