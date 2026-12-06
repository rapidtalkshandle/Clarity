package com.pixelassembly.clarity.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.pixelassembly.clarity.ClarityApplication
import com.pixelassembly.clarity.MainActivity
import com.pixelassembly.clarity.R
import com.pixelassembly.clarity.data.model.PauseTriggerReason
import com.pixelassembly.clarity.ui.pause.PauseActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

class ClaritySessionService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var timerJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_SESSION -> {
                val pkg = intent.getStringExtra(EXTRA_PACKAGE_NAME) ?: return START_NOT_STICKY
                val appName = intent.getStringExtra(EXTRA_APP_NAME) ?: pkg
                val expiresAt = intent.getLongExtra(EXTRA_EXPIRES_AT, 0L)
                val isUrge = intent.getBooleanExtra(EXTRA_IS_URGE_SHIELD, false)
                startCountdown(pkg, appName, expiresAt, isUrge)
            }
            ACTION_STOP_SESSION -> {
                timerJob?.cancel()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startCountdown(
        packageName: String,
        appName: String,
        expiresAtMillis: Long,
        isUrgeShield: Boolean
    ) {
        timerJob?.cancel()
        val initialRemainingSec = ((expiresAtMillis - System.currentTimeMillis()) / 1000L)
            .toInt()
            .coerceAtLeast(1)

        startForeground(
            NOTIFICATION_ID_TIMER,
            buildTimerNotification(appName, initialRemainingSec, isUrgeShield)
        )

        val nm = getSystemService(NotificationManager::class.java)
        val repo = (applicationContext as? ClarityApplication)?.repository
        var oneMinWarningSent = initialRemainingSec <= 60

        timerJob = scope.launch {
            while (true) {
                val remainingSec = ((expiresAtMillis - System.currentTimeMillis()) / 1000L).toInt()
                if (remainingSec <= 0) break

                if (!isUrgeShield && !oneMinWarningSent && remainingSec <= 60) {
                    oneMinWarningSent = true
                    nm?.notify(
                        NOTIFICATION_ID_WARNING,
                        buildOneMinuteWarningNotification(appName)
                    )
                }

                nm?.notify(
                    NOTIFICATION_ID_TIMER,
                    buildTimerNotification(appName, remainingSec, isUrgeShield)
                )
                delay(if (remainingSec <= 15) 1.seconds else 5.seconds)
            }

            if (isUrgeShield) {
                repo?.preferences?.clearUrgeShield()
            } else {
                repo?.preferences?.clearActiveSession()
                // "Check again: The pause returns when the timer ends"
                val accessibilityService = ClarityAccessibilityService.instance
                val inTargetApp = accessibilityService?.isPackageCurrentlyForeground(packageName)
                    ?: (ClarityAccessibilityService.currentForegroundPackage == packageName)

                if (inTargetApp || !ClarityAccessibilityService.isRunning) {
                    val eval = repo?.evaluateAppOpen(packageName)
                    val trigger = eval?.triggerReason ?: PauseTriggerReason.APP_PAUSE

                    // Launch via AccessibilityService first (exempt from Background Activity Launch limits)
                    if (accessibilityService != null) {
                        accessibilityService.triggerPauseFromService(
                            pkg = packageName,
                            appName = appName,
                            reason = trigger,
                            blockedDomain = null
                        )
                    } else {
                        val pauseIntent = PauseActivity.createIntent(
                            context = this@ClaritySessionService,
                            packageName = packageName,
                            appName = appName,
                            triggerReason = trigger,
                            blockedDomain = null
                        ).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        }
                        runCatching { startActivity(pauseIntent) }
                        nm?.notify(
                            NOTIFICATION_ID_WARNING,
                            buildTimeUpNotification(packageName, appName, trigger)
                        )
                    }
                }
            }

            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun buildTimerNotification(
        appName: String,
        remainingSec: Int,
        isUrgeShield: Boolean
    ) = NotificationCompat.Builder(this, ClarityApplication.CHANNEL_ACTIVE_TIMER)
        .setSmallIcon(R.drawable.ic_launcher_foreground)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setContentTitle(
            if (isUrgeShield) "Clarity Urge Shield active" else "Clarity • $appName"
        )
        .setContentText(
            if (isUrgeShield) {
                "${formatRemaining(remainingSec)} remaining — apps & browsers paused"
            } else {
                "${formatRemaining(remainingSec)} left before pause returns"
            }
        )
        .setContentIntent(
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
        .build()

    private fun buildOneMinuteWarningNotification(appName: String) =
        NotificationCompat.Builder(this, ClarityApplication.CHANNEL_ONE_MIN_WARNING)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentTitle("1 minute left in $appName")
            .setContentText("Wrap up gently — Clarity's pause screen returns in 60 seconds.")
            .build()

    private fun buildTimeUpNotification(
        packageName: String,
        appName: String,
        trigger: PauseTriggerReason
    ): android.app.Notification {
        val pauseIntent = PauseActivity.createIntent(
            context = this,
            packageName = packageName,
            appName = appName,
            triggerReason = trigger,
            blockedDomain = null
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pi = PendingIntent.getActivity(
            this,
            2,
            pauseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, ClarityApplication.CHANNEL_ONE_MIN_WARNING)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentTitle("Time is up for $appName")
            .setContentText("Tap to open Clarity's pause check.")
            .setContentIntent(pi)
            .setFullScreenIntent(pi, true)
            .build()
    }

    private fun formatRemaining(sec: Int): String {
        val m = sec / 60
        val s = sec % 60
        return if (m > 0) "${m}m ${s}s" else "${s}s"
    }

    override fun onDestroy() {
        timerJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val ACTION_START_SESSION = "com.pixelassembly.clarity.START_SESSION"
        private const val ACTION_STOP_SESSION = "com.pixelassembly.clarity.STOP_SESSION"
        private const val EXTRA_PACKAGE_NAME = "extra_package_name"
        private const val EXTRA_APP_NAME = "extra_app_name"
        private const val EXTRA_EXPIRES_AT = "extra_expires_at"
        private const val EXTRA_IS_URGE_SHIELD = "extra_is_urge_shield"

        private const val NOTIFICATION_ID_TIMER = 1001
        private const val NOTIFICATION_ID_WARNING = 1002

        fun startSessionTimer(
            context: Context,
            packageName: String,
            appName: String,
            expiresAtMillis: Long
        ) {
            val intent = Intent(context, ClaritySessionService::class.java).apply {
                action = ACTION_START_SESSION
                putExtra(EXTRA_PACKAGE_NAME, packageName)
                putExtra(EXTRA_APP_NAME, appName)
                putExtra(EXTRA_EXPIRES_AT, expiresAtMillis)
                putExtra(EXTRA_IS_URGE_SHIELD, false)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun startUrgeShieldTimer(context: Context, expiresAtMillis: Long) {
            val intent = Intent(context, ClaritySessionService::class.java).apply {
                action = ACTION_START_SESSION
                putExtra(EXTRA_PACKAGE_NAME, context.packageName)
                putExtra(EXTRA_APP_NAME, "Urge Shield")
                putExtra(EXTRA_EXPIRES_AT, expiresAtMillis)
                putExtra(EXTRA_IS_URGE_SHIELD, true)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, ClaritySessionService::class.java).apply {
                action = ACTION_STOP_SESSION
            }
            context.startService(intent)
        }
    }
}
