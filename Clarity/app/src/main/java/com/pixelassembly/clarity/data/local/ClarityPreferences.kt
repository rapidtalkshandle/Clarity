package com.pixelassembly.clarity.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pixelassembly.clarity.data.model.ActiveSession
import com.pixelassembly.clarity.data.model.ClaritySettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate

private val Context.clarityDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "clarity_preferences"
)

class ClarityPreferences(private val context: Context) {

    private object Keys {
        val DREAM_NOTE = stringPreferencesKey("dream_note")
        val MAX_OPENS_PER_DAY = intPreferencesKey("max_opens_per_day")
        val MAX_MINUTES_PER_DAY = intPreferencesKey("max_minutes_per_day")
        val PENDING_MAX_OPENS = intPreferencesKey("pending_max_opens")
        val PENDING_MAX_OPENS_EFFECTIVE_AT = longPreferencesKey("pending_max_opens_effective_at")
        val PENDING_MAX_MINUTES = intPreferencesKey("pending_max_minutes")
        val PENDING_MAX_MINUTES_EFFECTIVE_AT = longPreferencesKey("pending_max_minutes_effective_at")
        val ADULT_FILTER_ENABLED = booleanPreferencesKey("adult_filter_enabled")
        val PENDING_ADULT_FILTER_OFF_AT = longPreferencesKey("pending_adult_filter_off_at")
        val URGE_SHIELD_UNTIL = longPreferencesKey("urge_shield_until")
        val EMERGENCY_UNLOCKS_USED = intPreferencesKey("emergency_unlocks_used")
        val EMERGENCY_UNLOCKS_DATE = stringPreferencesKey("emergency_unlocks_date")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val ACCESSIBILITY_DISCLOSURE_ACCEPTED = booleanPreferencesKey("accessibility_disclosure_accepted")
        val STREAK_DAYS = intPreferencesKey("streak_days")
        val LAST_STREAK_DATE = stringPreferencesKey("last_streak_date")
        val KIND_RESTARTS_COUNT = intPreferencesKey("kind_restarts_count")

        // Active unlocked session
        val SESSION_PACKAGE = stringPreferencesKey("session_package")
        val SESSION_APP_NAME = stringPreferencesKey("session_app_name")
        val SESSION_REASON = stringPreferencesKey("session_reason")
        val SESSION_DURATION_MIN = intPreferencesKey("session_duration_min")
        val SESSION_STARTED_AT = longPreferencesKey("session_started_at")
        val SESSION_EXPIRES_AT = longPreferencesKey("session_expires_at")
        val SESSION_IS_EMERGENCY = booleanPreferencesKey("session_is_emergency")
    }

    val settingsFlow: Flow<ClaritySettings> = context.clarityDataStore.data.map { prefs ->
        val todayIso = LocalDate.now().toString()
        val storedDate = prefs[Keys.EMERGENCY_UNLOCKS_DATE]
        val emergencyUsed = if (storedDate == todayIso) {
            prefs[Keys.EMERGENCY_UNLOCKS_USED] ?: 0
        } else {
            0
        }

        ClaritySettings(
            dreamNote = prefs[Keys.DREAM_NOTE] ?: ClaritySettings.DEFAULT_DREAM_NOTE,
            maxOpensPerDay = prefs[Keys.MAX_OPENS_PER_DAY] ?: 5,
            maxMinutesPerDay = prefs[Keys.MAX_MINUTES_PER_DAY] ?: 45,
            pendingMaxOpens = prefs[Keys.PENDING_MAX_OPENS],
            pendingMaxOpensEffectiveAt = prefs[Keys.PENDING_MAX_OPENS_EFFECTIVE_AT],
            pendingMaxMinutes = prefs[Keys.PENDING_MAX_MINUTES],
            pendingMaxMinutesEffectiveAt = prefs[Keys.PENDING_MAX_MINUTES_EFFECTIVE_AT],
            adultFilterEnabled = prefs[Keys.ADULT_FILTER_ENABLED] ?: true,
            pendingAdultFilterOffEffectiveAt = prefs[Keys.PENDING_ADULT_FILTER_OFF_AT],
            urgeShieldUntilMillis = prefs[Keys.URGE_SHIELD_UNTIL] ?: 0L,
            emergencyUnlocksUsedToday = emergencyUsed,
            maxEmergencyUnlocksPerDay = 2,
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            accessibilityDisclosureAccepted = prefs[Keys.ACCESSIBILITY_DISCLOSURE_ACCEPTED] ?: false,
            streakDays = prefs[Keys.STREAK_DAYS] ?: 1,
            totalMinutesSaved = 0L,
            kindRestartsCount = prefs[Keys.KIND_RESTARTS_COUNT] ?: 0
        )
    }

