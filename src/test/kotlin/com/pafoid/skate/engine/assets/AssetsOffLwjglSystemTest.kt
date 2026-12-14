package com.pafoid.skate.engine.assets

import com.pafoid.skate.architecture.MainSources
import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** `org.lwjgl.system` does not exist on Android. */
class AssetsOffLwjglSystemTest {
    private val files = MainSources.files("engine/assets") +
        listOf("AssetsPacker.kt", "AssetsResolver.kt", "ProjectExporter.kt").map { MainSources.file("engine/utils/$it") }

    @Test
    fun NoAssetRuntimeFile_ImportsOrgLwjglSystem_OrBufferUtils() {
        val users = files.filter { f -> f.readLines().any { it.startsWith("import org.lwjgl.system") || it.startsWith("import org.lwjgl.BufferUtils") } }
            .map { MainSources.relative(it).removePrefix("engine/") }
        assertEquals(emptyList<String>(), users)
    }
}
