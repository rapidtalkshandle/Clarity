package com.pixelassembly.clarity.data.model

import java.util.Locale

data class BlockedApp(
    val packageName: String,
    val appName: String,
    val isBlocked: Boolean,
    val todayMinutes: Int = 0,
    val todayOpens: Int = 0
)

data class BlockedDomain(
    val id: Long = 0L,
    val domain: String,
    val isAdult: Boolean = false,
    val addedAtMillis: Long = System.currentTimeMillis()
)

enum class ScheduleType(val displayName: String) {
    STUDY("Study"),
    WORK("Work"),
    SLEEP("Sleep"),
    CUSTOM("Focus")
}

data class ScheduleBlock(
    val id: Long = 0L,
    val name: String,
    val type: ScheduleType,
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
    val daysMask: Int = 0b1111111, // Sun=1..Sat=64 or bit 0..6 for Mon..Sun
    val isEnabled: Boolean = true,
    val isStrict: Boolean = true
) {
    fun formattedWindow(): String {
        return "${formatMinutes(startMinuteOfDay)} – ${formatMinutes(endMinuteOfDay)}"
    }

    fun isActiveNow(minuteOfDay: Int, dayBitIndex: Int): Boolean {
        if (!isEnabled) return false
        val dayActive = (daysMask and (1 shl dayBitIndex)) != 0
        if (!dayActive) return false
        return if (startMinuteOfDay <= endMinuteOfDay) {
            minuteOfDay in startMinuteOfDay until endMinuteOfDay
        } else {
            // Crosses midnight (e.g., Sleep 22:30 -> 07:00)
            minuteOfDay >= startMinuteOfDay || minuteOfDay < endMinuteOfDay
        }
    }

    companion object {
        fun formatMinutes(totalMinutes: Int): String {
            val h24 = (totalMinutes / 60) % 24
            val m = totalMinutes % 60
            val amPm = if (h24 < 12) "AM" else "PM"
            val h12 = when {
                h24 == 0 -> 12
                h24 > 12 -> h24 - 12
                else -> h24
            }
            return String.format(Locale.getDefault(), "%d:%02d %s", h12, m, amPm)
        }
    }
}

data class AppUsageStat(
    val packageName: String,
    val appName: String,
    val minutesToday: Int,
    val opensToday: Int
)

data class DailyReportPoint(
    val dateIso: String,
    val dayLabel: String,
    val scrollMinutes: Int,
    val savedMinutes: Int
)

data class WeeklyReport(
    val totalScrollMinutes: Int,
    val totalSavedMinutes: Int,
    val hardestHour: Int?,
    val hardestHourMinutes: Int,
    val mostOpenedAppName: String?,
    val mostOpenedCount: Int,
    val dailyPoints: List<DailyReportPoint>
)

data class TimeMadeReal(
    val dailyMinutes: Int,
    val daysPerYear: Double,
    val booksPerYear: Int,
    val workoutsPerYear: Int,
    val lessonsPerYear: Int
) {
    companion object {
        fun fromDailyMinutes(dailyMinutes: Int): TimeMadeReal {
            val yearlyHours = (dailyMinutes * 365.0) / 60.0
            val daysPerYear = yearlyHours / 24.0
            val booksPerYear = (yearlyHours / 5.0).toInt()       // ~5 hrs per book
            val workoutsPerYear = (yearlyHours / 0.75).toInt() // ~45 min per workout
            val lessonsPerYear = (yearlyHours / 0.5).toInt()   // ~30 min per course lesson
            return TimeMadeReal(
                dailyMinutes = dailyMinutes,
                daysPerYear = daysPerYear,
                booksPerYear = booksPerYear,
                workoutsPerYear = workoutsPerYear,
                lessonsPerYear = lessonsPerYear
            )
        }
    }
}

enum class PendingChangeType {
    MAX_OPENS,
    MAX_MINUTES,
    ADULT_FILTER_OFF
}

data class PendingCoolOff(
    val type: PendingChangeType,
    val label: String,
    val targetDescription: String,
    val effectiveAtMillis: Long
)

data class ClaritySettings(
    val dreamNote: String = DEFAULT_DREAM_NOTE,
    val maxOpensPerDay: Int = 5,
    val maxMinutesPerDay: Int = 45,
    val pendingMaxOpens: Int? = null,
    val pendingMaxOpensEffectiveAt: Long? = null,
    val pendingMaxMinutes: Int? = null,
    val pendingMaxMinutesEffectiveAt: Long? = null,
    val adultFilterEnabled: Boolean = true,
    val pendingAdultFilterOffEffectiveAt: Long? = null,
    val urgeShieldUntilMillis: Long = 0L,
    val emergencyUnlocksUsedToday: Int = 0,
    val maxEmergencyUnlocksPerDay: Int = 2,
    val onboardingCompleted: Boolean = false,
    val accessibilityDisclosureAccepted: Boolean = false,
    val streakDays: Int = 0,
    val totalMinutesSaved: Long = 0L,
    val kindRestartsCount: Int = 0
) {
    val emergencyUnlocksRemaining: Int
        get() = (maxEmergencyUnlocksPerDay - emergencyUnlocksUsedToday).coerceAtLeast(0)

    companion object {
        const val DEFAULT_DREAM_NOTE =
            "Build something meaningful, protect my attention, and stay present with the people I love."
        const val COOL_OFF_MILLIS = 24L * 60L * 60L * 1000L
    }
}

data class ActiveSession(
    val packageName: String,
    val appName: String,
    val reason: String,
    val durationMinutes: Int,
    val startedAtMillis: Long,
    val expiresAtMillis: Long,
    val isEmergency: Boolean = false
) {
    fun isValid(nowMillis: Long = System.currentTimeMillis()): Boolean = nowMillis < expiresAtMillis
}

enum class PauseTriggerReason {
    APP_PAUSE,
    ALLOWANCE_EXHAUSTED,
    SCHEDULE_BLOCK,
    WEBSITE_BLOCK,
    URGE_SHIELD
}

data class PauseAlternative(
    val id: String,
    val title: String,
    val subtitle: String,
    val actionLabel: String,
    val isBreathing: Boolean = false
)

data class ProtectionStatus(
    val accessibilityEnabled: Boolean,
    val usageAccessEnabled: Boolean,
    val notificationsEnabled: Boolean,
    val activeSchedule: ScheduleBlock?,
    val urgeShieldActive: Boolean,
    val urgeShieldRemainingSeconds: Int,
    val adultFilterEnabled: Boolean
) {
    val isCoreProtectionActive: Boolean
        get() = accessibilityEnabled

    val summaryLine: String
        get() = when {
            urgeShieldActive -> "Urge Shield active (${urgeShieldRemainingSeconds / 60 + 1}m left)"
            accessibilityEnabled && adultFilterEnabled -> "Protection on • App & browser guard active"
            accessibilityEnabled -> "Protection on • App guard active"
            else -> "Protection paused • Enable Accessibility guard"
        }
}
