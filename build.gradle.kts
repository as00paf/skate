import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.archivers.zip.ZipFile
import java.util.zip.ZipFile as JdkZipFile

buildscript {
    // AGP joins the root class path only when :android is included (settings.gradle), so desktop builds resolve
    // exactly what they did before, and the Kotlin plugin and AGP share the root class loader, as Kotlin Android needs.
    val android = providers.gradleProperty("skate.android").orNull == "true"
    repositories {
        mavenCentral()
        if (android) google()
    }
    dependencies {
        // gameJar copies the cached dependency entries without recompressing them (addRawArchiveEntry)
        classpath(libs.commons.compress)
        if (android) classpath(libs.android.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    application
    jacoco
    alias(libs.plugins.detekt)
}

application {
    mainClass.set("com.pafoid.skate.MainKt")
    // bin/skate is the CLI's (below); the folder keeps the name skate
    applicationName = "skate-editor"
}
distributions.named("main") { distributionBaseName.set("skate") }
// Not build/scripts: a worktree built before the rename keeps a stale editor bin/skate there, and the distribution
// (duplicates excluded) would ship it instead of the CLI's
tasks.named<CreateStartScripts>("startScripts") {
    outputDir = layout.buildDirectory.dir("launchers/skate-editor").get().asFile
}

repositories {
    mavenCentral()
    maven { url = uri("https://jitpack.io") }
}

// The engine lives in :engine-runtime and :engine-desktop; this project is the editor. Their outputs feed
// gameJar and the coverage report, so they are configured first.
evaluationDependsOn(":engine-desktop")
val engineModules = listOf(project(":engine-runtime"), project(":engine-desktop"))

dependencies {
    // tools:cli and tools:mcp see the engine through this (they depend on project(":"))
    api(project(":engine-desktop"))

    //LWJGL
    implementation(platform(libs.lwjgl.bom))

    implementation(libs.lwjgl)
    implementation(libs.lwjgl.assimp)
    implementation(libs.lwjgl.glfw)
    implementation(libs.lwjgl.openal)
    implementation(libs.lwjgl.opengl)
    implementation(libs.lwjgl.stb)
    implementation(libs.lwjgl.tinyfd)
    
    val lwjglNatives = "natives-windows"
    implementation(libs.lwjgl) { artifact { classifier = lwjglNatives } }
    implementation(libs.lwjgl.assimp) { artifact { classifier = lwjglNatives } }
    implementation(libs.lwjgl.glfw) { artifact { classifier = lwjglNatives } }
    implementation(libs.lwjgl.openal) { artifact { classifier = lwjglNatives } }
    implementation(libs.lwjgl.opengl) { artifact { classifier = lwjglNatives } }
    implementation(libs.lwjgl.stb) { artifact { classifier = lwjglNatives } }
    implementation(libs.lwjgl.tinyfd) { artifact { classifier = lwjglNatives } }
    // Vulkan needs no native jar on Windows (it loads the system vulkan-1.dll)
    implementation(libs.lwjgl.vulkan)
    implementation(libs.lwjgl.shaderc)
    implementation(libs.lwjgl.shaderc) { artifact { classifier = lwjglNatives } }
    implementation(libs.lwjgl.vma)
    implementation(libs.lwjgl.vma) { artifact { classifier = lwjglNatives } }
    // The GL ES backend's desktop tests (LwjglGlesApi on a GLFW ES 3.2 context); Android uses GLES32
    testImplementation(libs.lwjgl.opengles)
    testImplementation(libs.lwjgl.opengles) { artifact { classifier = lwjglNatives } }
    
    // Bullet Physics
    implementation(libs.libbulletjme)
    // Release native: the debug build was several times slower
    runtimeOnly(libs.libbulletjme) { artifact { classifier = "SpRelease" } }

    // Jolt Physics: classes plus the single-precision release native
    implementation(libs.joltjni)
    runtimeOnly(libs.joltjni) { artifact { classifier = "ReleaseSp" } }

    //Jsnap loader for loading native libraries
    implementation(libs.snaploader)

    implementation(libs.joml)
    implementation(libs.joml.primitives)
    // JTS: polygon repair, triangulation, buffers and clipping for the OSM city
    // generator. Editor-only: excluded from the game jar (isEditorOnlyLib), guarded by OsmEditorOnlyGuardTest.
    implementation(libs.jts.core)

    // IM GUI
    implementation(libs.imgui.binding)
    implementation(libs.imgui.lwjgl3)
    implementation(libs.imgui.natives.windows)

    // Coroutines
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.kotlinx.coroutines.test)

    // Serialization
    implementation(libs.kotlinx.serialization.json)

    // Kotlin Script (.kts) host
    val kotlinVersion = libs.versions.kotlin.get()
    implementation("org.jetbrains.kotlin:kotlin-scripting-common:$kotlinVersion")
    implementation("org.jetbrains.kotlin:kotlin-scripting-jvm:$kotlinVersion")
    implementation("org.jetbrains.kotlin:kotlin-scripting-jvm-host:$kotlinVersion")
    implementation("org.jetbrains.kotlin:kotlin-scripting-compiler-embeddable:$kotlinVersion")
    implementation("org.jetbrains.kotlin:kotlin-scripting-dependencies:$kotlinVersion")
    // Project Code/ modules: @Serializable components, compiled in the editor and the CLI (never in a game jar)
    runtimeOnly("org.jetbrains.kotlin:kotlin-serialization-compiler-plugin-embeddable:$kotlinVersion")

    // TypeScript host: GraalJS runs the scripts, the TypeScript compiler (webjar) transpiles them
    implementation(libs.graal.polyglot)
    implementation(libs.graal.js.community)
    implementation(libs.typescript.webjar)
    implementation(libs.luaj)

    // Networking (UDP transport)
    implementation(libs.netty.transport)
    implementation(libs.netty.buffer)

    // Steam (optional at runtime: PlatformServices falls back to a no-op when absent)
    implementation(libs.steamworks4j)
    // MP3 decoding (MIT, pure Java, MPEG-1 Layer III), see engine/audio/Mp3Decoder.kt
    implementation(libs.javamp3)
    implementation(libs.imageio.webp) // pure-Java WebP decoder (stb has none)

    // Git for the editor's Version Control window; only editor/vcs imports it, the game jar leaves it out
    implementation(libs.jgit)

    // Reflection
    implementation(kotlin("reflect"))

    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.mockk)
    // GpuTest, GlobalStateGuard and the shared fakes
    testImplementation(testFixtures(project(":engine-runtime")))
    // SourceModules, MainSources, SourceIndex, ...: the class-loading guards and the tests that scan sources
    testImplementation(testFixtures(project(":guards")))
}

