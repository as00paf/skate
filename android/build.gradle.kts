// Included only with -Pskate.android=true (settings.gradle); build through tools/herdr/build.sh android. AGP and the
// Kotlin plugin come from the root build script's class path, so neither carries a version here.
import com.android.build.api.artifact.SingleArtifact
import org.gradle.process.ExecOperations
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import javax.inject.Inject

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
    buildToolsVersion = libs.versions.android.build.tools.get()

    defaultConfig {
        applicationId = "com.pafoid.skate.player"
        minSdk = 36 // Android 16: the oldest supported (human decision 2026-12-08); no SDK_INT checks
        targetSdk = 37
        versionCode = 1
        versionName = "0.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Phones (arm64) and the x86_64 emulator; 32-bit ABIs would only grow the APK
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        // OpenAL Soft is C++ and only libopenal.so uses it: the static STL keeps libc++_shared.so out of the APK
        externalNativeBuild { cmake { arguments += "-DANDROID_STL=c++_static" } }
    }

    // OpenAL Soft with its Oboe (AAudio) backend and the JNI binding AndroidAudioDevice calls (src/main/cpp)
    ndkVersion = libs.versions.android.ndk.get()
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = libs.versions.android.cmake.get()
            // Not android/.cxx: the downloaded sources hold Kotlin samples, which the repository's source guards
            // would scan. Under build/ they go with a clean (AGP warns), and are downloaded again.
            buildStagingDirectory = layout.buildDirectory.dir("cxx").get().asFile
        }
    }

    // Jar metadata the engine's dependencies (Netty, LWJGL) each carry; none of it is read at run time
    packaging.resources.excludes += listOf("META-INF/INDEX.LIST", "META-INF/io.netty.versions.properties", "META-INF/DEPENDENCIES")
    // Jolt's class jar and its AAR both carry its Metal and Vulkan shaders
    packaging.resources.pickFirsts += listOf("mtl/**", "vk/**")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

// The Android export's template: the unsigned release APK, copied beside the editor's game jars as
// build/libs/skate-player.apk (GameJarLocator.ANDROID_TEMPLATE_NAME), where the editor and the CLI find it.
// ApkAssembler drops its old signature, patches it per game, then aligns and signs it.
abstract class PlayerTemplate : DefaultTask() {
    /** The release variant's APK folder (the variant's APK artifact). */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val apks: DirectoryProperty

    @get:OutputFile
    abstract val template: RegularFileProperty

    @TaskAction
    fun copy() {
        val apk = apks.get().asFile.listFiles { f -> f.extension == "apk" }.orEmpty().singleOrNull()
            ?: throw GradleException("expected one release APK in ${apks.get().asFile}")
        apk.copyTo(template.get().asFile, overwrite = true)
        logger.lifecycle("Android export template: ${template.get().asFile} (${apk.length() / 1024} KiB)")
    }
}

val playerTemplate = tasks.register<PlayerTemplate>("playerTemplate") {
    group = "skate"
    description = "Builds the unsigned release player APK into build/libs/skate-player.apk, the Android export's template."
    template.set(rootProject.layout.buildDirectory.file("libs/skate-player.apk"))
}
// The Play Store export's template: the release App Bundle, unsigned, as build/libs/skate-player.aab
// (AabAssembler patches it per game and signs it with the upload key). Built with the APK template.
abstract class PlayerBundleTemplate : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val bundle: RegularFileProperty

    @get:OutputFile
    abstract val template: RegularFileProperty

    @TaskAction
    fun copy() {
        bundle.get().asFile.copyTo(template.get().asFile, overwrite = true)
        logger.lifecycle("Android bundle template: ${template.get().asFile} (${bundle.get().asFile.length() / 1024} KiB)")
    }
}

val playerBundleTemplate = tasks.register<PlayerBundleTemplate>("playerBundleTemplate") {
    group = "skate"
    description = "Builds the unsigned release App Bundle into build/libs/skate-player.aab, the Play Store export's template."
    template.set(rootProject.layout.buildDirectory.file("libs/skate-player.aab"))
}
playerTemplate.configure { dependsOn(playerBundleTemplate) }

