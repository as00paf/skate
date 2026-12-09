package com.pafoid.skate.engine.assets.cooked

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/** AST-72: the cooked model reader and builder run on every platform, so nothing in them reaches Assimp. */
class CookedRuntimeOffAssimpTest {
    @Test
    fun NoCookedFile_ImportsAssimp() {
        val dir = File("src/main/kotlin/com/pafoid/skate/engine/assets/cooked")
        val users = dir.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { f -> f.readLines().any { it.startsWith("import org.lwjgl.assimp") || it.contains("loaders.Assimp") } }
            .map { it.name }.toList()
        assertEquals(emptyList<String>(), users)
    }
}