    val activeSessionFlow: Flow<ActiveSession?> = context.clarityDataStore.data.map { prefs ->
        val pkg = prefs[Keys.SESSION_PACKAGE] ?: return@map null
        val expiresAt = prefs[Keys.SESSION_EXPIRES_AT] ?: 0L
        if (System.currentTimeMillis() >= expiresAt) {
            null
        } else {
            ActiveSession(
                packageName = pkg,
                appName = prefs[Keys.SESSION_APP_NAME] ?: pkg,
                reason = prefs[Keys.SESSION_REASON] ?: "",
                durationMinutes = prefs[Keys.SESSION_DURATION_MIN] ?: 5,
                startedAtMillis = prefs[Keys.SESSION_STARTED_AT] ?: 0L,
                expiresAtMillis = expiresAt,
                isEmergency = prefs[Keys.SESSION_IS_EMERGENCY] ?: false
            )
        }
    }

    suspend fun getSettingsSnapshot(): ClaritySettings = settingsFlow.first()

    suspend fun getActiveSessionSnapshot(): ActiveSession? = activeSessionFlow.first()

    suspend fun setDreamNote(note: String) {
        val trimmed = note.trim()
        context.clarityDataStore.edit { prefs ->
            prefs[Keys.DREAM_NOTE] = trimmed.ifEmpty { ClaritySettings.DEFAULT_DREAM_NOTE }
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.clarityDataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_COMPLETED] = completed
        }
    }

    suspend fun setAccessibilityDisclosureAccepted(accepted: Boolean) {
        context.clarityDataStore.edit { prefs ->
            prefs[Keys.ACCESSIBILITY_DISCLOSURE_ACCEPTED] = accepted
        }
    }

    /**
     * Smarter rules:
     * Stricter changes (lower max opens) apply immediately and clear any pending looser change.
     * Looser changes (higher max opens) take 24 hours to take effect.
     */
    suspend fun updateMaxOpens(newMaxOpens: Int, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val clamped = newMaxOpens.coerceIn(1, 30)
        var appliedImmediately = false
        context.clarityDataStore.edit { prefs ->
            val current = prefs[Keys.MAX_OPENS_PER_DAY] ?: 5
            if (clamped <= current) {
                prefs[Keys.MAX_OPENS_PER_DAY] = clamped
                prefs.remove(Keys.PENDING_MAX_OPENS)
                prefs.remove(Keys.PENDING_MAX_OPENS_EFFECTIVE_AT)
                appliedImmediately = true
            } else {
                prefs[Keys.PENDING_MAX_OPENS] = clamped
                prefs[Keys.PENDING_MAX_OPENS_EFFECTIVE_AT] = nowMillis + ClaritySettings.COOL_OFF_MILLIS
                appliedImmediately = false
            }
        }
        return appliedImmediately
    }

    suspend fun updateMaxMinutes(newMaxMinutes: Int, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val clamped = newMaxMinutes.coerceIn(5, 240)
        var appliedImmediately = false
        context.clarityDataStore.edit { prefs ->
            val current = prefs[Keys.MAX_MINUTES_PER_DAY] ?: 45
            if (clamped <= current) {
                prefs[Keys.MAX_MINUTES_PER_DAY] = clamped
                prefs.remove(Keys.PENDING_MAX_MINUTES)
                prefs.remove(Keys.PENDING_MAX_MINUTES_EFFECTIVE_AT)
                appliedImmediately = true
            } else {
                prefs[Keys.PENDING_MAX_MINUTES] = clamped
                prefs[Keys.PENDING_MAX_MINUTES_EFFECTIVE_AT] = nowMillis + ClaritySettings.COOL_OFF_MILLIS
                appliedImmediately = false
            }
        }
        return appliedImmediately
    }

    /**
     * Enabling adult protection applies immediately.
     * Disabling takes 24 hours (cool-off to disable).
     */
    suspend fun setAdultFilterEnabled(enabled: Boolean, nowMillis: Long = System.currentTimeMillis()): Boolean {
        var appliedImmediately = false
        context.clarityDataStore.edit { prefs ->
            if (enabled) {
                prefs[Keys.ADULT_FILTER_ENABLED] = true
                prefs.remove(Keys.PENDING_ADULT_FILTER_OFF_AT)
                appliedImmediately = true
            } else {
                val currentlyEnabled = prefs[Keys.ADULT_FILTER_ENABLED] ?: true
                if (!currentlyEnabled) {
                    appliedImmediately = true
                } else {
                    prefs[Keys.PENDING_ADULT_FILTER_OFF_AT] = nowMillis + ClaritySettings.COOL_OFF_MILLIS
                    appliedImmediately = false
                }
            }
        }
        return appliedImmediately
    }

    suspend fun cancelPendingMaxOpens() {
        context.clarityDataStore.edit { prefs ->
            prefs.remove(Keys.PENDING_MAX_OPENS)
            prefs.remove(Keys.PENDING_MAX_OPENS_EFFECTIVE_AT)
        }
    }

    suspend fun cancelPendingMaxMinutes() {
        context.clarityDataStore.edit { prefs ->
            prefs.remove(Keys.PENDING_MAX_MINUTES)
            prefs.remove(Keys.PENDING_MAX_MINUTES_EFFECTIVE_AT)
        }
    }

    suspend fun cancelPendingAdultFilterOff() {
        context.clarityDataStore.edit { prefs ->
            prefs.remove(Keys.PENDING_ADULT_FILTER_OFF_AT)
        }
    }

    suspend fun applyDuePendingChanges(nowMillis: Long = System.currentTimeMillis()) {
        context.clarityDataStore.edit { prefs ->
            val pendingOpens = prefs[Keys.PENDING_MAX_OPENS]
            val opensAt = prefs[Keys.PENDING_MAX_OPENS_EFFECTIVE_AT]
            if (pendingOpens != null && opensAt != null && nowMillis >= opensAt) {
                prefs[Keys.MAX_OPENS_PER_DAY] = pendingOpens
                prefs.remove(Keys.PENDING_MAX_OPENS)
                prefs.remove(Keys.PENDING_MAX_OPENS_EFFECTIVE_AT)
            }

            val pendingMinutes = prefs[Keys.PENDING_MAX_MINUTES]
            val minutesAt = prefs[Keys.PENDING_MAX_MINUTES_EFFECTIVE_AT]
            if (pendingMinutes != null && minutesAt != null && nowMillis >= minutesAt) {
                prefs[Keys.MAX_MINUTES_PER_DAY] = pendingMinutes
                prefs.remove(Keys.PENDING_MAX_MINUTES)
                prefs.remove(Keys.PENDING_MAX_MINUTES_EFFECTIVE_AT)
            }

            val adultOffAt = prefs[Keys.PENDING_ADULT_FILTER_OFF_AT]
            if (adultOffAt != null && nowMillis >= adultOffAt) {
                prefs[Keys.ADULT_FILTER_ENABLED] = false
                prefs.remove(Keys.PENDING_ADULT_FILTER_OFF_AT)
            }
        }
    }

    suspend fun activateUrgeShield(durationMinutes: Int = 15, nowMillis: Long = System.currentTimeMillis()): Long {
        val until = nowMillis + durationMinutes * 60_000L
        context.clarityDataStore.edit { prefs ->
            prefs[Keys.URGE_SHIELD_UNTIL] = until
            // Clear any active distracting session immediately
            prefs.remove(Keys.SESSION_PACKAGE)
            prefs.remove(Keys.SESSION_EXPIRES_AT)
        }
        return until
    }

    suspend fun clearUrgeShield() {
        context.clarityDataStore.edit { prefs ->
            prefs[Keys.URGE_SHIELD_UNTIL] = 0L
        }
    }

    suspend fun startActiveSession(session: ActiveSession) {
        context.clarityDataStore.edit { prefs ->
            prefs[Keys.SESSION_PACKAGE] = session.packageName
            prefs[Keys.SESSION_APP_NAME] = session.appName
            prefs[Keys.SESSION_REASON] = session.reason
            prefs[Keys.SESSION_DURATION_MIN] = session.durationMinutes
            prefs[Keys.SESSION_STARTED_AT] = session.startedAtMillis
            prefs[Keys.SESSION_EXPIRES_AT] = session.expiresAtMillis
            prefs[Keys.SESSION_IS_EMERGENCY] = session.isEmergency
        }
    }

    suspend fun clearActiveSession() {
        context.clarityDataStore.edit { prefs ->
            prefs.remove(Keys.SESSION_PACKAGE)
            prefs.remove(Keys.SESSION_APP_NAME)
            prefs.remove(Keys.SESSION_REASON)
            prefs.remove(Keys.SESSION_DURATION_MIN)
            prefs.remove(Keys.SESSION_STARTED_AT)
            prefs.remove(Keys.SESSION_EXPIRES_AT)
            prefs.remove(Keys.SESSION_IS_EMERGENCY)
        }
    }

    suspend fun incrementEmergencyUnlockToday(todayIso: String = LocalDate.now().toString()) {
        context.clarityDataStore.edit { prefs ->
            val currentDate = prefs[Keys.EMERGENCY_UNLOCKS_DATE]
            val currentCount = if (currentDate == todayIso) {
                prefs[Keys.EMERGENCY_UNLOCKS_USED] ?: 0
            } else {
                0
            }
            prefs[Keys.EMERGENCY_UNLOCKS_DATE] = todayIso
            prefs[Keys.EMERGENCY_UNLOCKS_USED] = currentCount + 1
        }
    }

    suspend fun recordKindRestart() {
        // Keeps streak intact! Zero shaming, just increments gentle restart count.
        context.clarityDataStore.edit { prefs ->
            val current = prefs[Keys.KIND_RESTARTS_COUNT] ?: 0
            prefs[Keys.KIND_RESTARTS_COUNT] = current + 1
        }
    }

    suspend fun syncDailyStreak(todayIso: String = LocalDate.now().toString()) {
        context.clarityDataStore.edit { prefs ->
            val lastDate = prefs[Keys.LAST_STREAK_DATE]
            if (lastDate == null) {
                prefs[Keys.LAST_STREAK_DATE] = todayIso
                prefs[Keys.STREAK_DAYS] = 1
            } else if (lastDate != todayIso) {
                val prev = runCatching { LocalDate.parse(lastDate) }.getOrNull()
                val today = LocalDate.parse(todayIso)
                val currentStreak = prefs[Keys.STREAK_DAYS] ?: 1
                if (prev != null && prev.plusDays(1) == today) {
                    prefs[Keys.STREAK_DAYS] = currentStreak + 1
                } else if (prev != null && prev.isBefore(today)) {
                    // Gently advance or preserve without harsh reset if within 1 day; otherwise start fresh day 1
                    prefs[Keys.STREAK_DAYS] = if (prev.plusDays(2).isAfter(today)) currentStreak + 1 else 1
                }
                prefs[Keys.LAST_STREAK_DATE] = todayIso
            }
        }
    }
}
