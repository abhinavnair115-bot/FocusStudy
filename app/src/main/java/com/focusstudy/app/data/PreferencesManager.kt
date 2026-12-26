package com.focusstudy.app.data

import android.content.Context
import android.content.SharedPreferences

class PreferencesManager(private val context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("focusstudy_prefs", Context.MODE_PRIVATE)

    init {
        migrateLegacyPlaintextApiKey()
    }

    private fun migrateLegacyPlaintextApiKey() {
        val legacy = prefs.getString(KEY_LEGACY_GEMINI_API_KEY, null)
        if (!legacy.isNullOrBlank()) {
            runCatching { SecureKeyStore.saveApiKey(context, legacy) }
            prefs.edit().remove(KEY_LEGACY_GEMINI_API_KEY).apply()
        } else if (legacy != null) {
            prefs.edit().remove(KEY_LEGACY_GEMINI_API_KEY).apply()
        }
    }

    fun getGeminiApiKey(): String =
        runCatching { SecureKeyStore.loadApiKey(context) }.getOrDefault("")

    fun hasCustomApiKey(): Boolean =
        runCatching { SecureKeyStore.hasApiKey(context) }.getOrDefault(false)

    fun setGeminiApiKey(key: String) {
        SecureKeyStore.saveApiKey(context, key)
    }

    fun clearGeminiApiKey() {
        SecureKeyStore.clearApiKey(context)
    }

    fun getDailyScreenTimeGoalMinutes(): Int =
        prefs.getInt(KEY_SCREEN_TIME_GOAL, 180)

    fun setDailyScreenTimeGoalMinutes(minutes: Int) {
        prefs.edit().putInt(KEY_SCREEN_TIME_GOAL, minutes.coerceIn(30, 720)).apply()
    }

    fun getDailyStudyGoalMinutes(): Int =
        prefs.getInt(KEY_STUDY_GOAL, 120)

    fun setDailyStudyGoalMinutes(minutes: Int) {
        prefs.edit().putInt(KEY_STUDY_GOAL, minutes.coerceIn(30, 600)).apply()
    }

    fun isWebGroundingEnabled(): Boolean =
        prefs.getBoolean(KEY_WEB_GROUNDING, true)

    fun setWebGroundingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WEB_GROUNDING, enabled).apply()
    }

    fun isAppLimitBlockingEnabled(): Boolean =
        prefs.getBoolean(KEY_LIMIT_BLOCKING, true)

    fun setAppLimitBlockingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LIMIT_BLOCKING, enabled).apply()
    }

    fun isEmergencyUnlockAllowed(): Boolean =
        prefs.getBoolean(KEY_EMERGENCY_UNLOCK, true)

    fun setEmergencyUnlockAllowed(allowed: Boolean) {
        prefs.edit().putBoolean(KEY_EMERGENCY_UNLOCK, allowed).apply()
    }

    fun getFocusStreakDays(): Int =
        prefs.getInt(KEY_STREAK_DAYS, 1)

    fun recordStudyCompletionToday(todayEpochDay: Long) {
        val lastDay = prefs.getLong(KEY_LAST_STUDY_DAY, -1L)
        if (lastDay == todayEpochDay) return
        val streak = if (lastDay == todayEpochDay - 1) getFocusStreakDays() + 1 else 1
        prefs.edit()
            .putLong(KEY_LAST_STUDY_DAY, todayEpochDay)
            .putInt(KEY_STREAK_DAYS, streak)
            .apply()
    }

    fun isSeeded(): Boolean = prefs.getBoolean(KEY_SEEDED, false)
    fun markSeeded() { prefs.edit().putBoolean(KEY_SEEDED, true).apply() }

    companion object {
        private const val KEY_LEGACY_GEMINI_API_KEY = "gemini_api_key"
        private const val KEY_SCREEN_TIME_GOAL = "daily_screen_time_goal_min"
        private const val KEY_STUDY_GOAL = "daily_study_goal_min"
        private const val KEY_WEB_GROUNDING = "web_grounding_enabled"
        private const val KEY_LIMIT_BLOCKING = "limit_blocking_enabled"
        private const val KEY_EMERGENCY_UNLOCK = "emergency_unlock_allowed"
        private const val KEY_STREAK_DAYS = "focus_streak_days"
        private const val KEY_LAST_STUDY_DAY = "last_study_epoch_day"
        private const val KEY_SEEDED = "initial_syllabus_seeded"
    }
}