// Coverage is opt-in. The jacoco agent (it instruments every class a test loads) runs only when the build asks
// for a jacoco task (CI: `test testGpu jacocoTestReport`) or with -Pskate.coverage.
val coverageRequested = providers.gradleProperty("skate.coverage").isPresent ||
    gradle.startParameter.taskNames.any { it.substringAfterLast(':').startsWith("jacoco") }

// imgui-java extracts its DLL to one shared temp folder on first use, so parallel test forks raced on the file
// ("being used by another process"). Tests load it from this folder instead, unpacked once per build.
val testImguiNatives = tasks.register<Sync>("testImguiNatives") {
    from(configurations.testRuntimeClasspath.map { cp ->
        cp.filter { it.name.startsWith("imgui-java-natives-") }.map { zipTree(it) }
    }) {
        include("io/imgui/java/native-bin/*")
        eachFile { path = name }
        includeEmptyDirs = false
    }
    into(layout.buildDirectory.dir("natives/imgui"))
}

// imgui-java's DLL: the root's tests only (the engine modules do not use ImGui)
tasks.withType<Test>().configureEach {
    dependsOn(testImguiNatives)
    val imguiNatives = testImguiNatives.map { it.destinationDir.absolutePath }
    jvmArgumentProviders += CommandLineArgumentProvider { listOf("-Dimgui.library.path=${imguiNatives.get()}") }
}

/**
 * `-Pskate.testShard=k/n` (k from 1) runs only shard k of n of the unit tests, for parallel CI jobs. Classes listed in
 * the measured durations file are spread longest first onto the least loaded shard; any other class is placed by a
 * hash of its name. Every class lands in exactly one shard, so the n shards together run the whole suite.
 */
val testShard: Pair<Int, Int>? = providers.gradleProperty("skate.testShard").orNull?.let { spec ->
    val parts = spec.split('/').map { it.trim().toIntOrNull() }
    val index = parts.getOrNull(0)
    val count = parts.getOrNull(1)
    require(parts.size == 2 && index != null && count != null && count >= 1 && index in 1..count) {
        "skate.testShard must be k/n with 1 <= k <= n, got '$spec'"
    }
    index to count
}

/** Per-class cost the JUnit XML times leave out (class loading, fork reuse); measured on CI as about 0.35 s. */
val TEST_CLASS_OVERHEAD_SECONDS = 0.35

