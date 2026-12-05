# Gothen Music · YouTube Music

给 [Gothen's Music Player (GMP)](https://github.com/GothenX/gothens-music-player) 用的**独立音源附属模组**：装上之后，播放器左侧「音源」菜单里会多出 **YouTube Music**。

GMP 本体不再内置任何在线音源，音源全部走公开 API 以附属模组的形式外挂 —— 这个仓库就是其中一个实现。

- **Minecraft 1.20.1 · Forge 47.3.0**（`loaderVersion="[47,)"`）· 运行环境 **Java 17+**
- modId：`gothenmusic_youtube` · 1.0.2
- 游客接口，不需要登录、不需要账号、不保存任何凭据

## 装法

1. Minecraft 1.20.1 + Forge
2. 把 **GMP 本体**（`GothenMusic-0.2.6-beta+1.20.1-forge.jar` 或更高）放进 `mods/`
3. 把这个 jar（`GothenMusic-YouTube-1.0.2.jar`）也放进 `mods/`
4. 进游戏 → 播放器 → 音源 → YouTube Music

两个 jar 缺一不可：只有插件没有 GMP 时它什么也不做，只有 GMP 没有插件时音源列表里就没有这一项。

## 前面两个版本为什么不能用

- **1.0.0**：把 kotlin-stdlib 原样铺进 jar，和整合包里常见的 `kotlinforforge` 抢同一个 `kotlin.*` 包，Forge 启动时直接模块解析失败：
  `Modules gothenmusic_youtube and thedarkcolour.kotlinforforge export package kotlin.text to module ...`，游戏进不去。1.0.1 起 kotlin 被重定位到 `com.gothen.gmp.youtube.shadow.kotlin`。
- **1.0.1**：构建用的是 Java 21，字节码是 class 65，玩家拿 Java 17 启动就：
  `UnsupportedClassVersionError: com/gothen/gmp/youtube/YouTubeMod has been compiled by a more recent version of the Java Runtime (class file version 65.0), ... only recognizes class file versions up to 61.0`。

**1.0.2** 把两者一起修了：kotlin 仍重定位，字节码固定 **Java 17（class 61）**，Java 17 / 21 都能跑；顺手去掉了清单里从 kotlin-stdlib 继承来的 `Multi-Release: true`（安卓 / FCL 扫 mods 时可能 `NoSuchFileException`）。功能一行没改。

## 它做了什么

- **搜索**：`music.youtube.com` 的 InnerTube 游客接口，解析 `musicResponsiveListItemRenderer`，歌曲 / 视频 / 专辑条目都能出。
- **取流**：依次尝试 `ANDROID_MUSIC` → `IOS` → `WEB_REMIX` 三个客户端拿直链，只接受 `audio/mp4`，优先 itag 140；`signatureCipher` 形式的地址也会还原。
- **解码**：AAC / m4a 的解码留在 GMP 本体里（通用能力），插件只负责交「URL + User-Agent」。
- **歌词**：先查 [LRCLIB](https://lrclib.net) 的 `/api/get`，没有就 `/api/search`，按 LRC 解析成时间轴。

> 说明：YouTube Music 上大量中文歌是用户上传的翻唱 / 合集，搜索结果里也混着歌曲、视频、专辑三类条目，看起来会不像「正规曲库」。

## 怎么接一个自己的音源

GMP 本体里有公开 API 包 `com.gothen.gmp.api`：

```kotlin
interface MusicSourceProvider {
    val id: String        // 唯一标识，比如 "youtube"
    val label: String     // 菜单里显示的名字
    fun search(query: String): List<ProviderTrack>
    fun stream(track: ProviderTrack): ProviderStream?
    fun lyrics(track: ProviderTrack): List<ProviderLyric>?
}
```

1. 实现 `MusicSourceProvider`；
2. 写 `META-INF/services/com.gothen.gmp.api.MusicSourceProvider`，内容是实现类的全限定名；
3. 用 `@Mod` 写一个入口，在初始化时 `GmpMusicApi.register(你的实现)`（服务文件 + 反射兜底两条路都行）。

GMP 用宿主类加载器扫描，Forge / Fabric 把所有模组拼在同一个 loader 里，所以跨 jar 注册没问题。

## 自己构建

GMP 的 API 目前没有单独发布到 maven，所以需要先构建一次 GMP 本体，让 `common/core/build/classes/kotlin/main` 有产物。默认在 `../../gothens-music-26.2` 找 GMP 源码，不在那儿就加 `-PgmpRoot=/路径/到/gothens-music-26.2`：

```bash
# GMP 本体（在 gothens-music-26.2/modern 下）
./gradlew :1.20.1-forge:classes

# 本插件
cd gmp-plugins/youtube-source && ./gradlew shadowJar
# 产物：build/libs/GothenMusic-YouTube-1.0.2.jar
```

构建用 JDK 17 及以上都行，`build.gradle.kts` 里已经写死 `jvmTarget = JVM_17` 与 `-Xjdk-release=17`，不会再出 class 65。`kotlin-stdlib` 会被重定位后打包进 jar，玩家的 mods 目录里不用再另放依赖，也不会和 kotlinforforge 冲突。

## 许可

GPL-3.0，见[仓库根目录的 LICENSE](../LICENSE)。GMP 本体同样以 GPL-3.0 发布。
