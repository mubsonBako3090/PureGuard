package com.pureguard.app

import android.content.Context
import java.time.LocalDate

object RecoveryStore {
    private const val PREFS = "pureguard_recovery"
    private const val KEY_DAYS = "completed_days"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun completedDays(context: Context): Set<String> {
        val stored = prefs(context).getStringSet(KEY_DAYS, emptySet())?.toSet().orEmpty()
        // Migrate the v0.6.0 single-day checkbox into today's dated history.
        return if (stored.isEmpty() && prefs(context).getBoolean("today_done", false)) {
            val migrated = setOf(LocalDate.now().toString())
            prefs(context).edit().putStringSet(KEY_DAYS, migrated).apply()
            migrated
        } else stored
    }

    fun isTodayComplete(context: Context): Boolean =
        LocalDate.now().toString() in completedDays(context)

    fun setTodayComplete(context: Context, complete: Boolean) {
        val days = completedDays(context).toMutableSet()
        val today = LocalDate.now().toString()
        if (complete) days.add(today) else days.remove(today)
        prefs(context).edit().putStringSet(KEY_DAYS, days).apply()
    }

    fun currentStreak(context: Context): Int {
        val days = completedDays(context)
        var date = LocalDate.now()
        if (date.toString() !in days) date = date.minusDays(1)
        var streak = 0
        while (date.toString() in days) {
            streak++
            date = date.minusDays(1)
        }
        return streak
    }

    fun totalCompleted(context: Context): Int = completedDays(context).size
}
