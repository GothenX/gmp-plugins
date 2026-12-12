package com.gothen.gmp.youtube

import com.gothen.gmp.api.GmpMusicApi
import net.minecraftforge.fml.common.Mod

/**
 * 这个 jar 的模组入口。Forge 只认带 @Mod 的 jar，所以这里只做一件事：
 * 把自己注册成 GMP 的一个音源。GMP 没装的时候不报错，只是没人来问它要歌。
 */
@Mod("gothenmusic_youtube")
class YouTubeMod {
    init {
        GmpMusicApi.register(YouTubeProvider())
    }
}
