import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.archivers.zip.ZipFile
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import java.util.zip.ZipFile as JdkZipFile

buildscript {
    val android = providers.gradleProperty("skate.android").orNull == "true"
    repositories {
        mavenCentral()
        if (android) google()
    }
    dependencies {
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
    applicationName = "skate-editor"
}
distributions.named("main") { distributionBaseName.set("skate") }
tasks.named<CreateStartScripts>("startScripts") {
    outputDir = layout.buildDirectory.dir("launchers/skate-editor").get().asFile
}

repositories {
    mavenCentral()
    maven { url = uri("https://jitpack.io") }
}

evaluationDependsOn(":engine-desktop")
val engineModules = listOf(project(":engine-runtime"), project(":engine-desktop"))

dependencies {
    api(project(":engine-desktop"))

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
    implementation(libs.lwjgl.vulkan)
    implementation(libs.lwjgl.shaderc)
    implementation(libs.lwjgl.shaderc) { artifact { classifier = lwjglNatives } }
    implementation(libs.lwjgl.vma)
    implementation(libs.lwjgl.vma) { artifact { classifier = lwjglNatives } }
    testImplementation(libs.lwjgl.opengles)
    testImplementation(libs.lwjgl.opengles) { artifact { classifier = lwjglNatives } }
    
    implementation(libs.libbulletjme)
    runtimeOnly(libs.libbulletjme) { artifact { classifier = "SpRelease" } }

    implementation(libs.joltjni)
    runtimeOnly(libs.joltjni) { artifact { classifier = "ReleaseSp" } }

    implementation(libs.snaploader)

    implementation(libs.joml)
    implementation(libs.joml.primitives)
    implementation(libs.jts.core)

    implementation(libs.imgui.binding)
    implementation(libs.imgui.lwjgl3)
    implementation(libs.imgui.natives.windows)

    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.kotlinx.coroutines.test)

    implementation(libs.kotlinx.serialization.json)

    val kotlinVersion = libs.versions.kotlin.get()
    implementation("org.jetbrains.kotlin:kotlin-scripting-common:$kotlinVersion")
    implementation("org.jetbrains.kotlin:kotlin-scripting-jvm:$kotlinVersion")
    implementation("org.jetbrains.kotlin:kotlin-scripting-jvm-host:$kotlinVersion")
    implementation("org.jetbrains.kotlin:kotlin-scripting-compiler-embeddable:$kotlinVersion")
    implementation("org.jetbrains.kotlin:kotlin-scripting-dependencies:$kotlinVersion")
    runtimeOnly("org.jetbrains.kotlin:kotlin-serialization-compiler-plugin-embeddable:$kotlinVersion")

    implementation(libs.graal.polyglot)
    implementation(libs.graal.js.community)
    implementation(libs.typescript.webjar)
    implementation(libs.luaj)

    implementation(libs.netty.transport)
    implementation(libs.netty.buffer)

    implementation(libs.steamworks4j)
    implementation(libs.javamp3)
    implementation(libs.imageio.webp)

    implementation(libs.jgit)

    implementation(kotlin("reflect"))

    testImplementation(kotlin("test"))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.mockk)
    testImplementation(testFixtures(project(":engine-runtime")))
    testImplementation(testFixtures(project(":guards")))
}

val coverageRequested = providers.gradleProperty("skate.coverage").isPresent ||
    gradle.startParameter.taskNames.any { it.substringAfterLast(':').startsWith("jacoco") }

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

tasks.withType<Test>().configureEach {
    dependsOn(testImguiNatives)
    val imguiNatives = testImguiNatives.map { it.destinationDir.absolutePath }
    jvmArgumentProviders += CommandLineArgumentProvider { listOf("-Dimgui.library.path=${imguiNatives.get()}") }
}

val testShard: Pair<Int, Int>? = providers.gradleProperty("skate.testShard").orNull?.let { spec ->
    val parts = spec.split('/').map { it.trim().toIntOrNull() }
    val index = parts.getOrNull(0)
    val count = parts.getOrNull(1)
    require(parts.size == 2 && index != null && count != null && count >= 1 && index in 1..count) {
        "skate.testShard must be k/n with 1 <= k <= n, got '$spec'"
    }
    index to count
}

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

