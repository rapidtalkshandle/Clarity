package com.pixelassembly.clarity

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.pixelassembly.clarity.data.ClarityRepository
import com.pixelassembly.clarity.widget.WidgetSyncWorker

class ClarityApplication : Application() {

    lateinit var repository: ClarityRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = ClarityRepository(this)
        createNotificationChannels()
        WidgetSyncWorker.schedulePeriodic(this)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return

            val timerChannel = NotificationChannel(
                CHANNEL_ACTIVE_TIMER,
                "Active Session & Urge Shield",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows remaining minutes for your chosen app session or Urge Shield."
            }

            val warningChannel = NotificationChannel(
                CHANNEL_ONE_MIN_WARNING,
                "1-Minute Pause Warning",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Calm 1-minute warning before Clarity brings back the pause screen."
            }

            nm.createNotificationChannel(timerChannel)
            nm.createNotificationChannel(warningChannel)
        }
    }

    companion object {
        const val CHANNEL_ACTIVE_TIMER = "clarity_active_timer"
        const val CHANNEL_ONE_MIN_WARNING = "clarity_one_min_warning"
    }
}