androidComponents.onVariants(androidComponents.selector().withBuildType("release")) { variant ->
    playerTemplate.configure { apks.set(variant.artifacts.get(com.android.build.api.artifact.SingleArtifact.APK)) }
    playerBundleTemplate.configure { bundle.set(variant.artifacts.get(SingleArtifact.BUNDLE)) }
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
    testImplementation(libs.mockk)
    // DeviceToolchainTest loads the natives through the engine's NativeLibraryLoader, which needs snaploader
    androidTestImplementation(libs.snaploader)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}

// The engine runtime. Its physics jars are Bullet's and Jolt's classes (their Windows natives are separate jars); the
// AARs above add the Android natives. Excluded: the Kotlin compiler, which only compiles .kts in the editor and has no
// use on a phone: exported games run their scripts precompiled. The interim LWJGL class
// jars come along; nothing on the Android path calls them.
dependencies {
    implementation(project(":engine-runtime")) {
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-scripting-compiler-embeddable")
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-compiler-embeddable")
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-scripting-dependencies")
    }
}

// GameLoop and GameView live in :engine-desktop but use no desktop API: the app compiles them from their sources
val engineSources = tasks.register<Sync>("engineSources") {
    from(rootProject.file("engine-desktop/src/main/kotlin")) {
        include("com/pafoid/skate/engine/launcher/GameLoop.kt", "com/pafoid/skate/engine/launcher/GameView.kt")
    }
    into(layout.buildDirectory.dir("generated/engineSources"))
}
android.sourceSets.getByName("main").kotlin.srcDir(layout.buildDirectory.dir("generated/engineSources"))
tasks.matching { it.name.startsWith("compile") && it.name.endsWith("Kotlin") }.configureEach { dependsOn(engineSources) }

// The pack is read in place from the APK (PlayerFiles), which needs it stored, not deflated
android.androidResources.noCompress += "bin"

// The engine's shaders, which the GL ES backend test compiles on the device
val engineShaderAssets = tasks.register<Sync>("engineShaderAssets") {
    from(rootProject.file("assets/Shaders")) { include("*.glsl") }
    into(layout.buildDirectory.dir("generated/engineShaders/shaders"))
}
android.sourceSets.getByName("androidTest").assets.srcDir(layout.buildDirectory.dir("generated/engineShaders"))
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("AndroidTestAssets") }.configureEach { dependsOn(engineShaderAssets) }

// The FeatureShowcase pack the player's instrumented tests play (ShowcasePlayerTest, ShowcaseScriptsTest,
// ShowcaseModuleTest): the CLI
// generates the sample and packs it as an export does, on the build host's JVM, then the pack is a test asset
// (`showcase.bin`, stored) and its scripts' and game module's dex files are test assets beside it.
val skateCli: Configuration = configurations.create("skateCli") {
    isCanBeConsumed = false
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
        attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
        attribute(TargetJvmEnvironment.TARGET_JVM_ENVIRONMENT_ATTRIBUTE, objects.named(TargetJvmEnvironment.STANDARD_JVM))
    }
}
dependencies { skateCli(project(":tools:cli")) }

