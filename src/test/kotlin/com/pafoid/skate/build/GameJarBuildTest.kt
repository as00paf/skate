package com.pafoid.skate.build

import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.utils.GameJarLocator
import com.pafoid.skate.engine.utils.ProjectExporter
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.jar.JarFile

/**
 * TLG-10: the standalone game jar is built with the editor, so exports never ship stale game code.
 * The first two tests guard the wiring; the last one is the end-to-end check run by tools/scripts/verify-game-jar.sh.
 */
class GameJarBuildTest {

    private val root = File(System.getProperty("user.dir"))

    @Test
    fun `gradle run and assemble build the game jar`() {
        val build = File(root, "build.gradle.kts").readText().replace("\r\n", "\n")
        assertTrue(Regex("""tasks\.named\("run"\)\s*\{\s*dependsOn\(gameJar\)""").containsMatchIn(build), "run must depend on gameJar")
        assertTrue(Regex("""tasks\.named\("assemble"\)\s*\{\s*dependsOn\(gameJar\)""").containsMatchIn(build), "assemble must depend on gameJar")
        assertTrue(build.contains("""archiveFile.set(layout.buildDirectory.file("libs/${ProjectExporter.GAME_JAR}"))"""),
            "gameJar must write the jar the exporter looks for")
        for (jar in listOf(GameJarLocator.LINUX_NAME, GameJarLocator.MACOS_NAME)) {
            assertTrue(build.contains("""layout.buildDirectory.file("libs/$jar")"""), "gameJar must also write $jar (AST-30)")
        }
        for (natives in listOf("natives-linux", "natives-macos", "natives-macos-arm64", "Libbulletjme-Linux64", "Libbulletjme-MacOSX_ARM64", "jolt-jni-Linux64", "jolt-jni-MacOSX64")) {
            assertTrue(natives in build, "the platform game jars need $natives (AST-30)")
        }
    }

    @Test
    fun `the game jar and runGame take the engine modules only, not the editor`() {
        val build = File(root, "build.gradle.kts").readText().replace("\r\n", "\n")
        val gameJar = build.substringAfter("""tasks.register<GameJarTask>("gameJar")""").substringBefore("\n}\n")
        assertTrue("for (module in engineModules) classes.from(" in gameJar, "gameJar takes the engine modules' output")
        assertTrue("sourceSets" !in gameJar.replace("module.the<SourceSetContainer>()", ""), "gameJar must not take the editor's output:\n$gameJar")
        assertTrue("""mainClass.set("com.pafoid.skate.engine.launcher.GameMainKt")""" in gameJar)
        assertTrue(Regex("""val gameRuntimeClasspath = project\(":engine-desktop"\)\.configurations\.named\("runtimeClasspath"\)""").containsMatchIn(build),
            "the game's libraries are the engine's runtime classpath, not the editor's")
        assertTrue("configurations.runtimeClasspath" !in build.substringAfter("fun gameLibsJar(").substringBefore("\n}\n"),
            "gameLibsJar must not read the editor's runtime classpath")
        assertTrue("imgui-java-natives" !in build.substringAfter("val gameNativesMacos").substringBefore("fun isWindowsNative"),
            "the game jars carry no ImGui natives")
        val runGame = build.substringAfter("""tasks.register<JavaExec>("runGame")""").substringBefore("\n}\n")
        assertTrue("classpath = files(gameJar.flatMap { it.archiveFile })" in runGame, "runGame runs the jar an export ships:\n$runGame")
        assertTrue("""mainClass.set("com.pafoid.skate.engine.launcher.GameMainKt")""" in runGame)
    }

    @Test
    fun `the engine runtime jar carries the shader and skater config classpath copies`() {
        val runtime = File(root, "engine-runtime/build.gradle.kts").readText()
        assertTrue(Regex("""from\(rootProject\.file\("assets/Shaders"\)\)\s*\{\s*into\("shaders"\)""").containsMatchIn(runtime), runtime)
        assertTrue(Regex("""include\("\*\.character\.json"\); into\("configs"\)""").containsMatchIn(runtime), runtime)
        assertTrue(Regex("""include\("\*\.controller\.json"\); into\("configs"\)""").containsMatchIn(runtime), runtime)
        assertTrue("assets/Shaders" !in File(root, "build.gradle.kts").readText().substringAfter("tasks.processResources", ""),
            "the editor build must not copy them a second time")
    }

    @Test
    fun `the shared IntelliJ run configuration builds the game jar before launching the editor`() {
        val config = File(root, ".idea/runConfigurations/PAFSK8.xml").readText()
        assertTrue(config.contains("com.pafoid.skate.MainKt"))
        assertTrue(Regex("""<option name="Gradle\.BeforeRunTask" enabled="true" tasks="gameJar"""").containsMatchIn(config), config)
    }

    /**
     * Opt-in (`-Pskate.gameJarToken=<token>`): after game code containing [token] was built through the editor's
     * build path, a real export copies a jar that contains it.
     */
    @Test
    fun `an export ships the freshly built game code`(@TempDir dir: File) {
        val token = System.getProperty("skate.gameJarToken")
        assumeTrue(!token.isNullOrBlank(), "set -Pskate.gameJarToken to run the end-to-end check")

        val scene = File(dir, "Scenes/Main.scene").also { it.parentFile.mkdirs(); it.writeText("{}") }
        val file = File(dir, "Game.skateproject").also { it.writeText("{}") }
        val project = Project(name = "Game", projectPath = file.absolutePath, defaultScene = scene.absolutePath, scenesPath = listOf(scene.absolutePath))
        val result = ProjectExporter(mockk<LoggerService>(relaxed = true)).export(project)
        assertTrue(result.success, result.toString())

        JarFile(File(dir, "builds/${ProjectExporter.GAME_JAR}")).use { jar ->
            val probe = jar.getEntry("com/pafoid/skate/engine/launcher/GameJarProbe.class")
            assertTrue(probe != null, "exported jar has no probe class: stale game jar")
            val bytes = jar.getInputStream(probe).readBytes()
            assertTrue(String(bytes, Charsets.ISO_8859_1).contains(token), "exported jar has an old probe, not $token")
            assertEquals("com.pafoid.skate.engine.launcher.GameMainKt", jar.manifest.mainAttributes.getValue("Main-Class"))
        }
    }
}
