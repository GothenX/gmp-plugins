package com.gothen.gmp.moresource

import com.google.gson.JsonParser
import com.gothen.gmp.api.ProviderLyric
import com.gothen.gmp.api.ProviderTrack
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * 歌词：LRCLIB（和手机上的 YouTube Music 客户端用的是同一家），
 * 有逐行时间就用逐行，只有纯文本就每行塞到 0 秒（GMP 会当普通歌词显示）。
 */
internal object LyricsApi {
    private const val BASE = "https://lrclib.net/api"

    fun lyrics(track: ProviderTrack): List<ProviderLyric>? {
        val title = track.title.substringBefore(" (").substringBefore(" 【").trim()
        val artist = track.artists.firstOrNull().orEmpty()
        val seconds = if (track.durationMs > 0) track.durationMs / 1000 else 0
        val query = listOf(title, artist).filter { it.isNotBlank() }.joinToString(" ")
        if (query.isBlank()) return null
        sync("$BASE/get?track_name=${enc(title)}&artist_name=${enc(artist)}" + if (seconds > 0) "&duration=$seconds" else "")?.let { return it }
        val search = json("$BASE/search?q=${enc(query)}") ?: return null
        if (!search.isJsonArray) return null
        for (element in search.asJsonArray) {
            val item = element.takeIf { it.isJsonObject }?.asJsonObject ?: continue
            val synced = text(item, "syncedLyrics")
            if (synced.isNotBlank()) return parse(synced)
            val plain = text(item, "plainLyrics")
            if (plain.isNotBlank()) {
                return plain.lines().filter { it.isNotBlank() }.mapIndexed { i, line -> ProviderLyric(i * 3000L, line.trim()) }
            }
        }
        return null
    }

    private fun sync(url: String): List<ProviderLyric>? {
        val body = json(url)?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        val synced = text(body, "syncedLyrics")
        if (synced.isNotBlank()) return parse(synced)
        val plain = text(body, "plainLyrics")
        if (plain.isBlank()) return null
        return plain.lines().filter { it.isNotBlank() }.mapIndexed { i, line -> ProviderLyric(i * 3000L, line.trim()) }
    }

    private fun parse(lrc: String): List<ProviderLyric> {
        val stamp = Regex("\\[(\\d{1,2}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
        val out = ArrayList<ProviderLyric>()
        for (line in lrc.lines()) {
            val matches = stamp.findAll(line).toList()
            if (matches.isEmpty()) continue
            val body = line.substring(matches.last().range.last + 1).trim()
            if (body.isEmpty()) continue
            for (m in matches) {
                val minutes = m.groupValues[1].toLong()
                val seconds = m.groupValues[2].toLong()
                val fraction = m.groupValues[3]
                val ms = when (fraction.length) {
                    0 -> 0L
                    1 -> fraction.toLong() * 100
                    2 -> fraction.toLong() * 10
                    else -> fraction.toLong()
                }
                out.add(ProviderLyric(minutes * 60_000 + seconds * 1000 + ms, body))
            }
        }
        return out.sortedBy { it.timeMs }.ifEmpty { emptyList() }
    }

    private fun enc(value: String) = java.net.URLEncoder.encode(value, "UTF-8")

    private fun text(obj: com.google.gson.JsonObject, key: String): String =
        obj.get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()

    private fun json(url: String): com.google.gson.JsonElement? = try {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 6000
            conn.readTimeout = 10000
            conn.setRequestProperty("User-Agent", "GothenMusic/1.0 (https://github.com/Gothen/GothenMusic)")
            conn.setRequestProperty("Accept", "application/json")
            if (conn.responseCode !in 200..299) null else {
                val raw = conn.inputStream.use { input ->
                    val out = ByteArrayOutputStream()
                    input.copyTo(out)
                    out.toByteArray()
                }
                JsonParser().parse(String(raw, Charsets.UTF_8))
            }
        } finally {
            conn.disconnect()
        }
    } catch (_: Exception) {
        null
    }
}