package com.pixelassembly.clarity.data

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import com.pixelassembly.clarity.data.local.AdultDomainBlocklist
import com.pixelassembly.clarity.data.local.ClarityDatabaseHelper
import com.pixelassembly.clarity.data.local.ClarityPreferences
import com.pixelassembly.clarity.data.model.ActiveSession
import com.pixelassembly.clarity.data.model.AppUsageStat
import com.pixelassembly.clarity.data.model.BlockedApp
import com.pixelassembly.clarity.data.model.BlockedDomain
import com.pixelassembly.clarity.data.model.ClaritySettings
import com.pixelassembly.clarity.data.model.PauseTriggerReason
import com.pixelassembly.clarity.data.model.PendingChangeType
import com.pixelassembly.clarity.data.model.PendingCoolOff
import com.pixelassembly.clarity.data.model.ProtectionStatus
import com.pixelassembly.clarity.data.model.ScheduleBlock
import com.pixelassembly.clarity.data.model.TimeMadeReal
import com.pixelassembly.clarity.data.model.WeeklyReport
import com.pixelassembly.clarity.data.usage.UsageStatsRepository
import com.pixelassembly.clarity.service.ClarityAccessibilityService
import com.pixelassembly.clarity.widget.Top3AppsWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

data class PauseEvaluation(
    val shouldPause: Boolean,
    val triggerReason: PauseTriggerReason,
    val appName: String,
    val opensToday: Int,
    val minutesToday: Int,
    val maxOpensPerDay: Int,
    val maxMinutesPerDay: Int,
    val holdSeconds: Int,
    val allowanceExhausted: Boolean,
    val activeScheduleName: String? = null,
    val emergencyUnlocksRemaining: Int = 0
)

class ClarityRepository(private val context: Context) {

    val preferences = ClarityPreferences(context)
    val db = ClarityDatabaseHelper(context)
    val usageStats = UsageStatsRepository(context)

    private val _blockedApps = MutableStateFlow<List<BlockedApp>>(emptyList())
    val blockedAppsFlow = _blockedApps.asStateFlow()

    private val _blockedDomains = MutableStateFlow<List<BlockedDomain>>(emptyList())
    val blockedDomainsFlow = _blockedDomains.asStateFlow()

    private val _schedules = MutableStateFlow<List<ScheduleBlock>>(emptyList())
    val schedulesFlow = _schedules.asStateFlow()

    private val _todayUsage = MutableStateFlow<List<AppUsageStat>>(emptyList())
    val todayUsageFlow = _todayUsage.asStateFlow()

    private val _weeklyReport = MutableStateFlow(
        WeeklyReport(0, 0, null, 0, null, 0, emptyList())
    )
    val weeklyReportFlow = _weeklyReport.asStateFlow()

    val settingsFlow: Flow<ClaritySettings> = combine(
        preferences.settingsFlow,
        _schedules
    ) { settings, _ ->
        settings.copy(totalMinutesSaved = db.getTotalSavedMinutesAllTime())
    }

    val activeSessionFlow: Flow<ActiveSession?> = preferences.activeSessionFlow

    suspend fun refreshAll() = withContext(Dispatchers.IO) {
        preferences.applyDuePendingChanges()
        preferences.syncDailyStreak()
        val blockedSet = db.getBlockedPackageSet()
        _blockedApps.value = usageStats.getInstalledUserApps(blockedSet)
        _blockedDomains.value = db.getBlockedDomains()
        _schedules.value = db.getSchedules()

        val usageList = usageStats.getTodayAppUsageStats()
        _todayUsage.value = usageList

        val today = LocalDate.now()
        val dates = (6 downTo 0).map { today.minusDays(it.toLong()).toString() }
        val savedMap = db.getSavedMinutesForDates(dates)
        val (points, usageHardestHour, usageHardestMinutes) = usageStats.get7DayScrollPoints(savedMap)
        val (pauseHardestHour, _) = db.getHardestHourLast7Days(dates.first())

        val totalScroll = points.sumOf { it.scrollMinutes }
        val totalSaved = points.sumOf { it.savedMinutes }
        val mostOpened = usageList.maxByOrNull { it.opensToday }
            ?: usageList.maxByOrNull { it.minutesToday }

        _weeklyReport.value = WeeklyReport(
            totalScrollMinutes = totalScroll,
            totalSavedMinutes = totalSaved,
            hardestHour = usageHardestHour ?: pauseHardestHour,
            hardestHourMinutes = usageHardestMinutes,
            mostOpenedAppName = mostOpened?.appName,
            mostOpenedCount = mostOpened?.opensToday ?: 0,
            dailyPoints = points
        )

        runCatching { Top3AppsWidget.refreshWidget(context) }
    }

