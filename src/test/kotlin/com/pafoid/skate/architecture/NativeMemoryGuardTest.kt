package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Runtime code allocates off-heap buffers through `NativeMemory`, not LWJGL's `memAlloc*` family, which Android does
 * not have. The listed files still call LWJGL; remove them here once migrated. New callers fail.
 */
class NativeMemoryGuardTest {

    @Test
    fun LwjglHeapHelpers_OnlyInFilesNotMigratedYet() {
        val callers = listOf("engine", "game").flatMap { dir -> MainSources.files(dir) }.map { MainSources.relative(it) }
            .filterNot { path -> DESKTOP.any { path.startsWith(it) } }
            .filter { HEAP_HELPER.containsMatchIn(scanKotlinSource(MainSources.file(it).readText()).code) }
            .toSet()
        val added = callers - NOT_MIGRATED
        val stale = NOT_MIGRATED - callers
        assertTrue(added.isEmpty(), "use NativeMemory instead of LWJGL's memAlloc/memFree (TLG-12 §6): $added")
        assertTrue(stale.isEmpty(), "migrated to NativeMemory, remove from NOT_MIGRATED: $stale")
    }

    @Test
    fun RenderRuntime_DoesNotImportLwjglSystem() {
        val render = MainSources.files("engine/render")
        val offenders = render.map { MainSources.relative(it) }
            .filterNot { it.startsWith("engine/render/rhi/") }
            .filter { path -> MainSources.file(path).readLines().any { it.trimStart().startsWith("import org.lwjgl.system.") } }
        assertTrue(render.isNotEmpty() && offenders.isEmpty(), "use NativeMemory instead of org.lwjgl.system (TLG-12 §6): $offenders")
    }

    private companion object {
        val HEAP_HELPER = Regex("""\bmem(Alloc\w*|Calloc\w*|Realloc|Free)\s*\(""")
        val DESKTOP = listOf("engine/render/rhi/", "engine/platform/memory/LwjglNativeAllocator.kt")
        val NOT_MIGRATED = emptySet<String>()
    }
}
