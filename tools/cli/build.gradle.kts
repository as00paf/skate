plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

application {
    mainClass.set("com.pafoid.skate.cli.SkateCliKt")
    applicationName = "skate"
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
