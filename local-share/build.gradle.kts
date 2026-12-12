import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

repositories {
    mavenCentral()
    maven("https://maven.fabricmc.net/")
    maven("https://maven.minecraftforge.net/")
}

plugins {
    kotlin("jvm") version "2.2.21"
    id("com.gradleup.shadow") version "9.2.2"
}

// 只依赖 GMP 本体里那一层 API（compileOnly：运行时由 GMP 提供，不重复打包）。
// GMP 源码不在默认位置时用 -PgmpRoot=/路径/到/gothens-music-26.2 指定。
val gmpRoot = file((findProperty("gmpRoot") as String?) ?: "../..")
val gmpApi = gmpRoot.resolve("common/core/build/classes/kotlin/main")
if (!gmpApi.exists()) {
    throw GradleException("找不到 GMP 的 API 产物：$gmpApi\n先构建一次 GMP 本体（modern 下 :1.20.1-forge:classes），或用 -PgmpRoot=... 指定 GMP 源码根目录")
}

dependencies {
    compileOnly(files(gmpApi))
    compileOnly("com.google.code.gson:gson:2.10")
    // 只要 @Mod 这一个注解
    compileOnly("net.minecraftforge:javafmllanguage:1.20.1-47.3.0")
    implementation(kotlin("stdlib"))
}

/**
 * 编译用 JDK 21，但字节码必须是 Java 17（class 61）。
 * 1.20.1 的玩家大多跑 Java 17，class 65 会直接 UnsupportedClassVersionError：
 * "YouTubeMod has been compiled by a more recent version of the Java Runtime (class file version 65.0),
 *  this version ... only recognizes class file versions up to 61.0"。
 */
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        // 用到 JDK 17 之后才有的 API 时直接编译报错，而不是运行时炸
        freeCompilerArgs.add("-Xjdk-release=17")
    }
}

/**
 * kotlin-stdlib 必须先重定位再塞进 jar。
 *
 * 1.0.0 是直接 zipTree 平铺进去的：那个 jar 在 Forge 里成为一个模块、导出 kotlin.* 包，
 * 和整合包里自带的 kotlinforforge（同样导出 kotlin.*）撞成
 * "Modules gothenmusic_youtube and thedarkcolour.kotlinforforge export package kotlin.text to module puzzleslib"，
 * 模块解析直接失败，游戏连主菜单都进不去。
 * 做法和 GMP 本体一致：挪到 com.gothen.gmp.localshare.shadow.kotlin。
 */
tasks.named<ShadowJar>("shadowJar") {
    archiveBaseName.set("GothenMusic-LocalShare")
    archiveVersion.set("1.0.1")
    archiveClassifier.set("")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE

    relocate("kotlin", "com.gothen.gmp.localshare.shadow.kotlin")
    relocate("org.intellij.lang.annotations", "com.gothen.gmp.localshare.shadow.annotations.intellij")
    relocate("org.jetbrains.annotations", "com.gothen.gmp.localshare.shadow.annotations.jetbrains")

    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/MANIFEST.MF")
    exclude("module-info.class", "META-INF/versions/*/module-info.class")
    // 1.0.1 还漏了一条：kotlin-stdlib 的 manifest 带 Multi-Release: true，被打进成品后
    // jar 里却没有 META-INF/versions/ 目录。Forge 的 UnionFileSystem 在 Android/FCL 上按
    // Multi-Release 去解析 /META-INF/versions 就会 NoSuchFileException，扫 mods 目录时直接崩。
    // 这里显式写死清单，把 Multi-Release 去掉。
    manifest {
        attributes(
            "Manifest-Version" to "1.0",
            "Implementation-Title" to "Gothen Music · Local Share",
            "Implementation-Version" to "1.0.1",
        )
    }
}

// ShadowJar 会把依赖 jar 的清单合并进来，kotlin-stdlib 的 Multi-Release: true 会盖掉上面写的值，
// 而我们的 jar 里又没有 META-INF/versions/，Forge 在 Android 上一解析就 NoSuchFileException。
// 所以最后再改一次成品清单，把这条属性删掉。
tasks.named<ShadowJar>("shadowJar") {
    doLast {
        val jar = archiveFile.get().asFile
        val tmp = File(jar.parentFile, jar.name + ".tmp")
        ZipInputStream(jar.inputStream()).use { zin ->
            ZipOutputStream(tmp.outputStream()).use { zout ->
                var e = zin.nextEntry
                while (e != null) {
                    val data = zin.readBytes()
                    if (e.name.equals("META-INF/MANIFEST.MF", ignoreCase = true)) {
                        val text = String(data, Charsets.UTF_8)
                            .lineSequence()
                            .filterNot { it.lowercase().startsWith("multi-release") }
                            .joinToString("\r\n")
                        zout.putNextEntry(ZipEntry(e.name))
                        zout.write(text.toByteArray(Charsets.UTF_8))
                    } else {
                        zout.putNextEntry(ZipEntry(e.name).apply { time = e.time })
                        zout.write(data)
                    }
                    zout.closeEntry()
                    zin.closeEntry()
                    e = zin.nextEntry
                }
            }
        }
        jar.delete()
        if (!tmp.renameTo(jar)) throw GradleException("清单修正失败：$tmp")
    }
}

// 普通 jar 只是中间产物，交付的是 shadowJar
tasks.jar {
    archiveClassifier.set("thin")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

tasks.build {
    dependsOn(tasks.named("shadowJar"))
}
