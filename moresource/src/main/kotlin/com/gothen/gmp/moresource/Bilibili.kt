package com.gothen.gmp.moresource

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * B 站公开接口：搜索 → 取 cid → 取音频直链。
 *
 * 只走游客能看到的那部分：不登录、不碰付费/大会员内容；游客一般拿到 64k 的 AAC 音轨，
 * 登录 Cookie 怎么调是 GMP 自己的事，插件这里不保存任何账号。
 *
 * 两个必须的细节：
 *  - 搜索接口要 WBI 签名（img_key + sub_key 混表后和参数一起 md5）；
 *  - 2019 年之后没带 buvid3 Cookie 的请求会被风控挡成 412，先用 spi 接口取一个匿名 buvid。
 */
internal object Bilibili {

    private const val REFERER = "https://www.bilibili.com/"
    private const val NAV = "https://api.bilibili.com/x/web-interface/nav"
    private const val SPI = "https://api.bilibili.com/x/frontend/finger/spi"
    private const val SEARCH = "https://api.bilibili.com/x/web-interface/wbi/search/type"
    private const val VIEW = "https://api.bilibili.com/x/web-interface/view"
    private const val PLAYURL = "https://api.bilibili.com/x/player/playurl"

    /** WBI 混表的固定顺序（B 站前端硬编码的那张表） */
    private val MIXIN_TABLE = intArrayOf(
        46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35, 27, 43, 5, 49,
        33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13, 37, 48, 7, 16, 24, 55, 40, 61,
        26, 17, 0, 1, 60, 51, 30, 4, 22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36,
        20, 34, 44, 52,
    )

    private var cookie: String = ""
    private var mixinKey: String = ""
    private var keysAt = 0L
    private val cidCache = ConcurrentHashMap<String, Long>()

    class Hit(
        val bvid: String,
        val title: String,
        val author: String,
        val durationMs: Long,
        val cover: String,
    )

    private fun headers(): Map<String, String> {
        ensureCookie()
        return if (cookie.isEmpty()) mapOf("Referer" to REFERER) else mapOf("Referer" to REFERER, "Cookie" to cookie)
    }

    /** 取匿名 buvid3 / buvid4；失败也不抛，后面请求可能仍然能过 */
    @Synchronized
    private fun ensureCookie() {
        if (cookie.isNotEmpty()) return
        try {
            val json = JsonParser().parse(Http.get(SPI).text).asJsonObject
            val data = json.getAsJsonObject("data") ?: return
            val b3 = data.get("b_3")?.asString.orEmpty()
            val b4 = data.get("b_4")?.asString.orEmpty()
            if (b3.isNotEmpty()) {
                cookie = "buvid3=$b3" + if (b4.isNotEmpty()) "; buvid4=$b4" else ""
            }
        } catch (_: Throwable) {
        }
    }

    /** WBI 的 mixin key（半小时刷一次）。失败返回空串，接口会退回不带签名的老路子 */
    @Synchronized
    private fun ensureMixin(): String {
        val now = System.currentTimeMillis()
        if (mixinKey.isNotEmpty() && now - keysAt < 30 * 60_000L) return mixinKey
        try {
            val json = JsonParser().parse(Http.get(NAV).text).asJsonObject
            val img = json.getAsJsonObject("data")?.getAsJsonObject("wbi_img")
                ?.get("img_url")?.asString?.substringAfterLast('/')?.substringBefore('.') ?: return mixinKey
            val sub = json.getAsJsonObject("data")?.getAsJsonObject("wbi_img")
                ?.get("sub_url")?.asString?.substringAfterLast('/')?.substringBefore('.') ?: return mixinKey
            val raw = img + sub
            if (raw.length < 64) return mixinKey
            val mixed = StringBuilder()
            for (i in MIXIN_TABLE) mixed.append(raw[i])
            mixinKey = mixed.substring(0, 32)
            keysAt = now
        } catch (_: Throwable) {
        }
        return mixinKey
    }

