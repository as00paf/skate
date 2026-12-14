package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText

/**
 * The runtime sources (the `engine-runtime` module) must run on Android, so they use no desktop API (LWJGL, AWT,
 * ImageIO, ImGui, GraalJS, Steam). A ratchet: [ALLOWED] only shrinks. Desktop code lives in `engine-desktop`.
 */
class RuntimeDesktopApiGuardTest {

    private val sourceRoot: Path =
        Paths.get(System.getProperty("user.dir")).toAbsolutePath().resolve("engine-runtime/src/main/kotlin/com/pafoid/skate")

    private fun runtimeFiles(): List<Pair<String, String>> = Files.walk(sourceRoot).use { paths ->
        paths.filter { it.isRegularFile() && it.fileName.toString().endsWith(".kt") }
            .map { sourceRoot.relativize(it).invariantSeparatorsPathString to it.readText() }
            .toList()
    }

    @Test
    fun RuntimeSources_UseNoNewDesktopApi_AndTheAllowListOnlyShrinks() {
        val used = runtimeFiles()
            .associate { (path, text) -> path to desktopApis(text) }
            .filterValues { it.isNotEmpty() }
        val added = used.flatMap { (path, apis) -> (apis - ALLOWED[path].orEmpty()).map { "$path: $it" } }
        val stale = ALLOWED.flatMap { (path, apis) -> (apis - used[path].orEmpty()).map { "$path: $it" } }
        assertTrue(
            added.isEmpty(),
            "Desktop APIs in runtime code (TLG-12: the runtime must run on Android). Put the call behind a platform " +
                "seam, with the desktop side in engine-desktop; do not add exceptions: $added",
        )
        assertTrue(stale.isEmpty(), "No longer used: remove them from RuntimeDesktopApiGuardTest's lists: $stale")
    }

    @Test
    fun DesktopApis_FindsImportsAndQualifiedNames_NotCommentsOrStrings() {
        val source = """
            import org.lwjgl.system.MemoryUtil
            import org.lwjgl.BufferUtils
            import imgui.ImGui
            import java.awt.image.BufferedImage
            // org.lwjgl.glfw.GLFW in a comment
            val s = "com.codedisaster.steamworks"
            fun f() = org.lwjgl.openal.AL10.alGetError()
            val imgui = Other()
            fun g() = imgui.render()
        """.trimIndent()
        assertEquals(setOf("lwjgl-memory", "imgui", "awt/imageio", "openal"), desktopApis(source))
        assertEquals(emptySet<String>(), desktopApis("import org.joml.Vector3f\nimport javax.sound.sampled.AudioFormat"))
    }

    private companion object {
        private val QUALIFIED = Regex("""(?<![\w.])(org\.lwjgl(?:\.util)?(?:\.[a-z]\w*)?|java\.awt|javax\.imageio|org\.graalvm|com\.codedisaster)\.""")
        private val IMGUI_IMPORT = Regex("""^\s*import\s+imgui\.""", RegexOption.MULTILINE)

        fun desktopApis(text: String): Set<String> {
            val code = scanKotlinSource(text).code
            val apis = QUALIFIED.findAll(code).map { family(it.groupValues[1]) }.toMutableSet()
            if (IMGUI_IMPORT.containsMatchIn(code)) apis += "imgui"
            return apis
        }

        private fun family(pkg: String): String = when {
            pkg == "org.lwjgl" || pkg == "org.lwjgl.system" -> "lwjgl-memory" // BufferUtils, MemoryUtil, MemoryStack
            pkg.startsWith("org.lwjgl.util.") -> pkg.removePrefix("org.lwjgl.util.")
            pkg.startsWith("org.lwjgl.") -> pkg.removePrefix("org.lwjgl.")
            pkg == "java.awt" || pkg == "javax.imageio" -> "awt/imageio"
            pkg == "org.graalvm" -> GRAAL
            else -> STEAM
        }

        private const val MEMORY = "lwjgl-memory"
        private const val STB = "stb"
        private const val ASSIMP = "assimp"
        private const val AWT = "awt/imageio"
        private const val STEAM = "steam"
        private const val GRAAL = "graal"

        val ALLOWED: Map<String, Set<String>> = mapOf(
            "engine/ecs/components/SkeletonComponent.kt" to setOf(MEMORY),
            "engine/render/lighting/LightBuffer.kt" to setOf(MEMORY),
            "engine/utils/NoiseGenerator.kt" to setOf(MEMORY),
            "engine/audio/StreamingPlayer.kt" to setOf(STB),
            "engine/assets/cpumesh/CpuMeshReader.kt" to setOf(ASSIMP),
            "engine/assets/foliage/FoliageMasks.kt" to setOf(AWT),
            "engine/assets/loaders/AnimationLoader.kt" to setOf(ASSIMP),
            "engine/assets/loaders/AssimpExtensions.kt" to setOf(ASSIMP),
            "engine/assets/loaders/AssimpLoader.kt" to setOf(ASSIMP),
            "engine/assets/loaders/AssimpModelReader.kt" to setOf(ASSIMP),
            "engine/assets/simplify/ModelReducer.kt" to setOf(ASSIMP),
            "engine/physics3d/AssimpCollisionMeshReader.kt" to setOf(ASSIMP),
            "engine/render/ui/SdfFont.kt" to setOf(MEMORY),
            "engine/render/vegetation/ImpostorBaker.kt" to setOf(AWT),
            "game/samples/FeatureShowcase.kt" to setOf(AWT),
            "engine/assets/project/FileTypes.kt" to setOf(ASSIMP),
            "engine/utils/IcoWriter.kt" to setOf(AWT),
        )
    }
}
