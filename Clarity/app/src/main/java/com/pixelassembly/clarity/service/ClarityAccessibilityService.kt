package com.pixelassembly.clarity.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.pixelassembly.clarity.ClarityApplication
import com.pixelassembly.clarity.data.local.AdultDomainBlocklist
import com.pixelassembly.clarity.data.model.PauseTriggerReason
import com.pixelassembly.clarity.ui.pause.PauseActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class ClarityAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastTriggerPkg: String? = null
    private var lastTriggerTimeMs: Long = 0L
    private var lastContentCheckMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        isRunning = true
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return

        // Track real app foreground transitions; ignore transient system UI / keyboards / Clarity
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !isTransientSystemPkg(pkg)) {
            currentForegroundPackage = pkg
        }

        // Calls, dialer, emergency, settings, and Clarity itself are NEVER blocked
        if (pkg in AdultDomainBlocklist.alwaysAllowedPackages) return

        val repo = (applicationContext as? ClarityApplication)?.repository ?: return

        // Throttle content-change checks so we catch session expiration even without app switching,
        // without spamming evaluations on scroll frames.
        val isWindowChange = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        val now = System.currentTimeMillis()
        if (!isWindowChange) {
            if (now - lastContentCheckMs < 1200L) return
            lastContentCheckMs = now
        }

        serviceScope.launch {
            val currentNow = System.currentTimeMillis()
            val settings = repo.preferences.getSettingsSnapshot()
            val urgeActive = settings.urgeShieldUntilMillis > currentNow
            val blockedSet = repo.db.getBlockedPackageSet()

            // 1. Urge Shield: blocks all user-chosen apps AND all supported browsers
            if (urgeActive && (pkg in blockedSet || pkg in AdultDomainBlocklist.browserPackageSet)) {
                launchPauseIfNotDebounced(
                    pkg = pkg,
                    appName = repo.usageStats.getAppLabel(pkg),
                    reason = PauseTriggerReason.URGE_SHIELD,
                    blockedDomain = null
                )
                return@launch
            }

            // 2. Supported browser URL inspection (Adult filter + custom blocked sites)
            if (pkg in AdultDomainBlocklist.browserPackageSet) {
                val root = rootInActiveWindow
                if (root != null) {
                    val urlText = extractBrowserUrlText(pkg, root)
                    if (urlText != null) {
                        val matchedDomain = repo.checkBlockedUrl(urlText)
                        if (matchedDomain != null) {
                            launchPauseIfNotDebounced(
                                pkg = pkg,
                                appName = repo.usageStats.getAppLabel(pkg),
                                reason = PauseTriggerReason.WEBSITE_BLOCK,
                                blockedDomain = matchedDomain
                            )
                            return@launch
                        }
                    }
                }
            }

            // 3. Blocked distracting apps check (on window change OR when active session expired mid-use)
            if (pkg in blockedSet) {
                val eval = repo.evaluateAppOpen(pkg)
                if (eval.shouldPause) {
                    launchPauseIfNotDebounced(
                        pkg = pkg,
                        appName = eval.appName,
                        reason = eval.triggerReason,
                        blockedDomain = null
                    )
                }
            }
        }
    }

    fun isPackageCurrentlyForeground(targetPkg: String): Boolean {
        val activeRootPkg = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()
        return activeRootPkg == targetPkg || currentForegroundPackage == targetPkg
    }

    fun triggerPauseFromService(
        pkg: String,
        appName: String,
        reason: PauseTriggerReason,
        blockedDomain: String? = null
    ) {
        lastTriggerPkg = pkg
        lastTriggerTimeMs = System.currentTimeMillis()
        val intent = PauseActivity.createIntent(
            context = this,
            packageName = pkg,
            appName = appName,
            triggerReason = reason,
            blockedDomain = blockedDomain
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
    }

    private fun isTransientSystemPkg(pkg: String): Boolean {
        return pkg == packageName ||
            pkg == "com.android.systemui" ||
            pkg == "android" ||
            pkg.contains("inputmethod", ignoreCase = true) ||
            pkg.contains("keyboard", ignoreCase = true) ||
            pkg.contains("gboard", ignoreCase = true)
    }

    private fun extractBrowserUrlText(
        browserPackage: String,
        root: AccessibilityNodeInfo
    ): String? {
        val browserInfo = AdultDomainBlocklist.supportedBrowsers.firstOrNull {
            it.packageName == browserPackage
        } ?: return null

        for (viewId in browserInfo.urlBarViewIds) {
            val nodes = runCatching { root.findAccessibilityNodeInfosByViewId(viewId) }.getOrNull()
            if (!nodes.isNullOrEmpty()) {
                for (node in nodes) {
                    val txt = node.text?.toString()?.trim()
                    if (!txt.isNullOrEmpty()) {
                        return txt
                    }
                }
            }
        }
        return null
    }

    private fun launchPauseIfNotDebounced(
        pkg: String,
        appName: String,
        reason: PauseTriggerReason,
        blockedDomain: String?
    ) {
        val now = System.currentTimeMillis()
        if (lastTriggerPkg == pkg && (now - lastTriggerTimeMs) < 1500L) {
            return
        }
        triggerPauseFromService(pkg, appName, reason, blockedDomain)
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        isRunning = false
        instance = null
        currentForegroundPackage = null
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var instance: ClarityAccessibilityService? = null
            private set

        @Volatile
        var currentForegroundPackage: String? = null
            private set
    }
}
