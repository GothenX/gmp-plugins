package com.gothen.gmp.moresource

import com.gothen.gmp.api.GmpMusicApi
import com.gothen.gmp.api.MusicSourceProvider
import com.gothen.gmp.api.ProviderException
import com.gothen.gmp.api.ProviderLyric
import com.gothen.gmp.api.ProviderStream
import com.gothen.gmp.api.ProviderTrack
import com.gothen.gmp.api.Substitute
import com.gothen.gmp.api.SubstituteFinder

/** 插件对外声明的版本与主页（供本体「插件一览」右侧显示）。 */
internal object MoresourceMeta {
    const val VERSION = "1.0.0"
    const val HOMEPAGE = "https://github.com/GothenX/gmp-plugins"
}

/**
 * B 站音源：在游戏里搜 B 站上的歌 / MV / 现场，点开直接听音频。
 * 只有搜索与播放，不提供歌词（B 站没有歌词接口）。
 */
class BilibiliProvider : MusicSourceProvider {
    override val id: String = "bilibili"
    override val label: String = "Bilibili"
    override val version: String = MoresourceMeta.VERSION
    override val homepage: String = MoresourceMeta.HOMEPAGE

    override fun search(query: String): List<ProviderTrack> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val hits = try {
            Bilibili.search(q)
        } catch (e: Exception) {
            throw ProviderException("Bilibili search failed: ${e.javaClass.simpleName}")
        }
        return hits.map {
            ProviderTrack(it.bvid, it.title, listOf(it.author), "", it.durationMs, it.cover)
        }
    }

    override fun stream(track: ProviderTrack): ProviderStream? {
        val url = Bilibili.streamUrl(track.id) ?: return null
        return ProviderStream(url, Http.UA, "https://www.bilibili.com/")
    }

    override fun lyrics(track: ProviderTrack): List<ProviderLyric>? = null
}

/**
 * 自动换源：GMP 本体放不出某首歌时（没版权 / 会员限制），来这里按"歌名 + 歌手"搜 B 站，
 * 只有标题对得上、时长差得不多才返回，宁可不换也不放错版本。
 */
class BilibiliSubstitute : SubstituteFinder {
    override val id: String = "bilibili"

    override fun find(title: String, artists: List<String>, durationMs: Long): Substitute? {
        if (title.isBlank()) return null
        val artist = artists.firstOrNull().orEmpty()
        val query = listOf(title, artist).filter { it.isNotBlank() }.joinToString(" ")
        val hits = try {
            Bilibili.search(query, 20)
        } catch (e: Exception) {
            return null
        }
        val want = core(title)
        if (want.isEmpty()) return null
        val wantArtist = core(artist)
        var best: Bilibili.Hit? = null
        var bestDiff = Long.MAX_VALUE
        for (h in hits) {
            val got = core(h.title)
            if (got.isEmpty()) continue
            // 歌名要真的对得上：完全相同 / 一方包含另一方（长度不能差太多，否则就是合集或另一首）
            val same = got == want || got.contains(want) ||
                (want.contains(got) && got.length * 10 >= want.length * 6)
            if (!same) continue
            // 原标题里带歌手就要求候选也带；没带就不强求（很多投稿只写歌名）
            if (wantArtist.isNotEmpty() && wantArtist !in core(h.title + " " + h.author)) continue
            // 时长差超过 60 秒基本不是同一版（live / remix / 合集）
            // 已知原曲时长时，候选没写时长就无法确认是同一版，宁可不换
            if (durationMs > 0 && h.durationMs <= 0) continue
            val diff = if (durationMs <= 0 || h.durationMs <= 0) 59_000L
                       else kotlin.math.abs(h.durationMs - durationMs)
            if (diff > 60_000) continue
            if (diff < bestDiff) { bestDiff = diff; best = h }
        }
        val hit = best ?: return null
        val track = ProviderTrack(hit.bvid, hit.title, listOf(hit.author), "", hit.durationMs, hit.cover)
        return Substitute(id, track)
    }

    /** 去掉【】[]（）里的修饰、MV/4K/修复 之类的噪声、标点，只留能比对的字 */
    internal fun core(text: String): String {
        val stripped = text
            .replace(Regex("[【\\[（(][^】\\]）)]*[】\\]）)]"), " ")
            .replace(Regex("&[a-zA-Z#0-9]+;"), " ")
            .lowercase()
        val tokens = stripped
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
            .split(' ')
            .filter { it.isNotEmpty() && it !in NOISE }
        // 「2160p修复版」这种噪声和分辨率粘在一起，token 级过滤不掉，再按子串刮一遍
        var joined = tokens.joinToString("")
        // 长的先删，不然"修复"会先吃掉"修复版"里的字，留下一个孤零零的"版"
        for (w in NOISE.sortedByDescending { it.length }) if (w.length >= 2) joined = joined.replace(w, "")
        joined = joined.replace(Regex("\\d{3,4}p"), "")
        return joined
    }

    private val NOISE = setOf(
        "mv", "pv", "4k", "8k", "1080p", "2160p", "720p", "hires", "hdr", "flac", "hq", "sq",
        "修复", "高清", "超清", "无损", "试听", "完整版", "官方", "官方版", "正式版", "原版",
        "动态", "歌词", "字幕", "现场", "live", "audio", "lyrics", "official", "video", "music",
        "修复版", "高清版", "超清版", "高音质", "附", "下载", "分享",
    )
}

/** 插件入口：把 B 站 / YouTube Music 音源和 B 站自动换源器一起注册进 GMP */
object Moresource {
    fun install() {
        GmpMusicApi.register(BilibiliProvider())
        GmpMusicApi.register(YouTubeProvider())
        GmpMusicApi.registerFinder(BilibiliSubstitute())
    }
}
