package com.pixelassembly.clarity.ui

import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pixelassembly.clarity.ClarityApplication
import com.pixelassembly.clarity.data.local.AdultDomainBlocklist
import com.pixelassembly.clarity.data.model.ActiveSession
import com.pixelassembly.clarity.data.model.AppUsageStat
import com.pixelassembly.clarity.data.model.BlockedApp
import com.pixelassembly.clarity.data.model.BlockedDomain
import com.pixelassembly.clarity.data.model.ClaritySettings
import com.pixelassembly.clarity.data.model.PendingChangeType
import com.pixelassembly.clarity.data.model.PendingCoolOff
import com.pixelassembly.clarity.data.model.ProtectionStatus
import com.pixelassembly.clarity.data.model.ScheduleBlock
import com.pixelassembly.clarity.data.model.TimeMadeReal
import com.pixelassembly.clarity.data.model.WeeklyReport
import com.pixelassembly.clarity.service.ClaritySessionService
import com.pixelassembly.clarity.widget.Top3AppsWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

data class BrowserCheckItem(
    val displayName: String,
    val packageName: String,
    val isInstalled: Boolean
)

data class ClarityUiState(
    val settings: ClaritySettings = ClaritySettings(),
    val protectionStatus: ProtectionStatus = ProtectionStatus(
        accessibilityEnabled = false,
        usageAccessEnabled = false,
        notificationsEnabled = false,
        activeSchedule = null,
        urgeShieldActive = false,
        urgeShieldRemainingSeconds = 0,
        adultFilterEnabled = true
    ),
    val blockedApps: List<BlockedApp> = emptyList(),
    val blockedDomains: List<BlockedDomain> = emptyList(),
    val schedules: List<ScheduleBlock> = emptyList(),
    val todayUsage: List<AppUsageStat> = emptyList(),
    val timeMadeReal: TimeMadeReal = TimeMadeReal.fromDailyMinutes(0),
    val weeklyReport: WeeklyReport = WeeklyReport(0, 0, null, 0, null, 0, emptyList()),
    val pendingCoolOffs: List<PendingCoolOff> = emptyList(),
    val activeSession: ActiveSession? = null,
    val browserChecks: List<BrowserCheckItem> = emptyList(),
    val feedbackMessage: String? = null
)

class ClarityViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = (application as ClarityApplication).repository
    private val _feedback = MutableStateFlow<String?>(null)
    private val _permissionRefreshTick = MutableStateFlow(0)

    private val baseDataFlow = combine(
        repo.settingsFlow,
        repo.blockedAppsFlow,
        repo.blockedDomainsFlow,
        repo.schedulesFlow,
        repo.todayUsageFlow
    ) { settings, apps, domains, schedules, usage ->
        BaseData(settings, apps, domains, schedules, usage)
    }

    val uiState: StateFlow<ClarityUiState> = combine(
        baseDataFlow,
        repo.weeklyReportFlow,
        repo.activeSessionFlow,
        _feedback,
        _permissionRefreshTick
    ) { base, weekly, session, feedback, _ ->
        ClarityUiState(
            settings = base.settings,
            protectionStatus = repo.getProtectionStatus(base.settings),
            blockedApps = base.apps,
            blockedDomains = base.domains,
            schedules = base.schedules,
            todayUsage = base.usage,
            timeMadeReal = repo.getTimeMadeRealToday(),
            weeklyReport = weekly,
            pendingCoolOffs = repo.getPendingCoolOffs(base.settings),
            activeSession = session,
            browserChecks = inspectInstalledBrowsers(),
            feedbackMessage = feedback
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ClarityUiState()
    )

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            repo.refreshAll()
            _permissionRefreshTick.value += 1
        }
    }

    fun refreshWidget() {
        viewModelScope.launch(Dispatchers.IO) {
            Top3AppsWidget.refreshWidget(getApplication())
        }
    }

    fun clearFeedback() {
        _feedback.value = null
    }

    fun updateDreamNote(note: String) {
        viewModelScope.launch {
            repo.preferences.setDreamNote(note)
            _feedback.value = "Dream note updated"
        }
    }

    fun toggleAppBlocked(packageName: String, appName: String, blocked: Boolean) {
        viewModelScope.launch {
            repo.toggleAppBlocked(packageName, appName, blocked)
        }
    }

    fun updateMaxOpens(newOpens: Int) {
        viewModelScope.launch {
            val immediate = repo.preferences.updateMaxOpens(newOpens)
            if (immediate) {
                _feedback.value = "Stricter limit applied immediately ($newOpens opens/day)"
            } else {
                val settings = repo.preferences.getSettingsSnapshot()
                val effective = settings.pendingMaxOpensEffectiveAt
                _feedback.value = if (effective != null) {
                    "Looser limit takes effect ${formatTime(effective)}"
                } else {
                    "Looser limit scheduled for 24 hours from now"
                }
            }
        }
    }

    fun updateMaxMinutes(newMinutes: Int) {
        viewModelScope.launch {
            val immediate = repo.preferences.updateMaxMinutes(newMinutes)
            if (immediate) {
                _feedback.value = "Stricter limit applied immediately (${newMinutes}m/day)"
            } else {
                val settings = repo.preferences.getSettingsSnapshot()
                val effective = settings.pendingMaxMinutesEffectiveAt
                _feedback.value = if (effective != null) {
                    "Looser limit takes effect ${formatTime(effective)}"
                } else {
                    "Looser limit scheduled for 24 hours from now"
                }
            }
        }
    }

    fun cancelPendingChange(type: PendingChangeType) {
        viewModelScope.launch {
            when (type) {
                PendingChangeType.MAX_OPENS -> repo.preferences.cancelPendingMaxOpens()
                PendingChangeType.MAX_MINUTES -> repo.preferences.cancelPendingMaxMinutes()
                PendingChangeType.ADULT_FILTER_OFF -> repo.preferences.cancelPendingAdultFilterOff()
            }
            _feedback.value = "Kept your stronger limit"
        }
    }

    fun toggleAdultFilter(enabled: Boolean) {
        viewModelScope.launch {
            val immediate = repo.preferences.setAdultFilterEnabled(enabled)
            if (immediate) {
                _feedback.value = if (enabled) {
                    "Adult site protection enabled"
                } else {
                    "Adult site protection turned off"
                }
            } else {
                val settings = repo.preferences.getSettingsSnapshot()
                val effective = settings.pendingAdultFilterOffEffectiveAt
                _feedback.value = if (effective != null) {
                    "24h cool-off started — turns off ${formatTime(effective)}"
                } else {
                    "Turning protection off takes 24 hours"
                }
            }
        }
    }

    fun addBlockedDomain(domain: String) {
        viewModelScope.launch {
            val added = repo.addBlockedDomain(domain, isAdult = false)
            _feedback.value = if (added) {
                "Added site to blocklist"
            } else {
                "Enter a valid domain like example.com"
            }
        }
    }

    fun removeBlockedDomain(domainId: Long) {
        viewModelScope.launch {
            repo.removeBlockedDomain(domainId)
        }
    }

    fun upsertSchedule(schedule: ScheduleBlock) {
        viewModelScope.launch {
            repo.upsertSchedule(schedule)
            _feedback.value = "Schedule saved"
        }
    }

    fun deleteSchedule(scheduleId: Long) {
        viewModelScope.launch {
            repo.deleteSchedule(scheduleId)
            _feedback.value = "Schedule removed"
        }
    }

    fun activateUrgeShield() {
        viewModelScope.launch {
            val until = repo.activateUrgeShield()
            ClaritySessionService.startUrgeShieldTimer(getApplication(), until)
            _permissionRefreshTick.value += 1
            _feedback.value = "Urge Shield active for 15 minutes"
        }
    }

    fun recordKindRestart() {
        viewModelScope.launch {
            repo.recordKindRestart()
            _feedback.value = "Fresh start saved. Your streak and progress are kept."
        }
    }

    fun endActiveSessionEarly() {
        viewModelScope.launch {
            repo.preferences.clearActiveSession()
            ClaritySessionService.stop(getApplication())
            _feedback.value = "Session ended — pause guard restored"
        }
    }

    fun acceptAccessibilityDisclosure() {
        viewModelScope.launch {
            repo.preferences.setAccessibilityDisclosureAccepted(true)
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            repo.preferences.setOnboardingCompleted(true)
            refreshWidget()
        }
    }

    fun testSupportedBrowsers() {
        _permissionRefreshTick.value += 1
        val checks = inspectInstalledBrowsers()
        val installedCount = checks.count { it.isInstalled }
        val accessibilityOn = repo.isAccessibilityServiceEnabled()
        _feedback.value = if (accessibilityOn) {
            "Verified $installedCount installed supported browser(s) — URL guard active"
        } else {
            "Found $installedCount browser(s). Turn on Accessibility Guard to activate URL filtering."
        }
    }

    private fun inspectInstalledBrowsers(): List<BrowserCheckItem> {
        val pm = getApplication<Application>().packageManager
        return AdultDomainBlocklist.supportedBrowsers.map { browser ->
            val installed = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(browser.packageName, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(browser.packageName, 0)
                }
                true
            } catch (_: Exception) {
                false
            }
            BrowserCheckItem(
                displayName = browser.displayName,
                packageName = browser.packageName,
                isInstalled = installed
            )
        }
    }

    private fun formatTime(millis: Long): String {
        return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
            .format(Date(millis))
    }

    private data class BaseData(
        val settings: ClaritySettings,
        val apps: List<BlockedApp>,
        val domains: List<BlockedDomain>,
        val schedules: List<ScheduleBlock>,
        val usage: List<AppUsageStat>
    )
}
