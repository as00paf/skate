package com.pafoid.skate.engine.assets.cooked

import com.pafoid.skate.architecture.MainSources
import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The cooked readers run on every platform, so nothing in them may reach Assimp, AWT or ImageIO. */
class CookedRuntimeOffAssimpTest {
    private val sources = MainSources.files("engine/assets/cooked")

    @Test
    fun NoCookedFile_ImportsAssimpAwtOrImageIo() {
        val banned = listOf("import org.lwjgl.assimp", "import java.awt", "import javax.imageio", "import org.lwjgl.stb")
        val users = sources.filter { f -> f.readLines().any { line -> banned.any(line::startsWith) || line.contains("loaders.Assimp") } }
            .map { it.name }.toList()
        assertEquals(emptyList<String>(), users)
    }

    @Test
    fun RuntimeAssetCode_DecodesWebpOnlyThroughTheDesktopDecoder() {
        val users = MainSources.files("engine/assets").filter { "decode/desktop" !in MainSources.relative(it) }
            .filter { f -> f.readText().contains("WebpDecoder") }.map { it.name }.toList()
        assertEquals(emptyList<String>(), users)
    }
}
