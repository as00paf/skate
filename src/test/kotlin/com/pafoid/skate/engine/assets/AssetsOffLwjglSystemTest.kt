package com.pafoid.skate.engine.assets

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/** AST-70 (TLG-12 §6 slice 3): the asset runtime allocates through `NativeMemory`, never `org.lwjgl.system`, which Android lacks. */
class AssetsOffLwjglSystemTest {
    private val root = File("src/main/kotlin/com/pafoid/skate/engine")
    private val files = File(root, "assets").walkTopDown().filter { it.isFile && it.extension == "kt" } +
        listOf("AssetsPacker.kt", "AssetsResolver.kt", "ProjectExporter.kt").map { File(root, "utils/$it") }

    @Test
    fun NoAssetRuntimeFile_ImportsOrgLwjglSystem_OrBufferUtils() {
        val users = files.filter { f -> f.readLines().any { it.startsWith("import org.lwjgl.system") || it.startsWith("import org.lwjgl.BufferUtils") } }
            .map { it.relativeTo(root).invariantSeparatorsPath }.toList()
        assertEquals(emptyList<String>(), users)
    }
}
