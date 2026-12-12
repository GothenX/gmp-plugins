package com.gothen.gmp.localshare

import com.gothen.gmp.api.MusicSourceProvider
import com.gothen.gmp.api.ProviderLyric
import com.gothen.gmp.api.ProviderStream
import com.gothen.gmp.api.ProviderTrack
import java.io.File

/**
 * 本地音乐（存档文件夹）音源。
 *
 * 扫的是游戏目录下 `saves/<存档名>/` 里的音频文件（递归），另外也扫游戏目录下的 `localmusic/`，
 * 这样把歌丢进存档文件夹里就能在播放器里看到，还能用搜索框筛。
 *
 * 播放时给 GMP 一个 `file:` 地址，GMP 直接读盘解码。一起听的时候房主放这首歌，
 * GMP 会把音频传给服务器（服务器目录下 `musicache/` 留一份），别人从服务器取同一份，听到的就是这个文件。
 */
class LocalShareProvider : MusicSourceProvider {

    override val id: String = "local_share"
    override val label: String = "本地音乐"

    private val audioExt = setOf("mp3", "flac", "ogg", "wav", "m4a")

    /** 游戏目录：优先问 Forge 要，拿不到就用运行目录 */
    private val gameDir: File by lazy {
        val fromForge = runCatching {
            val cls = Class.forName("net.minecraftforge.fml.loading.FMLPaths")
            @Suppress("UNCHECKED_CAST")
            val supplier = cls.getMethod("GAMEDIR").invoke(null) as java.util.function.Supplier<java.nio.file.Path>
            supplier.get().toFile()
        }.getOrNull()
        fromForge ?: File(System.getProperty("user.dir") ?: ".")
    }

    /** 扫哪些目录：每个存档文件夹 + 游戏目录下的 localmusic */
    private fun roots(): List<File> {
        val list = ArrayList<File>()
        File(gameDir, "saves").listFiles()?.filter { it.isDirectory }?.forEach { list += it }
        File(gameDir, "localmusic").takeIf { it.isDirectory }?.let { list += it }
        return list
    }

    private fun files(): List<File> {
        val out = ArrayList<File>()
        for (root in roots()) {
            root.walkTopDown()
                .maxDepth(4)
                .onEnter { it.name != ".git" && it.name != "cache" }
                .filter { it.isFile && it.extension.lowercase() in audioExt }
                .forEach { out += it }
        }
        return out.sortedBy { it.absolutePath.lowercase() }
    }

    override fun search(query: String): List<ProviderTrack> {
        val asked = query.trim().lowercase()
        val all = files()
        var matched = all.asSequence()
            .filter { asked.isEmpty() || it.nameWithoutExtension.lowercase().contains(asked) || it.parentFile.name.lowercase().contains(asked) }
        // 老版本本体会把空搜索拦掉，所以「没匹配到」也退回全部，输个字母就能看到整个曲库
        if (asked.isNotEmpty() && all.isNotEmpty() && matched.none()) matched = all.asSequence()
        return matched
            .take(400)
            .map { f ->
                ProviderTrack(
                    id = f.absolutePath,
                    title = f.nameWithoutExtension,
                    artists = listOf(f.parentFile.name),
                    album = f.parentFile.parentFile?.name ?: "",
                    durationMs = 0L,
                    coverUrl = "",
                )
            }
            .toList()
    }

    override fun stream(track: ProviderTrack): ProviderStream? {
        val f = File(track.id)
        if (!f.isFile) return null
        // 走插件自带的本地 HTTP 服务：本体只认 http(s)，这样老版本本体也能放
        val url = LocalFileServer.url(f) ?: return null
        return ProviderStream(url, "")
    }

    override fun lyrics(track: ProviderTrack): List<ProviderLyric>? = null
}