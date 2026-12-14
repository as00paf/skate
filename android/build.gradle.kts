// Included only with -Pskate.android=true (settings.gradle); build through tools/herdr/build.sh android. AGP and the
// Kotlin plugin come from the root build script's class path, so neither carries a version here.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

repositories {
    google()
    mavenCentral()
}

android {
    namespace = "com.pafoid.skate.android"
    // The build host has only platform android-37; AGP 8.13 was tested up to 36 and only warns.
    compileSdk = 37
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.pafoid.skate.player"
        minSdk = 36 // Android 16: the oldest supported (human decision 2026-12-08); no SDK_INT checks
        targetSdk = 37
        versionCode = 1
        versionName = "0.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Phones (arm64) and the x86_64 emulator; 32-bit ABIs would only grow the APK
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    // Physics natives only. Not transitive: jolt-jni-Android's POM asks for kotlin-stdlib 2.2, which this Kotlin
    // (2.0) cannot read.
    implementation(libs.libbulletjme.android) {
        artifact { classifier = "SpRelease"; type = "aar" }
        isTransitive = false
    }
    implementation(libs.joltjni.android) {
        artifact { classifier = "SpRelease"; type = "aar" }
        isTransitive = false
    }

    testImplementation(libs.junit4)
    // DeviceToolchainTest loads the natives through the engine's NativeLibraryLoader, which needs snaploader
    androidTestImplementation(libs.snaploader)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}

// Until the engine runtime is a module this app can depend on, the app compiles from their sources the parts
// of the engine it uses: the platform host seam, the pack reader, the game loop, and the GL ES backend with the RHI it
// implements and the shader preprocessor. None of these depend on anything else in the engine, nor on LWJGL.
// The engine sources sit in two modules (GameLoop and GameView are desktop-home, the rest runtime)
val engineSourceRoots = listOf("engine-runtime", "engine-desktop").map { rootProject.file("$it/src/main/kotlin") }
val engineSources = tasks.register<Sync>("engineSources") {
    from(engineSourceRoots) {
        include("com/pafoid/skate/engine/platform/host/PlatformHost.kt", "com/pafoid/skate/engine/assets/pack/PackSource.kt")
        include("com/pafoid/skate/game/GameLoop.kt", "com/pafoid/skate/game/GameView.kt")
        include("com/pafoid/skate/engine/render/rhi/*.kt", "com/pafoid/skate/engine/render/rhi/glcommon/**")
        include("com/pafoid/skate/engine/render/rhi/gles/**", "com/pafoid/skate/engine/render/EngineStats.kt")
        include("com/pafoid/skate/engine/render/shader/ShaderPreprocessor.kt")
        // The decoder seams (AndroidAudioDecoder)
        include("com/pafoid/skate/engine/assets/decode/*.kt")
        // kotlinx.serialization, and not used by the GL ES backend
        exclude("com/pafoid/skate/engine/render/rhi/GraphicsBackend.kt")
    }
    into(layout.buildDirectory.dir("generated/engineSources"))
}
android.sourceSets.getByName("main").kotlin.srcDir(layout.buildDirectory.dir("generated/engineSources"))

// AudioDecoder names PcmStreamDecoder, which is declared in StreamingPlayer.kt next to LWJGL code: the app takes only
// the interface, copied as it is. The build fails if the declaration moves or its shape changes.
val pcmStreamDecoderSource = tasks.register("pcmStreamDecoderSource") {
    val source = rootProject.file("engine-runtime/src/main/kotlin/com/pafoid/skate/engine/audio/StreamingPlayer.kt")
    val output = layout.buildDirectory.file("generated/engineInterfaces/com/pafoid/skate/engine/audio/PcmStreamDecoder.kt")
    inputs.file(source)
    outputs.file(output)
    doLast {
        val declaration = Regex("""(?ms)^(/\*\*[^\n]*\*/\n)?interface PcmStreamDecoder\b.*?^}\n""").find(source.readText().replace("\r\n", "\n"))
            ?: throw GradleException("interface PcmStreamDecoder not found in $source")
        output.get().asFile.apply { parentFile.mkdirs() }.writeText("package com.pafoid.skate.engine.audio\n\n${declaration.value}")
    }
}
android.sourceSets.getByName("main").kotlin.srcDir(layout.buildDirectory.dir("generated/engineInterfaces"))

// The instrumented tests also compile the engine's native loader and its cooked-texture codecs (KTX2, ASTC, ETC2)
val engineNativeLoaderSources = tasks.register<Sync>("engineNativeLoaderSources") {
    from(rootProject.file("engine-runtime/src/main/kotlin")) {
        include("com/pafoid/skate/engine/physics3d/native/**", "com/pafoid/skate/engine/utils/Hashing.kt")
        include("com/pafoid/skate/engine/assets/cooked/Ktx2.kt", "com/pafoid/skate/engine/assets/cooked/Astc.kt")
        include("com/pafoid/skate/engine/assets/cooked/Etc2.kt")
    }
    into(layout.buildDirectory.dir("generated/engineNativeLoader"))
}
android.sourceSets.getByName("androidTest").kotlin.srcDir(layout.buildDirectory.dir("generated/engineNativeLoader"))
tasks.matching { it.name.startsWith("compile") && it.name.endsWith("Kotlin") }.configureEach {
    dependsOn(engineSources, engineNativeLoaderSources, pcmStreamDecoderSource)
}

// The pack is read in place from the APK (PlayerFiles), which needs it stored, not deflated
android.androidResources.noCompress += "bin"

// The engine's shaders, which the GL ES backend test compiles on the device
val engineShaderAssets = tasks.register<Sync>("engineShaderAssets") {
    from(rootProject.file("assets/Shaders")) { include("*.glsl") }
    into(layout.buildDirectory.dir("generated/engineShaders/shaders"))
}
android.sourceSets.getByName("androidTest").assets.srcDir(layout.buildDirectory.dir("generated/engineShaders"))
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("AndroidTestAssets") }.configureEach { dependsOn(engineShaderAssets) }