fun testShardAssignment(count: Int): (String) -> Int {
    val durations = file(".github/workflows/shards/test-durations.tsv").takeIf { it.isFile }?.readLines().orEmpty()
        .mapNotNull { line -> line.split('\t').takeIf { it.size == 2 }?.let { (name, secs) -> secs.toDoubleOrNull()?.let { name to it } } }
        .sortedWith(compareByDescending<Pair<String, Double>> { it.second }.thenBy { it.first })
    val load = DoubleArray(count)
    val known = HashMap<String, Int>()
    for ((name, secs) in durations) {
        val shard = load.indices.minBy { load[it] }
        load[shard] += secs + TEST_CLASS_OVERHEAD_SECONDS
        known[name] = shard + 1
    }
    return { name -> known[name] ?: (Math.floorMod(name.hashCode(), count) + 1) }
}

// One test setup for every module that holds the engine's and the editor's tests, so a test runs the same wherever
// it lives. Unit tests run in parallel forks; a fork is replaced after forkEvery classes so long-lived static state and
// heap growth from earlier tests cannot starve a late test (ProjectCreatorTest ran out of heap in the single fork). Tests tagged gpu (@GpuTest: a real OpenGL/Vulkan context) run alone in one fork in each
// module's testGpu, after its unit tests; on CI they are disabled by @GpuTest (no GPU) but the task still runs.
// :guards (the source-only architecture guards) shares it too, so its tests read the repo the same way and CI shards
// them. tools:cli and tools:mcp keep their own setup (one fork, no gpu tag).
val jacocoVersion = libs.versions.jacoco.get()
val testModules = listOf(rootProject) + engineModules + project(":guards")
configure(testModules) {
    apply(plugin = "jacoco")
    extensions.configure<JacocoPluginExtension> { toolVersion = jacocoVersion }
    pluginManager.withPlugin("java") {
        tasks.withType<Test>().configureEach {
            maxHeapSize = "2G"
            // Tests read assets/, docs/ and src/ by paths relative to the repository root, wherever their module is
            // (set inside withPlugin: the java plugin's own default, the module directory, would win otherwise)
            workingDir = rootDir
            // Compiled .kts jars shared by every test JVM, so only the first fork pays the Kotlin compiler's warm-up.
            // Passed as a JVM argument, not a task input: the folder's path and content never change a test's result.
            val ktsCache = rootProject.layout.buildDirectory.dir("kts-cache").map { it.asFile.absolutePath }
            jvmArgumentProviders += CommandLineArgumentProvider { listOf("-Dskate.scripts.compileCache=${ktsCache.get()}") }
            // Failures only, with their stack traces; passed tests and test output stay in build/reports and test-results
            testLogging {
                events("failed")
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
                showStandardStreams = false
            }
            extensions.configure<JacocoTaskExtension> { isEnabled = coverageRequested }
            // End-to-end check (tools/scripts/verify-game-jar.sh): token of the probe class built into the game jar
            providers.gradleProperty("skate.gameJarToken").orNull?.let { systemProperty("skate.gameJarToken", it) }
            // CDS off, else the JVM warns once mockk's agent appends to the boot classpath
            jvmArgs("-Xshare:off")
        }
        val unitTests = tasks.named<Test>("test") {
            useJUnitPlatform { excludeTags("gpu", "gamejar") }
            // The herd's build queue (tools/herdr/builder.py) passes -Pskate.testForks=2 so four concurrent agent runs
            // fit in RAM.
            maxParallelForks = (findProperty("skate.testForks")?.toString()?.toIntOrNull()
                ?: (Runtime.getRuntime().availableProcessors() / 2)).coerceAtLeast(1)
            forkEvery = 100
            testShard?.let { (index, count) ->
                val shardOf = testShardAssignment(count)
                exclude { element ->
                    val path = element.relativePath.pathString
                    !element.isDirectory && path.endsWith(".class") &&
                        shardOf(path.removeSuffix(".class").substringBefore('$').replace('/', '.')) != index
                }
            }
        }
        val test = the<SourceSetContainer>()["test"]
        val gpuTests = tasks.register<Test>("testGpu") {
            description = "Runs the tests tagged gpu (OpenGL/Vulkan context) serially."
            group = "verification"
            testClassesDirs = test.output.classesDirs
            classpath = test.runtimeClasspath
            useJUnitPlatform { includeTags("gpu") }
            maxParallelForks = 1
            // Vulkan GPU tests run with the Khronos validation layer (a message fails the test); SKATE_VK_VALIDATION=0
            // (the build queue sets it on a host without the layer) turns it off.
            systemProperty("skate.vk.validation", System.getenv("SKATE_VK_VALIDATION") ?: "true")
            shouldRunAfter(unitTests)
        }
        tasks.named("check") { dependsOn(gpuTests) }
    }
}
val testGpu = tasks.named<Test>("testGpu")

jacoco {
    toolVersion = jacocoVersion
}

