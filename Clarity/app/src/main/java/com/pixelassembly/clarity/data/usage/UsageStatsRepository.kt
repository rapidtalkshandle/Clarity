package com.pixelassembly.clarity.data.usage

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import com.pixelassembly.clarity.data.local.AdultDomainBlocklist
import com.pixelassembly.clarity.data.model.AppUsageStat
import com.pixelassembly.clarity.data.model.BlockedApp
import com.pixelassembly.clarity.data.model.DailyReportPoint
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

class UsageStatsRepository(private val context: Context) {

    private val usageStatsManager: UsageStatsManager?
        get() = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager

    fun hasUsageAccessPermission(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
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

    fun getInstalledUserApps(blockedPackages: Set<String>): List<BlockedApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        val todayStats = getTodayAppUsageStats().associateBy { it.packageName }

        return resolved
            .asSequence()
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg in AdultDomainBlocklist.alwaysAllowedPackages) return@mapNotNull null
                val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkg }
                pkg to label
            }
            .distinctBy { it.first }
            .map { (pkg, label) ->
                val stat = todayStats[pkg]
                BlockedApp(
                    packageName = pkg,
                    appName = label,
                    isBlocked = pkg in blockedPackages,
                    todayMinutes = stat?.minutesToday ?: 0,
                    todayOpens = stat?.opensToday ?: 0
                )
            }
            .sortedWith(
                compareByDescending<BlockedApp> { it.isBlocked }
                    .thenByDescending { it.packageName in AdultDomainBlocklist.commonDistractingPackages }
                    .thenByDescending { it.todayMinutes }
                    .thenBy { it.appName.lowercase(Locale.getDefault()) }
            )
            .toList()
    }

    fun getAppLabel(packageName: String): String {
        return try {
            val pm = context.packageManager
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            pm.getApplicationLabel(appInfo).toString()
        } catch (_: Exception) {
            packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        }
    }

    fun getTodayAppUsageStats(): List<AppUsageStat> {
        if (!hasUsageAccessPermission()) return emptyList()
        val zone = ZoneId.systemDefault()
        val startOfDay = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
        val now = System.currentTimeMillis()
        return queryAppUsageRange(startOfDay, now)
    }

    fun getAppMinutesToday(packageName: String): Int {
        return getTodayAppUsageStats().firstOrNull { it.packageName == packageName }?.minutesToday ?: 0
    }

    fun getAppOpensTodayFromEvents(packageName: String): Int {
        return getTodayAppUsageStats().firstOrNull { it.packageName == packageName }?.opensToday ?: 0
    }

    fun get7DayScrollPoints(savedByDate: Map<String, Int>): Triple<List<DailyReportPoint>, Int?, Int> {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val hasPerm = hasUsageAccessPermission()
        val hourMinutes = IntArray(24)

        val points = (6 downTo 0).map { offset ->
            val date = today.minusDays(offset.toLong())
            val dateIso = date.toString()
            val label = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
            val scrollMin = if (hasPerm) {
                val startMs = date.atStartOfDay(zone).toInstant().toEpochMilli()
                val endMs = if (offset == 0) {
                    System.currentTimeMillis()
                } else {
                    date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                }
                val (dayMinutes, perHour) = queryTotalForegroundMinutesAndHours(startMs, endMs)
                for (h in 0 until 24) {
                    hourMinutes[h] += perHour[h]
                }
                dayMinutes
            } else {
                0
            }
            DailyReportPoint(
                dateIso = dateIso,
                dayLabel = label,
                scrollMinutes = scrollMin,
                savedMinutes = savedByDate[dateIso] ?: 0
            )
        }

        var hardestHour: Int? = null
        var hardestHourMinutes = 0
        for (h in 0 until 24) {
            if (hourMinutes[h] > hardestHourMinutes) {
                hardestHourMinutes = hourMinutes[h]
                hardestHour = h
            }
        }
        return Triple(points, hardestHour, hardestHourMinutes)
    }

    private fun queryAppUsageRange(startMillis: Long, endMillis: Long): List<AppUsageStat> {
        val usm = usageStatsManager ?: return emptyList()
        val events = runCatching { usm.queryEvents(startMillis, endMillis) }.getOrNull() ?: return emptyList()

        val lastResumeByPkg = mutableMapOf<String, Long>()
        val durationMsByPkg = mutableMapOf<String, Long>()
        val opensByPkg = mutableMapOf<String, Int>()
        val event = UsageEvents.Event()

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            if (pkg in AdultDomainBlocklist.alwaysAllowedPackages) continue
            if (isLauncherPackage(pkg)) continue

            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    lastResumeByPkg[pkg] = event.timeStamp
                    opensByPkg[pkg] = (opensByPkg[pkg] ?: 0) + 1
                }
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val resumedAt = lastResumeByPkg.remove(pkg)
                    if (resumedAt != null && event.timeStamp > resumedAt) {
                        val delta = (event.timeStamp - resumedAt).coerceAtMost(4 * 60 * 60_000L)
                        durationMsByPkg[pkg] = (durationMsByPkg[pkg] ?: 0L) + delta
                    }
                }
            }
        }

        // Fallback/supplement with queryUsageStats if events are sparse on some OEMs
        val stats = runCatching {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startMillis, endMillis)
        }.getOrNull().orEmpty()

        for (stat in stats) {
            val pkg = stat.packageName ?: continue
            if (pkg in AdultDomainBlocklist.alwaysAllowedPackages || isLauncherPackage(pkg)) continue
            val eventMs = durationMsByPkg[pkg] ?: 0L
            if (eventMs == 0L && stat.totalTimeInForeground > 0L) {
                durationMsByPkg[pkg] = stat.totalTimeInForeground
            }
        }

        val pm = context.packageManager
        return durationMsByPkg.entries
            .mapNotNull { (pkg, ms) ->
                val minutes = (ms / 60_000L).toInt()
                val opens = opensByPkg[pkg] ?: 0
                if (minutes <= 0 && opens <= 0) return@mapNotNull null
                if (!isLaunchableApp(pm, pkg)) return@mapNotNull null
                AppUsageStat(
                    packageName = pkg,
                    appName = getAppLabel(pkg),
                    minutesToday = minutes,
                    opensToday = opens
                )
            }
            .sortedByDescending { it.minutesToday }
    }

    private fun queryTotalForegroundMinutesAndHours(
        startMillis: Long,
        endMillis: Long
    ): Pair<Int, IntArray> {
        val usm = usageStatsManager ?: return 0 to IntArray(24)
        val events = runCatching { usm.queryEvents(startMillis, endMillis) }.getOrNull()
            ?: return 0 to IntArray(24)

        val zone = ZoneId.systemDefault()
        val lastResumeByPkg = mutableMapOf<String, Long>()
        var totalMs = 0L
        val hourMs = LongArray(24)
        val event = UsageEvents.Event()

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            if (pkg in AdultDomainBlocklist.alwaysAllowedPackages || isLauncherPackage(pkg)) continue

            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    lastResumeByPkg[pkg] = event.timeStamp
                }
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val resumedAt = lastResumeByPkg.remove(pkg)
                    if (resumedAt != null && event.timeStamp > resumedAt) {
                        val delta = (event.timeStamp - resumedAt).coerceAtMost(4 * 60 * 60_000L)
                        totalMs += delta
                        val hour = Instant.ofEpochMilli(resumedAt).atZone(zone).hour
                        hourMs[hour] += delta
                    }
                }
            }
        }

        val perHourMinutes = IntArray(24) { idx -> (hourMs[idx] / 60_000L).toInt() }
        return (totalMs / 60_000L).toInt() to perHourMinutes
    }

    private fun isLaunchableApp(pm: PackageManager, packageName: String): Boolean {
        return pm.getLaunchIntentForPackage(packageName) != null
    }

    private fun isLauncherPackage(packageName: String): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.resolveActivity(intent, 0)
        }
        val defaultLauncher = resolveInfo?.activityInfo?.packageName
        return packageName == defaultLauncher ||
            packageName.contains("launcher", ignoreCase = true)
    }
}