    fun getTimeMadeRealToday(): TimeMadeReal {
        val blockedSet = db.getBlockedPackageSet()
        val usage = _todayUsage.value
        val trackedMinutes = if (blockedSet.isNotEmpty()) {
            usage.filter { it.packageName in blockedSet }.sumOf { it.minutesToday }
        } else {
            usage.sumOf { it.minutesToday }
        }
        return TimeMadeReal.fromDailyMinutes(trackedMinutes)
    }

    fun getTop3AppsToday(): List<AppUsageStat> {
        return _todayUsage.value.take(3)
    }

    fun getProtectionStatus(settings: ClaritySettings): ProtectionStatus {
        val now = System.currentTimeMillis()
        val urgeActive = settings.urgeShieldUntilMillis > now
        val remainingSec = if (urgeActive) {
            ((settings.urgeShieldUntilMillis - now) / 1000L).toInt().coerceAtLeast(1)
        } else {
            0
        }
        return ProtectionStatus(
            accessibilityEnabled = isAccessibilityServiceEnabled(),
            usageAccessEnabled = usageStats.hasUsageAccessPermission(),
            notificationsEnabled = hasNotificationPermission(),
            activeSchedule = getActiveScheduleNow(),
            urgeShieldActive = urgeActive,
            urgeShieldRemainingSeconds = remainingSec,
            adultFilterEnabled = settings.adultFilterEnabled
        )
    }

