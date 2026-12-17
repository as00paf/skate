package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** The repo's `assets/` uses the typed project layout: nothing may name the old folders (`assets/obj`, ...). */
class RepoAssetsLayoutGuardTest {
    private val oldFolder = Regex("""assets[/\\]+(obj|characters|textures|sounds|fonts|strings[/\\]+game)\b""")

    @Test
    fun NoSourceNamesAnOldAssetsFolder() {
        val roots = SourceModules.product
            .flatMap { m -> listOf("src/main", "src/test").map { SourceModules.path(m, it) } } + "tools"
        val hits = roots.map(::File).filter { it.isDirectory }.flatMap { root ->
            root.walkTopDown().onEnter { it.name != "build" && it.name != ".gradle" }
                .filter { it.isFile && it.extension in setOf("kt", "kts", "sh", "py", "json", "properties") && it.name != "RepoAssetsLayoutGuardTest.kt" }
                .flatMap { file -> file.readLines().mapIndexedNotNull { i, line -> if (oldFolder.containsMatchIn(line)) "${file.invariantSeparatorsPath}:${i + 1}" else null } }
                .toList()
        }
        assertEquals(emptyList<String>(), hits)
    }

    @Test
    fun RepoAssetsUseTheTypedFolders() {
        for (dir in listOf("Models", "Animations", "Textures", "Sounds", "Fonts", "Data")) {
            assertTrue(File("assets", dir).isDirectory, "assets/$dir")
        }
        val old = listOf("obj", "characters").filter { File("assets", it).exists() }
        assertEquals(emptyList<String>(), old)
    }
}