// Coverage covers every JVM module: each one's test tasks carry the agent when coverage is requested, and the root
// report merges their .exec files over every module's main classes. :android (its own plugin) is left out.
val coverageModules = allprojects.filter { it.path != ":android" }
for (module in coverageModules) module.pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
    module.apply(plugin = "jacoco")
    module.extensions.configure<JacocoPluginExtension> { toolVersion = jacocoVersion }
    module.tasks.withType<Test>().configureEach { extensions.configure<JacocoTaskExtension> { isEnabled = coverageRequested } }
}

tasks.jacocoTestReport {
    for (module in coverageModules.filter { it != project }) module.pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        val main = module.the<SourceSetContainer>()["main"]
        additionalSourceDirs.from(main.allSource.srcDirs)
        additionalClassDirs.from(main.output.classesDirs)
        mustRunAfter(module.tasks.withType<Test>())
    }
    // Every module's test tasks; a task that did not run (or was skipped on CI) leaves no .exec and is left out
    executionData.setFrom(coverageModules.map { module ->
        module.layout.buildDirectory.dir("jacoco").map { it.asFileTree.matching { include("*.exec") } }
    })
    mustRunAfter(tasks.test, testGpu)
    reports {
        xml.required.set(true)
        html.required.set(true)
    }
}

kotlin {
    jvmToolchain(17)
}

// The engine is two Kotlin modules besides this one: the editor, the tests and the desktop files in split packages keep
// seeing the engine's internal declarations. KGP's associateWith works only inside one project, hence friend paths:
// the modules' class directories (compile classpath) and jars (either may be used).
val engineFriendPaths = engineModules.flatMap { module ->
    listOf(
        module.layout.buildDirectory.dir("classes/kotlin/main"),
        module.layout.buildDirectory.file("libs/${module.name}.jar"),
    )
}
tasks.named<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>("compileKotlin") { friendPaths.from(engineFriendPaths) }
// The tests also see the internal declarations of :engine-runtime's test fixtures (BoxWorld, SlidingBody, ...)
val runtimeFixtureFriendPaths = project(":engine-runtime").layout.buildDirectory.let {
    listOf(it.dir("classes/kotlin/testFixtures"), it.file("libs/engine-runtime-test-fixtures.jar"))
}
tasks.named<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>("compileTestKotlin") {
    friendPaths.from(engineFriendPaths, runtimeFixtureFriendPaths)
}

// The build stays warning-free (root and tools/*). Fix new warnings; suppress only with a comment saying why.
allprojects {
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask<*>>().configureEach {
        compilerOptions.allWarningsAsErrors.set(true)
    }
}

// Test results never come from the build cache. A test can read files that are not task inputs (sources, docs,
// assets), so a result built in another worktree may not hold here; up-to-date checks within a worktree stay as before.
allprojects {
    tasks.withType<Test>().configureEach { outputs.cacheIf("test results are not shared between worktrees") { false } }
}

// tools:cli and tools:mcp compile without Kotlin's incremental compilation. Its state (the shrunk classpath snapshot
// and lookups) once lost the tests' references to the engine's scripting classes, so a changed ScriptServices
// constructor recompiled none of its callers (NoSuchMethodError), and the build cache then served that stale output to
// every worktree, even after a clean. The tools are small and see the engine's whole API, so a full compile costs little
// and cannot inherit such state. The Kotlin plugin's own configuration sets `incremental` after ours, so it is turned off
// when the task starts. `incremental` is not a cache input: the property gives the tasks new cache keys, so the entries
// an incremental compile stored are never restored.
project(":tools").subprojects {
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
        inputs.property("skate.kotlinIncremental", false)
        doFirst("Compile without incremental state") {
            (this as org.jetbrains.kotlin.gradle.tasks.KotlinCompile).incremental = false
        }
    }
}

// Lint: detekt with ktlint's rules (detekt-formatting) on every JVM module's main and test sources; `detekt` is part of
// `check`. Findings older than the linters are in each module's detekt-baseline.xml, so only new ones fail;
// `detektBaseline` rewrites the baselines. Rules and the reasons for the ones turned off: config/detekt/detekt.yml.
// :android is linted too when -Pskate.android=true includes it: its main, test and androidTest sources, but
// not the engine files it compiles from :engine-desktop's sources (build/generated), which that module lints.
val detektFormatting = libs.detekt.formatting
fun Project.applyDetekt(vararg sources: String) {
    apply(plugin = "io.gitlab.arturbosch.detekt")
    extensions.configure<io.gitlab.arturbosch.detekt.extensions.DetektExtension> {
        buildUponDefaultConfig = true
        parallel = true // parses and checks a module's files in parallel (lint 2.4x faster)
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
        baseline = file("detekt-baseline.xml")
        if (sources.isNotEmpty()) source.setFrom(sources.map { file(it) })
    }
    dependencies.add("detektPlugins", detektFormatting)
    tasks.withType<io.gitlab.arturbosch.detekt.Detekt>().configureEach { jvmTarget = "17" }
    tasks.withType<io.gitlab.arturbosch.detekt.DetektCreateBaselineTask>().configureEach { jvmTarget = "17" }
}
allprojects {
    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        applyDetekt("src/main/kotlin", "src/test/kotlin", "src/testFixtures/kotlin", "src/main/java", "src/test/java")
    }
    pluginManager.withPlugin("org.jetbrains.kotlin.android") {
        applyDetekt("src/main/kotlin", "src/test/kotlin", "src/androidTest/kotlin")
    }
}

