package com.vietphrase.browser.data

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Cumulative foreground Reader minutes, kept deliberately simple (per-day counter, no session tracking). */
object ReadingStatsStore {
    private const val PREFS = "vp_reading_stats"
    private const val KEY_TOTAL = "minutes_total"
    private const val KEY_TODAY = "minutes_today"
    private const val KEY_DAY = "minutes_day"

    private fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    /** Adds one minute; returns (today, total) after the update, rolling today over on a new day. */
    fun addMinute(context: Context): Pair<Int, Int> {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = todayKey()
        val previousToday = if (p.getString(KEY_DAY, "") == today) p.getInt(KEY_TODAY, 0) else 0
        val newToday = previousToday + 1
        val newTotal = p.getInt(KEY_TOTAL, 0) + 1
        p.edit()
            .putString(KEY_DAY, today)
            .putInt(KEY_TODAY, newToday)
            .putInt(KEY_TOTAL, newTotal)
            .apply()
        return newToday to newTotal
    }

    fun read(context: Context): Pair<Int, Int> {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = if (p.getString(KEY_DAY, "") == todayKey()) p.getInt(KEY_TODAY, 0) else 0
        return today to p.getInt(KEY_TOTAL, 0)
    }

    fun formatMinutes(totalMinutes: Int): String = when {
        totalMinutes < 60 -> "$totalMinutes phút"
        totalMinutes % 60 == 0 -> "${totalMinutes / 60} giờ"
        else -> "${totalMinutes / 60} giờ ${totalMinutes % 60} phút"
    }
}