abstract class ShowcasePack @Inject constructor(
    private val exec: ExecOperations,
    private val files: FileSystemOperations,
) : DefaultTask() {
    @get:Classpath
    abstract val cli: ConfigurableFileCollection

    /** The engine's bundled assets, which the sample copies. */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val engineAssets: DirectoryProperty

    /** The CLI resolves bundled assets from the repository root. */
    @get:Internal
    abstract val repository: DirectoryProperty

    @get:Internal
    abstract val work: DirectoryProperty

    /** The root test JVMs' compiled .kts jars: packing cooks the showcase's scripts. Never changes a result. */
    @get:Internal
    abstract val scriptCache: DirectoryProperty

    @get:Nested
    abstract val launcher: Property<JavaLauncher>

    /** The game module the pack gets while the sample has no `Code/` of its own (ShowcaseModuleTest). */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val probeModule: RegularFileProperty

    /** d8 (build-tools) and android.jar, which dex the pack's scripts. */
    @get:Internal
    abstract val sdk: DirectoryProperty

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun pack() {
        val work = work.get().asFile.apply { deleteRecursively(); mkdirs() }
        skate("sample", "feature-showcase", "--dir", work.absolutePath)
        val project = work.walk().firstOrNull { it.extension == "skateproject" }
            ?: throw GradleException("skate sample wrote no .skateproject under $work")
        val code = File(project.parentFile, "Code")
        if (!code.exists()) probeModule.get().asFile.copyTo(File(code, "AndroidProbe.kt"))
        skate("pack", project.absolutePath)
        val bin = File(project.parentFile, "Builds/game.bin")
        if (!bin.isFile) throw GradleException("skate pack wrote no $bin")
        files.sync {
            from(bin)
            into(output)
            rename { "showcase.bin" }
        }
        logger.lifecycle("Showcase pack: ${bin.length() / 1024} KiB")
        // The scripts' and the module's dex files, assets beside the pack at their pack paths (skate/scripts/<key>.dex,
        // skate/code/module.dex), as an APK export adds them
        java("com.pafoid.skate.engine.export.android.ScriptDexerKt", bin.absolutePath, output.get().asFile.absolutePath, sdk.get().asFile.absolutePath)
    }

    private fun skate(vararg arguments: String) = java("com.pafoid.skate.cli.SkateCliKt", *arguments)

    private fun java(main: String, vararg arguments: String) {
        exec.javaexec {
            executable = launcher.get().executablePath.asFile.absolutePath
            classpath = cli
            mainClass.set(main)
            workingDir = repository.get().asFile
            maxHeapSize = "3g"
            jvmArgs("-Dskate.scripts.compileCache=${scriptCache.get().asFile.absolutePath}")
            args(*arguments)
        }
    }
}

val showcasePack = tasks.register<ShowcasePack>("showcasePack") {
    cli.from(skateCli)
    engineAssets.set(rootProject.layout.projectDirectory.dir("assets"))
    repository.set(rootProject.layout.projectDirectory)
    work.set(layout.buildDirectory.dir("showcase/project"))
    scriptCache.set(rootProject.layout.buildDirectory.dir("kts-cache"))
    launcher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(17)) })
    probeModule.set(layout.projectDirectory.file("showcase-module/AndroidProbe.kt"))
    sdk.set(androidComponents.sdkComponents.sdkDirectory)
    output.set(layout.buildDirectory.dir("generated/showcasePack"))
}
android.sourceSets.getByName("androidTest").assets.srcDir(layout.buildDirectory.dir("generated/showcasePack"))
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("AndroidTestAssets") }.configureEach { dependsOn(showcasePack) }

// The FeatureShowcase exported as its own APK (ExportedApkTest): ApkAssembler, as an export runs it, on the player's
// debug APK as the template and the showcase pack, signed with a throwaway debug keystore. The test APK carries it, stored.
abstract class ShowcaseApk @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:Classpath
    abstract val cli: ConfigurableFileCollection

    /** The player's APK folder (the variant's APK artifact). */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val template: DirectoryProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val pack: RegularFileProperty

    @get:Nested
    abstract val launcher: Property<JavaLauncher>

    /** d8, zipalign and apksigner (build-tools). */
    @get:Internal
    abstract val sdk: DirectoryProperty

    /** Holds a throwaway debug keystore, so a clean machine without `~/.android/debug.keystore` builds it. */
    @get:Internal
    abstract val work: DirectoryProperty

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun assemble() {
        val apk = template.get().asFile.listFiles { f -> f.extension == "apk" }.orEmpty().singleOrNull()
            ?: throw GradleException("expected one APK in ${template.get().asFile}")
        val out = output.get().asFile.apply { deleteRecursively(); mkdirs() }
        val work = work.get().asFile.apply { deleteRecursively(); mkdirs() }
        val javaExe = launcher.get().executablePath.asFile
        val keytool = File(javaExe.parentFile, if (javaExe.name.endsWith(".exe")) "keytool.exe" else "keytool")
        // A debug keystore as the Android Gradle plugin makes it (alias androiddebugkey, password android), under
        // android/build: ApkSigning.debug() finds it through ANDROID_USER_HOME. The user's home is never written.
        exec.exec {
            commandLine(keytool.absolutePath, "-genkeypair", "-keystore", File(work, "debug.keystore").absolutePath,
                "-storetype", "PKCS12", "-alias", "androiddebugkey", "-keyalg", "RSA", "-keysize", "2048",
                "-validity", "2", "-dname", "CN=Android Debug,O=Android,C=US", "-storepass", "android", "-keypass", "android")
        }
        exec.javaexec {
            executable = javaExe.absolutePath
            classpath = cli
            mainClass.set("com.pafoid.skate.engine.export.android.ApkAssemblerKt")
            maxHeapSize = "1g"
            environment("ANDROID_USER_HOME", work.absolutePath)
            args(
                apk.absolutePath, pack.get().asFile.absolutePath, File(out, "showcase-export.apk").absolutePath,
                "com.skate.featureshowcase.test", "Feature Showcase", "10203", "1.2.3", sdk.get().asFile.absolutePath,
            )
        }
    }
}

