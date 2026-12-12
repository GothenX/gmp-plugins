# GMP 插件（Addons）

[Gothen's Music Player (GMP)](https://github.com/GothenX/gothens-music-player) 的**所有附属插件**都放在这个仓库里，一个插件一个子目录。

GMP 本体不再内置任何在线音源：播放器里只留 网易云 / QQ / 酷狗 / 本地 / 服务器曲库，其它音源全部走公开 API `com.gothen.gmp.api`，以插件形式外挂。想加自己的音源，照下面任一插件的写法做一个就行。

## 插件列表

| 插件 | 子目录 | 支持版本 | 下载 |
| --- | --- | --- | --- |
| **YouTube Music** — YouTube Music 音源（游客接口，免登录） | [`youtube-source/`](youtube-source) | 1.20.1 Forge / Java 17+ / GMP 0.2.6-beta+ | [youtube-1.0.2](https://github.com/GothenX/gmp-plugins/releases/tag/youtube-1.0.2) |
| **Local Share** — 本地音乐音源：直接放存档文件夹里的歌，一起听时经服务器 `musicache` 分发给其他人 | [`local-share/`](local-share)、[`local-share-neoforge/`](local-share-neoforge) | 1.20.1 Forge / 26.1.2 NeoForge | [localshare-1.0.0](https://github.com/GothenX/gmp-plugins/releases/tag/localshare-1.0.0) |

插件可以叠加安装，音源菜单里会按顺序列出所有已注册的音源，随时切换。

> YouTube Music 请用 **1.0.2 及以上**。前面两个版本各有一个致命问题：
> - 1.0.0：kotlin-stdlib 未重定位就打进 jar，和整合包里常见的 `kotlinforforge` 抢同一个 `kotlin.*` 包，Forge 启动时模块解析失败（`Modules ... export package kotlin.text to module ...`），游戏直接进不去。
> - 1.0.1：字节码是 Java 21（class 65），跑在 Java 17 上直接 `UnsupportedClassVersionError`；另外清单里残留 `Multi-Release: true`，安卓 / FCL 上扫 mods 时可能 `NoSuchFileException`。

## 通用装法

1. 装 **GMP 本体**（对应 Minecraft 版本 / 加载器）
2. 把想要的插件 jar 一起丢进 `mods/`
3. 进游戏 → 播放器 → 音源（左侧菜单）

两个 jar 缺一不可：只有插件没有 GMP 时它会安静地不工作；只有 GMP 没有插件时，音源列表里就没有那一项。

## 目录约定

```
gmp-plugins/
├── LICENSE              # GPL-3.0，全部插件同一许可
├── README.md
└── youtube-source/      # 一个插件 = 一个独立 Gradle 工程
    ├── build.gradle.kts
    ├── settings.gradle.kts
    ├── gradlew / gradle/
    └── src/main/kotlin/com/gothen/gmp/youtube/
```

每个子目录都是能单独 `./gradlew build` 的工程，互不依赖。GMP 的 API 目前没有发布到 maven，所以构建前需要先构建一次 GMP 本体，插件默认在 `../../gothens-music-26.2` 找它，也可以用 `-PgmpRoot=/路径` 指过去。

## 版本与发版

- 每个插件自己的版本在 `src/main/resources/META-INF/mods.toml` 里，jar 名由 `build.gradle.kts` 里 shadowJar 的 `archiveVersion` 决定。
- 发版 tag 用 `<插件>-<版本>` 的格式，比如 `youtube-1.0.2`，这样一个仓库能同时挂多个插件的多个版本。
- 需要把第三方库（比如 kotlin-stdlib）打进 jar 时，**必须重定位**（shadow `relocate`）后再打包，否则会和整合包里同名库模块冲突。
- 目标是 1.20.1 时，字节码要用 **Java 17**（`jvmTarget = JVM_17`），别用 JDK 21 的默认 class 65。

## 许可

GPL-3.0，见 [LICENSE](LICENSE)。GMP 本体同样以 GPL-3.0 发布。
