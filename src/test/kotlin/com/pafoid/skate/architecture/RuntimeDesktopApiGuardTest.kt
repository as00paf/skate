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
 * TLG-55 (TLG-12 slice 2a, docs/design/TLG-55.md): the runtime sources (`engine/` and `game/`) are on their way to
 * an `:engine-runtime` module with no desktop API: no LWJGL, AWT, ImageIO, ImGui, GraalJS or Steam, so the game can
 * run on Android.
 *
 * A ratchet like [PlatformApiGuardTest]: [ALLOWED] lists, per file, the desktop APIs it uses today. The test fails
 * when a file not listed uses one, when a listed file uses an API not listed for it, and when a listed API is no
 * longer used (remove it, so the list only shrinks). TLG-12 slices 3 (`NativeMemory`) and 4 (the platform seams)
 * empty most of it; TLG-61 moves what is left, the desktop implementations, to `:engine-desktop`.
 *
 * The GL 3.3 and Vulkan backends ([DESKTOP_PACKAGES]) go to `:engine-desktop` whole and are not checked.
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
        val added = used.flatMap { (path, apis) -> (apis - ALLOWED[path].orEmpty()).map { "$path: $it" } }
        val stale = ALLOWED.flatMap { (path, apis) -> (apis - used[path].orEmpty()).map { "$path: $it" } }
        assertTrue(
            added.isEmpty(),
            "Desktop APIs in runtime code (TLG-12: the runtime must run on Android). Put the call behind a platform " +
                "seam, or in a desktop-only package; do not add exceptions: $added",
        )
        assertTrue(stale.isEmpty(), "No longer used: remove them from RuntimeDesktopApiGuardTest.ALLOWED: $stale")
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
        /** Desktop-only backends, moved whole to `:engine-desktop` by TLG-61. */
        val DESKTOP_PACKAGES = listOf("engine/render/rhi/opengl/", "engine/render/rhi/vulkan/")

        private val QUALIFIED = Regex("""(?<![\w.])(org\.lwjgl(?:\.util)?(?:\.[a-z]\w*)?|java\.awt|javax\.imageio|org\.graalvm|com\.codedisaster)\.""")
        private val IMGUI_IMPORT = Regex("""^\s*import\s+imgui\.""", RegexOption.MULTILINE)

        /** The desktop API families [text]'s code uses (comments and string literals left out). */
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
            pkg == "org.graalvm" -> "graal"
            else -> "steam"
        }

        private const val MEMORY = "lwjgl-memory"
        private const val GLFW = "glfw"
        private const val OPENAL = "openal"
        private const val STB = "stb"
        private const val ASSIMP = "assimp"
        private const val AWT = "awt/imageio"

        /** Today's desktop API uses in runtime code (2026-12-08). Remove an entry when its file stops using the API. */
        val ALLOWED: Map<String, Set<String>> = mapOf(
            // Slice 3 (NativeMemory): only BufferUtils / MemoryUtil / MemoryStack
            "engine/ecs/components/RenderComponent.kt" to setOf(MEMORY),
            "engine/ecs/components/SkeletonComponent.kt" to setOf(MEMORY),
            "engine/render/instancing/InstanceBatch.kt" to setOf(MEMORY),
            "engine/render/lighting/LightBuffer.kt" to setOf(MEMORY),
            "engine/render/renderer/DebugRenderer.kt" to setOf(MEMORY),
            "engine/render/renderer/passes/ParticlePass.kt" to setOf(MEMORY),
            "engine/render/terrain/FarFieldRenderer.kt" to setOf(MEMORY),
            "engine/render/terrain/TerrainRenderer.kt" to setOf(MEMORY),
            "engine/render/terrain/TerrainTextures.kt" to setOf(MEMORY),
            "engine/render/terrain/deform/TrailFieldTexture.kt" to setOf(MEMORY),
            "engine/render/ui/UiBatchRenderer.kt" to setOf(MEMORY),
            "engine/render/water/OceanRenderer.kt" to setOf(MEMORY),
            "engine/utils/AssetsResolver.kt" to setOf(MEMORY),
            "engine/utils/NoiseGenerator.kt" to setOf(MEMORY),

            // Slice 4: window, loop and time (PlatformHost, ECS)
            "engine/core/Engine.kt" to setOf(GLFW),
            "engine/core/GlContextHints.kt" to setOf(GLFW),
            "engine/core/Time.kt" to setOf(GLFW),
            "engine/core/Window.kt" to setOf(MEMORY, GLFW, STB),
            "engine/core/WindowController.kt" to setOf(MEMORY, GLFW),
            "game/GameMain.kt" to setOf(GLFW),

            // Slice 4: input (InputBackend, INP)
            "engine/input/CursorMode.kt" to setOf(GLFW),
            "engine/input/InputProvider.kt" to setOf(GLFW),
            "engine/input/listeners/GamepadListener.kt" to setOf(GLFW),
            "engine/input/listeners/KeyListener.kt" to setOf(GLFW),
            "engine/input/listeners/MouseListener.kt" to setOf(GLFW),

            // Slice 4: audio (AudioDevice, AUD)
            "engine/assets/data/SoundBuffer.kt" to setOf(OPENAL),
            "engine/assets/data/SoundSource.kt" to setOf(OPENAL),
            "engine/audio/AudioBackend.kt" to setOf(OPENAL),
            "engine/audio/AudioEngine.kt" to setOf(OPENAL),
            "engine/audio/OpenAlEfxApi.kt" to setOf(OPENAL),
            "engine/audio/StreamingPlayer.kt" to setOf(MEMORY, STB),

            // Slice 4: decoders and loaders (ImageDecoder / FontSource / AudioDecoder, AST); Assimp moves to export
            // cooking (slice 7)
            "engine/assets/AssetsManager.kt" to setOf(MEMORY, OPENAL),
            "engine/assets/cpumesh/CpuMeshReader.kt" to setOf(ASSIMP),
            "engine/assets/data/CubeMap.kt" to setOf(MEMORY, STB),
            "engine/assets/foliage/FoliageMasks.kt" to setOf(AWT),
            "engine/assets/loaders/AnimationLoader.kt" to setOf(ASSIMP),
            "engine/assets/loaders/AssimpExtensions.kt" to setOf(ASSIMP),
            "engine/assets/loaders/AssimpLoader.kt" to setOf(MEMORY, ASSIMP),
            "engine/assets/loaders/SoundLoader.kt" to setOf(MEMORY, OPENAL, STB),
            "engine/assets/loaders/TextureLoader.kt" to setOf(MEMORY, STB),
            "engine/assets/loaders/WebpDecoder.kt" to setOf(MEMORY, AWT),
            "engine/assets/simplify/ModelReducer.kt" to setOf(MEMORY, ASSIMP),
            "engine/physics3d/AssimpCollisionMeshReader.kt" to setOf(ASSIMP),
            "engine/render/ui/SdfFont.kt" to setOf(MEMORY, AWT),
            "engine/render/vegetation/ImpostorBaker.kt" to setOf(AWT),
            "game/samples/FeatureShowcase.kt" to setOf(AWT),

            // Desktop tools (screenshots, icons, visual tests): to :engine-desktop or the editor in TLG-61
            "engine/utils/IcoWriter.kt" to setOf(AWT),
            "engine/utils/ScreenshotUtils.kt" to setOf(MEMORY, STB, "tinyfd"),
            "engine/utils/testing/FrameCapture.kt" to setOf(MEMORY, STB),
            "engine/utils/testing/VisualAssertion.kt" to setOf(MEMORY, STB),

            // Desktop only (no Android build): to :engine-desktop in TLG-61
            "engine/platform/SteamPeerNetwork.kt" to setOf("steam"),
            "engine/platform/SteamPlatformServices.kt" to setOf("steam"),
            "engine/scripting/host/TypeScriptHost.kt" to setOf("graal"),
        )
    }
}
