package com.focusstudy.app.data

import java.time.LocalDate

enum class Difficulty(val label: String, val weight: Int) {
    EASY("Easy", 1),
    MEDIUM("Medium", 2),
    HARD("Hard", 3);

    companion object {
        fun fromString(value: String): Difficulty =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: MEDIUM
    }
}

enum class AppCategory(val label: String) {
    STUDY("Study"),
    SOCIAL("Social"),
    VIDEO("Video"),
    GAMES("Games"),
    OTHER("Other")
}

enum class UsageSource(val label: String) {
    USAGE_STATS("Android Usage Access"),
    ACCESSIBILITY("FocusStudy Blocker Service"),
    NONE("Not enabled")
}

enum class StudyMode(val label: String, val instructionHint: String) {
    EXPLAIN("Explain Simply", "Explain clearly using plain language and a real-world analogy suitable for a student."),
    STEPS("Step-by-Step", "Break the explanation into numbered, easy-to-follow steps with key formulas or definitions highlighted."),
    QUIZ("Quiz Me", "Give 3 quick practice questions (MCQs or short answer) with an answer key at the bottom."),
    NOTES("Summary Notes", "Produce concise bullet-point revision notes with key terms, formulas, and common exam mistakes.")
}

data class Subject(
    val id: Long = 0,
    val name: String,
    val targetDate: LocalDate,
    val colorHex: Long = 0xFF4F46E5L
)

data class Chapter(
    val id: Long = 0,
    val subjectId: Long,
    val title: String,
    val orderIndex: Int = 0
)

data class StudyTopic(
    val id: Long = 0,
    val chapterId: Long,
    val subjectId: Long,
    val title: String,
    val estimatedMinutes: Int = 45,
    val difficulty: Difficulty = Difficulty.MEDIUM,
    val orderIndex: Int = 0,
    val isCompleted: Boolean = false,
    val scheduledDate: LocalDate? = null,
    val completedAtMillis: Long? = null
)

data class TopicWithContext(
    val topic: StudyTopic,
    val chapterTitle: String,
    val subjectName: String,
    val subjectColorHex: Long,
    val subjectTargetDate: LocalDate
)

data class SubjectProgress(
    val subject: Subject,
    val totalTopics: Int,
    val completedTopics: Int,
    val remainingMinutes: Int,
    val daysRemaining: Long,
    val recommendedMinutesPerDay: Int,
    val isBehind: Boolean
)

data class ScheduleSummary(
    val totalRemainingMinutes: Int,
    val todayPlannedMinutes: Int,
    val dailyTargetMinutes: Int,
    val overdueCount: Int,
    val onTrack: Boolean,
    val subjectProgress: List<SubjectProgress>
)

data class AppUsageStat(
    val packageName: String,
    val appName: String,
    val totalMinutesToday: Int,
    val category: AppCategory,
    val dailyLimitMinutes: Int = 0
)

data class DayUsagePoint(
    val date: LocalDate,
    val label: String,
    val totalMinutes: Int,
    val studyMinutes: Int
)

data class BlockedAppRule(
    val packageName: String,
    val appName: String,
    val isBlockedDuringFocus: Boolean = true,
    val dailyLimitMinutes: Int = 0
)

data class InstalledAppInfo(
    val packageName: String,
    val appName: String,
    val category: AppCategory
)

data class Citation(
    val title: String,
    val url: String
)

data class SearchMessage(
    val id: Long = 0,
    val query: String,
    val answer: String,
    val mode: StudyMode,
    val topicContext: String?,
    val citations: List<Citation> = emptyList(),
    val searchQueries: List<String> = emptyList(),
    val interactionId: String? = null,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class FocusSessionState(
    val isActive: Boolean = false,
    val isPaused: Boolean = false,
    val durationMinutes: Int = 25,
    val remainingSeconds: Int = 25 * 60,
    val activeTopicTitle: String? = null,
    val activeTopicId: Long? = null,
    val startedAtMillis: Long = 0L,
    val emergencyUnlockUntilMillis: Long = 0L,
    val lastBlockedPackage: String? = null,
    val blockCountThisSession: Int = 0
)
