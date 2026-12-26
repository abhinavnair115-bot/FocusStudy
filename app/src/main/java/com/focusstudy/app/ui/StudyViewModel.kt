package com.focusstudy.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.focusstudy.app.FocusStudyApp
import com.focusstudy.app.data.AppUsageStat
import com.focusstudy.app.data.BlockedAppRule
import com.focusstudy.app.data.Chapter
import com.focusstudy.app.data.DayUsagePoint
import com.focusstudy.app.data.Difficulty
import com.focusstudy.app.data.InstalledAppInfo
import com.focusstudy.app.data.ScheduleSummary
import com.focusstudy.app.data.SearchMessage
import com.focusstudy.app.data.StudyMode
import com.focusstudy.app.data.StudyTopic
import com.focusstudy.app.data.Subject
import com.focusstudy.app.data.TopicWithContext
import com.focusstudy.app.domain.StudyScheduler
import com.focusstudy.app.service.FocusSessionManager
import com.focusstudy.app.service.GeminiStudyService
import com.focusstudy.app.service.ScreenTimeTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

enum class NavTab(val label: String) {
    TODAY("Today"),
    PLANNER("Planner"),
    AI_SEARCH("Gemini AI"),
    BLOCKER("Focus")
}

data class MainUiState(
    val activeTab: NavTab = NavTab.TODAY,
    val subjects: List<Subject> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
    val topics: List<StudyTopic> = emptyList(),
    val scheduleSummary: ScheduleSummary = ScheduleSummary(0, 0, 120, 0, true, emptyList()),
    val selectedDate: LocalDate = LocalDate.now(),
    val hasUsagePermission: Boolean = false,
    val hasAccessibilityPermission: Boolean = false,
    val usageSource: com.focusstudy.app.data.UsageSource = com.focusstudy.app.data.UsageSource.NONE,
    val usageStatsToday: List<AppUsageStat> = emptyList(),
    val weeklyUsage: List<DayUsagePoint> = emptyList(),
    val focusedMinutesToday: Int = 0,
    val dailyScreenTimeGoalMinutes: Int = 180,
    val dailyStudyGoalMinutes: Int = 120,
    val streakDays: Int = 1,
    val blockedRules: List<BlockedAppRule> = emptyList(),
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val appLimitBlockingEnabled: Boolean = true,
    val emergencyUnlockAllowed: Boolean = true,
    val searchHistory: List<SearchMessage> = emptyList(),
    val isSearchingAi: Boolean = false,
    val aiError: String? = null,
    val aiNeedsApiKey: Boolean = false,
    val aiSelectedMode: StudyMode = StudyMode.EXPLAIN,
    val aiWebGrounding: Boolean = true,
    val aiTopicContext: String? = null,
    val aiLastInteractionId: String? = null,
    val apiKeyConfigured: Boolean = false,
    val snackbarMessage: String? = null
)

class StudyViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as FocusStudyApp
    private val db = app.database
    private val prefs = app.prefs

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    val focusState = FocusSessionManager.state

    init {
        refreshAll()
        loadInstalledApps()
    }

    fun selectTab(tab: NavTab) {
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == NavTab.TODAY || tab == NavTab.BLOCKER) {
            refreshSystemPermissionsAndUsage()
        }
    }

    fun selectDate(date: LocalDate) {
        _uiState.update { it.copy(selectedDate = date) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun refreshAll() {
        viewModelScope.launch(Dispatchers.IO) {
            val subjects = db.getAllSubjects()
            val chapters = db.getAllChapters()
            val topics = db.getAllTopics()
            val studyGoal = prefs.getDailyStudyGoalMinutes()
            val summary = StudyScheduler.buildSummary(subjects, topics, studyGoal)
            val rules = db.getBlockedApps()
            val history = db.getSearchHistory()
            val startOfDay = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val focusedToday = db.getFocusedMinutesSince(startOfDay)
            val hasUsage = ScreenTimeTracker.hasUsageAccess(app)
            val hasAcc = FocusSessionManager.isAccessibilityServiceEnabled(app)
            val usageSource = ScreenTimeTracker.getActiveUsageSource(app)
            val usageToday = ScreenTimeTracker.getTodayUsageStats(app, rules, db)
            val weekly = ScreenTimeTracker.getLast7DaysUsage(app, db)

            _uiState.update {
                it.copy(
                    subjects = subjects,
                    chapters = chapters,
                    topics = topics,
                    scheduleSummary = summary,
                    hasUsagePermission = hasUsage,
                    hasAccessibilityPermission = hasAcc,
                    usageSource = usageSource,
                    usageStatsToday = usageToday,
                    weeklyUsage = weekly,
                    focusedMinutesToday = focusedToday,
                    dailyScreenTimeGoalMinutes = prefs.getDailyScreenTimeGoalMinutes(),
                    dailyStudyGoalMinutes = studyGoal,
                    streakDays = prefs.getFocusStreakDays(),
                    blockedRules = rules,
                    appLimitBlockingEnabled = prefs.isAppLimitBlockingEnabled(),
                    emergencyUnlockAllowed = prefs.isEmergencyUnlockAllowed(),
                    searchHistory = history,
                    aiWebGrounding = prefs.isWebGroundingEnabled(),
                    apiKeyConfigured = prefs.getGeminiApiKey().isNotBlank()
                )
            }
        }
    }

    fun refreshSystemPermissionsAndUsage() {
        viewModelScope.launch(Dispatchers.IO) {
            val rules = db.getBlockedApps()
            val hasUsage = ScreenTimeTracker.hasUsageAccess(app)
            val hasAcc = FocusSessionManager.isAccessibilityServiceEnabled(app)
            val usageSource = ScreenTimeTracker.getActiveUsageSource(app)
            val usageToday = ScreenTimeTracker.getTodayUsageStats(app, rules, db)
            val weekly = ScreenTimeTracker.getLast7DaysUsage(app, db)
            val startOfDay = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val focusedToday = db.getFocusedMinutesSince(startOfDay)
            _uiState.update {
                it.copy(
                    hasUsagePermission = hasUsage,
                    hasAccessibilityPermission = hasAcc,
                    usageSource = usageSource,
                    usageStatsToday = usageToday,
                    weeklyUsage = weekly,
                    focusedMinutesToday = focusedToday,
                    blockedRules = rules
                )
            }
        }
    }

    fun loadInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val apps = ScreenTimeTracker.getInstalledLaunchableApps(app)
            _uiState.update { it.copy(installedApps = apps) }
        }
    }

    fun getTopicsWithContextForDate(date: LocalDate): List<TopicWithContext> {
        val state = _uiState.value
        val subjectMap = state.subjects.associateBy { it.id }
        val chapterMap = state.chapters.associateBy { it.id }
        val today = LocalDate.now()

        return state.topics
            .filter { topic ->
                if (date == today) {
                    topic.scheduledDate == today ||
                        (!topic.isCompleted && topic.scheduledDate != null && topic.scheduledDate.isBefore(today))
                } else {
                    topic.scheduledDate == date
                }
            }
            .mapNotNull { topic ->
                val subj = subjectMap[topic.subjectId] ?: return@mapNotNull null
                val chap = chapterMap[topic.chapterId] ?: return@mapNotNull null
                TopicWithContext(
                    topic = topic,
                    chapterTitle = chap.title,
                    subjectName = subj.name,
                    subjectColorHex = subj.colorHex,
                    subjectTargetDate = subj.targetDate
                )
            }
            .sortedWith(compareBy<TopicWithContext> { it.topic.isCompleted }.thenBy { it.subjectTargetDate })
    }

    fun addSubject(name: String, targetDate: LocalDate, colorHex: Long) {
        if (name.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            db.insertSubject(Subject(name = name.trim(), targetDate = targetDate, colorHex = colorHex))
            rebalanceInternal("Subject added and schedule updated")
        }
    }

    fun updateSubjectTargetDate(subjectId: Long, targetDate: LocalDate) {
        viewModelScope.launch(Dispatchers.IO) {
            db.updateSubjectTargetDate(subjectId, targetDate)
            rebalanceInternal("Target date updated & schedule rebalanced")
        }
    }

    fun deleteSubject(subjectId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            db.deleteSubject(subjectId)
            rebalanceInternal("Subject removed")
        }
    }

    fun addChapter(subjectId: Long, title: String) {
        if (title.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val nextOrder = db.getAllChapters().count { it.subjectId == subjectId }
            db.insertChapter(Chapter(subjectId = subjectId, title = title.trim(), orderIndex = nextOrder))
            refreshAll()
        }
    }

    fun deleteChapter(chapterId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            db.deleteChapter(chapterId)
            rebalanceInternal("Chapter removed")
        }
    }

    fun addTopic(
        subjectId: Long,
        chapterId: Long,
        title: String,
        estimatedMinutes: Int,
        difficulty: Difficulty
    ) {
        if (title.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val nextOrder = db.getAllTopics().count { it.chapterId == chapterId }
            db.insertTopic(
                StudyTopic(
                    chapterId = chapterId,
                    subjectId = subjectId,
                    title = title.trim(),
                    estimatedMinutes = estimatedMinutes.coerceIn(10, 240),
                    difficulty = difficulty,
                    orderIndex = nextOrder
                )
            )
            rebalanceInternal("Topic added & auto-scheduled")
        }
    }

    fun toggleTopicCompleted(topic: StudyTopic) {
        viewModelScope.launch(Dispatchers.IO) {
            val newVal = !topic.isCompleted
            db.setTopicCompleted(topic.id, newVal)
            if (newVal) {
                prefs.recordStudyCompletionToday(LocalDate.now().toEpochDay())
            }
            refreshAll()
        }
    }

    fun deleteTopic(topicId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            db.deleteTopic(topicId)
            rebalanceInternal("Topic deleted")
        }
    }

    fun rebalanceSchedule() {
        viewModelScope.launch(Dispatchers.IO) {
            rebalanceInternal("Schedule rebalanced to your target dates!")
        }
    }

    private fun rebalanceInternal(message: String) {
        val subjects = db.getAllSubjects()
        val chapters = db.getAllChapters()
        val topics = db.getAllTopics()
        val assignments = StudyScheduler.computeSchedule(
            subjects = subjects,
            chapters = chapters,
            topics = topics,
            dailyBudgetMinutes = prefs.getDailyStudyGoalMinutes()
        )
        db.updateTopicScheduledDates(assignments)
        refreshAll()
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    // ---- Focus & App Blocker ----
    fun startFocusForTopic(topic: StudyTopic, durationMinutes: Int = 25) {
        FocusSessionManager.startSession(durationMinutes, topic.id, topic.title)
        _uiState.update { it.copy(activeTab = NavTab.BLOCKER) }
    }

    fun toggleAppFocusBlock(pkg: String, appName: String, enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = db.getBlockedApps().firstOrNull { it.packageName == pkg }
            db.upsertBlockedApp(
                BlockedAppRule(
                    packageName = pkg,
                    appName = appName,
                    isBlockedDuringFocus = enabled,
                    dailyLimitMinutes = existing?.dailyLimitMinutes ?: 0
                )
            )
            refreshSystemPermissionsAndUsage()
        }
    }

    fun updateAppDailyLimit(pkg: String, appName: String, limitMinutes: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = db.getBlockedApps().firstOrNull { it.packageName == pkg }
            db.upsertBlockedApp(
                BlockedAppRule(
                    packageName = pkg,
                    appName = appName,
                    isBlockedDuringFocus = existing?.isBlockedDuringFocus ?: false,
                    dailyLimitMinutes = limitMinutes.coerceIn(0, 480)
                )
            )
            refreshSystemPermissionsAndUsage()
        }
    }

    fun setAppLimitBlockingEnabled(enabled: Boolean) {
        prefs.setAppLimitBlockingEnabled(enabled)
        _uiState.update { it.copy(appLimitBlockingEnabled = enabled) }
    }

    fun setEmergencyUnlockAllowed(allowed: Boolean) {
        prefs.setEmergencyUnlockAllowed(allowed)
        _uiState.update { it.copy(emergencyUnlockAllowed = allowed) }
    }

    // ---- Settings ----
    fun saveSettings(apiKey: String, screenTimeGoalMin: Int, studyGoalMin: Int) {
        if (apiKey.isNotBlank()) {
            runCatching { prefs.setGeminiApiKey(apiKey) }
                .onFailure {
                    _uiState.update { s -> s.copy(snackbarMessage = "Invalid API key format — existing key unchanged") }
                    return
                }
        }
        prefs.setDailyScreenTimeGoalMinutes(screenTimeGoalMin)
        prefs.setDailyStudyGoalMinutes(studyGoalMin)
        viewModelScope.launch(Dispatchers.IO) {
            rebalanceInternal("Settings saved")
        }
    }

    fun clearGeminiApiKey() {
        prefs.clearGeminiApiKey()
        _uiState.update {
            it.copy(
                apiKeyConfigured = false,
                aiLastInteractionId = null,
                snackbarMessage = "Saved Gemini API key removed from device"
            )
        }
    }

    // ---- Gemini AI Study Search ----
    fun setAiMode(mode: StudyMode) {
        _uiState.update { it.copy(aiSelectedMode = mode) }
    }

    fun setAiWebGrounding(enabled: Boolean) {
        prefs.setWebGroundingEnabled(enabled)
        _uiState.update { it.copy(aiWebGrounding = enabled) }
    }

    fun setAiTopicContext(contextLabel: String?) {
        _uiState.update { it.copy(aiTopicContext = contextLabel, aiLastInteractionId = null) }
    }

    fun askAiFromTopic(topicWithContext: TopicWithContext) {
        val label = "${topicWithContext.subjectName} — ${topicWithContext.chapterTitle}: ${topicWithContext.topic.title}"
        _uiState.update {
            it.copy(
                activeTab = NavTab.AI_SEARCH,
                aiTopicContext = label,
                aiLastInteractionId = null
            )
        }
        sendAiQuery("Explain ${topicWithContext.topic.title} clearly with key concepts and one worked example.")
    }

    fun startNewAiThread() {
        _uiState.update { it.copy(aiLastInteractionId = null, aiError = null) }
    }

    fun sendAiQuery(query: String, continueThread: Boolean = false) {
        val state = _uiState.value
        val key = prefs.getGeminiApiKey()
        _uiState.update { it.copy(isSearchingAi = true, aiError = null, aiNeedsApiKey = false) }

        viewModelScope.launch {
            val result = GeminiStudyService.askStudyAssistant(
                apiKey = key,
                query = query,
                mode = state.aiSelectedMode,
                topicContext = state.aiTopicContext,
                useWebSearch = state.aiWebGrounding,
                previousInteractionId = if (continueThread) state.aiLastInteractionId else null
            )
            when (result) {
                is GeminiStudyService.SearchResult.Success -> {
                    launch(Dispatchers.IO) {
                        db.insertSearchMessage(result.message)
                        val updated = db.getSearchHistory()
                        _uiState.update {
                            it.copy(
                                isSearchingAi = false,
                                searchHistory = updated,
                                aiLastInteractionId = result.message.interactionId
                            )
                        }
                    }
                }

                is GeminiStudyService.SearchResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isSearchingAi = false,
                            aiError = result.reason,
                            aiNeedsApiKey = result.needsApiKey
                        )
                    }
                }
            }
        }
    }

    fun clearAiHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            db.clearSearchHistory()
            _uiState.update { it.copy(searchHistory = emptyList(), aiLastInteractionId = null) }
        }
    }
}
