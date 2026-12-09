package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * ECS-49 (docs/design/TLG-12.md §6, slice 3): runtime code allocates off-heap buffers through `NativeMemory`, not
 * LWJGL's `memAlloc*`/`memCalloc*`/`memRealloc`/`memFree`, which Android does not have. The RHI backends and
 * `LwjglNativeAllocator` are desktop code. The files below still call LWJGL; their owners migrate them (REN, AST, AUD)
 * and remove them here. New callers fail.
 */
class NativeMemoryGuardTest {
    private val root = File("src/main/kotlin/com/pafoid/skate")

    @Test
    fun LwjglHeapHelpers_OnlyInFilesNotMigratedYet() {
        val callers = listOf("engine", "game").flatMap { dir ->
            File(root, dir).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        }.map { it.relativeTo(root).invariantSeparatorsPath }
            .filterNot { path -> DESKTOP.any { path.startsWith(it) } }
            .filter { HEAP_HELPER.containsMatchIn(scanKotlinSource(File(root, it).readText()).code) }
            .toSet()
        val added = callers - NOT_MIGRATED
        val stale = NOT_MIGRATED - callers
        assertTrue(added.isEmpty(), "use NativeMemory instead of LWJGL's memAlloc/memFree (TLG-12 §6): $added")
        assertTrue(stale.isEmpty(), "migrated to NativeMemory, remove from NOT_MIGRATED: $stale")
    }

    /** REN-82: the render runtime (all of `engine/render` but the desktop RHI backends) is off `org.lwjgl.system`. */
    @Test
    fun RenderRuntime_DoesNotImportLwjglSystem() {
        val render = File(root, "engine/render")
        val offenders = render.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .map { it.relativeTo(root).invariantSeparatorsPath }
            .filterNot { it.startsWith("engine/render/rhi/") }
            .filter { path -> File(root, path).readLines().any { it.trimStart().startsWith("import org.lwjgl.system.") } }
            .toList()
        assertTrue(render.isDirectory && offenders.isEmpty(), "use NativeMemory instead of org.lwjgl.system (TLG-12 §6): $offenders")
    }

    private companion object {
        val HEAP_HELPER = Regex("""\bmem(Alloc\w*|Calloc\w*|Realloc|Free)\s*\(""")
        val DESKTOP = listOf("engine/render/rhi/", "engine/platform/memory/LwjglNativeAllocator.kt")
        val NOT_MIGRATED = setOf(
            // AST
            "engine/assets/AssetsManager.kt",
            "engine/assets/loaders/AssimpLoader.kt",
            "engine/assets/loaders/SoundLoader.kt",
            "engine/assets/loaders/WebpDecoder.kt",
            "engine/utils/AssetsResolver.kt",
            // AUD
            "engine/audio/StreamingPlayer.kt",
        )
    }
}
