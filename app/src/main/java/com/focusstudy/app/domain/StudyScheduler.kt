package com.focusstudy.app.domain

import com.focusstudy.app.data.Chapter
import com.focusstudy.app.data.ScheduleSummary
import com.focusstudy.app.data.StudyTopic
import com.focusstudy.app.data.Subject
import com.focusstudy.app.data.SubjectProgress
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil

/**
 * Date-oriented chapter & topic auto-scheduler.
 *
 * Distributes incomplete topics sequentially within each chapter across dates between
 * [today] and each subject's target completion date, weighting by urgency and respecting
 * the student's daily study budget where possible.
 */
object StudyScheduler {

    fun computeSchedule(
        subjects: List<Subject>,
        chapters: List<Chapter>,
        topics: List<StudyTopic>,
        dailyBudgetMinutes: Int,
        today: LocalDate = LocalDate.now()
    ): Map<Long, LocalDate> {
        val chapterOrder = chapters.associate { it.id to it.orderIndex }
        val subjectsByUrgency = subjects.sortedBy { it.targetDate }
        val dayLoadMinutes = mutableMapOf<LocalDate, Int>()
        val assignments = mutableMapOf<Long, LocalDate>()

        val safeBudget = dailyBudgetMinutes.coerceAtLeast(30)

        for (subject in subjectsByUrgency) {
            val subjectTopics = topics
                .filter { it.subjectId == subject.id && !it.isCompleted }
                .sortedWith(
                    compareBy<StudyTopic> { chapterOrder[it.chapterId] ?: Int.MAX_VALUE }
                        .thenBy { it.chapterId }
                        .thenBy { it.orderIndex }
                        .thenBy { it.id }
                )

            if (subjectTopics.isEmpty()) continue

            val totalDays = ChronoUnit.DAYS.between(today, subject.targetDate).toInt().coerceAtLeast(0)
            val windowDays = (totalDays + 1).coerceAtLeast(1)
            val totalRemainingMin = subjectTopics.sumOf { it.estimatedMinutes }

            // Even target pace for this subject across its available days
            val subjectDailyPace = ceil(totalRemainingMin.toDouble() / windowDays).toInt().coerceAtLeast(15)

            var dayOffset = 0
            var allocatedForSubjectToday = 0

            for (topic in subjectTopics) {
                var targetDay = today.plusDays(dayOffset.toLong())

                // Move forward to next day if this day is already past the global budget
                // or if this subject already hit its proportional daily share, as long as
                // we still stay within the subject's target date window.
                while (dayOffset < totalDays) {
                    val existingLoad = dayLoadMinutes[targetDay] ?: 0
                    val exceedsSubjectPace = allocatedForSubjectToday > 0 &&
                        allocatedForSubjectToday + topic.estimatedMinutes > subjectDailyPace + 15
                    val exceedsGlobalBudget = existingLoad > 0 &&
                        existingLoad + topic.estimatedMinutes > safeBudget + 15

                    if (exceedsSubjectPace || exceedsGlobalBudget) {
                        dayOffset++
                        allocatedForSubjectToday = 0
                        targetDay = today.plusDays(dayOffset.toLong())
                    } else {
                        break
                    }
                }

                // If we reached the last day before deadline and remaining days are tighter,
                // schedule remaining topics onto the final day (flags behind-schedule in summary).
                if (targetDay.isAfter(subject.targetDate) && !subject.targetDate.isBefore(today)) {
                    targetDay = subject.targetDate
                } else if (subject.targetDate.isBefore(today)) {
                    targetDay = today
                }

                assignments[topic.id] = targetDay
                dayLoadMinutes[targetDay] = (dayLoadMinutes[targetDay] ?: 0) + topic.estimatedMinutes
                allocatedForSubjectToday += topic.estimatedMinutes
            }
        }

        return assignments
    }

    fun buildSummary(
        subjects: List<Subject>,
        topics: List<StudyTopic>,
        dailyTargetMinutes: Int,
        today: LocalDate = LocalDate.now()
    ): ScheduleSummary {
        val progressList = subjects.sortedBy { it.targetDate }.map { subject ->
            val subjectTopics = topics.filter { it.subjectId == subject.id }
            val completed = subjectTopics.count { it.isCompleted }
            val remainingMin = subjectTopics.filter { !it.isCompleted }.sumOf { it.estimatedMinutes }
            val daysLeft = ChronoUnit.DAYS.between(today, subject.targetDate)
            val effectiveDays = (daysLeft + 1).coerceAtLeast(1)
            val recommendedPerDay = if (remainingMin == 0) 0 else ceil(remainingMin.toDouble() / effectiveDays).toInt()
            val isBehind = remainingMin > 0 && (daysLeft < 0 || recommendedPerDay > dailyTargetMinutes)

            SubjectProgress(
                subject = subject,
                totalTopics = subjectTopics.size,
                completedTopics = completed,
                remainingMinutes = remainingMin,
                daysRemaining = daysLeft,
                recommendedMinutesPerDay = recommendedPerDay,
                isBehind = isBehind
            )
        }

        val totalRemaining = progressList.sumOf { it.remainingMinutes }
        val todayPlanned = topics
            .filter { !it.isCompleted && (it.scheduledDate == today || it.scheduledDate?.isBefore(today) == true) }
            .sumOf { it.estimatedMinutes }
        val overdueCount = topics.count { !it.isCompleted && it.scheduledDate != null && it.scheduledDate.isBefore(today) }

        val minRequiredDaily = progressList.sumOf { it.recommendedMinutesPerDay }
        val onTrack = minRequiredDaily <= dailyTargetMinutes && progressList.none { it.remainingMinutes > 0 && it.daysRemaining < 0 }

        return ScheduleSummary(
            totalRemainingMinutes = totalRemaining,
            todayPlannedMinutes = todayPlanned,
            dailyTargetMinutes = dailyTargetMinutes,
            overdueCount = overdueCount,
            onTrack = onTrack,
            subjectProgress = progressList
        )
    }
}