val showcaseApk = tasks.register<ShowcaseApk>("showcaseApk") {
    cli.from(skateCli)
    pack.set(showcasePack.flatMap { it.output.file("showcase.bin") })
    launcher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(17)) })
    sdk.set(androidComponents.sdkComponents.sdkDirectory)
    work.set(layout.buildDirectory.dir("tmp/showcaseApk"))
    output.set(layout.buildDirectory.dir("generated/showcaseApk"))
}
androidComponents.onVariants(androidComponents.selector().withBuildType("debug")) { variant ->
    showcaseApk.configure { template.set(variant.artifacts.get(SingleArtifact.APK)) }
}
android.sourceSets.getByName("androidTest").assets.srcDir(layout.buildDirectory.dir("generated/showcaseApk"))
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("AndroidTestAssets") }.configureEach { dependsOn(showcaseApk) }
// The test streams the exported APK to `pm install`, which needs its size: stored, so openFd works
android.androidResources.noCompress += "apk"

// The FeatureShowcase exported as an App Bundle for Google Play (ExportedBundleTest): AabAssembler, as a Play
// export runs it, on the player's release bundle as the template and the showcase pack, signed with a throwaway
// upload key made here (never a real one, never in git). bundletool then validates the bundle, checks its package id
// and makes the universal APK Google Play would serve, signed with the same test key. The test APK carries it, stored.
val bundletoolClasspath: Configuration = configurations.create("bundletool") {
    isCanBeConsumed = false
    // As skateCli: a plain JVM runtime class path (Guava's jre variant, not its Android one)
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
        attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
        attribute(TargetJvmEnvironment.TARGET_JVM_ENVIRONMENT_ATTRIBUTE, objects.named(TargetJvmEnvironment.STANDARD_JVM))
    }
}
dependencies { bundletoolClasspath(libs.bundletool) }

