# Gothen Music · Local Share（NeoForge 26.1.2）

给 GMP 加一个「本地音乐」音源：播放存档文件夹里的歌，并且能一起听。

## 它做什么

- 扫描 `saves/<存档名>/` 下 4 层以内的 `mp3 / flac / ogg / wav / m4a`，外加 `<游戏目录>/localmusic/`；
- 播放时把 `file:` 地址交给 GMP，GMP 直接读盘解码，不联网；
- 一起听时房主放本地歌，GMP 会把音频传给服务器，服务端在运行目录下的 `musicache/` 留一份，其他人从那里取同一份音频。

## GMP 怎么连上它

GMP 本体一行都不用改，它按两个约定找插件：

1. **`META-INF/services/com.gothen.gmp.api.MusicSourceProvider`** —— 里面写实现类的全名（本插件是 `com.gothen.gmp.localshare.LocalShareProvider`）。GMP 启动时用 `ServiceLoader` 扫这一行，`newInstance()` 出一个实例，然后注册到音源列表。
2. **`META-INF/neoforge.mods.toml` + `@Mod("gothenmusic_localshare")`** —— NeoForge 只加载带 `@Mod` 的 jar，这个入口在构造函数里额外调一次 `GmpMusicApi.register(...)`，两条路都走，哪个先到都行。

接口只有五个成员（`com.gothen.gmp.api.MusicSourceProvider`）：

| 成员 | 本插件怎么实现 |
| --- | --- |
| `id` | `local_share`（持久化用的 key） |
| `label` | `本地音乐`（音源菜单里的名字） |
| `search(query)` | 扫目录；关键词空 = 全列，非空 = 按文件名 / 文件夹名筛，最多 400 首 |
| `stream(track)` | 返回 `file:/绝对路径`，GMP 直接读盘；文件没了返回 null |
| `lyrics(track)` | null（本地文件不读歌词） |

编译期只依赖 GMP 的 API 层（`common/core/build/classes/kotlin/main`）和 NeoForge 的加载器 jar，运行时全靠 GMP 提供，所以产物里只多了重定位后的 kotlin-stdlib。

## 构建

```bash
./gradlew build -PgmpRoot=/路径/到/gothens-music-26.2
```

产物：`build/libs/GothenMusic-LocalShare-1.0.0-neoforge-26.1.2.jar`

## 装法

1. Minecraft 26.1.2 + NeoForge 26.1.2.130（Java 25）
2. GMP 本体和这个 jar 一起放进 `mods/`
3. 播放器 → 左侧「音源」→ 本地音乐

服务端要一起听的话，装同版本的 GMP 本体即可（插件不用装到服务端）。
