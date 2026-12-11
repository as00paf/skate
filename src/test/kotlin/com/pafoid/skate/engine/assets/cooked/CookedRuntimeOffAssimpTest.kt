package com.pafoid.skate.engine.assets.cooked

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The cooked readers run on every platform: nothing in them reaches Assimp (AST-72), AWT or ImageIO (AST-73). Only
 * the export-side cookers may, through `PlatformDecoders`.
 */
class CookedRuntimeOffAssimpTest {
    private val sources = File("src/main/kotlin/com/pafoid/skate/engine/assets/cooked").walkTopDown().filter { it.isFile && it.extension == "kt" }

    @Test
    fun NoCookedFile_ImportsAssimpAwtOrImageIo() {
        val banned = listOf("import org.lwjgl.assimp", "import java.awt", "import javax.imageio", "import org.lwjgl.stb")
        val users = sources.filter { f -> f.readLines().any { line -> banned.any(line::startsWith) || line.contains("loaders.Assimp") } }
            .map { it.name }.toList()
        assertEquals(emptyList<String>(), users)
    }

    @Test
    fun RuntimeAssetCode_DecodesWebpOnlyThroughTheDesktopDecoder() {
        val root = File("src/main/kotlin/com/pafoid/skate/engine/assets")
        val users = root.walkTopDown().filter { it.isFile && it.extension == "kt" && "decode/desktop" !in it.invariantSeparatorsPath }
            .filter { f -> f.readText().contains("WebpDecoder") }.map { it.name }.toList()
        assertEquals(emptyList<String>(), users)
    }
}