abstract class ShowcaseBundle @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:Classpath
    abstract val cli: ConfigurableFileCollection

    @get:Classpath
    abstract val bundletool: ConfigurableFileCollection

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val template: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val pack: RegularFileProperty

    @get:Nested
    abstract val launcher: Property<JavaLauncher>

    /** d8 for the scripts, aapt2 for bundletool. */
    @get:Internal
    abstract val sdk: DirectoryProperty

    @get:Input
    abstract val buildTools: Property<String>

    @get:Internal
    abstract val work: DirectoryProperty

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun assemble() {
        val work = work.get().asFile.apply { deleteRecursively(); mkdirs() }
        val out = output.get().asFile.apply { deleteRecursively(); mkdirs() }
        val javaExe = launcher.get().executablePath.asFile
        val windows = javaExe.name.endsWith(".exe")
        val keytool = File(javaExe.parentFile, if (windows) "keytool.exe" else "keytool")
        val aapt2 = sdk.get().asFile.resolve("build-tools/${buildTools.get()}/" + if (windows) "aapt2.exe" else "aapt2")
        val keystore = File(work, "test-upload.p12")
        val passwords = mapOf("SKATE_APK_STORE_PASSWORD" to TEST_PASSWORD, "SKATE_APK_KEY_PASSWORD" to TEST_PASSWORD)
        exec.exec {
            commandLine(keytool.absolutePath, "-genkeypair", "-keystore", keystore.absolutePath, "-storetype", "PKCS12",
                "-alias", ALIAS, "-keyalg", "RSA", "-keysize", "2048", "-validity", "2", "-dname", "CN=Skate test upload key",
                "-storepass:env", "SKATE_APK_STORE_PASSWORD", "-keypass:env", "SKATE_APK_KEY_PASSWORD")
            environment(passwords)
        }
        val aab = File(work, "showcase.aab")
        exec.javaexec {
            executable = javaExe.absolutePath
            classpath = cli
            mainClass.set("com.pafoid.skate.engine.export.android.AabAssemblerKt")
            maxHeapSize = "1g"
            environment(passwords)
            args(template.get().asFile.absolutePath, pack.get().asFile.absolutePath, aab.absolutePath, PACKAGE, "Feature Showcase",
                "10204", "1.2.4", keystore.absolutePath, ALIAS, sdk.get().asFile.absolutePath)
        }
        runBundletool("validate", "--bundle=${aab.absolutePath}")
        val manifest = ByteArrayOutputStream()
        runBundletool("dump", "manifest", "--bundle=${aab.absolutePath}", "--xpath=/manifest/@package", stdout = manifest)
        val pkg = manifest.toString(Charsets.UTF_8).trim()
        if (pkg != PACKAGE) throw GradleException("bundletool reads package '$pkg' from the bundle, expected $PACKAGE")
        val passFile = File(work, "pass.txt").apply { writeText(TEST_PASSWORD) }
        val apks = File(work, "showcase.apks")
        runBundletool("build-apks", "--bundle=${aab.absolutePath}", "--output=${apks.absolutePath}", "--mode=universal",
            "--aapt2=${aapt2.absolutePath}", "--ks=${keystore.absolutePath}", "--ks-key-alias=$ALIAS",
            "--ks-pass=file:${passFile.absolutePath}", "--key-pass=file:${passFile.absolutePath}")
        val apk = File(out, "showcase-bundle.apk")
        ZipFile(apks).use { zip ->
            val universal = zip.getEntry("universal.apk") ?: throw GradleException("bundletool wrote no universal.apk in $apks")
            zip.getInputStream(universal).use { input -> apk.outputStream().use { input.copyTo(it) } }
        }
        ZipFile(apk).use { zip ->
            val bin = zip.getEntry("assets/game.bin") ?: throw GradleException("the universal APK has no assets/game.bin")
            if (bin.method != ZipEntry.STORED) throw GradleException("bundletool compressed assets/game.bin: the player cannot read it in place")
        }
        logger.lifecycle("Showcase bundle: ${aab.length() / 1024} KiB, universal APK ${apk.length() / 1024} KiB")
    }

    private fun runBundletool(vararg arguments: String, stdout: OutputStream? = null) {
        exec.javaexec {
            executable = launcher.get().executablePath.asFile.absolutePath
            classpath = bundletool
            mainClass.set("com.android.tools.build.bundletool.BundleToolMain")
            maxHeapSize = "2g"
            args(*arguments)
            stdout?.let { standardOutput = it }
        }
    }

    companion object {
        const val PACKAGE = "com.skate.featureshowcase.bundle"
        const val ALIAS = "upload"
        /** The throwaway test key's password; the keystore lives under android/build only. */
        const val TEST_PASSWORD = "skate-test-only"
    }
}

val showcaseBundle = tasks.register<ShowcaseBundle>("showcaseBundle") {
    cli.from(skateCli)
    bundletool.from(bundletoolClasspath)
    pack.set(showcasePack.flatMap { it.output.file("showcase.bin") })
    launcher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(17)) })
    sdk.set(androidComponents.sdkComponents.sdkDirectory)
    buildTools.set(android.buildToolsVersion)
    work.set(layout.buildDirectory.dir("showcaseBundle/work"))
    output.set(layout.buildDirectory.dir("generated/showcaseBundle"))
}
androidComponents.onVariants(androidComponents.selector().withBuildType("release")) { variant ->
    showcaseBundle.configure { template.set(variant.artifacts.get(SingleArtifact.BUNDLE)) }
}
android.sourceSets.getByName("androidTest").assets.srcDir(layout.buildDirectory.dir("generated/showcaseBundle"))
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("AndroidTestAssets") }.configureEach { dependsOn(showcaseBundle) }

// Test code both test kinds use: the device fps runs' preconditions (FpsPreconditions), unit-tested on the JVM
android.sourceSets.getByName("test").kotlin.srcDir("src/sharedTest/kotlin")
android.sourceSets.getByName("androidTest").kotlin.srcDir("src/sharedTest/kotlin")
