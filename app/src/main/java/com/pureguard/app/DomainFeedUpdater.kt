package com.pureguard.app

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL

/** Downloads the public Block List Project adult-domain hosts list over HTTPS. */
object DomainFeedUpdater {
    const val SOURCE_URL = "https://blocklistproject.github.io/Lists/porn.txt"

    fun update(context: Context): Int {
        val connection = (URL(SOURCE_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 30000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "PureGuard-Android/0.5.0")
        }
        try {
            connection.connect()
            if (connection.responseCode !in 200..299) throw IllegalStateException("Blocklist server returned HTTP ${connection.responseCode}")
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            if (body.length !in 100..25_000_000) throw IllegalStateException("Downloaded list has an unexpected size")
            val parsed = DomainStore.parseBlocklist(body)
            if (parsed.size < 100) throw IllegalStateException("Downloaded list was incomplete (${parsed.size} domains)")
            DomainStore.replaceFeed(context, parsed)
            return parsed.size
        } finally { connection.disconnect() }
    }
}
