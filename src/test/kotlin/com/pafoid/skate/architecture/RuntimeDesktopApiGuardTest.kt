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
 * The runtime sources (`engine/` and `game/`) must run on Android, so they use no desktop API (LWJGL, AWT, ImageIO,
 * ImGui, GraalJS, Steam). A ratchet: [ALLOWED] only shrinks. The desktop RHI backends ([DESKTOP_PACKAGES]) are not
 * checked; the desktop implementations behind the platform seams ([DESKTOP_IMPLEMENTATIONS]) do not shrink.
 */
class RuntimeDesktopApiGuardTest {

    private val sourceRoot: Path =
        Paths.get(System.getProperty("user.dir")).toAbsolutePath().resolve("src/main/kotlin/com/pafoid/skate")

    private fun runtimeFiles(): List<Pair<String, String>> = listOf("engine", "game").flatMap { dir ->
        Files.walk(sourceRoot.resolve(dir)).use { paths ->
            paths.filter { it.isRegularFile() && it.fileName.toString().endsWith(".kt") }
                .map { sourceRoot.relativize(it).invariantSeparatorsPathString to it.readText() }
                .toList()
        }
    }.filter { (path, _) -> DESKTOP_PACKAGES.none { path.startsWith(it) } }

    @Test
    fun RuntimeSources_UseNoNewDesktopApi_AndTheAllowListOnlyShrinks() {
        val used = runtimeFiles()
            .associate { (path, text) -> path to desktopApis(text) }
            .filterValues { it.isNotEmpty() }
        val allowed = ALLOWED + DESKTOP_IMPLEMENTATIONS
        assertTrue(ALLOWED.keys.intersect(DESKTOP_IMPLEMENTATIONS.keys).isEmpty(), "a file is in one list only")
        val added = used.flatMap { (path, apis) -> (apis - allowed[path].orEmpty()).map { "$path: $it" } }
        val stale = allowed.flatMap { (path, apis) -> (apis - used[path].orEmpty()).map { "$path: $it" } }
        assertTrue(
            added.isEmpty(),
            "Desktop APIs in runtime code (TLG-12: the runtime must run on Android). Put the call behind a platform " +
                "seam, or in a desktop-only package; do not add exceptions: $added",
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
        val DESKTOP_PACKAGES = listOf("engine/render/rhi/opengl/", "engine/render/rhi/vulkan/")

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
        private const val GLFW = "glfw"
        private const val OPENAL = "openal"
        private const val STB = "stb"
        private const val ASSIMP = "assimp"
        private const val AWT = "awt/imageio"
        private const val STEAM = "steam"
        private const val GRAAL = "graal"

        val DESKTOP_IMPLEMENTATIONS: Map<String, Set<String>> = mapOf(
            "engine/platform/memory/LwjglNativeAllocator.kt" to setOf(MEMORY), // NativeMemory
            "engine/core/DesktopPlatformHost.kt" to setOf(GLFW), // PlatformHost
            "engine/core/GlContextHints.kt" to setOf(GLFW),
            "engine/core/Window.kt" to setOf(MEMORY, GLFW, STB),
            "engine/core/WindowController.kt" to setOf(MEMORY, GLFW),
            "engine/input/glfw/GlfwInputBackend.kt" to setOf(GLFW), // InputBackend
            "engine/platform/SteamPlatformServices.kt" to setOf(STEAM), // PlatformServicesProvider
            "engine/platform/SteamPeerNetwork.kt" to setOf(STEAM), // PlatformServicesProvider (built by SteamPlatformServices)
            "engine/scripting/host/TypeScriptHost.kt" to setOf(GRAAL), // ScriptHost
            "engine/audio/LwjglAudioDevice.kt" to setOf(OPENAL), // AudioDevice
            "engine/assets/decode/desktop/AwtFontSource.kt" to setOf(AWT), // FontSource
            "engine/assets/decode/desktop/DesktopAudioDecoder.kt" to setOf(STB), // AudioDecoder
            "engine/assets/decode/desktop/StbImageDecoder.kt" to setOf(STB), // ImageDecoder
            "engine/assets/decode/desktop/WebpDecoder.kt" to setOf(AWT), // ImageDecoder
        )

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
            "engine/utils/ScreenshotUtils.kt" to setOf(MEMORY, STB, "tinyfd"),
            "engine/utils/testing/FrameCapture.kt" to setOf(STB),
            "engine/utils/testing/VisualAssertion.kt" to setOf(MEMORY, STB),
        )
    }
}
