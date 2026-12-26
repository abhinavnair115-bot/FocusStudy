package com.focusstudy.app.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.focusstudy.app.FocusStudyApp

/**
 * Privacy-minimal AccessibilityService for student focus blocking.
 *
 * Only listens to TYPE_WINDOW_STATE_CHANGED events and has canRetrieveWindowContent="false",
 * so it can never inspect typed text, passwords, messages, or screen content.
 */
class FocusBlockerService : AccessibilityService() {

    private var lastBlockedPkg: String? = null
    private var lastBlockedTimeMs: Long = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return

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
            val usedToday = ScreenTimeTracker.getUsageMinutesForPackageToday(this, pkg)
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
        // No ongoing speech or feedback to interrupt
    }

    companion object {
        const val REASON_FOCUS = "FOCUS_SESSION"
    }
}
