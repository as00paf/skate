plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

application {
    mainClass.set("com.pafoid.skate.cli.SkateCliKt")
    applicationName = "skate"
}

// The Android export's template, built into the root build/libs by :android:playerTemplate (build.sh android
// template): the installed CLI finds it in lib/, beside the engine's jars (GameJarLocator.ANDROID_TEMPLATE_NAME).
// Without it (no -Pskate.android=true build yet) the distribution simply has no template.
distributions.named("main") { contents { from(rootProject.layout.buildDirectory.file("libs/skate-player.apk")) { into("lib") } } }
if (findProject(":android") != null) {
    tasks.matching { it.name in setOf("installDist", "distZip", "distTar") }.configureEach { dependsOn(":android:playerTemplate") }
}

// Engine resources and bundled assets are resolved relative to the repository root
tasks.named<JavaExec>("run") { workingDir = rootProject.projectDir }

repositories {
    mavenCentral()
}

dependencies {
    implementation(project(":"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.joml)

    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
}

// The engine's runtime classpath carries only Windows' LWJGL natives (root build.gradle.kts). The CLI runs on the
// build host too (android-smoke.yml's showcasePack on ubuntu, CLI-2), so it adds the host's own when it is not Windows.
val hostLwjglNatives: String? = run {
    val os = System.getProperty("os.name").lowercase()
    val arm64 = System.getProperty("os.arch").lowercase().let { it == "aarch64" || it == "arm64" }
    when {
        os.startsWith("windows") -> null
        os.startsWith("mac") || os.contains("darwin") -> if (arm64) "natives-macos-arm64" else "natives-macos"
        else -> if (arm64) "natives-linux-arm64" else "natives-linux"
    }
}
if (hostLwjglNatives != null) {
    dependencies {
        val lwjglVersion = libs.versions.lwjgl.get()
        for (module in listOf("lwjgl", "lwjgl-assimp", "lwjgl-glfw", "lwjgl-openal", "lwjgl-opengl", "lwjgl-stb", "lwjgl-tinyfd", "lwjgl-shaderc", "lwjgl-vma")) {
            runtimeOnly("org.lwjgl:$module:$lwjglVersion:$hostLwjglNatives")
        }
    }
}

tasks.test {
    useJUnitPlatform()
    // Bundled engine assets copied into generated samples resolve from the repository root
    workingDir = rootProject.projectDir
    maxHeapSize = "1G"
    // The root test JVMs' compiled .kts jars (root build.gradle.kts): exports cook the samples' scripts, and a cold
    // Kotlin compile per script was most of SampleExportTest. A JVM argument, not an input: it never changes a result.
    val ktsCache = rootProject.layout.buildDirectory.dir("kts-cache").map { it.asFile.absolutePath }
    jvmArgumentProviders += CommandLineArgumentProvider { listOf("-Dskate.scripts.compileCache=${ktsCache.get()}") }
}

kotlin {
    jvmToolchain(17)
}
