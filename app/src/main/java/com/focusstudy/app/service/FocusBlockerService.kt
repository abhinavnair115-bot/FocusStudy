package com.focusstudy.app.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import com.focusstudy.app.FocusStudyApp
import java.time.LocalDate

/**
 * Privacy-minimal AccessibilityService for student focus blocking AND local screen-time fallback.
 *
 * Only listens to TYPE_WINDOW_STATE_CHANGED events and has canRetrieveWindowContent="false",
 * so it can never inspect typed text, passwords, messages, or screen content.
 *
 * Because Android 13+ may restrict PACKAGE_USAGE_STATS on sideloaded APKs, this service also
 * records foreground app durations locally in SQLite so screen-time tracking and daily limits
 * still work reliably without requiring Usage Access.
 */
class FocusBlockerService : AccessibilityService() {

    private var lastBlockedPkg: String? = null
    private var lastBlockedTimeMs: Long = 0L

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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenReceiver, filter)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return

        // Update local foreground usage tracker first (ignore our own block overlay & system UI noise)
        if (pkg != currentForegroundPackage && pkg != "com.android.systemui") {
            flushActiveSession()
            if (!isIgnoredForUsage(pkg)) {
                currentForegroundPackage = pkg
                currentForegroundSinceMs = System.currentTimeMillis()
            }
        }

        // Never block ourselves, system UI, settings, launcher, or phone/emergency apps
        if (pkg == packageName || ScreenTimeTracker.isProtectedSystemApp(pkg)) return

        val app = application as? FocusStudyApp ?: return
        val rules = app.database.getBlockedApps()
        val rule = rules.firstOrNull { it.packageName == pkg } ?: return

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

        // Debounce repeated window change events
        val now = System.currentTimeMillis()
        if (pkg == lastBlockedPkg && now - lastBlockedTimeMs < 1500L) return
        lastBlockedPkg = pkg
        lastBlockedTimeMs = now

        FocusSessionManager.recordBlockedAttempt(pkg)

        val blockIntent = Intent(this, BlockedAppActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(BlockedAppActivity.EXTRA_APP_NAME, rule.appName)
            putExtra(BlockedAppActivity.EXTRA_PACKAGE_NAME, pkg)
            putExtra(BlockedAppActivity.EXTRA_REASON, blockReason)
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

    private fun flushActiveSession() {
        val pkg = currentForegroundPackage
        val since = currentForegroundSinceMs
        currentForegroundPackage = null
        currentForegroundSinceMs = 0L

        if (pkg.isNullOrBlank() || since <= 0L) return
        val elapsedSec = ((System.currentTimeMillis() - since) / 1000L).coerceIn(0L, MAX_SEGMENT_SECONDS)
        if (elapsedSec < 2L) return

        val app = application as? FocusStudyApp ?: return
        val epochDay = LocalDate.now().toEpochDay()
        runCatching {
            app.database.addAppUsageSeconds(epochDay, pkg, elapsedSec)
        }
    }

    private fun isIgnoredForUsage(pkg: String): Boolean {
        val lower = pkg.lowercase()
        return lower == "android" ||
            lower == "com.android.systemui" ||
            lower.contains("launcher") ||
            lower.contains("trebuchet") ||
            lower.contains("inputmethod") ||
            lower.contains("permissioncontroller")
    }

    companion object {
        const val REASON_FOCUS = "FOCUS_SESSION"
        private const val MAX_SEGMENT_SECONDS = 4 * 60 * 60L

        @Volatile
        var currentForegroundPackage: String? = null
            private set

        @Volatile
        var currentForegroundSinceMs: Long = 0L
            private set
    }
}
