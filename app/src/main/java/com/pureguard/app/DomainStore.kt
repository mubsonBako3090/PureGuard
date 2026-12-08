package com.pureguard.app

import android.content.Context

object DomainStore {
    private const val PREFS = "pureguard_preferences"
    private const val KEY_DOMAINS = "custom_domains"
    private const val KEY_FEED = "adult_feed_domains"

    // Starter examples only; a maintained adult-domain feed is required for broad coverage.
    private val builtIn = setOf(
        "exampleadult.invalid", "pornhub.com", "xvideos.com", "xnxx.com", "xhamster.com",
        "redtube.com", "youporn.com", "tube8.com", "brazzers.com", "onlyfans.com"
    )

    fun custom(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_DOMAINS, emptySet())?.toSet().orEmpty()

    fun feed(context: Context): Set<String> = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getStringSet(KEY_FEED, emptySet())?.toSet().orEmpty()

    fun replaceFeed(context: Context, domains: Set<String>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putStringSet(KEY_FEED, domains.toSet()).apply()
    }

    fun all(context: Context): Set<String> = builtIn + custom(context) + feed(context)

    fun normalize(raw: String): String = raw.trim().lowercase()
        .removePrefix("https://").removePrefix("http://")
        .substringBefore('/').substringBefore('?').substringBefore('#')
        .removePrefix("www.").trim('.')

    fun add(context: Context, domain: String) {
        val normalized = normalize(domain)
        if (!isValidDomain(normalized)) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val current = prefs.getStringSet(KEY_DOMAINS, emptySet())?.toMutableSet() ?: mutableSetOf()
        current.add(normalized)
        prefs.edit().putStringSet(KEY_DOMAINS, current).apply()
    }

    fun remove(context: Context, domain: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val current = prefs.getStringSet(KEY_DOMAINS, emptySet())?.toMutableSet() ?: mutableSetOf()
        current.remove(normalize(domain))
        prefs.edit().putStringSet(KEY_DOMAINS, current).apply()
    }


    fun addAll(context: Context, domains: Iterable<String>): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val current = prefs.getStringSet(KEY_DOMAINS, emptySet())?.toMutableSet() ?: mutableSetOf()
        var added = 0
        domains.forEach { raw ->
            val normalized = normalize(raw)
            if (isValidDomain(normalized) && normalized !in current && normalized !in builtIn) {
                current.add(normalized)
                added++
            }
        }
        prefs.edit().putStringSet(KEY_DOMAINS, current).apply()
        return added
    }

    /**
     * Accepts plain domain lists and hosts-file rows (e.g. 0.0.0.0 domain.tld).
     * Comments and IP addresses are ignored.
     */
    fun parseBlocklist(text: String): Set<String> {
        val result = linkedSetOf<String>()
        text.lineSequence().forEach { line ->
            val clean = line.substringBefore('#').trim()
            if (clean.isEmpty()) return@forEach
            val fields = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
            val candidate = when {
                fields.size >= 2 && (fields[0] == "0.0.0.0" || fields[0] == "127.0.0.1" || fields[0] == "::") -> fields[1]
                fields.size == 1 -> fields[0]
                else -> return@forEach
            }
            val normalized = normalize(candidate)
            if (isValidDomain(normalized) && normalized != "localhost" && !normalized.endsWith(".localhost")) {
                result.add(normalized)
            }
        }
        return result
    }

    fun isValidDomain(domain: String): Boolean {
        if (domain.length !in 3..253 || !domain.contains('.')) return false
        if (domain.any { it.isWhitespace() || it == '/' || it == ':' }) return false
        return domain.split('.').all { label ->
            label.isNotEmpty() && label.length <= 63 &&
                label.first().isLetterOrDigit() && label.last().isLetterOrDigit() &&
                label.all { it.isLetterOrDigit() || it == '-' }
        }
    }

    fun isBlocked(context: Context, host: String): Boolean {
        val normalized = normalize(host)
        return all(context).any { normalized == it || normalized.endsWith(".$it") }
    }
}