// Standalone game jar (build/libs/skate-game.jar), copied by the editor's export (ProjectExporter).
// Built with the editor (run, assemble/build, and IntelliJ's PAFSK8 run configuration) so exports never ship stale
// game code. It holds the engine modules only: their classes and resources, and :engine-desktop's runtime
// dependencies; the editor's classes and libraries (ImGui, JGit, JTS) stay out. Two steps keep it cheap: the
// dependencies are packed once into gameLibsJar (redone only when the engine's runtime classpath changes), then
// gameJar compresses just the engine classes and copies the dependency entries raw. One fat jar, with the engine
// classes first (they win over duplicate dependency entries; META-INF/services files are merged).

object ServiceFiles {
    const val DIR = "META-INF/services/"

    fun isServiceFile(entry: String): Boolean = entry.startsWith(DIR) && !entry.endsWith("/")

    fun merge(files: List<ByteArray>): ByteArray =
        files.flatMap { it.decodeToString().lines() }.map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }
            .distinct().joinToString("") { "$it\n" }.toByteArray()
}

abstract class MergeServiceFilesTask : DefaultTask() {
    @get:Classpath
    abstract val jars: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun merge() {
        val files = LinkedHashMap<String, MutableList<ByteArray>>()
        for (file in jars.files) JdkZipFile(file).use { jar ->
            jar.entries().asSequence().filter { ServiceFiles.isServiceFile(it.name) }
                .forEach { files.getOrPut(it.name) { mutableListOf() } += jar.getInputStream(it).readBytes() }
        }
        val out = outputDir.get().asFile
        out.deleteRecursively()
        for ((name, texts) in files) File(out, name).apply { parentFile.mkdirs() }.writeBytes(ServiceFiles.merge(texts))
    }
}

/** Editor-only libraries the exported game never needs (JGit; JTS for the OSM city generator), should one reach the engine's classpath. */
fun isEditorOnlyLib(jarName: String): Boolean = jarName.startsWith("org.eclipse.jgit") || jarName.startsWith("jts-core") ||
    jarName.startsWith("kotlin-serialization-compiler-plugin")

/** The engine modules' own jars on the runtime classpath: gameJar takes their classes directly, not from the libs. */
fun isEngineModuleJar(jarName: String): Boolean = engineModules.any { jarName == "${it.name}.jar" }

/**
 * One game jar per platform, each with only its platform's natives. The engine's runtime classpath carries Windows';
 * these configurations carry the Linux and macOS ones (LWJGL, Bullet, Jolt).
 */
val gameNativesLinux: Configuration by configurations.creating
val gameNativesMacos: Configuration by configurations.creating

dependencies {
    val lwjglVersion = libs.versions.lwjgl.get()
    val lwjglModules = listOf("lwjgl", "lwjgl-assimp", "lwjgl-glfw", "lwjgl-openal", "lwjgl-opengl", "lwjgl-stb", "lwjgl-tinyfd", "lwjgl-shaderc", "lwjgl-vma")
    for (module in lwjglModules) {
        add(gameNativesLinux.name, "org.lwjgl:$module:$lwjglVersion:natives-linux")
        add(gameNativesMacos.name, "org.lwjgl:$module:$lwjglVersion:natives-macos")
        add(gameNativesMacos.name, "org.lwjgl:$module:$lwjglVersion:natives-macos-arm64")
    }
    // macOS has no system Vulkan loader: MoltenVK ships in lwjgl-vulkan's natives
    add(gameNativesMacos.name, "org.lwjgl:lwjgl-vulkan:$lwjglVersion:natives-macos")
    add(gameNativesMacos.name, "org.lwjgl:lwjgl-vulkan:$lwjglVersion:natives-macos-arm64")
    val bullet = libs.versions.libbulletjme.get()
    val jolt = libs.versions.joltjni.get()
    add(gameNativesLinux.name, "com.github.stephengold:Libbulletjme-Linux64:$bullet:SpRelease")
    add(gameNativesLinux.name, "com.github.stephengold:jolt-jni-Linux64:$jolt:ReleaseSp")
    add(gameNativesMacos.name, "com.github.stephengold:Libbulletjme-MacOSX64:$bullet:SpRelease")
    add(gameNativesMacos.name, "com.github.stephengold:Libbulletjme-MacOSX_ARM64:$bullet:SpRelease")
    add(gameNativesMacos.name, "com.github.stephengold:jolt-jni-MacOSX64:$jolt:ReleaseSp")
    add(gameNativesMacos.name, "com.github.stephengold:jolt-jni-MacOSX_ARM64:$jolt:ReleaseSp")
}

