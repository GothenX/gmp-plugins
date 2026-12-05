repositories {
    mavenCentral()
    maven("https://maven.fabricmc.net/")
    maven("https://maven.minecraftforge.net/")
}

plugins {
    kotlin("jvm") version "2.2.21"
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

tasks.jar {
    archiveBaseName.set("GothenMusic-YouTube")
    archiveVersion.set("1.0.0")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    // kotlin-stdlib 直接塞进去，玩家的 mods 目录里不需要再放别的东西
    from(configurations.runtimeClasspath.get().map { if (it.isDirectory) it else zipTree(it) }) {
        exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/MANIFEST.MF", "module-info.class")
    }
}