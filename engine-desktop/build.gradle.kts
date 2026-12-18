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
    implementation(libs.lwjgl)
    implementation(libs.lwjgl.assimp)
    implementation(libs.lwjgl.glfw)
    implementation(libs.lwjgl.openal)
    implementation(libs.lwjgl.opengl)
    implementation(libs.lwjgl.stb)
    implementation(libs.lwjgl.tinyfd)
    implementation(libs.lwjgl.shaderc)
    implementation(libs.lwjgl.vma)
    implementation(libs.lwjgl) { artifact { classifier = lwjglNatives } }
    implementation(libs.lwjgl.assimp) { artifact { classifier = lwjglNatives } }
    implementation(libs.lwjgl.glfw) { artifact { classifier = lwjglNatives } }
    implementation(libs.lwjgl.openal) { artifact { classifier = lwjglNatives } }
    implementation(libs.lwjgl.opengl) { artifact { classifier = lwjglNatives } }
    implementation(libs.lwjgl.stb) { artifact { classifier = lwjglNatives } }
    implementation(libs.lwjgl.tinyfd) { artifact { classifier = lwjglNatives } }
    implementation(libs.lwjgl.shaderc) { artifact { classifier = lwjglNatives } }
    implementation(libs.lwjgl.vma) { artifact { classifier = lwjglNatives } }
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

    // Tests: the desktop tests move here from the root project (the natives are above). The test setup itself (JUnit,
    // gpu tag, forks, shards, testGpu) is shared by the root build.gradle.kts.
    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(testFixtures(project(":engine-runtime")))
    // MainSources: the desktop tests that also scan the engine's sources (audio, script host discovery)
    testImplementation(testFixtures(project(":guards")))
    // GameModuleExportTest compiles a project's Code/ module as the editor does (the plugin stays out of the game jar)
    testRuntimeOnly("org.jetbrains.kotlin:kotlin-serialization-compiler-plugin-embeddable:${libs.versions.kotlin.get()}")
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
// Its tests see the runtime's internals and those of the runtime's test fixtures, as root's tests do
tasks.named<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>("compileTestKotlin") {
    friendPaths.from(
        runtimeProject.layout.buildDirectory.dir("classes/kotlin/main"),
        runtimeProject.layout.buildDirectory.file("libs/engine-runtime.jar"),
        runtimeProject.layout.buildDirectory.dir("classes/kotlin/testFixtures"),
        runtimeProject.layout.buildDirectory.file("libs/engine-runtime-test-fixtures.jar"),
    )
}
