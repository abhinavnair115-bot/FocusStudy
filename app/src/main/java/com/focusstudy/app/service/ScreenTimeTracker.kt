package com.focusstudy.app.service

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import com.focusstudy.app.data.AppCategory
import com.focusstudy.app.data.AppUsageStat
import com.focusstudy.app.data.BlockedAppRule
import com.focusstudy.app.data.DayUsagePoint
import com.focusstudy.app.data.InstalledAppInfo
import com.focusstudy.app.data.StudyDatabase
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

object ScreenTimeTracker {

    fun hasUsageAccess(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun getTodayUsageStats(
        context: Context,
        rules: List<BlockedAppRule>
    ): List<AppUsageStat> {
        if (!hasUsageAccess(context)) return emptyList()

        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val pm = context.packageManager
        val startOfDay = LocalDate.now()
            .atStartOfDay(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        val now = System.currentTimeMillis()

        val durationsMs = computeForegroundDurations(usm, startOfDay, now)
        val ruleMap = rules.associateBy { it.packageName }

        return durationsMs.entries
            .mapNotNull { (pkg, ms) ->
                val minutes = (ms / 60_000L).toInt()
                if (minutes <= 0) return@mapNotNull null
                if (isSystemNoise(pkg)) return@mapNotNull null
                val appName = resolveAppName(pm, pkg)
                AppUsageStat(
                    packageName = pkg,
                    appName = appName,
                    totalMinutesToday = minutes,
                    category = categorizeApp(pkg, appName),
                    dailyLimitMinutes = ruleMap[pkg]?.dailyLimitMinutes ?: 0
                )
            }
            .sortedByDescending { it.totalMinutesToday }
    }

    fun getUsageMinutesForPackageToday(context: Context, packageName: String): Int {
        if (!hasUsageAccess(context)) return 0
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val startOfDay = LocalDate.now()
            .atStartOfDay(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        val now = System.currentTimeMillis()
        val ms = computeForegroundDurations(usm, startOfDay, now)[packageName] ?: 0L
        return (ms / 60_000L).toInt()
    }

    fun getLast7DaysUsage(context: Context, db: StudyDatabase): List<DayUsagePoint> {
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        val sevenDaysAgo = today.minusDays(6)
        val sinceMillis = sevenDaysAgo.atStartOfDay(zone).toInstant().toEpochMilli()
        val studyByDay = db.getFocusedMinutesByDay(sinceMillis)

        if (!hasUsageAccess(context)) {
            return (0..6).map { offset ->
                val date = sevenDaysAgo.plusDays(offset.toLong())
                DayUsagePoint(
                    date = date,
                    label = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(2),
                    totalMinutes = 0,
                    studyMinutes = studyByDay[date] ?: 0
                )
            }
        }

        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        return (0..6).map { offset ->
            val date = sevenDaysAgo.plusDays(offset.toLong())
            val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = if (date == today) {
                System.currentTimeMillis()
            } else {
                date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            }
            val totalMs = computeForegroundDurations(usm, start, end)
                .filterKeys { !isSystemNoise(it) }
                .values
                .sum()
            DayUsagePoint(
                date = date,
                label = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(2),
                totalMinutes = (totalMs / 60_000L).toInt(),
                studyMinutes = studyByDay[date] ?: 0
            )
        }
    }

    private fun computeForegroundDurations(
        usm: UsageStatsManager,
        startMillis: Long,
        endMillis: Long
    ): Map<String, Long> {
        val totals = mutableMapOf<String, Long>()
        val lastResumed = mutableMapOf<String, Long>()

        val events = usm.queryEvents(startMillis, endMillis)
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    lastResumed[pkg] = event.timeStamp
                }
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val start = lastResumed.remove(pkg)
                    if (start != null && event.timeStamp > start) {
                        val delta = (event.timeStamp - start).coerceAtMost(4 * 60 * 60 * 1000L)
                        totals[pkg] = (totals[pkg] ?: 0L) + delta
                    }
                }
            }
        }
        // Account for currently active foreground app
        lastResumed.forEach { (pkg, start) ->
            if (endMillis > start) {
                val delta = (endMillis - start).coerceAtMost(2 * 60 * 60 * 1000L)
                totals[pkg] = (totals[pkg] ?: 0L) + delta
            }
        }
        return totals
    }

    fun getInstalledLaunchableApps(context: Context): List<InstalledAppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = pm.queryIntentActivities(intent, 0)
        val seen = mutableSetOf<String>()

        return resolved.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (!seen.add(pkg)) return@mapNotNull null
            if (pkg == context.packageName || isProtectedSystemApp(pkg)) return@mapNotNull null
            val name = info.loadLabel(pm).toString().ifBlank { resolveAppName(pm, pkg) }
            InstalledAppInfo(
                packageName = pkg,
                appName = name,
                category = categorizeApp(pkg, name)
            )
        }.sortedBy { it.appName.lowercase() }
    }

    fun resolveAppName(pm: PackageManager, packageName: String): String {
        return try {
            val ai: ApplicationInfo = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(ai).toString()
        } catch (_: Exception) {
            packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        }
    }

    fun isProtectedSystemApp(pkg: String): Boolean {
        val lower = pkg.lowercase()
        return lower == "com.android.settings" ||
            lower == "com.android.systemui" ||
            lower.contains("launcher") ||
            lower.contains("trebuchet") ||
            lower.contains("dialer") ||
            lower.contains("telecom") ||
            lower.contains("emergency") ||
            lower.contains("inputmethod") ||
            lower.contains("permissioncontroller")
    }

    private fun isSystemNoise(pkg: String): Boolean {
        val lower = pkg.lowercase()
        return lower == "com.android.systemui" ||
            lower.contains("launcher") ||
            lower == "android"
    }

    fun categorizeApp(pkg: String, appName: String): AppCategory {
        val s = "$pkg $appName".lowercase()
        return when {
            listOf(
                "focusstudy", "quizlet", "anki", "khan", "coursera", "duolingo",
                "notion", "obsidian", "classroom", "docs", "pdf", "reader", "kindle",
                "study", "learn", "math", "wolfram", "canvas", "udemy", "edx"
            ).any { s.contains(it) } -> AppCategory.STUDY

            listOf(
                "instagram", "tiktok", "musically", "snapchat", "facebook",
                "twitter", "x.android", "reddit", "threads", "discord", "whatsapp",
                "telegram", "pinterest", "tumblr"
            ).any { s.contains(it) } -> AppCategory.SOCIAL

            listOf(
                "youtube", "netflix", "primevideo", "hotstar", "disney",
                "twitch", "spotify", "vimeo", "mxtech", "vlc"
            ).any { s.contains(it) } -> AppCategory.VIDEO

            listOf(
                "game", "clash", "pubg", "bgmi", "roblox", "minecraft",
                "freefire", "cod", "brawl", "genshin", "chess", "candy"
            ).any { s.contains(it) } -> AppCategory.GAMES

            else -> AppCategory.OTHER
        }
    }
}