val jacocoVersion = libs.versions.jacoco.get()
val testModules = listOf(rootProject) + engineModules + project(":guards")
configure(testModules) {
    apply(plugin = "jacoco")
    extensions.configure<JacocoPluginExtension> { toolVersion = jacocoVersion }
    pluginManager.withPlugin("java") {
        tasks.withType<Test>().configureEach {
            maxHeapSize = "2G"
            workingDir = rootDir
            val ktsCache = rootProject.layout.buildDirectory.dir("kts-cache").map { it.asFile.absolutePath }
            jvmArgumentProviders += CommandLineArgumentProvider { listOf("-Dskate.scripts.compileCache=${ktsCache.get()}") }
            testLogging {
                events("failed")
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
                showStandardStreams = false
            }
            extensions.configure<JacocoTaskExtension> { isEnabled = coverageRequested }
            providers.gradleProperty("skate.gameJarToken").orNull?.let { systemProperty("skate.gameJarToken", it) }
            jvmArgs("-Xshare:off")
        }
        val unitTests = tasks.named<Test>("test") {
            useJUnitPlatform { excludeTags("gpu", "gamejar") }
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
            systemProperty("skate.vk.validation", System.getenv("SKATE_VK_VALIDATION") ?: "true")
            shouldRunAfter(unitTests)
        }
        tasks.named("check") { dependsOn(gpuTests) }
    }
}

jacoco {
    toolVersion = jacocoVersion
}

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
    executionData.setFrom(coverageModules.map { module ->
        module.layout.buildDirectory.dir("jacoco").map { it.asFileTree.matching { include("*.exec") } }
    })
    mustRunAfter(tasks.withType<Test>())
    reports {
        xml.required.set(true)
        html.required.set(true)
    }
}

kotlin {
    jvmToolchain(17)
}

val engineFriendPaths = engineModules.flatMap { module ->
    listOf(
        module.layout.buildDirectory.dir("classes/kotlin/main"),
        module.layout.buildDirectory.file("libs/${module.name}.jar"),
    )
}
tasks.named<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>("compileKotlin") { friendPaths.from(engineFriendPaths) }
val runtimeFixtureFriendPaths = project(":engine-runtime").layout.buildDirectory.let {
    listOf(it.dir("classes/kotlin/testFixtures"), it.file("libs/engine-runtime-test-fixtures.jar"))
}
tasks.named<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>("compileTestKotlin") {
    friendPaths.from(engineFriendPaths, runtimeFixtureFriendPaths)
}

allprojects {
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask<*>>().configureEach {
        compilerOptions.allWarningsAsErrors.set(true)
    }
}

val testEnvironment = listOf("SKATE_RHI", "SKATE_VK_VALIDATION", "CI", "SKATE_BENCHMARK", "SKATE_REGEN_OBSTACLES", "ANDROID_HOME")

allprojects {
    tasks.withType<Test>().configureEach {
        outputs.cacheIf("test results are not shared between worktrees") { false }
        for (name in testEnvironment) inputs.property("env.$name", providers.environmentVariable(name).orElse(""))
    }
}

project(":tools").subprojects {
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
        inputs.property("skate.kotlinIncremental", false)
        doFirst("Compile without incremental state") {
            (this as org.jetbrains.kotlin.gradle.tasks.KotlinCompile).incremental = false
        }
    }
}

val detektFormatting = libs.detekt.formatting
fun Project.applyDetekt(vararg sources: String) {
    apply(plugin = "io.gitlab.arturbosch.detekt")
    extensions.configure<io.gitlab.arturbosch.detekt.extensions.DetektExtension> {
        buildUponDefaultConfig = true
        parallel = true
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

fun isEditorOnlyLib(jarName: String): Boolean = jarName.startsWith("org.eclipse.jgit") || jarName.startsWith("jts-core") ||
    jarName.startsWith("kotlin-serialization-compiler-plugin")

fun isEngineModuleJar(jarName: String): Boolean = engineModules.any { jarName == "${it.name}.jar" }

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

fun isWindowsNative(jarName: String): Boolean =
    "natives-windows" in jarName || jarName.endsWith("-SpRelease.jar") || jarName.endsWith("-ReleaseSp.jar")

val gameRuntimeClasspath = project(":engine-desktop").configurations.named("runtimeClasspath")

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
            exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA")
            if (natives != null) exclude("native/windows/**", "windows/**", "**/*.dll")
        }
        duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    }
}

