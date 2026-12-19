# GMP 插件（Addons）

[Gothen's Music Player (GMP)](https://github.com/GothenX/GothenMusicPlayer) 的附属插件都放在这个仓库里，一个插件一个子目录。

GMP 本体内置网易云 / QQ / 酷狗 / 本地 / 服务器曲库，其它音源通过公开 API `com.gothen.gmp.api` 以插件形式外挂。想加自己的音源，照下面插件的写法做一个就行。

## 插件列表

| 插件 | 子目录 | 音源 / 能力 | 支持版本 |
| --- | --- | --- | --- |
| **Moresource** | [`moresource/`](moresource) | B 站音源 + YouTube Music 音源 + B 站自动换源 | 1.20.1 Forge / NeoForge 26.1.2 · 本体 ≥ `0.3.0` |

插件可以叠加安装，音源菜单里会按顺序列出所有已注册的音源，随时切换。

### Moresource 包含什么

- **B 站（Bilibili）**：WBI 签名搜索、取 dash 音轨、带 Referer 下载，搜 B 站上的歌 / MV / 现场直接听音频。
- **YouTube Music**：InnerTube 游客接口（免登录），搜索、取音频地址；歌词走 LRCLIB。
- **自动换源**：本体放不出某首歌时（没版权 / 会员限制），按「歌名 + 歌手 + 时长」严格匹配 B 站同一首歌；匹配不上就不换，宁可不换也不放错版本。

> 旧的 `multisource` / `youtube-source` 工程已合并进 Moresource；升级时请先卸载旧插件再装新的 `GothenMusicPlayer-Moresource`，旧 modId 不再沿用。

### 已暂停公开的插件

- **Local Share**（本地文件 / 服务器曲库插件）：已暂停开源与公众使用，其源码与历史 Release 已从本仓库下架，不再提供下载。

## 通用装法

1. 装 **GMP 本体**（对应 Minecraft 版本 / 加载器）。
2. 把想要的插件 jar 一起丢进 `mods/`。
3. 进游戏 → 播放器 → 音源（左侧菜单）；插件状态也可以在侧栏「插件一览」里查看。

两个 jar 缺一不可：只有插件没有 GMP 时它会安静地不工作；只有 GMP 没有插件时，音源列表里就没有那一项。

## 目录约定

```
gmp-plugins/
├── README.md
├── moresource/                  # Forge 1.20.1 变体
│   ├── build.gradle.kts
│   ├── settings.gradle.kts
│   ├── gradlew / gradle/
│   └── src/main/kotlin/com/gothen/gmp/moresource/
└── moresource-neoforge/         # NeoForge 26.1.2 变体
    ├── build.gradle.kts
    ├── settings.gradle.kts
    ├── gradlew / gradle/
    └── src/main/kotlin/com/gothen/gmp/moresource/
```

每个子目录都是能单独 `./gradlew build` 的工程，互不依赖。GMP 的 API 目前没有发布到 maven，所以构建前需要先构建一次 GMP 本体；插件默认在 `../../gothens-music-26.2` 找它，也可以用 `-PgmpRoot=/路径` 指过去。

## 版本与发版

- 插件版本在 `src/main/resources/META-INF/mods.toml`（NeoForge 为 `neoforge.mods.toml`）里，jar 名由 `build.gradle.kts` 里 shadowJar 的 `archiveBaseName` / `archiveVersion` 决定。
- 发版 tag 用 `<插件>-<版本>` 的格式，比如 `moresource-1.0.0`，一个仓库可以同时挂多个插件的多个版本。
- 需要把第三方库（比如 kotlin-stdlib）打进 jar 时，**必须重定位**（shadow `relocate`）后再打包，否则会和整合包里同名库模块冲突。
- Forge 变体编译为 Java 17 字节码（class 61）；NeoForge 26.1.2 变体为 Java 21 字节码（class 65）。

## 许可

插件归属与许可口径与 GMP 本体一致：基于 DangoMusic 的衍生部分保留上游署名与许可文本；Gothen 自有的新增与修改属于专有内容，源码不公开，未经书面授权不得复制、移植或二次分发。内嵌第三方组件（Kotlin 标准库等）各自保留原有许可。完整说明见本体仓库的 [GMP-版权声明.txt](https://github.com/GothenX/GothenMusicPlayer/blob/main/GMP-版权声明.txt)。
