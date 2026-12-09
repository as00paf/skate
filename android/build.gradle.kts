// AND-1: the Android player app (docs/design/TLG-12.md §4). Included only with -Pskate.android=true (settings.gradle);
// build it through tools/herdr/build.sh android compile|test|assemble|device. AGP and the Kotlin plugin come from the
// root build script's class path, so neither carries a version here.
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
    // The build host has only platform android-37 (TLG-12 §3); AGP 8.13 was tested up to 36 and warns, nothing more.
    compileSdk = 37
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.pafoid.skate.player"
        minSdk = 36 // Android 16: the oldest supported (human decision 2026-12-08, TLG-12 §9 Q6); no SDK_INT checks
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
    // Physics natives only (jni/<abi>/lib*.so): the Java API arrives with the engine runtime (TLG-12 slice 2). Not
    // transitive: jolt-jni-Android's POM asks for kotlin-stdlib 2.2, which this Kotlin (2.0) cannot read.
    implementation(libs.libbulletjme.android) {
        artifact { classifier = "SpRelease"; type = "aar" }
        isTransitive = false
    }
    implementation(libs.joltjni.android) {
        artifact { classifier = "SpRelease"; type = "aar" }
        isTransitive = false
    }

    testImplementation(libs.junit4)
    // PHY-62: DeviceToolchainTest loads the natives through the engine's NativeLibraryLoader, which needs snaploader
    androidTestImplementation(libs.snaploader)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}

// PHY-62: until the engine runtime is a module this app can depend on (TLG-12 slice 2), the instrumented tests compile
// the engine's native loader from its sources: the physics3d/native package and the Hashing helper it uses, nothing more.
val engineNativeLoaderSources = tasks.register<Sync>("engineNativeLoaderSources") {
    from(rootProject.file("src/main/kotlin")) {
        include("com/pafoid/skate/engine/physics3d/native/**", "com/pafoid/skate/engine/utils/Hashing.kt")
    }
    into(layout.buildDirectory.dir("generated/engineNativeLoader"))
}
android.sourceSets.getByName("androidTest").kotlin.srcDir(layout.buildDirectory.dir("generated/engineNativeLoader"))
tasks.matching { it.name.endsWith("AndroidTestKotlin") }.configureEach { dependsOn(engineNativeLoaderSources) }
