package com.gothen.gmp.moresource

import com.gothen.gmp.api.MusicSourceProvider
import com.gothen.gmp.api.ProviderLyric
import com.gothen.gmp.api.ProviderStream
import com.gothen.gmp.api.ProviderTrack

/**
 * YouTube Music 音源（游客接口，不需要登录）。
 * 必须是带公开无参构造的普通 class：ServiceLoader 只会用 newInstance 建实例，
 * Kotlin 的 object 构造函数是私有的，会被判成 "Unable to get public no-arg constructor"。
 */
class YouTubeProvider : MusicSourceProvider {
    override val id: String = "youtube"
    override val label: String = "YouTube Music"
    override val version: String = MoresourceMeta.VERSION
    override val homepage: String = MoresourceMeta.HOMEPAGE

    override fun search(query: String): List<ProviderTrack> = InnerTube.search(query)

    override fun stream(track: ProviderTrack): ProviderStream? = InnerTube.audio(track.id)

    override fun lyrics(track: ProviderTrack): List<ProviderLyric>? = LyricsApi.lyrics(track)
}