    private fun md5(text: String): String =
        MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun urlEncode(s: String): String =
        java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    /** 搜索视频。query 里一般放"歌名 歌手"。 */
    fun search(query: String, limit: Int = 20): List<Hit> {
        val key = ensureMixin()
        val params = linkedMapOf(
            "search_type" to "video",
            "keyword" to query,
            "page" to "1",
            "page_size" to limit.coerceIn(1, 50).toString(),
            "order" to "totalrank",
        )
        // WBI：参数按名字排序、拼进 wts，再和 mixin key 一起 md5；wts 必须和签名里用同一个值
        if (key.isNotEmpty()) params["wts"] = (System.currentTimeMillis() / 1000).toString()
        val query0 = params.entries.sortedBy { it.key }.joinToString("&") { (k, v) -> "${urlEncode(k)}=${urlEncode(v)}" }
        val signed = if (key.isEmpty()) query0 else "$query0&w_rid=${md5(query0 + key)}"
        var json = JsonParser().parse(Http.get("$SEARCH?$signed", headers()).text).asJsonObject
        if (json.get("code")?.asInt != 0) {
            // -412 是风控，隔一下重试一次；真的没结果就别死等
            Thread.sleep(600)
            val retry = linkedMapOf<String, String>().apply { putAll(params) }
            if (key.isNotEmpty()) retry["wts"] = (System.currentTimeMillis() / 1000).toString()
            val q2 = retry.entries.sortedBy { it.key }.joinToString("&") { (k, v) -> "${urlEncode(k)}=${urlEncode(v)}" }
            val s2 = if (key.isEmpty()) q2 else "$q2&w_rid=${md5(q2 + key)}"
            json = JsonParser().parse(Http.get("$SEARCH?$s2", headers()).text).asJsonObject
            if (json.get("code")?.asInt != 0) return emptyList()
        }
        val result = json.getAsJsonObject("data")?.getAsJsonArray("result") ?: return emptyList()
        val out = ArrayList<Hit>()
        for (el in result) {
            if (!el.isJsonObject) continue
            val o = el.asJsonObject
            // 曲谱 / 专栏 / 合集这类条目没有 bvid，不能进播放列表，否则点了下载必失败
            val bvid = o.get("bvid")?.asString?.trim().orEmpty()
            if (bvid.isEmpty()) continue
            val title = clean(o.get("title")?.asString.orEmpty())
            val author = o.get("author")?.asString.orEmpty()
            val cover = o.get("pic")?.asString.orEmpty().let { if (it.startsWith("//")) "https:$it" else it }
            val duration = parseDuration(o.get("duration"))
            out += Hit(bvid, title, author, duration, cover)
        }
        return out
    }

    /** 取这首歌的音频直链（游客最高一般是 64k AAC），拿不到返回 null */
    fun streamUrl(bvid: String): String? {
        val cid = cidCache[bvid] ?: run {
            val json = JsonParser().parse(Http.get("$VIEW?bvid=$bvid", headers()).text).asJsonObject
            if (json.get("code")?.asInt != 0) null
            else json.getAsJsonObject("data")?.get("cid")?.asLong
        } ?: return null
        if (cid <= 0) return null
        cidCache[bvid] = cid
        if (cidCache.size > 256) cidCache.clear()

        val json = JsonParser().parse(
            Http.get("$PLAYURL?bvid=$bvid&cid=$cid&fnval=16&fourk=1", headers()).text
        ).asJsonObject
        if (json.get("code")?.asInt != 0) return null
        val data = json.getAsJsonObject("data") ?: return null
        val dash = data.getAsJsonObject("dash")
        val audios = dash?.getAsJsonArray("audio")
        if (audios != null && audios.size() > 0) {
            // 码率最高的那条（30280 > 30232 > 30216）
            var best: JsonObject? = null
            var bestId = -1
            for (el in audios) {
                if (!el.isJsonObject) continue
                val o = el.asJsonObject
                val id = o.get("id")?.asInt ?: 0
                if (id > bestId) { bestId = id; best = o }
            }
            val url = best?.get("baseUrl")?.asString ?: best?.get("base_url")?.asString
            if (!url.isNullOrBlank()) return url
        }
        // 老接口兜底（没有 dash 的旧视频）
        return data.getAsJsonObject("durl")?.let { d ->
            d.getAsJsonArray("durl")?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject?.get("url")?.asString
        }
    }

    /** 音频直链要带 Referer 和 UA，否则 403 */
    fun streamHeaders(): Map<String, String> = mapOf("Referer" to REFERER)

    // ---------------------------------------------------------------- 小工具

    fun clean(text: String): String = text
        .replace(Regex("<[^>]+>"), "")
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">")
        .trim()

    private fun parseDuration(el: com.google.gson.JsonElement?): Long {
        if (el == null || el.isJsonNull) return 0L
        if (el.isJsonPrimitive) {
            val p = el.asJsonPrimitive
            if (p.isNumber) return (p.asLong * 1000L).coerceAtLeast(0)
            val text = p.asString.trim()
            if (text.isEmpty()) return 0L
            text.toLongOrNull()?.let { return it * 1000L }
            val parts = text.split(':')
            var seconds = 0L
            for (part in parts) seconds = seconds * 60 + (part.toLongOrNull() ?: 0L)
            return seconds * 1000L
        }
        return 0L
    }
}