/** Windows native jars (LWJGL natives, Bullet and Jolt release binaries), left out of the other platforms' jars. */
fun isWindowsNative(jarName: String): Boolean =
    "natives-windows" in jarName || jarName.endsWith("-SpRelease.jar") || jarName.endsWith("-ReleaseSp.jar")

/** What the exported game runs on: :engine-desktop's runtime classpath (it carries :engine-runtime's), not the editor's. */
val gameRuntimeClasspath = project(":engine-desktop").configurations.named("runtimeClasspath")

/** The merged runtime dependencies of [platform]'s game jar ([natives] replace the Windows natives when given). */
fun gameLibsJar(name: String, platform: String, natives: Configuration?): TaskProvider<Jar> {
    val libraries = files({
        gameRuntimeClasspath.get()
            .filter { it.name.endsWith("jar") && !isEditorOnlyLib(it.name) && !isEngineModuleJar(it.name) }
            .filter { natives == null || !isWindowsNative(it.name) } + natives?.files.orEmpty()
    }).builtBy(listOfNotNull(gameRuntimeClasspath, natives))
    val services = tasks.register<MergeServiceFilesTask>("${name}Services") {
        description = "Service files of the standalone $platform game's runtime dependencies, those of one name merged."
        jars.from(libraries)
        outputDir.set(layout.buildDirectory.dir("tmp/gameLibs/services-$platform"))
    }
    return tasks.register<Jar>(name) {
        description = "Runtime dependencies of the standalone $platform game, merged once (input of gameJar)."
        archiveBaseName.set(if (natives == null) "skate-game-libs" else "skate-game-libs-$platform")
        destinationDirectory.set(layout.buildDirectory.dir("tmp/gameLibs"))
        dependsOn(libraries)
        from(services)
        from({ libraries.map { zipTree(it) } }) {
            exclude("${ServiceFiles.DIR}**")
            // Exclude signature files from merged JARs to avoid security exceptions
            exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA")
            // Windows binaries some class jars carry (Bullet's debug native) have no use on another OS
            if (natives != null) exclude("native/windows/**", "windows/**", "**/*.dll")
        }
        duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    }
}

val gameLibsJar = gameLibsJar("gameLibsJar", "windows", null)
val gameLibsJarLinux = gameLibsJar("gameLibsJarLinux", "linux", gameNativesLinux)
val gameLibsJarMacos = gameLibsJar("gameLibsJarMacos", "macos", gameNativesMacos)

abstract class GameJarTask : DefaultTask() {
    /** Compiled main classes and resources (directories). */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val classes: ConfigurableFileCollection

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val libsJar: RegularFileProperty

    @get:Input
    abstract val mainClass: Property<String>

    @get:OutputFile
    abstract val archiveFile: RegularFileProperty

