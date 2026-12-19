import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

repositories {
    mavenCentral()
}

plugins {
    kotlin("jvm") version "2.2.21"
    id("com.gradleup.shadow") version "9.2.2"
}

// 只依赖 GMP 本体里的 API 层（compileOnly：运行时由 GMP 提供，不打进产物）。
val gmpRoot = file((findProperty("gmpRoot") as String?) ?: "../..")
val gmpApi = gmpRoot.resolve("common/core/build/classes/kotlin/main")
if (!gmpApi.exists()) {
    throw GradleException("找不到 GMP 的 API 产物：$gmpApi\n先构建一次 GMP 本体，或用 -PgmpRoot=... 指定 GMP 源码根目录")
}
// NeoForge 26.1.2 的加载器 jar：只要 @Mod 这个注解
val neoforgeLoader = gmpRoot.resolve("modern/libs/loader.jar")
if (!neoforgeLoader.exists()) {
    throw GradleException("找不到 NeoForge 加载器 jar：$neoforgeLoader")
}

dependencies {
    compileOnly(files(gmpApi))
    compileOnly(files(neoforgeLoader))
    compileOnly("com.google.code.gson:gson:2.10")
    implementation(kotlin("stdlib"))
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

tasks.named<ShadowJar>("shadowJar") {
    archiveBaseName.set("GothenMusicPlayer-Moresource")
    archiveVersion.set("1.0.0")
    archiveClassifier.set("neoforge-26.1.2")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE

    // kotlin-stdlib 挪进自己的命名空间：整合包里常带 kotlinforforge，包冲突会让模块解析直接失败
    relocate("kotlin", "com.gothen.gmp.moresource.shadow.kotlin")
    relocate("org.intellij.lang.annotations", "com.gothen.gmp.moresource.shadow.annotations.intellij")
    relocate("org.jetbrains.annotations", "com.gothen.gmp.moresource.shadow.annotations.jetbrains")

    exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/MANIFEST.MF")
    exclude("module-info.class", "META-INF/versions/*/module-info.class")
    manifest {
        attributes(
            "Manifest-Version" to "1.0",
            "Implementation-Title" to "Gothen Music · Moresource",
            "Implementation-Version" to "1.0.0",
        )
    }
}

// shadowJar 会合并 kotlin-stdlib 的清单，Multi-Release: true 会盖掉上面写的；
// jar 里又没有 META-INF/versions/，Forge/NeoForge 在 Android 上解析会 NoSuchFileException。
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

tasks.jar { archiveClassifier.set("thin"); duplicatesStrategy = DuplicatesStrategy.EXCLUDE }
tasks.build { dependsOn(tasks.named("shadowJar")) }
