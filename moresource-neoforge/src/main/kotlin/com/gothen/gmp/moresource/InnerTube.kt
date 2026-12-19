package com.gothen.gmp.moresource

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.gothen.gmp.api.ProviderException
import com.gothen.gmp.api.ProviderStream
import com.gothen.gmp.api.ProviderTrack
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

/**
 * YouTube Music（InnerTube：music.youtube.com 的 youtubei 接口）的最小客户端。
 *
 * 只做两件事：搜索、取播放地址。曲库和播放都不需要登录。
 * 播放地址只要 audio/mp4（AAC）——GMP 本体带 m4a 解码，Opus 不放。
 */
internal object InnerTube {
    private const val KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
    private const val MUSIC = "https://music.youtube.com"
    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"
    private const val ANDROID_MUSIC_UA = "com.google.android.apps.youtube.music/6.42.52 (Linux; U; Android 11) gzip"

    private fun JsonObject.text(key: String): String =
        get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()

    private fun JsonObject.number(key: String): Long =
        get(key)?.takeIf { it.isJsonPrimitive }?.asLong ?: 0L

    private fun context(clientName: String, clientVersion: String, extra: Map<String, Any> = emptyMap()): JsonObject {
        val client = JsonObject()
        client.addProperty("clientName", clientName)
        client.addProperty("clientVersion", clientVersion)
        client.addProperty("hl", "zh-CN")
        client.addProperty("gl", "US")
        for ((k, v) in extra) {
            when (v) {
                is Int -> client.addProperty(k, v)
                is Boolean -> client.addProperty(k, v)
                else -> client.addProperty(k, v.toString())
            }
        }
        val root = JsonObject()
        root.add("client", client)
        val user = JsonObject()
        user.addProperty("lockedSafetyMode", false)
        root.add("user", user)
        return root
    }

    private fun body(ctx: JsonObject, vararg extra: Pair<String, String>): String {
        val root = JsonObject()
        root.add("context", ctx)
        for ((k, v) in extra) root.addProperty(k, v)
        return root.toString()
    }

    private fun post(path: String, payload: String, userAgent: String): JsonObject = try {
        postOnce(path, payload, userAgent)
    } catch (e: java.io.IOException) {
        throw ProviderException("连不上 YouTube Music（${e.javaClass.simpleName}）。需要能直连 music.youtube.com，请检查网络或代理设置。")
    }

