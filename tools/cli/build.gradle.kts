plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

application {
    mainClass.set("com.pafoid.skate.cli.SkateCliKt")
    applicationName = "skate"
}

distributions.named("main") { contents { from(rootProject.layout.buildDirectory.file("libs/skate-player.apk")) { into("lib") } } }
if (findProject(":android") != null) {
    tasks.matching { it.name in setOf("installDist", "distZip", "distTar") }.configureEach { dependsOn(":android:playerTemplate") }
}

tasks.named<JavaExec>("run") { workingDir = rootProject.projectDir }

tasks.jar {
    val libraries = configurations.runtimeClasspath.get()
    inputs.files(libraries).withPropertyName("launcherLibraries").withPathSensitivity(PathSensitivity.NAME_ONLY)
    manifest { attributes("Class-Path" to libraries.elements.map { jars -> jars.joinToString(" ") { it.asFile.name } }) }
}
tasks.startScripts { classpath = files(tasks.jar) }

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
    workingDir = rootProject.projectDir
    maxHeapSize = "1G"
    val ktsCache = rootProject.layout.buildDirectory.dir("kts-cache").map { it.asFile.absolutePath }
    jvmArgumentProviders += CommandLineArgumentProvider { listOf("-Dskate.scripts.compileCache=${ktsCache.get()}") }
}

kotlin {
    jvmToolchain(17)
}