    /** The other platforms' merged dependencies, one jar each, paired in order with [platformArchives]. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val platformLibsJars: ConfigurableFileCollection

    @get:OutputFiles
    abstract val platformArchives: ConfigurableFileCollection

    @get:Internal
    abstract val workDir: DirectoryProperty

    @TaskAction
    fun pack() {
        // The classes are compressed once, then copied raw into every platform's jar
        val classesJar = File(workDir.get().asFile, "skate-game-classes.jar")
        classesJar.parentFile.mkdirs()
        classesJar.delete()
        ZipArchiveOutputStream(classesJar).use { zip ->
            val seen = HashSet<String>()
            fun put(name: String, bytes: ByteArray?) {
                if (!seen.add(name)) return
                zip.putArchiveEntry(ZipArchiveEntry(name))
                bytes?.let { zip.write(it) }
                zip.closeArchiveEntry()
            }
            put("META-INF/", null)
            val roots = classes.files.filter { it.isDirectory }
            put("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\nMain-Class: ${mainClass.get()}\r\n\r\n".toByteArray())
            roots.forEach { root ->
                root.walkTopDown().filter { it != root }.forEach { f ->
                    val rel = f.relativeTo(root).invariantSeparatorsPath
                    when {
                        f.isDirectory -> put("$rel/", null)
                        ServiceFiles.isServiceFile(rel) ->
                            put(rel, ServiceFiles.merge(roots.map { File(it, rel) }.filter { it.isFile }.map { it.readBytes() }))
                        else -> put(rel, f.readBytes())
                    }
                }
            }
        }
        val outputs = listOf(libsJar.get().asFile to archiveFile.get().asFile) + platformLibsJars.files.toList().zip(platformArchives.files.toList())
        for ((libs, out) in outputs) merge(classesJar, libs, out)
        classesJar.delete()
    }

    /** [out]: [classesJar]'s entries first (they win over duplicates), then [libsJar]'s, raw but for merged services. */
    private fun merge(classesJar: File, libsJar: File, out: File) {
        out.parentFile.mkdirs()
        out.delete()
        val seen = HashSet<String>()
        @Suppress("DEPRECATION")
        ZipArchiveOutputStream(out).use { zip ->
            ZipFile(classesJar).use { own ->
                ZipFile(libsJar).use { libs ->
                    for (jar in listOf(own, libs)) for (entry in jar.entriesInPhysicalOrder.asSequence().filter { seen.add(it.name) }) {
                        val other = if (jar === own && ServiceFiles.isServiceFile(entry.name)) libs.getEntry(entry.name) else null
                        if (other == null) {
                            zip.addRawArchiveEntry(entry, jar.getRawInputStream(entry))
                        } else {
                            zip.putArchiveEntry(ZipArchiveEntry(entry.name))
                            zip.write(ServiceFiles.merge(listOf(own.getInputStream(entry), libs.getInputStream(other)).map { it.readBytes() }))
                            zip.closeArchiveEntry()
                        }
                    }
                }
            }
        }
    }
}

val gameJar = tasks.register<GameJarTask>("gameJar") {
    group = "skate"
    description = "Builds build/libs/skate-game.jar (Windows) and skate-game-linux.jar / skate-game-macos.jar, the standalone games the editor exports."
    // The engine's classes and resources, from its two modules; the editor's (this project's) output stays out
    for (module in engineModules) classes.from(module.the<SourceSetContainer>()["main"].output)
    libsJar.set(gameLibsJar.flatMap { it.archiveFile })
    mainClass.set("com.pafoid.skate.engine.launcher.GameMainKt")
    archiveFile.set(layout.buildDirectory.file("libs/skate-game.jar"))
    platformLibsJars.from(gameLibsJarLinux.flatMap { it.archiveFile }, gameLibsJarMacos.flatMap { it.archiveFile })
    platformArchives.from(layout.buildDirectory.file("libs/skate-game-linux.jar"), layout.buildDirectory.file("libs/skate-game-macos.jar"))
    workDir.set(layout.buildDirectory.dir("tmp/gameJar"))
}

val testGameJar = tasks.register<Test>("testGameJar") {
    group = "verification"
    description = "Checks the packed game jars: every service provider is in them, and each runs a .ts script."
    val test = sourceSets["test"]
    testClassesDirs = test.output.classesDirs
    classpath = test.runtimeClasspath
    useJUnitPlatform { includeTags("gamejar") }
    maxParallelForks = 1
    inputs.files(gameJar).withPropertyName("gameJars").withPathSensitivity(PathSensitivity.RELATIVE)
    val sources = files(gameRuntimeClasspath, engineModules.map { it.the<SourceSetContainer>()["main"].output })
    val classpathFile = layout.buildDirectory.file("tmp/testGameJar/classpath.txt").get().asFile
    dependsOn(sources)
    systemProperty("skate.gameJar.classpath", classpathFile.path)
    doFirst {
        classpathFile.parentFile.mkdirs()
        classpathFile.writeText(sources.files.joinToString("\n") { it.path })
    }
}
tasks.named("check") { dependsOn(testGameJar) }

// Build the game jar whenever the editor is built or run from Gradle (IntelliJ: see .idea/runConfigurations/PAFSK8.xml).
tasks.named("run") { dependsOn(gameJar) }
tasks.named("assemble") { dependsOn(gameJar) }

// The Android export's template: :android:playerTemplate writes the unsigned release player APK to
// build/libs/skate-player.apk, beside the game jars (build.sh android template; :android exists only with
// -Pskate.android=true). The distribution puts it in lib/, beside the editor's jar, where GameJarLocator looks.
val androidTemplate = layout.buildDirectory.file("libs/skate-player.apk")
distributions.named("main") { contents { from(androidTemplate) { into("lib") } } }
distributions.named("main") { contents { from(layout.buildDirectory.dir("libs/ffmpeg")) { into("lib/ffmpeg") } } }
if (findProject(":android") != null) {
    tasks.named("assemble") { dependsOn(":android:playerTemplate") }
    tasks.matching { it.name in setOf("installDist", "distZip", "distTar") }.configureEach { dependsOn(":android:playerTemplate") }
}