val gameLibsJar = gameLibsJar("gameLibsJar", "windows", null)
val gameLibsJarLinux = gameLibsJar("gameLibsJarLinux", "linux", gameNativesLinux)
val gameLibsJarMacos = gameLibsJar("gameLibsJarMacos", "macos", gameNativesMacos)

abstract class GameJarTask : DefaultTask() {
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

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val platformLibsJars: ConfigurableFileCollection

    @get:OutputFiles
    abstract val platformArchives: ConfigurableFileCollection

    @get:Internal
    abstract val workDir: DirectoryProperty

    @TaskAction
    fun pack() {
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

tasks.named("run") { dependsOn(gameJar) }
tasks.named("assemble") { dependsOn(gameJar) }

val androidTemplate = layout.buildDirectory.file("libs/skate-player.apk")
distributions.named("main") { contents { from(androidTemplate) { into("lib") } } }
distributions.named("main") { contents { from(layout.buildDirectory.dir("libs/ffmpeg")) { into("lib/ffmpeg") } } }
if (findProject(":android") != null) {
    tasks.named("assemble") { dependsOn(":android:playerTemplate") }
    tasks.matching { it.name in setOf("installDist", "distZip", "distTar") }.configureEach { dependsOn(":android:playerTemplate") }
}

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
        val source = configurations.runtimeClasspath.get().attributes
        source.keySet().forEach { key ->
            @Suppress("UNCHECKED_CAST")
            attributes.attribute(key as Attribute<Any>, checkNotNull(source.getAttribute(key)) { "The runtime classpath has no value for ${key.name}" })
        }
    }
    dependencies.add(runtime.name, project(path))
    val scripts = tasks.register<CreateStartScripts>("${id}StartScripts") {
        group = "distribution"
        description = "Writes the start scripts of $launcher ($path) for the editor's distribution."
        applicationName = launcher
        mainClass.set(main)
        classpath = runtime.incoming.artifactView { componentFilter { it is ProjectComponentIdentifier && it.projectPath == path } }.files
        outputDir = layout.buildDirectory.dir("launchers/$launcher").get().asFile
    }
    distributions.named("main") {
        contents {
            from(scripts) { into("bin") }
            from(runtime) { into("lib") }
        }
    }
}
val wslDelegate = layout.projectDirectory.file("src/launcher/wsl-delegate.sh")
val wslRunStart = layout.projectDirectory.file("src/launcher/wsl-run-start.bat")
val wslRunEnd = layout.projectDirectory.file("src/launcher/wsl-run-end.bat")

fun withWslRun(bat: String, start: String, end: String): String {
    val lines = bat.lines().toMutableList()
    val options = lines.indexOfFirst { it.startsWith("set DEFAULT_JVM_OPTS=") }
    val java = lines.indexOfFirst { it.startsWith("\"%JAVA_EXE%\" %DEFAULT_JVM_OPTS%") }
    check(options in 0 until java) { "The Windows start script has no DEFAULT_JVM_OPTS line before its java line" }
    lines.addAll(java + 1, end.trim().lines())
    lines.addAll(options + 1, start.trim().lines())
    return lines.joinToString("\r\n")
}
tasks.withType<CreateStartScripts>().configureEach {
    inputs.files(wslDelegate, wslRunStart, wslRunEnd)
    val preamble = wslDelegate.asFile
    doLast {
        val script = File(outputDir, checkNotNull(applicationName) { "The start scripts of $name have no application name" })
        val text = script.readText()
        val firstLine = text.indexOf('\n') + 1
        script.writeText(text.substring(0, firstLine) + preamble.readText().replace("\r\n", "\n") + text.substring(firstLine))
        val bat = File(outputDir, "$applicationName.bat")
        bat.writeText(withWslRun(bat.readText(), wslRunStart.asFile.readText(), wslRunEnd.asFile.readText()))
    }
}
distributions.named("main") {
    contents {
        duplicatesStrategy = DuplicatesStrategy.EXCLUDE
        from(layout.projectDirectory.dir("assets")) { into("assets") }
        filesMatching("bin/*.sh") { permissions { unix("rwxr-xr-x") } }
    }
}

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
        workingDir = pack.parentFile
    }
}

tasks.register<JavaExec>("completeScript") {
    group = "skate"
    description = "Prints script completions: --args=<file>@<line>:<col>"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.pafoid.skate.engine.scripting.completion.CompleteScriptCliKt")
}
