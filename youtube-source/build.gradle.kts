import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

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

kotlin {
    jvmToolchain(21)
}

/**
 * kotlin-stdlib 必须先重定位再塞进 jar。
 *
 * 1.0.0 是直接 zipTree 平铺进去的：那个 jar 在 Forge 里成为一个模块、导出 kotlin.* 包，
 * 和整合包里自带的 kotlinforforge（同样导出 kotlin.*）撞成
 * "Modules gothenmusic_youtube and thedarkcolour.kotlinforforge export package kotlin.text to module puzzleslib"，
 * 模块解析直接失败，游戏连主菜单都进不去。
 * 做法和 GMP 本体一致：挪到 com.gothen.gmp.youtube.shadow.kotlin。
 */
tasks.named<ShadowJar>("shadowJar") {
    archiveBaseName.set("GothenMusic-YouTube")
    archiveVersion.set("1.0.1")
    archiveClassifier.set("")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE

    relocate("kotlin", "com.gothen.gmp.youtube.shadow.kotlin")
    relocate("org.intellij.lang.annotations", "com.gothen.gmp.youtube.shadow.annotations.intellij")
    relocate("org.jetbrains.annotations", "com.gothen.gmp.youtube.shadow.annotations.jetbrains")

    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/MANIFEST.MF")
    exclude("module-info.class", "META-INF/versions/*/module-info.class")
}

// 普通 jar 只是中间产物，交付的是 shadowJar
tasks.jar {
    archiveClassifier.set("thin")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

tasks.build {
    dependsOn(tasks.named("shadowJar"))
}
