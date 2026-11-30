package com.pureguard.app

import android.content.Context

object DomainStore {
    private const val PREFS = "pureguard_preferences"
    private const val KEY_DOMAINS = "custom_domains"
    private val builtIn = setOf(
        "exampleadult.invalid", "pornhub.com", "xvideos.com", "xnxx.com", "xhamster.com",
        "redtube.com", "youporn.com", "tube8.com", "brazzers.com", "onlyfans.com"
    )

    fun all(context: Context): Set<String> {
        val custom = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_DOMAINS, emptySet())?.toSet().orEmpty()
        return builtIn + custom
    }

    fun add(context: Context, domain: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val current = prefs.getStringSet(KEY_DOMAINS, emptySet())?.toMutableSet() ?: mutableSetOf()
        current.add(domain.trim().lowercase().trim('.'))
        prefs.edit().putStringSet(KEY_DOMAINS, current).apply()
    }

    fun isBlocked(context: Context, host: String): Boolean {
        val normalized = host.trim('.').lowercase()
        return all(context).any { normalized == it || normalized.endsWith(".$it") }
    }
}
