package com.focusstudy.app.service

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
import androidx.core.content.ContextCompat
import com.focusstudy.app.FocusStudyApp
import com.focusstudy.app.data.FocusSessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

object FocusSessionManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var timerJob: Job? = null
    private var appContext: Context? = null

    private val _state = MutableStateFlow(FocusSessionState())
    val state: StateFlow<FocusSessionState> = _state.asStateFlow()

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun startSession(durationMinutes: Int, topicId: Long? = null, topicTitle: String? = null) {
        timerJob?.cancel()
        val totalSeconds = durationMinutes.coerceIn(1, 240) * 60
        _state.value = FocusSessionState(
            isActive = true,
            isPaused = false,
            durationMinutes = durationMinutes,
            remainingSeconds = totalSeconds,
            activeTopicId = topicId,
            activeTopicTitle = topicTitle,
            startedAtMillis = System.currentTimeMillis(),
            emergencyUnlockUntilMillis = 0L,
            blockCountThisSession = 0
        )
        startForegroundServiceSafe()
        runCountdown()
    }

    fun togglePause() {
        val current = _state.value
        if (!current.isActive) return
        _state.update { it.copy(isPaused = !it.isPaused) }
    }

    fun stopSession(completedNaturally: Boolean = false) {
        timerJob?.cancel()
        timerJob = null
        val prev = _state.value
        val ctx = appContext
        if (ctx is FocusStudyApp && prev.isActive) {
            val elapsedMinutes = if (completedNaturally) {
                prev.durationMinutes
            } else {
                ((prev.durationMinutes * 60 - prev.remainingSeconds) / 60).coerceAtLeast(0)
            }
            if (elapsedMinutes >= 1) {
                ctx.database.recordFocusSession(prev.activeTopicId, elapsedMinutes)
                ctx.prefs.recordStudyCompletionToday(LocalDate.now().toEpochDay())
            }
        }
        _state.value = FocusSessionState(durationMinutes = prev.durationMinutes, remainingSeconds = prev.durationMinutes * 60)
        stopForegroundServiceSafe()
    }

    fun grantEmergencyUnlock(minutes: Int = 5) {
        val safeMinutes = minutes.coerceIn(1, 5)
        val until = android.os.SystemClock.elapsedRealtime() + safeMinutes * 60_000L
        _state.update { it.copy(emergencyUnlockUntilMillis = until) }
    }

    fun isEmergencyUnlocked(): Boolean {
        val until = _state.value.emergencyUnlockUntilMillis
        return until > 0L && android.os.SystemClock.elapsedRealtime() < until
    }

    fun recordBlockedAttempt(packageName: String) {
        _state.update {
            it.copy(
                lastBlockedPackage = packageName,
                blockCountThisSession = it.blockCountThisSession + 1
            )
        }
    }

    private fun runCountdown() {
        timerJob = scope.launch {
            while (_state.value.isActive && _state.value.remainingSeconds > 0) {
                delay(1000L)
                val cur = _state.value
                if (!cur.isActive) break
                if (!cur.isPaused) {
                    val next = (cur.remainingSeconds - 1).coerceAtLeast(0)
                    _state.update { it.copy(remainingSeconds = next) }
                    if (next == 0) {
                        stopSession(completedNaturally = true)
                        break
                    }
                }
            }
        }
    }

    private fun startForegroundServiceSafe() {
        val ctx = appContext ?: return
        runCatching {
            val intent = Intent(ctx, FocusTimerService::class.java)
            ContextCompat.startForegroundService(ctx, intent)
        }
    }

    private fun stopForegroundServiceSafe() {
        val ctx = appContext ?: return
        runCatching {
            ctx.stopService(Intent(ctx, FocusTimerService::class.java))
        }
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val expected = "${context.packageName}/${FocusBlockerService::class.java.canonicalName}"
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
            val service = splitter.next()
            if (service.equals(expected, ignoreCase = true) ||
                service.contains(FocusBlockerService::class.java.simpleName)
            ) {
                return true
            }
        }
        return false
    }

    fun formatTimer(seconds: Int): String {
        val mins = seconds / 60
        val secs = seconds % 60
        return String.format("%02d:%02d", mins, secs)
    }
}
