// :engine-runtime: the engine and game code that runs on every platform.
// No window, GL, Vulkan, OpenAL, ImGui, Steam or GraalJS here: those live in :engine-desktop.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    // Test helpers shared by this module's tests and the tests of :engine-desktop and the root project
    `java-test-fixtures`
}

repositories {
    mavenCentral()
    maven { url = uri("https://jitpack.io") }
}

dependencies {
    // Their types appear in engine signatures
    api(libs.joml)
    api(libs.joml.primitives)
    api(libs.kotlinx.coroutines.core)
    api(libs.kotlinx.serialization.json)

    implementation(libs.libbulletjme)
    implementation(libs.joltjni)
    implementation(libs.snaploader)
    implementation("org.luaj:luaj-jse:3.0.1")
    implementation(libs.netty.transport)
    implementation(libs.netty.buffer)
    implementation(libs.javamp3)
    implementation(kotlin("reflect"))
    val kotlinVersion = libs.versions.kotlin.get()
    implementation("org.jetbrains.kotlin:kotlin-scripting-common:$kotlinVersion")
    implementation("org.jetbrains.kotlin:kotlin-scripting-jvm:$kotlinVersion")
    implementation("org.jetbrains.kotlin:kotlin-scripting-jvm-host:$kotlinVersion")
    implementation("org.jetbrains.kotlin:kotlin-scripting-compiler-embeddable:$kotlinVersion")
    implementation("org.jetbrains.kotlin:kotlin-scripting-dependencies:$kotlinVersion")
    // ProjectCodeCompiler calls K2JVMCompiler, which the scripting compiler only brings at run time
    implementation("org.jetbrains.kotlin:kotlin-compiler-embeddable:$kotlinVersion")

    // Interim: class jars only, for the runtime files RuntimeDesktopApiGuardTest still allows.
    // They go when that list is empty.
    implementation(platform(libs.lwjgl.bom))
    implementation(libs.lwjgl)
    implementation(libs.lwjgl.stb)
    implementation(libs.lwjgl.assimp)

    // Tests: the engine's tests move here from the root project. The test setup itself (JUnit, gpu tag, forks, shards,
    // testGpu) is shared by the root build.gradle.kts.
    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    // The online service (services/online, the included build `online`) for tests that start it in-process
    // and talk to it with the engine's client. Tests only: OnlineServiceTestOnlyGuardTest keeps it off main.
    testImplementation("com.pafoid.skate.online:online")
    testImplementation(libs.ktor.server.netty)
    // MainSources: the runtime tests that also scan the engine's sources
    testImplementation(testFixtures(project(":guards")))
    // testFixtures: GpuTest, GlobalStateGuard (auto-registered through its META-INF/services entry and
    // junit-platform.properties) and the fakes and builders tests in several modules use
    testFixturesApi(libs.junit.jupiter)
    testFixturesImplementation(libs.mockk)
    // FakeAudioBackend speaks OpenAL's constants (compile-time values: no native needed)
    testFixturesImplementation(platform(libs.lwjgl.bom))
    testFixturesImplementation(libs.lwjgl.openal)
    // Natives for the tests that load them (Bullet, Jolt, LWJGL's stb and assimp); a game gets them from :engine-desktop
    val lwjglNatives = "natives-windows"
    testRuntimeOnly(libs.lwjgl) { artifact { classifier = lwjglNatives } }
    testRuntimeOnly(libs.lwjgl.stb) { artifact { classifier = lwjglNatives } }
    testRuntimeOnly(libs.lwjgl.assimp) { artifact { classifier = lwjglNatives } }
    testRuntimeOnly(libs.libbulletjme) { artifact { classifier = "SpRelease" } }
    testRuntimeOnly(libs.joltjni) { artifact { classifier = "ReleaseSp" } }
}

kotlin {
    jvmToolchain(17)
}

// The engine shaders live in the repo's assets/Shaders (engine:Shaders/...) and are also put in this module's jar under
// /shaders/, so the editor, the tests, the exported game and the Android player keep a classpath copy. The skater
// configs are engine:Data/... and engine:Animations/... defaults with a jar copy under /configs/.
tasks.processResources {
    from(rootProject.file("assets/Shaders")) { into("shaders") }
    from(rootProject.file("assets/Data")) { include("*.character.json"); into("configs") }
    from(rootProject.file("assets/Animations")) { include("*.controller.json"); into("configs") }
}