    private fun postOnce(path: String, payload: String, userAgent: String): JsonObject {
        val conn = URL("$MUSIC/youtubei/v1/$path?key=$KEY&prettyPrint=false").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 8000
            conn.readTimeout = 15000
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("Accept-Encoding", "gzip")
            conn.setRequestProperty("User-Agent", userAgent)
            conn.setRequestProperty("Origin", MUSIC)
            conn.setRequestProperty("Referer", "$MUSIC/")
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                ?: throw ProviderException("YouTube Music 返回 $code")
            val raw = stream.use { input ->
                val source = if (conn.contentEncoding?.contains("gzip", true) == true) GZIPInputStream(input) else input
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16384)
                while (true) {
                    val n = source.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > 8 * 1024 * 1024) break
                }
                out.toByteArray()
            }
            val text = String(raw, Charsets.UTF_8).trim()
            if (text.isEmpty()) throw ProviderException("YouTube Music 返回了空内容（$code）")
            return JsonParser().parse(text).asJsonObject
        } finally {
            conn.disconnect()
        }
    }

    // ---------------------------------------------------------------- 搜索

    private val webContext by lazy { context("WEB_REMIX", "1.20240101.00.00") }

    fun search(query: String): List<ProviderTrack> {
        val root = post("search", body(webContext, "query" to query), DESKTOP_UA)
        val items = ArrayList<JsonObject>()
        collect(root, "musicResponsiveListItemRenderer", items)
        return items.mapNotNull { parseItem(it) }.distinctBy { it.id }
    }

    private fun collect(element: JsonElement?, key: String, into: MutableList<JsonObject>) {
        when {
            element == null || element.isJsonNull -> Unit
            element.isJsonObject -> {
                val obj = element.asJsonObject
                obj.get(key)?.takeIf { it.isJsonObject }?.let { into.add(it.asJsonObject) }
                for ((_, value) in obj.entrySet()) collect(value, key, into)
            }
            element.isJsonArray -> for (value in element.asJsonArray) collect(value, key, into)
        }
    }

    private fun runsText(text: JsonElement?): String {
        val obj = text?.takeIf { it.isJsonObject }?.asJsonObject ?: return ""
        obj.get("simpleText")?.takeIf { it.isJsonPrimitive }?.let { return it.asString }
        val runs = obj.getAsJsonArray("runs") ?: return ""
        return runs.joinToString("") { run ->
            run.takeIf { it.isJsonObject }?.asJsonObject?.get("text")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        }
    }

    private fun parseItem(item: JsonObject): ProviderTrack? {
        var videoId = ""
        val candidates = ArrayList<JsonObject>()
        collect(item, "playlistItemData", candidates)
        for (candidate in candidates) {
            val id = candidate.text("videoId")
            if (id.isNotBlank()) { videoId = id; break }
        }
        if (videoId.isBlank()) {
            val browsed = ArrayList<JsonObject>()
            collect(item, "watchEndpoint", browsed)
            videoId = browsed.firstNotNullOfOrNull { it.text("videoId").takeIf { id -> id.isNotBlank() } }.orEmpty()
        }
        if (videoId.isBlank()) return null

        val columns = item.getAsJsonArray("flexColumns") ?: JsonArray()
        val texts = columns.mapNotNull { column ->
            val renderer = column.takeIf { it.isJsonObject }?.asJsonObject
                ?.getAsJsonObject("musicResponsiveListItemFlexColumnRenderer") ?: return@mapNotNull null
            runsText(renderer.get("text"))
        }
        val title = texts.firstOrNull().orEmpty().trim()
        if (title.isBlank()) return null
        val subtitle = texts.getOrNull(1).orEmpty()

        var durationMs = 0L
        val artists = ArrayList<String>()
        var album = ""
        for (part in subtitle.split("•").map { it.trim() }.filter { it.isNotEmpty() }) {
            val time = Regex("^(\\d{1,2}):(\\d{2})(?::(\\d{2}))?$").find(part)
            if (time != null) {
                val a = time.groupValues[1].toLong()
                val b = time.groupValues[2].toLong()
                durationMs = if (time.groupValues[3].isEmpty()) (a * 60 + b) * 1000
                else ((a * 60 + b) * 60 + time.groupValues[3].toLong()) * 1000
                continue
            }
            if (part.contains("次观看") || part.contains("views") || part.contains("播放")) continue
            if (part == "歌曲" || part == "Song" || part == "视频" || part == "Video") continue
            if (artists.isEmpty()) {
                part.split("、", "&", ",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { artists.add(it) }
            } else if (album.isEmpty()) {
                album = part
            }
        }
        if (durationMs == 0L) {
            val fixed = item.getAsJsonArray("fixedColumns")
            val text = fixed?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
                ?.getAsJsonObject("musicResponsiveListItemFixedColumnRenderer")?.let { runsText(it.get("text")) }
            Regex("(\\d{1,2}):(\\d{2})").find(text.orEmpty())?.let {
                durationMs = (it.groupValues[1].toLong() * 60 + it.groupValues[2].toLong()) * 1000
            }
        }

        var cover = ""
        val thumbnails = ArrayList<JsonObject>()
        collect(item, "musicThumbnailRenderer", thumbnails)
        for (renderer in thumbnails) {
            val list = renderer.getAsJsonObject("thumbnail")?.getAsJsonArray("thumbnails") ?: continue
            cover = list.lastOrNull()?.takeIf { it.isJsonObject }?.asJsonObject?.text("url").orEmpty()
            if (cover.isNotEmpty()) break
        }
        if (cover.isEmpty()) {
            val all = ArrayList<JsonObject>()
            collect(item, "thumbnail", all)
            for (renderer in all) {
                val list = renderer.getAsJsonArray("thumbnails") ?: continue
                cover = list.lastOrNull()?.takeIf { it.isJsonObject }?.asJsonObject?.text("url").orEmpty()
                if (cover.isNotEmpty()) break
            }
        }
        if (cover.isEmpty()) cover = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

        return ProviderTrack(videoId, title, artists, album, durationMs, cover)
    }

    // ---------------------------------------------------------------- 播放地址

    private class Client(val name: String, val version: String, val ua: String, val extra: Map<String, Any>)

    private val players = listOf(
        Client("ANDROID_MUSIC", "6.42.52", ANDROID_MUSIC_UA, mapOf(
            "androidSdkVersion" to 30, "osName" to "Android", "osVersion" to "11",
        )),
        Client("IOS", "19.09.3", "com.google.ios.youtube/19.09.3 (iPhone14,3; U; CPU iOS 15_6 like Mac OS X)", mapOf(
            "deviceModel" to "iPhone14,3", "osName" to "iPhone", "osVersion" to "15.6.0.19G71",
        )),
        Client("WEB_REMIX", "1.20240101.00.00", DESKTOP_UA, emptyMap()),
    )

    /** [videoId] 就是 ProviderTrack.id。返回地址时带上取地址那个客户端的 UA。 */
    fun audio(videoId: String): ProviderStream {
        require(videoId.isNotBlank()) { "empty video id" }
        var reason = ""
        for (client in players) {
            val root = try {
                post("player", body(context(client.name, client.version, client.extra),
                    "videoId" to videoId, "contentCheckOk" to "true", "racyCheckOk" to "true"), client.ua)
            } catch (e: Exception) {
                reason = e.message.orEmpty()
                continue
            }
            val status = root.getAsJsonObject("playabilityStatus")
            if (status != null && status.text("status") != "OK") {
                reason = status.text("reason").ifEmpty { status.text("status") }
                continue
            }
            val formats = root.getAsJsonObject("streamingData")?.getAsJsonArray("adaptiveFormats") ?: continue
            val audio = formats.mapNotNull { it.takeIf { e -> e.isJsonObject }?.asJsonObject }
                .filter { it.text("mimeType").startsWith("audio/mp4") }
            // 140 = AAC-LC 128k，最稳；再退到码率最低的 audio/mp4
            val chosen = audio.firstOrNull { it.number("itag") == 140L }
                ?: audio.minByOrNull { it.number("bitrate").takeIf { b -> b > 0 } ?: Long.MAX_VALUE }
            if (chosen == null) {
                reason = "这首歌没有可用的 m4a 音频"
                continue
            }
            val url = directUrl(chosen)
            if (url.isNullOrBlank()) {
                reason = "播放地址被签名保护了（cipher），稍后重试"
                continue
            }
            return ProviderStream(url, client.ua)
        }
        throw ProviderException(
            if (reason.isBlank()) "YouTube Music 没有给出播放地址，换个音源或稍后重试。" else "YouTube Music: $reason"
        )
    }

    private fun directUrl(format: JsonObject): String? {
        format.text("url").takeIf { it.isNotBlank() }?.let { return it }
        val cipher = format.text("signatureCipher").ifEmpty { format.text("cipher") }
        if (cipher.isBlank()) return null
        return try {
            cipher.split("&").mapNotNull { part ->
                val i = part.indexOf('=')
                if (i <= 0) null else part.substring(0, i) to java.net.URLDecoder.decode(part.substring(i + 1), "UTF-8")
            }.toMap()["url"]
        } catch (_: Exception) {
            null
        }
    }
}