// The editor's distribution carries the CLI (bin/skate) and the MCP server (bin/skate-mcp) beside the editor
// (bin/skate-editor), their jars in the shared lib/, and the engine's assets/ at its root, where EngineRoot finds them
// from lib/. bin/add-to-path (src/dist) puts bin/ on the user's PATH, so a game's .mcp.json runs skate-mcp by name.
val launchers = mapOf(
    "skate" to (":tools:cli" to "com.pafoid.skate.cli.SkateCliKt"),
    "skate-mcp" to (":tools:mcp" to "com.pafoid.skate.mcp.SkateMcpKt"),
)
for ((launcher, module) in launchers) {
    val (path, main) = module
    val id = launcher.replace("-", "")
    val runtime = configurations.create("${id}LauncherRuntime") {
        isCanBeConsumed = false
        isCanBeResolved = true
        // The editor's runtime classpath attributes, so the launcher resolves the same variants (LWJGL natives, jvm)
        val source = configurations.runtimeClasspath.get().attributes
        source.keySet().forEach { key ->
            @Suppress("UNCHECKED_CAST")
            attributes.attribute(key as Attribute<Any>, source.getAttribute(key)!!)
        }
    }
    dependencies.add(runtime.name, project(path))
    val scripts = tasks.register<CreateStartScripts>("${id}StartScripts") {
        group = "distribution"
        description = "Writes the start scripts of $launcher ($path) for the editor's distribution."
        applicationName = launcher
        mainClass.set(main)
        classpath = runtime
        outputDir = layout.buildDirectory.dir("launchers/$launcher").get().asFile
    }
    distributions.named("main") {
        contents {
            from(scripts) { into("bin") }
            from(runtime) { into("lib") }
        }
    }
}
// Under WSL the Unix launchers run their .bat through cmd.exe: lib/ holds Windows natives only
val wslDelegate = layout.projectDirectory.file("src/launcher/wsl-delegate.sh")
tasks.withType<CreateStartScripts>().configureEach {
    inputs.file(wslDelegate)
    val preamble = wslDelegate.asFile
    doLast {
        val script = File(outputDir, applicationName!!)
        val text = script.readText()
        val firstLine = text.indexOf('\n') + 1
        script.writeText(text.substring(0, firstLine) + preamble.readText().replace("\r\n", "\n") + text.substring(firstLine))
    }
}
distributions.named("main") {
    contents {
        // The launchers' lib/ repeats the editor's jars
        duplicatesStrategy = DuplicatesStrategy.EXCLUDE
        from(layout.projectDirectory.dir("assets")) { into("assets") }
        filesMatching("bin/*.sh") { permissions { unix("rwxr-xr-x") } }
    }
}

// Runs the standalone game (GameMain) on an exported pack, from the game jar an export ships (skate-game.jar), so the
// run is what players get. The pack is explicit: gradlew runGame -PskateBin=<project>/builds/game.bin (or SKATE_BIN=<path>).
tasks.register<JavaExec>("runGame") {
    group = "skate"
    description = "Runs the exported game: -PskateBin=<path to game.bin> (File > Export Project writes it to <project>/builds)."
    mainClass.set("com.pafoid.skate.engine.launcher.GameMainKt")
    dependsOn(gameJar)
    classpath = files(gameJar.flatMap { it.archiveFile })
    val bin = providers.gradleProperty("skateBin").orElse(providers.environmentVariable("SKATE_BIN"))
    val root = layout.projectDirectory
    doFirst {
        val path = bin.orNull ?: throw GradleException(
            "runGame needs an exported pack. Export the project (File > Export Project), then run " +
                "gradlew runGame -PskateBin=<project>/builds/game.bin, or set SKATE_BIN."
        )
        val pack = File(path).let { if (it.isAbsolute) it else root.file(path).asFile }
        if (!pack.isFile) throw GradleException("runGame: no game.bin at ${pack.absolutePath}. Export the project first.")
        systemProperty("skate.bin", pack.absolutePath)
        // game.settings.json is written next to the pack, like in an exported build.
        workingDir = pack.parentFile
    }
}

tasks.register<JavaExec>("completeScript") {
    group = "skate"
    description = "Prints script completions: --args=<file>@<line>:<col>"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.pafoid.skate.engine.scripting.completion.CompleteScriptCliKt")
}
