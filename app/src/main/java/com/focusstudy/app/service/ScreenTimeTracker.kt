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
import com.focusstudy.app.data.UsageSource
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

    fun getActiveUsageSource(context: Context): UsageSource = when {
        hasUsageAccess(context) -> UsageSource.USAGE_STATS
        FocusSessionManager.isAccessibilityServiceEnabled(context) -> UsageSource.ACCESSIBILITY
        else -> UsageSource.NONE
    }

    fun getTodayUsageStats(
        context: Context,
        rules: List<BlockedAppRule>,
        db: StudyDatabase
    ): List<AppUsageStat> {
        val pm = context.packageManager
        val ruleMap = rules.associateBy { it.packageName }

        val durationsMs: Map<String, Long> = when (getActiveUsageSource(context)) {
            UsageSource.USAGE_STATS -> {
                val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
                val startOfDay = LocalDate.now()
                    .atStartOfDay(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli()
                computeForegroundDurations(usm, startOfDay, System.currentTimeMillis())
            }

            UsageSource.ACCESSIBILITY -> {
                getLocalUsageDurationsMsToday(db)
            }

            UsageSource.NONE -> return emptyList()
        }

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

    fun getUsageMinutesForPackageToday(
        context: Context,
        packageName: String,
        db: StudyDatabase
    ): Int {
        return when (getActiveUsageSource(context)) {
            UsageSource.USAGE_STATS -> {
                val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
                val startOfDay = LocalDate.now()
                    .atStartOfDay(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli()
                val ms = computeForegroundDurations(usm, startOfDay, System.currentTimeMillis())[packageName] ?: 0L
                (ms / 60_000L).toInt()
            }

            UsageSource.ACCESSIBILITY -> {
                val ms = getLocalUsageDurationsMsToday(db)[packageName] ?: 0L
                (ms / 60_000L).toInt()
            }

            UsageSource.NONE -> 0
        }
    }

    private fun getLocalUsageDurationsMsToday(db: StudyDatabase): Map<String, Long> {
        val today = LocalDate.now().toEpochDay()
        val totals = db.getAppUsageSecondsForDay(today)
            .mapValues { (_, sec) -> sec * 1000L }
            .toMutableMap()

        // Include live in-flight foreground session using monotonic elapsedRealtime
        val activePkg = FocusBlockerService.currentForegroundPackage
        val activeSince = FocusBlockerService.currentForegroundSinceElapsedMs
        if (!activePkg.isNullOrBlank() && activeSince > 0L) {
            val extraMs = (android.os.SystemClock.elapsedRealtime() - activeSince).coerceIn(0L, 4 * 60 * 60 * 1000L)
            totals[activePkg] = (totals[activePkg] ?: 0L) + extraMs
        }
        return totals
    }

    fun getLast7DaysUsage(context: Context, db: StudyDatabase): List<DayUsagePoint> {
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        val sevenDaysAgo = today.minusDays(6)
        val sinceMillis = sevenDaysAgo.atStartOfDay(zone).toInstant().toEpochMilli()
        val studyByDay = db.getFocusedMinutesByDay(sinceMillis)

        return when (getActiveUsageSource(context)) {
            UsageSource.USAGE_STATS -> {
                val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
                (0..6).map { offset ->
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

            UsageSource.ACCESSIBILITY -> {
                val dbTotals = db.getDailyAppUsageTotalsSince(sevenDaysAgo.toEpochDay())
                val activeSince = FocusBlockerService.currentForegroundSinceElapsedMs
                val activePkg = FocusBlockerService.currentForegroundPackage
                val liveExtraSec = if (!activePkg.isNullOrBlank() && !isSystemNoise(activePkg) && activeSince > 0L) {
                    ((android.os.SystemClock.elapsedRealtime() - activeSince) / 1000L).coerceIn(0L, 4 * 60 * 60L)
                } else {
                    0L
                }
                (0..6).map { offset ->
                    val date = sevenDaysAgo.plusDays(offset.toLong())
                    val sec = (dbTotals[date.toEpochDay()] ?: 0L) + if (date == today) liveExtraSec else 0L
                    DayUsagePoint(
                        date = date,
                        label = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(2),
                        totalMinutes = (sec / 60L).toInt(),
                        studyMinutes = studyByDay[date] ?: 0
                    )
                }
            }

            UsageSource.NONE -> {
                (0..6).map { offset ->
                    val date = sevenDaysAgo.plusDays(offset.toLong())
                    DayUsagePoint(
                        date = date,
                        label = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(2),
                        totalMinutes = 0,
                        studyMinutes = studyByDay[date] ?: 0
                    )
                }
            }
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
            if (pkg == context.packageName || isProtectedSystemApp(context, pkg)) return@mapNotNull null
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

    private val EXACT_PROTECTED_PACKAGES = setOf(
        "android",
        "com.android.settings",
        "com.android.systemui",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.samsung.android.dialer",
        "com.samsung.android.incallui",
        "com.android.emergency",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller"
    )

    @Volatile
    private var cachedProtectedPkgs: Set<String> = emptySet()

    @Volatile
    private var cachedProtectedAtMs: Long = 0L

    /**
     * Exact system-package allowlist using real OS role resolution (default launcher, default dialer,
     * active IME) instead of substring checks, preventing distracting apps from bypassing blocking
     * by putting words like "launcher" or "dialer" inside their package name.
     */
    fun isProtectedSystemApp(context: Context, pkg: String): Boolean {
        if (pkg in EXACT_PROTECTED_PACKAGES) return true
        val now = android.os.SystemClock.elapsedRealtime()
        if (cachedProtectedPkgs.isEmpty() || now - cachedProtectedAtMs > 60_000L) {
            val resolved = mutableSetOf<String>()
            runCatching {
                val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                context.packageManager.queryIntentActivities(homeIntent, 0)
                    .mapNotNull { it.activityInfo?.packageName }
                    .forEach { resolved.add(it) }
            }
            runCatching {
                val tm = context.getSystemService(Context.TELECOM_SERVICE) as? android.telecom.TelecomManager
                tm?.defaultDialerPackage?.let { resolved.add(it) }
            }
            runCatching {
                val ime = android.provider.Settings.Secure.getString(
                    context.contentResolver,
                    android.provider.Settings.Secure.DEFAULT_INPUT_METHOD
                )
                ime?.substringBefore('/')?.takeIf { it.isNotBlank() }?.let { resolved.add(it) }
            }
            cachedProtectedPkgs = resolved
            cachedProtectedAtMs = now
        }
        return pkg in cachedProtectedPkgs
    }

    private fun isSystemNoise(pkg: String): Boolean {
        return pkg == "android" || pkg == "com.android.systemui"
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
