package com.gothen.gmp.youtube

import com.gothen.gmp.api.MusicSourceProvider
import com.gothen.gmp.api.ProviderLyric
import com.gothen.gmp.api.ProviderStream
import com.gothen.gmp.api.ProviderTrack

/**
 * GMP 的 YouTube Music 音源。GMP 通过 META-INF/services 自动发现这个类
 * （见 resources/META-INF/services/com.gothen.gmp.api.MusicSourceProvider）。
 *
 * 必须是带公开无参构造的普通 class：ServiceLoader 只会用 newInstance 建实例，
 * Kotlin 的 object 构造函数是私有的，会被判成 "Unable to get public no-arg constructor"。
 */
class YouTubeProvider : MusicSourceProvider {
    override val id: String = "youtube"
    override val label: String = "YouTube Music"

    override fun search(query: String): List<ProviderTrack> = InnerTube.search(query)

    override fun stream(track: ProviderTrack): ProviderStream? = InnerTube.audio(track.id)

    override fun lyrics(track: ProviderTrack): List<ProviderLyric>? = LyricsApi.lyrics(track)
}