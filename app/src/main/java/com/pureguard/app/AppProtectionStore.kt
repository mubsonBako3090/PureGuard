package com.pureguard.app

import android.content.Context

object AppProtectionStore {
    private const val PREFS = "pureguard_app_protection"
    private const val KEY_BLOCKED = "blocked_packages"

    fun selected(context: Context): Set<String> = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getStringSet(KEY_BLOCKED, emptySet())?.toSet().orEmpty()

    fun setSelected(context: Context, packageName: String, selected: Boolean) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val current = prefs.getStringSet(KEY_BLOCKED, emptySet())?.toMutableSet() ?: mutableSetOf()
        if (selected) current.add(packageName) else current.remove(packageName)
        prefs.edit().putStringSet(KEY_BLOCKED, current).apply()
    }

    fun isSelected(context: Context, packageName: String): Boolean = packageName in selected(context)
}
