// :engine-runtime: the engine and game code that runs on every platform.
// No window, GL, Vulkan, OpenAL, ImGui, Steam or GraalJS here: those live in :engine-desktop.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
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
}

kotlin {
    jvmToolchain(17)
}
