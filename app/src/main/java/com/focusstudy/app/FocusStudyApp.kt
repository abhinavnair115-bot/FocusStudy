package com.focusstudy.app

import android.app.Application
import com.focusstudy.app.data.PreferencesManager
import com.focusstudy.app.data.StudyDatabase
import com.focusstudy.app.domain.StudyScheduler
import com.focusstudy.app.service.FocusSessionManager

class FocusStudyApp : Application() {
    lateinit var database: StudyDatabase
        private set
    lateinit var prefs: PreferencesManager
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = PreferencesManager(this)
        database = StudyDatabase(this)
        database.seedSampleDataIfNeeded(prefs)
        database.pruneOldData()

        // Ensure every incomplete topic has an initial date-oriented scheduled date
        val topics = database.getAllTopics()
        if (topics.any { !it.isCompleted && it.scheduledDate == null }) {
            val schedule = StudyScheduler.computeSchedule(
                subjects = database.getAllSubjects(),
                chapters = database.getAllChapters(),
                topics = topics,
                dailyBudgetMinutes = prefs.getDailyStudyGoalMinutes()
            )
            database.updateTopicScheduledDates(schedule)
        }

        FocusSessionManager.init(this)
    }
}
