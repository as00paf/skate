// :engine-desktop: the desktop side of the engine: the GL and Vulkan backends, the window, GLFW input, OpenAL,
// the desktop decoders, Steam, GraalJS and the desktop game launcher.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

repositories {
    mavenCentral()
    maven { url = uri("https://jitpack.io") }
}

dependencies {
    api(project(":engine-runtime"))

    implementation(platform(libs.lwjgl.bom))
    val lwjglNatives = "natives-windows"
    for (lib in listOf(libs.lwjgl, libs.lwjgl.assimp, libs.lwjgl.glfw, libs.lwjgl.openal, libs.lwjgl.opengl,
        libs.lwjgl.stb, libs.lwjgl.tinyfd, libs.lwjgl.shaderc, libs.lwjgl.vma)) {
        implementation(lib)
        implementation(lib) { artifact { classifier = lwjglNatives } }
    }
    // Vulkan needs no native jar on Windows (it loads the system vulkan-1.dll)
    implementation(libs.lwjgl.vulkan)

    implementation(libs.libbulletjme)
    runtimeOnly(libs.libbulletjme) { artifact { classifier = "SpRelease" } }
    implementation(libs.joltjni)
    runtimeOnly(libs.joltjni) { artifact { classifier = "ReleaseSp" } }

    implementation(libs.steamworks4j)
    implementation("org.graalvm.polyglot:polyglot:24.1.1")
    implementation("org.graalvm.polyglot:js-community:24.1.1")
    implementation("org.webjars.npm:typescript:5.6.3")
    implementation(libs.imageio.webp)
}

kotlin {
    jvmToolchain(17)
}

// Desktop files share packages with :engine-runtime and use its internal declarations (design section 3.3)
val runtimeProject = project(":engine-runtime")
tasks.named<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>("compileKotlin") {
    friendPaths.from(
        runtimeProject.layout.buildDirectory.dir("classes/kotlin/main"),
        runtimeProject.layout.buildDirectory.file("libs/engine-runtime.jar"),
    )
}
