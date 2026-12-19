package com.gothen.gmp.moresource

import net.neoforged.fml.common.Mod

/**
 * 模组入口（NeoForge 26.1.2）。NeoForge 只认带 @Mod 的 jar；这里把 B 站 / YouTube Music
 * 音源和自动换源器一起注册进 GMP。没装 GMP 本体时也不报错，只是没人来问它要歌。
 */
@Mod("gothenmusic_moresource")
class MoresourceMod {
    init {
        Moresource.install()
    }
}