    fun isAccessibilityServiceEnabled(): Boolean {
        if (ClarityAccessibilityService.isRunning) return true
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val enabledServices = am?.getEnabledAccessibilityServiceList(
            AccessibilityServiceInfo.FEEDBACK_ALL_MASK
        )
        if (enabledServices?.any {
                it.resolveInfo?.serviceInfo?.packageName == context.packageName
            } == true
        ) {
            return true
        }
        val settingValue = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return settingValue.contains(context.packageName)
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun getActiveScheduleNow(): ScheduleBlock? {
        val nowTime = LocalTime.now()
        val minuteOfDay = nowTime.hour * 60 + nowTime.minute
        // Monday=0 .. Sunday=6
        val dayIndex = when (LocalDate.now().dayOfWeek) {
            DayOfWeek.MONDAY -> 0
            DayOfWeek.TUESDAY -> 1
            DayOfWeek.WEDNESDAY -> 2
            DayOfWeek.THURSDAY -> 3
            DayOfWeek.FRIDAY -> 4
            DayOfWeek.SATURDAY -> 5
            DayOfWeek.SUNDAY -> 6
        }
        return db.getSchedules().firstOrNull { it.isActiveNow(minuteOfDay, dayIndex) }
    }

    fun getPendingCoolOffs(settings: ClaritySettings): List<PendingCoolOff> {
        val now = System.currentTimeMillis()
        val list = mutableListOf<PendingCoolOff>()
        if (settings.pendingMaxOpens != null &&
            settings.pendingMaxOpensEffectiveAt != null &&
            settings.pendingMaxOpensEffectiveAt > now
        ) {
            list.add(
                PendingCoolOff(
                    type = PendingChangeType.MAX_OPENS,
                    label = "Daily open limit increase",
                    targetDescription = "${settings.maxOpensPerDay} → ${settings.pendingMaxOpens} opens/day",
                    effectiveAtMillis = settings.pendingMaxOpensEffectiveAt
                )
            )
        }
        if (settings.pendingMaxMinutes != null &&
            settings.pendingMaxMinutesEffectiveAt != null &&
            settings.pendingMaxMinutesEffectiveAt > now
        ) {
            list.add(
                PendingCoolOff(
                    type = PendingChangeType.MAX_MINUTES,
                    label = "Daily minute limit increase",
                    targetDescription = "${settings.maxMinutesPerDay} → ${settings.pendingMaxMinutes} min/day",
                    effectiveAtMillis = settings.pendingMaxMinutesEffectiveAt
                )
            )
        }
        if (settings.pendingAdultFilterOffEffectiveAt != null &&
            settings.pendingAdultFilterOffEffectiveAt > now
        ) {
            list.add(
                PendingCoolOff(
                    type = PendingChangeType.ADULT_FILTER_OFF,
                    label = "Turn off adult site protection",
                    targetDescription = "Protection stays active until cool-off ends",
                    effectiveAtMillis = settings.pendingAdultFilterOffEffectiveAt
                )
            )
        }
        return list
    }

    suspend fun evaluateAppOpen(packageName: String): PauseEvaluation = withContext(Dispatchers.IO) {
        preferences.applyDuePendingChanges()
        val settings = preferences.getSettingsSnapshot()
        val now = System.currentTimeMillis()
        val appName = usageStats.getAppLabel(packageName)

        // 1. Urge Shield blocks chosen apps AND all supported browsers
        if (settings.urgeShieldUntilMillis > now) {
            return@withContext PauseEvaluation(
                shouldPause = true,
                triggerReason = PauseTriggerReason.URGE_SHIELD,
                appName = appName,
                opensToday = 0,
                minutesToday = 0,
                maxOpensPerDay = settings.maxOpensPerDay,
                maxMinutesPerDay = settings.maxMinutesPerDay,
                holdSeconds = 0,
                allowanceExhausted = true,
                emergencyUnlocksRemaining = 0
            )
        }

        // 2. Active unlocked session allows entry
        val activeSession = preferences.getActiveSessionSnapshot()
        if (activeSession != null && activeSession.packageName == packageName && activeSession.isValid(now)) {
            return@withContext PauseEvaluation(
                shouldPause = false,
                triggerReason = PauseTriggerReason.APP_PAUSE,
                appName = appName,
                opensToday = 0,
                minutesToday = 0,
                maxOpensPerDay = settings.maxOpensPerDay,
                maxMinutesPerDay = settings.maxMinutesPerDay,
                holdSeconds = 10,
                allowanceExhausted = false,
                emergencyUnlocksRemaining = settings.emergencyUnlocksRemaining
            )
        }

        // Use Clarity's recorded opens today so internal Activity transitions inside an app
        // don't artificially inflate the first pause past 10 seconds.
        val opensToday = db.getOpensTodayForApp(packageName)
        val minutesToday = usageStats.getAppMinutesToday(packageName)

        val activeSchedule = getActiveScheduleNow()
        if (activeSchedule != null && activeSchedule.isStrict) {
            return@withContext PauseEvaluation(
                shouldPause = true,
                triggerReason = PauseTriggerReason.SCHEDULE_BLOCK,
                appName = appName,
                opensToday = opensToday,
                minutesToday = minutesToday,
                maxOpensPerDay = settings.maxOpensPerDay,
                maxMinutesPerDay = settings.maxMinutesPerDay,
                holdSeconds = 10 + opensToday * 5,
                allowanceExhausted = true,
                activeScheduleName = activeSchedule.name,
                emergencyUnlocksRemaining = settings.emergencyUnlocksRemaining
            )
        }

        val exhausted = opensToday >= settings.maxOpensPerDay ||
            minutesToday >= settings.maxMinutesPerDay

        // Growing wait (V1): 10s base + 5s for each extra open that day
        val holdSeconds = (10 + opensToday * 5).coerceAtMost(45)

        PauseEvaluation(
            shouldPause = true,
            triggerReason = if (exhausted) {
                PauseTriggerReason.ALLOWANCE_EXHAUSTED
            } else {
                PauseTriggerReason.APP_PAUSE
            },
            appName = appName,
            opensToday = opensToday,
            minutesToday = minutesToday,
            maxOpensPerDay = settings.maxOpensPerDay,
            maxMinutesPerDay = settings.maxMinutesPerDay,
            holdSeconds = holdSeconds,
            allowanceExhausted = exhausted,
            activeScheduleName = activeSchedule?.name,
            emergencyUnlocksRemaining = settings.emergencyUnlocksRemaining
        )
    }

    suspend fun checkBlockedUrl(urlBarText: String): String? = withContext(Dispatchers.IO) {
        preferences.applyDuePendingChanges()
        val settings = preferences.getSettingsSnapshot()

        // Check user custom domains
        val customDomains = db.getBlockedDomains()
        val matchedCustom = customDomains.firstOrNull {
            AdultDomainBlocklist.matchesDomain(urlBarText, it.domain)
        }
        if (matchedCustom != null) {
            return@withContext matchedCustom.domain
        }

        // Check maintained adult site filter
        if (settings.adultFilterEnabled) {
            val matchedAdult = AdultDomainBlocklist.matchesAdultFilter(urlBarText)
            if (matchedAdult != null) {
                return@withContext matchedAdult
            }
        }
        null
    }

    suspend fun toggleAppBlocked(packageName: String, appName: String, blocked: Boolean) {
        withContext(Dispatchers.IO) {
            db.setAppBlocked(packageName, appName, blocked)
            _blockedApps.value = usageStats.getInstalledUserApps(db.getBlockedPackageSet())
        }
    }

    suspend fun addBlockedDomain(domain: String, isAdult: Boolean = false): Boolean {
        return withContext(Dispatchers.IO) {
            val added = db.addBlockedDomain(domain, isAdult)
            if (added) {
                _blockedDomains.value = db.getBlockedDomains()
            }
            added
        }
    }

    suspend fun removeBlockedDomain(domainId: Long) {
        withContext(Dispatchers.IO) {
            db.removeBlockedDomain(domainId)
            _blockedDomains.value = db.getBlockedDomains()
        }
    }

    suspend fun upsertSchedule(schedule: ScheduleBlock) {
        withContext(Dispatchers.IO) {
            db.upsertSchedule(schedule)
            _schedules.value = db.getSchedules()
        }
    }

    suspend fun deleteSchedule(scheduleId: Long) {
        withContext(Dispatchers.IO) {
            db.deleteSchedule(scheduleId)
            _schedules.value = db.getSchedules()
        }
    }

    suspend fun recordClosedOnPause(packageName: String, appName: String) {
        withContext(Dispatchers.IO) {
            val hour = LocalTime.now().hour
            db.recordPauseEvent(
                packageName = packageName,
                appName = appName,
                reason = "Chose to close",
                durationMinutes = 0,
                wasClosedBeforeEntry = true,
                isEmergency = false,
                hourOfDay = hour
            )
            Top3AppsWidget.refreshWidget(context)
        }
    }

    suspend fun grantSession(
        packageName: String,
        appName: String,
        reason: String,
        durationMinutes: Int,
        isEmergency: Boolean
    ): ActiveSession = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val session = ActiveSession(
            packageName = packageName,
            appName = appName,
            reason = reason,
            durationMinutes = durationMinutes,
            startedAtMillis = now,
            expiresAtMillis = now + durationMinutes * 60_000L,
            isEmergency = isEmergency
        )
        preferences.startActiveSession(session)
        if (isEmergency) {
            preferences.incrementEmergencyUnlockToday()
        }
        val hour = LocalTime.now().hour
        db.recordPauseEvent(
            packageName = packageName,
            appName = appName,
            reason = reason,
            durationMinutes = durationMinutes,
            wasClosedBeforeEntry = false,
            isEmergency = isEmergency,
            hourOfDay = hour
        )
        db.addMinutesUsedToday(durationMinutes)
        Top3AppsWidget.refreshWidget(context)
        session
    }

    suspend fun activateUrgeShield(): Long = withContext(Dispatchers.IO) {
        val until = preferences.activateUrgeShield(15)
        db.recordUrgeShieldToday()
        Top3AppsWidget.refreshWidget(context)
        until
    }

    suspend fun recordKindRestart() = withContext(Dispatchers.IO) {
        preferences.recordKindRestart()
        db.recordKindRestartToday()
    }
}
