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
