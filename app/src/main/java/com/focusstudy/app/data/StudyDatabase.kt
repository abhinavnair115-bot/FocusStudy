package com.focusstudy.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

class StudyDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE subjects (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                target_date TEXT NOT NULL,
                color_hex INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE chapters (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                subject_id INTEGER NOT NULL,
                title TEXT NOT NULL,
                order_index INTEGER NOT NULL DEFAULT 0,
                FOREIGN KEY(subject_id) REFERENCES subjects(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE topics (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                chapter_id INTEGER NOT NULL,
                subject_id INTEGER NOT NULL,
                title TEXT NOT NULL,
                estimated_minutes INTEGER NOT NULL DEFAULT 45,
                difficulty TEXT NOT NULL DEFAULT 'MEDIUM',
                order_index INTEGER NOT NULL DEFAULT 0,
                is_completed INTEGER NOT NULL DEFAULT 0,
                scheduled_date TEXT,
                completed_at INTEGER,
                FOREIGN KEY(chapter_id) REFERENCES chapters(id) ON DELETE CASCADE,
                FOREIGN KEY(subject_id) REFERENCES subjects(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE blocked_apps (
                package_name TEXT PRIMARY KEY,
                app_name TEXT NOT NULL,
                is_blocked_focus INTEGER NOT NULL DEFAULT 1,
                daily_limit_minutes INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE search_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                query TEXT NOT NULL,
                answer TEXT NOT NULL,
                mode TEXT NOT NULL,
                topic_context TEXT,
                citations_json TEXT,
                search_queries_json TEXT,
                interaction_id TEXT,
                timestamp_millis INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE focus_sessions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                topic_id INTEGER,
                duration_minutes INTEGER NOT NULL,
                completed_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        createDailyUsageTable(db)
    }

    private fun createDailyUsageTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS daily_app_usage (
                epoch_day INTEGER NOT NULL,
                package_name TEXT NOT NULL,
                duration_seconds INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY(epoch_day, package_name)
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createDailyUsageTable(db)
        }
    }

    fun seedSampleDataIfNeeded(prefs: PreferencesManager) {
        if (prefs.isSeeded() || getAllSubjects().isNotEmpty()) return
        val today = LocalDate.now()

        val physicsId = insertSubject(Subject(name = "Physics", targetDate = today.plusDays(12), colorHex = 0xFF4F46E5L))
        val pCh1 = insertChapter(Chapter(subjectId = physicsId, title = "Electrostatics", orderIndex = 0))
        val pCh2 = insertChapter(Chapter(subjectId = physicsId, title = "Current Electricity", orderIndex = 1))
        insertTopic(StudyTopic(chapterId = pCh1, subjectId = physicsId, title = "Coulomb's Law & Superposition", estimatedMinutes = 40, difficulty = Difficulty.MEDIUM, orderIndex = 0))
        insertTopic(StudyTopic(chapterId = pCh1, subjectId = physicsId, title = "Electric Field & Gauss's Law", estimatedMinutes = 50, difficulty = Difficulty.HARD, orderIndex = 1))
        insertTopic(StudyTopic(chapterId = pCh1, subjectId = physicsId, title = "Electric Potential & Capacitors", estimatedMinutes = 45, difficulty = Difficulty.MEDIUM, orderIndex = 2))
        insertTopic(StudyTopic(chapterId = pCh2, subjectId = physicsId, title = "Ohm's Law & Drift Velocity", estimatedMinutes = 35, difficulty = Difficulty.EASY, orderIndex = 0))
        insertTopic(StudyTopic(chapterId = pCh2, subjectId = physicsId, title = "Kirchhoff's Laws & Circuits", estimatedMinutes = 50, difficulty = Difficulty.HARD, orderIndex = 1))

        val mathId = insertSubject(Subject(name = "Calculus", targetDate = today.plusDays(16), colorHex = 0xFF0D9488L))
        val mCh1 = insertChapter(Chapter(subjectId = mathId, title = "Integration Techniques", orderIndex = 0))
        val mCh2 = insertChapter(Chapter(subjectId = mathId, title = "Differential Equations", orderIndex = 1))
        insertTopic(StudyTopic(chapterId = mCh1, subjectId = mathId, title = "Substitution & By Parts", estimatedMinutes = 45, difficulty = Difficulty.MEDIUM, orderIndex = 0, isCompleted = true, completedAtMillis = System.currentTimeMillis()))
        insertTopic(StudyTopic(chapterId = mCh1, subjectId = mathId, title = "Partial Fractions Practice", estimatedMinutes = 40, difficulty = Difficulty.MEDIUM, orderIndex = 1))
        insertTopic(StudyTopic(chapterId = mCh2, subjectId = mathId, title = "First-Order Linear ODEs", estimatedMinutes = 50, difficulty = Difficulty.HARD, orderIndex = 0))

        val chemId = insertSubject(Subject(name = "Chemistry", targetDate = today.plusDays(10), colorHex = 0xFFD97706L))
        val cCh1 = insertChapter(Chapter(subjectId = chemId, title = "Thermodynamics", orderIndex = 0))
        insertTopic(StudyTopic(chapterId = cCh1, subjectId = chemId, title = "Enthalpy & Hess's Law", estimatedMinutes = 35, difficulty = Difficulty.EASY, orderIndex = 0))
        insertTopic(StudyTopic(chapterId = cCh1, subjectId = chemId, title = "Entropy & Gibbs Free Energy", estimatedMinutes = 45, difficulty = Difficulty.HARD, orderIndex = 1))

        // Common default distracting apps list (only active if installed on device & Accessibility enabled)
        upsertBlockedApp(BlockedAppRule("com.instagram.android", "Instagram", isBlockedDuringFocus = true, dailyLimitMinutes = 30))
        upsertBlockedApp(BlockedAppRule("com.zhiliaoapp.musically", "TikTok", isBlockedDuringFocus = true, dailyLimitMinutes = 20))
        upsertBlockedApp(BlockedAppRule("com.google.android.youtube", "YouTube", isBlockedDuringFocus = false, dailyLimitMinutes = 60))
        upsertBlockedApp(BlockedAppRule("com.reddit.frontpage", "Reddit", isBlockedDuringFocus = true, dailyLimitMinutes = 30))

        prefs.markSeeded()
    }

    // ---- Subjects ----
    fun insertSubject(subject: Subject): Long {
        val cv = ContentValues().apply {
            put("name", subject.name)
            put("target_date", subject.targetDate.toString())
            put("color_hex", subject.colorHex)
        }
        return writableDatabase.insert("subjects", null, cv)
    }

    fun updateSubjectTargetDate(subjectId: Long, targetDate: LocalDate) {
        val cv = ContentValues().apply { put("target_date", targetDate.toString()) }
        writableDatabase.update("subjects", cv, "id = ?", arrayOf(subjectId.toString()))
    }

    fun deleteSubject(subjectId: Long) {
        writableDatabase.delete("subjects", "id = ?", arrayOf(subjectId.toString()))
    }

    fun getAllSubjects(): List<Subject> {
        val list = mutableListOf<Subject>()
        readableDatabase.rawQuery("SELECT id, name, target_date, color_hex FROM subjects ORDER BY target_date ASC", null).use { c ->
            while (c.moveToNext()) {
                list.add(
                    Subject(
                        id = c.getLong(0),
                        name = c.getString(1),
                        targetDate = LocalDate.parse(c.getString(2)),
                        colorHex = c.getLong(3)
                    )
                )
            }
        }
        return list
    }

    // ---- Chapters ----
    fun insertChapter(chapter: Chapter): Long {
        val cv = ContentValues().apply {
            put("subject_id", chapter.subjectId)
            put("title", chapter.title)
            put("order_index", chapter.orderIndex)
        }
        return writableDatabase.insert("chapters", null, cv)
    }

    fun deleteChapter(chapterId: Long) {
        writableDatabase.delete("chapters", "id = ?", arrayOf(chapterId.toString()))
    }

    fun getAllChapters(): List<Chapter> {
        val list = mutableListOf<Chapter>()
        readableDatabase.rawQuery("SELECT id, subject_id, title, order_index FROM chapters ORDER BY subject_id, order_index ASC, id ASC", null).use { c ->
            while (c.moveToNext()) {
                list.add(Chapter(c.getLong(0), c.getLong(1), c.getString(2), c.getInt(3)))
            }
        }
        return list
    }

    // ---- Topics ----
    fun insertTopic(topic: StudyTopic): Long {
        val cv = ContentValues().apply {
            put("chapter_id", topic.chapterId)
            put("subject_id", topic.subjectId)
            put("title", topic.title)
            put("estimated_minutes", topic.estimatedMinutes)
            put("difficulty", topic.difficulty.name)
            put("order_index", topic.orderIndex)
            put("is_completed", if (topic.isCompleted) 1 else 0)
            put("scheduled_date", topic.scheduledDate?.toString())
            put("completed_at", topic.completedAtMillis)
        }
        return writableDatabase.insert("topics", null, cv)
    }

    fun getAllTopics(): List<StudyTopic> {
        val list = mutableListOf<StudyTopic>()
        readableDatabase.rawQuery(
            "SELECT id, chapter_id, subject_id, title, estimated_minutes, difficulty, order_index, is_completed, scheduled_date, completed_at FROM topics ORDER BY subject_id, chapter_id, order_index ASC, id ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val dateStr = if (c.isNull(8)) null else c.getString(8)
                val completedAt = if (c.isNull(9)) null else c.getLong(9)
                list.add(
                    StudyTopic(
                        id = c.getLong(0),
                        chapterId = c.getLong(1),
                        subjectId = c.getLong(2),
                        title = c.getString(3),
                        estimatedMinutes = c.getInt(4),
                        difficulty = Difficulty.fromString(c.getString(5)),
                        orderIndex = c.getInt(6),
                        isCompleted = c.getInt(7) == 1,
                        scheduledDate = dateStr?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                        completedAtMillis = completedAt
                    )
                )
            }
        }
        return list
    }

    fun setTopicCompleted(topicId: Long, completed: Boolean) {
        val cv = ContentValues().apply {
            put("is_completed", if (completed) 1 else 0)
            put("completed_at", if (completed) System.currentTimeMillis() else null)
        }
        writableDatabase.update("topics", cv, "id = ?", arrayOf(topicId.toString()))
    }

    fun updateTopicScheduledDates(updates: Map<Long, LocalDate>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            updates.forEach { (topicId, date) ->
                val cv = ContentValues().apply { put("scheduled_date", date.toString()) }
                db.update("topics", cv, "id = ?", arrayOf(topicId.toString()))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun deleteTopic(topicId: Long) {
        writableDatabase.delete("topics", "id = ?", arrayOf(topicId.toString()))
    }

    // ---- Blocked Apps ----
    fun upsertBlockedApp(rule: BlockedAppRule) {
        val cv = ContentValues().apply {
            put("package_name", rule.packageName)
            put("app_name", rule.appName)
            put("is_blocked_focus", if (rule.isBlockedDuringFocus) 1 else 0)
            put("daily_limit_minutes", rule.dailyLimitMinutes)
        }
        writableDatabase.insertWithOnConflict("blocked_apps", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getBlockedApps(): List<BlockedAppRule> {
        val list = mutableListOf<BlockedAppRule>()
        readableDatabase.rawQuery(
            "SELECT package_name, app_name, is_blocked_focus, daily_limit_minutes FROM blocked_apps ORDER BY app_name ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    BlockedAppRule(
                        packageName = c.getString(0),
                        appName = c.getString(1),
                        isBlockedDuringFocus = c.getInt(2) == 1,
                        dailyLimitMinutes = c.getInt(3)
                    )
                )
            }
        }
        return list
    }

    // ---- Focus Sessions ----
    fun recordFocusSession(topicId: Long?, durationMinutes: Int) {
        val cv = ContentValues().apply {
            put("topic_id", topicId)
            put("duration_minutes", durationMinutes)
            put("completed_at", System.currentTimeMillis())
        }
        writableDatabase.insert("focus_sessions", null, cv)
    }

    fun getFocusedMinutesSince(sinceMillis: Long): Int {
        readableDatabase.rawQuery(
            "SELECT COALESCE(SUM(duration_minutes), 0) FROM focus_sessions WHERE completed_at >= ?",
            arrayOf(sinceMillis.toString())
        ).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun getFocusedMinutesByDay(sinceMillis: Long): Map<LocalDate, Int> {
        val result = mutableMapOf<LocalDate, Int>()
        readableDatabase.rawQuery(
            "SELECT duration_minutes, completed_at FROM focus_sessions WHERE completed_at >= ?",
            arrayOf(sinceMillis.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val mins = c.getInt(0)
                val ts = c.getLong(1)
                val day = java.time.Instant.ofEpochMilli(ts)
                    .atZone(java.time.ZoneId.systemDefault())
                    .toLocalDate()
                result[day] = (result[day] ?: 0) + mins
            }
        }
        return result
    }

    // ---- AI Search History ----
    fun insertSearchMessage(msg: SearchMessage): Long {
        val citationsArr = JSONArray().apply {
            msg.citations.forEach {
                put(JSONObject().put("title", it.title).put("url", it.url))
            }
        }
        val queriesArr = JSONArray().apply {
            msg.searchQueries.forEach { put(it) }
        }
        val cv = ContentValues().apply {
            put("query", msg.query)
            put("answer", msg.answer)
            put("mode", msg.mode.name)
            put("topic_context", msg.topicContext)
            put("citations_json", citationsArr.toString())
            put("search_queries_json", queriesArr.toString())
            put("interaction_id", msg.interactionId)
            put("timestamp_millis", msg.timestampMillis)
        }
        return writableDatabase.insert("search_history", null, cv)
    }

    fun getSearchHistory(limit: Int = 30): List<SearchMessage> {
        val list = mutableListOf<SearchMessage>()
        readableDatabase.rawQuery(
            "SELECT id, query, answer, mode, topic_context, citations_json, search_queries_json, interaction_id, timestamp_millis FROM search_history ORDER BY timestamp_millis DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val citations = mutableListOf<Citation>()
                val citJson = if (c.isNull(5)) "[]" else c.getString(5)
                runCatching {
                    val arr = JSONArray(citJson)
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        citations.add(Citation(obj.optString("title"), obj.optString("url")))
                    }
                }
                val queries = mutableListOf<String>()
                val qJson = if (c.isNull(6)) "[]" else c.getString(6)
                runCatching {
                    val arr = JSONArray(qJson)
                    for (i in 0 until arr.length()) {
                        queries.add(arr.getString(i))
                    }
                }
                val mode = StudyMode.entries.firstOrNull { it.name == c.getString(3) } ?: StudyMode.EXPLAIN
                list.add(
                    SearchMessage(
                        id = c.getLong(0),
                        query = c.getString(1),
                        answer = c.getString(2),
                        mode = mode,
                        topicContext = if (c.isNull(4)) null else c.getString(4),
                        citations = citations,
                        searchQueries = queries,
                        interactionId = if (c.isNull(7)) null else c.getString(7),
                        timestampMillis = c.getLong(8)
                    )
                )
            }
        }
        return list
    }

    fun clearSearchHistory() {
        writableDatabase.delete("search_history", null, null)
    }

    // ---- Local App Usage Fallback (recorded by FocusBlockerService when Usage Access is unavailable) ----
    fun addAppUsageSeconds(epochDay: Long, packageName: String, seconds: Long) {
        if (seconds <= 0L) return
        writableDatabase.execSQL(
            """
            INSERT INTO daily_app_usage (epoch_day, package_name, duration_seconds)
            VALUES (?, ?, ?)
            ON CONFLICT(epoch_day, package_name)
            DO UPDATE SET duration_seconds = duration_seconds + excluded.duration_seconds
            """.trimIndent(),
            arrayOf<Any>(epochDay, packageName, seconds)
        )
    }

    fun getAppUsageSecondsForDay(epochDay: Long): Map<String, Long> {
        val map = mutableMapOf<String, Long>()
        readableDatabase.rawQuery(
            "SELECT package_name, duration_seconds FROM daily_app_usage WHERE epoch_day = ?",
            arrayOf(epochDay.toString())
        ).use { c ->
            while (c.moveToNext()) {
                map[c.getString(0)] = c.getLong(1)
            }
        }
        return map
    }

    fun getDailyAppUsageTotalsSince(sinceEpochDay: Long): Map<Long, Long> {
        val map = mutableMapOf<Long, Long>()
        readableDatabase.rawQuery(
            "SELECT epoch_day, SUM(duration_seconds) FROM daily_app_usage WHERE epoch_day >= ? GROUP BY epoch_day",
            arrayOf(sinceEpochDay.toString())
        ).use { c ->
            while (c.moveToNext()) {
                map[c.getLong(0)] = c.getLong(1)
            }
        }
        return map
    }

    fun pruneOldData() {
        val cutoffDay = java.time.LocalDate.now().minusDays(90).toEpochDay()
        runCatching {
            writableDatabase.delete("daily_app_usage", "epoch_day < ?", arrayOf(cutoffDay.toString()))
            writableDatabase.execSQL(
                """
                DELETE FROM search_history
                WHERE id NOT IN (
                    SELECT id FROM search_history ORDER BY timestamp_millis DESC LIMIT 100
                )
                """.trimIndent()
            )
        }
    }

    companion object {
        private const val DB_NAME = "focusstudy.db"
        private const val DB_VERSION = 2
    }
}
