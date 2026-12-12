package com.gothen.gmp.localshare

import com.gothen.gmp.api.GmpMusicApi
import net.neoforged.fml.common.Mod

/**
 * 模组入口（NeoForge 26.1.2）。加载器只认带 @Mod 的 jar，这里把自己注册成 GMP 的一个音源：
 * 播放器左侧"音源"菜单里会多出「本地音乐」。
 * 没装 GMP 本体时也不报错，只是没人来问它要歌。
 */
@Mod("gothenmusic_localshare")
class LocalShareMod {
    init {
        GmpMusicApi.register(LocalShareProvider())
    }
}
