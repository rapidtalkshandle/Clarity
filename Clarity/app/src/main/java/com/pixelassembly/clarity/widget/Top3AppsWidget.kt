package com.pixelassembly.clarity.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.pixelassembly.clarity.MainActivity
import com.pixelassembly.clarity.R
import com.pixelassembly.clarity.data.local.ClarityDatabaseHelper
import com.pixelassembly.clarity.data.usage.UsageStatsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date

class Top3AppsWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            DpSize(180.dp, 110.dp),
            DpSize(260.dp, 130.dp),
            DpSize(320.dp, 180.dp)
        )
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // Compute fresh fallback snapshot before provideContent so initial widget add is never empty
        val usageRepo = UsageStatsRepository(context)
        val db = ClarityDatabaseHelper(context)
        val liveTop3 = usageRepo.getTodayAppUsageStats().take(3)
        val todayIso = LocalDate.now().toString()
        val liveSaved = db.getSavedMinutesForDates(listOf(todayIso))[todayIso] ?: 0
        val hasPerm = usageRepo.hasUsageAccessPermission()

        provideContent {
            val prefs = currentState<Preferences>()
            val storedApp1 = prefs[KEY_APP_1]

            val entries = if (storedApp1 != null) {
                buildList {
                    add(storedApp1 to (prefs[KEY_MIN_1] ?: 0))
                    prefs[KEY_APP_2]?.let { add(it to (prefs[KEY_MIN_2] ?: 0)) }
                    prefs[KEY_APP_3]?.let { add(it to (prefs[KEY_MIN_3] ?: 0)) }
                }
            } else if (liveTop3.isNotEmpty()) {
                liveTop3.map { it.appName to it.minutesToday }
            } else {
                listOf(
                    (if (hasPerm) "No app scroll yet today" else "Grant Usage Access in Clarity") to 0
                )
            }

            val savedToday = prefs[KEY_SAVED_TODAY] ?: liveSaved
            val updatedAt = prefs[KEY_UPDATED_AT]

            GlanceTheme {
                Top3WidgetContent(
                    entries = entries,
                    savedMinutesToday = savedToday,
                    updatedAt = updatedAt
                )
            }
        }
    }

    override fun onCompositionError(
        context: Context,
        glanceId: GlanceId,
        appWidgetId: Int,
        throwable: Throwable
    ) {
        val fallback = RemoteViews(context.packageName, R.layout.widget_error_fallback)
        AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, fallback)
    }

    @Composable
    private fun Top3WidgetContent(
        entries: List<Pair<String, Int>>,
        savedMinutesToday: Int,
        updatedAt: String?
    ) {
        val bg = ColorProvider(day = Color(0xFF0C121B), night = Color(0xFF0C121B))
        val surface = ColorProvider(day = Color(0xFF15202E), night = Color(0xFF15202E))
        val accent = ColorProvider(day = Color(0xFF5EEAD4), night = Color(0xFF5EEAD4))
        val accentDim = ColorProvider(day = Color(0xFF13383A), night = Color(0xFF13383A))
        val textPrimary = ColorProvider(day = Color(0xFFF1F5F9), night = Color(0xFFF1F5F9))
        val textMuted = ColorProvider(day = Color(0xFF94A3B8), night = Color(0xFF94A3B8))

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(bg)
                .cornerRadius(20.dp)
                .padding(14.dp)
                .clickable(actionStartActivity<MainActivity>()),
            verticalAlignment = Alignment.Top
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Clarity • Top 3",
                    style = TextStyle(
                        color = accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    modifier = GlanceModifier.defaultWeight()
                )
                Box(
                    modifier = GlanceModifier
                        .background(surface)
                        .cornerRadius(10.dp)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .clickable(actionRunCallback<RefreshTop3Action>())
                ) {
                    Text(
                        text = "Sync",
                        style = TextStyle(
                            color = textMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    )
                }
            }

            Spacer(modifier = GlanceModifier.height(8.dp))

            entries.forEachIndexed { index, (name, minutes) ->
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .background(surface)
                        .cornerRadius(10.dp)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${index + 1}",
                        style = TextStyle(
                            color = accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    Text(
                        text = name,
                        style = TextStyle(
                            color = textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    Text(
                        text = if (minutes > 0) formatMin(minutes) else "—",
                        style = TextStyle(
                            color = textMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = GlanceModifier
                        .background(accentDim)
                        .cornerRadius(8.dp)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "Won back: ${formatMin(savedMinutesToday)}",
                        style = TextStyle(
                            color = accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    )
                }
                Spacer(modifier = GlanceModifier.defaultWeight())
                if (updatedAt != null) {
                    Text(
                        text = updatedAt,
                        style = TextStyle(
                            color = textMuted,
                            fontSize = 10.sp
                        )
                    )
                }
            }
        }
    }

    private fun formatMin(minutes: Int): String {
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h > 0 && m > 0 -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            else -> "${m}m"
        }
    }

    companion object {
        val KEY_APP_1 = stringPreferencesKey("top3_app_1")
        val KEY_MIN_1 = intPreferencesKey("top3_min_1")
        val KEY_APP_2 = stringPreferencesKey("top3_app_2")
        val KEY_MIN_2 = intPreferencesKey("top3_min_2")
        val KEY_APP_3 = stringPreferencesKey("top3_app_3")
        val KEY_MIN_3 = intPreferencesKey("top3_min_3")
        val KEY_SAVED_TODAY = intPreferencesKey("top3_saved_today")
        val KEY_UPDATED_AT = stringPreferencesKey("top3_updated_at")

        suspend fun refreshWidget(context: Context) {
            val usageRepo = UsageStatsRepository(context)
            val db = ClarityDatabaseHelper(context)
            val top3 = usageRepo.getTodayAppUsageStats().take(3)
            val todayIso = LocalDate.now().toString()
            val savedToday = db.getSavedMinutesForDates(listOf(todayIso))[todayIso] ?: 0
            val nowLabel = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())

            val manager = GlanceAppWidgetManager(context)
            val ids = manager.getGlanceIds(Top3AppsWidget::class.java)
            for (glanceId in ids) {
                updateAppWidgetState(context, glanceId) { prefs ->
                    val first = top3.getOrNull(0)
                    val second = top3.getOrNull(1)
                    val third = top3.getOrNull(2)

                    if (first != null) {
                        prefs[KEY_APP_1] = first.appName
                        prefs[KEY_MIN_1] = first.minutesToday
                    } else {
                        prefs[KEY_APP_1] = if (usageRepo.hasUsageAccessPermission()) {
                            "No app scroll yet today"
                        } else {
                            "Grant Usage Access in Clarity"
                        }
                        prefs[KEY_MIN_1] = 0
                    }

                    if (second != null) {
                        prefs[KEY_APP_2] = second.appName
                        prefs[KEY_MIN_2] = second.minutesToday
                    } else {
                        prefs.remove(KEY_APP_2)
                        prefs.remove(KEY_MIN_2)
                    }

                    if (third != null) {
                        prefs[KEY_APP_3] = third.appName
                        prefs[KEY_MIN_3] = third.minutesToday
                    } else {
                        prefs.remove(KEY_APP_3)
                        prefs.remove(KEY_MIN_3)
                    }

                    prefs[KEY_SAVED_TODAY] = savedToday
                    prefs[KEY_UPDATED_AT] = nowLabel
                }
            }
            Top3AppsWidget().updateAll(context)
        }
    }
}

class Top3AppsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = Top3AppsWidget()

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                Top3AppsWidget.refreshWidget(context)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class RefreshTop3Action : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        Top3AppsWidget.refreshWidget(context)
    }
}
