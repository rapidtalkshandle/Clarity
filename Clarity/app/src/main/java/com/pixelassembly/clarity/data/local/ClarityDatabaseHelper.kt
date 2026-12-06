package com.pixelassembly.clarity.data.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.pixelassembly.clarity.data.model.BlockedApp
import com.pixelassembly.clarity.data.model.BlockedDomain
import com.pixelassembly.clarity.data.model.ScheduleBlock
import com.pixelassembly.clarity.data.model.ScheduleType
import java.time.LocalDate

class ClarityDatabaseHelper(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE blocked_apps (
                package_name TEXT PRIMARY KEY,
                app_name TEXT NOT NULL,
                is_blocked INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE blocked_domains (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                domain TEXT NOT NULL UNIQUE,
                is_adult INTEGER NOT NULL DEFAULT 0,
                added_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE schedules (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                type TEXT NOT NULL,
                start_minute INTEGER NOT NULL,
                end_minute INTEGER NOT NULL,
                days_mask INTEGER NOT NULL DEFAULT 127,
                is_enabled INTEGER NOT NULL DEFAULT 1,
                is_strict INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE pause_events (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                package_name TEXT NOT NULL,
                app_name TEXT NOT NULL,
                reason TEXT NOT NULL,
                duration_minutes INTEGER NOT NULL,
                was_closed_before_entry INTEGER NOT NULL,
                is_emergency INTEGER NOT NULL DEFAULT 0,
                timestamp_millis INTEGER NOT NULL,
                date_iso TEXT NOT NULL,
                hour_of_day INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE daily_stats (
                date_iso TEXT PRIMARY KEY,
                opens_count INTEGER NOT NULL DEFAULT 0,
                minutes_used INTEGER NOT NULL DEFAULT 0,
                minutes_saved INTEGER NOT NULL DEFAULT 0,
                urge_blocks_count INTEGER NOT NULL DEFAULT 0,
                kind_restarts_count INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        seedDefaults(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Future migrations handled safely here
    }

    private fun seedDefaults(db: SQLiteDatabase) {
        // Seed default Study, Work, and Sleep schedules (Sleep enabled by default, Study/Work ready to toggle)
        val defaults = listOf(
            Triple("Deep Work", ScheduleType.WORK, Pair(9 * 60, 12 * 60)) to false,
            Triple("Study Block", ScheduleType.STUDY, Pair(18 * 60, 20 * 60)) to false,
            Triple("Wind Down & Sleep", ScheduleType.SLEEP, Pair(22 * 60 + 30, 7 * 60)) to true
        )
        defaults.forEach { (meta, enabled) ->
            val cv = ContentValues().apply {
                put("name", meta.first)
                put("type", meta.second.name)
                put("start_minute", meta.third.first)
                put("end_minute", meta.third.second)
                put("days_mask", 0b1111111)
                put("is_enabled", if (enabled) 1 else 0)
                put("is_strict", 1)
            }
            db.insert("schedules", null, cv)
        }
    }

    fun getBlockedApps(): List<BlockedApp> {
        val list = mutableListOf<BlockedApp>()
        readableDatabase.rawQuery(
            "SELECT package_name, app_name, is_blocked FROM blocked_apps ORDER BY app_name COLLATE NOCASE ASC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    BlockedApp(
                        packageName = cursor.getString(0),
                        appName = cursor.getString(1),
                        isBlocked = cursor.getInt(2) == 1
                    )
                )
            }
        }
        return list
    }

    fun getBlockedPackageSet(): Set<String> {
        val set = mutableSetOf<String>()
        readableDatabase.rawQuery(
            "SELECT package_name FROM blocked_apps WHERE is_blocked = 1",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                set.add(cursor.getString(0))
            }
        }
        return set
    }

    fun setAppBlocked(packageName: String, appName: String, blocked: Boolean) {
        val cv = ContentValues().apply {
            put("package_name", packageName)
            put("app_name", appName)
            put("is_blocked", if (blocked) 1 else 0)
        }
        writableDatabase.insertWithOnConflict(
            "blocked_apps",
            null,
            cv,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun getBlockedDomains(): List<BlockedDomain> {
        val list = mutableListOf<BlockedDomain>()
        readableDatabase.rawQuery(
            "SELECT id, domain, is_adult, added_at FROM blocked_domains ORDER BY added_at DESC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    BlockedDomain(
                        id = cursor.getLong(0),
                        domain = cursor.getString(1),
                        isAdult = cursor.getInt(2) == 1,
                        addedAtMillis = cursor.getLong(3)
                    )
                )
            }
        }
        return list
    }

    fun addBlockedDomain(rawDomain: String, isAdult: Boolean = false): Boolean {
        val normalized = rawDomain.trim().lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .substringBefore('/')
            .substringBefore('?')
        if (normalized.isEmpty() || !normalized.contains('.')) return false
        val cv = ContentValues().apply {
            put("domain", normalized)
            put("is_adult", if (isAdult) 1 else 0)
            put("added_at", System.currentTimeMillis())
        }
        val id = writableDatabase.insertWithOnConflict(
            "blocked_domains",
            null,
            cv,
            SQLiteDatabase.CONFLICT_IGNORE
        )
        return id != -1L
    }

    fun removeBlockedDomain(domainId: Long) {
        writableDatabase.delete("blocked_domains", "id = ?", arrayOf(domainId.toString()))
    }

    fun getSchedules(): List<ScheduleBlock> {
        val list = mutableListOf<ScheduleBlock>()
        readableDatabase.rawQuery(
            "SELECT id, name, type, start_minute, end_minute, days_mask, is_enabled, is_strict FROM schedules ORDER BY start_minute ASC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val typeStr = cursor.getString(2)
                val type = runCatching { ScheduleType.valueOf(typeStr) }.getOrDefault(ScheduleType.CUSTOM)
                list.add(
                    ScheduleBlock(
                        id = cursor.getLong(0),
                        name = cursor.getString(1),
                        type = type,
                        startMinuteOfDay = cursor.getInt(3),
                        endMinuteOfDay = cursor.getInt(4),
                        daysMask = cursor.getInt(5),
                        isEnabled = cursor.getInt(6) == 1,
                        isStrict = cursor.getInt(7) == 1
                    )
                )
            }
        }
        return list
    }

    fun upsertSchedule(schedule: ScheduleBlock): Long {
        val cv = ContentValues().apply {
            put("name", schedule.name)
            put("type", schedule.type.name)
            put("start_minute", schedule.startMinuteOfDay)
            put("end_minute", schedule.endMinuteOfDay)
            put("days_mask", schedule.daysMask)
            put("is_enabled", if (schedule.isEnabled) 1 else 0)
            put("is_strict", if (schedule.isStrict) 1 else 0)
        }
        return if (schedule.id == 0L) {
            writableDatabase.insert("schedules", null, cv)
        } else {
            writableDatabase.update("schedules", cv, "id = ?", arrayOf(schedule.id.toString()))
            schedule.id
        }
    }

    fun deleteSchedule(scheduleId: Long) {
        writableDatabase.delete("schedules", "id = ?", arrayOf(scheduleId.toString()))
    }

    fun recordPauseEvent(
        packageName: String,
        appName: String,
        reason: String,
        durationMinutes: Int,
        wasClosedBeforeEntry: Boolean,
        isEmergency: Boolean,
        timestampMillis: Long = System.currentTimeMillis(),
        dateIso: String = LocalDate.now().toString(),
        hourOfDay: Int
    ) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val cv = ContentValues().apply {
                put("package_name", packageName)
                put("app_name", appName)
                put("reason", reason)
                put("duration_minutes", durationMinutes)
                put("was_closed_before_entry", if (wasClosedBeforeEntry) 1 else 0)
                put("is_emergency", if (isEmergency) 1 else 0)
                put("timestamp_millis", timestampMillis)
                put("date_iso", dateIso)
                put("hour_of_day", hourOfDay)
            }
            db.insert("pause_events", null, cv)

            // Ensure daily_stats row exists
            db.execSQL(
                "INSERT OR IGNORE INTO daily_stats (date_iso) VALUES (?)",
                arrayOf(dateIso)
            )
            if (wasClosedBeforeEntry) {
                // Closing an app on the pause screen saves ~10 minutes of mindless scrolling
                db.execSQL(
                    "UPDATE daily_stats SET minutes_saved = minutes_saved + 10 WHERE date_iso = ?",
                    arrayOf(dateIso)
                )
            } else {
                db.execSQL(
                    "UPDATE daily_stats SET opens_count = opens_count + 1 WHERE date_iso = ?",
                    arrayOf(dateIso)
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun addMinutesUsedToday(minutes: Int, dateIso: String = LocalDate.now().toString()) {
        val db = writableDatabase
        db.execSQL("INSERT OR IGNORE INTO daily_stats (date_iso) VALUES (?)", arrayOf(dateIso))
        db.execSQL(
            "UPDATE daily_stats SET minutes_used = minutes_used + ? WHERE date_iso = ?",
            arrayOf<Any>(minutes, dateIso)
        )
    }

    fun addMinutesSavedToday(minutes: Int, dateIso: String = LocalDate.now().toString()) {
        val db = writableDatabase
        db.execSQL("INSERT OR IGNORE INTO daily_stats (date_iso) VALUES (?)", arrayOf(dateIso))
        db.execSQL(
            "UPDATE daily_stats SET minutes_saved = minutes_saved + ? WHERE date_iso = ?",
            arrayOf<Any>(minutes, dateIso)
        )
    }

    fun recordUrgeShieldToday(dateIso: String = LocalDate.now().toString()) {
        val db = writableDatabase
        db.execSQL("INSERT OR IGNORE INTO daily_stats (date_iso) VALUES (?)", arrayOf(dateIso))
        db.execSQL(
            "UPDATE daily_stats SET urge_blocks_count = urge_blocks_count + 1, minutes_saved = minutes_saved + 15 WHERE date_iso = ?",
            arrayOf(dateIso)
        )
    }

    fun recordKindRestartToday(dateIso: String = LocalDate.now().toString()) {
        val db = writableDatabase
        db.execSQL("INSERT OR IGNORE INTO daily_stats (date_iso) VALUES (?)", arrayOf(dateIso))
        db.execSQL(
            "UPDATE daily_stats SET kind_restarts_count = kind_restarts_count + 1 WHERE date_iso = ?",
            arrayOf(dateIso)
        )
    }

    fun getOpensTodayForApp(packageName: String, dateIso: String = LocalDate.now().toString()): Int {
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM pause_events WHERE package_name = ? AND date_iso = ? AND was_closed_before_entry = 0",
            arrayOf(packageName, dateIso)
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    fun getTotalOpensToday(dateIso: String = LocalDate.now().toString()): Int {
        readableDatabase.rawQuery(
            "SELECT opens_count FROM daily_stats WHERE date_iso = ?",
            arrayOf(dateIso)
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    fun getSavedMinutesForDates(dates: List<String>): Map<String, Int> {
        if (dates.isEmpty()) return emptyMap()
        val placeholders = dates.joinToString(",") { "?" }
        val result = mutableMapOf<String, Int>()
        readableDatabase.rawQuery(
            "SELECT date_iso, minutes_saved FROM daily_stats WHERE date_iso IN ($placeholders)",
            dates.toTypedArray()
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result[cursor.getString(0)] = cursor.getInt(1)
            }
        }
        return result
    }

    fun getTotalSavedMinutesAllTime(): Long {
        readableDatabase.rawQuery(
            "SELECT COALESCE(SUM(minutes_saved), 0) FROM daily_stats",
            null
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getLong(0) else 0L
        }
    }

    fun getHardestHourLast7Days(startDateIso: String): Pair<Int?, Int> {
        readableDatabase.rawQuery(
            """
            SELECT hour_of_day, COUNT(*) AS cnt
            FROM pause_events
            WHERE date_iso >= ?
            GROUP BY hour_of_day
            ORDER BY cnt DESC
            LIMIT 1
            """.trimIndent(),
            arrayOf(startDateIso)
        ).use { cursor ->
            return if (cursor.moveToFirst()) {
                cursor.getInt(0) to cursor.getInt(1)
            } else {
                null to 0
            }
        }
    }

    fun getClosedBeforeEntryCountToday(dateIso: String = LocalDate.now().toString()): Int {
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM pause_events WHERE date_iso = ? AND was_closed_before_entry = 1",
            arrayOf(dateIso)
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    companion object {
        private const val DB_NAME = "clarity_on_device.db"
        private const val DB_VERSION = 1
    }
}
